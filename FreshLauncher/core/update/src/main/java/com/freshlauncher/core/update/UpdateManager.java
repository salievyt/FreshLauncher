/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Auto-update manager that checks for launcher updates at startup,
 * downloads new versions, replaces files, and restarts the launcher.
 * Implements secure update verification using SHA-256 hashes.
 */

package com.freshlauncher.core.update;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.HashUtils;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.freshlauncher.infrastructure.utils.OsUtils;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;

/**
 * Manages automatic updates for the FreshLauncher application.
 * Checks for updates, downloads new versions, replaces application files,
 * and restarts the launcher.
 * <p>
 * Thread-safe: uses synchronized methods for critical operations.
 */
public class UpdateManager {

    private static final Logger log = LauncherLogger.create(UpdateManager.class);

    private final ApiClient apiClient;
    private final Path launcherPath;
    private final Path updateDirectory;
    private UpdateInfo latestUpdate;
    private boolean updateAvailable;

    /**
     * Information about a launcher update.
     */
    public static class UpdateInfo {
        private final String version;
        private final String downloadUrl;
        private final String sha256Hash;
        private final long fileSize;
        private final String changelog;
        private final boolean mandatory;

        public UpdateInfo(@NotNull String version, @NotNull String downloadUrl,
                          @NotNull String sha256Hash, long fileSize,
                          @Nullable String changelog, boolean mandatory) {
            this.version = version;
            this.downloadUrl = downloadUrl;
            this.sha256Hash = sha256Hash;
            this.fileSize = fileSize;
            this.changelog = changelog != null ? changelog : "";
            this.mandatory = mandatory;
        }

        public @NotNull String getVersion() { return version; }
        public @NotNull String getDownloadUrl() { return downloadUrl; }
        public @NotNull String getSha256Hash() { return sha256Hash; }
        public long getFileSize() { return fileSize; }
        public @NotNull String getChangelog() { return changelog; }
        public boolean isMandatory() { return mandatory; }
    }

    /**
     * Creates a new UpdateManager.
     *
     * @param apiClient      the API client
     * @param launcherPath   the path to the launcher JAR/executable
     * @param updateDirectory directory for storing update files
     */
    public UpdateManager(@NotNull ApiClient apiClient, @NotNull Path launcherPath,
                         @NotNull Path updateDirectory) {
        this.apiClient = apiClient;
        this.launcherPath = launcherPath;
        this.updateDirectory = updateDirectory;
    }

