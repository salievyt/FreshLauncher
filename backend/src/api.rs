//! Public API — единый фасад для вызова из UI лаунчера.
//!
//! `BackendApi` объединяет все 3 слоя новой архитектуры:
//! - **Domain** — чистые модели
//! - **Infrastructure** — SQLite, HTTP, download, process
//! - **Services** — бизнес-логика (мод-загрузчики)

use crate::domain::account::{Account, DeviceCodeResponse};
use crate::domain::content::{ProjectVersion, SearchResult};
use crate::domain::instance::GameInstance;
use crate::domain::mod_loader::{InstallResult, LoaderType};
use crate::domain::process::LaunchResult;
use crate::domain::version::{VersionManifest, VersionMeta};
use crate::error::BackendResult;
use crate::infrastructure::download::DownloadManager;
use crate::infrastructure::http::{MicrosoftAuthClient, MojangApiClient, ModrinthApiClient};
use crate::infrastructure::process::ProcessLauncher;
use crate::infrastructure::sqlite::DatabaseManager;
use crate::services::LoaderInstallerService;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::sync::Mutex;
use tracing::info;

/// Единый API для лаунчера.
pub struct BackendApi {
    pub microsoft_auth: MicrosoftAuthClient,
    pub mojang_api: Arc<Mutex<MojangApiClient>>,
    pub download: DownloadManager,
    pub loader_installer: LoaderInstallerService,
    pub database: Arc<Mutex<DatabaseManager>>,
    pub process: ProcessLauncher,
    pub modrinth: ModrinthApiClient,
    pub minecraft_dir: PathBuf,
    pub instances_dir: PathBuf,
}

impl BackendApi {
    /// Create a new BackendApi with all services initialized.
    pub async fn new(
        launcher_dir: PathBuf,
        minecraft_dir: PathBuf,
        azure_client_id: String,
    ) -> Self {
        let instances_dir = launcher_dir.join("instances");
        let cache_dir = launcher_dir.join("cache");

        let _ = tokio::fs::create_dir_all(&instances_dir).await;
        let _ = tokio::fs::create_dir_all(&cache_dir).await;

        let db_path = launcher_dir.join("freshlauncher.db");
        let db = DatabaseManager::open(db_path).expect("Failed to open database");

        Self {
            microsoft_auth: MicrosoftAuthClient::new(azure_client_id),
            mojang_api: Arc::new(Mutex::new(MojangApiClient::new(cache_dir))),
            download: DownloadManager::new(6),
            loader_installer: LoaderInstallerService::new(),
            database: Arc::new(Mutex::new(db)),
            process: ProcessLauncher::new(),
            modrinth: ModrinthApiClient::new(),
            minecraft_dir,
            instances_dir,
        }
    }

    // =============================================================
    //  Auth
    // =============================================================

    pub async fn auth_request_device_code(&self) -> BackendResult<DeviceCodeResponse> {
        self.microsoft_auth.request_device_code().await
    }

    pub async fn auth_login_microsoft(
        &self,
        dc: &DeviceCodeResponse,
        on_status: impl Fn(&str),
    ) -> BackendResult<Account> {
        let account = self.microsoft_auth.login_with_device_code(dc, on_status).await?;
        let db = self.database.lock().await;
        let _ = db.save_account(&account);
        Ok(account)
    }

    pub fn auth_login_offline(&self, username: &str) -> BackendResult<Account> {
        self.microsoft_auth.login_offline(username)
    }

    // =============================================================
    //  Metadata
    // =============================================================

    pub async fn metadata_fetch_manifest(&self) -> BackendResult<VersionManifest> {
        let mut meta = self.mojang_api.lock().await;
        Ok(meta.fetch_manifest().await?.clone())
    }

    pub async fn metadata_load_version(&self, id: &str) -> BackendResult<VersionMeta> {
        let meta = self.mojang_api.lock().await;
        meta.load_version(id).await
    }

    pub async fn metadata_release_versions(&self) -> BackendResult<Vec<String>> {
        let meta = self.mojang_api.lock().await;
        Ok(meta.release_versions().into_iter().map(|v| v.id.clone()).collect())
    }

