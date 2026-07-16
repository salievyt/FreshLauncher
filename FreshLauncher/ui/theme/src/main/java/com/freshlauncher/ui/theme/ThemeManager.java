/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Theme manager providing dark theme configuration with glass morphism effects,
 * smooth animations, rounded corners, material-inspired color palette,
 * and comprehensive styling system.
 */

package com.freshlauncher.ui.theme;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import com.freshlauncher.infrastructure.logging.LauncherLogger;

/**
 * Central theme management system for FreshLauncher.
 * Provides a complete dark theme with glass morphism effects, material colors,
 * and smooth animations.
 * <p>
 * Features:
 * - Glass morphism (frosted glass) backgrounds
 * - Gaussian blur effects
 * - Smooth animations and transitions
 * - Rounded corners throughout
 * - Material-inspired color palette
 * - Support for light/dark themes
 * - HiDPI and Retina display support
 */
public class ThemeManager {

    private static final Logger log = LauncherLogger.create(ThemeManager.class);

    private static ThemeManager instance;
    private Theme currentTheme = Theme.DARK;
    private Scene mainScene;

    /**
     * Theme type enumeration.
     */
    public enum Theme {
        DARK,
        LIGHT,
        SYSTEM
    }

    /**
     * Color palette with all theme colors.
     */
    public static class Colors {

        // Primary colors
        public static final Color PRIMARY = Color.web("#6C63FF");
        public static final Color PRIMARY_LIGHT = Color.web("#8B85FF");
        public static final Color PRIMARY_DARK = Color.web("#4A42CC");
        public static final Color PRIMARY_GLOW = Color.web("#6C63FF", 0.3);

        // Accent colors
        public static final Color ACCENT = Color.web("#00D1B2");
        public static final Color ACCENT_LIGHT = Color.web("#00E6C9");
        public static final Color ACCENT_DARK = Color.web("#00A896");

        // Background colors (Dark theme)
        public static final Color BG_DARK = Color.web("#0F0F1A");
        public static final Color BG_DARK_SECONDARY = Color.web("#1A1A2E");
        public static final Color BG_DARK_TERTIARY = Color.web("#232342");
        public static final Color BG_CARD = Color.web("#1E1E3A", 0.85);
        public static final Color BG_GLASS = Color.web("#1A1A2E", 0.45);

        // Background colors (Light theme)
        public static final Color BG_LIGHT = Color.web("#F5F5FA");
        public static final Color BG_LIGHT_SECONDARY = Color.web("#EBEBF5");
        public static final Color BG_LIGHT_CARD = Color.web("#FFFFFF", 0.85);

        // Surface colors
        public static final Color SURFACE = Color.web("#1E1E3A");
        public static final Color SURFACE_LIGHT = Color.web("#282845");
        public static final Color SURFACE_HOVER = Color.web("#32325A");

        // Text colors
        public static final Color TEXT_PRIMARY = Color.web("#F0F0FF");
        public static final Color TEXT_SECONDARY = Color.web("#A0A0C0");
        public static final Color TEXT_TERTIARY = Color.web("#6B6B8C");
        public static final Color TEXT_PRIMARY_LIGHT = Color.web("#1A1A2E");
        public static final Color TEXT_SECONDARY_LIGHT = Color.web("#4A4A6A");

        // Status colors
        public static final Color SUCCESS = Color.web("#00D1B2");
        public static final Color WARNING = Color.web("#FFD93D");
        public static final Color ERROR = Color.web("#FF6B6B");
        public static final Color INFO = Color.web("#6C63FF");
        public static final Color ONLINE = Color.web("#00D1B2");
        public static final Color OFFLINE = Color.web("#6B6B8C");

        // Gradient definitions
        public static final LinearGradient GRADIENT_PRIMARY = new LinearGradient(
                0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#6C63FF")),
                new Stop(1, Color.web("#8B85FF"))
        );

        public static final LinearGradient GRADIENT_ACCENT = new LinearGradient(
                0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#00D1B2")),
                new Stop(1, Color.web("#00E6C9"))
        );

        public static final LinearGradient GRADIENT_BG = new LinearGradient(
                0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#0F0F1A")),
                new Stop(1, Color.web("#1A1A2E"))
        );

        public static final LinearGradient GRADIENT_BG_LIGHT = new LinearGradient(
                0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#F5F5FA")),
                new Stop(1, Color.web("#EBEBF5"))
        );

