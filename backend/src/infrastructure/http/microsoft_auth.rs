//! Microsoft OAuth authentication client.
//!
//! Full chain: Azure AD Device Code → Xbox Live → XSTS → Minecraft Services → Profile.
//! Handles token refresh and entitlement checking.

use crate::domain::account::{
    Account, AzureTokenResponse, DeviceCodeResponse, MinecraftProfile,
};
use crate::error::{BackendError, BackendResult};
use std::time::{Duration, Instant};
use tracing::{info, warn};

/// Microsoft OAuth client implementing the full Xbox/Minecraft auth chain.
pub struct MicrosoftAuthClient {
    client: reqwest::Client,
    client_id: String,
}

const AZURE_DEVICE_CODE: &str =
    "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
const AZURE_TOKEN: &str =
    "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
const XBOX_AUTH: &str = "https://user.auth.xboxlive.com/user/authenticate";
const XSTS_AUTH: &str = "https://xsts.auth.xboxlive.com/xsts/authorize";
const MINECRAFT_AUTH: &str =
    "https://api.minecraftservices.com/authentication/login_with_xbox";
const MINECRAFT_ENTITLEMENTS: &str =
    "https://api.minecraftservices.com/entitlements/mcstore";
const MINECRAFT_PROFILE: &str =
    "https://api.minecraftservices.com/minecraft/profile";

impl MicrosoftAuthClient {
    pub fn new(client_id: String) -> Self {
        let client = reqwest::Client::builder()
            .user_agent("FreshLauncher/2.0")
            .timeout(Duration::from_secs(30))
            .build()
            .expect("Failed to create HTTP client");
        Self { client, client_id }
    }

    // =============================================================
    //  Step 1: Device Code
    // =============================================================

