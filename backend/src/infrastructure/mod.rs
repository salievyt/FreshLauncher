//! Infrastructure Layer — concrete implementations of all backend services.
//!
//! - `sqlite` — Database repositories (SQLite)
//! - `http` — HTTP API clients (Microsoft Auth, Mojang, Modrinth)
//! - `download` — File downloader with SHA1 verification
//! - `process` — Minecraft JVM process launcher

pub mod sqlite;
pub mod http;
pub mod download;
pub mod process;
