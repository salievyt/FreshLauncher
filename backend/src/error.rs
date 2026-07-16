//! Centralized error types for the FreshLauncher backend.
//! Each module defines its own error variant.

use thiserror::Error;

#[derive(Error, Debug)]
pub enum BackendError {
    // -- Auth --
    #[error("Authentication failed: {0}")]
    Auth(String),

    #[error("Microsoft OAuth error: {0}")]
    OAuth(String),

    #[error("Xbox Live error: {0}")]
    XboxLive(String),

    #[error("Minecraft Services error: {0}")]
    MinecraftServices(String),

    #[error("No Xbox Live account: {0}")]
    NoXboxAccount(String),

    #[error("Game not owned (empty entitlements)")]
    GameNotOwned,

    // -- Metadata --
    #[error("Version manifest error: {0}")]
    Manifest(String),

    #[error("Version not found: {0}")]
    VersionNotFound(String),

    #[error("Library resolution error: {0}")]
    Library(String),

    // -- Download --
    #[error("Download failed: {0}")]
    Download(String),

    #[error("SHA1 mismatch for {file}: expected {expected}, got {actual}")]
    Sha1Mismatch { file: String, expected: String, actual: String },

    #[error("Network error: {0}")]
    Network(String),

    // -- ModLoaders --
    #[error("Mod loader error: {0}")]
    ModLoader(String),

    #[error("Unsupported mod loader: {0}")]
    UnsupportedLoader(String),

    // -- Instance --
    #[error("Database error: {0}")]
    Database(String),

    #[error("Instance not found: {0}")]
    InstanceNotFound(String),

    #[error("Storage error: {0}")]
    Storage(String),

    // -- Process --
    #[error("Process launch failed: {0}")]
    Process(String),

    #[error("Java not found at: {0}")]
    JavaNotFound(String),

    // -- Content API --
    #[error("Modrinth API error: {0}")]
    Modrinth(String),

    // -- General --
    #[error("IO error: {0}")]
    Io(#[from] std::io::Error),

    #[error("JSON error: {0}")]
    Json(#[from] serde_json::Error),

    #[error("HTTP error: {0}")]
    Http(#[from] reqwest::Error),

    #[error("Zip error: {0}")]
    Zip(#[from] zip::result::ZipError),

    #[error("Internal error: {0}")]
    Internal(String),
}

pub type BackendResult<T> = Result<T, BackendError>;
