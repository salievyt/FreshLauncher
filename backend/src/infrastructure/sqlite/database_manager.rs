//! SQLite-backed database manager.
//!
//! Stores game instances, accounts, installed mods, and launcher settings.
//! Tables are created automatically via migrations on first open.

use crate::domain::account::Account;
use crate::domain::instance::{GameInstance, InstalledMod};
use crate::error::{BackendError, BackendResult};
use rusqlite::{params, Connection};
use std::path::PathBuf;
use std::sync::Mutex;
use tracing::info;

/// Central database manager for all persistent data.
pub struct DatabaseManager {
    conn: Mutex<Connection>,
}

impl DatabaseManager {
    /// Open (or create) the SQLite database at `db_path` and run migrations.
    pub fn open(db_path: PathBuf) -> BackendResult<Self> {
        if let Some(parent) = db_path.parent() {
            std::fs::create_dir_all(parent)
                .map_err(|e| BackendError::Database(format!("Create db dir: {}", e)))?;
        }

        let conn = Connection::open(&db_path)
            .map_err(|e| BackendError::Database(format!("Open SQLite: {}", e)))?;

        // Enable foreign keys
        conn.execute_batch("PRAGMA foreign_keys = ON;")
            .map_err(|e| BackendError::Database(format!("Enable foreign keys: {}", e)))?;

        let db = Self { conn: Mutex::new(conn) };
        db.run_migrations()?;
        info!("SQLite database opened: {}", db_path.display());
        Ok(db)
    }

    // =============================================================
    //  Migrations
    // =============================================================

