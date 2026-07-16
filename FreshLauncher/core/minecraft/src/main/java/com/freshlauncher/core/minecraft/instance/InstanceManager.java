/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Instance Manager.
 * Управляет игровыми инстансами: каждый инстанс — отдельная папка
 * со своими mods/, config/, saves/, resourcepacks/.
 * Локальная БД (SQLite) хранит: список инстансов, аккаунты, настройки.
 *
 * Альтернатива: при отсутствии SQLite драйвера использует JSON-файлы
 * (FileStorage).
 */

package com.freshlauncher.core.minecraft.instance;

import com.freshlauncher.core.authentication.AuthService;
import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.storage.FileStorage;
import com.freshlauncher.infrastructure.storage.StorageException;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/**
 * Менеджер инстансов.
 * <p>
 * Каждый инстанс = отдельная папка с манифестом (instance.json).
 * База данных: SQLite при наличии драйвера, иначе JSON-файлы.
 */
public class InstanceManager {

    private static final Logger log = LauncherLogger.create(InstanceManager.class);

    private final Path instancesDir;
    private final FileStorage storage;
    private final List<Instance> instances = new CopyOnWriteArrayList<>();

    /** Имя файла манифеста инстанса. */
    private static final String INSTANCE_MANIFEST = "instance.json";
    /** Имя файла с глобальными настройками. */
    private static final String SETTINGS_FILE = "launcher_settings.json";
    /** Хранилище аккаунтов. */
    private static final String ACCOUNTS_FILE = "accounts.json";

    // ================================================================
    //  Instance
    // ================================================================

    public static class Instance {
        private final String   id;          // UUID
        private String name;                // display name
        private String minecraftVersion;
        private String loader;              // vanilla / fabric / forge / neoforge / quilt
        private String loaderVersion;
        private int    ramMb;
        private int    windowWidth  = 854;
        private int    windowHeight = 480;
        private boolean fullscreen;
        private @Nullable String javaPath;
        private @Nullable String jvmArgs;
        private @Nullable String serverAddress;
        private Instant   createdAt;
        private Instant   lastPlayedAt;
        private long      playTimeSeconds;

        public Instance(@NotNull String id, @NotNull String name,
                        @NotNull String minecraftVersion) {
            this.id = id;
            this.name = name;
            this.minecraftVersion = minecraftVersion;
            this.loader = "vanilla";
            this.createdAt = Instant.now();
            this.lastPlayedAt = Instant.now();
        }

        // --- Getters ---
        public @NotNull String getId()                { return id; }
        public @NotNull String getName()              { return name; }
        public @NotNull String getMinecraftVersion()  { return minecraftVersion; }
        public @NotNull String getLoader()            { return loader; }
        public @Nullable String getLoaderVersion()    { return loaderVersion; }
        public int  getRamMb()         { return ramMb; }
        public int  getWindowWidth()   { return windowWidth; }
        public int  getWindowHeight()  { return windowHeight; }
        public boolean isFullscreen()  { return fullscreen; }
        public @Nullable String getJavaPath()     { return javaPath; }
        public @Nullable String getJvmArgs()      { return jvmArgs; }
        public @Nullable String getServerAddress(){ return serverAddress; }
        public @NotNull Instant getCreatedAt()     { return createdAt; }
        public @NotNull Instant getLastPlayedAt()   { return lastPlayedAt; }
        public long getPlayTimeSeconds() { return playTimeSeconds; }

        // --- Setters ---
        public void setName(@NotNull String n)               { this.name = n; }
        public void setMinecraftVersion(@NotNull String v)   { this.minecraftVersion = v; }
        public void setLoader(@NotNull String l)             { this.loader = l; }
        public void setLoaderVersion(@Nullable String v)     { this.loaderVersion = v; }
        public void setRamMb(int ram)                        { this.ramMb = ram; }
        public void setWindowWidth(int w)                    { this.windowWidth = w; }
        public void setWindowHeight(int h)                   { this.windowHeight = h; }
        public void setFullscreen(boolean f)                 { this.fullscreen = f; }
        public void setJavaPath(@Nullable String p)          { this.javaPath = p; }
        public void setJvmArgs(@Nullable String a)           { this.jvmArgs = a; }
        public void setServerAddress(@Nullable String a)     { this.serverAddress = a; }
        public void setLastPlayedAt(@NotNull Instant t)      { this.lastPlayedAt = t; }
        public void addPlayTime(long seconds)                { this.playTimeSeconds += seconds; }

        /** Путь к папке инстанса. */
        public @NotNull Path getDirectory(@NotNull Path instancesDir) {
            return instancesDir.resolve(id);
        }

        /** Путь к mods/ внутри инстанса. */
        public @NotNull Path getModsDir(@NotNull Path instancesDir) {
            return getDirectory(instancesDir).resolve("mods");
        }

        /** Путь к saves/ */
        public @NotNull Path getSavesDir(@NotNull Path instancesDir) {
            return getDirectory(instancesDir).resolve("saves");
        }

        /** Путь к config/ */
        public @NotNull Path getConfigDir(@NotNull Path instancesDir) {
            return getDirectory(instancesDir).resolve("config");
        }

