//! Mod loader domain models — pure data for mod-loader installation.
//!
//! Types: [`LoaderType`], [`InstallResult`], [`LoaderLibrary`].

use serde::{Deserialize, Serialize};

/// Supported mod loaders.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum LoaderType {
    Vanilla,
    Fabric,
    Quilt,
    Forge,
    NeoForge,
}

impl LoaderType {
    pub fn from_str(s: &str) -> Self {
        match s.to_lowercase().as_str() {
            "fabric" => LoaderType::Fabric,
            "quilt" => LoaderType::Quilt,
            "forge" => LoaderType::Forge,
            "neoforge" => LoaderType::NeoForge,
            _ => LoaderType::Vanilla,
        }
    }

    pub fn as_str(&self) -> &'static str {
        match self {
            LoaderType::Vanilla => "vanilla",
            LoaderType::Fabric => "fabric",
            LoaderType::Quilt => "quilt",
            LoaderType::Forge => "forge",
            LoaderType::NeoForge => "neoforge",
        }
    }
}

/// Result of a successful mod-loader installation.
#[derive(Debug, Clone)]
pub struct InstallResult {
    pub main_class: String,
    pub libraries: Vec<LoaderLibrary>,
    pub loader_version: String,
}

/// A single library (jar) provided by a mod loader.
#[derive(Debug, Clone)]
pub struct LoaderLibrary {
    pub name: String,
    pub url: String,
    pub sha1: String,
    pub size: i64,
    pub path: String,
}
