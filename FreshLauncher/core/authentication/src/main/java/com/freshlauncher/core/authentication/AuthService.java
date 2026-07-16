/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Authentication module. Реализует полный OAuth 2.0 chain:
 * 1. Azure AD → OAuth 2.0 Device Authorization Grant
 * 2. Xbox Live → XBL 3.0 token
 * 3. XSTS → XSTS token
 * 4. Minecraft Services → Minecraft access token (JWT, ~24h)
 * 5. Проверка entitlements (владение игрой)
 * 6. Получение профиля (UUID, ник, скин, плащ)
 *
 * Поддерживается: Microsoft OAuth, Offline, Fresh Account.
 * Токены кэшируются, refresh используется для продления сессии.
 */

package com.freshlauncher.core.authentication;

import com.freshlauncher.infrastructure.logging.LauncherLogger;
import com.freshlauncher.infrastructure.network.ApiClient;
import com.freshlauncher.infrastructure.network.ApiException;
import com.freshlauncher.infrastructure.utils.Constants;
import com.freshlauncher.infrastructure.utils.JsonUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Сервис аутентификации. Поддерживает Microsoft OAuth (device code),
 * Offline-режим и Fresh Account через REST API.
 * <p>
 * Microsoft OAuth chain (согласно спецификации Microsoft/Xbox/Minecraft):
 * <pre>
 *   Azure AD token ──→ Xbox Live token ──→ XSTS token ──→ Minecraft token
 * </pre>
 * После получения Minecraft token проверяется владение игрой (entitlements)
 * и загружается профиль (UUID, ник, скин/плащ).
 */
public class AuthService {

    private static final Logger log = LauncherLogger.create(AuthService.class);

    private final ApiClient apiClient;
    private Account currentAccount;

    // --- Microsoft OAuth endpoints ---
    private static final String AZURE_DEVICE_CODE_URL =
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
    private static final String AZURE_TOKEN_URL =
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
    private static final String XBOX_AUTH_URL =
            "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_AUTH_URL =
            "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MINECRAFT_AUTH_URL =
            "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MINECRAFT_ENTITLEMENTS_URL =
            "https://api.minecraftservices.com/entitlements/mcstore";
    private static final String MINECRAFT_PROFILE_URL =
            "https://api.minecraftservices.com/minecraft/profile";

    // Замените на ваш Azure Application (client) ID
    public static final String AZURE_CLIENT_ID = "00000000-0000-0000-0000-000000000000";
    private static final String AZURE_SCOPE = "XboxLive.signin offline_access";
    private static final String AZURE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code";
    private static final long TOKEN_REFRESH_MARGIN_SEC = 300; // обновляем за 5 минут до истечения

    // ================================================================
    //  Типы аккаунтов
    // ================================================================

    public enum AccountType {
        @SerializedName("microsoft") MICROSOFT,
        @SerializedName("offline")   OFFLINE,
        @SerializedName("fresh")     FRESH
    }

    // ================================================================
    //  Account — модель аккаунта
    // ================================================================

    public static class Account {
        private final AccountType type;
        private final String username;
        private final String uuid;
        private String accessToken;
        private String refreshToken;
        private Instant tokenExpiresAt;
        private String xuid;          // Xbox User ID
        private String skinUrl;
        private String capeUrl;
        private boolean ownsGame;     // проверено entitlement
        private final long createdAt;
        private long lastLoginAt;
        private int launchCount;

        public Account(@NotNull AccountType type, @NotNull String username, @NotNull String uuid) {
            this.type = type;
            this.username = username;
            this.uuid = uuid;
            this.createdAt = System.currentTimeMillis();
            this.lastLoginAt = System.currentTimeMillis();
        }

        public @NotNull AccountType getType()             { return type; }
        public @NotNull String     getUsername()          { return username; }
        public @NotNull String     getUuid()              { return uuid; }
        public @Nullable String    getAccessToken()       { return accessToken; }
        public @Nullable String    getRefreshToken()      { return refreshToken; }
        public @Nullable Instant   getTokenExpiresAt()    { return tokenExpiresAt; }
        public @Nullable String    getXuid()              { return xuid; }
        public @Nullable String    getSkinUrl()           { return skinUrl; }
        public @Nullable String    getCapeUrl()           { return capeUrl; }
        public boolean             getOwnsGame()          { return ownsGame; }
        public long                getCreatedAt()         { return createdAt; }
        public long                getLastLoginAt()       { return lastLoginAt; }
        public int                 getLaunchCount()       { return launchCount; }

