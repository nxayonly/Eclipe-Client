use crate::{
    db::{self, Account},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
use md5::Md5;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{path::PathBuf, time::Duration};
use tauri::{
    webview::NewWindowResponse, AppHandle, Manager, WebviewUrl, WebviewWindow,
    WebviewWindowBuilder, WindowEvent,
};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use url::Url;
use uuid::Uuid;

const AUTH: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0";
const API: &str = "https://api.minecraftservices.com";
const SCOPE: &str = "XboxLive.signin offline_access";
const LIVE_CLIENT_ID: &str = "00000000402b5328";
const LIVE_AUTH: &str = "https://login.live.com/oauth20_authorize.srf";
const LIVE_TOKEN: &str = "https://login.live.com/oauth20_token.srf";
const LIVE_REDIRECT: &str = "https://login.live.com/oauth20_desktop.srf";
const LIVE_SCOPE: &str = "service::user.auth.xboxlive.com::MBI_SSL";
const SERVICE: &str = "com.eclipe.arcanum";
const TICKET_MARGIN: u64 = 120;

#[derive(Clone, Serialize, Deserialize)]
struct Secrets {
    #[serde(default)]
    client_id: String,
    refresh: String,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    ticket: String,
    expires: u64,
    owned: u64,
    xuid: String,
}

pub fn custom_client_id() -> Result<String> {
    let id = std::env::var("ECLIPE_MICROSOFT_CLIENT_ID")
        .ok()
        .filter(|id| !id.trim().is_empty())
        .or_else(|| option_env!("ECLIPE_BUILD_MICROSOFT_CLIENT_ID").map(str::to_owned))
        .ok_or_else(|| anyhow!("No custom Microsoft application ID is configured."))?;
    parse_client_id(&id)
}
pub fn client_id() -> Result<String> {
    Ok(custom_client_id().unwrap_or_else(|_| LIVE_CLIENT_ID.to_owned()))
}
fn parse_client_id(input: &str) -> Result<String> {
    let id = Uuid::parse_str(input.trim()).context("Invalid Microsoft application ID.")?;
    if id.is_nil() {
        bail!("Invalid Microsoft application ID.");
    }
    Ok(id.to_string())
}
fn entry(id: &str) -> Result<keyring::Entry> {
    Ok(keyring::Entry::new(SERVICE, id)?)
}
fn save(id: &str, tokens: &Secrets) -> Result<()> {
    let credential = entry(id)?;
    let result = credential.set_secret(&serde_json::to_vec(tokens)?);
    match result {
        Err(keyring::Error::TooLong(_, _)) if !tokens.ticket.is_empty() => {
            // Keep the refresh token when the optional game ticket would exceed the blob limit.
            let mut saved = tokens.clone();
            saved.ticket.clear();
            saved.expires = 0;
            credential.set_secret(&serde_json::to_vec(&saved)?)
        }
        result => result,
    }
    .context("Could not save to Windows Credential Manager")
}
fn load(id: &str) -> Result<Secrets> {
    let credential = entry(id)?;
    let value = credential
        .get_secret()
        .context("Saved Microsoft sign-in is unavailable. Sign in again.")?;
    // Older versions stored JSON as a Windows UTF-16 password.
    serde_json::from_slice(&value)
        .or_else(|_| {
            let legacy = credential.get_password().unwrap_or_default();
            serde_json::from_str(&legacy)
        })
        .map_err(|_| anyhow!("Saved credentials are unreadable. Sign in again."))
}
pub fn forget(id: &str) -> Result<()> {
    match entry(id)?.delete_credential() {
        Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
        Err(error) => Err(error.into()),
    }
}
fn field<'a>(value: &'a Value, field: &str) -> Result<&'a str> {
    value[field]
        .as_str()
        .filter(|value| !value.is_empty())
        .ok_or_else(|| anyhow!("Authentication response is missing {field}"))
}

#[derive(Debug)]
struct ReauthenticationRequired;

impl std::fmt::Display for ReauthenticationRequired {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        formatter.write_str("Your saved Microsoft session has expired. Sign in again in Accounts.")
    }
}

impl std::error::Error for ReauthenticationRequired {}

