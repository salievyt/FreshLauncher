/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Build/modpack manager providing management of curated game builds.
 * Supports multiple build types: Survival, SkyBlock, Creative, MiniGames, PvP.
 * Each build is stored separately with its own mods, configs, and settings.
 */

package com.freshlauncher.features.builds;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.freshlauncher.infrastructure.utils.OsUtils;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages game builds (modpacks) for the launcher.
 * Each build is a complete game configuration with version, mods,
 * resource packs, and custom settings.
 */
public class BuildManager {

    private static final Logger log = LauncherLogger.create(BuildManager.class);

    private final ApiClient apiClient;
    private final Path buildsDirectory;
    private final List<GameBuild> buildList = new CopyOnWriteArrayList<>();

    /**
     * Type of game build.
     */
    public enum BuildType {
        @SerializedName("survival")
        SURVIVAL,
        @SerializedName("skyblock")
        SKYBLOCK,
        @SerializedName("creative")
        CREATIVE,
        @SerializedName("minigames")
        MINIGAMES,
        @SerializedName("pvp")
        PVP,
        @SerializedName("custom")
        CUSTOM
    }

    /**
     * Represents a game build configuration.
     */
    public static class GameBuild {
        private final String id;
        private final String name;
        private final String description;
        private final BuildType type;
        private final String minecraftVersion;
        private final String loader;
        private final String loaderVersion;
        private final String version;
        private final String author;
        private final @Nullable String iconUrl;
        private final @Nullable String bannerUrl;
        private final Instant createdAt;
        private final Instant updatedAt;
        private final List<String> mods;
        private final List<String> resourcePacks;
        private final List<String> shaderPacks;
        private final int downloadCount;
        private final boolean installed;
        private final Path buildDirectory;

        public GameBuild(@NotNull String id, @NotNull String name, @NotNull String description,
                         @NotNull BuildType type, @NotNull String minecraftVersion,
                         @NotNull String loader, @NotNull String loaderVersion,
                         @NotNull String version, @NotNull String author,
                         @Nullable String iconUrl, @Nullable String bannerUrl,
                         @NotNull Instant createdAt, @NotNull Instant updatedAt,
                         @NotNull List<String> mods, @NotNull List<String> resourcePacks,
                         @NotNull List<String> shaderPacks, int downloadCount,
                         boolean installed, @NotNull Path buildDirectory) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.type = type;
            this.minecraftVersion = minecraftVersion;
            this.loader = loader;
            this.loaderVersion = loaderVersion;
            this.version = version;
            this.author = author;
            this.iconUrl = iconUrl;
            this.bannerUrl = bannerUrl;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.mods = mods;
            this.resourcePacks = resourcePacks;
            this.shaderPacks = shaderPacks;
            this.downloadCount = downloadCount;
            this.installed = installed;
            this.buildDirectory = buildDirectory;
        }

        public @NotNull String getId() { return id; }
        public @NotNull String getName() { return name; }
        public @NotNull String getDescription() { return description; }
        public @NotNull BuildType getType() { return type; }
        public @NotNull String getMinecraftVersion() { return minecraftVersion; }
        public @NotNull String getLoader() { return loader; }
        public @NotNull String getVersion() { return version; }
        public @NotNull String getAuthor() { return author; }
        public @Nullable String getIconUrl() { return iconUrl; }
        public @Nullable String getBannerUrl() { return bannerUrl; }
        public @NotNull Instant getCreatedAt() { return createdAt; }
        public @NotNull Instant getUpdatedAt() { return updatedAt; }
        public @NotNull List<String> getMods() { return mods; }
        public @NotNull List<String> getResourcePacks() { return resourcePacks; }
        public @NotNull List<String> getShaderPacks() { return shaderPacks; }
        public int getDownloadCount() { return downloadCount; }
        public boolean isInstalled() { return installed; }
        public @NotNull Path getBuildDirectory() { return buildDirectory; }

