//! FreshLauncher Backend — Utility functions.
//!
//! Provides OS detection, SHA-1/SHA-256 hashing, JSON helpers,
//! and platform-specific constants used by all modules.

use anyhow::Result;
use serde::de::DeserializeOwned;
use serde::Serialize;
use sha1::Digest;
use sha2::Sha256;
use std::path::PathBuf;

// =============================================================
//  OS Detection
// =============================================================

/// Operating system type.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OsType {
    Windows,
    MacOs,
    Linux,
    Unknown,
}

/// CPU architecture.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ArchType {
    X86_64,
    Arm64,
    Unknown,
}

/// Returns current OS type.
pub fn current_os() -> OsType {
    let os = std::env::consts::OS;
    match os {
        "windows" => OsType::Windows,
        "macos" => OsType::MacOs,
        "linux" => OsType::Linux,
        _ => OsType::Unknown,
    }
}

/// Returns current CPU architecture.
pub fn current_arch() -> ArchType {
    let arch = std::env::consts::ARCH;
    match arch {
        "x86_64" => ArchType::X86_64,
        "aarch64" => ArchType::Arm64,
        _ => ArchType::Unknown,
    }
}

/// True if running on Apple Silicon.
pub fn is_apple_silicon() -> bool {
    current_os() == OsType::MacOs && current_arch() == ArchType::Arm64
}

/// Platform download identifier (e.g. "windows-x64", "macos-arm64").
pub fn platform_id() -> &'static str {
    match (current_os(), current_arch()) {
        (OsType::Windows, ArchType::X86_64) => "windows-x64",
        (OsType::Windows, ArchType::Arm64) => "windows-arm64",
        (OsType::MacOs, ArchType::X86_64) => "macos-x64",
        (OsType::MacOs, ArchType::Arm64) => "macos-arm64",
        (OsType::Linux, ArchType::X86_64) => "linux-x64",
        (OsType::Linux, ArchType::Arm64) => "linux-arm64",
        _ => "unknown",
    }
}

/// Default .minecraft directory.
pub fn default_minecraft_dir() -> PathBuf {
    match current_os() {
        OsType::Windows => {
            let appdata = std::env::var("APPDATA")
                .unwrap_or_else(|_| "C:\\Users\\Default\\AppData\\Roaming".into());
            PathBuf::from(appdata).join(".minecraft")
        }
        OsType::MacOs => {
            PathBuf::from(std::env::var("HOME").unwrap_or_default())
                .join("Library")
                .join("Application Support")
                .join("minecraft")
        }
        _ => {
            PathBuf::from(std::env::var("HOME").unwrap_or_default()).join(".minecraft")
        }
    }
}

/// FreshLauncher data directory.
pub fn launcher_dir() -> PathBuf {
    match current_os() {
        OsType::Windows => {
            let appdata = std::env::var("APPDATA")
                .unwrap_or_else(|_| "C:\\Users\\Default\\AppData\\Roaming".into());
            PathBuf::from(appdata).join(".freshlauncher")
        }
        OsType::MacOs => {
            PathBuf::from(std::env::var("HOME").unwrap_or_default())
                .join("Library")
                .join("Application Support")
                .join("FreshLauncher")
        }
        _ => {
            PathBuf::from(std::env::var("HOME").unwrap_or_default())
                .join(".local")
                .join("share")
                .join("freshlauncher")
        }
    }
}

/// Java executable name for the current platform.
pub fn java_exe_name() -> &'static str {
    if current_os() == OsType::Windows {
        "java.exe"
    } else {
        "java"
    }
}

// =============================================================
//  Hashing
// =============================================================

/// Computes SHA-1 hex digest of a byte slice (used by Mojang).
pub fn sha1_hex(data: &[u8]) -> String {
    let mut hasher = sha1::Sha1::new();
    hasher.update(data);
    hex::encode(hasher.finalize())
}

/// Computes SHA-1 of a file.
pub fn sha1_file(path: &std::path::Path) -> Result<String> {
    let data = std::fs::read(path)?;
    Ok(sha1_hex(&data))
}

/// Verifies file SHA-1 against expected hash.
pub fn verify_sha1(path: &std::path::Path, expected: &str) -> Result<bool> {
    let actual = sha1_file(path)?;
    Ok(actual.eq_ignore_ascii_case(expected))
}

/// Computes SHA-256 hex digest (used for launcher updates).
pub fn sha256_hex(data: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(data);
    hex::encode(hasher.finalize())
}

/// Computes SHA-256 of a file.
pub fn sha256_file(path: &std::path::Path) -> Result<String> {
    let data = std::fs::read(path)?;
    Ok(sha256_hex(&data))
}

// =============================================================
//  JSON helpers
// =============================================================

/// Deserialize JSON from a file.
pub fn from_json_file<T: DeserializeOwned>(path: &std::path::Path) -> Result<T> {
    let data = std::fs::read_to_string(path)?;
    Ok(serde_json::from_str(&data)?)
}

/// Serialize to JSON file (pretty).
pub fn to_json_file<T: Serialize>(path: &std::path::Path, value: &T) -> Result<()> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let data = serde_json::to_string_pretty(value)?;
    std::fs::write(path, data)?;
    Ok(())
}

/// Parse JSON from string.
pub fn from_json_str<T: DeserializeOwned>(s: &str) -> Result<T> {
    Ok(serde_json::from_str(s)?)
}

// =============================================================
//  Java version parsing
// =============================================================

/// Extract major version from Java version string (e.g. "21.0.5" -> 21).
pub fn java_major_version(version_str: &str) -> Option<u32> {
    let parts: Vec<&str> = version_str.split('.').collect();
    parts.first().and_then(|s| s.parse().ok())
}

// =============================================================
//  Platform-specific native classifier
// =============================================================

/// Native library classifier for the current platform (Mojang format).
pub fn native_classifier() -> &'static str {
    match (current_os(), current_arch()) {
        (OsType::Windows, ArchType::X86_64) => "natives-windows",
        (OsType::Windows, ArchType::Arm64) => "natives-windows-arm64",
        (OsType::MacOs, ArchType::X86_64) => "natives-macos",
        (OsType::MacOs, ArchType::Arm64) => "natives-macos-arm64",
        (OsType::Linux, ArchType::X86_64) => "natives-linux",
        (OsType::Linux, ArchType::Arm64) => "natives-linux-arm64",
        _ => "natives-linux",
    }
}