async fn auth_result(result: reqwest::Response, step: &str) -> Result<Value> {
    let code = result.status();
    let payload: Value = result.json().await.unwrap_or(Value::Null);
    if !code.is_success() {
        if step == "Microsoft session refresh"
            && matches!(
                payload["error"].as_str(),
                Some("invalid_grant" | "interaction_required")
            )
        {
            return Err(ReauthenticationRequired.into());
        }
        let detail = match payload["XErr"].as_i64() {
            Some(2148916233) => " Create an Xbox profile and try again.",
            Some(2148916238) => " Check the Microsoft family and Xbox account settings.",
            _ if step == "Minecraft services" && matches!(code.as_u16(), 401 | 403) => {
                " Minecraft Services rejected online sign-in for this build."
            }
            _ if step == "Minecraft profile lookup" && code.as_u16() == 404 => {
                " Create your Java Edition player profile in the official Minecraft Launcher, then try again."
            }
            _ if step == "Microsoft token exchange" && code.as_u16() == 400 => {
                if let Some(desc) = payload["error_description"].as_str().filter(|s| !s.is_empty()) {
                    return Err(anyhow!("{step} returned HTTP {code}: {desc}"));
                }
                " Sign in again and check the client registration and redirect URI."
            }
            _ => "",
        };
        bail!("{step} returned HTTP {code}.{detail}");
    }
    Ok(payload)
}
fn callback(request: &str, expected_host: &str, expected_state: &str) -> Result<String> {
    let first = request.lines().next().unwrap_or_default();
    let Some(path) = first
        .strip_prefix("GET ")
        .and_then(|s| s.split_once(" HTTP/").map(|p| p.0))
    else {
        bail!("Invalid callback");
    };
    let host_match = request.lines().any(|line| {
        line.split_once(':').is_some_and(|(key, value)| {
            key.eq_ignore_ascii_case("host") && value.trim() == expected_host
        })
    });
    if !host_match || !path.starts_with("/?") {
        bail!("Invalid callback origin");
    }
    let url = url::Url::parse(&format!("http://{expected_host}{path}"))?;
    let query: std::collections::HashMap<_, _> = url.query_pairs().into_owned().collect();
    if query.get("state").map(String::as_str) != Some(expected_state) {
        bail!("Invalid callback state");
    }
    query
        .get("code")
        .filter(|v| !v.is_empty())
        .cloned()
        .ok_or_else(|| anyhow!("Microsoft sign-in was declined"))
}
fn microsoft_navigation(url: &Url, redirect: &Url) -> bool {
    if !url.username().is_empty() || url.password().is_some() {
        return false;
    }
    if redirect.scheme() == "http" && url.origin() == redirect.origin() {
        return url.path() == redirect.path();
    }
    url.scheme() == "https"
        && url.port().is_none()
        && matches!(
            url.host_str(),
            Some(
                "login.microsoftonline.com"
                    | "login.microsoft.com"
                    | "login.live.com"
                    | "account.live.com"
                    | "signup.live.com"
                    | "account.microsoft.com"
                    | "login.windows.net"
            )
        )
}

fn sign_in_window(
    app: &AppHandle,
    url: Url,
    redirect: Url,
    profile: PathBuf,
) -> Result<WebviewWindow> {
    let parent = app
        .get_webview_window("main")
        .context("The launcher window is unavailable")?;
    WebviewWindowBuilder::new(app, "microsoft-sign-in", WebviewUrl::External(url))
        .parent(&parent)?
        .title("Sign in with Microsoft")
        .inner_size(800.0, 650.0)
        .min_inner_size(360.0, 480.0)
        .center()
        .visible(false)
        .data_directory(profile)
        .devtools(false)
        .on_navigation(move |url| microsoft_navigation(url, &redirect))
        .on_new_window(|_, _| NewWindowResponse::Deny)
        .on_download(|_, _| false)
        .build()
        .context("Could not open the Microsoft sign-in window")
}

pub async fn sign_in(app: &AppHandle, state: &State) -> Result<Option<Account>> {
    let _guard = state
        .auth_lock
        .try_lock()
        .map_err(|_| anyhow!("A sign-in or account refresh is already open"))?;
    if let Ok(client) = custom_client_id() {
        return sign_in_azure(app, state, client).await;
    }
    sign_in_live(app, state).await
}

