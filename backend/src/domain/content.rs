//! Content / Modrinth domain models — pure data for the Modrinth API.
//!
//! Types: [`SearchResult`], [`ProjectHit`], [`ProjectVersion`], etc.

use serde::{Deserialize, Serialize};

// =============================================================
//  Search
// =============================================================

/// Result of a Modrinth search query.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct SearchResult {
    pub hits: Vec<ProjectHit>,
    pub total_hits: i64,
    pub offset: i64,
    pub limit: i64,
}

/// A single project hit from search results.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ProjectHit {
    pub project_id: String,
    pub title: String,
    pub description: String,
    pub author: Option<String>,
    pub icon_url: Option<String>,
    pub versions: Vec<String>,
    pub downloads: i64,
    pub follows: i64,
    pub date_created: Option<String>,
    pub date_modified: Option<String>,
    pub latest_version: Option<String>,
    pub project_type: Option<String>,
    pub slug: Option<String>,
    pub categories: Option<Vec<String>>,
    pub loaders: Option<Vec<String>>,
    pub game_versions: Option<Vec<String>>,
}

// =============================================================
//  Version
// =============================================================

/// A specific version of a Modrinth project.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ProjectVersion {
    pub id: String,
    pub project_id: String,
    pub name: Option<String>,
    pub version_number: String,
    pub game_versions: Vec<String>,
    pub loaders: Vec<String>,
    pub files: Vec<ModFile>,
    pub dependencies: Vec<Dependency>,
    pub date_published: String,
    pub changelog: Option<String>,
    pub version_type: Option<String>,
}

/// A file attached to a Modrinth version.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ModFile {
    pub url: String,
    pub filename: String,
    pub hashes: ModHashes,
    pub primary: bool,
    pub size: i64,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ModHashes {
    pub sha1: String,
    pub sha512: Option<String>,
}

/// A dependency on another Modrinth project.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct Dependency {
    pub version_id: Option<String>,
    pub project_id: Option<String>,
    pub dependency_type: String,
}
