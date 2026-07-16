/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * JSON utilities providing Gson-based serialization/deserialization helpers.
 */

package com.freshlauncher.infrastructure.utils;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Utility class for JSON serialization and deserialization using Gson.
 * Provides thread-safe convenience methods for common JSON operations.
 */
public final class JsonUtils {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .disableHtmlEscaping()
            .setLenient()
            .registerTypeAdapter(Path.class, (JsonSerializer<Path>) (src, typeOfSrc, context) ->
                    new JsonPrimitive(src.toString()))
            .registerTypeAdapter(Path.class, (JsonDeserializer<Path>) (json, typeOfT, context) ->
                    Path.of(json.getAsString()))
            .create();

    private static final Gson GSON_COMPACT = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    private JsonUtils() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Serializes an object to a JSON string.
     *
     * @param obj the object to serialize
     * @return the JSON string
     */
    public static @NotNull String toJson(@Nullable Object obj) {
        return GSON.toJson(obj);
    }

    /**
     * Serializes an object to a compact (non-pretty) JSON string.
     *
     * @param obj the object to serialize
     * @return the compact JSON string
     */
    public static @NotNull String toJsonCompact(@Nullable Object obj) {
        return GSON_COMPACT.toJson(obj);
    }

    /**
     * Deserializes a JSON string to an object of the specified class.
     *
     * @param json  the JSON string
     * @param clazz the target class
     * @param <T>   the type parameter
     * @return the deserialized object
     */
    public static <T> T fromJson(@NotNull String json, @NotNull Class<T> clazz) {
        return GSON.fromJson(json, clazz);
    }

    /**
     * Deserializes a JSON string to an object of the specified type.
     *
     * @param json the JSON string
     * @param type the type token
     * @param <T>  the type parameter
     * @return the deserialized object
     */
    public static <T> T fromJson(@NotNull String json, @NotNull Type type) {
        return GSON.fromJson(json, type);
    }

    /**
     * Deserializes a JSON string to an object using a TypeToken.
     *
     * @param json      the JSON string
     * @param typeToken the TypeToken
     * @param <T>       the type parameter
     * @return the deserialized object
     */
    public static <T> T fromJson(@NotNull String json, @NotNull TypeToken<T> typeToken) {
        return GSON.fromJson(json, typeToken.getType());
    }

    /**
     * Reads a JSON file and deserializes it to an object.
     *
     * @param path  the path to the JSON file
     * @param clazz the target class
     * @param <T>   the type parameter
     * @return the deserialized object
     * @throws IOException if the file cannot be read
     */
    public static <T> T fromFile(@NotNull Path path, @NotNull Class<T> clazz) throws IOException {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, clazz);
        }
    }

    /**
     * Serializes an object to a JSON file.
     *
     * @param path the path to write to
     * @param obj  the object to serialize
     * @throws IOException if the file cannot be written
     */
    public static void toFile(@NotNull Path path, @Nullable Object obj) throws IOException {
        Files.createDirectories(path.getParent());
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            GSON.toJson(obj, writer);
        }
    }

    /**
     * Parses a JSON string into a JsonObject.
     *
     * @param json the JSON string
     * @return the parsed JsonObject
     */
    public static @NotNull JsonObject parseObject(@NotNull String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    /**
     * Parses a JSON string into a JsonArray.
     *
     * @param json the JSON string
     * @return the parsed JsonArray
     */
    public static @NotNull JsonArray parseArray(@NotNull String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    /**
     * Creates a new empty JsonObject builder.
     *
     * @return a new JsonObject
     */
    public static @NotNull JsonObject createObject() {
        return new JsonObject();
    }

    /**
     * Gets the underlying Gson instance for advanced usage.
     *
     * @return the Gson instance
     */
    public static @NotNull Gson getGson() {
        return GSON;
    }
}
