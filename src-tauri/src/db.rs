use anyhow::{anyhow, bail, Result};
use rusqlite::{params, Connection};
use serde::{de::DeserializeOwned, Deserialize, Serialize};
use serde_json::Value;
use std::{
    path::Path,
    sync::Mutex,
    time::{SystemTime, UNIX_EPOCH},
};

pub fn now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

pub struct Db(Mutex<Connection>);
impl Db {
    pub fn new(path: &Path) -> Result<Self> {
        let mut conn = Connection::open(path)?;
        conn.execute_batch(
            "PRAGMA journal_mode=WAL; PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000;",
        )?;
        let version: u32 = conn.query_row("PRAGMA user_version", [], |row| row.get(0))?;
        if version > 1 {
            bail!("This database belongs to a newer launcher.");
        }
        if version == 0 {
            let tx = conn.transaction()?;
            for table in [
                "accounts",
                "instances",
                "installed_content",
                "skin_library",
                "cosmetics",
                "equipped_cosmetics",
                "cosmetic_presets",
                "launcher_settings",
                "instance_settings",
                "download_history",
                "playtime_statistics",
                "favorite_instances",
                "favorite_skins",
                "favorite_cosmetics",
                "java_runtimes",
            ] {
                tx.execute_batch(&format!("CREATE TABLE {table} (id TEXT PRIMARY KEY, body TEXT NOT NULL CHECK(json_valid(body)));"))?;
            }
            tx.execute_batch("PRAGMA user_version=1;")?;
            tx.commit()?;
        }
        Ok(Self(Mutex::new(conn)))
    }
    fn table(table: &str) -> Result<&str> {
        match table {
            "accounts"
            | "instances"
            | "installed_content"
            | "skin_library"
            | "cosmetics"
            | "equipped_cosmetics"
            | "cosmetic_presets"
            | "launcher_settings"
            | "instance_settings"
            | "download_history"
            | "playtime_statistics"
            | "favorite_instances"
            | "favorite_skins"
            | "favorite_cosmetics"
            | "java_runtimes" => Ok(table),
            _ => bail!("Invalid database table"),
        }
    }
    pub fn get<T: DeserializeOwned>(&self, table: &str, id: &str) -> Result<Option<T>> {
        let sql = format!("SELECT body FROM {} WHERE id=?1", Self::table(table)?);
        let db = self.0.lock().map_err(|_| anyhow!("Database unavailable"))?;
        let mut stmt = db.prepare(&sql)?;
        let mut rows = stmt.query([id])?;
        rows.next()?
            .map(|row| -> Result<T> { Ok(serde_json::from_str(&row.get::<_, String>(0)?)?) })
            .transpose()
    }
    pub fn list<T: DeserializeOwned>(&self, table: &str) -> Result<Vec<T>> {
        let sql = format!(
            "SELECT body FROM {} ORDER BY rowid DESC",
            Self::table(table)?
        );
        let db = self.0.lock().map_err(|_| anyhow!("Database unavailable"))?;
        let mut stmt = db.prepare(&sql)?;
        let mut rows = stmt.query([])?;
        let mut result = Vec::new();
        while let Some(row) = rows.next()? {
            result.push(serde_json::from_str(&row.get::<_, String>(0)?)?);
        }
        Ok(result)
    }
    pub fn put<T: Serialize>(&self, table: &str, id: &str, data: &T) -> Result<()> {
        let sql = format!("INSERT INTO {} (id,body) VALUES (?1,?2) ON CONFLICT(id) DO UPDATE SET body=excluded.body", Self::table(table)?);
        self.0
            .lock()
            .map_err(|_| anyhow!("Database unavailable"))?
            .execute(&sql, params![id, serde_json::to_string(data)?])?;
        Ok(())
    }
    pub fn delete(&self, table: &str, id: &str) -> Result<()> {
        let sql = format!("DELETE FROM {} WHERE id=?1", Self::table(table)?);
        self.0
            .lock()
            .map_err(|_| anyhow!("Database unavailable"))?
            .execute(&sql, [id])?;
        Ok(())
    }
    pub fn put_many(&self, rows: Vec<(&str, String, Value)>) -> Result<()> {
        let mut conn = self.0.lock().map_err(|_| anyhow!("Database unavailable"))?;
        let tx = conn.transaction()?;
        for (table, id, value) in rows {
            let sql = format!("INSERT INTO {} (id,body) VALUES (?1,?2) ON CONFLICT(id) DO UPDATE SET body=excluded.body", Self::table(table)?);
            tx.execute(&sql, params![id, serde_json::to_string(&value)?])?;
        }
        tx.commit()?;
        Ok(())
    }
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Settings {
    pub active_account: String,
    pub selected_instance: String,
    pub theme: String,
    pub primary: String,
    pub secondary: String,
    pub accent: String,
    pub background: String,
    pub opacity: f32,
    pub blur: f32,
    pub motion: bool,
    pub animation_intensity: f32,
    pub scale: f32,
    pub compact: bool,
    pub collapsed: bool,
    pub tray: bool,
    pub start_minimized: bool,
    pub hide_game: bool,
    pub restore_game: bool,
    pub notifications: bool,
    pub remember_instance: bool,
    pub min_ram: u32,
    pub max_ram: u32,
    pub java: String,
    pub auto_java: bool,
    pub jvm: String,
    pub width: u32,
    pub height: u32,
    pub fullscreen: bool,
    pub default_loader: String,
    pub default_version: String,
    pub connections: usize,
    pub bandwidth: u64,
    pub timeout: u64,
    pub retries: usize,
    pub proxy: String,
    pub low_performance: bool,
    pub show_console: bool,
    pub console_language: String,
    pub start_with_windows: bool,
}
impl Default for Settings {
    fn default() -> Self {
        Self {
            active_account: String::new(),
            selected_instance: String::new(),
            theme: "Arcanum Purple".into(),
            primary: "#8B5CF6".into(),
            secondary: "#6D28D9".into(),
            accent: "#C084FC".into(),
            background: String::new(),
            opacity: 0.25,
            blur: 0.0,
            motion: true,
            animation_intensity: 1.0,
            scale: 1.0,
            compact: false,
            collapsed: false,
            tray: false,
            start_minimized: false,
            hide_game: false,
            restore_game: true,
            notifications: true,
            remember_instance: true,
            min_ram: 1024,
            max_ram: 4096,
            java: String::new(),
            auto_java: true,
            jvm: String::new(),
            width: 1280,
            height: 720,
            fullscreen: false,
            default_loader: "vanilla".into(),
            default_version: String::new(),
            connections: 8,
            bandwidth: 0,
            timeout: 45,
            retries: 2,
            proxy: String::new(),
            low_performance: false,
            show_console: false,
            console_language: "English".into(),
            start_with_windows: false,
        }
    }
}
#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Account {
    pub id: String,
    pub name: String,
    pub kind: String,
    pub skin: String,
    pub cape: String,
    pub model: String,
    pub last_used: u64,
}
#[derive(Clone, Default, Deserialize, Serialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Instance {
    pub id: String,
    pub name: String,
    pub description: String,
    pub version: String,
    pub loader: String,
    pub loader_version: String,
    pub color: String,
    pub icon: String,
    pub background: String,
    pub group: String,
    pub favorite: bool,
    pub created: u64,
    pub last_played: u64,
    pub playtime: u64,
    pub custom_directory: String,
    pub min_ram: u32,
    pub max_ram: u32,
    pub java: String,
    pub jvm: String,
    pub width: u32,
    pub height: u32,
    pub fullscreen: Option<bool>,
    pub installed: bool,
}
#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Skin {
    pub id: String,
    pub name: String,
    pub image: String,
    pub model: String,
    pub favorite: bool,
}
pub fn settings(db: &Db) -> Result<Settings> {
    Ok(db.get("launcher_settings", "settings")?.unwrap_or_default())
}
pub fn save_settings(db: &Db, s: &Settings) -> Result<()> {
    db.put("launcher_settings", "settings", s)
}
pub fn identity(db: &Db, id: &str) -> Result<Account> {
    db.get("accounts", id)?
        .ok_or_else(|| anyhow!("Choose a saved account first."))
}
pub fn instance(db: &Db, id: &str) -> Result<Instance> {
    db.get("instances", id)?
        .ok_or_else(|| anyhow!("This instance no longer exists."))
}
pub fn documents(db: &Db, table: &str) -> Result<Vec<Value>> {
    db.list(table)
}
pub fn select_account(db: &Db, account: &Account) -> Result<()> {
    let mut account = account.clone();
    account.last_used = now();
    db.put("accounts", &account.id, &account)?;
    let mut settings = settings(db)?;
    settings.active_account = account.id;
    save_settings(db, &settings)
}