async fn sign_in_live(app: &AppHandle, state: &State) -> Result<Option<Account>> {
    let redirect = Url::parse(LIVE_REDIRECT)?;
    let mut url = Url::parse(LIVE_AUTH)?;
    url.query_pairs_mut().extend_pairs([
        ("client_id", LIVE_CLIENT_ID),
        ("response_type", "code"),
        ("redirect_uri", LIVE_REDIRECT),
        ("scope", LIVE_SCOPE),
        ("prompt", "select_account"),
    ]);
    let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel::<Result<String>>();
    let (closed, mut window_closed) = tokio::sync::watch::channel(false);
    let parent = app
        .get_webview_window("main")
        .context("The launcher window is unavailable")?;
    let redirect_nav = redirect.clone();
    let window = WebviewWindowBuilder::new(app, "microsoft-sign-in", WebviewUrl::External(url))
        .parent(&parent)?
        .title("Sign in with Microsoft")
        .inner_size(800.0, 650.0)
        .min_inner_size(360.0, 480.0)
        .center()
        .visible(false)
        .data_directory(state.root.join("microsoft-webview"))
        .devtools(false)
        .on_navigation(move |nav_url| {
            if nav_url.origin() == redirect_nav.origin() && nav_url.path() == redirect_nav.path() {
                let query: std::collections::HashMap<_, _> =
                    nav_url.query_pairs().into_owned().collect();
                if let Some(code) = query.get("code").filter(|v| !v.is_empty()) {
                    let _ = tx.send(Ok(code.clone()));
                } else {
                    let msg = query
                        .get("error_description")
                        .or_else(|| query.get("error"))
                        .filter(|v| !v.is_empty())
                        .cloned()
                        .unwrap_or_else(|| "Microsoft sign-in was declined".into());
                    let _ = tx.send(Err(anyhow!("{msg}")));
                }
                return false;
            }
            microsoft_navigation(nav_url, &redirect_nav)
        })
        .on_new_window(|_, _| NewWindowResponse::Deny)
        .on_download(|_, _| false)
        .build()
        .context("Could not open the Microsoft sign-in window")?;
    window.on_window_event(move |event| {
        if matches!(event, WindowEvent::Destroyed) {
            let _ = closed.send(true);
        }
    });
    if let Err(error) = window.show() {
        let _ = window.destroy();
        return Err(error).context("Could not show the Microsoft sign-in window");
    }
    let _ = window.set_focus();
    let result = tokio::select! {
        biased;
        result = tokio::time::timeout(Duration::from_secs(180), rx.recv()) => result,
        _ = window_closed.changed() => return Ok(None),
    };
    let _ = window.destroy();
    let code = result
        .context("Microsoft sign-in timed out. Open the sign-in window and try again.")?
        .ok_or_else(|| anyhow!("Microsoft sign-in was cancelled."))??;
    let http = state.http()?;
    let token = auth_result(
        http.post(LIVE_TOKEN)
            .form(&[
                ("client_id", LIVE_CLIENT_ID),
                ("grant_type", "authorization_code"),
                ("redirect_uri", LIVE_REDIRECT),
                ("scope", LIVE_SCOPE),
                ("code", &code),
            ])
            .send()
            .await?,
        "Microsoft token exchange",
    )
    .await?;
    let (account, mut secrets) = exchange(&http, &token, "", "t=").await?;
    secrets.client_id = LIVE_CLIENT_ID.into();
    save(&account.id, &secrets)?;
    db::select_account(&state.db, &account)?;
    Ok(Some(account))
}

