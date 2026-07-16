/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Modern card component with glass morphism styling, hover animations,
 * and support for various display modes.
 */

package com.freshlauncher.ui.components;

import com.freshlauncher.ui.theme.ThemeManager;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Modern card UI component with glass morphism effects.
 * Used throughout the launcher for displaying content cards,
 * stat cards, and interactive elements.
 */
public class ModernCard extends StackPane {

    private final VBox contentContainer;
    private final Label titleLabel;
    private final Label subtitleLabel;
    private final Label valueLabel;
    private final Region iconRegion;
    private boolean hoverable = true;

    /**
     * Creates a modern card with the specified title.
     *
     * @param title the card title
     */
    public ModernCard(@NotNull String title) {
        this(title, null, null);
    }

    /**
     * Creates a modern card with title and subtitle.
     *
     * @param title    the card title
     * @param subtitle optional subtitle
     */
    public ModernCard(@NotNull String title, @Nullable String subtitle) {
        this(title, subtitle, null);
    }

    /**
     * Creates a modern card with title, subtitle, and value.
     *
     * @param title    the card title
     * @param subtitle optional subtitle
     * @param value    optional value text (large display)
     */
    public ModernCard(@NotNull String title, @Nullable String subtitle, @Nullable String value) {
        setPadding(new Insets(20));
        setMinHeight(120);

        // Glass morphism background
        setBackground(ThemeManager.GlassBackground.createCard());

        // Shadow
        setEffect(ThemeManager.Shadows.MEDIUM);

        // Rounded corners
        setStyle("-fx-background-radius: 16; -fx-cursor: hand;");

        // Content
        contentContainer = new VBox(8);
        contentContainer.setAlignment(Pos.TOP_LEFT);
        contentContainer.setMaxWidth(Double.MAX_VALUE);

        // Title
        titleLabel = new Label(title);
        titleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.SEMI_BOLD, ThemeManager.Typography.BODY_SIZE));
        titleLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);

        // Subtitle
        subtitleLabel = new Label(subtitle != null ? subtitle : "");
        subtitleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.MEDIUM, ThemeManager.Typography.SMALL_SIZE));
        subtitleLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);
        subtitleLabel.setWrapText(true);
        if (subtitle == null) subtitleLabel.setVisible(false);

        // Value (large text)
        valueLabel = new Label(value != null ? value : "");
        valueLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H2_SIZE));
        valueLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);
        if (value == null) valueLabel.setVisible(false);

        // Icon placeholder
        iconRegion = new Region();
        iconRegion.setPrefSize(40, 40);
        iconRegion.setVisible(false);

        contentContainer.getChildren().addAll(titleLabel, subtitleLabel, valueLabel, iconRegion);
        getChildren().add(contentContainer);

        // Hover animation
        setOnMouseEntered(e -> {
            if (hoverable) {
                setScaleX(1.02);
                setScaleY(1.02);
                setStyle("-fx-background-radius: 16; -fx-background-color: " +
                        ThemeManager.toRgbaString(Color.web("#282845", 0.9)) + ";");
            }
        });

        setOnMouseExited(e -> {
            if (hoverable) {
                setScaleX(1.0);
                setScaleY(1.0);
                setStyle("-fx-background-radius: 16; -fx-background-color: " +
                        ThemeManager.toRgbaString(ThemeManager.Colors.BG_CARD) + ";");
            }
        });

        // Transition
        setStyle(getStyle() + "-fx-transition: all 0.2s ease;");
    }

    /**
     * Sets the card value text.
     *
     * @param value the value to display
     */
    public void setValue(@NotNull String value) {
        valueLabel.setText(value);
        valueLabel.setVisible(true);
    }

    /**
     * Sets the subtitle text.
     *
     * @param subtitle the subtitle
     */
    public void setSubtitle(@NotNull String subtitle) {
        subtitleLabel.setText(subtitle);
        subtitleLabel.setVisible(true);
    }

    /**
     * Sets the card title.
     *
     * @param title the title
     */
    public void setTitle(@NotNull String title) {
        titleLabel.setText(title);
    }

    /**
     * Sets whether the card responds to hover effects.
     *
     * @param hoverable true if card should animate on hover
     */
    public void setHoverable(boolean hoverable) {
        this.hoverable = hoverable;
    }

    /**
     * Adds custom content to the card.
     *
     * @param node the node to add
     */
    public void addContent(@NotNull javafx.scene.Node node) {
        contentContainer.getChildren().add(node);
    }

    /**
     * Creates a stat card with a prominent value.
     *
     * @param title the stat title
     * @param value the stat value
     * @return the ModernCard
     */
    public static @NotNull ModernCard createStatCard(@NotNull String title, @NotNull String value) {
        return new ModernCard(title, null, value);
    }

    /**
     * Creates a small info card.
     *
     * @param title   the card title
     * @param content the card content
     * @return the ModernCard
     */
    public static @NotNull ModernCard createInfoCard(@NotNull String title, @NotNull String content) {
        ModernCard card = new ModernCard(title);
        card.setSubtitle(content);
        card.setHoverable(false);
        return card;
    }
}
