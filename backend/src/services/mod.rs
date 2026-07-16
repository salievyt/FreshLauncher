//! Service Layer — business logic / use cases that orchestrate infrastructure.
//!
//! - `loader_installer` — Mod loader installation (Fabric, Quilt, Forge, NeoForge)

mod loader_installer;
pub use loader_installer::LoaderInstallerService;
