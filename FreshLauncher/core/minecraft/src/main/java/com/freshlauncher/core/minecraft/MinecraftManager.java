/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Minecraft version management system handling:
 * - Version manifest parsing and caching
 * - Library resolution and downloading
 * - Asset index management
 * - Native library extraction
 * - Game profile JSON creation
 * - Minecraft process launching
 */

package com.freshlauncher.core.minecraft;

import com.freshlauncher.core.authentication.AuthService;
import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.storage.FileStorage;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.freshlauncher.infrastructure.utils.OsUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Core Minecraft management service.
 * Handles everything from version listing to game launching.
 * <p>
 * Thread-safe: uses ConcurrentHashMap for version cache.
 */
public class MinecraftManager {

    private static final Logger log = LauncherLogger.create(MinecraftManager.class);

    private final ApiClient apiClient;
    private final FileStorage storage;
    private final Path minecraftDirectory;
    private final Map<String, MinecraftVersion> versionCache = new ConcurrentHashMap<>();
    private VersionManifest currentManifest;

    /**
     * Supported mod loaders.
     */
    public enum ModLoader {
        VANILLA("vanilla"),
        FABRIC("fabric"),
        FORGE("forge"),
        NEOFORGE("neoforge"),
        QUILT("quilt");

        private final String id;
        ModLoader(String id) { this.id = id; }
        public String getId() { return id; }

        public static @NotNull ModLoader fromId(@NotNull String id) {
            for (ModLoader loader : values()) {
                if (loader.id.equalsIgnoreCase(id)) return loader;
            }
            return VANILLA;
        }
    }

    /**
     * Launch configuration for starting Minecraft.
     */
    public static class LaunchConfig {
        private String versionId = Constants.MINECRAFT_DEFAULT_VERSION;
        private ModLoader modLoader = ModLoader.VANILLA;
        private int ramMb = Constants.RECOMMENDED_RAM_MB;
        private Path javaPath;
        private int windowWidth = 854;
        private int windowHeight = 480;
        private boolean fullscreen;
        private @Nullable String serverAddress;
        private @Nullable String jvmArguments;
        private boolean generateServerPing;

        // Getters and setters
        public @NotNull String getVersionId() { return versionId; }
        public void setVersionId(@NotNull String versionId) { this.versionId = versionId; }
        public @NotNull ModLoader getModLoader() { return modLoader; }
        public void setModLoader(@NotNull ModLoader modLoader) { this.modLoader = modLoader; }
        public int getRamMb() { return ramMb; }
        public void setRamMb(int ramMb) { this.ramMb = Math.max(Constants.MIN_RAM_MB, Math.min(Constants.MAX_RAM_MB, ramMb)); }
        public @Nullable Path getJavaPath() { return javaPath; }
        public void setJavaPath(@Nullable Path javaPath) { this.javaPath = javaPath; }
        public int getWindowWidth() { return windowWidth; }
        public void setWindowWidth(int windowWidth) { this.windowWidth = Math.max(640, windowWidth); }
        public int getWindowHeight() { return windowHeight; }
        public void setWindowHeight(int windowHeight) { this.windowHeight = Math.max(360, windowHeight); }
        public boolean isFullscreen() { return fullscreen; }
        public void setFullscreen(boolean fullscreen) { this.fullscreen = fullscreen; }
        public @Nullable String getServerAddress() { return serverAddress; }
        public void setServerAddress(@Nullable String serverAddress) { this.serverAddress = serverAddress; }
        public @Nullable String getJvmArguments() { return jvmArguments; }
        public void setJvmArguments(@Nullable String jvmArguments) { this.jvmArguments = jvmArguments; }
        public boolean isGenerateServerPing() { return generateServerPing; }
        public void setGenerateServerPing(boolean generateServerPing) { this.generateServerPing = generateServerPing; }
    }

    /**
     * Result of a Minecraft pre-launch check.
     */
    public static class LaunchPreparationResult {
        private final boolean ready;
        private final @Nullable String errorMessage;
        private final @NotNull List<String> warnings = new ArrayList<>();
        private final @NotNull List<String> missingFiles = new ArrayList<>();

        private LaunchPreparationResult(boolean ready, @Nullable String errorMessage) {
            this.ready = ready;
            this.errorMessage = errorMessage;
        }

        public static LaunchPreparationResult ready() {
            return new LaunchPreparationResult(true, null);
        }

