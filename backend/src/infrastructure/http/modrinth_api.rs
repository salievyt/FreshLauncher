//! Modrinth API v3 client — search projects, get versions, resolve dependencies.

use crate::domain::content::{Dependency, ProjectVersion, SearchResult};
use crate::error::{BackendError, BackendResult};
use std::path::Path;
use tracing::info;

/// HTTP client for the Modrinth API (v3).
pub struct ModrinthApiClient {
    client: reqwest::Client,
}

const API_BASE: &str = "https://api.modrinth.com/v3";

impl ModrinthApiClient {
    pub fn new() -> Self {
        let client = reqwest::Client::builder()
            .user_agent("FreshLauncher/2.0")
            .timeout(std::time::Duration::from_secs(30))
            .build()
            .expect("Failed to create HTTP client");
        Self { client }
    }

    // =============================================================
    //  Search
    // =============================================================

    pub async fn search(
        &self,
        query: &str,
        limit: i64,
        offset: i64,
        facets: Option<&str>,
    ) -> BackendResult<SearchResult> {
        let mut url = format!(
            "{}/search?query={}&limit={}&offset={}",
            API_BASE, urlencoding(query), limit, offset
        );
        if let Some(f) = facets {
            url.push_str(&format!("&facets={}", urlencoding(f)));
        }

        let resp = self.client.get(&url).send().await
            .map_err(|e| BackendError::Modrinth(format!("Search failed: {}", e)))?;
        if !resp.status().is_success() {
            return Err(BackendError::Modrinth(format!("Search returned {}", resp.status())));
        }

        let result: SearchResult = resp.json().await?;
        info!("Modrinth search: {} hits for '{}'", result.total_hits, query);
        Ok(result)
    }

    // =============================================================
    //  Versions
    // =============================================================

    pub async fn get_versions(
        &self,
        project_id: &str,
        game_version: Option<&str>,
        loader: Option<&str>,
    ) -> BackendResult<Vec<ProjectVersion>> {
        let mut url = format!("{}/project/{}/version", API_BASE, project_id);
        let mut params: Vec<String> = Vec::new();
        if let Some(gv) = game_version {
            params.push(format!("game_versions={}", urlencoding(&format!("[\"{}\"]", gv))));
        }
        if let Some(l) = loader {
            params.push(format!("loaders={}", urlencoding(&format!("[\"{}\"]", l))));
        }
        if !params.is_empty() {
            url.push('?');
            url.push_str(&params.join("&"));
        }

        let resp = self.client.get(&url).send().await
            .map_err(|e| BackendError::Modrinth(format!("Get versions: {}", e)))?;
        if !resp.status().is_success() {
            return Err(BackendError::Modrinth(format!("Versions returned {}", resp.status())));
        }

        let versions: Vec<ProjectVersion> = resp.json().await?;
        Ok(versions)
    }

    // =============================================================
    //  Dependencies
    // =============================================================

    pub async fn get_dependencies(&self, project_id: &str) -> BackendResult<Vec<Dependency>> {
        let url = format!("{}/project/{}/dependencies", API_BASE, project_id);
        let resp = self.client.get(&url).send().await
            .map_err(|e| BackendError::Modrinth(format!("Get dependencies: {}", e)))?;
        let json: serde_json::Value = resp.json().await?;
        let deps: Vec<Dependency> = serde_json::from_value(json["dependencies"].clone()).unwrap_or_default();
        Ok(deps)
    }

    // =============================================================
    //  Download mod file
    // =============================================================

    pub async fn download_mod(&self, file: &crate::domain::content::ModFile, dest: &Path) -> BackendResult<()> {
        if let Some(parent) = dest.parent() {
            tokio::fs::create_dir_all(parent).await?;
        }
        let bytes = self.client.get(&file.url).send().await
            .map_err(|e| BackendError::Download(format!("Download mod: {}", e)))?
            .bytes().await
            .map_err(|e| BackendError::Download(format!("Read mod bytes: {}", e)))?;

        let actual_sha1 = crate::util::sha1_hex(&bytes);
        if !actual_sha1.eq_ignore_ascii_case(&file.hashes.sha1) {
            return Err(BackendError::Sha1Mismatch {
                file: file.url.clone(),
                expected: file.hashes.sha1.clone(),
                actual: actual_sha1,
            });
        }
        tokio::fs::write(dest, &bytes).await?;
        info!("Mod downloaded: {} → {}", file.filename, dest.display());
        Ok(())
    }

    // =============================================================
    //  Resolve dependencies (1 level)
    // =============================================================

    pub async fn resolve_dependencies(
        &self,
        project_id: &str,
        game_version: &str,
        loader: &str,
    ) -> BackendResult<Vec<ProjectVersion>> {
        let deps = self.get_dependencies(project_id).await?;
        let required: Vec<&Dependency> = deps.iter().filter(|d| d.dependency_type == "required").collect();

        let mut resolved = Vec::new();
        for dep in required {
            if let Some(pid) = &dep.project_id {
                if let Ok(versions) = self.get_versions(pid, Some(game_version), Some(loader)).await {
                    if let Some(latest) = versions.first() {
                        resolved.push(latest.clone());
                    }
                }
            }
        }
        Ok(resolved)
    }
}

/// Simple URL-encode helper.
fn urlencoding(s: &str) -> String {
    url::form_urlencoded::byte_serialize(s.as_bytes()).collect()
}
