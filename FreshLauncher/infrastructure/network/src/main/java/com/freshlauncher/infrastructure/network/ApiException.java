/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Exception class for API-related errors with HTTP status codes.
 */

package com.freshlauncher.infrastructure.network;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Exception thrown when API requests fail.
 * Contains the HTTP status code and error message from the server.
 */
public class ApiException extends Exception {

    private final int statusCode;

    /**
     * Creates a new ApiException.
     *
     * @param message    the error message
     * @param statusCode the HTTP status code
     */
    public ApiException(@NotNull String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    /**
     * Creates a new ApiException from an IOException.
     *
     * @param message the error message
     * @param cause   the underlying cause
     */
    public ApiException(@NotNull String message, @Nullable Throwable cause) {
        super(message, cause);
        this.statusCode = -1;
    }

    /**
     * Returns the HTTP status code, or -1 if not available.
     *
     * @return the status code
     */
    public int getStatusCode() {
        return statusCode;
    }

    /**
     * Checks if this error is due to authentication failure.
     *
     * @return true if status is 401
     */
    public boolean isAuthError() {
        return statusCode == 401;
    }

    /**
     * Checks if this error is due to rate limiting.
     *
     * @return true if status is 429
     */
    public boolean isRateLimited() {
        return statusCode == 429;
    }

    /**
     * Checks if this error is a server error.
     *
     * @return true if status is 5xx
     */
    public boolean isServerError() {
        return statusCode >= 500 && statusCode < 600;
    }

    /**
     * Checks if this error is a network/connection error.
     *
     * @return true if no HTTP status code
     */
    public boolean isNetworkError() {
        return statusCode == -1;
    }
}
