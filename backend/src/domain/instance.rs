//! Instance domain models — pure data for game instances and installed mods.
//!
//! Types: [`GameInstance`], [`InstalledMod`].

use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};

/// A Minecraft game instance — an isolated environment with its own
/// mods, config, saves, and resource packs.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GameInstance {
    pub id: String,
    pub name: String,
    pub minecraft_version: String,
    pub loader: String,
    pub loader_version: Option<String>,
    pub ram_mb: i32,
    pub window_width: i32,
    pub window_height: i32,
    pub fullscreen: bool,
    pub java_path: Option<String>,
    pub jvm_args: Option<String>,
    pub server_address: Option<String>,
    pub created_at: String,
    pub last_played_at: String,
    pub play_time_seconds: i64,
}

impl GameInstance {
    /// Create a fresh instance with sensible defaults.
    pub fn new(name: String, minecraft_version: String) -> Self {
        let now = chrono::Utc::now().to_rfc3339();
        Self {
            id: uuid::Uuid::new_v4().to_string(),
            name,
            minecraft_version,
            loader: "vanilla".into(),
            loader_version: None,
            ram_mb: 4096,
            window_width: 854,
            window_height: 480,
            fullscreen: false,
            java_path: None,
            jvm_args: None,
            server_address: None,
            created_at: now.clone(),
            last_played_at: now,
            play_time_seconds: 0,
        }
    }

    // ---- Path helpers ----

    pub fn directory(&self, instances_root: &Path) -> PathBuf {
        instances_root.join(&self.id)
    }

    pub fn mods_dir(&self, instances_root: &Path) -> PathBuf {
        self.directory(instances_root).join("mods")
    }

    pub fn saves_dir(&self, instances_root: &Path) -> PathBuf {
        self.directory(instances_root).join("saves")
    }

    pub fn config_dir(&self, instances_root: &Path) -> PathBuf {
        self.directory(instances_root).join("config")
    }

    pub fn resourcepacks_dir(&self, instances_root: &Path) -> PathBuf {
        self.directory(instances_root).join("resourcepacks")
    }
}

/// A single mod installed in an instance, tracked for updates.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledMod {
    pub id: i64,
    pub instance_id: String,
    pub project_id: String,
    pub file_name: String,
    pub file_path: String,
    pub version_id: String,
    pub version_number: String,
    pub sha1: String,
    pub enabled: bool,
    pub installed_at: String,
}