        public static final LinearGradient GRADIENT_BANNER = new LinearGradient(
                0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#6C63FF", 0.4)),
                new Stop(0.5, Color.web("#00D1B2", 0.1)),
                new Stop(1, Color.web("#FF6B6B", 0.2))
        );

        private Colors() {}
    }

    /**
     * Drop shadow presets.
     */
    public static class Shadows {
        public static final DropShadow SMALL = createShadow(8, 0.15);
        public static final DropShadow MEDIUM = createShadow(15, 0.2);
        public static final DropShadow LARGE = createShadow(25, 0.25);
        public static final DropShadow GLOW = createGlow();
        public static final DropShadow BUTTON = createShadow(10, 0.3);

        private static DropShadow createShadow(int radius, double opacity) {
            DropShadow shadow = new DropShadow();
            shadow.setBlurType(BlurType.GAUSSIAN);
            shadow.setRadius(radius);
            shadow.setColor(Color.web("#000000", opacity));
            shadow.setOffsetY(radius > 10 ? 4 : 2);
            return shadow;
        }

        private static DropShadow createGlow() {
            DropShadow glow = new DropShadow();
            glow.setBlurType(BlurType.GAUSSIAN);
            glow.setRadius(20);
            glow.setColor(Colors.PRIMARY_GLOW);
            return glow;
        }

        private Shadows() {}
    }

    /**
     * Glass morphism background effect.
     * Creates a frosted glass appearance with blur and transparency.
     */
    public static class GlassBackground {
        private static final double DEFAULT_OPACITY = 0.45;
        private static final double DEFAULT_BLUR_RADIUS = 10;

        /**
         * Creates a glass morphism background.
         *
         * @return Background with frosted glass effect
         */
        public static @NotNull Background create() {
            return create(DEFAULT_OPACITY, DEFAULT_BLUR_RADIUS, null);
        }

        /**
         * Creates a glass morphism background with custom parameters.
         *
         * @param opacity     the background opacity (0.0 - 1.0)
         * @param blurRadius  the blur radius for the glass effect
         * @param borderColor optional border color
         * @return Background with frosted glass effect
         */
        public static @NotNull Background create(double opacity, double blurRadius,
                                                 @Nullable Color borderColor) {
            // Glass background with semi-transparent color
            BackgroundFill glassFill = new BackgroundFill(
                    Color.web("#1A1A2E", opacity),
                    new CornerRadii(16),
                    Insets.EMPTY
            );

            // Optional border
            if (borderColor != null) {
                return new Background(
                        glassFill,
                        new BackgroundFill(
                                Color.TRANSPARENT,
                                new CornerRadii(16),
                                Insets.EMPTY
                        )
                );
            }

            return new Background(glassFill);
        }

        /**
         * Creates a glass card effect with border.
         *
         * @return styled Background
         */
        public static @NotNull Background createCard() {
            return new Background(
                    new BackgroundFill(
                            Colors.BG_CARD,
                            new CornerRadii(16),
                            Insets.EMPTY
                    )
            );
        }

        private GlassBackground() {}
    }

    /**
     * Typography system with Google Material-style fonts.
     */
    public static class Typography {
        // Font sizes
        public static final double H1_SIZE = 28;
        public static final double H2_SIZE = 24;
        public static final double H3_SIZE = 20;
        public static final double BODY_SIZE = 14;
        public static final double SMALL_SIZE = 12;
        public static final double CAPTION_SIZE = 11;
        public static final double BUTTON_SIZE = 14;
        public static final double SIDEBAR_SIZE = 15;
        public static final double BADGE_SIZE = 10;

        // Font weights
        public static final FontWeight LIGHT = FontWeight.LIGHT;
        public static final FontWeight REGULAR = FontWeight.NORMAL;
        public static final FontWeight MEDIUM = FontWeight.MEDIUM;
        public static final FontWeight SEMI_BOLD = FontWeight.SEMI_BOLD;
        public static final FontWeight BOLD = FontWeight.BOLD;

        private static boolean fontsLoaded = false;

