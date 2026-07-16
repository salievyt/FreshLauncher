/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Play page with version selection, mod loader options, RAM config, window settings.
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
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * Play configuration page for launching Minecraft.
 */
public class PlayPage extends ScrollPane {

    private final VBox content;
    private final ComboBox<String> versionSelector;
    private final ToggleGroup loaderGroup;
    private final Slider ramSlider;
    private final Label ramValueLabel;
    private final TextField widthField;
    private final TextField heightField;
    private final CheckBox fullscreenCheck;
    private final ComboBox<String> javaSelector;
    private final Label statusLabel;

    public PlayPage() {
        setFitToWidth(true);
        setFitToHeight(true);
        setStyle("-fx-background-color: transparent;");
        getStyleClass().add("edge-to-edge");

        content = new VBox(24);
        content.setPadding(new Insets(32, 40, 32, 40));
        content.setMaxWidth(Double.MAX_VALUE);

        // Page Header
        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);

        Label icon = new Label("🎮");
        icon.setFont(Font.font(32));

        VBox titleBox = new VBox(4);
        Label title = new Label("Play Minecraft");
        title.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.BOLD, ThemeManager.Typography.H2_SIZE));
        title.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        Label subtitle = new Label("Configure your game and launch");
        subtitle.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.BODY_SIZE));
        subtitle.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);

        titleBox.getChildren().addAll(title, subtitle);
        header.getChildren().addAll(icon, titleBox);

        // Version Selection Card
        VBox versionCard = createSectionCard("Minecraft Version");
        versionSelector = new ComboBox<>();
        versionSelector.getItems().addAll("1.21", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5", "1.12.2", "1.8.9");
        versionSelector.setValue("1.21");
        versionSelector.setMaxWidth(Double.MAX_VALUE);
        versionSelector.setStyle(getComboBoxStyle());
        versionCard.getChildren().add(versionSelector);

        // Mod Loader Card
        VBox loaderCard = createSectionCard("Mod Loader");
        loaderGroup = new ToggleGroup();

        HBox loaderRow = new HBox(12);
        loaderRow.setAlignment(Pos.CENTER_LEFT);

        String[][] loaders = {
                {"Vanilla", "Pure Minecraft"},
                {"Fabric", "Lightweight modding"},
                {"Forge", "Heavy modding"},
                {"NeoForge", "Next-gen Forge"},
                {"Quilt", "Modern modding"}
        };

        for (String[] loader : loaders) {
            VBox loaderOption = createLoaderOption(loader[0], loader[1], loaderGroup);
            loaderRow.getChildren().add(loaderOption);
        }
        loaderCard.getChildren().add(loaderRow);

        // RAM Card
        VBox ramCard = createSectionCard("Memory Allocation");
        Label ramDesc = new Label("Allocate RAM for better performance");
        ramDesc.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);
        ramCard.getChildren().add(ramDesc);

        ramSlider = new Slider(1024, 16384, 4096);
        ramSlider.setShowTickLabels(true);
        ramSlider.setShowTickMarks(true);
        ramSlider.setMajorTickUnit(4096);
        ramSlider.setBlockIncrement(1024);
        ramSlider.setMaxWidth(Double.MAX_VALUE);

        ramValueLabel = new Label("4096 MB (4 GB) - Recommended");
        ramValueLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.MEDIUM, ThemeManager.Typography.BODY_SIZE));
        ramValueLabel.setTextFill(ThemeManager.Colors.PRIMARY);
        ramValueLabel.setAlignment(Pos.CENTER);

        ramSlider.valueProperty().addListener((obs, old, val) -> {
            int mb = val.intValue();
            String gb = mb >= 1024 ? String.format(" (%.0f GB)", mb / 1024.0) : "";
            String rec = mb == 4096 ? " - Recommended" : mb > 8192 ? " - High" : "";
            ramValueLabel.setText(mb + " MB" + gb + rec);
        });

        ramCard.getChildren().addAll(ramSlider, ramValueLabel);

        // Window Settings Card
        VBox windowCard = createSectionCard("Window Settings");
        HBox windowRow = new HBox(16);
        windowRow.setAlignment(Pos.CENTER_LEFT);

        VBox widthBox = new VBox(4);
        Label wLabel = new Label("Width");
        wLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
        widthBox.getChildren().addAll(wLabel);
        widthField = new TextField("854");
        widthField.setPrefWidth(100);
        widthBox.getChildren().add(widthField);

        VBox heightBox = new VBox(4);
        Label hLabel = new Label("Height");
        hLabel.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
        heightBox.getChildren().addAll(hLabel);
        heightField = new TextField("480");
        heightField.setPrefWidth(100);
        heightBox.getChildren().add(heightField);

        fullscreenCheck = new CheckBox("Fullscreen");
        fullscreenCheck.setTextFill(ThemeManager.Colors.TEXT_SECONDARY);
        fullscreenCheck.setStyle("-fx-font-size: 14px;");

        windowRow.getChildren().addAll(widthBox, heightBox, fullscreenCheck);
        windowCard.getChildren().add(windowRow);

        // Java Card
        VBox javaCard = createSectionCard("Java Runtime");
        javaSelector = new ComboBox<>();
        javaSelector.getItems().addAll("System Default (Java 25)", "Java 21 (Recommended)", "Java 17 (Legacy)");
        javaSelector.setValue("Java 21 (Recommended)");
        javaSelector.setMaxWidth(Double.MAX_VALUE);
        javaSelector.setStyle(getComboBoxStyle());
        javaCard.getChildren().add(javaSelector);

        // Launch Section
        VBox launchSection = new VBox(12);
        launchSection.setAlignment(Pos.CENTER);
        launchSection.setPadding(new Insets(16, 0, 0, 0));

        statusLabel = new Label("All systems ready!");
        statusLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, ThemeManager.Typography.BODY_SIZE));
        statusLabel.setTextFill(ThemeManager.Colors.SUCCESS);

        ModernButton playButton = new ModernButton("▶  Launch Minecraft");
        playButton.setStyle("-fx-background-color: #00D1B2; -fx-background-radius: 16; " +
                "-fx-text-fill: white; -fx-font-size: 18; -fx-padding: 16 48; " +
                "-fx-effect: dropshadow(gaussian, rgba(0,209,178,0.4), 30, 0.4, 0, 6);");
        playButton.setMinHeight(56);

        launchSection.getChildren().addAll(statusLabel, playButton);

        content.getChildren().addAll(header, versionCard, loaderCard, ramCard,
                windowCard, javaCard, launchSection);
        setContent(content);

        // Fade in
        setOpacity(0);
        Timeline fadeIn = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(opacityProperty(), 0, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(300), new KeyValue(opacityProperty(), 1, Interpolator.EASE_OUT))
        );
        fadeIn.play();
    }

    private @NotNull VBox createSectionCard(@NotNull String title) {
        VBox card = new VBox(12);
        card.setPadding(new Insets(20));
        card.setBackground(new Background(
                new BackgroundFill(ThemeManager.Colors.BG_CARD, new CornerRadii(16), Insets.EMPTY)
        ));
        card.setStyle("-fx-background-radius: 16;");

        Label titleLabel = new Label(title);
        titleLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.SEMI_BOLD, ThemeManager.Typography.BODY_SIZE));
        titleLabel.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);

        card.getChildren().add(titleLabel);
        return card;
    }

    private @NotNull VBox createLoaderOption(@NotNull String name, @NotNull String desc,
                                              @NotNull ToggleGroup group) {
        VBox option = new VBox(4);
        option.setAlignment(Pos.CENTER);
        option.setPadding(new Insets(12, 16, 12, 16));
        option.setMinWidth(100);
        option.setStyle(String.format(
                "-fx-background-color: %s; -fx-background-radius: 12; -fx-cursor: hand; " +
                "-fx-border-color: %s; -fx-border-width: 1; -fx-border-radius: 12;",
                ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.05)),
                ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1))
        ));

        RadioButton radio = new RadioButton(name);
        radio.setToggleGroup(group);
        radio.setTextFill(ThemeManager.Colors.TEXT_PRIMARY);
        radio.setStyle("-fx-font-size: 13; -fx-font-weight: bold;");
        if (name.equals("Vanilla")) radio.setSelected(true);

        Label descLabel = new Label(desc);
        descLabel.setFont(Font.font(ThemeManager.Typography.getFontFamily(),
                FontWeight.NORMAL, 10));
        descLabel.setTextFill(ThemeManager.Colors.TEXT_TERTIARY);
        descLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        option.getChildren().addAll(radio, descLabel);

        option.setOnMouseEntered(e -> {
            option.setStyle(String.format(
                    "-fx-background-color: %s; -fx-background-radius: 12; -fx-cursor: hand; " +
                    "-fx-border-color: %s; -fx-border-width: 1; -fx-border-radius: 12;",
                    ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1)),
                    ThemeManager.toRgbaString(ThemeManager.Colors.PRIMARY, 0.5)
            ));
        });

        option.setOnMouseExited(e -> {
            option.setStyle(String.format(
                    "-fx-background-color: %s; -fx-background-radius: 12; -fx-cursor: hand; " +
                    "-fx-border-color: %s; -fx-border-width: 1; -fx-border-radius: 12;",
                    ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.05)),
                    ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1))
            ));
        });

        return option;
    }

    private @NotNull String getComboBoxStyle() {
        return String.format(
                "-fx-background-color: %s; -fx-background-radius: 10; " +
                "-fx-text-fill: %s; -fx-font-size: 14px; -fx-padding: 8; " +
                "-fx-border-color: %s; -fx-border-radius: 10; -fx-border-width: 1;",
                ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.05)),
                ThemeManager.toRgbString(ThemeManager.Colors.TEXT_PRIMARY),
                ThemeManager.toRgbaString(Color.web("#FFFFFF", 0.1))
        );
    }
}