async fn sign_in_azure(app: &AppHandle, state: &State, client: String) -> Result<Option<Account>> {
    let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0)).await?;
    let host = format!("localhost:{}", listener.local_addr()?.port());
    let redirect = Url::parse(&format!("http://{host}/"))?;
    let verifier = format!("{}{}", Uuid::new_v4().simple(), Uuid::new_v4().simple());
    let nonce = Uuid::new_v4().to_string();
    let challenge = URL_SAFE_NO_PAD.encode(Sha256::digest(verifier.as_bytes()));
    let mut url = url::Url::parse(&format!("{AUTH}/authorize"))?;
    url.query_pairs_mut().extend_pairs([
        ("client_id", client.as_str()),
        ("redirect_uri", redirect.as_str()),
        ("response_type", "code"),
        ("scope", SCOPE),
        ("state", nonce.as_str()),
        ("code_challenge", challenge.as_str()),
        ("code_challenge_method", "S256"),
        ("prompt", "select_account"),
    ]);
    let wait_for_code = async {
        loop {
            let (mut socket, _) = listener.accept().await?;
            let mut bytes = Vec::with_capacity(4096);
            let read = tokio::time::timeout(Duration::from_secs(2), async {
                while bytes.len() < 16384 {
                    let mut buffer = [0u8; 2048];
                    let length = socket.read(&mut buffer).await?;
                    if length == 0 {
                        break;
                    }
                    bytes.extend_from_slice(&buffer[..length]);
                    if bytes.windows(4).any(|w| w == b"\r\n\r\n") {
                        break;
                    }
                }
                Ok::<(), std::io::Error>(())
            })
            .await;
            if !matches!(read, Ok(Ok(()))) {
                continue;
            }
            let request = String::from_utf8_lossy(&bytes);
            let result = callback(&request, &host, &nonce);
            let page = if result.is_ok() {
                "Sign-in received. You can return to Eclipe Client."
            } else {
                "This sign-in request is invalid or was declined."
            };
            let _ = socket.write_all(format!("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{page}", page.len()).as_bytes()).await;
            if result.is_ok()
                || result
                    .as_ref()
                    .is_err_and(|err| err.to_string() == "Microsoft sign-in was declined")
            {
                return result;
            }
        }
    };
    let (closed, mut window_closed) = tokio::sync::watch::channel(false);
    let window = sign_in_window(
        app,
        url,
        redirect.clone(),
        state.root.join("microsoft-webview"),
    )?;
    window.on_window_event(move |event| {
        if matches!(event, WindowEvent::Destroyed) {
            let _ = closed.send(true);
        }
    });
    if let Err(error) = window.show() {
        let _ = window.destroy();
        return Err(error).context("Could not show the Microsoft sign-in window");
    }
    let _ = window.set_focus();
    let result = tokio::select! {
        biased;
        result = tokio::time::timeout(Duration::from_secs(180), wait_for_code) => result,
        _ = window_closed.changed() => return Ok(None),
    };
    let _ = window.destroy();
    let code =
        result.context("Microsoft sign-in timed out. Open the sign-in window and try again.")??;
    let http = state.http()?;
    let token = auth_result(
        http.post(format!("{AUTH}/token"))
            .form(&[
                ("client_id", client.as_str()),
                ("grant_type", "authorization_code"),
                ("redirect_uri", redirect.as_str()),
                ("scope", SCOPE),
                ("code_verifier", &verifier),
                ("code", &code),
            ])
            .send()
            .await?,
        "Microsoft token exchange",
    )
    .await?;
    let (account, mut secrets) = exchange(&http, &token, "", "d=").await?;
    secrets.client_id = client;
    save(&account.id, &secrets)?;
    db::select_account(&state.db, &account)?;
    Ok(Some(account))
}
async fn exchange(
    http: &reqwest::Client,
    token: &Value,
    previous_refresh: &str,
    rps_prefix: &str,
) -> Result<(Account, Secrets)> {
    let ms = field(token, "access_token")?;
    let xbox = auth_result(http.post("https://user.auth.xboxlive.com/user/authenticate").json(&json!({
        "Properties": {"AuthMethod":"RPS","SiteName":"user.auth.xboxlive.com","RpsTicket":format!("{rps_prefix}{ms}")},
        "RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"
    })).send().await?, "Xbox Live").await?;
    let xsts = auth_result(
        http.post("https://xsts.auth.xboxlive.com/xsts/authorize")
            .json(&json!({
                "Properties":{"SandboxId":"RETAIL","UserTokens":[field(&xbox,"Token")?]},
                "RelyingParty":"rp://api.minecraftservices.com/","TokenType":"JWT"
            }))
            .send()
            .await?,
        "Xbox XSTS",
    )
    .await?;
    let claims = &xsts["DisplayClaims"]["xui"][0];
    let uhs = field(claims, "uhs")?;
    let xsts_token = field(&xsts, "Token")?;
    let mine = auth_result(
        http.post(format!("{API}/authentication/login_with_xbox"))
            .json(&json!({
                "identityToken":format!("XBL3.0 x={uhs};{xsts_token}"),"ensureLegacyEnabled":true
            }))
            .send()
            .await?,
        "Minecraft services",
    )
    .await?;
    let ticket = field(&mine, "access_token")?;
    let ownership = auth_result(
        http.get(format!("{API}/entitlements/mcstore"))
            .bearer_auth(ticket)
            .send()
            .await?,
        "Minecraft ownership verification",
    )
    .await?;
    if !ownership["items"].as_array().is_some_and(|items| {
        items.iter().any(|item| {
            item["name"]
                .as_str()
                .is_some_and(|name| ["game_minecraft", "product_minecraft"].contains(&name))
        })
    }) {
        bail!("Minecraft Java Edition ownership could not be verified for this account.");
    }
    let profile = auth_result(
        http.get(format!("{API}/minecraft/profile"))
            .bearer_auth(ticket)
            .send()
            .await?,
        "Minecraft profile lookup",
    )
    .await?;
    let uuid = Uuid::parse_str(field(&profile, "id")?)?;
    let avatar = active_texture(&profile, "skins");
    let cape = active_texture(&profile, "capes");
    let refresh = token["refresh_token"].as_str().unwrap_or(previous_refresh);
    if refresh.is_empty() {
        bail!("Microsoft did not grant offline_access to refresh this sign-in.");
    }
    let lifetime = mine["expires_in"]
        .as_u64()
        .filter(|lifetime| *lifetime > TICKET_MARGIN)
        .ok_or_else(|| anyhow!("Minecraft Services returned an invalid session lifetime."))?;
    Ok((
        Account {
            id: uuid.simple().to_string(),
            kind: "microsoft".into(),
            name: field(&profile, "name")?.into(),
            skin: texture_url(avatar),
            cape: texture_url(cape),
            model: if avatar["variant"] == "SLIM" {
                "slim"
            } else {
                "default"
            }
            .into(),
            last_used: db::now(),
        },
        Secrets {
            client_id: String::new(),
            refresh: refresh.into(),
            ticket: ticket.into(),
            expires: db::now().saturating_add(lifetime),
            owned: db::now(),
            xuid: claims["xid"].as_str().unwrap_or_default().into(),
        },
    ))
}
fn active_texture<'a>(profile: &'a Value, key: &str) -> &'a Value {
    profile[key]
        .as_array()
        .and_then(|items| items.iter().find(|item| item["state"] == "ACTIVE"))
        .unwrap_or(&Value::Null)
}
fn texture_url(texture: &Value) -> String {
    texture["url"]
        .as_str()
        .and_then(|s| url::Url::parse(s).ok())
        .filter(|u| u.host_str() == Some("textures.minecraft.net"))
        .map(|mut u| {
            let _ = u.set_scheme("https");
            u.to_string()
        })
        .unwrap_or_default()
}
fn offline_allowed(_state: &State, _account: &Account) -> Result<bool> {
    Ok(true)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub enum LaunchAccount {
    Ready,
    SignIn,
    VerifyOwnership,
    Reauthenticate,
}
impl LaunchAccount {
    pub fn ensure_ready(self) -> Result<()> {
        match self {
            Self::Ready => Ok(()),
            Self::SignIn => bail!("Choose a Minecraft account in Accounts before playing."),
            Self::VerifyOwnership => {
                bail!("Verify Minecraft Java Edition ownership in Accounts before playing offline.")
            }
            Self::Reauthenticate => {
                bail!("Your saved Microsoft session needs attention. Sign in again in Accounts.")
            }
        }
    }
}
pub fn launch_account(state: &State, id: &str, offline: bool) -> Result<LaunchAccount> {
    let Some(account) = state.db.get::<Account>("accounts", id)? else {
        return Ok(LaunchAccount::SignIn);
    };
    if offline || account.kind == "offline" {
        return Ok(if offline_allowed(state, &account)? {
            LaunchAccount::Ready
        } else {
            LaunchAccount::VerifyOwnership
        });
    }
    Ok(match load(&account.id) {
        Ok(secret)
            if ticket_valid(&secret.ticket, secret.expires)
                || (!secret.refresh.is_empty()
                    && (parse_client_id(&secret.client_id).is_ok()
                        || secret.client_id == LIVE_CLIENT_ID
                        || client_id().is_ok())) =>
        {
            LaunchAccount::Ready
        }
        _ => LaunchAccount::Reauthenticate,
    })
}

fn ticket_valid(ticket: &str, expires: u64) -> bool {
    !ticket.is_empty() && expires > db::now() + TICKET_MARGIN
}

pub struct GameSession {
    pub account: Account,
    pub offline: bool,
    pub ticket: String,
    pub xuid: String,
    pub client_id: String,
    pub expires: u64,
}

impl GameSession {
    pub fn needs_refresh(&self) -> bool {
        !self.offline && !ticket_valid(&self.ticket, self.expires)
    }
}

pub fn offline_session(state: &State, id: &str) -> Result<GameSession> {
    let account = db::identity(&state.db, id)?;
    if !offline_allowed(state, &account)? {
        LaunchAccount::VerifyOwnership.ensure_ready()?;
    }
    Ok(GameSession {
        account,
        offline: true,
        ticket: "0".into(),
        xuid: String::new(),
        client_id: String::new(),
        expires: 0,
    })
}

pub async fn game_session(state: &State, id: &str, force: bool) -> Result<GameSession> {
    let _guard = state.auth_lock.lock().await;
    let account = db::identity(&state.db, id)?;
    if account.kind == "offline" {
        return offline_session(state, id);
    }
    let mut old = load(id)?;
    let client = if old.client_id == LIVE_CLIENT_ID {
        Ok(LIVE_CLIENT_ID.to_owned())
    } else {
        parse_client_id(&old.client_id).or_else(|_| client_id())
    };
    if !force && ticket_valid(&old.ticket, old.expires) {
        return Ok(GameSession {
            account,
            offline: false,
            ticket: old.ticket,
            xuid: old.xuid,
            client_id: client.unwrap_or_default(),
            expires: old.expires,
        });
    }
    if old.refresh.is_empty() {
        return Err(ReauthenticationRequired.into());
    }
    let client = client?;
    let is_live = client == LIVE_CLIENT_ID;
    let http = state.http()?;
    let (token_url, scope) = if is_live {
        (LIVE_TOKEN.to_owned(), LIVE_SCOPE)
    } else {
        (format!("{AUTH}/token"), SCOPE)
    };
    let refresh = auth_result(
        http.post(&token_url)
            .form(&[
                ("client_id", client.as_str()),
                ("grant_type", "refresh_token"),
                ("refresh_token", &old.refresh),
                ("scope", scope),
            ])
            .send()
            .await?,
        "Microsoft session refresh",
    )
    .await;
    let refresh = match refresh {
        Err(error) if error.is::<ReauthenticationRequired>() => {
            old.refresh.clear();
            old.ticket.clear();
            old.expires = 0;
            save(id, &old)?;
            return Err(error);
        }
        result => result?,
    };
    // Keep a rotated refresh token even if the downstream Xbox or game service is temporarily unavailable.
    if let Some(rotated) = refresh["refresh_token"]
        .as_str()
        .filter(|token| !token.is_empty())
    {
        old.refresh = rotated.into();
        old.client_id = client.clone();
        save(id, &old)?;
    }
    let (mut updated, mut secret) =
        exchange(&http, &refresh, &old.refresh, if is_live { "t=" } else { "d=" }).await?;
    if updated.id != id {
        bail!("Microsoft returned a different player. Sign in again.");
    }
    updated.last_used = account.last_used;
    secret.client_id = client.clone();
    save(id, &secret)?;
    state.db.put("accounts", id, &updated)?;
    Ok(GameSession {
        account: updated,
        offline: false,
        ticket: secret.ticket,
        xuid: secret.xuid,
        client_id: client,
        expires: secret.expires,
    })
}
pub fn offline(name: &str) -> Result<Account> {
    if !(3..=16).contains(&name.len())
        || !name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
    {
        bail!("Use 3–16 ASCII letters, numbers or underscores.");
    }
    let mut digest: [u8; 16] = Md5::digest(format!("OfflinePlayer:{name}")).into();
    digest[6] = (digest[6] & 0x0f) | 0x30;
    digest[8] = (digest[8] & 0x3f) | 0x80;
    Ok(Account {
        id: Uuid::from_bytes(digest).simple().to_string(),
        name: name.into(),
        kind: "offline".into(),
        model: "default".into(),
        skin: String::new(),
        cape: String::new(),
        last_used: db::now(),
    })
}
pub async fn change_skin(
    state: &State,
    account: &Account,
    skin: &db::Skin,
    png: Vec<u8>,
) -> Result<Account> {
    let mut result = account.clone();
    if account.kind == "offline" {
        result.skin = skin.image.clone();
        result.model = skin.model.clone();
    } else {
        let session = game_session(state, &account.id, false).await?;
        result = session.account;
        let form = reqwest::multipart::Form::new()
            .text(
                "variant",
                if skin.model == "slim" {
                    "slim"
                } else {
                    "classic"
                },
            )
            .part(
                "file",
                reqwest::multipart::Part::bytes(png)
                    .file_name("skin.png")
                    .mime_str("image/png")?,
            );
        let profile = auth_result(
            state
                .http()?
                .post(format!("{API}/minecraft/profile/skins"))
                .bearer_auth(session.ticket)
                .multipart(form)
                .send()
                .await?,
            "Minecraft skin upload",
        )
        .await?;
        result.skin = texture_url(active_texture(&profile, "skins"));
        result.model = skin.model.clone();
    }
    state.db.put("accounts", &account.id, &result)?;
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    #[cfg(windows)]
    fn offline_sessions_work_without_microsoft_ownership_and_send_no_ticket() -> Result<()> {
        let root = tempfile::tempdir()?;
        let state = State::new(root.path().into())?;
        let local = offline("TestLocal")?;
        let microsoft = Account {
            id: Uuid::new_v4().simple().to_string(),
            kind: "microsoft".into(),
            ..local.clone()
        };
        state.db.put("accounts", &local.id, &local)?;
        state.db.put("accounts", &microsoft.id, &microsoft)?;

        for id in [&local.id, &microsoft.id] {
            let session = offline_session(&state, id)?;
            assert_eq!(session.account.id, *id);
            assert!(session.offline);
            assert!(!session.needs_refresh());
            assert_eq!(session.ticket, "0");
            assert!(session.xuid.is_empty());
        }
        Ok(())
    }

    #[test]
    fn restricts_sign_in_window_navigation() {
        let redirect = Url::parse("http://localhost:2784/").unwrap();
        for target in [
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize",
            "https://login.live.com/oauth20_authorize.srf",
            "https://account.live.com/proofs/Verify",
            "http://localhost:2784/?code=example&state=nonce",
        ] {
            assert!(microsoft_navigation(
                &Url::parse(target).unwrap(),
                &redirect
            ));
        }
        for target in [
            "http://login.live.com/",
            "https://login.live.com.example.test/",
            "https://some-user@login.live.com/",
            "https://login.live.com:444/",
            "http://localhost:2785/?code=example",
            "http://localhost:2784/other",
            "http://127.0.0.1:2784/",
            "file:///C:/example",
        ] {
            assert!(!microsoft_navigation(
                &Url::parse(target).unwrap(),
                &redirect
            ));
        }
    }

    #[test]
    #[cfg(windows)]
    fn saves_large_sessions_and_reads_older_windows_credentials() -> Result<()> {
        let id = Uuid::new_v4().simple().to_string();
        let result = (|| {
            let mut sample = Secrets {
                client_id: Uuid::new_v4().to_string(),
                refresh: "refresh".repeat(90),
                ticket: "short ticket".into(),
                expires: db::now() + 3_600,
                owned: db::now(),
                xuid: "123".into(),
            };
            entry(&id)?.set_password(&serde_json::to_string(&sample)?)?;
            assert_eq!(load(&id)?.ticket, sample.ticket);

            sample.ticket = "t".repeat(1_500);
            save(&id, &sample)?;
            let cached = load(&id)?;
            assert!(ticket_valid(&cached.ticket, cached.expires));
            assert_eq!(cached.ticket, sample.ticket);

            sample.ticket = "t".repeat(3_000);
            save(&id, &sample)?;
            let cached = load(&id)?;
            assert!(!ticket_valid(&cached.ticket, cached.expires));
            assert_eq!(cached.refresh, sample.refresh);
            assert_eq!(cached.owned, sample.owned);
            Ok(())
        })();
        forget(&id)?;
        result
    }

    #[test]
    fn validates_pkce_callback() {
        let host = "localhost:2784";
        assert_eq!(
            callback(
                "GET /?code=ok&state=nonce HTTP/1.1\r\nHost: localhost:2784\r\n\r\n",
                host,
                "nonce"
            )
            .unwrap(),
            "ok"
        );
        assert!(callback(
            "GET /?code=no&state=other HTTP/1.1\r\nHost: localhost:2784\r\n\r\n",
            host,
            "nonce"
        )
        .is_err());
    }
    #[test]
    fn offline_identity_is_stable() {
        assert_eq!(
            offline("Arcanum").unwrap().id,
            offline("Arcanum").unwrap().id
        );
        assert!(offline("illegal username").is_err());
    }
}
