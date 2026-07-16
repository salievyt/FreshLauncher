/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Version Metadata Service.
 * Парсит version_manifest_v2.json с Mojang, кэширует локально,
 * фильтрует библиотеки по OS rules, разбирает asset index.
 *
 * В отличие от старого MinecraftManager, этот класс занимается ТОЛЬКО
 * метаданными — не скачивает файлы и не запускает игру.
 */

package com.freshlauncher.core.minecraft;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.storage.FileStorage;
import com.freshlauncher.infrastructure.storage.StorageException;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Сервис метаданных версий Minecraft.
 * <p>
 * Отвечает за:
 * - Загрузку и кэширование version_manifest_v2.json
 * - Парсинг version JSON конкретной версии
 * - Фильтрацию библиотек по правилам ОС
 * - Разбор asset index
 */
public class VersionMetadataService {

    private static final Logger log = LauncherLogger.create(VersionMetadataService.class);

    private static final String MANIFEST_URL =
            "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String MANIFEST_CACHE_FILE = "version_manifest.json";

    private final ApiClient    apiClient;
    private final FileStorage  storage;
    private final Path         minecraftDir;
    private final Map<String, VersionMeta> cache = new ConcurrentHashMap<>();

    private VersionManifest manifest;         // текущий манифест
    private Instant         manifestFetchedAt;

    // ================================================================
    //  Типы для версий
    // ================================================================

    public enum VersionType {
        @SerializedName("release")    RELEASE,
        @SerializedName("snapshot")   SNAPSHOT,
        @SerializedName("old_beta")   OLD_BETA,
        @SerializedName("old_alpha")  OLD_ALPHA
    }

    /** Запись в манифесте. */
    public static class VersionEntry {
        private String id;
        private String type;
        private String url;
        private String time;
        private String releaseTime;
        private String sha1;

        public @NotNull String getId()         { return id; }
        public @NotNull String getType()       { return type; }
        public @NotNull String getUrl()        { return url; }
        public @NotNull String getTime()       { return time; }
        public @NotNull String getReleaseTime(){ return releaseTime; }
        public @Nullable String getSha1()      { return sha1; }

        public boolean isRelease() { return "release".equals(type); }
    }

    /** Манифест. */
    public static class VersionManifest {
        private Latest latest;
        private List<VersionEntry> versions;

        public @Nullable Latest getLatest() { return latest; }
        public @NotNull List<VersionEntry> getVersions() {
            return versions != null ? versions : List.of();
        }
    }

    public static class Latest {
        private String release;
        private String snapshot;
        public @NotNull String getRelease()  { return release; }
        public @NotNull String getSnapshot() { return snapshot; }
    }

    // ================================================================
    //  Метаданные конкретной версии
    // ================================================================

    public static class VersionMeta {
        private String   id;
        private String   type;
        private Instant  releaseTime;
        private String   mainClass;
        private int      minimumLauncherVersion;
        private AssetIndex assetIndex;
        private List<LibraryEntry> libraries;
        private JavaVersion javaVersion;
        private List<Argument> minecraftArguments;

        public @NotNull String getId()                     { return id; }
        public @NotNull String getMainClass()              { return mainClass; }
        public @Nullable AssetIndex getAssetIndex()        { return assetIndex; }
        public @NotNull List<LibraryEntry> getLibraries()  { return libraries != null ? libraries : List.of(); }
        public @Nullable JavaVersion getJavaVersion()      { return javaVersion; }

        /** Отфильтрованные библиотеки для текущей ОС. */
        public @NotNull List<LibraryEntry> getFilteredLibraries() {
            if (libraries == null) return List.of();
            return libraries.stream()
                    .filter(LibraryEntry::appliesToCurrentOS)
                    .collect(Collectors.toList());
        }

        /** Только нативные библиотеки для текущей ОС. */
        public @NotNull List<LibraryEntry> getNativeLibraries() {
            return getFilteredLibraries().stream()
                    .filter(LibraryEntry::isNative)
                    .collect(Collectors.toList());
        }

        /** Только обычные (не нативные) библиотеки. */
        public @NotNull List<LibraryEntry> getRegularLibraries() {
            return getFilteredLibraries().stream()
                    .filter(lib -> !lib.isNative())
                    .collect(Collectors.toList());
        }
    }

    // ================================================================
    //  Библиотека
    // ================================================================

    public static class LibraryEntry {
        private String name;
        private Downloads downloads;
        private List<Rule> rules;
        private ExtractRules extract;
        private Map<String, String> natives;

        public @NotNull String getName()               { return name; }
        public @Nullable Downloads getDownloads()       { return downloads; }
        public @Nullable List<Rule> getRules()          { return rules; }
        public @Nullable ExtractRules getExtract()      { return extract; }
        public boolean isNative() { return natives != null && !natives.isEmpty(); }

        /** Проверяет, подходит ли библиотека под текущую ОС по правилам. */
        public boolean appliesToCurrentOS() {
            if (rules == null || rules.isEmpty()) return true;
            boolean allowed = false;
            for (Rule rule : rules) {
                if (rule.matches()) {
                    if ("allow".equals(rule.action)) allowed = true;
                    else if ("disallow".equals(rule.action)) return false;
                }
            }
            return allowed;
        }

        /** SHA1 хэш артефакта. */
        public @Nullable String getArtifactSha1() {
            if (downloads != null && downloads.artifact != null)
                return downloads.artifact.sha1;
            return null;
        }

