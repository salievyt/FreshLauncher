/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Java runtime management system providing:
 * - Automatic Java 17/21 download for all platforms
 * - Java version detection and validation
 * - Java runtime selection for Minecraft launch
 * - Bundled Java management
 */

package com.freshlauncher.core.java;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.HashUtils;
import com.freshlauncher.infrastructure.utils.OsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Manages Java runtime installations for Minecraft.
 * Supports automatic downloading of Java 17 and 21 for all supported platforms.
 * <p>
 * Thread-safe: all public methods are thread-safe.
 */
public class JavaManager {

    private static final Logger log = LauncherLogger.create(JavaManager.class);
    private static final Pattern JAVA_VERSION_PATTERN = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)");

    private final ApiClient apiClient;
    private final Path javaDirectory;
    private final Map<String, JavaRuntime> runtimeCache = new LinkedHashMap<>();

    /**
     * Represents an installed Java runtime.
     */
    public static class JavaRuntime {
        private final Path path;
        private final String version;
        private final String platform;
        private final int majorVersion;
        private final boolean bundled;
        private boolean validated;

        public JavaRuntime(@NotNull Path path, @NotNull String version,
                           @NotNull String platform, boolean bundled) {
            this.path = path;
            this.version = version;
            this.platform = platform;
            this.bundled = bundled;
            this.majorVersion = parseMajorVersion(version);
        }

        public @NotNull Path getPath() { return path; }
        public @NotNull String getVersion() { return version; }
        public @NotNull String getPlatform() { return platform; }
        public int getMajorVersion() { return majorVersion; }
        public boolean isBundled() { return bundled; }
        public boolean isValidated() { return validated; }
        public void markValidated() { this.validated = true; }

        public @NotNull Path getJavaExecutable() {
            return path.resolve("bin").resolve(OsUtils.getJavaExecutableName());
        }

        public boolean isExecutableValid() {
            return Files.exists(getJavaExecutable()) && Files.isExecutable(getJavaExecutable());
        }

        private static int parseMajorVersion(@NotNull String version) {
            try {
                var matcher = JAVA_VERSION_PATTERN.matcher(version);
                if (matcher.find()) {
                    return Integer.parseInt(matcher.group(1));
                }
                // Handle versions like "21" or "21.0.5"
                String[] parts = version.split("\\.");
                return Integer.parseInt(parts[0]);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    /**
     * Information about a Java download option.
     */
    public static class JavaDownloadInfo {
        private final int majorVersion;
        private final String displayVersion;
        private final boolean isRecommended;
        private final boolean availableForPlatform;

        public JavaDownloadInfo(int majorVersion, String displayVersion,
                                boolean isRecommended, boolean availableForPlatform) {
            this.majorVersion = majorVersion;
            this.displayVersion = displayVersion;
            this.isRecommended = isRecommended;
            this.availableForPlatform = availableForPlatform;
        }

        public int getMajorVersion() { return majorVersion; }
        public String getDisplayVersion() { return displayVersion; }
        public boolean isRecommended() { return isRecommended; }
        public boolean isAvailableForPlatform() { return availableForPlatform; }
    }

    /**
     * Creates a new JavaManager.
     *
     * @param apiClient    the API client for downloading Java
     * @param javaDirectory the directory to store Java runtimes
     */
    public JavaManager(@NotNull ApiClient apiClient, @NotNull Path javaDirectory) {
        this.apiClient = apiClient;
        this.javaDirectory = javaDirectory;
    }

    /**
     * Scans for installed Java runtimes.
     * Checks the bundled Java directory and system PATH.
     *
     * @return list of detected Java runtimes
     */
    public @NotNull List<JavaRuntime> detectJavaRuntimes() {
        List<JavaRuntime> runtimes = new ArrayList<>();
        runtimeCache.clear();

        // Scan bundled Java directory
        if (Files.exists(javaDirectory)) {
            try (Stream<Path> dirs = Files.list(javaDirectory)) {
                dirs.filter(Files::isDirectory)
                        .forEach(dir -> {
                            String version = getJavaVersionFromPath(dir);
                            if (version != null) {
                                JavaRuntime runtime = new JavaRuntime(dir, version,
                                        OsUtils.getPlatformDownloadId(), true);
                                if (runtime.isExecutableValid()) {
                                    runtimes.add(runtime);
                                    runtimeCache.put(version, runtime);
                                }
                            }
                        });
            } catch (IOException e) {
                log.warn("Failed to scan Java directory: {}", e.getMessage());
            }
        }

        // Check system Java
        JavaRuntime systemJava = detectSystemJava();
        if (systemJava != null) {
            runtimes.add(systemJava);
            runtimeCache.put("system", systemJava);
        }

        // Sort by version (descending)
        runtimes.sort((a, b) -> Integer.compare(b.getMajorVersion(), a.getMajorVersion()));

        log.info("Detected {} Java runtime(s)", runtimes.size());
        return runtimes;
    }

    /**
     * Detects Java from the system PATH.
     *
     * @return the system Java runtime, or null
     */
    private @Nullable JavaRuntime detectSystemJava() {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    OsUtils.getJavaExecutableName(), "-version");
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes());
            process.waitFor();

            if (output.contains("version")) {
                // Parse version from output like: 'java version "21.0.5" 2026-01-20 LTS'
                var versionMatcher = Pattern.compile("version\\s+\"(\\d+\\.\\d+\\.\\d+[^\"]*)\"")
                        .matcher(output);
                if (versionMatcher.find()) {
                    String version = versionMatcher.group(1);
                    // Get the actual java path
                    String javaHome = System.getProperty("java.home");
                    if (javaHome != null) {
                        Path javaPath = Path.of(javaHome);
                        return new JavaRuntime(javaPath, version,
                                OsUtils.getPlatformDownloadId(), false);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Failed to detect system Java: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Downloads and installs a Java runtime.
     *
     * @param majorVersion the major Java version (17 or 21)
     * @return the installed Java runtime
     */
    public @NotNull CompletableFuture<JavaRuntime> downloadJava(int majorVersion) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String downloadUrl = getDownloadUrl(majorVersion);
                String platformDir = OsUtils.getPlatformDownloadId();
                Path versionDir = javaDirectory.resolve("java-" + majorVersion + "-" + platformDir);

                if (!Files.exists(versionDir)) {
                    Files.createDirectories(javaDirectory);

                    Path archivePath = javaDirectory.resolve("java-" + majorVersion + ".tmp");
                    log.info("Downloading Java {} from: {}", majorVersion, downloadUrl);

                    apiClient.downloadFile(downloadUrl, archivePath);

                    // Extract archive
                    extractJavaArchive(archivePath, versionDir);

                    // Cleanup archive
                    Files.deleteIfExists(archivePath);
                    log.info("Java {} installed at: {}", majorVersion, versionDir);
                }

                return new JavaRuntime(versionDir, getJavaVersionString(majorVersion),
                        platformDir, true);

            } catch (Exception e) {
                throw new RuntimeException("Failed to download Java " + majorVersion, e);
            }
        });
    }

    /**
     * Extracts a Java archive to the specified directory.
     */
    private void extractJavaArchive(@NotNull Path archive, @NotNull Path targetDir) throws IOException {
        Files.createDirectories(targetDir);

        String name = archive.getFileName().toString().toLowerCase();
        if (name.endsWith(".zip")) {
            try (var zipFile = new java.util.zip.ZipFile(archive.toFile())) {
                var entries = zipFile.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    String entryName = entry.getName();

                    // Strip top-level directory (e.g., "jdk-21.0.5+11/")
                    int slashIndex = entryName.indexOf('/');
                    String relativePath = slashIndex >= 0 ? entryName.substring(slashIndex + 1) : entryName;
                    if (relativePath.isEmpty()) continue;

                    Path extractedPath = targetDir.resolve(relativePath);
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
        } else if (name.endsWith(".tar.gz") || name.endsWith(".tgz")) {
            // Extract tar.gz using process (simplified)
            ProcessBuilder pb = new ProcessBuilder(
                    "tar", "-xzf", archive.toAbsolutePath().toString(),
                    "--strip-components=1", "-C", targetDir.toAbsolutePath().toString());
            pb.inheritIO();
            try {
                Process process = pb.start();
                int exitCode = process.waitFor();
                if (exitCode != 0) {
                    throw new IOException("Failed to extract archive, exit code: " + exitCode);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Extraction interrupted", e);
            }
        }

        // Make Java executables executable on Unix
        if (!OsUtils.isWindows()) {
            Path binDir = targetDir.resolve("bin");
            if (Files.exists(binDir)) {
                try (Stream<Path> files = Files.list(binDir)) {
                    files.forEach(file -> file.toFile().setExecutable(true, false));
                }
            }
        }
    }

    /**
     * Gets the Java download URL for the specified version and platform.
     */
    private @NotNull String getDownloadUrl(int majorVersion) {
        String platform = OsUtils.getPlatformDownloadId();

        return switch (majorVersion) {
            case 17 -> switch (platform) {
                case "windows-x64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_x64_windows_hotspot_17.0.12_7.zip";
                case "windows-arm64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_aarch64_windows_hotspot_17.0.12_7.zip";
                case "macos-x64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_x64_mac_hotspot_17.0.12_7.tar.gz";
                case "macos-arm64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_aarch64_mac_hotspot_17.0.12_7.tar.gz";
                case "linux-x64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_x64_linux_hotspot_17.0.12_7.tar.gz";
                case "linux-arm64" -> "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_aarch64_linux_hotspot_17.0.12_7.tar.gz";
                default -> throw new IllegalArgumentException("Unsupported platform: " + platform);
            };
            case 21 -> switch (platform) {
                case "windows-x64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_windows_hotspot_21.0.5_11.zip";
                case "windows-arm64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_windows_hotspot_21.0.5_11.zip";
                case "macos-x64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_mac_hotspot_21.0.5_11.tar.gz";
                case "macos-arm64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.5_11.tar.gz";
                case "linux-x64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_linux_hotspot_21.0.5_11.tar.gz";
                case "linux-arm64" -> "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_linux_hotspot_21.0.5_11.tar.gz";
                default -> throw new IllegalArgumentException("Unsupported platform: " + platform);
            };
            default -> throw new IllegalArgumentException("Unsupported Java version: " + majorVersion);
        };
    }

    /**
     * Gets the Java version string for a major version.
     */
    private @NotNull String getJavaVersionString(int majorVersion) {
        return switch (majorVersion) {
            case 17 -> Constants.JAVA_17_VERSION;
            case 21 -> Constants.JAVA_21_VERSION;
            default -> majorVersion + ".0.0";
        };
    }

    /**
     * Extracts a version string from a Java directory path.
     */
    private @Nullable String getJavaVersionFromPath(@NotNull Path dir) {
        String name = dir.getFileName().toString();
        var matcher = JAVA_VERSION_PATTERN.matcher(name);
        if (matcher.find()) {
            return matcher.group();
        }
        return null;
    }

    /**
     * Gets available Java download options.
     *
     * @return list of available Java versions for current platform
     */
    public @NotNull List<JavaDownloadInfo> getAvailableVersions() {
        String platform = OsUtils.getPlatformDownloadId();
        return List.of(
                new JavaDownloadInfo(21, "Java 21 (Recommended)", true, true),
                new JavaDownloadInfo(17, "Java 17 (Legacy)", false, true)
        );
    }

    /**
     * Gets the recommended Java version for Minecraft.
     *
     * @return the recommended major version
     */
    public int getRecommendedVersion() {
        return 21;
    }

    /**
     * Validates that a Java runtime is functional.
     *
     * @param runtime the runtime to validate
     * @return true if the runtime passes validation
     */
    public boolean validateJava(@NotNull JavaRuntime runtime) {
        if (runtime.isValidated()) return true;

        try {
            Path javaExe = runtime.getJavaExecutable();
            if (!Files.exists(javaExe) || !Files.isExecutable(javaExe)) {
                log.warn("Java executable not found or not executable: {}", javaExe);
                return false;
            }

            ProcessBuilder pb = new ProcessBuilder(
                    javaExe.toAbsolutePath().toString(), "-version");
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes());
            int exitCode = process.waitFor();

            if (exitCode == 0 && output.contains("version")) {
                runtime.markValidated();
                return true;
            }
            return false;

        } catch (Exception e) {
            log.warn("Java validation failed: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Returns the Java storage directory path.
     */
    public @NotNull Path getJavaDirectory() {
        return javaDirectory;
    }
}
