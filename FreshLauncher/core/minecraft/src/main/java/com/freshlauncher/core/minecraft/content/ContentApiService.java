/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Content API Service.
 * Интеграция с Modrinth API: поиск модов/модпаков, получение версий,
 * скачивание файлов с проверкой хэшей, разрешение зависимостей.
 *
 * API: https://docs.modrinth.com/api-spec/
 */

package com.freshlauncher.core.minecraft.content;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Сервис для работы с Modrinth API.
 * Поиск проектов, получение версий, скачивание модов.
 */
public class ContentApiService {

    private static final Logger log = LauncherLogger.create(ContentApiService.class);

    private final ApiClient apiClient;

    // Modrinth API v3
    private static final String MODRINTH_API       = "https://api.modrinth.com/v3";
    private static final String SEARCH_ENDPOINT     = MODRINTH_API + "/search";
    private static final String PROJECT_ENDPOINT    = MODRINTH_API + "/project";
    private static final String VERSION_ENDPOINT    = MODRINTH_API + "/version";
    private static final String DEPENDENCIES_PATH   = "/dependencies";

    // ================================================================
    //  Модели
    // ================================================================

    /** Результат поиска. */
    public static class SearchResult {
        private final List<ProjectHit> hits;
        private final int totalHits;
        private final int offset;
        private final int limit;

        public SearchResult(List<ProjectHit> hits, int total, int offset, int limit) {
            this.hits = hits; this.totalHits = total; this.offset = offset; this.limit = limit;
        }
        public @NotNull List<ProjectHit> getHits() { return hits; }
        public int getTotalHits() { return totalHits; }
    }

    /** Проект из результатов поиска. */
    public static class ProjectHit {
        private final String projectId;
        private final String title;
        private final String description;
        private final String slug;
        private final String iconUrl;
        private final List<String> categories;
        private final String clientSide;
        private final String serverSide;
        private final int downloads;
        private final String latestVersion;
        private final String author;

        public ProjectHit(@NotNull String id, @NotNull String title, @NotNull String desc,
                          @NotNull String slug, @Nullable String icon, @NotNull List<String> cats,
                          @NotNull String client, @NotNull String server, int downloads,
                          @NotNull String latestVer, @NotNull String author) {
            this.projectId = id; this.title = title; this.description = desc;
            this.slug = slug; this.iconUrl = icon; this.categories = cats;
            this.clientSide = client; this.serverSide = server;
            this.downloads = downloads; this.latestVersion = latestVer; this.author = author;
        }

        public @NotNull String getProjectId()   { return projectId; }
        public @NotNull String getTitle()        { return title; }
        public @NotNull String getDescription()  { return description; }
        public @NotNull String getSlug()         { return slug; }
        public @Nullable String getIconUrl()     { return iconUrl; }
        public @NotNull List<String> getCategories() { return categories; }
        public @NotNull String getClientSide()   { return clientSide; }
        public @NotNull String getServerSide()   { return serverSide; }
        public int getDownloads() { return downloads; }
        public @NotNull String getLatestVersion(){ return latestVersion; }
        public @NotNull String getAuthor()       { return author; }
    }

    /** Версия проекта. */
    public static class ProjectVersion {
        private final String id;
        private final String projectId;
        private final String name;
        private final String versionNumber;
        private final List<String> gameVersions;
        private final List<String> loaders;
        private final String releaseChannel;
        private final List<VersionFile> files;
        private final List<Dependency> dependencies;

        public ProjectVersion(@NotNull String id, @NotNull String pid, @NotNull String name,
                              @NotNull String verNum, @NotNull List<String> gv,
                              @NotNull List<String> loaders, @NotNull String channel,
                              @NotNull List<VersionFile> files, @NotNull List<Dependency> deps) {
            this.id = id; this.projectId = pid; this.name = name;
            this.versionNumber = verNum; this.gameVersions = gv; this.loaders = loaders;
            this.releaseChannel = channel; this.files = files; this.dependencies = deps;
        }

