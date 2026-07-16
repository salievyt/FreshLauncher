//! Version / metadata domain models — Mojang manifest, version meta, libraries, assets.
//!
//! Types: [`VersionManifest`], [`VersionMeta`], [`LibraryEntry`],
//! [`AssetIndex`], [`Rule`], [`OsRule`], and related helpers.
//!
//! All types are pure data — no infrastructure dependencies.

use serde::{Deserialize, Serialize};
use std::collections::HashMap;

// =============================================================
//  Version manifest
// =============================================================

/// The top-level version manifest served by Mojang.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct VersionManifest {
    pub latest: Latest,
    pub versions: Vec<VersionEntry>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct Latest {
    pub release: String,
    pub snapshot: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct VersionEntry {
    pub id: String,
    #[serde(rename = "type")]
    pub version_type: String,
    pub url: String,
    pub time: String,
    pub release_time: Option<String>,
    pub sha1: Option<String>,
}

impl VersionEntry {
    pub fn is_release(&self) -> bool {
        self.version_type == "release"
    }
}

// =============================================================
//  Version metadata (version.json for a single version)
// =============================================================

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct VersionMeta {
    pub id: String,
    #[serde(rename = "type")]
    pub version_type: Option<String>,
    pub main_class: Option<String>,
    #[serde(default)]
    pub minimum_launcher_version: i32,
    pub asset_index: Option<AssetIndex>,
    #[serde(default)]
    pub libraries: Vec<LibraryEntry>,
    pub java_version: Option<JavaVersion>,
    pub downloads: Option<VersionDownloads>,
    pub arguments: Option<serde_json::Value>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct AssetIndex {
    pub id: String,
    pub sha1: String,
    pub size: i64,
    pub total_size: Option<i64>,
    pub url: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct JavaVersion {
    pub component: Option<String>,
    pub major_version: Option<i32>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct VersionDownloads {
    pub client: Option<DownloadEntry>,
    pub server: Option<DownloadEntry>,
    pub client_mappings: Option<DownloadEntry>,
    pub server_mappings: Option<DownloadEntry>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct DownloadEntry {
    pub path: Option<String>,
    pub sha1: String,
    pub size: i64,
    pub url: String,
}

// =============================================================
//  Library entry & rules
// =============================================================

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct LibraryEntry {
    pub name: String,
    pub downloads: Option<LibraryDownloads>,
    pub rules: Option<Vec<Rule>>,
    pub extract: Option<ExtractRules>,
    pub natives: Option<HashMap<String, String>>,
}

impl LibraryEntry {
    /// Whether this library should be used on the current OS.
    pub fn applies_to_current_os(&self) -> bool {
        let Some(rules) = &self.rules else {
            return true;
        };
        let mut allowed = false;
        for rule in rules {
            if rule.matches_current_os() {
                match rule.action.as_str() {
                    "allow" => allowed = true,
                    "disallow" => return false,
                    _ => {}
                }
            }
        }
        allowed
    }

    pub fn is_native(&self) -> bool {
        self.natives.is_some()
    }

    pub fn artifact_url(&self) -> Option<&str> {
        self.downloads
            .as_ref()
            .and_then(|d| d.artifact.as_ref())
            .map(|a| a.url.as_str())
    }

    pub fn artifact_sha1(&self) -> Option<&str> {
        self.downloads
            .as_ref()
            .and_then(|d| d.artifact.as_ref())
            .map(|a| a.sha1.as_str())
    }

    pub fn artifact_path(&self) -> Option<&str> {
        self.downloads
            .as_ref()
            .and_then(|d| d.artifact.as_ref())
            .and_then(|a| a.path.as_deref())
    }

    pub fn native_url(&self) -> Option<&str> {
        let classifier = crate::util::native_classifier();
        self.downloads
            .as_ref()
            .and_then(|d| d.classifiers.as_ref())
            .and_then(|c| c.get(classifier))
            .map(|e| e.url.as_str())
    }

    pub fn native_sha1(&self) -> Option<&str> {
        let classifier = crate::util::native_classifier();
        self.downloads
            .as_ref()
            .and_then(|d| d.classifiers.as_ref())
            .and_then(|c| c.get(classifier))
            .map(|e| e.sha1.as_str())
    }

    pub fn native_path(&self) -> Option<&str> {
        let classifier = crate::util::native_classifier();
        self.downloads
            .as_ref()
            .and_then(|d| d.classifiers.as_ref())
            .and_then(|c| c.get(classifier))
            .and_then(|e| e.path.as_deref())
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct LibraryDownloads {
    pub artifact: Option<DownloadEntry>,
    pub classifiers: Option<HashMap<String, DownloadEntry>>,
}

/// OS-level compatibility rule.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct Rule {
    pub action: String,
    pub os: Option<OsRule>,
    pub features: Option<HashMap<String, bool>>,
}

impl Rule {
    pub fn matches_current_os(&self) -> bool {
        let Some(os) = &self.os else {
            return true;
        };
        os.matches_current()
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct OsRule {
    pub name: Option<String>,
    pub arch: Option<String>,
    pub version: Option<String>,
}

impl OsRule {
    pub fn matches_current(&self) -> bool {
        let current_os = std::env::consts::OS;
        let current_arch = std::env::consts::ARCH;

        if let Some(ref name) = self.name {
            let matched = match name.as_str() {
                "windows" => current_os == "windows",
                "osx" | "macos" => current_os == "macos",
                "linux" => current_os == "linux",
                _ => false,
            };
            if !matched {
                return false;
            }
        }

        if let Some(ref arch) = self.arch {
            let matched = match arch.as_str() {
                "x86" => current_arch == "x86",
                "x86_64" | "amd64" => current_arch == "x86_64",
                "arm" | "arm32" => current_arch.starts_with("arm"),
                "arm64" | "aarch64" => current_arch == "aarch64",
                _ => false,
            };
            if !matched {
                return false;
            }
        }

        true
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ExtractRules {
    pub exclude: Option<Vec<String>>,
}
