/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Settings file - defines all submodules
 */

rootProject.name = "FreshLauncher"

// UI modules
include(":ui:theme")
include(":ui:components")
include(":ui:pages")

// Infrastructure modules
include(":infrastructure:network")
include(":infrastructure:storage")
include(":infrastructure:utils")
include(":infrastructure:logging")

// Core modules
include(":core:authentication")
include(":core:minecraft")
include(":core:java")
include(":core:download")
include(":core:update")

// Feature modules
include(":features:news")
include(":features:mods")
include(":features:builds")
include(":features:profile")

// Main application
include(":app")
