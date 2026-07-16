/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Status bar component displaying real-time system information:
 * server status, online players, RAM usage, CPU usage, and game version.
 */

package com.freshlauncher.ui.components;

import com.freshlauncher.infrastructure.utils.SystemInfo;
import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * Bottom status bar showing launcher and system information.
 * Updates in real-time with smooth animations.
 */
public class StatusBar extends HBox {

    private final Label ramLabel;
    private final Label cpuLabel;
    private final Label serverStatusLabel;
    private final Label playersLabel;
    private final Label versionLabel;
    private final ProgressBar ramBar;
    private Timeline updateTimeline;

    /**
     * Creates the status bar.
     */
    public StatusBar() {
        setPadding(new Insets(8, 20, 8, 20));
        setMinHeight(36);
        setMaxHeight(36);
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(16);

        setBackground(new Background(
                new BackgroundFill(Color.web("#0A0A14", 0.8),
                        CornerRadii.EMPTY, Insets.EMPTY)
        ));

        setStyle("-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.05)) +
                "; -fx-border-width: 1 0 0 0;");

        // Server status
        HBox serverBox = createStatusIndicator("●", "Servers: Online", ThemeManager.Colors.ONLINE);
        serverStatusLabel = (Label) serverBox.getChildren().get(1);

        // Online players
        HBox playersBox = createStatusIndicator("👤", "0 online", ThemeManager.Colors.TEXT_TERTIARY);
        playersLabel = (Label) playersBox.getChildren().get(1);

        // Spacer
        Region leftSpacer = new Region();
        HBox.setHgrow(leftSpacer, Priority.ALWAYS);

        // RAM usage
        HBox ramBox = createStatusIndicator("", "RAM: ...", ThemeManager.Colors.TEXT_TERTIARY);
        ramLabel = (Label) ramBox.getChildren().get(1);

        ramBar = new ProgressBar(0);
        ramBar.setPrefWidth(60);
        ramBar.setPrefHeight(4);
        ramBar.setMaxHeight(4);
        ramBar.setMinHeight(4);
        ramBar.setStyle(String.format(
                "-fx-accent: %s; -fx-background-color: %s; -fx-background-radius: 2;",
                ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY),
                ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1))
        ));

        // CPU usage
        HBox cpuBox = createStatusIndicator("", "CPU: ...", ThemeManager.Colors.TEXT_TERTIARY);
        cpuLabel = (Label) cpuBox.getChildren().get(1);

        // Version
        HBox versionBox = createStatusIndicator("⛏", "FreshLauncher v2.0.0", ThemeManager.Colors.TEXT_TERTIARY);
        versionLabel = (Label) versionBox.getChildren().get(1);

        getChildren().addAll(
                serverBox, playersBox, leftSpacer,
                ramBox, ramBar, cpuBox, versionBox
        );

        startUpdates();
    }

    /**
     * Creates a status indicator with icon and label.
     */
    private @NotNull HBox createStatusIndicator(@NotNull String icon, @NotNull String text,
                                                 @NotNull Color textColor) {
        HBox box = new HBox(6);
        box.setAlignment(Pos.CENTER_LEFT);

        Label iconLabel = new Label(icon);
        iconLabel.setFont(Font.font(12));
        iconLabel.setTextFill(textColor);

        Label textLabel = new Label(text);
        textLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.CAPTION_SIZE));
        textLabel.setTextFill(textColor);

        box.getChildren().addAll(iconLabel, textLabel);
        return box;
    }

    /**
     * Starts the real-time update timer.
     */
    private void startUpdates() {
        updateTimeline = new Timeline(
                new KeyFrame(Duration.seconds(2), e -> updateInfo())
        );
        updateTimeline.setCycleCount(Animation.INDEFINITE);
        updateTimeline.play();
    }

    /**
     * Updates the displayed information.
     */
    private void updateInfo() {
        long usedMB = SystemInfo.getUsedMemoryMB();
        long maxMB = SystemInfo.getMaxMemoryMB();
        double percent = SystemInfo.getMemoryUsagePercent();

        ramLabel.setText(String.format("RAM: %d / %d MB", usedMB, maxMB > 0 ? maxMB : 0));
        ramBar.setProgress(percent / 100.0);

        String color;
        if (percent > 80) color = ThemeManager.toRgbString(ThemeManager.Colors.ERROR);
        else if (percent > 60) color = ThemeManager.toRgbString(ThemeManager.Colors.WARNING);
        else color = ThemeManager.toRgbString(ThemeManager.Colors.PRIMARY);

        ramBar.setStyle(String.format(
                "-fx-accent: %s; -fx-background-color: %s; -fx-background-radius: 2;",
                color, ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1))
        ));

        double cpuLoad = SystemInfo.getProcessCpuLoad();
        if (cpuLoad >= 0) {
            cpuLabel.setText(String.format("CPU: %.1f%%", cpuLoad));
        } else {
            cpuLabel.setText("CPU: N/A");
        }
    }

    /**
     * Sets the server status display.
     *
     * @param online      whether servers are online
     * @param playerCount the number of online players
     */
    public void setServerStatus(boolean online, int playerCount) {
        serverStatusLabel.setText(online ? "Servers: Online" : "Servers: Offline");
        serverStatusLabel.setTextFill(online ? ThemeManager.Colors.ONLINE : ThemeManager.Colors.ERROR);
        playersLabel.setText(playerCount + " online");
    }

    /**
     * Stops the real-time updates.
     */
    public void stopUpdates() {
        if (updateTimeline != null) {
            updateTimeline.stop();
        }
    }
}
