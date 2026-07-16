//! Mod loader installation service — business logic for Fabric/Quilt/Forge/NeoForge.
//!
//! Each loader uses its own metadata API:
//! - Fabric: Meta API v2 → JSON profile with libraries + main class
//! - Quilt: Meta API v3 → analogous to Fabric
//! - Forge: installer JAR → headless install
//! - NeoForge: maven-metadata → installer JAR

use crate::domain::mod_loader::{InstallResult, LoaderLibrary, LoaderType};
use crate::error::{BackendError, BackendResult};
use std::path::Path;
use tracing::{info, warn};

const FABRIC_META: &str = "https://meta.fabricmc.net/v2";
const QUILT_META: &str = "https://meta.quiltmc.org/v3";
const FORGE_MAVEN: &str = "https://files.minecraftforge.net/net/minecraftforge/forge";
const NEOFORGE_MAVEN: &str = "https://maven.neoforged.net/releases/net/neoforged/neoforge";

/// Orchestrates mod-loader installation across all supported loader types.
pub struct LoaderInstallerService {
    client: reqwest::Client,
}

impl LoaderInstallerService {
    pub fn new() -> Self {
        let client = reqwest::Client::builder()
            .user_agent("FreshLauncher/2.0")
            .build()
            .expect("Failed to create HTTP client");
        Self { client }
    }

    /// Install a mod loader for the given Minecraft version.
    pub async fn install(
        &self,
        loader: LoaderType,
        mc_version: &str,
        minecraft_dir: &Path,
    ) -> BackendResult<InstallResult> {
        match loader {
            LoaderType::Vanilla => Err(BackendError::ModLoader("Vanilla has no installer".into())),
            LoaderType::Fabric => self.install_fabric(mc_version).await,
            LoaderType::Quilt => self.install_quilt(mc_version).await,
            LoaderType::Forge => self.install_forge(mc_version, minecraft_dir).await,
            LoaderType::NeoForge => self.install_neoforge(mc_version, minecraft_dir).await,
        }
    }

    // =============================================================
    //  Fabric
    // =============================================================

    async fn install_fabric(&self, mc_version: &str) -> BackendResult<InstallResult> {
        let loader_ver = self.latest_fabric_loader().await?;
        let profile_url = format!("{}/versions/loader/{}/{}/profile/json", FABRIC_META, mc_version, loader_ver);
        let profile = self.fetch_profile(&profile_url).await?;

        let main_class = profile["mainClass"].as_str()
            .unwrap_or("net.fabricmc.loader.impl.game.minecraft.Main")
            .to_string();
        let libs = self.parse_profile_libraries(&profile);

        info!("Fabric {} installed for MC {}", loader_ver, mc_version);
        Ok(InstallResult { main_class, libraries: libs, loader_version: loader_ver })
    }

    async fn latest_fabric_loader(&self) -> BackendResult<String> {
        let versions: Vec<serde_json::Value> = self.client.get(format!("{}/versions/loader", FABRIC_META)).send().await?.json().await?;
        versions.first().and_then(|v| v["version"].as_str()).map(String::from)
            .ok_or_else(|| BackendError::ModLoader("No Fabric loader versions".into()))
    }

    // =============================================================
    //  Quilt
    // =============================================================

    async fn install_quilt(&self, mc_version: &str) -> BackendResult<InstallResult> {
        let profile_url = format!("{}/versions/loader/{}/profile/json", QUILT_META, mc_version);
        let profile = self.fetch_profile(&profile_url).await?;

        let main_class = profile["mainClass"].as_str()
            .unwrap_or("org.quiltmc.loader.impl.launch.QuiltLauncher")
            .to_string();
        let libs = self.parse_profile_libraries(&profile);
        let loader_ver = profile["loader"]["version"].as_str().unwrap_or("unknown").to_string();

        info!("Quilt {} installed for MC {}", loader_ver, mc_version);
        Ok(InstallResult { main_class, libraries: libs, loader_version: loader_ver })
    }

    // =============================================================
    //  Forge
    // =============================================================

