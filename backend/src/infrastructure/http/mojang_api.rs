//! Mojang API client — fetches version manifests and per-version metadata.
//!
//! Handles manifest caching (1-hour TTL), OS-rule library filtering,
//! and asset-index parsing.

use crate::domain::version::{
    LibraryEntry, VersionManifest, VersionMeta,
};
use crate::error::{BackendError, BackendResult};
use std::path::PathBuf;
use tracing::{info, warn};

/// Client for Mojang's version metadata endpoints.
pub struct MojangApiClient {
    client: reqwest::Client,
    cache_dir: PathBuf,
    manifest: Option<VersionManifest>,
}

const MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

impl MojangApiClient {
    pub fn new(cache_dir: PathBuf) -> Self {
        let client = reqwest::Client::builder()
            .user_agent("FreshLauncher/2.0")
            .build()
            .expect("Failed to create HTTP client");
        Self { client, cache_dir, manifest: None }
    }

    /// Fetch the version manifest (uses local cache if < 1 hour old).
    pub async fn fetch_manifest(&mut self) -> BackendResult<&VersionManifest> {
        let cache_path = self.cache_dir.join("version_manifest.json");

        if self.manifest.is_none() {
            let cache_exists = tokio::fs::try_exists(&cache_path).await.unwrap_or(false);
            if cache_exists {
                if let Ok(meta) = tokio::fs::metadata(&cache_path).await {
                    if let Ok(age) = meta.modified() {
                        if let Ok(age) = age.elapsed() {
                            if age.as_secs() < 3600 {
                                if let Ok(m) = crate::util::from_json_file::<VersionManifest>(&cache_path) {
                                    self.manifest = Some(m);
                                    info!("Using cached manifest");
                                    return Ok(self.manifest.as_ref().unwrap());
                                }
                            }
                        }
                    }
                }
            }
        }

        info!("Fetching version manifest...");
        let resp = self.client.get(MANIFEST_URL).send().await
            .map_err(|e| BackendError::Manifest(format!("Failed to fetch manifest: {}", e)))?;
        let manifest: VersionManifest = resp.json().await?;
        self.manifest = Some(manifest);

        if let Err(e) = crate::util::to_json_file(&cache_path, self.manifest.as_ref().unwrap()) {
            warn!("Failed to cache manifest: {}", e);
        }
        info!("Manifest loaded: {} versions", self.manifest.as_ref().unwrap().versions.len());
        Ok(self.manifest.as_ref().unwrap())
    }

    /// Load metadata for a specific version ID (e.g. "1.21").
    pub async fn load_version(&self, version_id: &str) -> BackendResult<VersionMeta> {
        let manifest = self.manifest.as_ref()
            .ok_or_else(|| BackendError::Manifest("Manifest not loaded".into()))?;

        let entry = manifest.versions.iter()
            .find(|v| v.id == version_id)
            .ok_or_else(|| BackendError::VersionNotFound(version_id.into()))?;

        let resp = self.client.get(&entry.url).send().await
            .map_err(|e| BackendError::Manifest(format!("Failed to load version {}: {}", version_id, e)))?;
        let mut meta: VersionMeta = resp.json().await?;
        meta.id = version_id.to_string();
        info!("Version loaded: {} (type={:?})", version_id, meta.version_type);
        Ok(meta)
    }

    /// Release versions from the loaded manifest.
    pub fn release_versions(&self) -> Vec<&crate::domain::version::VersionEntry> {
        self.manifest.as_ref()
            .map(|m| m.versions.iter().filter(|v| v.is_release()).collect())
            .unwrap_or_default()
    }

    // ---- Library filtering helpers ----

    pub fn filtered_libraries(meta: &VersionMeta) -> Vec<&LibraryEntry> {
        meta.libraries.iter().filter(|lib| lib.applies_to_current_os()).collect()
    }

    pub fn native_libraries(meta: &VersionMeta) -> Vec<&LibraryEntry> {
        Self::filtered_libraries(meta).into_iter().filter(|lib| lib.is_native()).collect()
    }

    pub fn regular_libraries(meta: &VersionMeta) -> Vec<&LibraryEntry> {
        Self::filtered_libraries(meta).into_iter().filter(|lib| !lib.is_native()).collect()
    }
}
