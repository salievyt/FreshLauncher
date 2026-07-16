/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Main application window orchestrating the entire UI.
 * Contains sidebar navigation, page content area with animated transitions,
 * and status bar. Manages navigation between all pages.
 */

package com.freshlauncher.ui.pages;

import com.freshlauncher.ui.components.Sidebar;
import com.freshlauncher.ui.components.StatusBar;
import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import com.freshlauncher.infrastructure.logging.LauncherLogger;

import java.util.HashMap;
import java.util.Map;

/**
 * Main application window for FreshLauncher.
 * Manages the complete UI layout including sidebar, all pages, and status bar.
 */
public class MainWindow {

    private static final Logger log = LauncherLogger.create(MainWindow.class);

    private final Stage stage;
    private final Scene scene;
    private final VBox root;
    private final StackPane contentArea;
    private final Sidebar sidebar;
    private final StatusBar statusBar;
    private final Map<String, Node> pageCache = new HashMap<>();
    private Node currentPage;

    /**
     * Creates the main window.
     *
     * @param stage the primary JavaFX stage
     */
    public MainWindow(@NotNull Stage stage) {
        this.stage = stage;
        configureStage();

        root = new VBox();

        HBox mainContent = new HBox();

        sidebar = createSidebar();
        sidebar.setMinWidth(260);
        sidebar.setMaxWidth(260);

        contentArea = new StackPane();
        contentArea.setStyle(String.format(
                "-fx-background-color: %s;",
                ThemeManager.toRgbString(ThemeManager.Colors.BG_DARK)
        ));
        HBox.setHgrow(contentArea, Priority.ALWAYS);

        mainContent.getChildren().addAll(sidebar, contentArea);
        VBox.setVgrow(mainContent, Priority.ALWAYS);

        statusBar = new StatusBar();
        root.getChildren().addAll(mainContent, statusBar);

        scene = new Scene(root, 1280, 780);
        scene.setFill(Color.TRANSPARENT);

        ThemeManager.getInstance().initialize(scene);
        stage.setScene(scene);

        navigateTo("home");
        log.info("Main window initialized");
    }

    private void configureStage() {
        stage.setTitle("FreshLauncher");
        stage.setMinWidth(960);
        stage.setMinHeight(600);
        stage.centerOnScreen();
    }

    private @NotNull Sidebar createSidebar() {
        Sidebar sidebar = new Sidebar();

        sidebar.addSection("Navigation")
                .addNavItem(new Sidebar.NavItemData("home", "Home", "🏠"))
                .addNavItem(new Sidebar.NavItemData("play", "Play", "🎮"))
                .addNavItem(new Sidebar.NavItemData("news", "News", "📰"))
                .addNavItem(new Sidebar.NavItemData("builds", "Builds", "📦"))
                .addNavItem(new Sidebar.NavItemData("mods", "Mods", "🧩"))
                .addNavItem(new Sidebar.NavItemData("java", "Java", "☕"));

        sidebar.addSection("Account")
                .addNavItem(new Sidebar.NavItemData("profile", "Profile", "👤"))
                .addNavItem(new Sidebar.NavItemData("settings", "Settings", "⚙"));

        sidebar.setOnNavigation(this::navigateTo);

        return sidebar;
    }

    /**
     * Navigates to a page by ID with smooth transition.
     *
     * @param pageId the page ID to navigate to
     */
    public void navigateTo(@NotNull String pageId) {
        Node page = pageCache.computeIfAbsent(pageId, this::createPage);

        if (page == null) {
            log.warn("Unknown page: {}", pageId);
            return;
        }

        if (currentPage != null && currentPage != page) {
            animatePageTransition(currentPage, page);
        } else if (currentPage == null) {
            contentArea.getChildren().add(page);
            FadeTransition fadeIn = new FadeTransition(Duration.millis(300), page);
            fadeIn.setFromValue(0);
            fadeIn.setToValue(1);
            fadeIn.play();
        }

        currentPage = page;
        sidebar.setActiveItem(pageId);
    }

