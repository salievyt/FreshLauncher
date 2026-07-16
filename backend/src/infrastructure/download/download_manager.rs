//! Concurrent file downloader with SHA1 verification.
//!
//! Downloads client JARs, libraries, assets (via asset index), and
//! extracts native libraries from JAR archives.

use crate::domain::version::{AssetIndex, VersionMeta};
use crate::error::{BackendError, BackendResult};
use futures::StreamExt;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::Arc;
use tokio::sync::Semaphore;
use tracing::{debug, info, warn};

/// Type alias for progress callbacks: (completed, total, bytes_downloaded).
pub type ProgressCallback = Arc<dyn Fn(usize, usize, u64) + Send + Sync>;

/// Concurrent download manager with SHA1 file verification.
pub struct DownloadManager {
    client: reqwest::Client,
    max_concurrent: usize,
    bytes_downloaded: Arc<AtomicUsize>,
}

impl DownloadManager {
    pub fn new(max_concurrent: usize) -> Self {
        let client = reqwest::Client::builder()
            .user_agent("FreshLauncher/2.0")
            .timeout(std::time::Duration::from_secs(120))
            .build()
            .expect("Failed to create HTTP client");
        Self { client, max_concurrent, bytes_downloaded: Arc::new(AtomicUsize::new(0)) }
    }

    // =============================================================
    //  Single file (static helper)
    // =============================================================

    async fn download_file_inner(
        client: &reqwest::Client,
        url: &str,
        dest: &Path,
        expected_sha1: Option<&str>,
        bytes_downloaded: &AtomicUsize,
    ) -> BackendResult<()> {
        if let Some(sha1) = expected_sha1 {
            if dest.exists() {
                match crate::util::verify_sha1(dest, sha1) {
                    Ok(true) => { debug!("Skipping (SHA1 match): {}", dest.display()); return Ok(()); }
                    Ok(false) => { debug!("SHA1 mismatch, re-downloading: {}", dest.display()); }
                    Err(_) => {}
                }
            }
        }
        if let Some(parent) = dest.parent() { tokio::fs::create_dir_all(parent).await?; }

        let tmp_path = dest.with_extension("tmp");
        let resp = client.get(url).send().await
            .map_err(|e| BackendError::Download(format!("GET {}: {}", url, e)))?;
        if !resp.status().is_success() {
            return Err(BackendError::Download(format!("HTTP {} for {}", resp.status(), url)));
        }

        let mut stream = resp.bytes_stream();
        let mut file = tokio::fs::File::create(&tmp_path).await?;
        let mut downloaded: u64 = 0;
        while let Some(chunk) = stream.next().await {
            let chunk = chunk.map_err(|e| BackendError::Download(e.to_string()))?;
            downloaded += chunk.len() as u64;
            tokio::io::AsyncWriteExt::write_all(&mut file, &chunk).await?;
        }

        if let Some(sha1) = expected_sha1 {
            let actual = crate::util::sha1_file(&tmp_path)
                .map_err(|e| BackendError::Download(format!("SHA1 error: {}", e)))?;
            if !actual.eq_ignore_ascii_case(sha1) {
                let _ = tokio::fs::remove_file(&tmp_path).await;
                return Err(BackendError::Sha1Mismatch {
                    file: url.to_string(),
                    expected: sha1.to_string(),
                    actual,
                });
            }
        }

        tokio::fs::rename(&tmp_path, dest).await?;
        bytes_downloaded.fetch_add(downloaded as usize, Ordering::Relaxed);
        info!("Downloaded: {} → {}", url, dest.display());
        Ok(())
    }

    // =============================================================
    //  Public single file
    // =============================================================

    pub async fn download_file(&self, url: &str, dest: &Path, expected_sha1: Option<&str>) -> BackendResult<()> {
        Self::download_file_inner(&self.client, url, dest, expected_sha1, &self.bytes_downloaded).await
    }

    // =============================================================
    //  Parallel downloads
    // =============================================================

    pub async fn download_all(
        &self,
        files: Vec<(String, PathBuf, Option<String>)>,
        on_progress: Option<ProgressCallback>,
    ) -> Vec<(String, BackendResult<()>)> {
        let semaphore = Arc::new(Semaphore::new(self.max_concurrent));
        let total = files.len();
        let completed = Arc::new(AtomicUsize::new(0));
        let bytes_total = Arc::clone(&self.bytes_downloaded);
        let client = self.client.clone();
        let mut handles = Vec::with_capacity(total);

        for (url, dest, sha1) in files {
            let sem = Arc::clone(&semaphore);
            let comp = Arc::clone(&completed);
            let progress = on_progress.clone();
            let b_total = Arc::clone(&bytes_total);
            let cl = client.clone();

            handles.push(tokio::spawn(async move {
                let _permit = sem.acquire().await.unwrap();
                let result = Self::download_file_inner(&cl, &url, &dest, sha1.as_deref(), &b_total).await;
                let done = comp.fetch_add(1, Ordering::Relaxed) + 1;
                let bytes = b_total.load(Ordering::Relaxed) as u64;
                if let Some(ref cb) = progress { cb(done, total, bytes); }
                (url, result)
            }));
        }

        let mut results = Vec::with_capacity(total);
        for handle in handles {
            if let Ok(r) = handle.await { results.push(r); }
        }
        results
    }