    // =============================================================
    //  Download
    // =============================================================

    pub async fn download_game(&self, version: &VersionMeta) -> BackendResult<()> {
        let libs_dir = self.minecraft_dir.join("libraries");
        let assets_dir = self.minecraft_dir.join("assets");
        let versions_dir = self.minecraft_dir.join("versions");

        self.download.download_client_jar(version, &versions_dir).await?;
        self.download.download_libraries(version, &libs_dir, None).await;

        if let Some(ref asset_index) = version.asset_index {
            self.download.download_assets(asset_index, &assets_dir, None).await?;
        }

        let natives_dir = versions_dir.join(&version.id).join("natives");
        self.download.extract_natives(version, &libs_dir, &natives_dir).await?;

        info!("Game files ready for version: {}", version.id);
        Ok(())
    }

    // =============================================================
    //  Mod Loaders
    // =============================================================

    pub async fn install_loader(
        &self,
        loader: LoaderType,
        mc_version: &str,
    ) -> BackendResult<InstallResult> {
        self.loader_installer.install(loader, mc_version, &self.minecraft_dir).await
    }

    // =============================================================
    //  Instances
    // =============================================================

    pub async fn instance_create(&self, name: &str, mc_version: &str) -> BackendResult<GameInstance> {
        let db = self.database.lock().await;
        let inst = db.create_instance(name, mc_version)?;
        let dir = inst.directory(&self.instances_dir);
        tokio::fs::create_dir_all(dir.join("mods")).await?;
        tokio::fs::create_dir_all(dir.join("saves")).await?;
        tokio::fs::create_dir_all(dir.join("config")).await?;
        tokio::fs::create_dir_all(dir.join("resourcepacks")).await?;
        Ok(inst)
    }

    pub async fn instance_get(&self, id: &str) -> BackendResult<GameInstance> {
        let db = self.database.lock().await;
        db.get_instance(id)
    }

    pub async fn instance_list(&self) -> BackendResult<Vec<GameInstance>> {
        let db = self.database.lock().await;
        db.list_instances()
    }

    pub async fn instance_delete(&self, id: &str) -> BackendResult<()> {
        let db = self.database.lock().await;
        db.delete_instance(id)?;
        let dir = self.instances_dir.join(id);
        let _ = tokio::fs::remove_dir_all(&dir).await;
        Ok(())
    }

    pub async fn instance_save(&self, inst: &GameInstance) -> BackendResult<()> {
        let db = self.database.lock().await;
        db.update_instance(inst)
    }

    // =============================================================
    //  Process
    // =============================================================

    pub async fn launch_game(
        &self,
        instance_id: &str,
        on_log: impl Fn(&str) + Send + Sync + 'static,
    ) -> BackendResult<LaunchResult> {
        let inst = { let db = self.database.lock().await; db.get_instance(instance_id)? };
        let meta = { let m = self.mojang_api.lock().await; m.load_version(&inst.minecraft_version).await? };
        let account = crate::domain::account::Account::new_offline("Player".into());

        self.process.launch(&inst, &meta, &account, &self.minecraft_dir, None, on_log).await
    }

    pub async fn process_kill(&self) -> BackendResult<()> {
        self.process.kill().await
    }

    pub async fn process_is_running(&self) -> bool {
        self.process.is_running().await
    }

    // =============================================================
    //  Content (Modrinth)
    // =============================================================

    pub async fn content_search(&self, query: &str, limit: i64) -> BackendResult<SearchResult> {
        self.modrinth.search(query, limit, 0, None).await
    }

    pub async fn content_get_versions(
        &self,
        project_id: &str,
        game_version: Option<&str>,
        loader: Option<&str>,
    ) -> BackendResult<Vec<ProjectVersion>> {
        self.modrinth.get_versions(project_id, game_version, loader).await
    }

    pub async fn content_resolve_deps(
        &self,
        project_id: &str,
        game_version: &str,
        loader: &str,
    ) -> BackendResult<Vec<ProjectVersion>> {
        self.modrinth.resolve_dependencies(project_id, game_version, loader).await
    }
}
