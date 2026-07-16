/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Главный класс приложения.
 * Инициализирует и связывает все модули бэкенда:
 * - AuthService (Microsoft OAuth device code flow)
 * - VersionMetadataService (Mojang manifest)
 * - DownloadManager (SHA1 верификация)
 * - ModLoaderInstaller (Fabric/Forge/Quilt/NeoForge)
 * - InstanceManager (SQLite/JSON)
 * - ProcessLauncher (JVM команда, child process)
 * - ContentApiService (Modrinth)
 * - JavaManager (auto-download)
 * - UpdateManager (auto-update)
 * - UI (MainWindow, ThemeManager)
 */

package com.freshlauncher.app;

import com.freshlauncher.core.authentication.AuthService;
import com.freshlauncher.core.download.DownloadManager;
import com.freshlauncher.core.java.JavaManager;
import com.freshlauncher.core.minecraft.*;
import com.freshlauncher.core.minecraft.content.ContentApiService;
import com.freshlauncher.core.minecraft.instance.InstanceManager;
import com.freshlauncher.core.update.UpdateManager;
import com.freshlauncher.features.builds.BuildManager;
import com.freshlauncher.features.mods.ModManager;
import com.freshlauncher.features.news.NewsService;
import com.freshlauncher.features.profile.ProfileService;
import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.storage.FileStorage;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.OsUtils;
import org.jetbrains.annotations.NotNull;
import com.freshlauncher.ui.pages.MainWindow;
import com.freshlauncher.ui.theme.ThemeManager;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * FreshLauncher — точка входа.
 * <p>
 * Порядок инициализации:
 * 1. Логирование, crash reporter
 * 2. Директории: launcher, minecraft, java, instances
 * 3. Хранилище (FileStorage)
 * 4. API клиент (OkHttp)
 * 5. Бэкенд сервисы: Auth → Versions → Download → ModLoaders → Instances → Launcher → Content
 * 6. UI: Theme → MainWindow
 * 7. Фоновая инициализация: манифест версий, Java, обновления
 */
public class FreshLauncher extends Application {

    private static Logger log;

    // ---- Бэкенд сервисы ----
    private ApiClient              apiClient;
    private FileStorage            configStorage;
    private FileStorage            dataStorage;
    private AuthService            authService;
    private VersionMetadataService versionService;
    private DownloadManager        downloadManager;
    private ModLoaderInstaller     modLoaderInstaller;
    private InstanceManager        instanceManager;
    private ProcessLauncher        processLauncher;
    private ContentApiService      contentApi;
    private JavaManager            javaManager;
    private UpdateManager          updateManager;

    // ---- Фичи ----
    private NewsService            newsService;
    private ModManager             modManager;
    private BuildManager           buildManager;
    private ProfileService         profileService;

    // ---- UI ----
    private MainWindow mainWindow;

    // ---- Пути ----
    private Path launcherDir;
    private Path minecraftDir;
    private Path instancesDir;

    public static void main(String[] args) {
        System.setProperty("prism.lcdtext", "false");
        System.setProperty("prism.text", "t2k");
        System.setProperty("javafx.autoproxy.disable", "true");
        System.setProperty("glass.gtk.uiScale", "2.0");
        System.setProperty("glass.win.uiScale", "auto");

        launch(args);
    }

    @Override
    public void start(@NotNull Stage primaryStage) {
        try {
            long startTime = System.currentTimeMillis();
            initializeLogging();
            initializeDirectories();
            initializeStorage();
            initializeServices();
            initializeUi(primaryStage);
            initializeBackground();

            long elapsed = System.currentTimeMillis() - startTime;
            log.info("FreshLauncher started in {}ms", elapsed);

        } catch (Exception e) {
            handleFatalError("Startup failed", e);
        }
    }

    // ================================================================
    //  1. Логирование
    // ================================================================

    private void initializeLogging() {
        LauncherLogger.initialize(
                OsUtils.getLauncherDirectory().resolve("logs"));
        log = LauncherLogger.create(FreshLauncher.class);
        log.info("=== FreshLauncher v{} ===", Constants.APP_VERSION);
    }

    // ================================================================
    //  2. Директории
    // ================================================================