        /**
         * Loads custom fonts (Inter or system fallback).
         */
        public static void loadFonts() {
            if (fontsLoaded) return;

            try {
                // Try to load Inter font from resources
                var fontStream = ThemeManager.class.getResourceAsStream("/fonts/Inter-Regular.ttf");
                if (fontStream != null) {
                    Font.loadFont(fontStream, BODY_SIZE);
                    log.debug("Loaded Inter font family");
                }

                fontStream = ThemeManager.class.getResourceAsStream("/fonts/Inter-SemiBold.ttf");
                if (fontStream != null) {
                    Font.loadFont(fontStream, BODY_SIZE);
                }

                fontStream = ThemeManager.class.getResourceAsStream("/fonts/Inter-Bold.ttf");
                if (fontStream != null) {
                    Font.loadFont(fontStream, BODY_SIZE);
                }
            } catch (Exception e) {
                log.debug("Using system fonts: {}", e.getMessage());
            }

            fontsLoaded = true;
        }

        /**
         * Gets the default font family.
         */
        public static @NotNull String getFontFamily() {
            return "'Inter', 'Segoe UI', 'SF Pro Display', -apple-system, sans-serif";
        }

        private Typography() {}
    }

    /**
     * Animation utilities for smooth transitions.
     */
    public static class Animations {
        private static final Duration DEFAULT_DURATION = Duration.millis(200);
        private static final Duration LONG_DURATION = Duration.millis(350);
        private static final Interpolator EASE_OUT = Interpolator.EASE_OUT;
        private static final Interpolator EASE_IN_OUT = Interpolator.EASE_BOTH;

