/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Root build configuration - defines common settings for all modules
 */


plugins {
    id("java")
    id("java-library")
    id("application")
    id("org.openjfx.javafxplugin") version "0.1.0"
}

group = "com.freshlauncher"
version = "2.0.0"
description = "FreshLauncher - A modern, fast, and beautiful Minecraft launcher"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

allprojects {
    group = rootProject.group
    version = rootProject.version

    apply(plugin = "java")
    apply(plugin = "java-library")

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release.set(21)
        options.compilerArgs.addAll(listOf(
            "-Xlint:unchecked",
            "-Xlint:deprecation",
            "-parameters"
        ))
    }

    tasks.withType<Test> {
        useJUnitPlatform()
        testLogging {
            events("passed", "skipped", "failed")
            showExceptions = true
            showStackTraces = true
            showStandardStreams = true
        }
    }

    repositories {
        mavenCentral()
        maven("https://maven.fabricmc.net/")
        maven("https://files.minecraftforge.net/maven/")
        maven("https://maven.quiltmc.org/repository/release/")
        maven("https://jitpack.io")
        maven("https://libraries.minecraft.net/")
        maven("https://repo1.maven.org/maven2/")
    }
}

subprojects {
    dependencies {
        // Logging
        implementation("org.slf4j:slf4j-api:2.0.16")
        implementation("ch.qos.logback:logback-classic:1.5.15")

        // JSON Processing
        implementation("com.google.code.gson:gson:2.11.0")
        implementation("com.fasterxml.jackson.core:jackson-databind:2.18.2")
        implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-toml:2.18.2")

        // HTTP Client
        implementation("com.squareup.okhttp3:okhttp:4.12.0")
        implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

        // Annotations
        implementation("org.jetbrains:annotations:26.0.2")

        // Dependency Injection
        implementation("jakarta.inject:jakarta.inject-api:2.0.1")
        implementation("jakarta.annotation:jakarta.annotation-api:3.0.0")

        // Testing
        testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
        testImplementation("org.mockito:mockito-core:5.14.2")
        testImplementation("org.mockito:mockito-junit-jupiter:5.14.2")
        testImplementation("org.assertj:assertj-core:3.27.0")
        testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    }
}

// Main application module
project(":app") {
    apply(plugin = "application")
    apply(plugin = "org.openjfx.javafxplugin")

    javafx {
        version = "21.0.5"
        modules = listOf(
            "javafx.controls",
            "javafx.fxml",
            "javafx.graphics",
            "javafx.base",
            "javafx.media",
            "javafx.web",
            "javafx.swing"
        )
    }

    dependencies {
        implementation(project(":ui:theme"))
        implementation(project(":ui:components"))
        implementation(project(":ui:pages"))
        implementation(project(":infrastructure:network"))
        implementation(project(":infrastructure:storage"))
        implementation(project(":infrastructure:utils"))
        implementation(project(":infrastructure:logging"))
        implementation(project(":core:authentication"))
        implementation(project(":core:minecraft"))
        implementation(project(":core:java"))
        implementation(project(":core:download"))
        implementation(project(":core:update"))
        implementation(project(":features:news"))
        implementation(project(":features:mods"))
        implementation(project(":features:builds"))
        implementation(project(":features:profile"))

        // JavaFX SVG support
        implementation("org.kordamp.ikonli:ikonli-javafx:12.3.1")
        implementation("org.kordamp.ikonli:ikonli-materialdesign2-pack:12.3.1")
        implementation("org.kordamp.ikonli:ikonli-fontawesome5-pack:12.3.1")

        // Process management
        implementation("org.apache.commons:commons-exec:1.4.0")

        // Configuration
        implementation("com.typesafe:config:1.4.3")

        // SQLite для Instance Manager
        implementation("org.xerial:sqlite-jdbc:3.46.1.0")
    }

    application {
        mainClass.set("com.freshlauncher.app.FreshLauncher")
        applicationName = "FreshLauncher"
    }

    // Platform-specific JavaFX natives
    val osName = System.getProperty("os.name").lowercase()
    val osArch = System.getProperty("os.arch").lowercase()

    val platformClassifier = when {
        osName.contains("win") -> "win"
        osName.contains("mac") -> "mac"
        osName.contains("nix") || osName.contains("nux") || osName.contains("aix") -> "linux"
        else -> throw GradleException("Unsupported OS: $osName")
    }

    val archClassifier = when {
        osArch.contains("aarch64") || osArch.contains("arm64") -> "-aarch64"
        osArch.contains("amd64") || osArch.contains("x86_64") -> ""
        else -> throw GradleException("Unsupported architecture: $osArch")
    }

    dependencies {
        // Platform-specific native JavaFX runtime
        runtimeOnly("org.openjfx:javafx-graphics:21.0.5:$platformClassifier$archClassifier")
        runtimeOnly("org.openjfx:javafx-controls:21.0.5:$platformClassifier$archClassifier")
        runtimeOnly("org.openjfx:javafx-fxml:21.0.5:$platformClassifier$archClassifier")
        runtimeOnly("org.openjfx:javafx-media:21.0.5:$platformClassifier$archClassifier")
        runtimeOnly("org.openjfx:javafx-web:21.0.5:$platformClassifier$archClassifier")
        runtimeOnly("org.openjfx:javafx-swing:21.0.5:$platformClassifier$archClassifier")
    }
}
