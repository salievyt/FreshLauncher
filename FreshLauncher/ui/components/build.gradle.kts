plugins {
    id("org.openjfx.javafxplugin") version "0.1.0"
}

dependencies {
    implementation(project(":ui:theme"))
    implementation(project(":infrastructure:utils"))
    implementation(project(":infrastructure:logging"))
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
