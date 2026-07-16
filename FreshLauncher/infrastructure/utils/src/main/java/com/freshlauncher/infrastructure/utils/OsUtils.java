/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Operating system detection and platform-specific utilities.
 * Provides information about the current OS, architecture, and platform capabilities.
 */

package com.freshlauncher.infrastructure.utils;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Utility class for detecting and querying operating system properties.
 * Supports Windows, macOS (Intel & Apple Silicon), and Linux on various architectures.
 */
public final class OsUtils {

    private static final String OS_NAME = System.getProperty("os.name").toLowerCase(Locale.ROOT);
    private static final String OS_ARCH = System.getProperty("os.arch").toLowerCase(Locale.ROOT);

    private OsUtils() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Enumeration of supported operating systems.
     */
    public enum OsType {
        WINDOWS,
        MACOS,
        LINUX,
        UNKNOWN
    }

    /**
     * Enumeration of CPU architectures.
     */
    public enum ArchType {
        X86_64,
        ARM64,
        X86,
        UNKNOWN
    }

    /**
     * Returns the current operating system type.
     *
     * @return the detected OsType
     */
    public static @NotNull OsType getOs() {
        if (OS_NAME.contains("win")) return OsType.WINDOWS;
        if (OS_NAME.contains("mac")) return OsType.MACOS;
        if (OS_NAME.contains("nix") || OS_NAME.contains("nux") || OS_NAME.contains("aix"))
            return OsType.LINUX;
        return OsType.UNKNOWN;
    }

    /**
     * Returns the current CPU architecture.
     *
     * @return the detected ArchType
     */
    public static @NotNull ArchType getArch() {
        if (OS_ARCH.contains("amd64") || OS_ARCH.contains("x86_64")) return ArchType.X86_64;
        if (OS_ARCH.contains("aarch64") || OS_ARCH.contains("arm64")) return ArchType.ARM64;
        if (OS_ARCH.contains("x86") || OS_ARCH.contains("i386") || OS_ARCH.contains("i686"))
            return ArchType.X86;
        return ArchType.UNKNOWN;
    }

    /**
     * Checks if the current OS is Windows.
     *
     * @return true if running on Windows
     */
    public static boolean isWindows() {
        return getOs() == OsType.WINDOWS;
    }

    /**
     * Checks if the current OS is macOS.
     *
     * @return true if running on macOS
     */
    public static boolean isMacOs() {
        return getOs() == OsType.MACOS;
    }

    /**
     * Checks if the current OS is Linux.
     *
     * @return true if running on Linux
     */
    public static boolean isLinux() {
        return getOs() == OsType.LINUX;
    }

    /**
     * Checks if the current architecture is ARM64 (Apple Silicon).
     *
     * @return true if running on ARM64 architecture
     */
    public static boolean isArm64() {
        return getArch() == ArchType.ARM64;
    }

    /**
     * Returns a platform-specific Java download identifier string.
     * Used for determining which Java runtime to download.
     *
     * @return platform identifier string (e.g., "windows-x64", "macos-arm64", "linux-x64")
     */
    public static @NotNull String getPlatformDownloadId() {
        return switch (getOs()) {
            case WINDOWS -> "windows-" + (isArm64() ? "arm64" : "x64");
            case MACOS -> "macos-" + (isArm64() ? "arm64" : "x64");
            case LINUX -> "linux-" + (isArm64() ? "arm64" : "x64");
            case UNKNOWN -> "unknown";
        };
    }

    /**
     * Returns the default Minecraft game directory based on the current OS.
     *
     * @return the default .minecraft directory path
     */
    public static @NotNull Path getDefaultMinecraftDirectory() {
        return switch (getOs()) {
            case WINDOWS -> Path.of(System.getenv("APPDATA"), ".minecraft");
            case MACOS -> Path.of(System.getProperty("user.home"), "Library", "Application Support", "minecraft");
            case LINUX -> Path.of(System.getProperty("user.home"), ".minecraft");
            case UNKNOWN -> Path.of(System.getProperty("user.home"), ".minecraft");
        };
    }

    /**
     * Returns the FreshLauncher data directory.
     *
     * @return the launcher data directory path
     */
    public static @NotNull Path getLauncherDirectory() {
        return switch (getOs()) {
            case WINDOWS -> Path.of(System.getenv("APPDATA"), ".freshlauncher");
            case MACOS -> Path.of(System.getProperty("user.home"), "Library", "Application Support", "FreshLauncher");
            case LINUX -> Path.of(System.getProperty("user.home"), ".local", "share", "freshlauncher");
            case UNKNOWN -> Path.of(System.getProperty("user.home"), ".freshlauncher");
        };
    }

    /**
     * Gets the Java executable name for the current platform.
     *
     * @return "java.exe" on Windows, "java" on Unix-like systems
     */
    public static @NotNull String getJavaExecutableName() {
        return isWindows() ? "java.exe" : "java";
    }

    /**
     * Gets the path separator for the current platform.
     *
     * @return ";" on Windows, ":" on Unix-like systems
     */
    public static @NotNull String getPathSeparator() {
        return isWindows() ? ";" : ":";
    }

    /**
     * Gets the line separator for the current platform.
     *
     * @return the system line separator
     */
    public static @NotNull String getLineSeparator() {
        return System.lineSeparator();
    }

    /**
     * Returns the number of available processors.
     *
     * @return available processor count
     */
    public static int getAvailableProcessors() {
        return Runtime.getRuntime().availableProcessors();
    }

    /**
     * Returns the maximum available memory in bytes.
     *
     * @return max memory in bytes
     */
    public static long getMaxMemory() {
        return Runtime.getRuntime().maxMemory();
    }

    /**
     * Returns the total memory in the JVM in bytes.
     *
     * @return total memory in bytes
     */
    public static long getTotalMemory() {
        return Runtime.getRuntime().totalMemory();
    }

    /**
     * Returns the free memory in the JVM in bytes.
     *
     * @return free memory in bytes
     */
    public static long getFreeMemory() {
        return Runtime.getRuntime().freeMemory();
    }

    /**
     * Returns the used memory in the JVM in bytes.
     *
     * @return used memory in bytes
     */
    public static long getUsedMemory() {
        return getTotalMemory() - getFreeMemory();
    }

    /**
     * Checks if the current display supports HiDPI/Retina.
     *
     * @return true if HiDPI is detected
     */
    public static boolean isHiDpi() {
        String scale = System.getenv("JAVA_OPTS");
        if (scale != null && scale.contains("-Dglass.gtk.uiScale")) {
            return true;
        }
        // Check for macOS Retina
        if (isMacOs()) {
            return true;
        }
        return false;
    }
}
