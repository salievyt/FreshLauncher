/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Mod Loader Installer.
 * Поддерживает: Fabric, Forge, NeoForge, Quilt.
 * Каждый загрузчик использует свой API метаданных.
 */

package com.freshlauncher.core.minecraft;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Установщик мод-загрузчиков: Fabric, Forge, NeoForge, Quilt.
 * <p>
 * Fabric/Quilt отдают JSON-профили с библиотеками и main class.
 * Forge/NeoForge требуют запуска installer JAR в headless-режиме.
 */
public class ModLoaderInstaller {

    private static final Logger log = LauncherLogger.create(ModLoaderInstaller.class);

    private final ApiClient apiClient;
    private final Path minecraftDir;

    // Meta API endpoints
    private static final String FABRIC_META      = "https://meta.fabricmc.net/v2";
    private static final String QUILT_META       = "https://meta.quiltmc.org/v3";
    private static final String FORGE_MANIFEST   = "https://files.minecraftforge.net/net/minecraftforge/forge";
    private static final String NEOFORGE_MANIFEST= "https://maven.neoforged.net/releases/net/neoforged/neoforge";

    // ================================================================
    //  Loader types
    // ================================================================

    public enum LoaderType {
        VANILLA("vanilla"),
        FABRIC("fabric"),
        FORGE("forge"),
        NEOFORGE("neoforge"),
        QUILT("quilt");

        private final String id;
        LoaderType(String id) { this.id = id; }
        public @NotNull String getId() { return id; }
        public static @NotNull LoaderType fromId(@NotNull String id) {
            for (LoaderType t : values()) if (t.id.equalsIgnoreCase(id)) return t;
            return VANILLA;
        }
    }

    // ================================================================
    //  Результат установки
    // ================================================================

    public static class InstallResult {
        private final boolean  success;
        private final @Nullable String mainClass;    // entry point
        private final @Nullable List<LibraryEntry> extraLibraries;
        private final @Nullable String error;

        private InstallResult(boolean ok, @Nullable String mc,
                              @Nullable List<LibraryEntry> libs, @Nullable String err) {
            this.success = ok; this.mainClass = mc;
            this.extraLibraries = libs; this.error = err;
        }
        public static InstallResult ok(@NotNull String mainClass,
                                       @NotNull List<LibraryEntry> libs) {
            return new InstallResult(true, mainClass, libs, null);
        }
        public static InstallResult failed(@NotNull String error) {
            return new InstallResult(false, null, null, error);
        }
        public boolean isSuccess() { return success; }
        public @Nullable String getMainClass() { return mainClass; }
        public @Nullable List<LibraryEntry> getExtraLibraries() { return extraLibraries; }
        public @Nullable String getError() { return error; }
    }

    /** Запись библиотеки (для подмешивания в classpath). */
    public static class LibraryEntry {
        private final String name;
        private final String url;
        private final String sha1;
        private final long   size;
        private final String path; // относительный путь в libraries/

        public LibraryEntry(@NotNull String name, @NotNull String url,
                            @NotNull String sha1, long size, @NotNull String path) {
            this.name = name; this.url = url;
            this.sha1 = sha1; this.size = size; this.path = path;
        }
        public @NotNull String getName() { return name; }
        public @NotNull String getUrl()  { return url; }
        public @NotNull String getSha1() { return sha1; }
        public long getSize() { return size; }
        public @NotNull String getPath() { return path; }
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public ModLoaderInstaller(@NotNull ApiClient apiClient, @NotNull Path minecraftDir) {
        this.apiClient = apiClient;
        this.minecraftDir = minecraftDir;
    }

    // ================================================================
    //  Fabric — через Meta API v2
    // ================================================================

    /**
     * Fabric: получает loader + intermediary версии и JSON-профиль.
     */
    public @NotNull CompletableFuture<InstallResult> installFabric(@NotNull String mcVersion) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // 1. Получаем loader версию
                String loaderVer = getLatestFabricLoader();
                // 2. Получаем intermediary версию
                String intermediaryVer = getLatestIntermediary(mcVersion);
                // 3. Получаем JSON профиль
                String profileUrl = FABRIC_META + "/versions/loader/"
                        + mcVersion + "/" + loaderVer + "/profile/json";
                String json = apiClient.get(profileUrl);
                JsonObject profile = JsonUtils.parseObject(json);

                String mainClass = profile.has("mainClass")
                        ? profile.get("mainClass").getAsString()
                        : "net.fabricmc.loader.impl.game.minecraft.Main";

                List<LibraryEntry> libs = parseLibraries(profile);
                libs.add(new LibraryEntry("fabric-loader-" + loaderVer,
                        FABRIC_META + "/versions/loader/" + loaderVer + "/" + loaderVer + ".jar",
                        "", 0,
                        "net/fabricmc/fabric-loader/" + loaderVer + "/fabric-loader-" + loaderVer + ".jar"));

