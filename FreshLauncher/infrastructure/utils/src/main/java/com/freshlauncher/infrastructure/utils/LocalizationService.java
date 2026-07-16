/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Localization service providing internationalization support.
 * Supports English, Russian, and Kyrgyz languages.
 * Loads messages from .properties files and provides getString() access.
 */

package com.freshlauncher.infrastructure.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import com.freshlauncher.infrastructure.logging.LauncherLogger;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Localization service providing internationalization for the launcher.
 * Supports dynamic language switching without restart.
 * <p>
 * Supported languages: English (en), Russian (ru), Kyrgyz (ky)
 */
public final class LocalizationService {

    private static final Logger log = LauncherLogger.create(LocalizationService.class);
    private static final String BUNDLE_BASE = "lang.messages";
    private static final ConcurrentMap<String, String> CACHE = new ConcurrentHashMap<>();

    private static Locale currentLocale = Locale.getDefault();
    private static ResourceBundle bundle;

    // Supported locales
    public static final Locale LOCALE_ENGLISH = Locale.ENGLISH;
    public static final Locale LOCALE_RUSSIAN = Locale.of("ru");
    public static final Locale LOCALE_KYRGYZ = Locale.of("ky");

    private LocalizationService() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Initializes the localization system with the system default locale.
     */
    public static void initialize() {
        initialize(Locale.getDefault());
    }

    /**
     * Initializes the localization system with the specified locale.
     *
     * @param locale the locale to use
     */
    public static void initialize(@NotNull Locale locale) {
        currentLocale = locale;
        try {
            bundle = ResourceBundle.getBundle(BUNDLE_BASE, locale);
            CACHE.clear();
            log.info("Localization initialized for locale: {} ({})",
                    locale.getDisplayName(), locale.toLanguageTag());
        } catch (MissingResourceException e) {
            log.warn("Failed to load bundle for locale {}, falling back to English", locale);
            bundle = ResourceBundle.getBundle(BUNDLE_BASE, Locale.ENGLISH);
        }
    }

    /**
     * Gets a localized string for the given key.
     *
     * @param key the message key
     * @return the localized string, or the key if not found
     */
    public static @NotNull String getString(@NotNull String key) {
        if (bundle == null) {
            initialize();
        }
        return CACHE.computeIfAbsent(key, k -> {
            try {
                return bundle.getString(k);
            } catch (MissingResourceException e) {
                log.warn("Missing localization key: {}", k);
                return "!" + k + "!";
            }
        });
    }

    /**
     * Gets a localized string with formatted arguments.
     *
     * @param key  the message key
     * @param args the formatting arguments
     * @return the formatted localized string
     */
    public static @NotNull String getString(@NotNull String key, Object @NotNull ... args) {
        String pattern = getString(key);
        try {
            return MessageFormat.format(pattern, args);
        } catch (IllegalArgumentException e) {
            log.warn("Failed to format message: {} with args: {}", key, args);
            return pattern;
        }
    }

    /**
     * Changes the current language at runtime.
     *
     * @param locale the new locale
     */
    public static void setLocale(@NotNull Locale locale) {
        if (!locale.equals(currentLocale)) {
            CACHE.clear();
            initialize(locale);
        }
    }

    /**
     * Returns the current locale.
     *
     * @return the current locale
     */
    public static @NotNull Locale getCurrentLocale() {
        return currentLocale;
    }

    /**
     * Returns the language code (e.g., "en", "ru", "ky").
     *
     * @return the language code
     */
    public static @NotNull String getLanguageCode() {
        return currentLocale.getLanguage();
    }

    /**
     * Returns available locales.
     *
     * @return array of supported locales
     */
    public static @NotNull Locale[] getSupportedLocales() {
        return new Locale[]{LOCALE_ENGLISH, LOCALE_RUSSIAN, LOCALE_KYRGYZ};
    }

    /**
     * Returns the display name of the current locale in its own language.
     *
     * @return localized language name
     */
    public static @NotNull String getCurrentLanguageDisplay() {
        return switch (currentLocale.getLanguage()) {
            case "ru" -> "Русский";
            case "ky" -> "Кыргызча";
            default -> "English";
        };
    }
}
