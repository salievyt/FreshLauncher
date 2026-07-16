/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * System information collector providing runtime metrics about CPU, memory,
 * and other system resources for display in the launcher UI.
 */

package com.freshlauncher.infrastructure.utils;

import org.jetbrains.annotations.NotNull;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;

/**
 * Collects and provides system runtime information including CPU usage,
 * memory usage, JVM details, and system properties.
 */
public final class SystemInfo {

    private static final OperatingSystemMXBean OS_BEAN = ManagementFactory.getOperatingSystemMXBean();
    private static final MemoryMXBean MEMORY_BEAN = ManagementFactory.getMemoryMXBean();
    private static final RuntimeMXBean RUNTIME_BEAN = ManagementFactory.getRuntimeMXBean();

    private SystemInfo() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Returns the current JVM memory usage as a percentage.
     *
     * @return memory usage percentage (0.0 - 100.0)
     */
    public static double getMemoryUsagePercent() {
        long used = OsUtils.getUsedMemory();
        long max = OsUtils.getMaxMemory();
        if (max <= 0) return 0.0;
        return (double) used / max * 100.0;
    }

    /**
     * Returns the total allocated memory in megabytes.
     *
     * @return total memory in MB
     */
    public static long getTotalMemoryMB() {
        return OsUtils.getTotalMemory() / (1024 * 1024);
    }

    /**
     * Returns the used memory in megabytes.
     *
     * @return used memory in MB
     */
    public static long getUsedMemoryMB() {
        return OsUtils.getUsedMemory() / (1024 * 1024);
    }

    /**
     * Returns the maximum available memory in megabytes.
     *
     * @return max memory in MB
     */
    public static long getMaxMemoryMB() {
        long max = OsUtils.getMaxMemory();
        if (max == Long.MAX_VALUE) return -1;
        return max / (1024 * 1024);
    }

    /**
     * Gets the system CPU load as a percentage.
     *
     * @return CPU load percentage (0.0 - 100.0), or -1 if unavailable
     */
    public static double getCpuLoad() {
        if (OS_BEAN instanceof com.sun.management.OperatingSystemMXBean sunOsBean) {
            double cpuLoad = sunOsBean.getCpuLoad();
            return cpuLoad >= 0 ? cpuLoad * 100.0 : -1;
        }
        return -1;
    }

    /**
     * Gets the JVM process CPU load.
     *
     * @return process CPU load percentage, or -1 if unavailable
     */
    public static double getProcessCpuLoad() {
        if (OS_BEAN instanceof com.sun.management.OperatingSystemMXBean sunOsBean) {
            double cpuLoad = sunOsBean.getProcessCpuLoad();
            return cpuLoad >= 0 ? cpuLoad * 100.0 : -1;
        }
        return -1;
    }

    /**
     * Returns the number of available processors to the JVM.
     *
     * @return available processor count
     */
    public static int getAvailableProcessors() {
        return OS_BEAN.getAvailableProcessors();
    }

    /**
     * Returns the system load average for the last minute.
     *
     * @return system load average, or -1 if unavailable
     */
    public static double getSystemLoadAverage() {
        return OS_BEAN.getSystemLoadAverage();
    }

    /**
     * Returns the Java version string.
     *
     * @return Java version
     */
    public static @NotNull String getJavaVersion() {
        return System.getProperty("java.version", "unknown");
    }

    /**
     * Returns the Java vendor string.
     *
     * @return Java vendor
     */
    public static @NotNull String getJavaVendor() {
        return System.getProperty("java.vendor", "unknown");
    }

    /**
     * Returns the OS name and version.
     *
     * @return OS name and version string
     */
    public static @NotNull String getOsVersion() {
        return System.getProperty("os.name", "unknown") + " " +
                System.getProperty("os.version", "");
    }

    /**
     * Returns the JVM uptime in milliseconds.
     *
     * @return uptime in milliseconds
     */
    public static long getUptimeMs() {
        return RUNTIME_BEAN.getUptime();
    }

    /**
     * Returns the JVM uptime as a human-readable string.
     *
     * @return formatted uptime (e.g., "2h 15m 30s")
     */
    public static @NotNull String getUptimeFormatted() {
        long uptimeMs = getUptimeMs();
        long totalSeconds = uptimeMs / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        if (hours > 0) {
            return String.format("%dh %dm %ds", hours, minutes, seconds);
        } else if (minutes > 0) {
            return String.format("%dm %ds", minutes, seconds);
        } else {
            return String.format("%ds", seconds);
        }
    }

    /**
     * Returns the JVM arguments used to start the launcher.
     *
     * @return list of JVM input arguments
     */
    public static @NotNull java.util.List<String> getJvmArguments() {
        return RUNTIME_BEAN.getInputArguments();
    }
}