        public void setAccessToken(@Nullable String t)    { this.accessToken = t; }
        public void setRefreshToken(@Nullable String t)   { this.refreshToken = t; }
        public void setTokenExpiresAt(@Nullable Instant t){ this.tokenExpiresAt = t; }
        public void setXuid(@Nullable String xuid)        { this.xuid = xuid; }
        public void setSkinUrl(@Nullable String url)      { this.skinUrl = url; }
        public void setCapeUrl(@Nullable String url)      { this.capeUrl = url; }
        public void setOwnsGame(boolean owns)             { this.ownsGame = owns; }
        public void updateLastLogin()                     { this.lastLoginAt = System.currentTimeMillis(); }
        public void incrementLaunchCount()                { this.launchCount++; }

        /** Токен жив и ещё не истёк (с запасом). */
        public boolean hasValidToken() {
            return accessToken != null && !accessToken.isEmpty()
                    && (tokenExpiresAt == null
                    || Instant.now().isBefore(tokenExpiresAt.minusSeconds(TOKEN_REFRESH_MARGIN_SEC)));
        }

        public boolean canRefresh() {
            return refreshToken != null && !refreshToken.isEmpty();
        }
    }

    // ================================================================
    //  AuthResult
    // ================================================================

    public static class AuthResult {
        private final boolean  success;
        private final @Nullable Account account;
        private final @Nullable String   errorMessage;

        private AuthResult(boolean success, @Nullable Account a, @Nullable String msg) {
            this.success = success; this.account = a; this.errorMessage = msg;
        }
        public static AuthResult success(@NotNull Account a) { return new AuthResult(true, a, null); }
        public static AuthResult failed(@NotNull String msg) { return new AuthResult(false, null, msg); }
        public boolean isSuccess()        { return success; }
        public @Nullable Account getAccount()      { return account; }
        public @Nullable String   getErrorMessage() { return errorMessage; }
    }

    // ================================================================
    //  DeviceCodeResponse — ответ Azure на device code запрос
    // ================================================================

    public static class DeviceCodeResponse {
        private final String deviceCode;
        private final String userCode;
        private final String verificationUri;
        private final int    expiresIn;
        private final int    interval;

        public DeviceCodeResponse(@NotNull String dc, @NotNull String uc,
                                  @NotNull String uri, int exp, int interval) {
            this.deviceCode = dc; this.userCode = uc;
            this.verificationUri = uri; this.expiresIn = exp; this.interval = interval;
        }
        public @NotNull String getDeviceCode()       { return deviceCode; }
        public @NotNull String getUserCode()         { return userCode; }
        public @NotNull String getVerificationUri()  { return verificationUri; }
        public int  getExpiresIn()  { return expiresIn; }
        public int  getInterval()   { return interval; }
    }

    // ================================================================
    //  Конструктор
    // ================================================================

    public AuthService(@NotNull ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // ================================================================
    //  1. Device Code Flow — шаг 1: получить device code
    // ================================================================

    /**
     * Запрашивает Device Code у Azure AD.
     * Пользователю нужно открыть {@code verificationUri} и ввести {@code userCode}.
     */
    public @NotNull DeviceCodeResponse requestDeviceCode() throws AuthException {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("client_id", AZURE_CLIENT_ID);
            body.addProperty("scope", AZURE_SCOPE);

            String raw = apiClient.post(AZURE_DEVICE_CODE_URL, body);
            JsonObject json = JsonUtils.parseObject(raw);

            return new DeviceCodeResponse(
                    json.get("device_code").getAsString(),
                    json.get("user_code").getAsString(),
                    json.get("verification_uri").getAsString(),
                    json.get("expires_in").getAsInt(),
                    json.get("interval").getAsInt()
            );
        } catch (ApiException e) {
            throw new AuthException("Failed to get device code", e);
        }
    }

