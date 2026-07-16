/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Process Launcher.
 * Собирает JVM команду для запуска Minecraft, запускает дочерний процесс,
 * стримит stdout/stderr в UI, отслеживает завершение.
 */

package com.freshlauncher.core.minecraft;

import com.freshlauncher.core.authentication.AuthService;
import com.freshlauncher.core.minecraft.instance.InstanceManager;
import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.utils.OsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Запускает Minecraft как дочерний процесс.
 * <p>
 * Собирает команду вида:
 * {@code java -Xmx<RAM>M -Djava.library.path=<natives> -cp <classpath> <mainClass> --username ...}
 */
public class ProcessLauncher {

    private static final Logger log = LauncherLogger.create(ProcessLauncher.class);

    private final Path           minecraftDir;
    private final ProcessBuilder pb = new ProcessBuilder();
    private       Process        process;
    private       Thread         outputThread;
    private       boolean        running;

    // ================================================================
    //  Результат запуска
    // ================================================================

    public static class LaunchResult {
        private final boolean  success;
        private final @Nullable String  error;
        private final @Nullable Process process;
        private final @NotNull List<String> command;

        private LaunchResult(boolean ok, @Nullable String err,
                             @Nullable Process proc, @NotNull List<String> cmd) {
            this.success = ok; this.error = err;
            this.process = proc; this.command = cmd;
        }

        public static LaunchResult started(@NotNull Process proc, @NotNull List<String> cmd) {
            return new LaunchResult(true, null, proc, cmd);
        }
        public static LaunchResult failed(@NotNull String error, @NotNull List<String> cmd) {
            return new LaunchResult(false, error, null, cmd);
        }

        public boolean isSuccess()           { return success; }
        public @Nullable String getError()             { return error; }
        public @Nullable Process getProcess()           { return process; }
        public @NotNull List<String> getCommand()       { return command; }
    }

    // ================================================================
    //  Конфигурация запуска
    // ================================================================

    public static class LaunchConfig {
        private InstanceManager.Instance instance;
        private VersionMetadataService.VersionMeta versionMeta;
        private @Nullable ModLoaderInstaller.InstallResult loaderResult;
        private AuthService.Account account;
        private Path javaPath;
        private List<ModLoaderInstaller.LibraryEntry> extraLibs = List.of();

        // Сеттеры для builder-style
        public LaunchConfig setInstance(InstanceManager.Instance v) { this.instance = v; return this; }
        public LaunchConfig setVersionMeta(VersionMetadataService.VersionMeta v) { this.versionMeta = v; return this; }
        public LaunchConfig setLoaderResult(@Nullable ModLoaderInstaller.InstallResult v) { this.loaderResult = v; return this; }
        public LaunchConfig setAccount(AuthService.Account v) { this.account = v; return this; }
        public LaunchConfig setJavaPath(Path v) { this.javaPath = v; return this; }
        public LaunchConfig setExtraLibs(List<ModLoaderInstaller.LibraryEntry> v) { this.extraLibs = v != null ? v : List.of(); return this; }
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public ProcessLauncher(@NotNull Path minecraftDir) {
        this.minecraftDir = minecraftDir;
    }

    // ================================================================
    //  Запуск
    // ================================================================