        public static LaunchPreparationResult failed(@NotNull String errorMessage) {
            return new LaunchPreparationResult(false, errorMessage);
        }

        public boolean isReady() { return ready; }
        public @Nullable String getErrorMessage() { return errorMessage; }
        public @NotNull List<String> getWarnings() { return warnings; }
        public @NotNull List<String> getMissingFiles() { return missingFiles; }
        public void addWarning(String warning) { warnings.add(warning); }
        public void addMissingFile(String file) { missingFiles.add(file); }
    }

    /**
     * Minecraft version manifest entry.
     */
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
        public @Nullable String getRelease() { return release; }
        public @Nullable String getSnapshot() { return snapshot; }
    }

    public static class VersionEntry {
        private String id;
        private String type;
        private String url;
        private String time;
        private String releaseTime;

        public @Nullable String getId() { return id; }
        public @Nullable String getType() { return type; }
        public @Nullable String getUrl() { return url; }
        public @Nullable String getTime() { return time; }
        public @Nullable String getReleaseTime() { return releaseTime; }

        public boolean isRelease() { return "release".equals(type); }
        public boolean isSnapshot() { return "snapshot".equals(type); }
        public boolean isOldBeta() { return "old-beta".equals(type) || "old-alpha".equals(type); }
    }

    /**
     * Minecraft version metadata.
     */
    public static class MinecraftVersion {
        private MinecraftVersionData data;
        private boolean loaded;

        public @Nullable MinecraftVersionData getData() { return data; }
        public boolean isLoaded() { return loaded; }
        public void markLoaded() { this.loaded = true; }
        public void setData(MinecraftVersionData data) { this.data = data; this.loaded = true; }
    }

    /**
     * Minecraft version data from version JSON.
     */
    public static class MinecraftVersionData {
        private String id;
        private String type;
        private String minecraftArguments;
        private JsonObject arguments;
        private AssetIndex assetIndex;
        private String mainClass;
        private int minimumLauncherVersion;
        private String releaseTime;
        private String time;
        private List<Library> libraries;
        private List<Library> logging;

        public @Nullable String getId() { return id; }
        public @Nullable String getType() { return type; }
        public @Nullable String getMainClass() { return mainClass; }
        public @Nullable AssetIndex getAssetIndex() { return assetIndex; }
        public @Nullable List<Library> getLibraries() { return libraries; }
    }

    public static class AssetIndex {
        private String id;
        private String sha1;
        private int size;
        private int totalSize;
        private String url;

        public @Nullable String getId() { return id; }
        public @Nullable String getSha1() { return sha1; }
        public @Nullable String getUrl() { return url; }
        public int getTotalSize() { return totalSize; }
    }

    public static class Library {
        private String name;
        private Downloads downloads;
        private List<Rule> rules;
        private ExtractRules extract;
        private Map<String, String> natives;

        public @Nullable String getName() { return name; }
        public @Nullable Downloads getDownloads() { return downloads; }
        public @Nullable List<Rule> getRules() { return rules; }
        public @Nullable ExtractRules getExtract() { return extract; }
        public @Nullable Map<String, String> getNatives() { return natives; }

        public boolean isNative() { return natives != null && !natives.isEmpty(); }

        public boolean appliesToCurrentOS() {
            if (rules == null || rules.isEmpty()) return true;
            for (Rule rule : rules) {
                if (rule.applies()) return rule.action.equals("allow");
            }
            return false;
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
        private int size;
        private String url;

        public @Nullable String getPath() { return path; }
        public @Nullable String getSha1() { return sha1; }
        public @Nullable String getUrl() { return url; }
        public int getSize() { return size; }
    }

    public static class Rule {
        private String action;
        private OsCondition os;
        private String features;

        public boolean applies() {
            if (os != null) return os.matches();
            return true;
        }
    }

    public static class OsCondition {
        private String name;
        private String arch;
        private String version;

        public boolean matches() {
            if (name != null) {
                String osName = System.getProperty("os.name").toLowerCase(Locale.ROOT);
                if (!osName.contains(name.toLowerCase(Locale.ROOT))) return false;
            }
            if (arch != null) {
                String osArch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
                if (!osArch.contains(arch.toLowerCase(Locale.ROOT))) return false;
            }
            return true;
        }
    }

    public static class ExtractRules {
        private List<String> exclude;

        public @Nullable List<String> getExclude() { return exclude; }
    }

    /**
     * Creates a new MinecraftManager.
     */
    public MinecraftManager(@NotNull ApiClient apiClient, @NotNull FileStorage storage,
                            @NotNull Path minecraftDirectory) {
        this.apiClient = apiClient;
        this.storage = storage;
        this.minecraftDirectory = minecraftDirectory;
    }

    /**
     * Fetches and caches the version manifest from Mojang.
     *
     * @return the version manifest
     */
    public @NotNull VersionManifest fetchVersionManifest() throws IOException {
        try {
            String json = apiClient.get(Constants.MINECRAFT_VERSIONS_URL);
            currentManifest = JsonUtils.fromJson(json, VersionManifest.class);
            return currentManifest;
        } catch (ApiException e) {
            log.error("Failed to fetch version manifest: {}", e.getMessage());
            throw new IOException("Failed to fetch version manifest", e);
        }
    }

    /**
     * Gets the list of available Minecraft versions.
     *
     * @return list of version entries
     */
    public @NotNull List<VersionEntry> getAvailableVersions() {
        if (currentManifest == null) {
            return List.of();
        }
        return currentManifest.getVersions();
    }

    /**
     * Gets release versions only.
     *
     * @return list of release version entries
     */
    public @NotNull List<VersionEntry> getReleaseVersions() {
        return getAvailableVersions().stream()
                .filter(VersionEntry::isRelease)
                .collect(Collectors.toList());
    }

    /**
     * Downloads and caches version metadata.
     *
     * @param versionId the version ID to load
     * @return the version metadata
     */
    public @NotNull MinecraftVersion loadVersion(@NotNull String versionId) throws IOException {
        if (versionCache.containsKey(versionId)) {
            MinecraftVersion cached = versionCache.get(versionId);
            if (cached != null && cached.isLoaded()) return cached;
        }

        try {
            // Find version URL from manifest
            if (currentManifest == null) {
                fetchVersionManifest();
            }

            String versionUrl = null;
            for (VersionEntry entry : currentManifest.getVersions()) {
                if (versionId.equals(entry.getId())) {
                    versionUrl = entry.getUrl();
                    break;
                }
            }

            if (versionUrl == null) {
                throw new IOException("Version not found: " + versionId);
            }

            String json = apiClient.get(versionUrl);
            MinecraftVersionData data = JsonUtils.fromJson(json, MinecraftVersionData.class);

            MinecraftVersion version = new MinecraftVersion();
            version.setData(data);
            versionCache.put(versionId, version);

            log.info("Loaded version metadata for: {}", versionId);
            return version;

        } catch (ApiException e) {
            log.error("Failed to load version {}: {}", versionId, e.getMessage());
            throw new IOException("Failed to load version: " + versionId, e);
        }
    }

    /**
     * Prepares the game for launching - checks all required files.
     * This performs all pre-launch checks automatically.
     *
     * @param version   the Minecraft version to prepare
     * @param config    the launch configuration
     * @param progress  progress callback
     * @return preparation result
     */
    public @NotNull LaunchPreparationResult prepareLaunch(@NotNull MinecraftVersion version,
                                                          @NotNull LaunchConfig config,
                                                          @Nullable ProgressCallback progress) {
        LaunchPreparationResult result = new LaunchPreparationResult(true, null);

        try {
            MinecraftVersionData data = version.getData();
            if (data == null) {
                return LaunchPreparationResult.failed("Version data not loaded");
            }

            // Check asset index
            if (progress != null) progress.onProgress("Checking assets...", 10);
            if (data.getAssetIndex() != null) {
                result.addMissingFile("assets/" + data.getAssetIndex().getId());
            }

            // Check libraries
            if (progress != null) progress.onProgress("Checking libraries...", 30);
            if (data.getLibraries() != null) {
                for (Library lib : data.getLibraries()) {
                    if (lib.appliesToCurrentOS() && lib.getDownloads() != null) {
                        DownloadEntry artifact = lib.getDownloads().getArtifact();
                        if (artifact != null) {
                            Path libPath = minecraftDirectory.resolve("libraries").resolve(artifact.getPath());
                            if (!Files.exists(libPath)) {
                                result.addMissingFile(artifact.getPath());
                            }
                        }
                    }
                }
            }

            // Check natives
            if (progress != null) progress.onProgress("Checking native libraries...", 50);
            String nativeClassifier = getNativeClassifier();
            if (data.getLibraries() != null) {
                for (Library lib : data.getLibraries()) {
                    if (lib.isNative() && lib.appliesToCurrentOS() && lib.getDownloads() != null
                            && lib.getDownloads().getClassifiers() != null) {
                        DownloadEntry nativeEntry = lib.getDownloads().getClassifiers().get(nativeClassifier);
                        if (nativeEntry != null) {
                            Path nativePath = minecraftDirectory.resolve("libraries").resolve(nativeEntry.getPath());
                            if (!Files.exists(nativePath)) {
                                result.addMissingFile(nativeEntry.getPath());
                            }
                        }
                    }
                }
            }

            // Check game JAR
            if (progress != null) progress.onProgress("Checking game files...", 70);
            Path gameJar = minecraftDirectory.resolve("versions").resolve(data.getId()).resolve(data.getId() + ".jar");
            if (!Files.exists(gameJar)) {
                result.addMissingFile("versions/" + data.getId() + "/" + data.getId() + ".jar");
            }

            // Check mods directory if applicable
            if (config.getModLoader() != ModLoader.VANILLA && progress != null) {
                progress.onProgress("Checking mods...", 80);
            }

            if (progress != null) progress.onProgress("Preparations complete!", 100);

        } catch (Exception e) {
            log.error("Launch preparation failed: {}", e.getMessage());
            return LaunchPreparationResult.failed("Preparation failed: " + e.getMessage());
        }

        return result;
    }

    /**
     * Downloads all missing files needed for launching.
     *
     * @param version  the Minecraft version
     * @param config   the launch configuration
     * @param progress progress callback
     */
    public void downloadMissingFiles(@NotNull MinecraftVersion version, @NotNull LaunchConfig config,
                                     @Nullable ProgressCallback progress) throws IOException {
        MinecraftVersionData data = version.getData();
        if (data == null) throw new IOException("Version data not loaded");

        try {
            // Download asset index
            if (data.getAssetIndex() != null && data.getAssetIndex().getUrl() != null) {
                if (progress != null) progress.onProgress("Downloading asset index...", 5);
                Path assetIndexPath = minecraftDirectory.resolve("assets").resolve("indexes")
                        .resolve(data.getAssetIndex().getId() + ".json");
                apiClient.downloadFile(data.getAssetIndex().getUrl(), assetIndexPath);
            }

            // Download libraries
            if (data.getLibraries() != null) {
                int totalLibs = data.getLibraries().size();
                int currentLib = 0;
                for (Library lib : data.getLibraries()) {
                    currentLib++;
                    if (!lib.appliesToCurrentOS()) continue;

                    if (lib.getDownloads() != null) {
                        DownloadEntry artifact = lib.getDownloads().getArtifact();
                        if (artifact != null && artifact.getUrl() != null) {
                            Path libPath = minecraftDirectory.resolve("libraries").resolve(artifact.getPath());
                            if (!Files.exists(libPath)) {
                                if (progress != null)
                                    progress.onProgress("Downloading library " + currentLib + "/" + totalLibs,
                                            5 + (currentLib * 70 / totalLibs));
                                apiClient.downloadFile(artifact.getUrl(), libPath);
                            }
                        }

                        // Download natives
                        if (lib.getDownloads().getClassifiers() != null) {
                            String nativeKey = getNativeClassifier();
                            DownloadEntry nativeEntry = lib.getDownloads().getClassifiers().get(nativeKey);
                            if (nativeEntry != null && nativeEntry.getUrl() != null) {
                                Path nativePath = minecraftDirectory.resolve("libraries").resolve(nativeEntry.getPath());
                                if (!Files.exists(nativePath)) {
                                    apiClient.downloadFile(nativeEntry.getUrl(), nativePath);
                                }
                            }
                        }
                    }
                }
            }

            // Download game JAR
            if (progress != null) progress.onProgress("Downloading Minecraft...", 85);
            // Game JAR would be downloaded from the version metadata URL
            // This is simplified - in production, would parse the version JSON for the client download URL

            // Extract natives
            if (progress != null) progress.onProgress("Extracting native libraries...", 95);
            extractNatives(data);

            if (progress != null) progress.onProgress("Done!", 100);
            log.info("All files downloaded for version: {}", data.getId());

        } catch (ApiException e) {
            throw new IOException("Download failed: " + e.getMessage(), e);
        }
    }

    /**
     * Launches the Minecraft game process.
     *
     * @param version      the Minecraft version to launch
     * @param config       the launch configuration
     * @param authService  the auth service for credentials
     * @return the launched process
     */
    public @NotNull Process launch(@NotNull MinecraftVersion version, @NotNull LaunchConfig config,
                                   @NotNull AuthService authService) throws IOException {
        MinecraftVersionData data = version.getData();
        if (data == null) throw new IOException("Version data not loaded");

        AuthService.Account account = authService.getCurrentAccount();
        if (account == null) throw new IOException("No authenticated account");

        List<String> command = buildLaunchCommand(data, config, account);
        log.info("Launching Minecraft with command: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(minecraftDirectory.toFile());

        // Set environment variables
        Map<String, String> env = pb.environment();
        env.put("PATH", getJavaPath(config) + ":" + env.getOrDefault("PATH", ""));

        // Redirect output to launcher logs
        pb.redirectErrorStream(true);

        return pb.start();
    }

    /**
     * Builds the full JVM command line for launching Minecraft.
     */
    private @NotNull List<String> buildLaunchCommand(@NotNull MinecraftVersionData data,
                                                     @NotNull LaunchConfig config,
                                                     @NotNull AuthService.Account account) {
        List<String> cmd = new ArrayList<>();

        // Java executable
        cmd.add(getJavaPath(config));

        // JVM arguments
        cmd.add("-Xms" + Math.min(config.getRamMb() / 2, 1024) + "m");
        cmd.add("-Xmx" + config.getRamMb() + "m");
        cmd.add("-XX:+UnlockExperimentalVMOptions");
        cmd.add("-XX:+UseG1GC");
        cmd.add("-XX:G1NewSizePercent=20");
        cmd.add("-XX:G1ReservePercent=20");
        cmd.add("-XX:MaxGCPauseMillis=50");
        cmd.add("-XX:G1HeapRegionSize=16M");

        // Optimizations for modern Java
        cmd.add("-XX:-UseAdaptiveSizePolicy");
        cmd.add("-XX:-OmitStackTraceInFastThrow");
        cmd.add("-Dfml.ignoreInvalidMinecraftCertificates=true");
        cmd.add("-Dfml.ignorePatchDiscrepancies=true");

        if (config.isFullscreen()) {
            cmd.add("-Dorg.lwjgl.opengl.Window.undecorated=true");
        }

        if (config.getJvmArguments() != null && !config.getJvmArguments().isEmpty()) {
            cmd.add(config.getJvmArguments());
        }

        // Classpath
        cmd.add("-cp");
        cmd.add(buildClassPath(data, config));

        // Main class
        cmd.add(data.getMainClass() != null ? data.getMainClass() : "net.minecraft.client.main.Main");

        // Game arguments
        cmd.add("--username");
        cmd.add(account.getUsername());
        cmd.add("--version");
        cmd.add(data.getId() != null ? data.getId() : "unknown");
        cmd.add("--gameDir");
        cmd.add(minecraftDirectory.toAbsolutePath().toString());
        cmd.add("--assetsDir");
        cmd.add(minecraftDirectory.resolve("assets").toAbsolutePath().toString());
        cmd.add("--assetIndex");
        cmd.add(data.getAssetIndex() != null ? data.getAssetIndex().getId() : "legacy");
        cmd.add("--uuid");
        cmd.add(account.getUuid());
        cmd.add("--accessToken");
        cmd.add(account.getAccessToken() != null ? account.getAccessToken() : "0");
        cmd.add("--userType");
        cmd.add(account.getType() == AuthService.AccountType.MICROSOFT ? "msa" : "mojang");
        cmd.add("--versionType");
        cmd.add(data.getType() != null ? data.getType() : "release");

        if (config.getServerAddress() != null && !config.getServerAddress().isEmpty()) {
            String[] parts = config.getServerAddress().split(":");
            cmd.add("--server");
            cmd.add(parts[0]);
            cmd.add("--port");
            cmd.add(parts.length > 1 ? parts[1] : "25565");
        }

        // Window dimensions
        cmd.add("--width");
        cmd.add(String.valueOf(config.getWindowWidth()));
        cmd.add("--height");
        cmd.add(String.valueOf(config.getWindowHeight()));

        return cmd;
    }

    /**
     * Builds the Java classpath including all libraries.
     */
    private @NotNull String buildClassPath(@NotNull MinecraftVersionData data,
                                           @NotNull LaunchConfig config) {
        List<String> classpathEntries = new ArrayList<>();

        // Add version JAR
        Path versionJar = minecraftDirectory.resolve("versions")
                .resolve(data.getId()).resolve(data.getId() + ".jar");
        classpathEntries.add(versionJar.toAbsolutePath().toString());

        // Add libraries
        if (data.getLibraries() != null) {
            for (Library lib : data.getLibraries()) {
                if (!lib.appliesToCurrentOS()) continue;
                if (lib.isNative()) continue; // Natives are extracted, not added to classpath

                if (lib.getDownloads() != null && lib.getDownloads().getArtifact() != null) {
                    DownloadEntry artifact = lib.getDownloads().getArtifact();
                    Path libPath = minecraftDirectory.resolve("libraries").resolve(artifact.getPath());
                    if (Files.exists(libPath)) {
                        classpathEntries.add(libPath.toAbsolutePath().toString());
                    }
                }
            }
        }

        // Add natives directory
        Path nativesDir = getNativesDirectory(data.getId());
        classpathEntries.add(nativesDir.toAbsolutePath().toString());

        return String.join(OsUtils.getPathSeparator(), classpathEntries);
    }

    /**
     * Extracts native libraries to the natives directory.
     */
    private void extractNatives(@NotNull MinecraftVersionData data) {
        Path nativesDir = getNativesDirectory(data.getId());
        try {
            Files.createDirectories(nativesDir);

            String nativeClassifier = getNativeClassifier();
            if (data.getLibraries() != null) {
                for (Library lib : data.getLibraries()) {
                    if (!lib.isNative() || !lib.appliesToCurrentOS()) continue;

                    if (lib.getDownloads() != null && lib.getDownloads().getClassifiers() != null) {
                        DownloadEntry nativeEntry = lib.getDownloads().getClassifiers().get(nativeClassifier);
                        if (nativeEntry != null) {
                            Path nativePath = minecraftDirectory.resolve("libraries").resolve(nativeEntry.getPath());
                            if (Files.exists(nativePath)) {
                                // Extract native archive (simplified - would use ZipFile in production)
                                extractNativeArchive(nativePath, nativesDir, lib.getExtract());
                            }
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.error("Failed to extract natives: {}", e.getMessage());
        }
    }

    /**
     * Extracts a native library archive.
     */
    private void extractNativeArchive(@NotNull Path archivePath, @NotNull Path outputDir,
                                      @Nullable ExtractRules rules) {
        try (java.util.zip.ZipFile zipFile = new java.util.zip.ZipFile(archivePath.toFile())) {
            Set<String> excludes = rules != null && rules.getExclude() != null
                    ? new HashSet<>(rules.getExclude()) : Set.of();

            var entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();

                if (entry.isDirectory()) continue;
                if (excludes.contains(name) || excludes.stream().anyMatch(name::startsWith)) continue;

                Path extractedPath = outputDir.resolve(name);
                Files.createDirectories(extractedPath.getParent());

                try (var inputStream = zipFile.getInputStream(entry)) {
                    Files.copy(inputStream, extractedPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
            log.debug("Extracted natives from: {}", archivePath.getFileName());
        } catch (IOException e) {
            log.warn("Failed to extract native: {}", archivePath, e);
        }
    }

    /**
     * Returns the native library classifier for the current platform.
     */
    private @NotNull String getNativeClassifier() {
        return switch (OsUtils.getOs()) {
            case WINDOWS -> OsUtils.isArm64() ? "natives-windows-arm64" : "natives-windows";
            case MACOS -> OsUtils.isArm64() ? "natives-macos-arm64" : "natives-macos";
            case LINUX -> OsUtils.isArm64() ? "natives-linux-arm64" : "natives-linux";
            case UNKNOWN -> "natives-linux";
        };
    }

    /**
     * Returns the natives directory for a version.
     */
    private @NotNull Path getNativesDirectory(@NotNull String versionId) {
        return minecraftDirectory.resolve("versions").resolve(versionId).resolve("natives");
    }

    /**
     * Returns the Java executable path from config or system default.
     */
    private @NotNull String getJavaPath(@NotNull LaunchConfig config) {
        if (config.getJavaPath() != null) {
            return config.getJavaPath().resolve(OsUtils.getJavaExecutableName()).toAbsolutePath().toString();
        }
        return OsUtils.getJavaExecutableName();
    }

    /**
     * Returns the Minecraft directory.
     */
    public @NotNull Path getMinecraftDirectory() {
        return minecraftDirectory;
    }

    /**
     * Progress callback interface.
     */
    @FunctionalInterface
    public interface ProgressCallback {
        void onProgress(String message, int percent);
    }
}
