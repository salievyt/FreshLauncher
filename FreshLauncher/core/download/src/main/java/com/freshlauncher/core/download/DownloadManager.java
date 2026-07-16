/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Download Manager.
 * Отвечает за скачивание всех файлов игры:
 * - клиентский .jar
 * - библиотеки (.jar)
 * - natives (нативные .jar/.dll/.so)
 * - ассеты (звуки, текстуры — по asset index)
 *
 * Каждый файл проверяется по SHA1 (Mojang использует SHA1, не SHA-256).
 * Скачивание параллельное, с пулом потоков и прогресс-баром.
 */

package com.freshlauncher.core.download;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Менеджер загрузки файлов Minecraft.
 * <p>
 * Особенности:
 * - SHA1 верификация (стандарт Mojang)
 * - Параллельная загрузка с пулом потоков
 * - Прогресс-бар через слушатели
 * - Asset index: скачивание тысяч файлов ассетов
 * - Извлечение natives из архивов
 */
public class DownloadManager {

    private static final Logger log = LauncherLogger.create(DownloadManager.class);

    private final ApiClient         apiClient;
    private final ExecutorService    executor;
    private final AtomicInteger      activeCount  = new AtomicInteger(0);
    private final AtomicLong         totalBytes   = new AtomicLong(0);
    private volatile boolean         cancelled;

    private static final int  DEFAULT_POOL_SIZE   = 6;
    private static final int  PROGRESS_PERCENT_MAX = 100;
    private static final int  RETRY_MAX = 3;
    private static final long RETRY_DELAY_MS = 1000;

    // ================================================================
    //  DownloadTask
    // ================================================================

    public static class DownloadTask {
        public enum Status { PENDING, DOWNLOADING, VERIFYING, COMPLETED, FAILED, SKIPPED }

        private final String  url;
        private final Path    destination;
        private final @Nullable String expectedSha1;
        private final long    size;
        private volatile Status  status = Status.PENDING;
        private volatile int     progress;
        private volatile String  error;

        public DownloadTask(@NotNull String url, @NotNull Path dest,
                            @Nullable String sha1, long size) {
            this.url = url; this.destination = dest;
            this.expectedSha1 = sha1; this.size = size;
        }

        public @NotNull String  getUrl()          { return url; }
        public @NotNull Path    getDestination()   { return destination; }
        public @Nullable String getExpectedSha1()  { return expectedSha1; }
        public long  getSize()   { return size; }
        public Status getStatus() { return status; }
        public int    getProgress() { return progress; }
        public @Nullable String getError() { return error; }
    }

    // ================================================================
    //  Слушатели
    // ================================================================

    public interface ProgressListener {
        void onProgress(int completed, int total, long bytesDownloaded);
        void onTaskCompleted(DownloadTask task);
        void onTaskFailed(DownloadTask task, String error);
        void onAllCompleted();
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public DownloadManager(@NotNull ApiClient apiClient) {
        this(apiClient, DEFAULT_POOL_SIZE);
    }

    public DownloadManager(@NotNull ApiClient apiClient, int poolSize) {
        this.apiClient = apiClient;
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                r -> new Thread(r, "dl-worker-" + ThreadLocalRandom.current().nextInt(1000)),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
    }

    // ================================================================
    //  Основные методы
    // ================================================================

    /**
     * Скачивает один файл с проверкой SHA1.
     * Если файл уже есть и SHA1 совпадает — пропускает.
     *
     * @return DownloadTask (status = COMPLETED или FAILED)
     */
    public @NotNull DownloadTask download(@NotNull String url, @NotNull Path dest,
                                          @Nullable String expectedSha1) throws IOException {
        DownloadTask task = new DownloadTask(url, dest, expectedSha1, 0);
        task.status = DownloadTask.Status.DOWNLOADING;

        try {
            // Проверка существующего файла
            if (expectedSha1 != null && Files.exists(dest)) {
                task.status = DownloadTask.Status.VERIFYING;
                if (sha1Matches(dest, expectedSha1)) {
                    task.status = DownloadTask.Status.COMPLETED;
                    task.progress = 100;
                    return task;
                }
            }

            Files.createDirectories(dest.getParent());
            Path tmp = dest.resolveSibling(dest.getFileName() + ".tmp");

            // Скачиваем с ретраями
            IOException lastError = null;
            for (int attempt = 0; attempt <= RETRY_MAX; attempt++) {
                if (cancelled) {
                    task.status = DownloadTask.Status.FAILED;
                    task.error = "Cancelled";
                    return task;
                }
                try {
                    apiClient.downloadFile(url, tmp, (pct, downloaded, total) -> {
                        task.progress = pct;
                    });
                    lastError = null;
                    break;
                } catch (ApiException e) {
                    lastError = new IOException("API error: " + e.getMessage(), e);
                    if (attempt < RETRY_MAX) {
                        try {
                            Thread.sleep(RETRY_DELAY_MS * (attempt + 1));
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new IOException("Download interrupted", ie);
                        }
                    }
                }
            }
            if (lastError != null) throw lastError;

            // Верификация SHA1
            if (expectedSha1 != null) {
                task.status = DownloadTask.Status.VERIFYING;
                if (!sha1Matches(tmp, expectedSha1)) {
                    Files.deleteIfExists(tmp);
                    throw new IOException("SHA1 mismatch for " + url);
                }
            }

            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            task.status = DownloadTask.Status.COMPLETED;
            task.progress = 100;
            totalBytes.addAndGet(Files.size(dest));

        } catch (Exception e) {
            task.status = DownloadTask.Status.FAILED;
            task.error = e.getMessage();
            log.error("Download failed: {} - {}", url, e.getMessage());
        }
        return task;
    }

