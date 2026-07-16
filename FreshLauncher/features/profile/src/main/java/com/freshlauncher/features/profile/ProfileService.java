/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Profile service managing user profile data including avatar, nickname,
 * UUID, registration date, launch count, and last login information.
 */

package com.freshlauncher.features.profile;

import com.freshlauncher.core.authentication.AuthService;
import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;

/**
 * Service for managing user profile information.
 * Provides access to profile data from the REST API and local cache.
 */
public class ProfileService {

    private static final Logger log = LauncherLogger.create(ProfileService.class);

    private final ApiClient apiClient;
    private final AuthService authService;
    private ProfileData cachedProfile;

    /**
     * User profile data.
     */
    public static class ProfileData {
        private final String username;
        private final String uuid;
        private final @Nullable String avatarUrl;
        private final @Nullable String email;
        private final Instant registrationDate;
        private final Instant lastLogin;
        private final int launchCount;
        private final boolean verified;

        public ProfileData(@NotNull String username, @NotNull String uuid,
                           @Nullable String avatarUrl, @Nullable String email,
                           @NotNull Instant registrationDate, @NotNull Instant lastLogin,
                           int launchCount, boolean verified) {
            this.username = username;
            this.uuid = uuid;
            this.avatarUrl = avatarUrl;
            this.email = email;
            this.registrationDate = registrationDate;
            this.lastLogin = lastLogin;
            this.launchCount = launchCount;
            this.verified = verified;
        }

        public @NotNull String getUsername() { return username; }
        public @NotNull String getUuid() { return uuid; }
        public @Nullable String getAvatarUrl() { return avatarUrl; }
        public @Nullable String getEmail() { return email; }
        public @NotNull Instant getRegistrationDate() { return registrationDate; }
        public @NotNull Instant getLastLogin() { return lastLogin; }
        public int getLaunchCount() { return launchCount; }
        public boolean isVerified() { return verified; }

        public @NotNull String getFormattedRegistrationDate() {
            LocalDateTime dateTime = LocalDateTime.ofInstant(registrationDate, ZoneId.systemDefault());
            return dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        }

        public @NotNull String getFormattedLastLogin() {
            LocalDateTime dateTime = LocalDateTime.ofInstant(lastLogin, ZoneId.systemDefault());
            return dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        }
    }

    /**
     * Creates a new ProfileService.
     *
     * @param apiClient   the API client
     * @param authService the authentication service
     */
    public ProfileService(@NotNull ApiClient apiClient, @NotNull AuthService authService) {
        this.apiClient = apiClient;
        this.authService = authService;
    }

    /**
     * Fetches the current user's profile from the API.
     *
     * @return profile data
     */
    public @NotNull ProfileData fetchProfile() {
        AuthService.Account account = authService.getCurrentAccount();
        if (account == null) {
            // Return offline profile
            return createOfflineProfile();
        }

        try {
            // For Fresh Account users, fetch from API
            if (account.getType() == AuthService.AccountType.FRESH) {
                String response = apiClient.get(Constants.API_PROFILE_ENDPOINT);
                JsonObject json = JsonUtils.parseObject(response);

                if (json.get("success").getAsBoolean()) {
                    JsonObject data = json.getAsJsonObject("data");
                    ProfileData profile = new ProfileData(
                            data.get("username").getAsString(),
                            data.get("uuid").getAsString(),
                            data.has("avatarUrl") ? data.get("avatarUrl").getAsString() : null,
                            data.has("email") ? data.get("email").getAsString() : null,
                            data.has("registrationDate") ?
                                    Instant.parse(data.get("registrationDate").getAsString()) : Instant.now(),
                            data.has("lastLogin") ?
                                    Instant.parse(data.get("lastLogin").getAsString()) : Instant.now(),
                            data.has("launchCount") ? data.get("launchCount").getAsInt() : 0,
                            data.has("verified") && data.get("verified").getAsBoolean()
                    );
                    cachedProfile = profile;
                    return profile;
                }
            }

            // For Microsoft/Offline users, create from account data
            return createProfileFromAccount(account);

        } catch (ApiException e) {
            log.warn("Failed to fetch profile: {}", e.getMessage());
            if (cachedProfile != null) return cachedProfile;
            return createProfileFromAccount(account);
        }
    }

    /**
     * Fetches profile asynchronously.
     */
    public @NotNull CompletableFuture<ProfileData> fetchProfileAsync() {
        return CompletableFuture.supplyAsync(this::fetchProfile);
    }

    /**
     * Creates a profile from the current account data.
     */
    private @NotNull ProfileData createProfileFromAccount(@NotNull AuthService.Account account) {
        return new ProfileData(
                account.getUsername(),
                account.getUuid(),
                account.getSkinUrl(),
                null,
                Instant.ofEpochMilli(account.getCreatedAt()),
                Instant.ofEpochMilli(account.getLastLoginAt()),
                account.getLaunchCount(),
                account.getType() != AuthService.AccountType.OFFLINE
        );
    }

    /**
     * Creates an offline profile.
     */
    private @NotNull ProfileData createOfflineProfile() {
        return new ProfileData(
                "Player",
                "00000000000000000000000000000000",
                null, null, Instant.now(), Instant.now(), 0, false
        );
    }

    /**
     * Returns the cached profile, if available.
     *
     * @return cached profile or null
     */
    public @Nullable ProfileData getCachedProfile() {
        return cachedProfile;
    }

    /**
     * Updates the launch count and records the launch.
     */
    public void recordLaunch() {
        AuthService.Account account = authService.getCurrentAccount();
        if (account != null) {
            account.incrementLaunchCount();
            account.updateLastLogin();
        }
    }
}
