/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Centralized logging infrastructure providing consistent log management
 * across all modules with file rotation and crash reporting support.
 */

package com.freshlauncher.infrastructure.logging;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Centralized logging manager for FreshLauncher.
 * Provides consistent logging across all modules with crash report generation.
 * <p>
 * Usage:
 * {@code
 * private static final Logger log = LauncherLogger.create(MyClass.class);
 * }
 */
public final class LauncherLogger {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final ConcurrentMap<String, Logger> LOGGER_CACHE = new ConcurrentHashMap<>();
    private static Path logsDirectory;
    private static boolean initialized = false;

    private LauncherLogger() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Initializes the logging system with the specified logs directory.
     * Sets up log file appenders and rotation.
     *
     * @param logsDir the directory for log files
     */
    public static synchronized void initialize(@NotNull Path logsDir) {
        if (initialized) return;
        logsDirectory = logsDir;

        try {
            Files.createDirectories(logsDir);
            // Configure Logback programmatically if needed
            System.setProperty("LOG_DIR", logsDir.toAbsolutePath().toString());
            System.setProperty("LOG_FILE", logsDir.resolve("freshlauncher.log").toAbsolutePath().toString());

            // Create a startup log entry
            Path startupLog = logsDir.resolve("startup.log");
            String startupMessage = "=== FreshLauncher v2.0.0 ===\n" +
                    "Startup time: " + LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "\n" +
                    "Java: " + System.getProperty("java.version") + "\n" +
                    "OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + "\n" +
                    "Arch: " + System.getProperty("os.arch") + "\n";
            Files.writeString(startupLog, startupMessage, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);

            initialized = true;
        } catch (IOException e) {
            System.err.println("Failed to initialize logging: " + e.getMessage());
        }
    }

    /**
     * Creates or retrieves a logger for the specified class.
     *
     * @param clazz the class to create a logger for
     * @return the SLF4J Logger instance
     */
    public static @NotNull Logger create(@NotNull Class<?> clazz) {
        return LOGGER_CACHE.computeIfAbsent(clazz.getName(), key -> {
            Logger logger = LoggerFactory.getLogger(clazz);
            return logger;
        });
    }

    /**
     * Creates or retrieves a logger with the specified name.
     *
     * @param name the logger name
     * @return the SLF4J Logger instance
     */
    public static @NotNull Logger create(@NotNull String name) {
        return LOGGER_CACHE.computeIfAbsent(name, LoggerFactory::getLogger);
    }

    /**
     * Generates a crash report with stack trace and system information.
     * Saved to the logs directory with a timestamp.
     *
     * @param throwable the throwable that caused the crash
     * @param context   additional context description
     * @return the path to the generated crash report file
     */
    public static @NotNull Path generateCrashReport(@NotNull Throwable throwable, @NotNull String context) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path crashFile = logsDirectory.resolve("crash_" + timestamp + ".txt");

        try (StringWriter sw = new StringWriter(); PrintWriter pw = new PrintWriter(sw)) {
            pw.println("=== FreshLauncher Crash Report ===");
            pw.println("Time: " + LocalDateTime.now().format(TIMESTAMP_FORMATTER));
            pw.println("Launcher Version: 2.0.0");
            pw.println("Context: " + context);
            pw.println();
            pw.println("-- System Information --");
            pw.println("Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
            pw.println("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version"));
            pw.println("Arch: " + System.getProperty("os.arch"));
            pw.println("Available Processors: " + Runtime.getRuntime().availableProcessors());
            pw.println("Max Memory: " + (Runtime.getRuntime().maxMemory() / (1024 * 1024)) + " MB");
            pw.println();
            pw.println("-- Exception --");
            throwable.printStackTrace(pw);
            pw.flush();

            Files.writeString(crashFile, sw.toString(), StandardCharsets.UTF_8);

            // Also log the crash
            Logger log = create(LauncherLogger.class);
            log.error("Crash report generated: {} - {}", crashFile, context, throwable);

        } catch (IOException e) {
            System.err.println("Failed to write crash report: " + e.getMessage());
        }

        return crashFile;
    }

    /**
     * Returns the current logs directory path.
     *
     * @return the logs directory
     */
    public static @NotNull Path getLogsDirectory() {
        return logsDirectory;
    }

    /**
     * Checks if the logging system has been initialized.
     *
     * @return true if initialized
     */
    public static boolean isInitialized() {
        return initialized;
    }
}