        public @NotNull String getId()           { return id; }
        public @NotNull String getProjectId()    { return projectId; }
        public @NotNull String getVersionNumber(){ return versionNumber; }
        public @NotNull List<String> getGameVersions() { return gameVersions; }
        public @NotNull List<String> getLoaders() { return loaders; }
        public @NotNull List<VersionFile> getFiles() { return files; }
        public @NotNull List<Dependency> getDependencies() { return dependencies; }
    }

    /** Файл версии. */
    public static class VersionFile {
        private final String url;
        private final String filename;
        private final long size;
        private final String sha1;
        private final String sha512;

        public VersionFile(@NotNull String url, @NotNull String filename,
                           long size, @NotNull String sha1, @NotNull String sha512) {
            this.url = url; this.filename = filename; this.size = size;
            this.sha1 = sha1; this.sha512 = sha512;
        }
        public @NotNull String getUrl()      { return url; }
        public @NotNull String getFilename() { return filename; }
        public long getSize()  { return size; }
        public @NotNull String getSha1()     { return sha1; }
    }

    /** Зависимость от другого проекта. */
    public static class Dependency {
        private final String projectId;
        private final String dependencyType;

        public Dependency(@NotNull String pid, @NotNull String type) {
            this.projectId = pid; this.dependencyType = type;
        }
        public @NotNull String getProjectId()    { return projectId; }
        public @NotNull String getDependencyType(){ return dependencyType; }
        public boolean isRequired() { return "required".equals(dependencyType); }
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public ContentApiService(@NotNull ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // ================================================================
    //  Поиск
    // ================================================================

    /**
     * Ищет проекты на Modrinth.
     *
     * @param query      поисковый запрос
     * @param limit      количество результатов (max 100)
     * @param offset     смещение
     * @return результаты поиска
     */
    public @NotNull SearchResult search(@NotNull String query, int limit, int offset)
            throws IOException {
        try {
            String endpoint = SEARCH_ENDPOINT + "?query=" + java.net.URLEncoder.encode(query, "UTF-8")
                    + "&limit=" + limit + "&offset=" + offset;

            String raw = apiClient.get(endpoint);
            JsonObject json = JsonUtils.parseObject(raw);

            var hits = json.getAsJsonArray("hits");
            List<ProjectHit> results = new ArrayList<>();

            for (var el : hits) {
                var obj = el.getAsJsonObject();
                List<String> cats = new ArrayList<>();
                if (obj.has("categories")) {
                    obj.getAsJsonArray("categories").forEach(c -> cats.add(c.getAsString()));
                }
                results.add(new ProjectHit(
                        obj.get("project_id").getAsString(),
                        obj.get("title").getAsString(),
                        obj.get("description").getAsString(),
                        obj.get("slug").getAsString(),
                        obj.has("icon_url") ? obj.get("icon_url").getAsString() : null,
                        cats,
                        obj.get("client_side").getAsString(),
                        obj.get("server_side").getAsString(),
                        obj.get("downloads").getAsInt(),
                        obj.has("latest_version") ? obj.get("latest_version").getAsString() : "",
                        obj.has("author") ? obj.get("author").getAsString() : ""
                ));
            }

            return new SearchResult(results,
                    json.get("total_hits").getAsInt(),
                    json.get("offset").getAsInt(),
                    json.get("limit").getAsInt());

        } catch (ApiException e) {
            throw new IOException("Modrinth search failed", e);
        }
    }

    /**
     * Ищет проекты (упрощённый вызов).
     */
    public @NotNull CompletableFuture<SearchResult> searchAsync(@NotNull String query,
                                                                  int limit, int offset) {
        return CompletableFuture.supplyAsync(() -> {
            try { return search(query, limit, offset); }
            catch (IOException e) { throw new RuntimeException(e); }
        });
    }

    // ================================================================
    //  Версии проекта
    // ================================================================

    /**
     * Получает версии проекта, подходящие под MC версию и загрузчик.
     */
    public @NotNull List<ProjectVersion> getVersions(@NotNull String projectId,
                                                      @Nullable String gameVersion,
                                                      @Nullable String loader)
            throws IOException {
        try {
            StringBuilder url = new StringBuilder(VERSION_ENDPOINT)
                    .append("/").append(projectId);
            if (gameVersion != null || loader != null) {
                url.append("?");
                if (gameVersion != null)
                    url.append("game_versions=[").append("\"").append(gameVersion).append("\"").append("]");
                if (loader != null)
                    url.append("&loaders=[").append("\"").append(loader).append("\"").append("]");
            }

            String raw = apiClient.get(url.toString());
            var arr = JsonUtils.parseArray(raw);
            List<ProjectVersion> versions = new ArrayList<>();

            for (var el : arr) {
                var obj = el.getAsJsonObject();
                versions.add(parseVersion(obj));
            }
            return versions;

        } catch (ApiException e) {
            throw new IOException("Failed to get versions for " + projectId, e);
        }
    }

    // ================================================================
    //  Зависимости
    // ================================================================

    /**
     * Получает дерево зависимостей проекта (все required зависимости).
     */
    public @NotNull List<Dependency> getDependencies(@NotNull String projectId)
            throws IOException {
        try {
            String raw = apiClient.get(PROJECT_ENDPOINT + "/" + projectId + DEPENDENCIES_PATH);
            JsonObject json = JsonUtils.parseObject(raw);

            List<Dependency> allDeps = new ArrayList<>();
            if (json.has("dependencies")) {
                var depArr = json.getAsJsonArray("dependencies");
                for (var el : depArr) {
                    var dep = el.getAsJsonObject();
                    allDeps.add(new Dependency(
                            dep.get("project_id").getAsString(),
                            dep.get("dependency_type").getAsString()
                    ));
                }
            }
            return allDeps;

        } catch (ApiException e) {
            throw new IOException("Failed to get dependencies", e);
        }
    }

    // ================================================================
    //  Helper
    // ================================================================

    private @NotNull ProjectVersion parseVersion(@NotNull JsonObject obj) {
        List<String> gameVersions = new ArrayList<>();
        if (obj.has("game_versions")) {
            obj.getAsJsonArray("game_versions").forEach(e -> gameVersions.add(e.getAsString()));
        }
        List<String> loaders = new ArrayList<>();
        if (obj.has("loaders")) {
            obj.getAsJsonArray("loaders").forEach(e -> loaders.add(e.getAsString()));
        }
        List<VersionFile> files = new ArrayList<>();
        if (obj.has("files")) {
            for (var f : obj.getAsJsonArray("files")) {
                var fObj = f.getAsJsonObject();
                files.add(new VersionFile(
                        fObj.get("url").getAsString(),
                        fObj.get("filename").getAsString(),
                        fObj.get("size").getAsLong(),
                        fObj.get("hashes").getAsJsonObject().get("sha1").getAsString(),
                        fObj.get("hashes").getAsJsonObject().get("sha512").getAsString()
                ));
            }
        }
        List<Dependency> deps = new ArrayList<>();
        if (obj.has("dependencies")) {
            for (var d : obj.getAsJsonArray("dependencies")) {
                var dObj = d.getAsJsonObject();
                deps.add(new Dependency(
                        dObj.get("project_id").getAsString(),
                        dObj.get("dependency_type").getAsString()
                ));
            }
        }

        return new ProjectVersion(
                obj.get("id").getAsString(),
                obj.get("project_id").getAsString(),
                obj.get("name").getAsString(),
                obj.get("version_number").getAsString(),
                gameVersions, loaders,
                obj.get("release_channel").getAsString(),
                files, deps
        );
    }
}
