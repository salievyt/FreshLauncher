/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Home page displaying welcome banner, system stats, and quick actions.
 */

package com.freshlauncher.ui.pages;

import com.freshlauncher.infrastructure.utils.SystemInfo;
import com.freshlauncher.ui.components.ModernButton;
import com.freshlauncher.ui.components.ModernCard;
import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * Home page with welcome banner, system stats, and quick actions.
 */
public class HomePage extends VBox {

    private Label ramValue;
    private Label cpuValue;
    private final Timeline updateTimeline;

    /**
     * Creates the home page.
     */
    public HomePage() {
        super(24);
        setPadding(new Insets(32, 40, 32, 40));
        setMaxWidth(Double.MAX_VALUE);
        setMaxHeight(Double.MAX_VALUE);

        StackPane banner = createBanner();
        GridPane statsGrid = createStatsGrid();
        HBox infoRow = createInfoRow();

        Label newsTitle = new Label("Latest News");
        newsTitle.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H3_SIZE));
        newsTitle.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        HBox newsCards = new HBox(16);
        newsCards.getChildren().addAll(
                ModernCard.createInfoCard("Welcome to FreshLauncher",
                        "A modern, fast and beautiful Minecraft launcher with full mod support and auto-updates."),
                ModernCard.createInfoCard("Version 2.0.0 Released",
                        "New UI, better performance, Discord RPC, Java auto-download, and many more features!"),
                ModernCard.createInfoCard("Multi-Platform Support",
                        "Windows, macOS (Intel & Apple Silicon), and Linux are fully supported.")
        );

        getChildren().addAll(banner, statsGrid, infoRow, newsTitle, newsCards);

        // Live updates
        updateTimeline = new Timeline(
                new KeyFrame(Duration.seconds(3), e -> updateStats())
        );
        updateTimeline.setCycleCount(Animation.INDEFINITE);
        updateTimeline.play();

        // Fade in animation
        setOpacity(0);
        Timeline fadeIn = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(opacityProperty(), 0, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(300), new KeyValue(opacityProperty(), 1, Interpolator.EASE_OUT))
        );
        fadeIn.play();
    }

    private @NotNull StackPane createBanner() {
        StackPane banner = new StackPane();
        banner.setMinHeight(200);
        banner.setMaxHeight(200);
        banner.setPadding(new Insets(32, 40, 32, 40));

        banner.setBackground(new Background(
                new BackgroundFill(
                        ThemeManager.Colors.GRADIENT_BANNER,
                        new CornerRadii(20), Insets.EMPTY
                )
        ));

        banner.setStyle("-fx-background-radius: 20; " +
                "-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1)) + "; " +
                "-fx-border-width: 1; -fx-border-radius: 20;");

        VBox content = new VBox(8);
        content.setAlignment(Pos.CENTER_LEFT);

        Label welcomeLabel = new Label("Welcome to FreshLauncher");
        welcomeLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, 32));
        welcomeLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        Label subtitleLabel = new Label("The most modern Minecraft launcher. Jump in and play!");
        subtitleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, 16));
        subtitleLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);

        HBox buttonRow = new HBox(12);
        buttonRow.setAlignment(Pos.CENTER_LEFT);
        buttonRow.setPadding(new Insets(8, 0, 0, 0));

        ModernButton playButton = new ModernButton("▶  Play Minecraft");
        playButton.setStyle("-fx-background-color: #00D1B2; -fx-background-radius: 12; " +
                "-fx-text-fill: white; -fx-font-size: 16; -fx-padding: 14 32; " +
                "-fx-effect: dropshadow(gaussian, rgba(0,209,178,0.3), 20, 0.3, 0, 4);");

        ModernButton newsButton = new ModernButton("What's New", ModernButton.ButtonVariant.SECONDARY);

        buttonRow.getChildren().addAll(playButton, newsButton);
        content.getChildren().addAll(welcomeLabel, subtitleLabel, buttonRow);

        Label decoration = new Label("⛏");
        decoration.setFont(Font.font(64));
        decoration.setOpacity(0.15);
        decoration.setTranslateY(-10);
        StackPane.setAlignment(decoration, Pos.CENTER_RIGHT);
        StackPane.setMargin(decoration, new Insets(0, 40, 0, 0));

        banner.getChildren().addAll(content, decoration);
        return banner;
    }

    private @NotNull GridPane createStatsGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(16);
        grid.setMaxWidth(Double.MAX_VALUE);

        ColumnConstraints col = new ColumnConstraints();
        col.setPercentWidth(25);
        grid.getColumnConstraints().addAll(col, col, col, col);

        ramValue = new Label(SystemInfo.getUsedMemoryMB() + " / " + SystemInfo.getMaxMemoryMB() + " MB");
        VBox ramCard = createStatCard("💾", "RAM Usage", ramValue, ThemeManager.Colors.PRIMARY);

        cpuValue = new Label(SystemInfo.getProcessCpuLoad() >= 0 ?
                String.format("%.1f%%", SystemInfo.getProcessCpuLoad()) : "N/A");
        VBox cpuCard = createStatCard("⚡", "CPU Usage", cpuValue, ThemeManager.Colors.SUCCESS);

        Label versionVal = new Label("v2.0.0");
        VBox versionCard = createStatCard("⛏", "Launcher Version", versionVal, ThemeManager.Colors.ACCENT);

        Label mcVersionVal = new Label("1.21");
        VBox mcCard = createStatCard("🎮", "Minecraft Version", mcVersionVal, ThemeManager.Colors.INFO);

        grid.add(ramCard, 0, 0);
        grid.add(cpuCard, 1, 0);
        grid.add(versionCard, 2, 0);
        grid.add(mcCard, 3, 0);

        return grid;
    }

    private @NotNull VBox createStatCard(@NotNull String icon, @NotNull String title,
                                         @NotNull Label valueLabel, @NotNull Color accentColor) {
        VBox card = new VBox(12);
        card.setPadding(new Insets(20));
        card.setBackground(new Background(
                new BackgroundFill(ThemeManager.Colors.BG_CARD, new CornerRadii(16), Insets.EMPTY)
        ));
        card.setStyle("-fx-background-radius: 16; " +
                "-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.06)) + "; " +
                "-fx-border-width: 1; -fx-border-radius: 16;");

        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        Label iconLabel = new Label(icon);
        iconLabel.setFont(Font.font(24));

        Label titleLabel = new Label(title);
        titleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.MEDIUM, ThemeManager.Typography.SMALL_SIZE));
        titleLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);

        header.getChildren().addAll(iconLabel, titleLabel);

        VBox valueBox = new VBox(4);
        valueLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H3_SIZE));
        valueLabel.setTextFill(accentColor);

        Label statusLabel = new Label("Live");
        statusLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.CAPTION_SIZE));
        statusLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        valueBox.getChildren().addAll(valueLabel, statusLabel);
        card.getChildren().addAll(header, valueBox);

        return card;
    }

    private @NotNull HBox createInfoRow() {
        HBox row = new HBox(24);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(8, 0, 8, 0));

        Label javaLabel = new Label("Java: " + SystemInfo.getJavaVersion());
        javaLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.SMALL_SIZE));
        javaLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        Label osLabel = new Label("OS: " + SystemInfo.getOsVersion());
        osLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.SMALL_SIZE));
        osLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        Label uptimeLabel = new Label("Uptime: " + SystemInfo.getUptimeFormatted());
        uptimeLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.SMALL_SIZE));
        uptimeLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        row.getChildren().addAll(javaLabel, osLabel, uptimeLabel);
        return row;
    }

    private void updateStats() {
        ramValue.setText(SystemInfo.getUsedMemoryMB() + " / " + SystemInfo.getMaxMemoryMB() + " MB");
        double cpu = SystemInfo.getProcessCpuLoad();
        if (cpu >= 0) {
            cpuValue.setText(String.format("%.1f%%", cpu));
        }
    }

    public void stopUpdates() {
        if (updateTimeline != null) {
            updateTimeline.stop();
        }
    }
}