        /**
         * Creates a fade-in animation for a node.
         *
         * @param node the node to animate
         * @return the Timeline
         */
        public static Timeline fadeIn(@NotNull Node node) {
            node.setOpacity(0);
            Timeline timeline = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new javafx.animation.KeyValue(node.opacityProperty(), 0)),
                    new KeyFrame(DEFAULT_DURATION,
                            new javafx.animation.KeyValue(node.opacityProperty(), 1, EASE_OUT))
            );
            timeline.setCycleCount(1);
            return timeline;
        }

        /**
         * Creates a slide-in animation from the bottom.
         *
         * @param node the node to animate
         * @return the Timeline
         */
        public static Timeline slideInUp(@NotNull Node node) {
            double startY = 20;
            node.setTranslateY(startY);
            node.setOpacity(0);

            Timeline timeline = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new javafx.animation.KeyValue(node.translateYProperty(), startY),
                            new javafx.animation.KeyValue(node.opacityProperty(), 0)),
                    new KeyFrame(DEFAULT_DURATION,
                            new javafx.animation.KeyValue(node.translateYProperty(), 0, EASE_OUT),
                            new javafx.animation.KeyValue(node.opacityProperty(), 1, EASE_OUT))
            );
            timeline.setCycleCount(1);
            return timeline;
        }

        /**
         * Creates a scale animation for hover effects.
         *
         * @param node     the node to animate
         * @param hoverIn  whether this is a hover-in or hover-out
         * @return the Timeline
         */
        public static Timeline scaleHover(@NotNull Node node, boolean hoverIn) {
            double targetScale = hoverIn ? 1.05 : 1.0;
            Timeline timeline = new Timeline(
                    new KeyFrame(Duration.millis(150),
                            new javafx.animation.KeyValue(node.scaleXProperty(), targetScale, EASE_OUT),
                            new javafx.animation.KeyValue(node.scaleYProperty(), targetScale, EASE_OUT))
            );
            timeline.setCycleCount(1);
            return timeline;
        }

        /**
         * Applies a transition when a scene is set.
         *
         * @param node the root node
         */
        public static void applySceneTransition(@NotNull Node node) {
            Timeline fadeIn = fadeIn(node);
            fadeIn.play();
        }

        private Animations() {}
    }

    /**
     * Radius constants for consistent rounded corners.
     */
    public static class Radii {
        public static final double BUTTON = 12;
        public static final double CARD = 16;
        public static final double MODAL = 20;
        public static final double INPUT = 10;
        public static final double BADGE = 8;
        public static final double AVATAR = 50;
        public static final double SIDEBAR = 0;
        public static final double TOOLTIP = 8;

        private Radii() {}
    }

    /**
     * Spacing constants for consistent layout.
     */
    public static class Spacing {
        public static final double XS = 4;
        public static final double SM = 8;
        public static final double MD = 16;
        public static final double LG = 24;
        public static final double XL = 32;
        public static final double XXL = 48;
        public static final double SECTION = 64;

        public static final Insets PADDING_SMALL = new Insets(SM);
        public static final Insets PADDING_MEDIUM = new Insets(MD);
        public static final Insets PADDING_LARGE = new Insets(LG);
        public static final Insets PADDING_CARD = new Insets(MD, LG, MD, LG);
        public static final Insets PADDING_SIDEBAR = new Insets(MD, SM, MD, SM);

        private Spacing() {}
    }

    /**
     * Returns the singleton ThemeManager instance.
     */
    public static synchronized @NotNull ThemeManager getInstance() {
        if (instance == null) {
            instance = new ThemeManager();
        }
        return instance;
    }

    private ThemeManager() {}

    /**
     * Initializes the theme on a scene.
     *
     * @param scene the JavaFX scene to apply the theme to
     */
    public void initialize(@NotNull Scene scene) {
        this.mainScene = scene;
        loadStylesheets(scene);
        applyTheme(currentTheme);
        log.info("Theme initialized: {}", currentTheme);
    }

    /**
     * Loads all stylesheets for the scene.
     */
    private void loadStylesheets(@NotNull Scene scene) {
        var stylesheets = scene.getStylesheets();

        // Add base styles
        addStylesheet(stylesheets, "/styles/base.css");
        addStylesheet(stylesheets, "/styles/components.css");
        addStylesheet(stylesheets, "/styles/animations.css");

        // Add theme-specific styles
        if (currentTheme == Theme.DARK) {
            addStylesheet(stylesheets, "/styles/theme-dark.css");
        } else {
            addStylesheet(stylesheets, "/styles/theme-light.css");
        }
    }

    /**
     * Safely adds a stylesheet if it exists.
     */
    private void addStylesheet(@NotNull javafx.collections.ObservableList<String> stylesheets,
                                @NotNull String path) {
        try {
            var url = getClass().getResource(path);
            if (url != null) {
                stylesheets.add(url.toExternalForm());
            } else {
                log.warn("Stylesheet not found: {}", path);
            }
        } catch (Exception e) {
            log.warn("Failed to load stylesheet {}: {}", path, e.getMessage());
        }
    }

    /**
     * Applies the selected theme to the scene.
     *
     * @param theme the theme to apply
     */
    public void applyTheme(@NotNull Theme theme) {
        this.currentTheme = theme;

        if (mainScene != null) {
            var root = mainScene.getRoot();

            if (theme == Theme.DARK) {
                root.setStyle(String.format(
                        "-fx-background-color: %s;",
                        toRgbString(Colors.BG_DARK)
                ));
            } else {
                root.setStyle(String.format(
                        "-fx-background-color: %s;",
                        toRgbString(Colors.BG_LIGHT)
                ));
            }

            // Reload stylesheets
            mainScene.getStylesheets().clear();
            loadStylesheets(mainScene);
        }
    }

    /**
     * Toggles between dark and light themes.
     */
    public void toggleTheme() {
        if (currentTheme == Theme.DARK) {
            applyTheme(Theme.LIGHT);
        } else {
            applyTheme(Theme.DARK);
        }
    }

    /**
     * Sets the current theme.
     */
    public void setTheme(@NotNull Theme theme) {
        applyTheme(theme);
    }

    /**
     * Returns the current theme.
     */
    public @NotNull Theme getCurrentTheme() {
        return currentTheme;
    }

    /**
     * Converts a JavaFX Color to a CSS rgb() string.
     */
    public static @NotNull String toRgbString(@NotNull Color color) {
        return String.format("rgb(%d, %d, %d)",
                (int) (color.getRed() * 255),
                (int) (color.getGreen() * 255),
                (int) (color.getBlue() * 255));
    }

    /**
     * Converts a JavaFX Color to a CSS rgba() string.
     */
    public static @NotNull String toRgbaString(@NotNull Color color) {
        return String.format("rgba(%d, %d, %d, %.2f)",
                (int) (color.getRed() * 255),
                (int) (color.getGreen() * 255),
                (int) (color.getBlue() * 255),
                color.getOpacity());
    }

    public static @NotNull String toRgbaString(@NotNull Color color, double opacity) {
        return String.format("rgba(%d, %d, %d, %.2f)",
                (int) (color.getRed() * 255),
                (int) (color.getGreen() * 255),
                (int) (color.getBlue() * 255),
                opacity);
    }
}
