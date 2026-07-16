/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Exception class for storage-related errors.
 */

package com.freshlauncher.infrastructure.storage;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Exception thrown when storage operations (save/load/delete) fail.
 */
public class StorageException extends Exception {

    /**
     * Creates a new StorageException.
     *
     * @param message the error message
     * @param cause   the underlying IOException
     */
    public StorageException(@NotNull String message, @NotNull IOException cause) {
        super(message, cause);
    }

    /**
     * Creates a new StorageException with just a message.
     *
     * @param message the error message
     */
    public StorageException(@NotNull String message) {
        super(message);
    }
}