    async fn install_forge(&self, mc_version: &str, minecraft_dir: &Path) -> BackendResult<InstallResult> {
        let forge_ver = self.find_forge_version(mc_version).await?;
        let installer_url = format!("{}/{}-{}/forge-{}-{}-installer.jar", FORGE_MAVEN, mc_version, forge_ver, mc_version, forge_ver);
        let installer_path = minecraft_dir.join("forge-installer.jar");

        let bytes = self.client.get(&installer_url).send().await?.bytes().await?;
        tokio::fs::write(&installer_path, &bytes).await?;

        let output = tokio::process::Command::new("java")
            .arg("-jar").arg(&installer_path).arg("--installClient").arg(minecraft_dir)
            .output().await
            .map_err(|e| BackendError::Process(format!("Forge installer: {}", e)))?;

        if !output.status.success() {
            return Err(BackendError::ModLoader(format!("Forge installer failed: {}", String::from_utf8_lossy(&output.stderr))));
        }

        info!("Forge {} installed for MC {}", forge_ver, mc_version);
        Ok(InstallResult {
            main_class: "net.minecraftforge.fml.loading.FMLClientLaunchProvider".into(),
            libraries: vec![],
            loader_version: forge_ver,
        })
    }

    async fn find_forge_version(&self, mc_version: &str) -> BackendResult<String> {
        warn!("Forge version lookup is a stub for MC {}", mc_version);
        Ok(match mc_version {
            "1.21" => "47.3.0", "1.20.4" => "49.0.0", "1.20.1" => "47.3.0",
            "1.19.4" => "45.3.0", "1.18.2" => "40.2.0", "1.16.5" => "36.2.34",
            "1.12.2" => "14.23.5.2860", _ => "47.3.0",
        }.to_string())
    }

    // =============================================================
    //  NeoForge
    // =============================================================

    async fn install_neoforge(&self, mc_version: &str, minecraft_dir: &Path) -> BackendResult<InstallResult> {
        let neoforge_ver = self.find_neoforge_version(mc_version).await?;
        let installer_url = format!("{}/{}/neoforge-{}-installer.jar", NEOFORGE_MAVEN, neoforge_ver, neoforge_ver);
        let installer_path = minecraft_dir.join("neoforge-installer.jar");

        let bytes = self.client.get(&installer_url).send().await?.bytes().await?;
        tokio::fs::write(&installer_path, &bytes).await?;

        let output = tokio::process::Command::new("java")
            .arg("-jar").arg(&installer_path).arg("--installClient").arg(minecraft_dir)
            .output().await
            .map_err(|e| BackendError::Process(format!("NeoForge installer: {}", e)))?;

        if !output.status.success() {
            return Err(BackendError::ModLoader(format!("NeoForge installer failed: {}", String::from_utf8_lossy(&output.stderr))));
        }

        info!("NeoForge {} installed for MC {}", neoforge_ver, mc_version);
        Ok(InstallResult {
            main_class: "net.neoforged.fmod.launcher.ClientLauncher".into(),
            libraries: vec![],
            loader_version: neoforge_ver,
        })
    }

    async fn find_neoforge_version(&self, mc_version: &str) -> BackendResult<String> {
        warn!("NeoForge version lookup is a stub for MC {}", mc_version);
        Ok(match mc_version {
            "1.21" => "21.0.0-beta", "1.20.4" => "20.4.0-beta", _ => "21.0.0-beta",
        }.to_string())
    }

    // =============================================================
    //  Helpers
    // =============================================================

    fn parse_profile_libraries(&self, profile: &serde_json::Value) -> Vec<LoaderLibrary> {
        let mut libraries = Vec::new();
        let Some(lib_arr) = profile["libraries"].as_array() else { return libraries; };

        for lib_val in lib_arr {
            let name = lib_val["name"].as_str().unwrap_or("unknown").to_string();
            let base_url = lib_val["url"].as_str().unwrap_or("https://libraries.minecraft.net/").to_string();
            let sha1 = lib_val["downloads"]["artifact"]["sha1"].as_str().unwrap_or("").to_string();
            let size = lib_val["downloads"]["artifact"]["size"].as_i64().unwrap_or(0);
            let path = lib_val["downloads"]["artifact"]["path"].as_str().unwrap_or("").to_string();

            libraries.push(LoaderLibrary {
                name,
                url: base_url + &path,
                sha1, size, path,
            });
        }
        libraries
    }

    async fn fetch_profile(&self, url: &str) -> BackendResult<serde_json::Value> {
        let resp = self.client.get(url).send().await
            .map_err(|e| BackendError::ModLoader(format!("Failed to fetch profile: {}", e)))?;
        if !resp.status().is_success() {
            return Err(BackendError::ModLoader(format!("Profile fetch returned {}", resp.status())));
        }
        Ok(resp.json().await?)
    }
}
