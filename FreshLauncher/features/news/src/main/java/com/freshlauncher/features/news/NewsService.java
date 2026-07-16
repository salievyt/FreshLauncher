/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * News service providing fetching and caching of launcher news articles
 * from the REST API. Each news item has a title, description, image, date,
 * and a detail link.
 */

package com.freshlauncher.features.news;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Service for managing launcher news content.
 * Fetches news from the REST API with local caching support.
 */
public class NewsService {

    private static final Logger log = LauncherLogger.create(NewsService.class);

    private final ApiClient apiClient;
    private final List<NewsItem> cachedNews = new CopyOnWriteArrayList<>();
    private Instant lastFetchTime;
    private boolean loaded;

    /**
     * A single news article item.
     */
    public static class NewsItem {
        private final String id;
        private final String title;
        private final String description;
        private final String content;
        private final String imageUrl;
        private final String detailUrl;
        private final Instant publishDate;
        private final String author;
        private final List<String> tags;

        public NewsItem(@NotNull String id, @NotNull String title, @NotNull String description,
                        @Nullable String content, @Nullable String imageUrl, @Nullable String detailUrl,
                        @NotNull Instant publishDate, @Nullable String author, @Nullable List<String> tags) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.content = content;
            this.imageUrl = imageUrl;
            this.detailUrl = detailUrl;
            this.publishDate = publishDate;
            this.author = author != null ? author : "FreshLauncher Team";
            this.tags = tags != null ? tags : List.of();
        }

        public @NotNull String getId() { return id; }
        public @NotNull String getTitle() { return title; }
        public @NotNull String getDescription() { return description; }
        public @Nullable String getContent() { return content; }
        public @Nullable String getImageUrl() { return imageUrl; }
        public @Nullable String getDetailUrl() { return detailUrl; }
        public @NotNull Instant getPublishDate() { return publishDate; }
        public @NotNull String getAuthor() { return author; }
        public @NotNull List<String> getTags() { return tags; }

        /** Returns a formatted date string. */
        public @NotNull String getFormattedDate() {
            LocalDateTime dateTime = LocalDateTime.ofInstant(publishDate, ZoneId.systemDefault());
            return dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        }

        /** Returns a relative time string. */
        public @NotNull String getRelativeTime() {
            long diffMs = System.currentTimeMillis() - publishDate.toEpochMilli();
            long diffMinutes = diffMs / 60000;
            if (diffMinutes < 60) return diffMinutes + "m ago";
            long diffHours = diffMinutes / 60;
            if (diffHours < 24) return diffHours + "h ago";
            long diffDays = diffHours / 24;
            if (diffDays < 7) return diffDays + "d ago";
            return getFormattedDate();
        }

        /** Returns a short preview of the description. */
        public @NotNull String getPreview(int maxLength) {
            if (description.length() <= maxLength) return description;
            return description.substring(0, maxLength).trim() + "...";
        }
    }

    /**
     * Creates a new NewsService.
     *
     * @param apiClient the API client
     */
    public NewsService(@NotNull ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    /**
     * Fetches the latest news from the API.
     *
     * @return list of news items
     */
    public @NotNull List<NewsItem> fetchNews() {
        try {
            String response = apiClient.get(Constants.API_NEWS_ENDPOINT);
            JsonObject json = JsonUtils.parseObject(response);

            if (!json.get("success").getAsBoolean()) {
                log.warn("News API returned unsuccessful");
                return getCachedNews();
            }

            var dataArray = json.getAsJsonArray("data");
            List<NewsItem> newsItems = new ArrayList<>();

            for (var element : dataArray) {
                JsonObject item = element.getAsJsonObject();
                NewsItem newsItem = new NewsItem(
                        item.get("id").getAsString(),
                        item.get("title").getAsString(),
                        item.get("description").getAsString(),
                        item.has("content") ? item.get("content").getAsString() : null,
                        item.has("imageUrl") ? item.get("imageUrl").getAsString() : null,
                        item.has("detailUrl") ? item.get("detailUrl").getAsString() : null,
                        Instant.parse(item.get("publishDate").getAsString()),
                        item.has("author") ? item.get("author").getAsString() : null,
                        item.has("tags") ? JsonUtils.fromJson(
                                item.get("tags").toString(), List.class) : null
                );
                newsItems.add(newsItem);
            }

            // Update cache
            cachedNews.clear();
            cachedNews.addAll(newsItems);
            lastFetchTime = Instant.now();
            loaded = true;

            log.info("Fetched {} news articles", newsItems.size());
            return newsItems;

        } catch (ApiException e) {
            log.warn("Failed to fetch news: {}", e.getMessage());
            return getCachedNews();
        }
    }

    /**
     * Fetches news asynchronously.
     *
     * @return CompletableFuture with news list
     */
    public @NotNull CompletableFuture<List<NewsItem>> fetchNewsAsync() {
        return CompletableFuture.supplyAsync(this::fetchNews);
    }

    /**
     * Returns cached news items.
     *
     * @return cached news, or empty list if none cached
     */
    public @NotNull List<NewsItem> getCachedNews() {
        return Collections.unmodifiableList(cachedNews);
    }

    /**
     * Returns the last fetch time.
     *
     * @return last fetch instant, or null
     */
    public @Nullable Instant getLastFetchTime() {
        return lastFetchTime;
    }

    /**
     * Checks if news has been loaded at least once.
     *
     * @return true if loaded
     */
    public boolean isLoaded() {
        return loaded;
    }

    /**
     * Clears the news cache.
     */
    public void clearCache() {
        cachedNews.clear();
        loaded = false;
    }
}
