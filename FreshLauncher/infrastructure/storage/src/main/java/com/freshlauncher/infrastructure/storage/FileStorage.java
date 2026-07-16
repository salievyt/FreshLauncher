/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * File-based storage manager providing JSON persistence for application data,
 * user settings, and cached content.
 */

package com.freshlauncher.infrastructure.storage;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe file-based storage manager for JSON data persistence.
 * Provides synchronous and asynchronous read/write operations with locking.
 * <p>
 * All data is stored as JSON files in the specified storage directory.
 */
public class FileStorage {

    private static final Logger log = LauncherLogger.create(FileStorage.class);

    private final Path storageDirectory;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * Creates a FileStorage instance with the specified directory.
     *
     * @param storageDirectory the root directory for storing data files
     */
    public FileStorage(@NotNull Path storageDirectory) {
        this.storageDirectory = storageDirectory;
        try {
            Files.createDirectories(storageDirectory);
        } catch (IOException e) {
            log.error("Failed to create storage directory: {}", storageDirectory, e);
        }
    }

    /**
     * Saves an object as a JSON file with the specified filename.
     *
     * @param filename the filename (without path) to save to
     * @param data     the object to serialize and save
     * @param <T>      the type of the data object
     * @throws StorageException if the save operation fails
     */
    public <T> void save(@NotNull String filename, @NotNull T data) throws StorageException {
        lock.writeLock().lock();
        try {
            Path filePath = resolvePath(filename);
            JsonUtils.toFile(filePath, data);
            log.debug("Saved data to: {}", filePath);
        } catch (IOException e) {
            throw new StorageException("Failed to save " + filename, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Loads an object from a JSON file.
     *
     * @param filename the filename to load from
     * @param clazz    the target class for deserialization
     * @param <T>      the type parameter
     * @return the deserialized object, or null if file doesn't exist
     * @throws StorageException if the load operation fails
     */
    public @Nullable <T> T load(@NotNull String filename, @NotNull Class<T> clazz) throws StorageException {
        lock.readLock().lock();
        try {
            Path filePath = resolvePath(filename);
            if (!Files.exists(filePath)) {
                return null;
            }
            return JsonUtils.fromFile(filePath, clazz);
        } catch (IOException e) {
            throw new StorageException("Failed to load " + filename, e);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Checks if a storage file exists.
     *
     * @param filename the filename to check
     * @return true if the file exists
     */
    public boolean exists(@NotNull String filename) {
        return Files.exists(resolvePath(filename));
    }

    /**
     * Deletes a storage file.
     *
     * @param filename the filename to delete
     * @return true if the file was deleted
     * @throws StorageException if deletion fails
     */
    public boolean delete(@NotNull String filename) throws StorageException {
        lock.writeLock().lock();
        try {
            return Files.deleteIfExists(resolvePath(filename));
        } catch (IOException e) {
            throw new StorageException("Failed to delete " + filename, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Clears all files in the storage directory.
     *
     * @throws StorageException if clearing fails
     */
    public void clear() throws StorageException {
        lock.writeLock().lock();
        try {
            try (var files = Files.list(storageDirectory)) {
                files.forEach(file -> {
                    try {
                        if (Files.isRegularFile(file)) {
                            Files.delete(file);
                        }
                    } catch (IOException e) {
                        log.warn("Failed to delete: {}", file, e);
                    }
                });
            }
        } catch (IOException e) {
            throw new StorageException("Failed to clear storage", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Saves data asynchronously.
     *
     * @param filename the filename to save to
     * @param data     the object to save
     * @param <T>      the type parameter
     * @return a CompletableFuture that completes when the save finishes
     */
    public <T> @NotNull CompletableFuture<Void> saveAsync(@NotNull String filename, @NotNull T data) {
        return CompletableFuture.runAsync(() -> {
            try {
                save(filename, data);
            } catch (StorageException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Loads data asynchronously.
     *
     * @param filename the filename to load from
     * @param clazz    the target class
     * @param <T>      the type parameter
     * @return a CompletableFuture with the loaded data (or null)
     */
    public <T> @NotNull CompletableFuture<@Nullable T> loadAsync(@NotNull String filename,
                                                                  @NotNull Class<T> clazz) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return load(filename, clazz);
            } catch (StorageException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Returns the storage directory path.
     *
     * @return the storage directory
     */
    public @NotNull Path getStorageDirectory() {
        return storageDirectory;
    }

    /**
     * Resolves a filename to an absolute path within the storage directory.
     */
    private @NotNull Path resolvePath(@NotNull String filename) {
        // Prevent directory traversal
        String cleanName = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        return storageDirectory.resolve(cleanName);
    }
}
