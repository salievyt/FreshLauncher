//! FreshLauncher Backend — Local Logic Layer for Minecraft Launcher.
//!
//! ## Architecture (Clean Architecture — simplified)
//!
//! ```text
//! ┌──────────────────────────────────────────────┐
//! │               api.rs (Facade)                 │
//! ├──────────────────┬───────────────────────────┤
//! │   domain/        │  Pure business models     │
//! │   services/      │  Business logic           │
//! │   infrastructure/│  SQLite, HTTP, Download   │
//! ├──────────────────┴───────────────────────────┤
//! │   util.rs   |   error.rs  (cross-cutting)    │
//! └──────────────────────────────────────────────┘
//! ```
//!
//! ## Modules
//!
//! | Layer | Module | Responsibility |
//! |-------|--------|----------------|
//! | Domain | `domain::account` | Account, AccountType, DeviceCodeResponse |
//! | Domain | `domain::instance` | GameInstance, InstalledMod |
//! | Domain | `domain::version` | VersionManifest, VersionMeta, LibraryEntry |
//! | Domain | `domain::mod_loader` | LoaderType, InstallResult |
//! | Domain | `domain::content` | SearchResult, ProjectVersion (Modrinth) |
//! | Domain | `domain::process` | LaunchResult |
//! | Services | `services::loader_installer` | Fabric/Quilt/Forge/NeoForge installers |
//! | Infra | `infrastructure::sqlite` | DatabaseManager (SQLite) |
//! | Infra | `infrastructure::http` | MicrosoftAuth, MojangApi, ModrinthApi |
//! | Infra | `infrastructure::download` | DownloadManager with SHA1 |
//! | Infra | `infrastructure::process` | ProcessLauncher (JVM child process) |
//!
//! # Example usage
//!
//! ```rust,no_run
//! use freshlauncher_backend::api::BackendApi;
//!
//! #[tokio::main]
//! async fn main() {
//!     let api = BackendApi::new(
//!         std::path::PathBuf::from("~/.freshlauncher"),
//!         std::path::PathBuf::from("~/.minecraft"),
//!         "your-azure-client-id".into(),
//!     ).await;
//!
//!     let manifest = api.metadata_fetch_manifest().await.unwrap();
//!     println!("Latest release: {}", manifest.latest.release);
//! }
//! ```

pub mod api;
pub mod domain;
pub mod services;
pub mod infrastructure;
pub mod error;
pub mod util;
