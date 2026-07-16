/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Mod management service providing mod installation, removal,
 * enable/disable toggle, search, and filtering functionality.
 * Supports Fabric, Forge, NeoForge, and Quilt mods.
 */

package com.freshlauncher.features.mods;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Manages Minecraft mods for the launcher.
 * Supports all major mod loaders (Fabric, Forge, NeoForge, Quilt).
 */
public class ModManager {

    private static final Logger log = LauncherLogger.create(ModManager.class);

    private final ApiClient apiClient;
    private final Path modsDirectory;
    private final List<Mod> modList = new CopyOnWriteArrayList<>();

    /**
     * Represents a single mod.
     */
    public static class Mod {
        private final String id;
        private final String name;
        private final String description;
        private final String version;
        private final String author;
        private final String loader;
        private final String fileName;
        private final Path filePath;
        private final long fileSize;
        private boolean enabled;
        private boolean hasUpdate;
        private @Nullable String updateVersion;
        private @Nullable String downloadUrl;
        private @Nullable String iconUrl;

        public Mod(@NotNull String id, @NotNull String name, @NotNull String description,
                   @NotNull String version, @NotNull String author, @NotNull String loader,
                   @NotNull Path filePath, boolean enabled) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.version = version;
            this.author = author;
            this.loader = loader;
            this.filePath = filePath;
            this.fileName = filePath.getFileName().toString();
            this.fileSize = getFileSize(filePath);
            this.enabled = enabled;
        }

        public @NotNull String getId() { return id; }
        public @NotNull String getName() { return name; }
        public @NotNull String getDescription() { return description; }
        public @NotNull String getVersion() { return version; }
        public @NotNull String getAuthor() { return author; }
        public @NotNull String getLoader() { return loader; }
        public @NotNull String getFileName() { return fileName; }
        public @NotNull Path getFilePath() { return filePath; }
        public long getFileSize() { return fileSize; }
        public boolean isEnabled() { return enabled; }
        public boolean hasUpdate() { return hasUpdate; }
        public @Nullable String getUpdateVersion() { return updateVersion; }
        public @Nullable String getDownloadUrl() { return downloadUrl; }
        public @Nullable String getIconUrl() { return iconUrl; }

        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public void setHasUpdate(boolean hasUpdate) { this.hasUpdate = hasUpdate; }
        public void setUpdateVersion(@Nullable String version) { this.updateVersion = version; }
        public void setDownloadUrl(@Nullable String url) { this.downloadUrl = url; }
        public void setIconUrl(@Nullable String url) { this.iconUrl = url; }

        public @NotNull String getFormattedSize() {
            if (fileSize < 1024) return fileSize + " B";
            if (fileSize < 1024 * 1024) return String.format("%.1f KB", fileSize / 1024.0);
            return String.format("%.1f MB", fileSize / (1024.0 * 1024.0));
        }