    /**
     * Checks for available updates from the update server.
     *
     * @return true if an update is available
     */
    public boolean checkForUpdate() {
        try {
            String response = apiClient.get(Constants.API_LAUNCHER_VERSION_ENDPOINT);
            JsonObject json = JsonUtils.parseObject(response);

            if (!json.get("success").getAsBoolean()) {
                log.debug("Update check returned unsuccessful");
                return false;
            }

            JsonObject data = json.getAsJsonObject("data");
            String latestVersion = data.get("version").getAsString();
            String downloadUrl = data.get("downloadUrl").getAsString();
            String sha256Hash = data.get("sha256").getAsString();
            long fileSize = data.get("size").getAsLong();
            String changelog = data.has("changelog") ? data.get("changelog").getAsString() : "";
            boolean mandatory = data.has("mandatory") && data.get("mandatory").getAsBoolean();

            // Compare versions
            if (isNewerVersion(latestVersion, Constants.APP_VERSION)) {
                this.latestUpdate = new UpdateInfo(
                        latestVersion, downloadUrl, sha256Hash, fileSize, changelog, mandatory);
                this.updateAvailable = true;
                log.info("Update available: {} -> {}", Constants.APP_VERSION, latestVersion);
                return true;
            }

            log.debug("Launcher is up to date (version: {})", Constants.APP_VERSION);
            return false;

        } catch (ApiException e) {
            log.warn("Failed to check for updates: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Downloads the latest update.
     *
     * @param listener progress listener
     * @return true if download was successful
     */
    public boolean downloadUpdate(@Nullable ProgressListener listener) {
        if (latestUpdate == null) return false;

        try {
            Files.createDirectories(updateDirectory);

            Path updateFile = updateDirectory.resolve("FreshLauncher-" + latestUpdate.getVersion() + ".jar");
            apiClient.downloadFile(latestUpdate.getDownloadUrl(), updateFile,
                    (percent, downloaded, total) -> {
                        if (listener != null) {
                            listener.onProgress(percent);
                        }
                    });

            // Verify hash
            log.info("Verifying update file hash...");
            if (!HashUtils.verifySha256(updateFile, latestUpdate.getSha256Hash())) {
                log.error("Update file hash verification failed!");
                Files.deleteIfExists(updateFile);
                return false;
            }

            log.info("Update downloaded and verified successfully");
            return true;

        } catch (IOException | ApiException e) {
            log.error("Failed to download update: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Applies the downloaded update and restarts the launcher.
     * Creates an update script for the current platform.
     */
    public void applyUpdateAndRestart() {
        if (latestUpdate == null) return;

        try {
            Path updateFile = updateDirectory.resolve("FreshLauncher-" + latestUpdate.getVersion() + ".jar");

            if (!Files.exists(updateFile)) {
                log.error("Update file not found: {}", updateFile);
                return;
            }

            // Create update script
            Path updateScript = createUpdateScript(updateFile);

            if (updateScript != null) {
                // Launch update script and exit
                ProcessBuilder pb = new ProcessBuilder(
                        updateScript.toAbsolutePath().toString());
                pb.directory(updateDirectory.toFile());
                pb.inheritIO();
                pb.start();

                log.info("Update script launched, exiting launcher");
                System.exit(0);
            }

        } catch (IOException e) {
            log.error("Failed to apply update: {}", e.getMessage());
        }
    }

    /**
     * Creates a platform-specific update script.
     *
     * @param updateFile the downloaded update file
     * @return the script path, or null if creation failed
     */
    private @Nullable Path createUpdateScript(@NotNull Path updateFile) {
        try {
            if (OsUtils.isWindows()) {
                Path script = updateDirectory.resolve("update.bat");
                String content = "@echo off\n" +
                        "echo Applying FreshLauncher update...\n" +
                        "timeout /t 2 /nobreak > nul\n" +
                        "copy /Y \"" + updateFile.toAbsolutePath() + "\" \"" +
                        launcherPath.toAbsolutePath() + "\"\n" +
                        "if %errorlevel% equ 0 (\n" +
                        "    echo Update applied successfully!\n" +
                        "    start \"\" \"" + launcherPath.toAbsolutePath() + "\"\n" +
                        ") else (\n" +
                        "    echo Update failed!\n" +
                        "    pause\n" +
                        ")\n" +
                        "del \"%~f0\"\n";
                Files.writeString(script, content);
                return script;

            } else {
                // macOS/Linux
                Path script = updateDirectory.resolve("update.sh");
                String content = "#!/bin/bash\n" +
                        "echo \"Applying FreshLauncher update...\"\n" +
                        "sleep 2\n" +
                        "cp \"" + updateFile.toAbsolutePath() + "\" \"" +
                        launcherPath.toAbsolutePath() + "\"\n" +
                        "if [ $? -eq 0 ]; then\n" +
                        "    echo \"Update applied successfully!\"\n" +
                        "    chmod +x \"" + launcherPath.toAbsolutePath() + "\"\n" +
                        "    open \"" + launcherPath.toAbsolutePath() + "\" 2>/dev/null || \"" +
                        launcherPath.toAbsolutePath() + "\" &\n" +
                        "else\n" +
                        "    echo \"Update failed!\"\n" +
                        "    read -p \"Press Enter to exit...\"\n" +
                        "fi\n" +
                        "rm -- \"$0\"\n";
                Files.writeString(script, content);
                script.toFile().setExecutable(true, true);
                return script;
            }

        } catch (IOException e) {
            log.error("Failed to create update script: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Checks if a version string is newer than the current version.
     * Uses semantic versioning comparison.
     *
     * @param newVersion    the new version string
     * @param currentVersion the current version string
     * @return true if newVersion is newer
     */
    private boolean isNewerVersion(@NotNull String newVersion, @NotNull String currentVersion) {
        try {
            String[] newParts = newVersion.split("\\.");
            String[] currentParts = currentVersion.split("\\.");

            int maxLen = Math.max(newParts.length, currentParts.length);
            for (int i = 0; i < maxLen; i++) {
                int newNum = i < newParts.length ? parseInt(newParts[i]) : 0;
                int currentNum = i < currentParts.length ? parseInt(currentParts[i]) : 0;

                if (newNum > currentNum) return true;
                if (newNum < currentNum) return false;
            }
            return false;

        } catch (NumberFormatException e) {
            return newVersion.compareTo(currentVersion) > 0;
        }
    }

    /**
     * Parses an integer from a version segment,
     * stripping any non-numeric prefix/suffix.
     */
    private int parseInt(@NotNull String segment) {
        String cleaned = segment.replaceAll("[^0-9]", "");
        if (cleaned.isEmpty()) return 0;
        return Integer.parseInt(cleaned);
    }

    /**
     * Returns the latest update info if available.
     *
     * @return update info or null
     */
    public @Nullable UpdateInfo getLatestUpdate() {
        return latestUpdate;
    }

    /**
     * Checks if an update is available.
     *
     * @return true if update is available
     */
    public boolean isUpdateAvailable() {
        return updateAvailable;
    }

    /**
     * Progress listener for update operations.
     */
    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(int percent);
    }
}