    /**
     * Собирает команду и запускает Minecraft.
     *
     * @param config   конфигурация запуска
     * @param logLine  consumer для стриминга логов игры в UI
     * @return результат запуска
     */
    public @NotNull LaunchResult launch(@NotNull LaunchConfig config,
                                        @Nullable Consumer<String> logLine) {
        List<String> command = buildCommand(config);
        log.info("Launching: {}", String.join(" ", command));

        pb.command(command);
        pb.directory(minecraftDir.toFile());
        pb.redirectErrorStream(true);

        // environment
        Map<String, String> env = pb.environment();
        String javaBin = config.javaPath != null
                ? config.javaPath.resolve("bin").toAbsolutePath().toString()
                : System.getProperty("java.home") + "/bin";
        env.put("PATH", javaBin + OsUtils.getPathSeparator() + env.getOrDefault("PATH", ""));

        try {
            process = pb.start();
            running = true;

            // Стримим вывод игры
            outputThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (logLine != null) logLine.accept(line);
                    }
                } catch (IOException e) {
                    log.debug("Output stream closed");
                }
            }, "mc-stdout");
            outputThread.setDaemon(true);
            outputThread.start();

            // Ждём завершения в фоне
            CompletableFuture.runAsync(() -> {
                try {
                    int exitCode = process.waitFor();
                    running = false;
                    log.info("Minecraft exited with code {}", exitCode);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });

            log.info("Minecraft launched (PID={})", process.pid());
            return LaunchResult.started(process, command);

        } catch (IOException e) {
            log.error("Launch failed: {}", e.getMessage());
            return LaunchResult.failed(e.getMessage(), command);
        }
    }

    // ================================================================
    //  Сборка команды
    // ================================================================

    private @NotNull List<String> buildCommand(@NotNull LaunchConfig cfg) {
        List<String> cmd = new ArrayList<>();

        // 1. Java executable
        String javaExe = cfg.javaPath != null
                ? cfg.javaPath.resolve("bin").resolve(OsUtils.getJavaExecutableName()).toAbsolutePath().toString()
                : OsUtils.getJavaExecutableName();
        cmd.add(javaExe);

        // 2. JVM arguments
        InstanceManager.Instance inst = cfg.instance;
        int ramMb = inst.getRamMb() > 0 ? inst.getRamMb() : 4096;

        cmd.add("-Xms" + Math.min(ramMb / 2, 1024) + "m");
        cmd.add("-Xmx" + ramMb + "m");
        cmd.add("-XX:+UnlockExperimentalVMOptions");
        cmd.add("-XX:+UseG1GC");
        cmd.add("-XX:G1NewSizePercent=20");
        cmd.add("-XX:G1ReservePercent=20");
        cmd.add("-XX:MaxGCPauseMillis=50");
        cmd.add("-XX:G1HeapRegionSize=16M");
        cmd.add("-XX:-OmitStackTraceInFastThrow");
        cmd.add("-Dfml.ignoreInvalidMinecraftCertificates=true");
        cmd.add("-Dfml.ignorePatchDiscrepancies=true");

        // Natives path
        Path nativesDir = minecraftDir.resolve("versions")
                .resolve(inst.getMinecraftVersion()).resolve("natives");
        cmd.add("-Djava.library.path=" + nativesDir.toAbsolutePath());

        if (inst.getJvmArgs() != null && !inst.getJvmArgs().isEmpty()) {
            cmd.add(inst.getJvmArgs());
        }

        // 3. Classpath
        cmd.add("-cp");
        cmd.add(buildClassPath(cfg, nativesDir));

        // 4. Main class
        String mainClass = cfg.loaderResult != null && cfg.loaderResult.getMainClass() != null
                ? cfg.loaderResult.getMainClass()
                : (cfg.versionMeta != null ? cfg.versionMeta.getMainClass() : "net.minecraft.client.main.Main");
        cmd.add(mainClass);

        // 5. Game arguments
        AuthService.Account account = cfg.account;
        if (account != null) {
            cmd.add("--username");   cmd.add(account.getUsername());
            cmd.add("--uuid");       cmd.add(account.getUuid());
            cmd.add("--accessToken");cmd.add(account.getAccessToken() != null ? account.getAccessToken() : "0");
            cmd.add("--userType");   cmd.add(account.getType() == AuthService.AccountType.MICROSOFT ? "msa" : "mojang");
        }

        cmd.add("--version");      cmd.add(inst.getMinecraftVersion());
        cmd.add("--gameDir");      cmd.add(minecraftDir.toAbsolutePath().toString());
        cmd.add("--assetsDir");    cmd.add(minecraftDir.resolve("assets").toAbsolutePath().toString());

        String assetIndex = cfg.versionMeta != null && cfg.versionMeta.getAssetIndex() != null
                ? cfg.versionMeta.getAssetIndex().getId() : "legacy";
        cmd.add("--assetIndex");   cmd.add(assetIndex);
        cmd.add("--versionType");  cmd.add("release");

        // Размер окна
        cmd.add("--width");  cmd.add(String.valueOf(inst.getWindowWidth()));
        cmd.add("--height"); cmd.add(String.valueOf(inst.getWindowHeight()));

        // Сервер для прямого подключения
        if (inst.getServerAddress() != null && !inst.getServerAddress().isEmpty()) {
            String[] parts = inst.getServerAddress().split(":");
            cmd.add("--server"); cmd.add(parts[0]);
            cmd.add("--port");   cmd.add(parts.length > 1 ? parts[1] : "25565");
        }

        return cmd;
    }

    // ================================================================
    //  Classpath
    // ================================================================

    private @NotNull String buildClassPath(@NotNull LaunchConfig cfg,
                                           @NotNull Path nativesDir) {
        List<String> entries = new ArrayList<>();

        // Client JAR
        Path clientJar = minecraftDir.resolve("versions")
                .resolve(cfg.instance.getMinecraftVersion())
                .resolve(cfg.instance.getMinecraftVersion() + ".jar");
        if (Files.exists(clientJar)) entries.add(clientJar.toAbsolutePath().toString());

        // Libraries из манифеста
        if (cfg.versionMeta != null) {
            for (var lib : cfg.versionMeta.getRegularLibraries()) {
                if (lib.getDownloads() != null && lib.getDownloads().getArtifact() != null) {
                    Path libPath = minecraftDir.resolve("libraries")
                            .resolve(lib.getDownloads().getArtifact().getPath());
                    if (Files.exists(libPath)) entries.add(libPath.toAbsolutePath().toString());
                }
            }
        }

        // Доп. библиотеки от загрузчика (Fabric/Quilt)
        for (var extra : cfg.extraLibs) {
            Path libPath = minecraftDir.resolve("libraries").resolve(extra.getPath());
            if (Files.exists(libPath)) entries.add(libPath.toAbsolutePath().toString());
        }

        // Natives directory
        entries.add(nativesDir.toAbsolutePath().toString());

        return String.join(OsUtils.getPathSeparator(), entries);
    }

    // ================================================================
    //  Управление процессом
    // ================================================================

    /** Принудительно завершает Minecraft. */
    public void kill() {
        if (process != null && process.isAlive()) {
            log.warn("Killing Minecraft process (PID={})", process.pid());
            process.destroyForcibly();
            running = false;
        }
    }

    public boolean isRunning() { return running; }
    public @Nullable Process getProcess() { return process; }
}
