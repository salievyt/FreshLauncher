/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * HTTP API client built on OkHttp providing robust HTTP communication
 * with automatic retries, JSON parsing, and comprehensive error handling.
 */

package com.freshlauncher.infrastructure.network;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import okhttp3.*;
import okhttp3.logging.HttpLoggingInterceptor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Thread-safe HTTP API client for communicating with the FreshLauncher backend
 * and Mojang/Microsoft authentication services.
 * <p>
 * Features:
 * - Automatic retry with exponential backoff
 * - JSON serialization/deserialization
 * - File download with progress tracking
 * - Bearer token authentication
 * - Request/response logging
 */
public class ApiClient {

    private static final Logger log = LauncherLogger.create(ApiClient.class);

    private final OkHttpClient httpClient;
    private final String baseUrl;
    private String accessToken;
    private final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");

    /**
     * Creates an ApiClient with the specified base URL.
     *
     * @param baseUrl the base URL for the API (can be null for Mojang API usage)
     */
    public ApiClient(@Nullable String baseUrl) {
        this.baseUrl = baseUrl != null ? baseUrl : Constants.API_BASE_URL;

        HttpLoggingInterceptor loggingInterceptor = new HttpLoggingInterceptor(log::debug);
        loggingInterceptor.setLevel(HttpLoggingInterceptor.Level.BASIC);

        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(Constants.CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(Constants.READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(Constants.WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .addInterceptor(loggingInterceptor)
                .addInterceptor(new RetryInterceptor(Constants.MAX_RETRIES))
                .addInterceptor(chain -> {
                    Request.Builder builder = chain.request().newBuilder()
                            .header("User-Agent", Constants.APP_NAME + "/" + Constants.APP_VERSION)
                            .header("Accept", "application/json");

                    if (accessToken != null && !accessToken.isEmpty()) {
                        builder.header("Authorization", "Bearer " + accessToken);
                    }

                    return chain.proceed(builder.build());
                })
                .connectionPool(new ConnectionPool(10, 5, TimeUnit.MINUTES))
                .build();
    }

    /**
     * Sets the bearer token for authenticated requests.
     *
     * @param token the JWT or OAuth token
     */
    public void setAccessToken(@Nullable String token) {
        this.accessToken = token;
    }

    /**
     * Performs a GET request and returns the response as a string.
     *
     * @param endpoint the API endpoint path
     * @return the response body string
     * @throws ApiException if the request fails
     */
    public @NotNull String get(@NotNull String endpoint) throws ApiException {
        return executeRequest(buildRequest(endpoint, "GET", null));
    }

    /**
     * Performs a GET request with query parameters.
     *
     * @param endpoint the API endpoint path
     * @param params   the query parameters
     * @return the response body string
     * @throws ApiException if the request fails
     */
    public @NotNull String get(@NotNull String endpoint, @NotNull Map<String, String> params) throws ApiException {
        StringBuilder url = new StringBuilder(endpoint);
        if (!params.isEmpty()) {
            url.append("?");
            params.forEach((key, value) -> {
                if (url.charAt(url.length() - 1) != '?') url.append("&");
                url.append(URLEncoder.encode(key, StandardCharsets.UTF_8));
                url.append("=");
                url.append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            });
        }
        return executeRequest(buildRequest(url.toString(), "GET", null));
    }

    /**
     * Performs a GET request and deserializes the JSON response.
     *
     * @param endpoint the API endpoint path
     * @param clazz    the response class
     * @param <T>      the response type
     * @return the deserialized response object
     * @throws ApiException if the request fails
     */
    public <T> T getAs(@NotNull String endpoint, @NotNull Class<T> clazz) throws ApiException {
        String response = get(endpoint);
        return JsonUtils.fromJson(response, clazz);
    }

    /**
     * Performs a GET request and deserializes the JSON response using a TypeToken.
     *
     * @param endpoint  the API endpoint path
     * @param typeToken the type token for generic types
     * @param <T>       the response type
     * @return the deserialized response object
     * @throws ApiException if the request fails
     */
    public <T> T getAs(@NotNull String endpoint, @NotNull TypeToken<T> typeToken) throws ApiException {
        String response = get(endpoint);
        return JsonUtils.fromJson(response, typeToken.getType());
    }

    /**
     * Performs a POST request with a JSON body.
     *
     * @param endpoint the API endpoint path
     * @param body     the request body object (serialized to JSON)
     * @return the response body string
     * @throws ApiException if the request fails
     */
    public @NotNull String post(@NotNull String endpoint, @Nullable Object body) throws ApiException {
        String jsonBody = body != null ? JsonUtils.toJson(body) : "";
        RequestBody requestBody = RequestBody.create(jsonBody, JSON_MEDIA_TYPE);
        return executeRequest(buildRequest(endpoint, "POST", requestBody));
    }

    /**
     * Performs a POST request and deserializes the JSON response.
     *
     * @param endpoint the API endpoint path
     * @param body     the request body object
     * @param clazz    the response class
     * @param <T>      the response type
     * @return the deserialized response object
     * @throws ApiException if the request fails
     */
    public <T> T postAs(@NotNull String endpoint, @Nullable Object body, @NotNull Class<T> clazz) throws ApiException {
        String response = post(endpoint, body);
        return JsonUtils.fromJson(response, clazz);
    }

    /**
     * Performs a PUT request with a JSON body.
     *
     * @param endpoint the API endpoint path
     * @param body     the request body object
     * @return the response body string
     * @throws ApiException if the request fails
     */
    public @NotNull String put(@NotNull String endpoint, @Nullable Object body) throws ApiException {
        String jsonBody = body != null ? JsonUtils.toJson(body) : "";
        RequestBody requestBody = RequestBody.create(jsonBody, JSON_MEDIA_TYPE);
        return executeRequest(buildRequest(endpoint, "PUT", requestBody));
    }

    /**
     * Performs a DELETE request.
     *
     * @param endpoint the API endpoint path
     * @return the response body string
     * @throws ApiException if the request fails
     */
    public @NotNull String delete(@NotNull String endpoint) throws ApiException {
        return executeRequest(buildRequest(endpoint, "DELETE", null));
    }

    /**
     * Downloads a file from a URL to the specified local path.
     *
     * @param url      the download URL
     * @param destPath the destination file path
     * @throws ApiException if the download fails
     */
    public void downloadFile(@NotNull String url, @NotNull Path destPath) throws ApiException {
        downloadFile(url, destPath, null);
    }

    /**
     * Downloads a file with progress tracking.
     *
     * @param url      the download URL
     * @param destPath the destination file path
     * @param listener progress listener (can be null)
     * @throws ApiException if the download fails
     */
    public void downloadFile(@NotNull String url, @NotNull Path destPath,
                             @Nullable DownloadProgressListener listener) throws ApiException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", Constants.APP_NAME + "/" + Constants.APP_VERSION)
                .get()
                .build();

        try {
            Files.createDirectories(destPath.getParent());

            Response response = httpClient.newCall(request).execute();
            if (!response.isSuccessful()) {
                throw new ApiException("Download failed: HTTP " + response.code(), response.code());
            }

            ResponseBody body = Objects.requireNonNull(response.body());
            long contentLength = body.contentLength();
            log.info("Downloading {} ({} bytes)", url, contentLength);

            try (InputStream is = body.byteStream()) {
                long totalBytesRead = 0;
                byte[] buffer = new byte[8192];
                int bytesRead;

                Path tempFile = destPath.resolveSibling(destPath.getFileName() + ".tmp");
                try (var outputStream = Files.newOutputStream(tempFile)) {
                    while ((bytesRead = is.read(buffer)) != -1) {
                        outputStream.write(buffer, 0, bytesRead);
                        totalBytesRead += bytesRead;

                        if (listener != null && contentLength > 0) {
                            int progress = (int) (totalBytesRead * 100 / contentLength);
                            listener.onProgress(progress, totalBytesRead, contentLength);
                        }
                    }
                }

                // Rename temp file to final destination
                Files.move(tempFile, destPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("Download complete: {}", destPath);
            }

        } catch (IOException e) {
            log.error("Download failed: {} - {}", url, e.getMessage());
            throw new ApiException("Download failed: " + e.getMessage(), e);
        }
    }

    /**
     * Downloads a file asynchronously.
     *
     * @param url      the download URL
     * @param destPath the destination path
     * @return a CompletableFuture that completes when the download finishes
     */
    public @NotNull CompletableFuture<Void> downloadFileAsync(@NotNull String url, @NotNull Path destPath) {
        return CompletableFuture.runAsync(() -> {
            try {
                downloadFile(url, destPath);
            } catch (ApiException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Checks if a URL is reachable.
     *
     * @param url the URL to check
     * @return true if the server responds successfully
     */
    public boolean ping(@NotNull String url) {
        Request request = new Request.Builder()
                .url(url)
                .head()
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            return response.isSuccessful();
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Gets the underlying OkHttpClient for advanced usage.
     *
     * @return the OkHttpClient instance
     */
    public @NotNull OkHttpClient getHttpClient() {
        return httpClient;
    }

    /**
     * Builds an HTTP request.
     */
    private @NotNull Request buildRequest(@NotNull String endpoint, @NotNull String method,
                                          @Nullable RequestBody body) {
        String url = endpoint.startsWith("http") ? endpoint : baseUrl + endpoint;

        return new Request.Builder()
                .url(url)
                .method(method, body)
                .build();
    }

    /**
     * Executes an HTTP request and returns the response body.
     */
    private @NotNull String executeRequest(@NotNull Request request) throws ApiException {
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "No error body";
                log.warn("API request failed: {} {} - HTTP {}: {}",
                        request.method(), request.url(), response.code(), errorBody);
                throw new ApiException("HTTP " + response.code() + ": " + errorBody, response.code());
            }

            ResponseBody body = response.body();
            if (body == null) {
                return "";
            }
            return body.string();
        } catch (IOException e) {
            log.error("Request failed: {} {} - {}", request.method(), request.url(), e.getMessage());
            throw new ApiException("Request failed: " + e.getMessage(), e);
        }
    }

    /**
     * Progress listener for file downloads.
     */
    @FunctionalInterface
    public interface DownloadProgressListener {
        void onProgress(int percent, long bytesDownloaded, long totalBytes);
    }

    /**
     * Interceptor that retries failed requests with exponential backoff.
     */
    private static class RetryInterceptor implements Interceptor {
        private final int maxRetries;

        RetryInterceptor(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        @Override
        public @NotNull Response intercept(@NotNull Chain chain) throws IOException {
            Request request = chain.request();
            Response response = null;
            IOException lastException = null;

            for (int attempt = 0; attempt <= maxRetries; attempt++) {
                try {
                    if (attempt > 0) {
                        long delay = (long) Math.pow(2, attempt) * 1000;
                        log.debug("Retry attempt {}/{} after {}ms", attempt, maxRetries, delay);
                        Thread.sleep(delay);
                    }

                    response = chain.proceed(request);
                    if (response.isSuccessful()) {
                        return response;
                    }

                    // Don't retry client errors (4xx) except 429 (rate limit)
                    if (response.code() >= 400 && response.code() < 500 && response.code() != 429) {
                        return response;
                    }

                    if (response.body() != null) {
                        response.close();
                    }

                } catch (IOException e) {
                    lastException = e;
                    log.warn("Request failed on attempt {}/{}: {}", attempt + 1, maxRetries, e.getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Retry interrupted", e);
                }
            }

            if (lastException != null) {
                throw lastException;
            }

            throw new IOException("Request failed after " + maxRetries + " retries: HTTP " +
                    (response != null ? response.code() : "unknown"));
        }
    }
}
