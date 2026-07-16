//! FreshLauncher REST API Server
//!
//! HTTP API server for the JavaFX launcher. Serves endpoints that the
//! desktop launcher connects to for news, builds, mods, auth, profile,
//! launcher updates, Java download links, and server status.
//!
//! ## Endpoints
//!
//! | Method | Path | Description |
//! |--------|------|-------------|
//! | GET | `/v1/news` | Latest news articles |
//! | GET | `/v1/mods` | Mod list |
//! | GET | `/v1/mods/updates` | Mod update checks |
//! | GET | `/v1/builds` | Game builds list |
//! | GET | `/v1/builds/{id}` | Single build details |
//! | GET | `/v1/builds/{id}/download` | Build download info |
//! | GET | `/v1/servers` | Server status |
//! | POST | `/v1/auth/login` | Fresh account login |
//! | POST | `/v1/auth/register` | Fresh account register |
//! | POST | `/v1/auth/refresh` | Refresh auth token |
//! | GET | `/v1/profile` | User profile |
//! | GET | `/v1/launcher/version` | Launcher version check |
//! | GET | `/v1/launcher/files` | Launcher update files |
//! | GET | `/v1/java` | Java download URLs |
//! | GET | `/v1/java/files/{id}` | Download Java archive (streaming proxy) |
//! | GET | `/health` | Health check |

use axum::{
    body::Body,
    extract::{Path, State},
    http::{HeaderMap, StatusCode},
    response::Json,
    routing::{get, post},
    Router,
};
use chrono::{DateTime, Utc};
use futures::stream::TryStreamExt;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use tower_http::cors::CorsLayer;
use tracing::{info, warn};
use uuid::Uuid;

// =============================================================
//  API Response Wrapper
// =============================================================

/// Standard API response wrapper matching Java launcher expectations.
#[derive(Serialize)]
struct ApiResponse<T: Serialize> {
    success: bool,
    data: Option<T>,
    error: Option<String>,
}

impl<T: Serialize> ApiResponse<T> {
    fn ok(data: T) -> Json<Self> {
        Json(Self { success: true, data: Some(data), error: None })
    }

    fn err(msg: &str) -> Json<Self> {
        Json(Self { success: false, data: None, error: Some(msg.to_string()) })
    }
}

