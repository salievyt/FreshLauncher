plugins {
    id("org.openjfx.javafxplugin") version "0.1.0"
}

dependencies {
    implementation(project(":ui:theme"))
    implementation(project(":ui:components"))
    implementation(project(":infrastructure:network"))
    implementation(project(":infrastructure:utils"))
    implementation(project(":infrastructure:logging"))
    implementation(project(":core:authentication"))
    implementation(project(":core:minecraft"))
    implementation(project(":core:java"))
    implementation(project(":features:news"))
    implementation(project(":features:mods"))
    implementation(project(":features:builds"))
    implementation(project(":features:profile"))
}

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