    /**
     * Скачивает список файлов параллельно.
     */
    public @NotNull List<DownloadTask> downloadAll(@NotNull List<DownloadTask> tasks,
                                                   @Nullable ProgressListener listener) {
        List<DownloadTask> results = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch latch = new CountDownLatch(tasks.size());
        AtomicInteger completed = new AtomicInteger(0);

        for (DownloadTask task : tasks) {
            executor.submit(() -> {
                activeCount.incrementAndGet();
                try {
                    DownloadTask result;
                    try {
                        result = download(task.getUrl(), task.getDestination(),
                                task.getExpectedSha1());
                    } catch (IOException e) {
                        log.error("Download failed: {} - {}", task.getUrl(), e.getMessage());
                        return;
                    }
                    synchronized (results) { results.add(result); }
                    int done = completed.incrementAndGet();
                    if (listener != null) {
                        if (result.getStatus() == DownloadTask.Status.COMPLETED) {
                            listener.onTaskCompleted(result);
                        } else {
                            listener.onTaskFailed(result, result.getError());
                        }
                        listener.onProgress(done, tasks.size(), totalBytes.get());
                    }
                } finally {
                    activeCount.decrementAndGet();
                    latch.countDown();
                }
            });
        }

        try { latch.await(30, TimeUnit.MINUTES); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }

        if (listener != null) listener.onAllCompleted();
        return results;
    }

    /**
     * Скачивает ассеты по asset index.
     * objects: { "key": { "hash": "...", "size": N } }
     * URL: https://resources.download.minecraft.net/<hash[:2]>/<hash>
     */
    public @NotNull List<DownloadTask> downloadAssets(
            @NotNull Map<String, AssetObject> objects,
            @NotNull Path assetsDir,
            @Nullable ProgressListener listener) {

        List<DownloadTask> tasks = new ArrayList<>(objects.size());
        Path objectsDir = assetsDir.resolve("objects");

        for (var entry : objects.entrySet()) {
            AssetObject obj = entry.getValue();
            String hash = obj.hash;
            String prefix = hash.substring(0, 2);
            Path dest = objectsDir.resolve(prefix).resolve(hash);
            String url = "https://resources.download.minecraft.net/" + prefix + "/" + hash;
            tasks.add(new DownloadTask(url, dest, hash, obj.size));
        }

        log.info("Downloading {} assets to {}", tasks.size(), objectsDir);
        return downloadAll(tasks, listener);
    }

    // ================================================================
    //  SHA1 helper
    // ================================================================

    /**
     * Проверяет SHA1 хэш файла.
     * Mojang использует SHA1 для всех файлов (client.jar, libraries, assets).
     */
    public static boolean sha1Matches(@NotNull Path file, @NotNull String expected)
            throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            try (InputStream is = Files.newInputStream(file);
                 DigestInputStream dis = new DigestInputStream(is, md)) {
                byte[] buf = new byte[8192];
                while (dis.read(buf) != -1) ;
            }
            String actual = HexFormat.of().formatHex(md.digest());
            return actual.equalsIgnoreCase(expected);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-1 not available", e);
        }
    }

    /** Asset object из asset index. */
    public record AssetObject(@NotNull String hash, long size) {}

    // ================================================================
    //  Состояние
    // ================================================================

    public void cancelAll() {
        cancelled = true;
        executor.shutdownNow();
    }

    public int  getActiveCount()        { return activeCount.get(); }
    public long getTotalBytesDownloaded(){ return totalBytes.get(); }

    public void shutdown() {
        executor.shutdown();
        try { if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow(); }
        catch (InterruptedException e) { executor.shutdownNow(); Thread.currentThread().interrupt(); }
    }
}
