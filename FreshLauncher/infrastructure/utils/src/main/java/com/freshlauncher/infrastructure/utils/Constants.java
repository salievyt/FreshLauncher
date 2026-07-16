/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Application-wide constants and configuration values.
 */

package com.freshlauncher.infrastructure.utils;

/**
 * Central repository for application-wide constants.
 * All magic strings and numeric constants should be defined here for maintainability.
 */
public final class Constants {

    // Application information
    public static final String APP_NAME = "FreshLauncher";
    public static final String APP_VERSION = "2.0.0";
    public static final String APP_AUTHOR = "FreshTime Team";
    public static final String APP_WEBSITE = "https://launcher.freshtime.pro";

    // Minecraft
    public static final String MINECRAFT_DEFAULT_VERSION = "1.21";
    public static final String MINECRAFT_RESOURCES_URL = "https://resources.download.minecraft.net/";
    public static final String MINECRAFT_LIBRARIES_URL = "https://libraries.minecraft.net/";
    public static final String MINECRAFT_VERSIONS_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    // Launcher API
    public static final String API_BASE_URL = "http://localhost:8080/v1";
    public static final String API_NEWS_ENDPOINT = "/news";
    public static final String API_MODS_ENDPOINT = "/mods";
    public static final String API_BUILDS_ENDPOINT = "/builds";
    public static final String API_SERVERS_ENDPOINT = "/servers";
    public static final String API_AUTH_ENDPOINT = "/auth";
    public static final String API_LOGIN_ENDPOINT = "/auth/login";
    public static final String API_REGISTER_ENDPOINT = "/auth/register";
    public static final String API_PROFILE_ENDPOINT = "/profile";
    public static final String API_LAUNCHER_VERSION_ENDPOINT = "/launcher/version";
    public static final String API_LAUNCHER_FILES_ENDPOINT = "/launcher/files";
    public static final String API_JAVA_ENDPOINT = "/java";

    // Authentication
    public static final String MICROSOFT_CLIENT_ID = "00000000-0000-0000-0000-000000000000";
    public static final String MICROSOFT_REDIRECT_URI = "https://login.live.com/oauth20_desktop.srf";
    public static final String MICROSOFT_AUTH_URL = "https://login.live.com/oauth20_authorize.srf";
    public static final String MICROSOFT_TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    public static final String XBOX_AUTH_URL = "https://user.auth.xboxlive.com/user/authenticate";
    public static final String XSTS_AUTH_URL = "https://xsts.auth.xboxlive.com/xsts/authorize";
    public static final String MINECRAFT_AUTH_URL = "https://api.minecraftservices.com/authentication/login_with_xbox";
    public static final String MINECRAFT_PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";

    // Storage
    public static final String CONFIG_FILE_NAME = "config.json";
    public static final String ACCOUNTS_FILE_NAME = "accounts.json";
    public static final String LAUNCHER_PROFILES_FILE = "launcher_profiles.json";

    // Network
    public static final int CONNECTION_TIMEOUT_SECONDS = 30;
    public static final int READ_TIMEOUT_SECONDS = 60;
    public static final int WRITE_TIMEOUT_SECONDS = 60;
    public static final int MAX_RETRIES = 3;
    public static final long RETRY_DELAY_MS = 1000;

    // UI
    public static final double DEFAULT_WINDOW_WIDTH = 1280;
    public static final double DEFAULT_WINDOW_HEIGHT = 780;
    public static final double MIN_WINDOW_WIDTH = 960;
    public static final double MIN_WINDOW_HEIGHT = 600;
    public static final String SIDEBAR_WIDTH = "260";
    public static final double ANIMATION_DURATION_MS = 200;
    public static final double ANIMATION_DURATION_LONG_MS = 350;

    // Java
    public static final String JAVA_17_VERSION = "17.0.12";
    public static final String JAVA_21_VERSION = "21.0.5";
    public static final String JAVA_DOWNLOAD_BASE_URL = "https://api.adoptium.net/v3/binary/latest/";
    public static final String JAVA_DOWNLOAD_LINUX_X64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_linux_hotspot_21.0.5_11.tar.gz";
    public static final String JAVA_DOWNLOAD_LINUX_ARM64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_linux_hotspot_21.0.5_11.tar.gz";
    public static final String JAVA_DOWNLOAD_WINDOWS_X64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_windows_hotspot_21.0.5_11.zip";
    public static final String JAVA_DOWNLOAD_WINDOWS_ARM64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_windows_hotspot_21.0.5_11.zip";
    public static final String JAVA_DOWNLOAD_MACOS_X64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_mac_hotspot_21.0.5_11.tar.gz";
    public static final String JAVA_DOWNLOAD_MACOS_ARM64 = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.5_11.tar.gz";

    // Validation
    public static final int MAX_RAM_MB = 65536;
    public static final int MIN_RAM_MB = 1024;
    public static final int RECOMMENDED_RAM_MB = 4096;

    private Constants() {
        throw new UnsupportedOperationException("Constants class cannot be instantiated");
    }
}