    fn run_migrations(&self) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute_batch(
            "
            CREATE TABLE IF NOT EXISTS instances (
                id               TEXT PRIMARY KEY,
                name             TEXT NOT NULL,
                minecraft_version TEXT NOT NULL,
                loader           TEXT NOT NULL DEFAULT 'vanilla',
                loader_version   TEXT,
                ram_mb           INTEGER NOT NULL DEFAULT 4096,
                window_width     INTEGER NOT NULL DEFAULT 854,
                window_height    INTEGER NOT NULL DEFAULT 480,
                fullscreen       INTEGER NOT NULL DEFAULT 0,
                java_path        TEXT,
                jvm_args         TEXT,
                server_address   TEXT,
                created_at       TEXT NOT NULL,
                last_played_at   TEXT NOT NULL,
                play_time_seconds INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS accounts (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                account_type    TEXT NOT NULL,
                username        TEXT NOT NULL,
                uuid            TEXT NOT NULL,
                access_token    TEXT,
                refresh_token   TEXT,
                expires_at      TEXT,
                xuid            TEXT,
                skin_url        TEXT,
                cape_url        TEXT,
                owns_game       INTEGER NOT NULL DEFAULT 0,
                created_at      TEXT NOT NULL,
                last_login      TEXT NOT NULL,
                launch_count    INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS installed_mods (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                instance_id     TEXT NOT NULL,
                project_id      TEXT NOT NULL,
                file_name       TEXT NOT NULL,
                file_path       TEXT NOT NULL,
                version_id      TEXT NOT NULL,
                version_number  TEXT NOT NULL,
                sha1            TEXT NOT NULL,
                enabled         INTEGER NOT NULL DEFAULT 1,
                installed_at    TEXT NOT NULL,
                FOREIGN KEY (instance_id) REFERENCES instances(id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS settings (
                key             TEXT PRIMARY KEY,
                value           TEXT NOT NULL
            );

            CREATE INDEX IF NOT EXISTS idx_mods_instance
                ON installed_mods(instance_id);
            ",
        )
        .map_err(|e| BackendError::Database(format!("Migration: {}", e)))?;
        Ok(())
    }

    // =============================================================
    //  Instance CRUD
    // =============================================================

    pub fn create_instance(&self, name: &str, mc_version: &str) -> BackendResult<GameInstance> {
        let inst = GameInstance::new(name.into(), mc_version.into());
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "INSERT INTO instances (id, name, minecraft_version, loader, created_at, last_played_at)
             VALUES (?1, ?2, ?3, 'vanilla', ?4, ?5)",
            params![inst.id, inst.name, inst.minecraft_version, inst.created_at, inst.last_played_at],
        )
        .map_err(|e| BackendError::Database(format!("Create instance: {}", e)))?;
        info!("Instance created: {} (MC {})", name, mc_version);
        Ok(inst)
    }

    pub fn get_instance(&self, id: &str) -> BackendResult<GameInstance> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn
            .prepare(
                "SELECT id, name, minecraft_version, loader, loader_version,
                        ram_mb, window_width, window_height, fullscreen,
                        java_path, jvm_args, server_address,
                        created_at, last_played_at, play_time_seconds
                 FROM instances WHERE id = ?1",
            )
            .map_err(|e| BackendError::Database(e.to_string()))?;

        let inst = stmt
            .query_row(params![id], |row| {
                Ok(GameInstance {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    minecraft_version: row.get(2)?,
                    loader: row.get(3)?,
                    loader_version: row.get(4)?,
                    ram_mb: row.get(5)?,
                    window_width: row.get(6)?,
                    window_height: row.get(7)?,
                    fullscreen: row.get::<_, i32>(8)? != 0,
                    java_path: row.get(9)?,
                    jvm_args: row.get(10)?,
                    server_address: row.get(11)?,
                    created_at: row.get(12)?,
                    last_played_at: row.get(13)?,
                    play_time_seconds: row.get(14)?,
                })
            })
            .map_err(|_| BackendError::InstanceNotFound(id.into()))?;
        Ok(inst)
    }

    pub fn list_instances(&self) -> BackendResult<Vec<GameInstance>> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn
            .prepare(
                "SELECT id, name, minecraft_version, loader, loader_version,
                        ram_mb, window_width, window_height, fullscreen,
                        java_path, jvm_args, server_address,
                        created_at, last_played_at, play_time_seconds
                 FROM instances ORDER BY last_played_at DESC",
            )
            .map_err(|e| BackendError::Database(e.to_string()))?;

        let instances = stmt
            .query_map([], |row| {
                Ok(GameInstance {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    minecraft_version: row.get(2)?,
                    loader: row.get(3)?,
                    loader_version: row.get(4)?,
                    ram_mb: row.get(5)?,
                    window_width: row.get(6)?,
                    window_height: row.get(7)?,
                    fullscreen: row.get::<_, i32>(8)? != 0,
                    java_path: row.get(9)?,
                    jvm_args: row.get(10)?,
                    server_address: row.get(11)?,
                    created_at: row.get(12)?,
                    last_played_at: row.get(13)?,
                    play_time_seconds: row.get(14)?,
                })
            })
            .map_err(|e| BackendError::Database(e.to_string()))?
            .filter_map(|r| r.ok())
            .collect();
        Ok(instances)
    }