        private static long getFileSize(@NotNull Path path) {
            try { return Files.size(path); }
            catch (IOException e) { return 0; }
        }
    }

    /**
     * Creates a new ModManager.
     *
     * @param apiClient    the API client
     * @param modsDirectory the mods directory path
     */
    public ModManager(@NotNull ApiClient apiClient, @NotNull Path modsDirectory) {
        this.apiClient = apiClient;
        this.modsDirectory = modsDirectory;
    }

    /**
     * Scans the mods directory and loads all mods.
     *
     * @return list of detected mods
     */
    public @NotNull List<Mod> scanMods() {
        modList.clear();

        if (!Files.exists(modsDirectory)) {
            try {
                Files.createDirectories(modsDirectory);
            } catch (IOException e) {
                log.warn("Failed to create mods directory: {}", e.getMessage());
            }
            return List.of();
        }

        try (Stream<Path> files = Files.list(modsDirectory)) {
            files.filter(path -> path.toString().toLowerCase().endsWith(".jar"))
                    .forEach(this::addModFromFile);
        } catch (IOException e) {
            log.warn("Failed to scan mods directory: {}", e.getMessage());
        }

        log.info("Scanned {} mods", modList.size());
        return Collections.unmodifiableList(modList);
    }

    /**
     * Attempts to parse mod metadata from a JAR file.
     */
    private void addModFromFile(@NotNull Path jarPath) {
        try {
            String id = jarPath.getFileName().toString().replace(".jar", "");
            String name = id;
            String version = "unknown";
            String author = "unknown";
            String loader = "unknown";
            String description = "";

            // Read fabric.mod.json or mods.toml from JAR
            try (var jarFile = new java.util.jar.JarFile(jarPath.toFile())) {
                // Fabric
                var fabricEntry = jarFile.getJarEntry("fabric.mod.json");
                if (fabricEntry != null) {
                    try (var is = jarFile.getInputStream(fabricEntry)) {
                        String content = new String(is.readAllBytes());
                        JsonObject json = JsonUtils.parseObject(content);
                        if (json.has("name")) name = json.get("name").getAsString();
                        if (json.has("version")) version = json.get("version").getAsString();
                        if (json.has("description")) description = json.get("description").getAsString();
                        loader = "fabric";
                    }
                }

                // Forge/NeoForge
                var tomlEntry = jarFile.getJarEntry("META-INF/mods.toml");
                if (tomlEntry == null) tomlEntry = jarFile.getJarEntry("META-INF/neoforge.mods.toml");
                if (tomlEntry != null) {
                    try (var is = jarFile.getInputStream(tomlEntry)) {
                        String content = new String(is.readAllBytes());
                        // Simple TOML parsing for mod metadata
                        if (content.contains("modLoader") && content.contains("forge")) {
                            loader = content.contains("neoforge") ? "neoforge" : "forge";
                        }
                        // Extract name, version from TOML
                        for (String line : content.split("\n")) {
                            line = line.trim();
                            if (line.startsWith("displayName=")) {
                                name = line.split("=", 2)[1].replace("\"", "").trim();
                            } else if (line.startsWith("version=")) {
                                version = line.split("=", 2)[1].replace("\"", "").trim();
                            } else if (line.startsWith("description=")) {
                                description = line.split("=", 2)[1].replace("\"", "").trim();
                            } else if (line.startsWith("authors=")) {
                                author = line.split("=", 2)[1].replace("\"", "").trim();
                            }
                        }
                    }
                }

                // Quilt
                var quiltEntry = jarFile.getJarEntry("quilt.mod.json");
                if (quiltEntry != null) {
                    try (var is = jarFile.getInputStream(quiltEntry)) {
                        String content = new String(is.readAllBytes());
                        JsonObject json = JsonUtils.parseObject(content);
                        if (json.has("quilt_loader")) {
                            var loaderJson = json.getAsJsonObject("quilt_loader");
                            if (loaderJson.has("name")) name = loaderJson.get("name").getAsString();
                            if (loaderJson.has("version")) version = loaderJson.get("version").getAsString();
                            if (loaderJson.has("description")) description = loaderJson.get("description").getAsString();
                            loader = "quilt";
                        }
                    }
                }
            }

            // Extract author from path or metadata
            if (name.contains("-")) {
                String[] parts = name.split("-");
                if (parts.length > 1 && parts[parts.length - 1].matches("\\d+\\.\\d+.*")) {
                    name = parts[0];
                }
            }

            Mod mod = new Mod(id, name, description, version, author, loader, jarPath, true);
            modList.add(mod);
            log.debug("Found mod: {} v{} ({})", name, version, loader);

        } catch (Exception e) {
            log.warn("Failed to parse mod from: {} - {}", jarPath.getFileName(), e.getMessage());
            // Add as unknown mod
            String name = jarPath.getFileName().toString().replace(".jar", "");
            modList.add(new Mod(name, name, "", "unknown", "unknown", "unknown", jarPath, true));
        }
    }

    /**
     * Installs a mod from a URL.
     *
     * @param modName     the mod name
     * @param downloadUrl the download URL
     * @return the installed mod
     */
    public @NotNull CompletableFuture<Mod> installMod(@NotNull String modName,
                                                      @NotNull String downloadUrl) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Path modPath = modsDirectory.resolve(modName + ".jar");
                apiClient.downloadFile(downloadUrl, modPath);
                log.info("Installed mod: {}", modName);

                // Add to the mod list
                Mod mod = new Mod(modName, modName, "", "unknown", "unknown", "unknown", modPath, true);
                modList.add(mod);
                return mod;

            } catch (Exception e) {
                throw new RuntimeException("Failed to install mod: " + modName, e);
            }
        });
    }

    /**
     * Deletes a mod from the filesystem.
     *
     * @param mod the mod to delete
     */
    public void deleteMod(@NotNull Mod mod) {
        try {
            Files.deleteIfExists(mod.getFilePath());
            modList.remove(mod);
            log.info("Deleted mod: {}", mod.getName());
        } catch (IOException e) {
            log.error("Failed to delete mod: {}", mod.getName(), e);
        }
    }

    /**
     * Enables or disables a mod by renaming the file.
     * Disabled mods get a .disabled extension.
     *
     * @param mod     the mod
     * @param enabled whether to enable or disable
     */
    public void setModEnabled(@NotNull Mod mod, boolean enabled) {
        try {
            Path source = mod.getFilePath();
            Path target;

            if (enabled && source.toString().endsWith(".disabled")) {
                // Enable: remove .disabled extension
                String newName = source.getFileName().toString()
                        .replace(".disabled", "");
                target = source.resolveSibling(newName);
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            } else if (!enabled && !source.toString().endsWith(".disabled")) {
                // Disable: add .disabled extension
                target = source.resolveSibling(source.getFileName() + ".disabled");
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            } else {
                return;
            }

            // Update the mod object
            // Since we can't modify the final fields, we need to recreate
            modList.remove(mod);
            Mod updatedMod = new Mod(mod.getId(), mod.getName(), mod.getDescription(),
                    mod.getVersion(), mod.getAuthor(), mod.getLoader(), target, enabled);
            modList.add(updatedMod);

            log.info("{} mod: {}", enabled ? "Enabled" : "Disabled", mod.getName());

        } catch (IOException e) {
            log.error("Failed to toggle mod: {}", mod.getName(), e);
        }
    }

    /**
     * Checks for mod updates from a remote API.
     */
    public void checkForUpdates() {
        try {
            String response = apiClient.get(Constants.API_MODS_ENDPOINT + "/updates");
            JsonObject json = JsonUtils.parseObject(response);

            if (json.get("success").getAsBoolean()) {
                var modsArray = json.getAsJsonArray("data");
                for (var element : modsArray) {
                    JsonObject modJson = element.getAsJsonObject();
                    String modId = modJson.get("id").getAsString();
                    String latestVersion = modJson.get("latestVersion").getAsString();
                    String downloadUrl = modJson.has("downloadUrl") ?
                            modJson.get("downloadUrl").getAsString() : null;

                    for (Mod mod : modList) {
                        if (mod.getId().equals(modId) && !mod.getVersion().equals(latestVersion)) {
                            mod.setHasUpdate(true);
                            mod.setUpdateVersion(latestVersion);
                            mod.setDownloadUrl(downloadUrl);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to check for mod updates: {}", e.getMessage());
        }
    }

    /**
     * Updates a mod by downloading the latest version.
     *
     * @param mod the mod to update
     */
    public void updateMod(@NotNull Mod mod) {
        if (mod.getDownloadUrl() == null) return;

        try {
            Path oldPath = mod.getFilePath();
            String fileName = oldPath.getFileName().toString();

            // Download new version
            Path tempPath = oldPath.resolveSibling("temp_" + fileName);
            apiClient.downloadFile(mod.getDownloadUrl(), tempPath);

            // Replace old file
            Files.deleteIfExists(oldPath);
            Files.move(tempPath, oldPath, StandardCopyOption.REPLACE_EXISTING);

            // Refresh mod data
            modList.remove(mod);
            Mod updatedMod = new Mod(mod.getId(), mod.getName(), mod.getDescription(),
                    mod.getUpdateVersion() != null ? mod.getUpdateVersion() : mod.getVersion(),
                    mod.getAuthor(), mod.getLoader(), oldPath, mod.isEnabled());
            modList.add(updatedMod);

            log.info("Updated mod: {} -> {}", mod.getName(), mod.getUpdateVersion());

        } catch (Exception e) {
            log.error("Failed to update mod: {}", mod.getName(), e);
        }
    }

    /**
     * Searches mods by name or description.
     *
     * @param query the search query
     * @return filtered mod list
     */
    public @NotNull List<Mod> searchMods(@NotNull String query) {
        if (query.isEmpty()) return Collections.unmodifiableList(modList);
        String lowerQuery = query.toLowerCase(Locale.ROOT);

        return modList.stream()
                .filter(mod -> mod.getName().toLowerCase(Locale.ROOT).contains(lowerQuery) ||
                        mod.getDescription().toLowerCase(Locale.ROOT).contains(lowerQuery) ||
                        mod.getAuthor().toLowerCase(Locale.ROOT).contains(lowerQuery))
                .collect(Collectors.toList());
    }

    /**
     * Filters mods by loader type.
     *
     * @param loader the loader to filter by
     * @return filtered mod list
     */
    public @NotNull List<Mod> filterByLoader(@NotNull String loader) {
        if (loader.isEmpty() || loader.equals("all")) return Collections.unmodifiableList(modList);
        return modList.stream()
                .filter(mod -> mod.getLoader().equalsIgnoreCase(loader))
                .collect(Collectors.toList());
    }

    /**
     * Returns all loaded mods.
     *
     * @return mod list
     */
    public @NotNull List<Mod> getMods() {
        return Collections.unmodifiableList(modList);
    }

    /**
     * Returns the mods directory.
     */
    public @NotNull Path getModsDirectory() {
        return modsDirectory;
    }
}