    /**
     * Creates the appropriate page for the given navigation ID.
     */
    private @NotNull Node createPage(@NotNull String pageId) {
        return switch (pageId) {
            case "home" -> {
                log.debug("Creating home page");
                yield new HomePage();
            }
            case "play" -> {
                log.debug("Creating play page");
                yield new PlayPage();
            }
            case "news" -> {
                log.debug("Creating news page");
                yield new NewsPage();
            }
            case "builds" -> {
                log.debug("Creating builds page");
                yield createPlaceholderPage("📦 Game Builds",
                        "Browse and install curated game builds: Survival, SkyBlock, Creative, MiniGames, PvP.");
            }
            case "mods" -> {
                log.debug("Creating mods page");
                yield createPlaceholderPage("🧩 Mod Manager",
                        "Manage your Minecraft mods: install, remove, update, enable/disable.");
            }
            case "java" -> {
                log.debug("Creating java page");
                yield createPlaceholderPage("☕ Java Manager",
                        "Manage Java runtimes: auto-download Java 17/21, select runtime for Minecraft.");
            }
            case "profile" -> {
                log.debug("Creating profile page");
                yield createPlaceholderPage("👤 Profile",
                        "View your account information, avatar, UUID, and game statistics.");
            }
            case "settings" -> {
                log.debug("Creating settings page");
                yield createPlaceholderPage("⚙ Settings",
                        "Configure launcher settings: RAM, Java, theme, language, and more.");
            }
            default -> {
                log.warn("Unknown page requested: {}", pageId);
                yield createPlaceholderPage(pageId, "Page under construction");
            }
        };
    }

    /**
     * Creates a styled placeholder page for pages not yet fully implemented.
     */
    private @NotNull StackPane createPlaceholderPage(@NotNull String title,
                                                      @NotNull String description) {
        StackPane page = new StackPane();
        page.setPadding(new Insets(32));
        page.setStyle(String.format(
                "-fx-background-color: %s;",
                ThemeManager.toRgbString(ThemeManager.Colors.BG_DARK)
        ));

        VBox content = new VBox(16);
        content.setAlignment(javafx.geometry.Pos.CENTER);

        // Extract icon from title (first emoji)
        String icon = title.length() > 0 && title.codePointAt(0) > 0xFFFF ?
                title.substring(0, title.offsetByCodePoints(0, 1)) : "📄";
        String cleanTitle = title.replace(icon, "").trim();

        Label iconLabel = new Label(icon);
        iconLabel.setFont(Font.font(48));

        Label titleLabel = new Label(cleanTitle);
        titleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H1_SIZE));
        titleLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        Label descLabel = new Label(description);
        descLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.BODY_SIZE));
        descLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
        descLabel.setWrapText(true);
        descLabel.setMaxWidth(500);
        descLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        Label comingSoon = new Label("Coming soon in the next update");
        comingSoon.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.MEDIUM, ThemeManager.Typography.SMALL_SIZE));
        comingSoon.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);
        comingSoon.setPadding(new Insets(24, 0, 0, 0));

        content.getChildren().addAll(iconLabel, titleLabel, descLabel, comingSoon);
        page.getChildren().add(content);

        return page;
    }

    /**
     * Animates transition between old and new pages.
     */
    private void animatePageTransition(@NotNull Node oldPage, @NotNull Node newPage) {
        newPage.setOpacity(0);
        newPage.setTranslateX(30);
        contentArea.getChildren().add(newPage);

        FadeTransition fadeOut = new FadeTransition(Duration.millis(150), oldPage);
        fadeOut.setToValue(0);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(250), newPage);
        fadeIn.setFromValue(0);
        fadeIn.setToValue(1);

        TranslateTransition slideIn = new TranslateTransition(Duration.millis(250), newPage);
        slideIn.setFromX(30);
        slideIn.setToX(0);

        ParallelTransition transition = new ParallelTransition(fadeIn, slideIn);

        fadeOut.setOnFinished(e -> contentArea.getChildren().remove(oldPage));
        fadeOut.play();
        transition.play();
    }

    /**
     * Returns the scene for this window.
     *
     * @return the JavaFX scene
     */
    public @NotNull Scene getScene() {
        return scene;
    }

    /**
     * Shows the window.
     */
    public void show() {
        stage.show();
    }

    /**
     * Returns the underlying stage.
     */
    public @NotNull Stage getStage() {
        return stage;
    }
}