        /** URL артефакта. */
        public @Nullable String getArtifactUrl() {
            if (downloads != null && downloads.artifact != null)
                return downloads.artifact.url;
            return null;
        }
    }

    public static class Downloads {
        private DownloadEntry artifact;
        private Map<String, DownloadEntry> classifiers;
        public @Nullable DownloadEntry getArtifact() { return artifact; }
        public @Nullable Map<String, DownloadEntry> getClassifiers() { return classifiers; }
    }

    public static class DownloadEntry {
        private String path;
        private String sha1;
        private int    size;
        private String url;
        public @NotNull String getPath() { return path; }
        public @NotNull String getSha1() { return sha1; }
        public int    getSize() { return size; }
        public @NotNull String getUrl()  { return url; }
    }

    public static class Rule {
        private String      action;
        private OsCondition os;
        private String      features;

        public boolean matches() {
            if (os != null) return os.matches();
            return true; // правило без OS — применяется всегда
        }
    }

    public static class OsCondition {
        private String name;
        private String arch;
        private String version;

        public boolean matches() {
            String osName = System.getProperty("os.name").toLowerCase(Locale.ROOT);
            String osArch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);

            if (name != null && !osName.contains(name.toLowerCase(Locale.ROOT)))
                return false;
            if (arch != null && !osArch.contains(arch.toLowerCase(Locale.ROOT)))
                return false;
            return true;
        }
    }

    public static class ExtractRules {
        private List<String> exclude;
        public @Nullable List<String> getExclude() { return exclude; }
    }

    // ================================================================
    //  Asset index
    // ================================================================

    public static class AssetIndex {
        private String id;
        private String sha1;
        private int    size;
        private int    totalSize;
        private String url;
        public @NotNull String getId()        { return id; }
        public @NotNull String getSha1()      { return sha1; }
        public @NotNull String getUrl()       { return url; }
        public int getTotalSize() { return totalSize; }
    }

    // ================================================================
    //  Java version requirement
    // ================================================================

    public static class JavaVersion {
        private String component;
        private int    majorVersion;
        public int getMajorVersion() { return majorVersion; }
    }

    // ================================================================
    //  Game arguments
    // ================================================================

    public static class Argument {
        private List<Rule> rules;
        private Object value; // String or List<String>
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public VersionMetadataService(@NotNull ApiClient apiClient,
                                   @NotNull FileStorage storage,
                                   @NotNull Path minecraftDir) {
        this.apiClient    = apiClient;
        this.storage      = storage;
        this.minecraftDir = minecraftDir;
    }

    // ================================================================
    //  Манифест
    // ================================================================

    /**
     * Загружает манифест версий (с кэшем).
     * Если кэш свежий (< 1 часа) — использует его.
     */
    public @NotNull VersionManifest fetchManifest() throws IOException {
        // Пробуем кэш
        if (manifest != null && manifestFetchedAt != null
                && Instant.now().minusSeconds(3600).isBefore(manifestFetchedAt)) {
            return manifest;
        }

        try {
            String json = apiClient.get(MANIFEST_URL);
            manifest = JsonUtils.fromJson(json, VersionManifest.class);
            manifestFetchedAt = Instant.now();

            // Кэшируем на диск
            try {
                storage.save(MANIFEST_CACHE_FILE, manifest);
            } catch (StorageException e) {
                log.warn("Failed to cache manifest: {}", e.getMessage());
            }

            log.info("Fetched manifest: {} versions", manifest.getVersions().size());
            return manifest;

        } catch (ApiException e) {
            // fallback на дисковый кэш
            try {
                VersionManifest cached = storage.load(MANIFEST_CACHE_FILE, VersionManifest.class);
                if (cached != null) {
                    manifest = cached;
                    log.warn("Using cached manifest (fetch failed: {})", e.getMessage());
                    return manifest;
                }
            } catch (StorageException ignored) {}
            throw new IOException("Failed to fetch version manifest", e);
        }
    }

    /**
     * Загружает метаданные конкретной версии.
     */
    public @NotNull VersionMeta loadVersion(@NotNull String versionId) throws IOException {
        VersionMeta cached = cache.get(versionId);
        if (cached != null) return cached;

        VersionManifest mf = fetchManifest();
        VersionEntry entry = mf.getVersions().stream()
                .filter(v -> v.getId().equals(versionId))
                .findFirst()
                .orElseThrow(() -> new IOException("Version not found: " + versionId));

        try {
            String json = apiClient.get(entry.getUrl());
            VersionMeta meta = JsonUtils.fromJson(json, VersionMeta.class);

            // Парсим аргументы
            meta.id = entry.getId();
            meta.type = entry.getType();
            meta.releaseTime = Instant.parse(entry.getReleaseTime());

            cache.put(versionId, meta);
            log.info("Loaded version: {} (type={})", versionId, entry.getType());
            return meta;

        } catch (ApiException e) {
            throw new IOException("Failed to load version " + versionId, e);
        }
    }

    /**
     * Возвращает список release-версий.
     */
    public @NotNull List<VersionEntry> getReleaseVersions() throws IOException {
        return fetchManifest().getVersions().stream()
                .filter(VersionEntry::isRelease)
                .collect(Collectors.toList());
    }

    /**
     * Очищает кэш метаданных.
     */
    public void clearCache() {
        cache.clear();
        manifest = null;
        manifestFetchedAt = null;
    }
}