    /**
     * Device Code Flow — шаг 2: опрашиваем Azure пока пользователь не подтвердит.
     * Вызывается в цикле с интервалом {@code interval} секунд.
     *
     * @param deviceCode полученный на шаге 1
     * @return pair (accessToken, refreshToken), или null если ещё не подтверждено
     */
    public @Nullable DeviceTokenPair pollForToken(@NotNull String deviceCode) throws AuthException {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("grant_type", AZURE_GRANT_TYPE);
            body.addProperty("client_id", AZURE_CLIENT_ID);
            body.addProperty("device_code", deviceCode);

            String raw = apiClient.post(AZURE_TOKEN_URL, body);
            JsonObject json = JsonUtils.parseObject(raw);

            // Если есть error — проверяем это authorization_pending
            if (json.has("error")) {
                String error = json.get("error").getAsString();
                if ("authorization_pending".equals(error)) return null;
                if ("expired_token".equals(error))
                    throw new AuthException("Device code expired");
                throw new AuthException("Azure error: " + error);
            }

            String accessToken  = json.get("access_token").getAsString();
            String refreshToken = json.has("refresh_token") ? json.get("refresh_token").getAsString() : null;
            int    expiresIn    = json.has("expires_in") ? json.get("expires_in").getAsInt() : 3600;

            return new DeviceTokenPair(accessToken, refreshToken,
                    Instant.now().plusSeconds(expiresIn));

        } catch (ApiException e) {
            throw new AuthException("Token poll failed", e);
        }
    }

    /**
     * Device Code Flow — полный цикл: опрос с ожиданием.
     */
    public @NotNull AuthResult loginMicrosoftDeviceCode(@NotNull DeviceCodeResponse dc,
                                                        @NotNull java.util.function.Consumer<String> statusCallback) {
        try {
            DeviceTokenPair azureTokens = null;
            int pollInterval = Math.max(dc.getInterval(), 2);
            long deadline = System.currentTimeMillis() + dc.getExpiresIn() * 1000L;

            while (System.currentTimeMillis() < deadline && azureTokens == null) {
                azureTokens = pollForToken(dc.getDeviceCode());
                if (azureTokens == null) {
                    Thread.sleep(pollInterval * 1000L);
                }
            }
            if (azureTokens == null)
                return AuthResult.failed("Device code expired");

            return completeMicrosoftLogin(azureTokens, statusCallback);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AuthResult.failed("Login interrupted");
        } catch (AuthException e) {
            return AuthResult.failed(e.getMessage());
        }
    }

    /**
     * Вход по готовому Microsoft access token (альтернатива device code).
     */
    public @NotNull AuthResult loginWithMicrosoftToken(@NotNull String accessToken,
                                                       @Nullable String refreshToken) {
        return completeMicrosoftLogin(
                new DeviceTokenPair(accessToken, refreshToken, Instant.now().plusSeconds(3600)),
                s -> {});
    }

    // ================================================================
    //  Внутренний: полный Microsoft → Xbox → XSTS → Minecraft chain
    // ================================================================

    private @NotNull AuthResult completeMicrosoftLogin(
            @NotNull DeviceTokenPair azureTokens,
            @NotNull java.util.function.Consumer<String> status) {

        try {
            // --- Шаг 2: Xbox Live ---
            status.accept("Authenticating with Xbox Live...");
            JsonObject xboxReq = new JsonObject();
            JsonObject props = new JsonObject();
            props.addProperty("AuthMethod", "RPS");
            props.addProperty("SiteName", "user.auth.xboxlive.com");
            props.addProperty("RpsTicket", "d=" + azureTokens.accessToken);
            xboxReq.add("Properties", props);
            xboxReq.addProperty("RelyingParty", "http://auth.xboxlive.com");
            xboxReq.addProperty("TokenType", "JWT");

            JsonObject xboxRes = JsonUtils.parseObject(
                    apiClient.post(XBOX_AUTH_URL, xboxReq));
            String xboxToken   = xboxRes.get("Token").getAsString();
            String userHash    = xboxRes.get("DisplayClaims").getAsJsonObject()
                    .get("xui").getAsJsonArray().get(0).getAsJsonObject()
                    .get("uhs").getAsString();

            // --- Шаг 3: XSTS ---
            status.accept("Verifying with Xbox Secure Token Service...");
            JsonObject xstsReq = new JsonObject();
            JsonObject xstsProps = new JsonObject();
            JsonArray userTokens = new JsonArray();
            userTokens.add(xboxToken);
            xstsProps.add("UserTokens", userTokens);
            xstsProps.addProperty("SandboxId", "RETAIL");
            xstsReq.add("Properties", xstsProps);
            xstsReq.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
            xstsReq.addProperty("TokenType", "JWT");

            String xstsRaw = apiClient.post(XSTS_AUTH_URL, xstsReq);
            JsonObject xstsRes = JsonUtils.parseObject(xstsRaw);

            // Проверяем, не указано ли что пользователь не имеет Xbox Live
            if (xstsRes.has("XErr")) {
                String xerr = xstsRes.get("XErr").getAsString();
                return AuthResult.failed(switch (xerr) {
                    case "2148916233" -> "No Xbox Live account. Create one at xbox.com";
                    case "2148916235" -> "Xbox Live is banned or restricted in your region";
                    case "2148916236" -> "Adult verification required (parental controls)";
                    case "2148916237" -> "Xbox Live account is under 18 and needs parental consent";
                    default           -> "Xbox Live error: " + xerr;
                });
            }

            String xstsToken = xstsRes.get("Token").getAsString();

            // --- Шаг 4: Minecraft Services ---
            status.accept("Logging into Minecraft Services...");
            JsonObject mcReq = new JsonObject();
            mcReq.addProperty("identityToken", "XBL3.0 x=" + userHash + ";" + xstsToken);

            String mcRaw = apiClient.post(MINECRAFT_AUTH_URL, mcReq);
            JsonObject mcRes = JsonUtils.parseObject(mcRaw);
            String mcAccessToken = mcRes.get("access_token").getAsString();
            int    mcExpiresIn   = mcRes.has("expires_in") ? mcRes.get("expires_in").getAsInt() : 86400;
            String mcTokenType   = mcRes.has("token_type") ? mcRes.get("token_type").getAsString() : "Bearer";

            apiClient.setAccessToken(mcAccessToken);

            // --- Шаг 5: Проверка владения игрой (entitlements) ---
            status.accept("Checking game ownership...");
            boolean ownsGame = false;
            try {
                String entRaw = apiClient.get(MINECRAFT_ENTITLEMENTS_URL);
                JsonObject entRes = JsonUtils.parseObject(entRaw);
                if (entRes.has("items") && entRes.get("items").getAsJsonArray().size() > 0) {
                    ownsGame = true;
                }
            } catch (ApiException e) {
                log.warn("Entitlements check failed (non-fatal): {}", e.getMessage());
            }

            // --- Шаг 6: Профиль ---
            status.accept("Fetching profile...");
            String profileRaw = apiClient.get(MINECRAFT_PROFILE_URL);
            JsonObject profile = JsonUtils.parseObject(profileRaw);

            String username = profile.get("name").getAsString();
            String uuid     = profile.get("id").getAsString();

            String skinUrl = null;
            String capeUrl = null;
            String xuid    = null;

            if (profile.has("skins") && profile.get("skins").getAsJsonArray().size() > 0) {
                var skinObj = profile.get("skins").getAsJsonArray().get(0).getAsJsonObject();
                skinUrl = skinObj.get("url").getAsString();
                if (skinObj.has("state")) log.debug("Skin state: {}", skinObj.get("state").getAsString());
            }
            if (profile.has("capes") && profile.get("capes").getAsJsonArray().size() > 0) {
                capeUrl = profile.get("capes").getAsJsonArray().get(0).getAsJsonObject()
                        .get("url").getAsString();
            }

            Account account = new Account(AccountType.MICROSOFT, username, uuid);
            account.setAccessToken(mcAccessToken);
            account.setRefreshToken(azureTokens.refreshToken);
            account.setTokenExpiresAt(Instant.now().plusSeconds(mcExpiresIn));
            account.setXuid(xuid);
            account.setSkinUrl(skinUrl);
            account.setCapeUrl(capeUrl);
            account.setOwnsGame(ownsGame);

            currentAccount = account;
            log.info("Microsoft auth OK: {} (ownsGame={})", username, ownsGame);
            status.accept("Welcome, " + username + "!");
            return AuthResult.success(account);

        } catch (ApiException e) {
            log.error("Microsoft login failed: {}", e.getMessage());
            return AuthResult.failed("Microsoft login failed: " + e.getMessage());
        }
    }

    // ================================================================
    //  Refresh токена
    // ================================================================

    /**
     * Обновляет Minecraft access token через refresh token.
     * Сначала обновляется Azure token, затем перепроходится цепочка Xbox→Minecraft.
     */
    public @NotNull AuthResult refreshToken() {
        if (currentAccount == null)
            return AuthResult.failed("No active account");
        if (!currentAccount.canRefresh())
            return AuthResult.failed("No refresh token available");

        if (currentAccount.getType() == AccountType.MICROSOFT) {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("client_id", AZURE_CLIENT_ID);
                body.addProperty("refresh_token", currentAccount.getRefreshToken());
                body.addProperty("grant_type", "refresh_token");
                body.addProperty("scope", AZURE_SCOPE);

                String raw = apiClient.post(AZURE_TOKEN_URL, body);
                JsonObject json = JsonUtils.parseObject(raw);

                String newAzureToken  = json.get("access_token").getAsString();
                String newRefreshToken = json.has("refresh_token")
                        ? json.get("refresh_token").getAsString()
                        : currentAccount.getRefreshToken();

                // Перепроходим цепочку с новым Azure токеном
                return loginWithMicrosoftToken(newAzureToken, newRefreshToken);

            } catch (ApiException e) {
                log.error("Token refresh failed: {}", e.getMessage());
                return AuthResult.failed("Token refresh failed: " + e.getMessage());
            }
        }

        if (currentAccount.getType() == AccountType.FRESH) {
            try {
                JsonObject req = new JsonObject();
                req.addProperty("refreshToken", currentAccount.getRefreshToken());
                String raw = apiClient.post(Constants.API_AUTH_ENDPOINT + "/refresh", req);
                JsonObject json = JsonUtils.parseObject(raw);
                if (json.get("success").getAsBoolean()) {
                    currentAccount.setAccessToken(
                            json.getAsJsonObject("data").get("token").getAsString());
                    return AuthResult.success(currentAccount);
                }
                return AuthResult.failed("Token refresh failed");
            } catch (ApiException e) {
                return AuthResult.failed("Token refresh failed: " + e.getMessage());
            }
        }

        return AuthResult.failed("Account type does not support token refresh");
    }

    // ================================================================
    //  Offline login
    // ================================================================

    public @NotNull AuthResult loginOffline(@NotNull String username) {
        if (username == null || username.trim().isEmpty())
            return AuthResult.failed("Username cannot be empty");

        UUID offlineUuid = UUID.nameUUIDFromBytes(
                ("OfflinePlayer:" + username).getBytes());
        String uuid = offlineUuid.toString().replace("-", "");

        Account account = new Account(AccountType.OFFLINE, username.trim(), uuid);
        currentAccount = account;
        log.info("Offline account: {}", username);
        return AuthResult.success(account);
    }

    // ================================================================
    //  Fresh Account (REST API)
    // ================================================================

    public @NotNull AuthResult loginWithFreshAccount(@NotNull String email, @NotNull String password) {
        try {
            JsonObject req = new JsonObject();
            req.addProperty("email", email);
            req.addProperty("password", password);

            String raw = apiClient.post(Constants.API_LOGIN_ENDPOINT, req);
            JsonObject json = JsonUtils.parseObject(raw);

            if (!json.get("success").getAsBoolean()) {
                return AuthResult.failed(json.has("message")
                        ? json.get("message").getAsString() : "Login failed");
            }

            JsonObject data = json.getAsJsonObject("data");
            Account account = new Account(AccountType.FRESH,
                    data.get("username").getAsString(),
                    data.get("uuid").getAsString());
            account.setAccessToken(data.get("token").getAsString());
            if (data.has("refreshToken"))
                account.setRefreshToken(data.get("refreshToken").getAsString());

            currentAccount = account;
            return AuthResult.success(account);

        } catch (ApiException e) {
            return AuthResult.failed("Login failed: " + e.getMessage());
        }
    }

    public @NotNull AuthResult register(@NotNull String email, @NotNull String password,
                                        @NotNull String username) {
        try {
            JsonObject req = new JsonObject();
            req.addProperty("email", email);
            req.addProperty("password", password);
            req.addProperty("username", username);

            String raw = apiClient.post(Constants.API_REGISTER_ENDPOINT, req);
            JsonObject json = JsonUtils.parseObject(raw);

            if (!json.get("success").getAsBoolean()) {
                return AuthResult.failed(json.has("message")
                        ? json.get("message").getAsString() : "Registration failed");
            }
            return loginWithFreshAccount(email, password);

        } catch (ApiException e) {
            return AuthResult.failed("Registration failed: " + e.getMessage());
        }
    }

    // ================================================================
    //  Session management
    // ================================================================

    public void logout() {
        if (currentAccount != null) {
            log.info("Logout: {}", currentAccount.getUsername());
            currentAccount = null;
        }
    }

    public @Nullable Account getCurrentAccount() { return currentAccount; }
    public boolean isAuthenticated() { return currentAccount != null; }

    public void restoreSession(@NotNull Account saved) {
        this.currentAccount = saved;
        apiClient.setAccessToken(saved.getAccessToken());
        log.info("Session restored: {}", saved.getUsername());
    }

    // ================================================================
    //  Вспомогательные классы
    // ================================================================

    /** Пара Azure (accessToken, refreshToken). */
    public record DeviceTokenPair(
            @NotNull String accessToken,
            @Nullable String refreshToken,
            @NotNull Instant expiresAt
    ) {}

    /** Исключение аутентификации. */
    public static class AuthException extends Exception {
        public AuthException(String msg)                { super(msg); }
        public AuthException(String msg, Throwable cause){ super(msg, cause); }
    }
}
