//! Account domain models — pure data with no infrastructure dependencies.
//!
//! Types: [`Account`], [`AccountType`], [`DeviceCodeResponse`],
//! [`AzureTokenResponse`], [`MinecraftProfile`], [`Skin`], [`Cape`].

use serde::{Deserialize, Serialize};

/// A saved Minecraft account (Microsoft, Offline, or Fresh).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Account {
    pub account_type: AccountType,
    pub username: String,
    pub uuid: String,
    pub access_token: Option<String>,
    pub refresh_token: Option<String>,
    pub expires_at: Option<chrono::DateTime<chrono::Utc>>,
    pub xuid: Option<String>,
    pub skin_url: Option<String>,
    pub cape_url: Option<String>,
    pub owns_game: bool,
    pub created_at: chrono::DateTime<chrono::Utc>,
    pub last_login: chrono::DateTime<chrono::Utc>,
    pub launch_count: u32,
}

/// Authentication method.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum AccountType {
    Microsoft,
    Offline,
    Fresh,
}

impl Account {
    /// Create a brand-new Microsoft account skeleton.
    pub fn new_microsoft(username: String, uuid: String) -> Self {
        let now = chrono::Utc::now();
        Self {
            account_type: AccountType::Microsoft,
            username,
            uuid,
            access_token: None,
            refresh_token: None,
            expires_at: None,
            xuid: None,
            skin_url: None,
            cape_url: None,
            owns_game: false,
            created_at: now,
            last_login: now,
            launch_count: 0,
        }
    }

    /// Create an offline (cracked) account with a UUID derived from the username.
    pub fn new_offline(username: String) -> Self {
        use sha1::Digest;
        let mut hasher = sha1::Sha1::new();
        hasher.update(b"OfflinePlayer:");
        hasher.update(username.as_bytes());
        let hash = hasher.finalize();
        let bytes = &hash[..16];
        let uuid_str = hex::encode(bytes);

        let now = chrono::Utc::now();
        Self {
            account_type: AccountType::Offline,
            username,
            uuid: uuid_str[..32].to_string(),
            access_token: None,
            refresh_token: None,
            expires_at: None,
            xuid: None,
            skin_url: None,
            cape_url: None,
            owns_game: false,
            created_at: now,
            last_login: now,
            launch_count: 0,
        }
    }

    /// Whether the stored token is expired (with a 5-minute grace window).
    pub fn is_token_expired(&self) -> bool {
        self.expires_at
            .map(|exp| chrono::Utc::now() >= exp - chrono::Duration::minutes(5))
            .unwrap_or(true)
    }

    /// Whether a valid (non-expired) token exists.
    pub fn has_valid_token(&self) -> bool {
        self.access_token.is_some() && !self.is_token_expired()
    }

    /// Whether a refresh token is available.
    pub fn can_refresh(&self) -> bool {
        self.refresh_token.is_some()
    }
}

// =============================================================
//  Azure AD / Microsoft OAuth types
// =============================================================

/// Azure AD device-code response (shown to the user in the UI).
#[derive(Debug, Clone, Deserialize)]
pub struct DeviceCodeResponse {
    pub device_code: String,
    pub user_code: String,
    pub verification_uri: String,
    pub expires_in: u64,
    pub interval: u64,
}

/// Token-poll response from Azure AD.
#[derive(Debug, Clone, Deserialize)]
pub struct AzureTokenResponse {
    pub access_token: String,
    pub refresh_token: Option<String>,
    #[serde(default)]
    pub expires_in: u64,
    pub error: Option<String>,
}

/// Minecraft profile returned by the Minecraft Services API.
#[derive(Debug, Clone, Deserialize)]
pub struct MinecraftProfile {
    pub id: String,
    pub name: String,
    pub skins: Option<Vec<Skin>>,
    pub capes: Option<Vec<Cape>>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Skin {
    pub url: String,
    pub state: String,
    pub variant: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Cape {
    pub url: String,
    pub state: String,
    pub alias: Option<String>,
}