        public @NotNull String getTypeDisplayName() {
            return switch (type) {
                case SURVIVAL -> "Survival";
                case SKYBLOCK -> "SkyBlock";
                case CREATIVE -> "Creative";
                case MINIGAMES -> "MiniGames";
                case PVP -> "PvP";
                case CUSTOM -> "Custom";
            };
        }
    }

    /**
     * Creates a new BuildManager.
     */
    public BuildManager(@NotNull ApiClient apiClient, @NotNull Path buildsDirectory) {
        this.apiClient = apiClient;
        this.buildsDirectory = buildsDirectory;
    }

    /**
     * Fetches available builds from the API.
     *
     * @return list of available builds
     */
    public @NotNull List<GameBuild> fetchBuilds() {
        try {
            String response = apiClient.get(Constants.API_BUILDS_ENDPOINT);
            JsonObject json = JsonUtils.parseObject(response);

            if (!json.get("success").getAsBoolean()) {
                log.warn("Builds API returned unsuccessful");
                return List.of();
            }

            var dataArray = json.getAsJsonArray("data");
            List<GameBuild> builds = new ArrayList<>();

            for (var element : dataArray) {
                JsonObject item = element.getAsJsonObject();
                GameBuild build = parseBuild(item);
                if (build != null) builds.add(build);
            }

            buildList.clear();
            buildList.addAll(builds);
            log.info("Fetched {} builds", builds.size());
            return Collections.unmodifiableList(builds);

        } catch (ApiException e) {
            log.warn("Failed to fetch builds: {}", e.getMessage());
            return scanInstalledBuilds();
        }
    }

    /**
     * Scans locally installed builds.
     *
     * @return list of installed builds
     */
    public @NotNull List<GameBuild> scanInstalledBuilds() {
        List<GameBuild> installedBuilds = new ArrayList<>();

        if (!Files.exists(buildsDirectory)) return List.of();

        try (var dirs = Files.list(buildsDirectory)) {
            dirs.filter(Files::isDirectory).forEach(buildDir -> {
                Path metaFile = buildDir.resolve("build.json");
                if (Files.exists(metaFile)) {
                    try {
                        String content = Files.readString(metaFile);
                        JsonObject json = JsonUtils.parseObject(content);
                        GameBuild build = parseBuild(json);
                        if (build != null) installedBuilds.add(build);
                    } catch (IOException e) {
                        log.warn("Failed to read build metadata: {}", buildDir);
                    }
                }
            });
        } catch (IOException e) {
            log.warn("Failed to scan builds: {}", e.getMessage());
        }

        return installedBuilds;
    }

    /**
     * Installs a build from the API.
     *
     * @param buildId the build ID to install
     * @return the installed build
     */
    public @NotNull CompletableFuture<GameBuild> installBuild(@NotNull String buildId) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String response = apiClient.get(Constants.API_BUILDS_ENDPOINT + "/" + buildId + "/download");
                JsonObject json = JsonUtils.parseObject(response);

                if (!json.get("success").getAsBoolean()) {
                    throw new RuntimeException("Failed to get build download info");
                }

                JsonObject data = json.getAsJsonObject("data");
                String downloadUrl = data.get("downloadUrl").getAsString();
                String buildName = data.get("name").getAsString();

                // Download build archive
                Path tempFile = buildsDirectory.resolve(buildId + ".zip");
                apiClient.downloadFile(downloadUrl, tempFile);

                // Extract to build directory
                Path buildDir = buildsDirectory.resolve(buildId);
                Files.createDirectories(buildDir);
                extractBuildArchive(tempFile, buildDir);

                // Cleanup
                Files.deleteIfExists(tempFile);

                log.info("Installed build: {}", buildName);
                return fetchBuildById(buildId);

            } catch (Exception e) {
                throw new RuntimeException("Failed to install build: " + buildId, e);
            }
        });
    }

    /**
     * Deletes an installed build.
     */
    public void deleteBuild(@NotNull String buildId) {
        Path buildDir = buildsDirectory.resolve(buildId);
        try {
            try (var files = Files.walk(buildDir)) {
                files.sorted(Comparator.reverseOrder())
                        .forEach(file -> {
                            try { Files.deleteIfExists(file); }
                            catch (IOException e) { log.warn("Failed to delete: {}", file); }
                        });
            }
            log.info("Deleted build: {}", buildId);
        } catch (IOException e) {
            log.error("Failed to delete build: {}", buildId, e);
        }
    }

    /**
     * Extracts a build archive to the destination.
     */
    private void extractBuildArchive(@NotNull Path archive, @NotNull Path dest) throws IOException {
        try (var zipFile = new java.util.zip.ZipFile(archive.toFile())) {
            var entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                Path extractedPath = dest.resolve(entry.getName());

                if (entry.isDirectory()) {
                    Files.createDirectories(extractedPath);
                } else {
                    Files.createDirectories(extractedPath.getParent());
                    try (var is = zipFile.getInputStream(entry)) {
                        Files.copy(is, extractedPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
    }

    /**
     * Parses a GameBuild from JSON data.
     */
    private @Nullable GameBuild parseBuild(@NotNull JsonObject json) {
        try {
            String id = json.get("id").getAsString();
            String name = json.get("name").getAsString();
            String description = json.has("description") ? json.get("description").getAsString() : "";
            BuildType type = json.has("type") ?
                    BuildType.valueOf(json.get("type").getAsString().toUpperCase()) : BuildType.CUSTOM;
            String mcVersion = json.get("minecraftVersion").getAsString();
            String loader = json.has("loader") ? json.get("loader").getAsString() : "vanilla";
            String loaderVersion = json.has("loaderVersion") ? json.get("loaderVersion").getAsString() : "";
            String version = json.get("version").getAsString();
            String author = json.has("author") ? json.get("author").getAsString() : "FreshLauncher";
            String iconUrl = json.has("iconUrl") ? json.get("iconUrl").getAsString() : null;
            String bannerUrl = json.has("bannerUrl") ? json.get("bannerUrl").getAsString() : null;
            Instant createdAt = json.has("createdAt") ?
                    Instant.parse(json.get("createdAt").getAsString()) : Instant.now();
            Instant updatedAt = json.has("updatedAt") ?
                    Instant.parse(json.get("updatedAt").getAsString()) : Instant.now();
            List<String> mods = json.has("mods") ?
                    JsonUtils.fromJson(json.get("mods").toString(), List.class) : List.of();
            List<String> resourcePacks = json.has("resourcePacks") ?
                    JsonUtils.fromJson(json.get("resourcePacks").toString(), List.class) : List.of();
            List<String> shaderPacks = json.has("shaderPacks") ?
                    JsonUtils.fromJson(json.get("shaderPacks").toString(), List.class) : List.of();
            int downloadCount = json.has("downloadCount") ? json.get("downloadCount").getAsInt() : 0;

            Path buildDir = buildsDirectory.resolve(id);
            boolean installed = Files.exists(buildDir) && Files.exists(buildDir.resolve("build.json"));

            return new GameBuild(id, name, description, type, mcVersion, loader, loaderVersion,
                    version, author, iconUrl, bannerUrl, createdAt, updatedAt,
                    mods, resourcePacks, shaderPacks, downloadCount, installed, buildDir);

        } catch (Exception e) {
            log.warn("Failed to parse build: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Fetches a single build by ID.
     */
    private @Nullable GameBuild fetchBuildById(@NotNull String buildId) {
        try {
            String response = apiClient.get(Constants.API_BUILDS_ENDPOINT + "/" + buildId);
            JsonObject json = JsonUtils.parseObject(response);
            if (json.get("success").getAsBoolean()) {
                return parseBuild(json.getAsJsonObject("data"));
            }
        } catch (Exception e) {
            log.warn("Failed to fetch build {}: {}", buildId, e.getMessage());
        }
        return null;
    }

    /**
     * Returns all known builds.
     */
    public @NotNull List<GameBuild> getBuilds() {
        return Collections.unmodifiableList(buildList);
    }

    /**
     * Returns builds of a specific type.
     */
    public @NotNull List<GameBuild> getBuildsByType(@NotNull BuildType type) {
        return buildList.stream()
                .filter(b -> b.getType() == type)
                .toList();
    }
}