    pub async fn request_device_code(&self) -> BackendResult<DeviceCodeResponse> {
        let params = [
            ("client_id", self.client_id.as_str()),
            ("scope", "XboxLive.signin offline_access"),
        ];
        let resp = self
            .client
            .post(AZURE_DEVICE_CODE)
            .form(&params)
            .send()
            .await
            .map_err(|e| BackendError::OAuth(format!("Device code request failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(BackendError::OAuth(format!("Azure returned {}", resp.status())));
        }

        let dc: DeviceCodeResponse = resp
            .json()
            .await
            .map_err(|e| BackendError::OAuth(format!("Failed to parse device code: {}", e)))?;

        info!("Device code obtained: user_code={}", dc.user_code);
        Ok(dc)
    }

    // =============================================================
    //  Step 2: Poll for token
    // =============================================================

    pub async fn poll_for_token(
        &self,
        device_code: &str,
    ) -> BackendResult<Option<AzureTokenResponse>> {
        let params = [
            ("grant_type", "urn:ietf:params:oauth:grant-type:device_code"),
            ("client_id", self.client_id.as_str()),
            ("device_code", device_code),
        ];

        let resp = self.client.post(AZURE_TOKEN).form(&params).send().await?;
        let status = resp.status();
        let text = resp.text().await?;

        if status == 400 || status == 401 {
            if text.contains("authorization_pending") {
                return Ok(None);
            }
            if text.contains("expired_token") {
                return Err(BackendError::OAuth("Device code expired".into()));
            }
            return Err(BackendError::OAuth(format!("Azure error: {}", text)));
        }

        let token: AzureTokenResponse = serde_json::from_str(&text)?;
        Ok(Some(token))
    }

    // =============================================================
    //  Full device-code login chain
    // =============================================================

    pub async fn login_with_device_code(
        &self,
        device_code: &DeviceCodeResponse,
        on_status: impl Fn(&str),
    ) -> BackendResult<Account> {
        let deadline = Instant::now() + Duration::from_secs(device_code.expires_in);
        let interval = Duration::from_secs(device_code.interval.max(2));

        let mut azure_token: Option<AzureTokenResponse> = None;
        while Instant::now() < deadline {
            match self.poll_for_token(&device_code.device_code).await? {
                Some(token) => {
                    azure_token = Some(token);
                    break;
                }
                None => tokio::time::sleep(interval).await,
            }
        }

        let token =
            azure_token.ok_or_else(|| BackendError::OAuth("Device code expired".into()))?;
        let azure_access = token.access_token;
        let azure_refresh = token.refresh_token;

        on_status("Authenticating with Xbox Live...");
        let (xbox_token, user_hash) = self.authenticate_xbox(&azure_access).await?;

        on_status("Verifying with Xbox Secure Token Service...");
        let xsts_token = self.authenticate_xsts(&xbox_token).await?;

        on_status("Logging into Minecraft Services...");
        let (mc_token, expires_in) = self.authenticate_minecraft(&user_hash, &xsts_token).await?;

        on_status("Checking game ownership...");
        let owns_game = self.check_entitlements(&mc_token).await.unwrap_or(false);
        if !owns_game {
            warn!("Account may not own Minecraft (empty entitlements)");
        }

        on_status("Fetching profile...");
        let profile = self.get_profile(&mc_token).await?;

        let skin_url = profile.skins.as_ref().and_then(|s| s.first().map(|sk| sk.url.clone()));
        let cape_url = profile.capes.as_ref().and_then(|c| c.first().map(|ca| ca.url.clone()));

        let mut account = Account::new_microsoft(profile.name.clone(), profile.id.clone());
        account.access_token = Some(mc_token);
        account.refresh_token = azure_refresh;
        account.expires_at =
            Some(chrono::Utc::now() + chrono::Duration::seconds(expires_in as i64));
        account.skin_url = skin_url;
        account.cape_url = cape_url;
        account.owns_game = owns_game;

        on_status(&format!("Welcome, {}!", profile.name));
        info!("Microsoft auth OK: {} (owns_game={})", profile.name, owns_game);
        Ok(account)
    }

    // =============================================================
    //  Xbox / XSTS / Minecraft chain
    // =============================================================

    async fn authenticate_xbox(&self, access_token: &str) -> BackendResult<(String, String)> {
        let body = serde_json::json!({
            "Properties": {
                "AuthMethod": "RPS",
                "SiteName": "user.auth.xboxlive.com",
                "RpsTicket": format!("d={}", access_token)
            },
            "RelyingParty": "http://auth.xboxlive.com",
            "TokenType": "JWT"
        });
        let resp = self.client.post(XBOX_AUTH).json(&body).send().await?.json::<serde_json::Value>().await?;
        let token = resp["Token"].as_str().ok_or_else(|| BackendError::XboxLive("No Token".into()))?.to_string();
        let user_hash = resp["DisplayClaims"]["xui"][0]["uhs"].as_str().ok_or_else(|| BackendError::XboxLive("No uhs".into()))?.to_string();
        Ok((token, user_hash))
    }

    async fn authenticate_xsts(&self, xbox_token: &str) -> BackendResult<String> {
        let body = serde_json::json!({
            "Properties": {
                "SandboxId": "RETAIL",
                "UserTokens": [xbox_token]
            },
            "RelyingParty": "rp://api.minecraftservices.com/",
            "TokenType": "JWT"
        });
        let resp = self.client.post(XSTS_AUTH).json(&body).send().await?.json::<serde_json::Value>().await?;

        if let Some(xerr) = resp["XErr"].as_str() {
            return match xerr {
                "2148916233" => Err(BackendError::NoXboxAccount("No Xbox Live account".into())),
                "2148916235" => Err(BackendError::NoXboxAccount("Region banned".into())),
                "2148916236" => Err(BackendError::NoXboxAccount("Adult verification required".into())),
                "2148916237" => Err(BackendError::NoXboxAccount("Parental consent required".into())),
                _ => Err(BackendError::XboxLive(format!("XErr: {}", xerr))),
            };
        }
        Ok(resp["Token"].as_str().ok_or_else(|| BackendError::XboxLive("No XSTS token".into()))?.to_string())
    }

    async fn authenticate_minecraft(&self, user_hash: &str, xsts_token: &str) -> BackendResult<(String, u64)> {
        let body = serde_json::json!({
            "identityToken": format!("XBL3.0 x={};{}", user_hash, xsts_token)
        });
        let resp = self.client.post(MINECRAFT_AUTH).json(&body).send().await?.json::<serde_json::Value>().await?;
        let token = resp["access_token"].as_str().ok_or_else(|| BackendError::MinecraftServices("No access_token".into()))?.to_string();
        let expires_in = resp["expires_in"].as_u64().unwrap_or(86400);
        Ok((token, expires_in))
    }

    async fn check_entitlements(&self, mc_token: &str) -> Result<bool, BackendError> {
        let resp = self.client.get(MINECRAFT_ENTITLEMENTS).bearer_auth(mc_token).send().await?;
        if !resp.status().is_success() { return Ok(false); }
        let json: serde_json::Value = resp.json().await?;
        Ok(json["items"].as_array().map(|a| !a.is_empty()).unwrap_or(false))
    }

    async fn get_profile(&self, mc_token: &str) -> BackendResult<MinecraftProfile> {
        let resp = self.client.get(MINECRAFT_PROFILE).bearer_auth(mc_token).send().await?;
        if !resp.status().is_success() {
            return Err(BackendError::MinecraftServices(format!("Profile fetch returned {}", resp.status())));
        }
        Ok(resp.json().await?)
    }

    // =============================================================
    //  Token refresh
    // =============================================================

    pub async fn refresh_token(&self, account: &Account) -> BackendResult<Account> {
        let refresh = account.refresh_token.as_ref()
            .ok_or_else(|| BackendError::Auth("No refresh token".into()))?;

        let params = [
            ("client_id", self.client_id.as_str()),
            ("refresh_token", refresh),
            ("grant_type", "refresh_token"),
            ("scope", "XboxLive.signin offline_access"),
        ];
        let resp = self.client.post(AZURE_TOKEN).form(&params).send().await?;
        let token: AzureTokenResponse = resp.json().await?;

        let (xbox_token, user_hash) = self.authenticate_xbox(&token.access_token).await?;
        let xsts_token = self.authenticate_xsts(&xbox_token).await?;
        let (mc_token, expires_in) = self.authenticate_minecraft(&user_hash, &xsts_token).await?;
        let profile = self.get_profile(&mc_token).await?;

        let mut new_account = Account::new_microsoft(profile.name, profile.id);
        new_account.access_token = Some(mc_token);
        new_account.refresh_token = Some(token.access_token);
        new_account.expires_at = Some(chrono::Utc::now() + chrono::Duration::seconds(expires_in as i64));
        new_account.owns_game = account.owns_game;
        Ok(new_account)
    }

    // =============================================================
    //  Offline
    // =============================================================

    pub fn login_offline(&self, username: &str) -> BackendResult<Account> {
        if username.trim().is_empty() {
            return Err(BackendError::Auth("Username cannot be empty".into()));
        }
        Ok(Account::new_offline(username.trim().to_string()))
    }
}