                log.info("Fabric {} installed for MC {}", loaderVer, mcVersion);
                return InstallResult.ok(mainClass, libs);

            } catch (Exception e) {
                return InstallResult.failed("Fabric install failed: " + e.getMessage());
            }
        });
    }

    private @NotNull String getLatestFabricLoader() throws ApiException, IOException {
        String json = apiClient.get(FABRIC_META + "/versions/loader");
        var arr = JsonUtils.parseArray(json);
        return arr.get(0).getAsJsonObject().get("version").getAsString();
    }

    private @NotNull String getLatestIntermediary(@NotNull String mcVersion)
            throws ApiException, IOException {
        String json = apiClient.get(FABRIC_META + "/versions/intermediaries");
        var arr = JsonUtils.parseArray(json);
        for (var el : arr) {
            var obj = el.getAsJsonObject();
            if (mcVersion.equals(obj.get("version").getAsString())) {
                return obj.get("version").getAsString();
            }
        }
        throw new IOException("No intermediary for " + mcVersion);
    }

    // ================================================================
    //  Quilt — через Meta API v3
    // ================================================================

    public @NotNull CompletableFuture<InstallResult> installQuilt(@NotNull String mcVersion) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String json = apiClient.get(QUILT_META + "/versions/loader/" + mcVersion
                        + "/profile/json");
                JsonObject profile = JsonUtils.parseObject(json);

                String mainClass = profile.has("mainClass")
                        ? profile.get("mainClass").getAsString()
                        : "org.quiltmc.loader.impl.launch.QuiltLauncher";

                List<LibraryEntry> libs = parseLibraries(profile);
                log.info("Quilt installed for MC {}", mcVersion);
                return InstallResult.ok(mainClass, libs);

            } catch (Exception e) {
                return InstallResult.failed("Quilt install failed: " + e.getMessage());
            }
        });
    }

    // ================================================================
    //  Forge — через установщик JAR
    // ================================================================

    /**
     * Forge: парсим HTML maven-metadata или используем готовый installer.
     * Упрощённо: получаем последнюю версию Forge под MC версию.
     */
    public @NotNull CompletableFuture<InstallResult> installForge(@NotNull String mcVersion) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // Forge требует запуска installer JAR
                // 1. Получаем версию Forge
                String forgeVer = findForgeVersion(mcVersion);
                // 2. Скачиваем installer
                String installerUrl = FORGE_MANIFEST + "/" + mcVersion + "-" + forgeVer
                        + "/forge-" + mcVersion + "-" + forgeVer + "-installer.jar";
                Path installerPath = minecraftDir.resolve("forge-installer-" + mcVersion + ".jar");
                apiClient.downloadFile(installerUrl, installerPath);

                // 3. Запускаем headless install
                ProcessBuilder pb = new ProcessBuilder(
                        System.getProperty("java.home") + "/bin/java",
                        "-jar", installerPath.toAbsolutePath().toString(),
                        "--installClient", minecraftDir.toAbsolutePath().toString()
                );
                pb.inheritIO();
                Process proc = pb.start();
                int exit = proc.waitFor();

                if (exit != 0) {
                    return InstallResult.failed("Forge installer exited with code " + exit);
                }

                return InstallResult.ok(
                        "net.minecraftforge.fml.loading.FMLClientLaunchProvider",
                        List.of());

            } catch (Exception e) {
                return InstallResult.failed("Forge install failed: " + e.getMessage());
            }
        });
    }

    private @NotNull String findForgeVersion(@NotNull String mcVersion) throws IOException {
        // TODO: Парсить maven-metadata.xml с files.minecraftforge.net
        // Пример: https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml
        log.warn("Forge version lookup is a stub — returning default for MC {}", mcVersion);
        return "47.3.0"; // заглушка — последняя стабильная для 1.21
    }

    // ================================================================
    //  NeoForge
    // ================================================================

    public @NotNull CompletableFuture<InstallResult> installNeoForge(@NotNull String mcVersion) {
        return installForge(mcVersion); // упрощённо: аналогично Forge
    }

    // ================================================================
    //  Парсинг библиотек из JSON-профиля (Fabric/Quilt)
    // ================================================================

    private @NotNull List<LibraryEntry> parseLibraries(@NotNull JsonObject profile) {
        List<LibraryEntry> libs = new ArrayList<>();
        if (!profile.has("libraries")) return libs;

        var libsArr = profile.getAsJsonArray("libraries");
        for (var el : libsArr) {
            var obj = el.getAsJsonObject();
            var name = obj.get("name").getAsString();
            var url  = obj.has("url") ? obj.get("url").getAsString() : "";
            var sha1 = "";
            long size = 0;
            var path = name.replace(":", "/").replace(".", "/") + "/" + name.split(":")[2] + ".jar";
            // Упрощённо — в реальности парсит Maven coordinates

            libs.add(new LibraryEntry(name, url, sha1, size, path));
        }
        return libs;
    }
}
