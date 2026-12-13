mod auth;
mod backup;
mod commands;
mod content;
mod db;
mod files;
mod game_menu;
mod java;
mod launcher;
mod loaders;
mod net;

use anyhow::{anyhow, Result};
use db::{Db, Instance, Settings};
use net::Job;
use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::{atomic::AtomicUsize, Arc, Mutex},
};
use tauri::{Manager, WindowEvent};

pub struct State {
    root: PathBuf,
    db: Db,
    auth_lock: tokio::sync::Mutex<()>,
    engine_lock: tokio::sync::Mutex<()>,
    mutation_lock: tokio::sync::Mutex<()>,
    http: Mutex<Option<(u64, String, reqwest::Client)>>,
    active_downloads: AtomicUsize,
    jobs: Mutex<HashMap<String, Arc<Job>>>,
    games: Mutex<HashMap<String, tokio::sync::watch::Sender<bool>>>,
}
impl State {
    fn new(root: PathBuf) -> Result<Self> {
        for dir in [
            "instances",
            "assets",
            "libraries",
            "versions",
            "runtimes",
            "skins",
            "cosmetics",
            "cache",
            "downloads",
            "backups",
            "logs",
            "database",
            "config",
        ] {
            std::fs::create_dir_all(root.join(dir))?;
        }
        let db = Db::new(&root.join("database/eclipe.sqlite3"))?;
        Ok(Self {
            root,
            db,
            auth_lock: Default::default(),
            engine_lock: Default::default(),
            mutation_lock: Default::default(),
            http: Default::default(),
            active_downloads: Default::default(),
            jobs: Default::default(),
            games: Default::default(),
        })
    }
    pub fn settings(&self) -> Result<Settings> {
        db::settings(&self.db)
    }
    pub fn http(&self) -> Result<reqwest::Client> {
        let settings = self.settings()?;
        let mut cache = self
            .http
            .lock()
            .map_err(|_| anyhow!("Network configuration unavailable"))?;
        if let Some((timeout, proxy, client)) = cache.as_ref() {
            if *timeout == settings.timeout && *proxy == settings.proxy {
                return Ok(client.clone());
            }
        }
        let client = net::client(&settings)?;
        *cache = Some((settings.timeout, settings.proxy, client.clone()));
        Ok(client)
    }
    pub fn directory(&self, instance: &Instance) -> Result<PathBuf> {
        if instance.custom_directory.is_empty() {
            return files::child(&self.root.join("instances"), &instance.id);
        }
        let directory = Path::new(&instance.custom_directory);
        if !directory.is_absolute() {
            return Err(anyhow!("The instance directory must be absolute"));
        }
        let resolved = directory.canonicalize()?;
        if std::fs::read_to_string(resolved.join(".eclipe-instance"))?.trim() != instance.id {
            return Err(anyhow!(
                "The custom directory is no longer assigned to this instance"
            ));
        }
        Ok(resolved)
    }
    fn root() -> Result<PathBuf> {
        Ok(PathBuf::from(
            std::env::var_os("APPDATA")
                .ok_or_else(|| anyhow!("Windows roaming profile directory is unavailable"))?,
        )
        .join("EclipeClient"))
    }
}

pub fn run() {
    let _ = dotenvy::dotenv();
    let context = tauri::generate_context!();
    let mut builder = tauri::Builder::default();
    if signed_updates(context.config()) {
        builder = builder.plugin(tauri_plugin_updater::Builder::new().build());
    }
    builder
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_process::init())
        .plugin(tauri_plugin_window_state::Builder::default().build())
        .invoke_handler(tauri::generate_handler![commands::request])
        .setup(|app| {
            let state = State::new(State::root()?)?;
            let mut settings = state.settings()?;
            if !settings.remember_instance {
                settings.selected_instance.clear();
                db::save_settings(&state.db, &settings)?;
            }
            app.manage(state);
            let show = tauri::menu::MenuItem::with_id(
                app,
                "show",
                "Show Eclipe Client",
                true,
                None::<&str>,
            )?;
            let quit = tauri::menu::MenuItem::with_id(
                app,
                "quit",
                "Exit Eclipe Client",
                true,
                None::<&str>,
            )?;
            let menu = tauri::menu::Menu::with_items(app, &[&show, &quit])?;
            tauri::tray::TrayIconBuilder::new()
                .icon(
                    app.default_window_icon()
                        .ok_or_else(|| anyhow!("Missing app icon"))?
                        .clone(),
                )
                .tooltip("Eclipe Client")
                .menu(&menu)
                .show_menu_on_left_click(false)
                .on_menu_event(|app, event| match event.id().as_ref() {
                    "show" => show_window(app),
                    "quit" => app.exit(0),
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if matches!(
                        event,
                        tauri::tray::TrayIconEvent::Click {
                            button: tauri::tray::MouseButton::Left,
                            button_state: tauri::tray::MouseButtonState::Up,
                            ..
                        }
                    ) {
                        show_window(tray.app_handle());
                    }
                })
                .build(app)?;
            if settings.start_minimized || std::env::args().any(|v| v == "--minimized") {
                if let Some(window) = app.get_webview_window("main") {
                    let _ = window.minimize();
                }
            }
            Ok(())
        })
        .on_window_event(|window, event| {
            if window.label() != "main" {
                return;
            }
            if let WindowEvent::CloseRequested { api, .. } = event {
                if window.state::<State>().settings().is_ok_and(|s| s.tray) {
                    api.prevent_close();
                    let _ = window.hide();
                }
            }
        })
        .run(context)
        .expect("Could not start Eclipe Client");
}
fn signed_updates(config: &tauri::Config) -> bool {
    config.plugins.0.get("updater").is_some_and(|plugin| {
        plugin["pubkey"]
            .as_str()
            .is_some_and(|key| !key.trim().is_empty())
            && plugin["endpoints"].as_array().is_some_and(|urls| {
                !urls.is_empty()
                    && urls.iter().all(|url| {
                        url.as_str()
                            .and_then(|s| url::Url::parse(s).ok())
                            .is_some_and(|url| url.scheme() == "https" && url.has_host())
                    })
            })
    })
}
fn show_window(app: &tauri::AppHandle) {
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}

