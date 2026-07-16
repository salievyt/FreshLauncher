/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Modern button component with gradient backgrounds, glass morphism effects,
 * hover animations, and multiple style variants.
 */

package com.freshlauncher.ui.components;

import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Modern styled button with glass morphism effects and animations.
 * Supports primary, secondary, ghost, and danger variants.
 */
public class ModernButton extends Button {

    private final ButtonVariant variant;
    private final Timeline hoverTimeline = new Timeline();

    /**
     * Button style variants.
     */
    public enum ButtonVariant {
        PRIMARY,
        SECONDARY,
        GHOST,
        DANGER,
        SUCCESS
    }

    /**
     * Creates a modern button with the specified text.
     *
     * @param text    the button text
     * @param variant the button style variant
     */
    public ModernButton(@NotNull String text, @NotNull ButtonVariant variant) {
        super(text);
        this.variant = variant;
        initialize();
    }

    /**
     * Creates a primary modern button.
     *
     * @param text the button text
     */
    public ModernButton(@NotNull String text) {
        this(text, ButtonVariant.PRIMARY);
    }

    private void initialize() {
        setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.SEMI_BOLD, ThemeManager.Typography.BUTTON_SIZE));
        setCursor(Cursor.HAND);
        setPadding(new Insets(12, 28, 12, 28));
        setMinHeight(44);
        setMaxHeight(44);

        applyVariantStyle();

        // Hover animation
        setOnMouseEntered(e -> {
            Timeline scaleUp = new Timeline(
                    new KeyFrame(Duration.millis(150),
                            new KeyValue(scaleXProperty(), 1.03, Interpolator.EASE_OUT),
                            new KeyValue(scaleYProperty(), 1.03, Interpolator.EASE_OUT))
            );
            scaleUp.play();
            applyHoverStyle(true);
        });

        setOnMouseExited(e -> {
            Timeline scaleDown = new Timeline(
                    new KeyFrame(Duration.millis(150),
                            new KeyValue(scaleXProperty(), 1.0, Interpolator.EASE_OUT),
                            new KeyValue(scaleYProperty(), 1.0, Interpolator.EASE_OUT))
            );
            scaleDown.play();
            applyHoverStyle(false);
        });

        // Click animation
        setOnMousePressed(e -> {
            Timeline press = new Timeline(
                    new KeyFrame(Duration.millis(50),
                            new KeyValue(scaleXProperty(), 0.97, Interpolator.EASE_OUT),
                            new KeyValue(scaleYProperty(), 0.97, Interpolator.EASE_OUT))
            );
            press.play();
        });

        // Focus style
        focusedProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal) {
                setEffect(ThemeManager.Shadows.GLOW);
            } else {
                setEffect(null);
            }
        });
    }

    private void applyVariantStyle() {
        switch (variant) {
            case PRIMARY -> {
                setTextFill(Color.WHITE);
                setStyle(String.format(
                        "-fx-background-color: %s; -fx-background-radius: %f;" +
                        "-fx-effect: dropshadow(gaussian, %s, 15, 0.3, 0, 4);",
                        ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY),
                        ThemeManager.Radii.BUTTON,
                        ThemeManager.toRgbaString(ThemeManager.Colors.PRIMARY_GLOW)
                ));
            }
            case SECONDARY -> {
                setTextFill(ThemeManager.Colors.TEXT_PRIMARY);
                setStyle(String.format(
                        "-fx-background-color: %s; -fx-background-radius: %f;" +
                        "-fx-border-color: %s; -fx-border-width: 1; -fx-border-radius: %f;",
                        ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.08)),
                        ThemeManager.Radii.BUTTON,
                        ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.15)),
                        ThemeManager.Radii.BUTTON
                ));
            }
            case GHOST -> {
                setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
                setStyle(String.format(
                        "-fx-background-color: transparent; -fx-background-radius: %f;",
                        ThemeManager.Radii.BUTTON
                ));
            }
            case DANGER -> {
                setTextFill(Color.WHITE);
                setStyle(String.format(
                        "-fx-background-color: %s; -fx-background-radius: %f;",
                        ThemeManager.toRgbString(ThemeManager.Colors.ERROR),
                        ThemeManager.Radii.BUTTON
                ));
            }
            case SUCCESS -> {
                setTextFill(Color.WHITE);
                setStyle(String.format(
                        "-fx-background-color: %s; -fx-background-radius: %f;",
                        ThemeManager.toRgbString(ThemeManager.Colors.SUCCESS),
                        ThemeManager.Radii.BUTTON
                ));
            }
        }
    }

    private void applyHoverStyle(boolean hover) {
        switch (variant) {
            case PRIMARY -> {
                if (hover) {
                    setStyle(String.format(
                            "-fx-background-color: %s; -fx-background-radius: %f;" +
                            "-fx-effect: dropshadow(gaussian, %s, 25, 0.4, 0, 6);",
                            ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY_LIGHT),
                            ThemeManager.Radii.BUTTON,
                            ThemeManager.toRgbaString(ThemeManager.Colors.PRIMARY_GLOW)
                    ));
                } else {
                    applyVariantStyle();
                }
            }
            case SECONDARY -> {
                if (hover) {
                    setStyle(String.format(
                            "-fx-background-color: %s; -fx-background-radius: %f;" +
                            "-fx-border-color: %s; -fx-border-width: 1; -fx-border-radius: %f;",
                            ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.12)),
                            ThemeManager.Radii.BUTTON,
                            ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.25)),
                            ThemeManager.Radii.BUTTON
                    ));
                } else {
                    applyVariantStyle();
                }
            }
            case GHOST -> {
                if (hover) {
                    setTextFill(ThemeManager.Colors.TEXT_PRIMARY);
                    setStyle(String.format(
                            "-fx-background-color: %s; -fx-background-radius: %f;",
                            ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.08)),
                            ThemeManager.Radii.BUTTON
                    ));
                } else {
                    applyVariantStyle();
                }
            }
            default -> applyVariantStyle();
        }
    }

    /**
     * Sets the button width to fill its container.
     */
    public void setFullWidth() {
        setMaxWidth(Double.MAX_VALUE);
    }
}
