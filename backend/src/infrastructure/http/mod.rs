//! HTTP API clients for external services.
//!
//! - `microsoft_auth` — Microsoft OAuth device code flow + Xbox/XSTS/Minecraft chain
//! - `mojang_api` — Mojang version manifest and metadata API
//! - `modrinth_api` — Modrinth API v3

mod microsoft_auth;
mod mojang_api;
mod modrinth_api;

pub use microsoft_auth::MicrosoftAuthClient;
pub use mojang_api::MojangApiClient;
pub use modrinth_api::ModrinthApiClient;