#[cfg(test)]
mod integration {
    use super::*;
    use serde_json::Value;

    #[test]
    fn account_and_settings_persist_across_database_reopen() {
        let temp = tempfile::tempdir().unwrap();
        let first = auth::offline("FirstLocal").unwrap();
        let second = auth::offline("SecondLocal").unwrap();
        {
            let state = State::new(temp.path().to_path_buf()).unwrap();
            db::select_account(&state.db, &first).unwrap();
            db::select_account(&state.db, &second).unwrap();
            let mut preferences = state.settings().unwrap();
            preferences.theme = "Lunar Blue".into();
            db::save_settings(&state.db, &preferences).unwrap();
        }
        let reopened = State::new(temp.path().to_path_buf()).unwrap();
        assert_eq!(reopened.settings().unwrap().active_account, second.id);
        assert_eq!(reopened.settings().unwrap().theme, "Lunar Blue");
        assert_eq!(
            reopened.db.list::<db::Account>("accounts").unwrap().len(),
            2
        );
    }

    #[tokio::test]
    #[ignore = "uses public provider APIs"]
    async fn live_providers() {
        let dir = tempfile::tempdir().unwrap();
        let state = State::new(dir.path().to_path_buf()).unwrap();
        let official = launcher::versions(&state).await.unwrap();
        let latest = official["latest"]["release"].as_str().unwrap();
        assert!(official["versions"]
            .as_array()
            .unwrap()
            .iter()
            .any(|v| v["id"] == latest));
        println!("Mojang latest release: {latest}");
        for (loader, game) in [
            ("fabric", "1.21.11"),
            ("quilt", "1.20.1"),
            ("forge", "1.21.11"),
            ("neoforge", "26.4"),
        ] {
            let options = loaders::versions(&state, game, loader).await.unwrap();
            assert!(!options.is_empty(), "{loader} for {game}");
            println!("{loader} for {game}: {}", options[0]["id"]);
        }
        let response = content::search(
            &state,
            content::Search {
                query: "Sodium".into(),
                ..Default::default()
            },
        )
        .await
        .unwrap();
        assert!(response["hits"]
            .as_array()
            .is_some_and(|hits| !hits.is_empty()));
    }

    #[tokio::test]
    #[ignore = "downloads the official client, libraries, assets and runtime to a temporary folder"]
    async fn live_install() {
        let dir = tempfile::tempdir().unwrap();
        let state = State::new(dir.path().to_path_buf()).unwrap();
        let version = std::env::var("ECLIPE_TEST_MINECRAFT").unwrap_or_else(|_| "1.21.11".into());
        let loader = std::env::var("ECLIPE_TEST_LOADER").unwrap_or_else(|_| "vanilla".into());
        let loader_version = if loader == "vanilla" {
            String::new()
        } else {
            let options = loaders::versions(&state, &version, &loader).await.unwrap();
            let pick = options
                .iter()
                .find(|entry| entry["recommended"] == true)
                .or_else(|| options.iter().find(|entry| entry["stable"] == true))
                .or_else(|| options.first())
                .unwrap();
            pick["id"].as_str().unwrap().into()
        };
        let entry = db::Instance {
            id: uuid::Uuid::new_v4().to_string(),
            name: "Integration test".into(),
            version,
            loader,
            loader_version,
            ..Default::default()
        };
        let job = net::Job::new(
            "live-install".into(),
            entry.name.clone(),
            entry.id.clone(),
            false,
        );
        let prepared = launcher::prepare(&state, &entry, &job).await.unwrap();
        assert!(prepared.client.is_file());
        assert!(prepared.java.is_file());
        assert!(prepared.classpath.iter().all(|p| p.is_file()));
        if entry.loader != "vanilla" {
            assert_ne!(prepared.loader["mainClass"], Value::Null);
        }
        println!(
            "Installed Minecraft {} with {} libraries",
            entry.version,
            prepared.classpath.len()
        );
    }

    #[tokio::test]
    #[ignore = "downloads compatible mods from Modrinth"]
    async fn live_modrinth_install() {
        let dir = tempfile::tempdir().unwrap();
        let state = State::new(dir.path().to_path_buf()).unwrap();
        let entry = db::Instance {
            id: uuid::Uuid::new_v4().to_string(),
            name: "Modrinth test".into(),
            version: "1.21.11".into(),
            loader: "fabric".into(),
            ..Default::default()
        };
        let job = net::Job::new(
            "modrinth".into(),
            entry.name.clone(),
            entry.id.clone(),
            false,
        );
        let plan = content::plan(&state, &entry, "iris", "").await.unwrap();
        assert!(!plan.is_empty());
        content::install(&state, &entry, "iris", "", &job)
            .await
            .unwrap();
        let entries = state
            .db
            .list::<content::Content>("installed_content")
            .unwrap();
        assert_eq!(entries.len(), plan.len());
        let game = state.directory(&entry).unwrap();
        assert!(entries
            .iter()
            .all(|content| game.join(&content.file).is_file()));
        println!("Installed {} Modrinth projects", entries.len());
    }
}