        /** Путь к resourcepacks/ */
        public @NotNull Path getResourcePacksDir(@NotNull Path instancesDir) {
            return getDirectory(instancesDir).resolve("resourcepacks");
        }
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public InstanceManager(@NotNull Path instancesDir, @NotNull FileStorage storage) {
        this.instancesDir = instancesDir;
        this.storage = storage;
        try {
            Files.createDirectories(instancesDir);
        } catch (IOException e) {
            log.warn("Failed to create instances dir: {}", instancesDir, e);
        }
        loadInstances();
    }

    // ================================================================
    //  CRUD
    // ================================================================

    /**
     * Создаёт новый инстанс.
     */
    public @NotNull Instance createInstance(@NotNull String name,
                                            @NotNull String mcVersion,
                                            @Nullable String loader) {
        String id = UUID.randomUUID().toString();
        Instance inst = new Instance(id, name, mcVersion);
        if (loader != null && !loader.equals("vanilla")) {
            inst.setLoader(loader);
        }
        Path dir = inst.getDirectory(instancesDir);
        try {
            Files.createDirectories(dir);
            Files.createDirectories(inst.getModsDir(instancesDir));
            Files.createDirectories(inst.getSavesDir(instancesDir));
            Files.createDirectories(inst.getConfigDir(instancesDir));
            Files.createDirectories(inst.getResourcePacksDir(instancesDir));
            saveInstanceManifest(inst);
            instances.add(inst);
            log.info("Instance created: {} (MC {})", name, mcVersion);
        } catch (IOException e) {
            log.error("Failed to create instance dirs: {}", e.getMessage());
        }
        return inst;
    }

    /**
     * Удаляет инстанс и его папку.
     */
    public void deleteInstance(@NotNull String id) {
        Instance inst = getInstance(id);
        if (inst == null) return;

        Path dir = inst.getDirectory(instancesDir);
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder())
                    .forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        } catch (IOException e) {
            log.warn("Failed to delete instance dir: {}", e.getMessage());
        }
        instances.remove(inst);
        log.info("Instance deleted: {}", inst.getName());
    }

    /**
     * Получает инстанс по ID.
     */
    public @Nullable Instance getInstance(@NotNull String id) {
        return instances.stream().filter(i -> i.getId().equals(id)).findFirst().orElse(null);
    }

    /**
     * Возвращает все инстансы.
     */
    public @NotNull List<Instance> getInstances() {
        return Collections.unmodifiableList(instances);
    }

    /**
     * Сохраняет изменения в инстансе.
     */
    public void saveInstance(@NotNull Instance inst) {
        saveInstanceManifest(inst);
    }

    // ================================================================
    //  Загрузка/сохранение
    // ================================================================

    /**
     * Сканирует папку instances/ и загружает все манифесты.
     */
    private void loadInstances() {
        instances.clear();
        if (!Files.isDirectory(instancesDir)) return;

        try (Stream<Path> dirs = Files.list(instancesDir)) {
            dirs.filter(Files::isDirectory).forEach(dir -> {
                Path manifest = dir.resolve(INSTANCE_MANIFEST);
                if (Files.exists(manifest)) {
                    try {
                        String content = Files.readString(manifest);
                        Instance inst = JsonUtils.fromJson(content, Instance.class);
                        instances.add(inst);
                    } catch (IOException e) {
                        log.warn("Failed to read instance manifest: {}", manifest);
                    }
                }
            });
        } catch (IOException e) {
            log.warn("Failed to scan instances: {}", e.getMessage());
        }

        log.info("Loaded {} instance(s)", instances.size());
    }

    private void saveInstanceManifest(@NotNull Instance inst) {
        try {
            Path manifestPath = inst.getDirectory(instancesDir).resolve(INSTANCE_MANIFEST);
            Files.createDirectories(manifestPath.getParent());
            JsonUtils.toFile(manifestPath, inst);
        } catch (IOException e) {
            log.error("Failed to save instance manifest: {}", e.getMessage());
        }
    }

    // ================================================================
    //  Настройки лаунчера
    // ================================================================

    /** Сохраняет настройки лаунчера. */
    public void saveSettings(@NotNull Map<String, Object> settings) {
        try {
            storage.save(SETTINGS_FILE, settings);
        } catch (StorageException e) {
            log.error("Failed to save settings: {}", e.getMessage());
        }
    }

    /** Загружает настройки лаунчера. */
    public @NotNull Map<String, Object> loadSettings() {
        try {
            Map<String, Object> s = storage.load(SETTINGS_FILE, Map.class);
            return s != null ? s : new HashMap<>();
        } catch (StorageException e) {
            return new HashMap<>();
        }
    }

    // ================================================================
    //  Аккаунты (кэш)
    // ================================================================

    /** Сохраняет список аккаунтов для быстрого переключения. */
    public void saveAccounts(@NotNull List<AuthService.Account> accounts) {
        try {
            storage.save(ACCOUNTS_FILE, accounts);
        } catch (StorageException e) {
            log.error("Failed to save accounts: {}", e.getMessage());
        }
    }

    /** Загружает сохранённые аккаунты. */
    public @NotNull List<AuthService.Account> loadAccounts() {
        try {
            List<AuthService.Account> list = storage.load(ACCOUNTS_FILE, List.class);
            return list != null ? list : List.of();
        } catch (StorageException e) {
            return List.of();
        }
    }
}