// =============================================================
//  Models
// =============================================================

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct NewsItem {
    id: String,
    title: String,
    description: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    image_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    detail_url: Option<String>,
    publish_date: String,
    author: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    tags: Option<Vec<String>>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ModEntry {
    id: String,
    name: String,
    description: String,
    version: String,
    author: String,
    loader: String,
    download_url: Option<String>,
    icon_url: Option<String>,
    latest_version: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct BuildEntry {
    id: String,
    name: String,
    description: String,
    #[serde(rename = "type")]
    build_type: String,
    minecraft_version: String,
    loader: String,
    loader_version: String,
    version: String,
    author: String,
    icon_url: Option<String>,
    banner_url: Option<String>,
    created_at: String,
    updated_at: String,
    mods: Vec<String>,
    resource_packs: Vec<String>,
    shader_packs: Vec<String>,
    download_count: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct BuildDownload {
    download_url: String,
    name: String,
    file_size: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ServerStatus {
    online: bool,
    players: i64,
    max_players: i64,
    tps: f64,
    version: String,
    motd: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct LoginRequest {
    email: String,
    password: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct LoginResponse {
    token: String,
    user: UserProfile,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RegisterRequest {
    username: String,
    email: String,
    password: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct UserProfile {
    username: String,
    uuid: String,
    avatar_url: Option<String>,
    email: String,
    registration_date: String,
    last_login: String,
    launch_count: i64,
    verified: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct StoredUser {
    username: String,
    email: String,
    password_hash: String,
    uuid: String,
    avatar_url: Option<String>,
    registration_date: String,
    last_login: String,
    launch_count: i64,
    verified: bool,
    token: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct LauncherVersion {
    version: String,
    download_url: String,
    sha256: String,
    size: i64,
    changelog: String,
    mandatory: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct LauncherFile {
    path: String,
    url: String,
    sha256: String,
    size: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct JavaVersion {
    version: String,
    platform: String,
    architecture: String,
    download_url: String,
    file_size: i64,
    checksum: String,
}

// =============================================================
//  App State
// =============================================================

struct AppState {
    backend: freshlauncher_backend::api::BackendApi,
    news: Vec<NewsItem>,
    mods: Vec<ModEntry>,
    builds: Vec<BuildEntry>,
    users: Mutex<Vec<StoredUser>>,
    launcher_version: LauncherVersion,
    launcher_files: Vec<LauncherFile>,
    java_versions: Vec<JavaVersion>,
    java_files_map: HashMap<String, JavaVersion>,
    server_status: ServerStatus,
}

// =============================================================
//  Handlers
// =============================================================

/// GET /health
async fn health() -> Json<serde_json::Value> {
    Json(serde_json::json!({
        "status": "ok",
        "version": "2.0.0",
        "timestamp": Utc::now().to_rfc3339()
    }))
}

/// GET /v1/news
async fn get_news(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<NewsItem>>> {
    ApiResponse::ok(state.news.clone())
}

/// GET /v1/mods
async fn get_mods(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<ModEntry>>> {
    ApiResponse::ok(state.mods.clone())
}

/// GET /v1/mods/updates
async fn get_mod_updates(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<ModEntry>>> {
    let updates: Vec<ModEntry> = state.mods.iter()
        .filter(|m| m.latest_version.is_some() && m.latest_version.as_deref() != Some(&m.version))
        .cloned()
        .collect();
    ApiResponse::ok(updates)
}

/// GET /v1/builds
async fn list_builds(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<BuildEntry>>> {
    ApiResponse::ok(state.builds.clone())
}

/// GET /v1/builds/{id}
async fn get_build(
    State(state): State<Arc<AppState>>,
    Path(id): Path<String>,
) -> (StatusCode, Json<ApiResponse<BuildEntry>>) {
    match state.builds.iter().find(|b| b.id == id) {
        Some(build) => (StatusCode::OK, ApiResponse::ok(build.clone())),
        None => (StatusCode::NOT_FOUND, ApiResponse::err("Build not found")),
    }
}

/// GET /v1/builds/{id}/download
async fn download_build(
    State(state): State<Arc<AppState>>,
    Path(id): Path<String>,
) -> (StatusCode, Json<ApiResponse<BuildDownload>>) {
    match state.builds.iter().find(|b| b.id == id) {
        Some(build) => {
            let dl = BuildDownload {
                download_url: format!("http://localhost:8080/v1/builds/{}/download", id),
                name: build.name.clone(),
                file_size: 50_000_000,
            };
            (StatusCode::OK, ApiResponse::ok(dl))
        }
        None => (StatusCode::NOT_FOUND, ApiResponse::err("Build not found")),
    }
}

/// GET /v1/servers
async fn get_servers(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<ServerStatus>> {
    ApiResponse::ok(state.server_status.clone())
}

/// POST /v1/auth/login
async fn login(
    State(state): State<Arc<AppState>>,
    Json(req): Json<LoginRequest>,
) -> (StatusCode, Json<ApiResponse<LoginResponse>>) {
    let users = state.users.lock().unwrap();
    let user = users.iter().find(|u| u.email == req.email);

    match user {
        Some(u) => {
            let hash = simple_hash(&req.password);
            if u.password_hash == hash {
                let profile = UserProfile {
                    username: u.username.clone(),
                    uuid: u.uuid.clone(),
                    avatar_url: u.avatar_url.clone(),
                    email: u.email.clone(),
                    registration_date: u.registration_date.clone(),
                    last_login: Utc::now().to_rfc3339(),
                    launch_count: u.launch_count,
                    verified: u.verified,
                };
                (StatusCode::OK, ApiResponse::ok(LoginResponse {
                    token: u.token.clone(),
                    user: profile,
                }))
            } else {
                (StatusCode::UNAUTHORIZED, ApiResponse::err("Invalid password"))
            }
        }
        None => (StatusCode::UNAUTHORIZED, ApiResponse::err("Account not found")),
    }
}

/// POST /v1/auth/register
async fn register(
    State(state): State<Arc<AppState>>,
    Json(req): Json<RegisterRequest>,
) -> (StatusCode, Json<ApiResponse<LoginResponse>>) {
    let mut users = state.users.lock().unwrap();

    if users.iter().any(|u| u.email == req.email) {
        return (StatusCode::CONFLICT, ApiResponse::err("Email already registered"));
    }

    if users.iter().any(|u| u.username == req.username) {
        return (StatusCode::CONFLICT, ApiResponse::err("Username already taken"));
    }

    let uuid = Uuid::new_v4().to_string();
    let token = Uuid::new_v4().to_string();
    let now = Utc::now().to_rfc3339();

    let stored = StoredUser {
        username: req.username.clone(),
        email: req.email,
        password_hash: simple_hash(&req.password),
        uuid: uuid.clone(),
        avatar_url: None,
        registration_date: now.clone(),
        last_login: now.clone(),
        launch_count: 0,
        verified: false,
        token: token.clone(),
    };

    let profile = UserProfile {
        username: stored.username.clone(),
        uuid,
        avatar_url: None,
        email: stored.email.clone(),
        registration_date: now.clone(),
        last_login: now,
        launch_count: 0,
        verified: false,
    };

    users.push(stored);
    info!("New user registered: {}", profile.username);

    (StatusCode::CREATED, ApiResponse::ok(LoginResponse { token, user: profile }))
}

/// POST /v1/auth/refresh
async fn refresh_token(
    State(state): State<Arc<AppState>>,
    headers: HeaderMap,
) -> (StatusCode, Json<ApiResponse<LoginResponse>>) {
    let token = match headers.get("Authorization")
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
    {
        Some(t) => t.to_string(),
        None => return (StatusCode::UNAUTHORIZED, ApiResponse::err("Missing token")),
    };

    let mut users = state.users.lock().unwrap();
    match users.iter_mut().find(|u| u.token == token) {
        Some(user) => {
            let new_token = Uuid::new_v4().to_string();
            user.token = new_token.clone();
            user.last_login = Utc::now().to_rfc3339();

            let profile = UserProfile {
                username: user.username.clone(),
                uuid: user.uuid.clone(),
                avatar_url: user.avatar_url.clone(),
                email: user.email.clone(),
                registration_date: user.registration_date.clone(),
                last_login: user.last_login.clone(),
                launch_count: user.launch_count,
                verified: user.verified,
            };

            (StatusCode::OK, ApiResponse::ok(LoginResponse {
                token: new_token,
                user: profile,
            }))
        }
        None => (StatusCode::UNAUTHORIZED, ApiResponse::err("Invalid token")),
    }
}

/// Helper: extract user from Authorization header
fn get_user_from_header<'a>(users: &'a [StoredUser], headers: &HeaderMap) -> Option<&'a StoredUser> {
    headers.get("Authorization")
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .and_then(|token| users.iter().find(|u| u.token == token))
}

/// GET /v1/profile
async fn get_profile(
    State(state): State<Arc<AppState>>,
    headers: HeaderMap,
) -> (StatusCode, Json<ApiResponse<UserProfile>>) {
    let users = state.users.lock().unwrap();
    match get_user_from_header(&users, &headers) {
        Some(user) => {
            let profile = UserProfile {
                username: user.username.clone(),
                uuid: user.uuid.clone(),
                avatar_url: user.avatar_url.clone(),
                email: user.email.clone(),
                registration_date: user.registration_date.clone(),
                last_login: user.last_login.clone(),
                launch_count: user.launch_count,
                verified: user.verified,
            };
            (StatusCode::OK, ApiResponse::ok(profile))
        }
        None => (StatusCode::UNAUTHORIZED, ApiResponse::err("Not authenticated")),
    }
}

/// GET /v1/launcher/version
async fn get_launcher_version(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<LauncherVersion>> {
    ApiResponse::ok(state.launcher_version.clone())
}

/// GET /v1/launcher/files
async fn get_launcher_files(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<LauncherFile>>> {
    ApiResponse::ok(state.launcher_files.clone())
}

/// GET /v1/java
async fn get_java_versions(
    State(state): State<Arc<AppState>>,
) -> Json<ApiResponse<Vec<JavaVersion>>> {
    ApiResponse::ok(state.java_versions.clone())
}

/// GET /v1/java/files/{id}
///
/// Streaming proxy: downloads Java archive from Adoptium and streams it
/// to the client with proper Content-Type and Content-Disposition headers.
async fn download_java_file(
    State(state): State<Arc<AppState>>,
    Path(id): Path<String>,
) -> Result<(StatusCode, axum::response::Response<Body>), (StatusCode, &'static str)> {
    let info = state.java_files_map.get(&id)
        .ok_or((StatusCode::NOT_FOUND, "Java file not found"))?;

    // Stream the file from Adoptium through our server
    let client = reqwest::Client::new();
    let resp = client.get(&info.download_url)
        .send()
        .await
        .map_err(|_| (StatusCode::BAD_GATEWAY, "Failed to fetch Java archive from upstream"))?;

    let status = resp.status();
    let content_type = resp.headers()
        .get("content-type")
        .and_then(|v| v.to_str().ok())
        .unwrap_or("application/octet-stream")
        .to_string();

    // Extract filename from the download URL
    let filename = info.download_url.rsplit('/').next().unwrap_or("java.tar.gz");
    let content_disposition = format!("attachment; filename=\"{}\"", filename);

    // Map reqwest errors to std::io::Error for axum Body::from_stream
    let stream = resp.bytes_stream()
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::Other, e));

    let body = Body::from_stream(stream);

    let response = axum::response::Response::builder()
        .status(status)
        .header("Content-Type", content_type)
        .header("Content-Disposition", content_disposition)
        .body(body)
        .map_err(|_| (StatusCode::INTERNAL_SERVER_ERROR, "Failed to build response"))?;

    Ok((StatusCode::OK, response))
}

// =============================================================
//  Seed Data
// =============================================================

fn seed_news() -> Vec<NewsItem> {
    vec![
        NewsItem {
            id: "1".into(),
            title: "FreshLauncher 2.0 Released!".into(),
            description: "We are excited to announce FreshLauncher 2.0! Complete rewrite in Rust with improved performance, new UI, and better mod support.".into(),
            content: Some("After months of development, FreshLauncher 2.0 is finally here!\n\n## What's New\n\n- **Rust Backend**: Brand new backend written in Rust for blazing fast performance\n- **Clean Architecture**: Modular MVVM architecture for maintainability\n- **New UI**: Modern glassmorphism design with smooth animations\n- **Mod Support**: Full support for Fabric, Forge, NeoForge, and Quilt\n- **Instance Manager**: Create separate game instances for different modpacks\n- **Auto Update**: Seamless launcher updates with SHA-256 verification\n- **Multiple Accounts**: Support for Microsoft, offline, and Fresh accounts".into()),
            image_url: Some("https://launcher.freshtime.pro/images/banner-2.0.png".into()),
            detail_url: Some("https://launcher.freshtime.pro/news/2.0-release".into()),
            publish_date: "2026-07-16T10:00:00Z".into(),
            author: "FreshLauncher Team".into(),
            tags: Some(vec!["release".into(), "major".into(), "2.0".into()]),
        },
        NewsItem {
            id: "2".into(),
            title: "Minecraft 1.21 Support".into(),
            description: "FreshLauncher now fully supports Minecraft 1.21 with all major mod loaders.".into(),
            content: Some("Minecraft 1.21 is here and FreshLauncher supports it out of the box!\n\n- Full 1.21 version manifest support\n- Fabric, Forge, NeoForge, and Quilt loaders\n- Automatic library and asset downloads\n- Mod compatibility checking".into()),
            image_url: Some("https://launcher.freshtime.pro/images/mc-1.21.png".into()),
            detail_url: Some("https://launcher.freshtime.pro/news/mc-1.21".into()),
            publish_date: "2026-06-15T08:00:00Z".into(),
            author: "FreshLauncher Team".into(),
            tags: Some(vec!["minecraft".into(), "1.21".into(), "update".into()]),
        },
        NewsItem {
            id: "3".into(),
            title: "New Modrinth Integration".into(),
            description: "Browse and install mods directly from Modrinth within the launcher.".into(),
            content: Some("We've integrated the Modrinth API directly into FreshLauncher!\n\n- Search thousands of mods\n- One-click install\n- Automatic dependency resolution\n- Update notifications for installed mods".into()),
            image_url: Some("https://launcher.freshtime.pro/images/modrinth.png".into()),
            detail_url: Some("https://launcher.freshtime.pro/news/modrinth-integration".into()),
            publish_date: "2026-05-20T12:00:00Z".into(),
            author: "FreshLauncher Team".into(),
            tags: Some(vec!["modrinth".into(), "mods".into(), "integration".into()]),
        },
        NewsItem {
            id: "4".into(),
            title: "Community Event: Summer Build Contest".into(),
            description: "Join our Summer Build Contest and win exclusive prizes! Show off your best modpacks.".into(),
            content: Some("We're hosting a Summer Build Contest!\n\nCreate the best modpack using FreshLauncher's build system and win:\n- First Place: Custom profile badge + $100\n- Second Place: Profile badge\n- Third Place: Honorable mention\n\nSubmit your builds through the launcher!".into()),
            image_url: Some("https://launcher.freshtime.pro/images/contest.png".into()),
            detail_url: Some("https://launcher.freshtime.pro/news/summer-contest".into()),
            publish_date: "2026-07-01T09:00:00Z".into(),
            author: "Community Team".into(),
            tags: Some(vec!["event".into(), "contest".into(), "community".into()]),
        },
    ]
}

fn seed_mods() -> Vec<ModEntry> {
    vec![
        ModEntry {
            id: "sodium".into(),
            name: "Sodium".into(),
            description: "Modern rendering engine for Minecraft that greatly improves performance".into(),
            version: "0.6.0".into(),
            author: "CaffeineMC".into(),
            loader: "fabric".into(),
            download_url: Some("https://cdn.modrinth.com/data/sodium/0.6.0.jar".into()),
            icon_url: Some("https://cdn.modrinth.com/data/sodium/icon.png".into()),
            latest_version: Some("0.6.1".into()),
        },
        ModEntry {
            id: "iris".into(),
            name: "Iris".into(),
            description: "A modern shader pack loader for Minecraft".into(),
            version: "1.7.3".into(),
            author: "Iris Team".into(),
            loader: "fabric".into(),
            download_url: Some("https://cdn.modrinth.com/data/iris/1.7.3.jar".into()),
            icon_url: Some("https://cdn.modrinth.com/data/iris/icon.png".into()),
            latest_version: None,
        },
        ModEntry {
            id: "lithium".into(),
            name: "Lithium".into(),
            description: "General optimization mod that improves server and client performance".into(),
            version: "0.12.6".into(),
            author: "CaffeineMC".into(),
            loader: "fabric".into(),
            download_url: Some("https://cdn.modrinth.com/data/lithium/0.12.6.jar".into()),
            icon_url: Some("https://cdn.modrinth.com/data/lithium/icon.png".into()),
            latest_version: Some("0.12.7".into()),
        },
        ModEntry {
            id: "jei".into(),
            name: "Just Enough Items".into(),
            description: "View item recipes and usages in-game".into(),
            version: "19.0.0.50".into(),
            author: "mezz".into(),
            loader: "forge".into(),
            download_url: Some("https://cdn.modrinth.com/data/jei/19.0.0.50.jar".into()),
            icon_url: Some("https://cdn.modrinth.com/data/jei/icon.png".into()),
            latest_version: None,
        },
        ModEntry {
            id: "create".into(),
            name: "Create".into(),
            description: "Aesthetic technology mod that adds machinery, automation, and building tools".into(),
            version: "6.0.0".into(),
            author: "Create Team".into(),
            loader: "forge".into(),
            download_url: Some("https://cdn.modrinth.com/data/create/6.0.0.jar".into()),
            icon_url: Some("https://cdn.modrinth.com/data/create/icon.png".into()),
            latest_version: Some("6.0.1".into()),
        },
    ]
}

fn seed_builds() -> Vec<BuildEntry> {
    let now = Utc::now().to_rfc3339();
    vec![
        BuildEntry {
            id: "survival-plus".into(),
            name: "Survival Plus".into(),
            description: "Enhanced survival experience with quality-of-life mods and optimizations".into(),
            build_type: "survival".into(),
            minecraft_version: "1.21".into(),
            loader: "fabric".into(),
            loader_version: "0.16.5".into(),
            version: "3.2.0".into(),
            author: "FreshLauncher".into(),
            icon_url: Some("https://launcher.freshtime.pro/builds/survival-plus/icon.png".into()),
            banner_url: Some("https://launcher.freshtime.pro/builds/survival-plus/banner.png".into()),
            created_at: "2026-01-15T10:00:00Z".into(),
            updated_at: now.clone(),
            mods: vec!["sodium".into(), "iris".into(), "lithium".into()],
            resource_packs: vec!["faithful-64x".into()],
            shader_packs: vec!["complimentary-shaders".into()],
            download_count: 15234,
        },
        BuildEntry {
            id: "skyblock-advanced".into(),
            name: "SkyBlock Advanced".into(),
            description: "Hardcore SkyBlock experience with custom island generation and progression".into(),
            build_type: "skyblock".into(),
            minecraft_version: "1.21".into(),
            loader: "forge".into(),
            loader_version: "52.0.1".into(),
            version: "2.1.0".into(),
            author: "FreshLauncher".into(),
            icon_url: Some("https://launcher.freshtime.pro/builds/skyblock/icon.png".into()),
            banner_url: Some("https://launcher.freshtime.pro/builds/skyblock/banner.png".into()),
            created_at: "2026-02-20T10:00:00Z".into(),
            updated_at: now.clone(),
            mods: vec!["create".into()],
            resource_packs: vec![],
            shader_packs: vec![],
            download_count: 8921,
        },
        BuildEntry {
            id: "creative-world".into(),
            name: "Creative World Builder".into(),
            description: "Ultimate creative building experience with WorldEdit, WorldPainter, and building tools".into(),
            build_type: "creative".into(),
            minecraft_version: "1.20.4".into(),
            loader: "fabric".into(),
            loader_version: "0.16.5".into(),
            version: "1.0.0".into(),
            author: "BuildTeam".into(),
            icon_url: Some("https://launcher.freshtime.pro/builds/creative/icon.png".into()),
            banner_url: Some("https://launcher.freshtime.pro/builds/creative/banner.png".into()),
            created_at: "2026-03-10T10:00:00Z".into(),
            updated_at: now,
            mods: vec![],
            resource_packs: vec!["worldedit".into()],
            shader_packs: vec!["bsl-shaders".into()],
            download_count: 4567,
        },
    ]
}

fn seed_java_versions() -> Vec<JavaVersion> {
    vec![
        JavaVersion {
            version: "21.0.5".into(),
            platform: "windows".into(),
            architecture: "x86_64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_windows_hotspot_21.0.5_11.zip".into(),
            file_size: 185_000_000,
            checksum: "sha256:a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b".into(),
        },
        JavaVersion {
            version: "21.0.5".into(),
            platform: "windows".into(),
            architecture: "aarch64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_windows_hotspot_21.0.5_11.zip".into(),
            file_size: 180_000_000,
            checksum: "sha256:b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c".into(),
        },
        JavaVersion {
            version: "21.0.5".into(),
            platform: "macos".into(),
            architecture: "x86_64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_mac_hotspot_21.0.5_11.tar.gz".into(),
            file_size: 190_000_000,
            checksum: "sha256:c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3".into(),
        },
        JavaVersion {
            version: "21.0.5".into(),
            platform: "macos".into(),
            architecture: "aarch64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.5_11.tar.gz".into(),
            file_size: 185_000_000,
            checksum: "sha256:d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4".into(),
        },
        JavaVersion {
            version: "21.0.5".into(),
            platform: "linux".into(),
            architecture: "x86_64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_x64_linux_hotspot_21.0.5_11.tar.gz".into(),
            file_size: 195_000_000,
            checksum: "sha256:e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5".into(),
        },
        JavaVersion {
            version: "21.0.5".into(),
            platform: "linux".into(),
            architecture: "aarch64".into(),
            download_url: "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.5+11/OpenJDK21U-jdk_aarch64_linux_hotspot_21.0.5_11.tar.gz".into(),
            file_size: 190_000_000,
            checksum: "sha256:f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6".into(),
        },
        JavaVersion {
            version: "17.0.12".into(),
            platform: "windows".into(),
            architecture: "x86_64".into(),
            download_url: "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_x64_windows_hotspot_17.0.12_7.zip".into(),
            file_size: 175_000_000,
            checksum: "sha256:17a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a".into(),
        },
        JavaVersion {
            version: "17.0.12".into(),
            platform: "macos".into(),
            architecture: "aarch64".into(),
            download_url: "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_aarch64_mac_hotspot_17.0.12_7.tar.gz".into(),
            file_size: 180_000_000,
            checksum: "sha256:17b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2".into(),
        },
        JavaVersion {
            version: "17.0.12".into(),
            platform: "linux".into(),
            architecture: "x86_64".into(),
            download_url: "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.12+7/OpenJDK17U-jdk_x64_linux_hotspot_17.0.12_7.tar.gz".into(),
            file_size: 185_000_000,
            checksum: "sha256:17c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3".into(),
        },
    ]
}

/// Build a HashMap of human-readable IDs -> JavaVersion entries for fast lookup.
fn build_java_files_map(java_versions: &[JavaVersion]) -> HashMap<String, JavaVersion> {
    let mut map = HashMap::new();
    for (i, jv) in java_versions.iter().enumerate() {
        // Generate IDs like: "jdk-21.0.5-macos-aarch64", "jdk-17.0.12-windows-x86_64"
        let id = format!("jdk-{}-{}-{}", jv.version, jv.platform, jv.architecture);
        map.insert(id, jv.clone());

        // Also add short ID without patch version: "jdk-21-macos-aarch64"
        let short_version: String = jv.version.split('.').take(1).collect();
        let short_id = format!("jdk-{}-{}-{}", short_version, jv.platform, jv.architecture);
        map.entry(short_id).or_insert_with(|| jv.clone());

        // Add index-based IDs for simpler access: "0", "1", "2", etc.
        let index_id = format!("{}", i);
        map.entry(index_id).or_insert_with(|| jv.clone());
    }
    map
}

/// Simple non-cryptographic hash for demo purposes.
fn simple_hash(input: &str) -> String {
    use sha2::Digest;
    let mut hasher = sha2::Sha256::new();
    hasher.update(input.as_bytes());
    hasher.update(b"freshlauncher-salt-2026");
    hex::encode(hasher.finalize())
}

// =============================================================
//  Main
// =============================================================

#[tokio::main]
async fn main() {
    // Initialize tracing
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "info,freshlauncher_backend=debug".into()),
        )
        .init();

    // Initialize the Minecraft BackendApi for Mojang metadata & content operations
    let launcher_dir = dirs_or_default("FRESHLAUNCHER_HOME", ".freshlauncher");
    let minecraft_dir = dirs_or_default("MINECRAFT_HOME", ".minecraft");
    let azure_client_id = std::env::var("AZURE_CLIENT_ID")
        .unwrap_or_else(|_| "00000000-0000-0000-0000-000000000000".into());

    info!("Initializing BackendApi...");
    let backend = freshlauncher_backend::api::BackendApi::new(
        launcher_dir.clone(),
        minecraft_dir.clone(),
        azure_client_id,
    ).await;
    info!("BackendApi ready");

    // Seed Java versions and build the lookup map
    let java_versions = seed_java_versions();
    let java_files_map = build_java_files_map(&java_versions);

    // Build app state with seed data
    let state = Arc::new(AppState {
        backend,
        news: seed_news(),
        mods: seed_mods(),
        builds: seed_builds(),
        users: Mutex::new(vec![]),
        launcher_version: LauncherVersion {
            version: "2.0.0".into(),
            download_url: "https://launcher-api.freshtime.pro/downloads/FreshLauncher-2.0.0.jar".into(),
            sha256: "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855".into(),
            size: 25_000_000,
            changelog: "Complete rewrite in Rust, New modern UI with glassmorphism, Full Fabric/Forge/NeoForge/Quilt support, Instance manager, Auto-update system, Modrinth integration".into(),
            mandatory: false,
        },
        launcher_files: vec![
            LauncherFile {
                path: "FreshLauncher.jar".into(),
                url: "https://launcher-api.freshtime.pro/downloads/FreshLauncher-2.0.0.jar".into(),
                sha256: "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855".into(),
                size: 25_000_000,
            },
            LauncherFile {
                path: "FreshLauncher.exe".into(),
                url: "https://launcher-api.freshtime.pro/downloads/FreshLauncher-2.0.0.exe".into(),
                sha256: "f4c0d54299fc2c149afbf4c8996fb92427ae41e4649b934ca495991b7852b856".into(),
                size: 30_000_000,
            },
        ],
        java_versions,
        java_files_map,
        server_status: ServerStatus {
            online: true,
            players: 142,
            max_players: 500,
            tps: 19.8,
            version: "1.21".into(),
            motd: "FreshLauncher Survival Server".into(),
        },
    });

    // Build router
    let app = Router::new()
        // Health
        .route("/health", get(health))
        // News
        .route("/v1/news", get(get_news))
        // Mods
        .route("/v1/mods", get(get_mods))
        .route("/v1/mods/updates", get(get_mod_updates))
        // Builds
        .route("/v1/builds", get(list_builds))
        .route("/v1/builds/{id}", get(get_build))
        .route("/v1/builds/{id}/download", get(download_build))
        // Servers
        .route("/v1/servers", get(get_servers))
        // Auth
        .route("/v1/auth/login", post(login))
        .route("/v1/auth/register", post(register))
        .route("/v1/auth/refresh", post(refresh_token))
        // Profile
        .route("/v1/profile", get(get_profile))
        // Launcher
        .route("/v1/launcher/version", get(get_launcher_version))
        .route("/v1/launcher/files", get(get_launcher_files))
        // Java
        .route("/v1/java", get(get_java_versions))
        .route("/v1/java/files/{id}", get(download_java_file))
        // CORS — permissive for desktop app and browser testing
        .layer(CorsLayer::permissive())
        .with_state(state);

    // Determine bind address
    let host = std::env::var("FRESHLAUNCHER_HOST").unwrap_or_else(|_| "0.0.0.0".into());
    let port = std::env::var("FRESHLAUNCHER_PORT")
        .ok()
        .and_then(|p| p.parse::<u16>().ok())
        .unwrap_or(8080);

    let addr = format!("{}:{}", host, port);
    info!("Starting FreshLauncher API server on http://{}", addr);

    let listener = tokio::net::TcpListener::bind(&addr).await
        .expect("Failed to bind to address");

    info!("Server listening. Press Ctrl+C to stop.");
    axum::serve(listener, app).await
        .expect("Server failed");
}

/// Get a path from env var or default to ~/{default_sub}.
fn dirs_or_default(env_key: &str, default_sub: &str) -> PathBuf {
    std::env::var(env_key)
        .map(PathBuf::from)
        .unwrap_or_else(|_| {
            let home = std::env::var("HOME")
                .or_else(|_| std::env::var("USERPROFILE"))
                .unwrap_or_else(|_| ".".into());
            PathBuf::from(home).join(default_sub)
        })
}