    private void initializeDirectories() throws java.io.IOException {
        launcherDir  = OsUtils.getLauncherDirectory();
        minecraftDir = OsUtils.getDefaultMinecraftDirectory();
        instancesDir = launcherDir.resolve("instances");

        for (Path dir : new Path[]{launcherDir, minecraftDir, instancesDir}) {
            Files.createDirectories(dir);
        }
        log.info("Directories: launcher={}, mc={}", launcherDir, minecraftDir);
    }

    // ================================================================
    //  3. Хранилище
    // ================================================================

    private void initializeStorage() throws java.io.IOException {
        configStorage = new FileStorage(launcherDir.resolve("config"));
        dataStorage   = new FileStorage(launcherDir.resolve("data"));
    }

    // ================================================================
    //  4. Бэкенд сервисы
    // ================================================================

    private void initializeServices() {
        // HTTP client
        apiClient = new ApiClient(Constants.API_BASE_URL);

        // Core Minecraft backend
        versionService    = new VersionMetadataService(apiClient, dataStorage, minecraftDir);
        downloadManager   = new DownloadManager(apiClient, 6);
        modLoaderInstaller = new ModLoaderInstaller(apiClient, minecraftDir);
        instanceManager   = new InstanceManager(instancesDir, configStorage);
        processLauncher   = new ProcessLauncher(minecraftDir);
        contentApi        = new ContentApiService(apiClient);

        // Authentication
        authService = new AuthService(apiClient);

        // Java
        javaManager = new JavaManager(apiClient, launcherDir.resolve("java"));

        // Auto-update
        Path launcherJar = Path.of(getClass()
                .getProtectionDomain().getCodeSource().getLocation().getPath());
        updateManager = new UpdateManager(apiClient, launcherJar,
                launcherDir.resolve("updates"));

        // Features
        newsService   = new NewsService(apiClient);
        modManager    = new ModManager(apiClient, minecraftDir.resolve("mods"));
        buildManager  = new BuildManager(apiClient, minecraftDir.resolve("builds"));
        profileService = new ProfileService(apiClient, authService);

        log.info("Backend services initialized");
    }

    // ================================================================
    //  5. UI
    // ================================================================

    private void initializeUi(@NotNull Stage stage) {
        ThemeManager.getInstance(); // singleton init
        mainWindow = new MainWindow(stage);
        mainWindow.show();
        log.info("UI initialized");
    }

    // ================================================================
    //  6. Фоновая инициализация
    // ================================================================

    private void initializeBackground() {
        javafx.concurrent.Task<Void> bg = new javafx.concurrent.Task<>() {
            @Override
            protected Void call() {
                try {
                    // Манифест версий
                    var manifest = versionService.fetchManifest();
                    log.info("Manifest: {} versions, latest={}",
                            manifest.getVersions().size(),
                            manifest.getLatest().getRelease());

                    // Java
                    javaManager.detectJavaRuntimes();

                    // Обновления
                    if (updateManager.checkForUpdate()) {
                        log.info("Update available: {}",
                                updateManager.getLatestUpdate().getVersion());
                    }

                    // Modrinth с загруженными данными
                    // (поиск пока не делаем — только при запросе пользователя)

                } catch (Exception e) {
                    log.warn("Background init: {}", e.getMessage());
                }
                return null;
            }
        };
        Thread t = new Thread(bg, "bg-init");
        t.setDaemon(true);
        t.start();
    }

    // ================================================================
    //  Fatal error handler
    // ================================================================

    private void handleFatalError(@NotNull String context, @NotNull Throwable error) {
        if (log != null) {
            log.error("{}: {}", context, error.getMessage(), error);
            LauncherLogger.generateCrashReport(error, context);
        } else {
            System.err.println(context + ": " + error.getMessage());
            error.printStackTrace();
        }

        if (Platform.isFxApplicationThread()) {
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.ERROR);
            alert.setTitle("FreshLauncher — Startup Error");
            alert.setHeaderText("Failed to start FreshLauncher");
            alert.setContentText("An error occurred:\n\n" + error.getMessage() +
                    "\n\nCheck the logs for details.");
            alert.showAndWait();
        }
        Platform.exit();
    }

    @Override
    public void stop() {
        log.info("Shutting down...");
        if (downloadManager != null) downloadManager.shutdown();
        log.info("Goodbye!");
    }
}