    // =============================================================
    //  Client JAR
    // =============================================================

    pub async fn download_client_jar(&self, meta: &VersionMeta, versions_dir: &Path) -> BackendResult<PathBuf> {
        let client = meta.downloads.as_ref().and_then(|d| d.client.as_ref())
            .ok_or_else(|| BackendError::Download("No client download entry".into()))?;
        let jar_path = versions_dir.join(&meta.id).join(format!("{}.jar", &meta.id));
        self.download_file(&client.url, &jar_path, Some(&client.sha1)).await?;
        Ok(jar_path)
    }

    // =============================================================
    //  Libraries
    // =============================================================

    pub async fn download_libraries(
        &self,
        meta: &VersionMeta,
        libraries_dir: &Path,
        on_progress: Option<ProgressCallback>,
    ) -> Vec<(String, BackendResult<()>)> {
        let libs = crate::infrastructure::http::MojangApiClient::filtered_libraries(meta);
        let mut files = Vec::new();
        for lib in libs {
            if let Some(url) = lib.artifact_url() {
                let path = lib.artifact_path().unwrap_or("");
                let dest = libraries_dir.join(path);
                let sha1 = lib.artifact_sha1();
                files.push((url.to_string(), dest, sha1.map(String::from)));
            }
            if let Some(url) = lib.native_url() {
                let path = lib.native_path().unwrap_or("");
                let dest = libraries_dir.join(path);
                let sha1 = lib.native_sha1();
                files.push((url.to_string(), dest, sha1.map(String::from)));
            }
        }
        self.download_all(files, on_progress).await
    }

    // =============================================================
    //  Assets
    // =============================================================

    pub async fn download_assets(
        &self,
        asset_index: &AssetIndex,
        assets_dir: &Path,
        on_progress: Option<ProgressCallback>,
    ) -> BackendResult<()> {
        let index_path = assets_dir.join("indexes").join(format!("{}.json", asset_index.id));
        self.download_file(&asset_index.url, &index_path, Some(&asset_index.sha1)).await?;

        let index_data = tokio::fs::read_to_string(&index_path).await?;
        let index_json: serde_json::Value = serde_json::from_str(&index_data)?;
        let objects = match index_json["objects"].as_object() {
            Some(obj) => obj,
            None => return Ok(()),
        };

        info!("Downloading {} assets...", objects.len());
        let mut files = Vec::with_capacity(objects.len());
        for (_key, value) in objects {
            let hash = value["hash"].as_str().unwrap_or("");
            let prefix = &hash[..2];
            let url = format!("https://resources.download.minecraft.net/{}/{}", prefix, hash);
            let dest = assets_dir.join("objects").join(prefix).join(hash);
            files.push((url, dest, Some(hash.to_string())));
        }

        self.download_all(files, on_progress).await;
        info!("Assets download complete");
        Ok(())
    }

    // =============================================================
    //  Natives extraction
    // =============================================================

    pub async fn extract_natives(&self, meta: &VersionMeta, libraries_dir: &Path, natives_dir: &Path) -> BackendResult<()> {
        tokio::fs::create_dir_all(natives_dir).await?;
        let native_libs = crate::infrastructure::http::MojangApiClient::native_libraries(meta);

        for lib in native_libs {
            let Some(path) = lib.native_path() else { continue };
            let archive_path = libraries_dir.join(path);
            if !archive_path.exists() { warn!("Native archive not found: {}", archive_path.display()); continue; }

            let exclude = lib.extract.as_ref().and_then(|e| e.exclude.as_ref()).cloned().unwrap_or_default();
            let file = std::fs::File::open(&archive_path)?;
            let mut archive = zip::ZipArchive::new(file)?;

            for i in 0..archive.len() {
                let mut entry = archive.by_index(i)?;
                let name = entry.name().to_string();
                if entry.is_dir() || exclude.iter().any(|e| name.starts_with(e) || name == *e) { continue; }
                let target = natives_dir.join(&name);
                if let Some(parent) = target.parent() { std::fs::create_dir_all(parent)?; }
                let mut out = std::fs::File::create(&target)?;
                std::io::copy(&mut entry, &mut out)?;
            }
            debug!("Extracted natives from: {}", archive_path.display());
        }
        info!("Natives extracted to: {}", natives_dir.display());
        Ok(())
    }

    pub fn total_bytes_downloaded(&self) -> u64 {
        self.bytes_downloaded.load(Ordering::Relaxed) as u64
    }
}
