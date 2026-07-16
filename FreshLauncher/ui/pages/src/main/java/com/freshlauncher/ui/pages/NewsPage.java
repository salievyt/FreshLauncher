/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * News page displaying fetched news articles with title, description,
 * image, date, and detail action buttons.
 */

package com.freshlauncher.ui.pages;

import com.freshlauncher.ui.components.ModernButton;
import com.freshlauncher.ui.theme.ThemeManager;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * News page showing launcher and Minecraft-related news.
 */
public class NewsPage extends ScrollPane {

    private final VBox content;

    public NewsPage() {
        setFitToWidth(true);
        setFitToHeight(true);
        setStyle("-fx-background-color: transparent;");

        content = new VBox(24);
        content.setPadding(new Insets(32, 40, 32, 40));
        content.setMaxWidth(Double.MAX_VALUE);

        VBox header = createHeader();
        content.getChildren().add(header);

        content.getChildren().add(createNewsCard(
                "🎉",
                "FreshLauncher 2.0.0 Released!",
                "We're excited to announce the release of FreshLauncher 2.0.0! " +
                        "This major update brings a completely redesigned UI with glass morphism effects, " +
                        "smooth animations, full mod support (Fabric, Forge, NeoForge, Quilt), " +
                        "Discord Rich Presence, Java auto-download, and much more!",
                "Today",
                "FreshLauncher Team"
        ));

        content.getChildren().add(createNewsCard(
                "⚡",
                "Performance Improvements",
                "Version 2.0.0 includes significant performance improvements across the board. " +
                        "The new MVVM architecture provides faster load times, reduced memory usage, " +
                        "and smoother animations.",
                "Yesterday",
                "Development Team"
        ));

        content.getChildren().add(createNewsCard(
                "🖥️",
                "Multi-Platform Support",
                "FreshLauncher now fully supports Windows 10/11, macOS (Intel & Apple Silicon), " +
                        "and Linux with native optimizations including HiDPI and Retina display support.",
                "2 days ago",
                "Engineering Team"
        ));

        content.getChildren().add(createNewsCard(
                "🛡️",
                "Enhanced Security Features",
                "SHA-256 file verification, JWT-based authentication, secure HTTPS communication, " +
                        "and a crash reporter make your account and game files more secure than ever.",
                "3 days ago",
                "Security Team"
        ));

        setContent(content);

        // Fade in
        setOpacity(0);
        Timeline fadeIn = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(opacityProperty(), 0, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(300), new KeyValue(opacityProperty(), 1, Interpolator.EASE_OUT))
        );
        fadeIn.play();
    }

    private @NotNull VBox createHeader() {
        VBox header = new VBox(4);
        header.setPadding(new Insets(0, 0, 8, 0));

        Label title = new Label("📰 News & Updates");
        title.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H2_SIZE));
        title.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        Label subtitle = new Label("Latest news and updates about FreshLauncher");
        subtitle.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.BODY_SIZE));
        subtitle.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);

        header.getChildren().addAll(title, subtitle);
        return header;
    }

    private @NotNull VBox createNewsCard(@NotNull String icon, @NotNull String title,
                                          @NotNull String description, @NotNull String date,
                                          @NotNull String author) {
        VBox card = new VBox(16);
        card.setPadding(new Insets(24));
        card.setBackground(new Background(
                new BackgroundFill(ThemeManager.Colors.BG_CARD, new CornerRadii(16), Insets.EMPTY)
        ));
        card.setStyle("-fx-background-radius: 16; " +
                "-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.06)) + "; " +
                "-fx-border-width: 1; -fx-border-radius: 16;");

        HBox topRow = new HBox(16);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label iconLabel = new Label(icon);
        iconLabel.setFont(Font.font(36));

        VBox titleBox = new VBox(4);
        VBox.setVgrow(titleBox, Priority.ALWAYS);

        Label titleLabel = new Label(title);
        titleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H3_SIZE));
        titleLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);
        titleLabel.setWrapText(true);

        HBox metaRow = new HBox(16);
        metaRow.setAlignment(Pos.CENTER_LEFT);

        Label dateLabel = new Label("📅 " + date);
        dateLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.SMALL_SIZE));
        dateLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        Label authorLabel = new Label("✍️ " + author);
        authorLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.SMALL_SIZE));
        authorLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);

        metaRow.getChildren().addAll(dateLabel, authorLabel);
        titleBox.getChildren().addAll(titleLabel, metaRow);
        topRow.getChildren().addAll(iconLabel, titleBox);

        Label descLabel = new Label(description);
        descLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.BODY_SIZE));
        descLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
        descLabel.setWrapText(true);
        descLabel.setMaxWidth(Double.MAX_VALUE);

        HBox actionRow = new HBox();
        actionRow.setAlignment(Pos.CENTER_RIGHT);
        ModernButton detailButton = new ModernButton("Read More", ModernButton.ButtonVariant.SECONDARY);
        detailButton.setMinHeight(36);
        detailButton.setStyle(detailButton.getStyle() + "-fx-padding: 8 20; -fx-font-size: 13;");
        actionRow.getChildren().add(detailButton);

        card.getChildren().addAll(topRow, descLabel, actionRow);

        card.setOnMouseEntered(e -> {
            card.setStyle("-fx-background-radius: 16; -fx-background-color: " +
                    ThemeManager.toRgbaString(Color.web("#282845", 0.9)) + "; " +
                    "-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1)) + "; " +
                    "-fx-border-width: 1; -fx-border-radius: 16;");
        });

        card.setOnMouseExited(e -> {
            card.setStyle("-fx-background-radius: 16; -fx-background-color: " +
                    ThemeManager.toRgbaString(ThemeManager.Colors.BG_CARD) + "; " +
                    "-fx-border-color: " + ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.06)) + "; " +
                    "-fx-border-width: 1; -fx-border-radius: 16;");
        });

        return card;
    }
}
