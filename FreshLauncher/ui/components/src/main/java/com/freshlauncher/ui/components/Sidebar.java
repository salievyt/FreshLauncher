/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Modern sidebar navigation component with glass morphism styling,
 * smooth animations, and navigation management.
 */

package com.freshlauncher.ui.components;

import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import com.freshlauncher.infrastructure.logging.LauncherLogger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Modern sidebar navigation with glass morphism styling.
 * Provides animated navigation items with active state tracking.
 */
public class Sidebar extends VBox {

    private static final Logger log = LauncherLogger.create(Sidebar.class);

    private final List<NavItem> navItems = new ArrayList<>();
    private VBox navContainer;
    private NavItem activeItem;
    private Consumer<String> onNavigation;

    /**
     * Navigation item data.
     */
    public static class NavItemData {
        private final String id;
        private final String label;
        private final String icon;
        private final @Nullable String badge;

        public NavItemData(@NotNull String id, @NotNull String label,
                           @NotNull String icon, @Nullable String badge) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.badge = badge;
        }

        public NavItemData(@NotNull String id, @NotNull String label, @NotNull String icon) {
            this(id, label, icon, null);
        }

        public @NotNull String getId() { return id; }
        public @NotNull String getLabel() { return label; }
        public @NotNull String getIcon() { return icon; }
        public @Nullable String getBadge() { return badge; }
    }

    /**
     * Creates the sidebar with navigation items.
     */
    public Sidebar() {
        super(ThemeManager.Spacing.SM);
        initializeSidebar();
    }

    private void initializeSidebar() {
        setPrefWidth(260);
        setMaxWidth(260);
        setMinWidth(260);
        setPadding(new Insets(20, 12, 20, 12));
        setStyle(String.format(
                "-fx-background-color: %s;" +
                "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.3), 20, 0, 4, 0);",
                ThemeManager.toRgbaString(ThemeManager.Colors.BG_DARK_SECONDARY)
        ));

        VBox header = createHeader();
        header.setPadding(new Insets(0, 8, 24, 8));

        navContainer = new VBox(4);
        navContainer.setFillWidth(true);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        Label versionLabel = new Label("FreshLauncher v2.0.0");
        versionLabel.setStyle(String.format(
                "-fx-text-fill: %s; -fx-font-size: 11px; -fx-padding: 8 8 0 8;",
                ThemeManager.toRgbaString(ThemeManager.Colors.TEXT_TERTIARY)
        ));

        getChildren().addAll(header, navContainer, spacer, versionLabel);
    }

    private @NotNull VBox createHeader() {
        VBox header = new VBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label iconLabel = new Label("⛏");
        iconLabel.setStyle(String.format(
                "-fx-font-size: 28px; -fx-text-fill: %s;",
                ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY)
        ));

        Label nameLabel = new Label("FreshLauncher");
        nameLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, 20));
        nameLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        header.getChildren().addAll(iconLabel, nameLabel);
        return header;
    }

    /**
     * Adds a navigation item to the sidebar.
     *
     * @param data the navigation item data
     * @return this sidebar for chaining
     */
    public @NotNull Sidebar addNavItem(@NotNull NavItemData data) {
        NavItem item = new NavItem(data);
        navItems.add(item);
        navContainer.getChildren().add(item);

        item.setOnMouseClicked(e -> {
            if (!item.isActive()) {
                setActiveItem(data.getId());
                if (onNavigation != null) {
                    onNavigation.accept(data.getId());
                }
            }
        });

        return this;
    }

    /**
     * Adds a section divider with label.
     *
     * @param label the section label
     * @return this sidebar for chaining
     */
    public @NotNull Sidebar addSection(@NotNull String label) {
        Label sectionLabel = new Label(label.toUpperCase());
        sectionLabel.setStyle(String.format(
                "-fx-text-fill: %s; -fx-font-size: 10px; -fx-font-weight: bold;" +
                "-fx-padding: 16 8 4 8; -fx-letter-spacing: 2px;",
                ThemeManager.toRgbaString(ThemeManager.Colors.TEXT_TERTIARY)
        ));
        navContainer.getChildren().add(sectionLabel);
        return this;
    }

    /**
     * Sets the active navigation item.
     *
     * @param id the item ID to activate
     */
    public void setActiveItem(@NotNull String id) {
        for (NavItem item : navItems) {
            boolean isActive = item.getData().getId().equals(id);
            item.setActive(isActive);
            if (isActive) {
                activeItem = item;
            }
        }
    }

    /**
     * Sets the navigation callback.
     *
     * @param callback called with item ID when navigation occurs
     */
    public void setOnNavigation(@NotNull Consumer<String> callback) {
        this.onNavigation = callback;
    }

    /**
     * Returns the currently active item ID.
     */
    public @Nullable String getActiveItemId() {
        return activeItem != null ? activeItem.getData().getId() : null;
    }

    /**
     * Individual navigation item component.
     */
    private static class NavItem extends HBox {
        private final NavItemData data;
        private boolean active;
        private final Label iconLabel;
        private final Label textLabel;
        private final Label badgeLabel;

        NavItem(@NotNull NavItemData data) {
            this.data = data;
            this.active = false;

            setAlignment(Pos.CENTER_LEFT);
            setPadding(new Insets(10, 14, 10, 14));
            setSpacing(12);
            setPrefHeight(44);
            setMaxWidth(Double.MAX_VALUE);

            setCursor(javafx.scene.Cursor.HAND);

            iconLabel = new Label(data.getIcon());
            iconLabel.setFont(Font.font(18));
            iconLabel.setMinWidth(28);

            textLabel = new Label(data.getLabel());
            textLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                    FontWeight.MEDIUM, ThemeManager.Typography.SIDEBAR_SIZE));
            textLabel.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(textLabel, Priority.ALWAYS);

            badgeLabel = new Label();
            if (data.getBadge() != null) {
                badgeLabel.setText(data.getBadge());
                badgeLabel.setStyle(String.format(
                        "-fx-background-color: %s; -fx-text-fill: white;" +
                        "-fx-font-size: 10px; -fx-font-weight: bold;" +
                        "-fx-background-radius: 10; -fx-padding: 2 8 2 8;",
                        ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY)
                ));
            } else {
                badgeLabel.setVisible(false);
                badgeLabel.setManaged(false);
            }

            getChildren().addAll(iconLabel, textLabel, badgeLabel);

            setOnMouseEntered(e -> updateStyle(true));
            setOnMouseExited(e -> updateStyle(false));

            updateStyle(false);
        }

        private void updateStyle(boolean hover) {
            String bgColor;
            String textColor;

            if (active) {
                bgColor = ThemeManager.toRgbaString(ThemeManager.Colors.SURFACE_HOVER);
                textColor = ThemeManager.toRgbString(ThemeManager.Colors.TEXT_PRIMARY);
            } else if (hover) {
                bgColor = ThemeManager.toRgbaString(ThemeManager.Colors.SURFACE_LIGHT);
                textColor = ThemeManager.toRgbString(ThemeManager.Colors.TEXT_PRIMARY);
            } else {
                bgColor = "transparent";
                textColor = ThemeManager.toRgbString(ThemeManager.Colors.TEXT_SECONDARY);
            }

            setStyle(String.format(
                    "-fx-background-color: %s; -fx-background-radius: 10; " +
                    "-fx-cursor: hand; -fx-transition: all 0.2s ease;",
                    bgColor
            ));

            iconLabel.setTextFill(Color.web(textColor));
            textLabel.setTextFill(Color.web(textColor));
        }

        public @NotNull NavItemData getData() { return data; }
        public boolean isActive() { return active; }

        public void setActive(boolean active) {
            this.active = active;
            updateStyle(false);

            if (active) {
                setStyle(String.format(
                        "-fx-background-color: %s; -fx-background-radius: 10;",
                        ThemeManager.toRgbaString(ThemeManager.Colors.PRIMARY_DARK)
                ));
            }
        }
    }
}