    pub fn update_instance(&self, inst: &GameInstance) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "UPDATE instances SET name=?1, minecraft_version=?2, loader=?3, loader_version=?4,
             ram_mb=?5, window_width=?6, window_height=?7, fullscreen=?8,
             java_path=?9, jvm_args=?10, server_address=?11, last_played_at=?12,
             play_time_seconds=?13 WHERE id=?14",
            params![
                inst.name, inst.minecraft_version, inst.loader, inst.loader_version,
                inst.ram_mb, inst.window_width, inst.window_height, inst.fullscreen as i32,
                inst.java_path, inst.jvm_args, inst.server_address,
                inst.last_played_at, inst.play_time_seconds, inst.id
            ],
        )
        .map_err(|e| BackendError::Database(format!("Update instance: {}", e)))?;
        Ok(())
    }

    pub fn delete_instance(&self, id: &str) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute("DELETE FROM installed_mods WHERE instance_id = ?1", params![id])
            .ok();
        conn.execute("DELETE FROM instances WHERE id = ?1", params![id])
            .map_err(|e| BackendError::Database(format!("Delete instance: {}", e)))?;
        Ok(())
    }

    // =============================================================
    //  Accounts
    // =============================================================

    pub fn save_account(&self, account: &Account) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        let expires = account.expires_at.map(|e| e.to_rfc3339());
        conn.execute(
            "INSERT OR REPLACE INTO accounts
             (account_type, username, uuid, access_token, refresh_token, expires_at,
              xuid, skin_url, cape_url, owns_game, created_at, last_login, launch_count)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13)",
            params![
                serde_json::to_string(&account.account_type).unwrap_or_default(),
                account.username, account.uuid,
                account.access_token, account.refresh_token, expires,
                account.xuid, account.skin_url, account.cape_url,
                account.owns_game as i32,
                account.created_at.to_rfc3339(),
                account.last_login.to_rfc3339(),
                account.launch_count,
            ],
        )
        .map_err(|e| BackendError::Database(format!("Save account: {}", e)))?;
        Ok(())
    }

    // =============================================================
    //  Settings
    // =============================================================

    pub fn get_setting(&self, key: &str) -> BackendResult<Option<String>> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn
            .prepare("SELECT value FROM settings WHERE key = ?1")
            .map_err(|e| BackendError::Database(e.to_string()))?;
        let value = stmt.query_row(params![key], |row| row.get(0)).ok();
        Ok(value)
    }

    pub fn set_setting(&self, key: &str, value: &str) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "INSERT OR REPLACE INTO settings (key, value) VALUES (?1, ?2)",
            params![key, value],
        )
        .map_err(|e| BackendError::Database(format!("Set setting: {}", e)))?;
        Ok(())
    }

    // =============================================================
    //  Mods
    // =============================================================

    pub fn add_mod(
        &self,
        instance_id: &str,
        project_id: &str,
        file_name: &str,
        file_path: &str,
        version_id: &str,
        version_number: &str,
        sha1: &str,
    ) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        let now = chrono::Utc::now().to_rfc3339();
        conn.execute(
            "INSERT INTO installed_mods
             (instance_id, project_id, file_name, file_path, version_id, version_number, sha1, installed_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
            params![instance_id, project_id, file_name, file_path, version_id, version_number, sha1, now],
        )
        .map_err(|e| BackendError::Database(format!("Add mod: {}", e)))?;
        Ok(())
    }

    pub fn list_mods(&self, instance_id: &str) -> BackendResult<Vec<InstalledMod>> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn
            .prepare(
                "SELECT id, instance_id, project_id, file_name, file_path,
                        version_id, version_number, sha1, enabled, installed_at
                 FROM installed_mods WHERE instance_id = ?1 ORDER BY file_name",
            )
            .map_err(|e| BackendError::Database(e.to_string()))?;

        let mods = stmt
            .query_map(params![instance_id], |row| {
                Ok(InstalledMod {
                    id: row.get(0)?,
                    instance_id: row.get(1)?,
                    project_id: row.get(2)?,
                    file_name: row.get(3)?,
                    file_path: row.get(4)?,
                    version_id: row.get(5)?,
                    version_number: row.get(6)?,
                    sha1: row.get(7)?,
                    enabled: row.get::<_, i32>(8)? != 0,
                    installed_at: row.get(9)?,
                })
            })
            .map_err(|e| BackendError::Database(e.to_string()))?
            .filter_map(|r| r.ok())
            .collect();
        Ok(mods)
    }

    pub fn remove_mod(&self, mod_id: i64) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute("DELETE FROM installed_mods WHERE id = ?1", params![mod_id])
            .map_err(|e| BackendError::Database(format!("Remove mod: {}", e)))?;
        Ok(())
    }

    pub fn toggle_mod(&self, mod_id: i64, enabled: bool) -> BackendResult<()> {
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "UPDATE installed_mods SET enabled = ?1 WHERE id = ?2",
            params![enabled as i32, mod_id],
        )
        .map_err(|e| BackendError::Database(format!("Toggle mod: {}", e)))?;
        Ok(())
    }
}
