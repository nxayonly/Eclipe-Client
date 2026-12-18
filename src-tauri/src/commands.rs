use crate::{
    auth, content,
    db::{self, Account, Instance, Settings, Skin},
    files, java, launcher, loaders,
    net::{self, Job, Progress},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use base64::{engine::general_purpose::STANDARD, Engine};
use serde::de::DeserializeOwned;
use serde_json::{json, Value};
use std::{io::Write, path::Path, sync::atomic::Ordering};
use tauri::{Emitter, Manager};
use uuid::Uuid;

fn field<'a>(value: &'a Value, key: &str) -> &'a str {
    value[key].as_str().unwrap_or_default()
}
fn arg<T: DeserializeOwned>(body: &Value, key: &str) -> Result<T> {
    Ok(serde_json::from_value(body[key].clone())?)
}
fn str_arg<'a>(body: &'a Value, key: &str) -> Result<&'a str> {
    body[key]
        .as_str()
        .filter(|v| !v.is_empty())
        .ok_or_else(|| anyhow!("Missing {key}"))
}
fn name(value: &str) -> Result<String> {
    let value = value.trim();
    if value.is_empty() || value.chars().count() > 80 || value.chars().any(char::is_control) {
        bail!("Use a name of 1–80 characters");
    }
    Ok(value.into())
}
pub(crate) fn hex(value: &str) -> bool {
    value.len() == 7
        && value.starts_with('#')
        && value.as_bytes()[1..].iter().all(u8::is_ascii_hexdigit)
}
fn image_uri(value: &str) -> bool {
    value.is_empty() || (value.len() < 6_000_000 && value.starts_with("data:image/png;base64,"))
}
fn absolute(value: &str) -> Result<&Path> {
    let path = Path::new(value);
    if !path.is_absolute() {
        bail!("Choose a file or folder using the system picker");
    }
    Ok(path)
}
fn tell<T: serde::Serialize>(value: T) -> Result<Value> {
    Ok(serde_json::to_value(value)?)
}
fn unused(state: &State, id: &str) -> Result<()> {
    if state
        .jobs
        .lock()
        .unwrap()
        .values()
        .any(|job| job.snapshot().instance == id)
    {
        bail!("Stop the game or wait for the current instance task to complete.");
    }
    Ok(())
}
fn add(state: &State, mut entry: Instance) -> Result<Instance> {
    validate_instance(&mut entry)?;
    entry.id = Uuid::new_v4().to_string();
    entry.created = db::now();
    entry.favorite = false;
    entry.installed = false;
    entry.last_played = 0;
    entry.playtime = 0;
    let root = if entry.custom_directory.is_empty() {
        state.root.join("instances").join(&entry.id)
    } else {
        let path = absolute(&entry.custom_directory)?.canonicalize()?;
        if std::fs::read_dir(&path)?.next().is_some() {
            bail!("Choose an empty directory for the new instance");
        }
        path
    };
    std::fs::create_dir_all(&root)?;
    std::fs::write(root.join(".eclipe-instance"), &entry.id)?;
    for folder in [
        "mods",
        "resourcepacks",
        "shaderpacks",
        "saves",
        "screenshots",
        "config",
        "logs",
        "datapacks",
    ] {
        std::fs::create_dir_all(root.join(folder))?;
    }
    state.db.put("instances", &entry.id, &entry)?;
    Ok(entry)
}
pub(crate) fn validate_instance(entry: &mut Instance) -> Result<()> {
    entry.name = name(&entry.name)?;
    loaders::token(&entry.version)?;
    if !matches!(
        entry.loader.as_str(),
        "vanilla" | "fabric" | "forge" | "neoforge" | "quilt"
    ) {
        bail!("Invalid mod loader");
    }
    if entry.loader != "vanilla" {
        loaders::token(&entry.loader_version)?;
    }
    if entry.min_ram > 131072
        || entry.max_ram > 131072
        || (entry.max_ram > 0 && entry.max_ram < 256)
        || (entry.min_ram > 0 && entry.min_ram < 256)
        || (entry.min_ram > 0 && entry.max_ram > 0 && entry.min_ram > entry.max_ram)
    {
        bail!("Invalid RAM allocation");
    }
    if entry.width > 16384 || entry.height > 16384 {
        bail!("Invalid Minecraft resolution");
    }
    if !entry.color.is_empty() && !hex(&entry.color) {
        bail!("Invalid instance icon color");
    }
    if !image_uri(&entry.icon) || !image_uri(&entry.background) {
        bail!("Invalid instance image");
    }
    if entry.description.len() > 8000 || entry.group.len() > 80 || entry.jvm.len() > 4000 {
        bail!("Instance fields are too long");
    }
    Ok(())
}
fn new_job(
    app: &tauri::AppHandle,
    state: &State,
    action: &str,
    body: Value,
    label: String,
    id: String,
) -> Result<String> {
    let (launch_account, offline) = if action == "launch" {
        let _entry = db::instance(&state.db, &id)?;
        let account = state.settings()?.active_account;
        let offline = body["offline"] == true;
        auth::launch_account(state, &account, offline)?.ensure_ready()?;
        (Some(account), offline)
    } else {
        (None, false)
    };
    let mut jobs = state.jobs.lock().unwrap();
    if !id.is_empty() && jobs.values().any(|job| job.snapshot().instance == id) {
        bail!("This instance already has an active task");
    }
    if jobs.len() >= 12 {
        bail!("Too many active tasks");
    }
    let key = Uuid::new_v4().to_string();
    let job = Job::new(key.clone(), label, id.clone(), offline);
    state.db.put(
        "launcher_settings",
        &format!("job:{key}"),
        &json!({"action":action,"body":body}),
    )?;
    state.db.put("download_history", &key, &job.snapshot())?;
    jobs.insert(key.clone(), job.clone());
    let launch = launch_account.map(|account| {
        let (send, receive) = tokio::sync::watch::channel(false);
        state.games.lock().unwrap().insert(id.clone(), send);
        (account, receive)
    });
    let app = app.clone();
    let action = action.to_owned();
    let task_id = key.clone();
    tauri::async_runtime::spawn(async move {
        let state = app.state::<State>();
        let result = async {
            match action.as_str() {
                "launch" | "repair" => launcher::run(&app, &state, &id, &job, launch).await?,
                "install" => {
                    content::install(
                        &state,
                        &db::instance(&state.db, &id)?,
                        str_arg(&body, "project")?,
                        field(&body, "version"),
                        &job,
                    )
                    .await?
                }
                "import" | "pack" => {
                    let source = if action == "pack" {
                        content::pack_download(
                            &state,
                            str_arg(&body, "project")?,
                            field(&body, "version"),
                            &job,
                        )
                        .await?
                    } else {
                        absolute(str_arg(&body, "path")?)?.to_path_buf()
                    };
                    let info = content::preview(&source)?;
                    let chosen = |key: &str| {
                        if field(&body, key).is_empty() {
                            field(&info, key).to_owned()
                        } else {
                            field(&body, key).to_owned()
                        }
                    };
                    let mut entry = Instance {
                        name: chosen("name"),
                        description: field(&info, "description").into(),
                        version: chosen("gameVersion"),
                        loader: chosen("loader"),
                        loader_version: chosen("loaderVersion"),
                        ..Default::default()
                    };
                    if entry.version.is_empty() {
                        entry.version = field(&info, "version").into();
                    }
                    if entry.loader.is_empty() {
                        entry.loader = "vanilla".into();
                    }
                    validate_instance(&mut entry)?;
                    let stage = state
                        .root
                        .join("instances")
                        .join(format!(".import-{}", Uuid::new_v4()));
                    std::fs::create_dir_all(&stage)?;
                    let import = async {
                        job.phase("installing", "Importing instance files", 0);
                        content::unpack(&state, &source, &info, &stage, &job).await?;
                        job.ready().await?;
                        entry.id = Uuid::new_v4().to_string();
                        entry.created = db::now();
                        std::fs::write(stage.join(".eclipe-instance"), &entry.id)?;
                        let target = state.root.join("instances").join(&entry.id);
                        std::fs::rename(&stage, &target)?;
                        if let Err(err) = state.db.put("instances", &entry.id, &entry) {
                            let _ = std::fs::rename(target, &stage);
                            return Err(err);
                        }
                        let _ = app.emit("instance-imported", &entry.id);
                        Ok::<(), anyhow::Error>(())
                    }
                    .await;
                    if import.is_err() {
                        let _ = std::fs::remove_dir_all(stage);
                    }
                    import?;
                }
                _ => bail!("Unknown job"),
            }
            Ok::<(), anyhow::Error>(())
        }
        .await;
        job.finish(&result);
        let snapshot = job.snapshot();
        let _ = state.db.put("download_history", &task_id, &snapshot);
        state.jobs.lock().unwrap().remove(&task_id);
        if action == "launch" {
            state.games.lock().unwrap().remove(&id);
        }
        let _ = app.emit("job-finished", snapshot);
    });
    Ok(key)
}
fn read_limited(path: &Path, limit: u64) -> Result<Vec<u8>> {
    if std::fs::metadata(path)?.len() > limit {
        bail!("The selected file exceeds the size limit");
    }
    Ok(std::fs::read(path)?)
}
fn write_new(path: &Path, data: &[u8]) -> Result<()> {
    std::fs::OpenOptions::new()
        .create_new(true)
        .write(true)
        .open(path)?
        .write_all(data)?;
    Ok(())
}
pub(crate) fn decode_image(uri: &str) -> Result<Vec<u8>> {
    let (header, base64) = uri
        .split_once(',')
        .ok_or_else(|| anyhow!("Invalid image data"))?;
    if !matches!(
        header,
        "data:image/png;base64" | "data:image/jpeg;base64" | "data:image/webp;base64"
    ) || base64.len() > 12_000_000
    {
        bail!("Use PNG, JPEG or WebP at most 8 MB.");
    }
    Ok(STANDARD.decode(base64)?)
}
pub(crate) fn validate_image(bytes: &[u8], skin: bool) -> Result<(Vec<u8>, bool)> {
    use image::GenericImageView;
    let mut reader = image::ImageReader::new(std::io::Cursor::new(bytes)).with_guessed_format()?;
    if skin && reader.format() != Some(image::ImageFormat::Png) {
        bail!("Minecraft skins must be PNG");
    }
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(if skin { 64 } else { 4096 });
    limits.max_image_height = Some(if skin { 64 } else { 4096 });
    limits.max_alloc = Some(90_000_000);
    reader.limits(limits);
    let mut img = reader.decode()?;
    let (w, h) = img.dimensions();
    if skin && (w != 64 || !matches!(h, 32 | 64)) {
        bail!("A skin must be 64 × 64 or 64 × 32 pixels");
    }
    let slim = skin
        && h == 64
        && [(54, 20), (55, 20), (54, 31), (55, 31), (46, 52), (47, 52)]
            .iter()
            .all(|&(x, y)| img.get_pixel(x, y).0[3] == 0);
    if !skin && (w > 1600 || h > 1000) {
        img = img.resize(1600, 1000, image::imageops::FilterType::Lanczos3);
    }
    let mut result = std::io::Cursor::new(Vec::new());
    img.write_to(&mut result, image::ImageFormat::Png)?;
    Ok((result.into_inner(), slim))
}
fn image_data(bytes: &[u8]) -> String {
    format!("data:image/png;base64,{}", STANDARD.encode(bytes))
}
fn built_in_skin(id: &str) -> Option<Skin> {
    let (name, model, png): (&str, &str, &[u8]) = match id {
        "builtin-steve" => (
            "Steve",
            "default",
            include_bytes!("../../public/default-skins/steve.png"),
        ),
        "builtin-alex" => (
            "Alex",
            "slim",
            include_bytes!("../../public/default-skins/alex.png"),
        ),
        _ => return None,
    };
    Some(Skin {
        id: id.into(),
        name: name.into(),
        model: model.into(),
        image: image_data(png),
        favorite: false,
    })
}

#[cfg(test)]
mod skin_tests {
    use super::*;

    #[tokio::test]
    async fn built_in_skins_apply_to_offline_accounts() -> Result<()> {
        let directory = tempfile::tempdir()?;
        let state = State::new(directory.path().into())?;
        let mut account = auth::offline("SkinTester")?;

        for (id, model) in [("builtin-alex", "slim"), ("builtin-steve", "default")] {
            let skin = built_in_skin(id).expect("Missing built-in skin");
            let png = decode_image(&skin.image)?;
            validate_image(&png, true)?;
            account = auth::change_skin(&state, &account, &skin, png).await?;
            assert_eq!(account.model, model);
            assert_eq!(account.skin, skin.image);
        }

        assert!(state.db.list::<Skin>("skin_library")?.is_empty());
        Ok(())
    }
}

async fn skin_bytes(state: &State, body: &Value) -> Result<Vec<u8>> {
    if let Some(value) = body["image"].as_str() {
        return decode_image(value);
    }
    if let Some(value) = body["path"].as_str() {
        return read_limited(absolute(value)?, 1024 * 1024);
    }
    let url = url::Url::parse(str_arg(body, "url")?)?;
    if !net::approved(&url) {
        bail!(
            "Use a supported HTTPS skin source such as textures.minecraft.net, GitHub or Modrinth."
        );
    }
    use futures::StreamExt;
    let mut stream = state
        .http()?
        .get(url)
        .send()
        .await?
        .error_for_status()?
        .bytes_stream();
    let mut bytes = Vec::new();
    while let Some(chunk) = stream.next().await {
        let chunk = chunk?;
        if bytes.len() + chunk.len() > 1024 * 1024 {
            bail!("Skin file is too large");
        }
        bytes.extend(chunk);
    }
    Ok(bytes)
}
fn local_content(state: &State, entry: &Instance) -> Result<Vec<Value>> {
    let dir = state.directory(entry)?;
    let rows = state.db.list::<content::Content>("installed_content")?;
    let mut result = vec![];
    for category in ["mod", "resourcepack", "shader", "datapack"] {
        let folder = content::directory(category)?;
        for item in files::contents(&dir.join(folder))? {
            let file = format!("{folder}/{}", field(&item, "name"));
            let info = rows
                .iter()
                .find(|r| r.instance == entry.id && r.file == file);
            let mut value=info.map(tell).transpose()?.unwrap_or_else(||json!({"id":file,"title":item["name"],"project":"","version":"","size":item["size"],"file":file,"category":category}));
            value["enabled"] = json!(!file.ends_with(".disabled"));
            result.push(value);
        }
    }
    Ok(result)
}
fn size(root: &Path) -> u64 {
    std::fs::read_dir(root)
        .into_iter()
        .flatten()
        .flatten()
        .filter_map(|entry| {
            let name = entry.file_name();
            let path = files::child(root, &name.to_string_lossy()).ok()?;
            let meta = std::fs::symlink_metadata(&path).ok()?;
            Some(if meta.is_dir() {
                size(&path)
            } else {
                meta.len()
            })
        })
        .sum()
}
fn autostart(app: &tauri::AppHandle, enabled: bool) -> Result<()> {
    let startup = app
        .path()
        .data_dir()?
        .join("Microsoft/Windows/Start Menu/Programs/Startup/Eclipe Client.cmd");
    if enabled {
        let exe = std::env::current_exe()?;
        let path = exe.to_string_lossy().replace('%', "%%");
        std::fs::write(startup, format!("@echo off\r\nstart \"\" \"{path}\"\r\n"))?;
    } else if startup.is_file() {
        std::fs::remove_file(startup)?;
    }
    Ok(())
}

#[tauri::command]
pub async fn request(
    app: tauri::AppHandle,
    window: tauri::WebviewWindow,
    state: tauri::State<'_, State>,
    action: String,
    body: Value,
) -> Result<Value, String> {
    if window.label() != "main" {
        return Err("Launcher commands are available from the main window.".into());
    }
    dispatch(&app, &state, &action, &body)
        .await
        .map_err(|error| format!("{error:#}"))
}
async fn dispatch(
    app: &tauri::AppHandle,
    state: &State,
    action: &str,
    body: &Value,
) -> Result<Value> {
    let id = field(body, "id");
    let _mutation = if matches!(
        action,
        "addInstance"
            | "editInstance"
            | "deleteInstance"
            | "duplicate"
            | "launch"
            | "repair"
            | "install"
            | "import"
            | "pack"
            | "retry"
            | "uploadContent"
            | "toggleContent"
            | "removeContent"
            | "deployDatapack"
            | "fileAction"
            | "backupLauncher"
            | "restoreLauncher"
            | "clearLogs"
            | "clearCache"
            | "favorite"
    ) {
        Some(state.mutation_lock.lock().await)
    } else {
        None
    };
    match action {
        "bootstrap" => {
            let settings = state.settings()?;
            Ok(
                json!({"version":app.package_info().version.to_string(),"settings":settings,"accounts":db::documents(&state.db,"accounts")?,
                "instances":db::documents(&state.db,"instances")?,"skins":db::documents(&state.db,"skin_library")?,
                "cosmetics":state.db.get::<Value>("equipped_cosmetics","local")?.unwrap_or(json!({})),
                "presets":db::documents(&state.db,"cosmetic_presets")?,"editor":state.db.get::<Value>("launcher_settings","skin-draft")?,
                "recentContent":db::documents(&state.db,"installed_content")?.into_iter().take(5).collect::<Vec<_>>(),
                "launchAccount":auth::launch_account(state, &settings.active_account, false)?,
                "offlineReady":matches!(auth::launch_account(state, &settings.active_account, true)?, auth::LaunchAccount::Ready),
                "microsoftConfigured":auth::client_id().is_ok()}),
            )
        }
        "microsoft" => tell(auth::sign_in(app, state).await?),
        "offline" => {
            let account = auth::offline(str_arg(body, "name")?)?;
            if state.db.get::<Account>("accounts", &account.id)?.is_some() {
                bail!("This local username already exists");
            }
            db::select_account(&state.db, &account)?;
            tell(account)
        }
        "switch" => {
            db::select_account(&state.db, &db::identity(&state.db, id)?)?;
            Ok(Value::Null)
        }
        "refresh" => tell(auth::game_session(state, id, true).await?.account),
        "renameAccount" => {
            let original = db::identity(&state.db, id)?;
            if original.kind != "offline" {
                bail!("Change your Microsoft player name through Minecraft");
            }
            let mut account = auth::offline(str_arg(body, "name")?)?;
            if account.id != id && state.db.get::<Account>("accounts", &account.id)?.is_some() {
                bail!("That local username is already in use");
            }
            account.skin = original.skin;
            account.model = original.model;
            let mut settings = state.settings()?;
            state.db.put("accounts", &account.id, &account)?;
            if settings.active_account == id {
                settings.active_account = account.id.clone();
                db::save_settings(&state.db, &settings)?;
            }
            if account.id != id {
                state.db.delete("accounts", id)?;
            }
            tell(account)
        }
        "removeAccount" | "signOut" => {
            let _guard = state.auth_lock.lock().await;
            let mut s = state.settings()?;
            let id = if action == "signOut" {
                s.active_account.clone()
            } else {
                id.into()
            };
            if !id.is_empty() && (action == "removeAccount" || body["forget"] == true) {
                let account = db::identity(&state.db, &id)?;
                if account.kind == "microsoft" {
                    auth::forget(&id)?;
                }
                state.db.delete("accounts", &id)?;
            }
            if s.active_account == id {
                s.active_account.clear();
                db::save_settings(&state.db, &s)?;
            }
            Ok(Value::Null)
        }
        "settings" => {
            let old = state.settings()?;
            let mut s: Settings = arg(body, "settings")?;
            s.active_account = old.active_account;
            if ![&s.primary, &s.secondary, &s.accent].iter().all(|v| hex(v))
                || !image_uri(&s.background)
                || !matches!(s.console_language.as_str(), "English")
            {
                bail!("Invalid appearance values");
            }
            if !(256..=131072).contains(&s.max_ram)
                || !(256..=s.max_ram).contains(&s.min_ram)
                || !(320..=16384).contains(&s.width)
                || !(200..=16384).contains(&s.height)
            {
                bail!("Invalid Java memory or resolution settings");
            }
            if !(0.0..=1.0).contains(&s.opacity)
                || !(0.0..=30.0).contains(&s.blur)
                || !(0.0..=2.0).contains(&s.animation_intensity)
                || !(0.8..=1.25).contains(&s.scale)
            {
                bail!("Invalid appearance range");
            }
            if !(1..=16).contains(&s.connections)
                || !(10..=300).contains(&s.timeout)
                || s.retries > 5
            {
                bail!("Invalid network settings");
            }
            net::client(&s)?;
            if s.start_with_windows != old.start_with_windows {
                autostart(app, s.start_with_windows)?;
            }
            db::save_settings(&state.db, &s)?;
            tell(s)
        }
        "versions" => launcher::versions(state).await,
        "loaders" => {
            tell(loaders::versions(state, str_arg(body, "game")?, str_arg(body, "loader")?).await?)
        }
        "addInstance" => tell(add(state, arg(body, "instance")?)?),
        "editInstance" => {
            let mut entry: Instance = arg(body, "instance")?;
            unused(state, &entry.id)?;
            let original = db::instance(&state.db, &entry.id)?;
            validate_instance(&mut entry)?;
            if entry.custom_directory != original.custom_directory {
                bail!("The location of an existing instance is fixed.");
            }
            entry.installed = original.installed
                && entry.version == original.version
                && entry.loader == original.loader
                && entry.loader_version == original.loader_version;
            entry.created = original.created;
            entry.last_played = original.last_played;
            entry.playtime = original.playtime;
            state.db.put("instances", &entry.id, &entry)?;
            tell(entry)
        }
        "favorite" => {
            unused(state, id)?;
            let mut v = db::instance(&state.db, id)?;
            v.favorite = !v.favorite;
            state.db.put("instances", id, &v)?;
            tell(v)
        }
        "deleteInstance" => {
            unused(state, id)?;
            let v = db::instance(&state.db, id)?;
            let path = state.directory(&v)?;
            let dest = state
                .root
                .join("backups")
                .join(format!("deleted-{}-{}", v.id, db::now()));
            std::fs::rename(&path,&dest).context("Could not move the instance to launcher backups (custom directories may be on another drive)")?;
            if let Err(err) = state.db.delete("instances", id) {
                let _ = std::fs::rename(dest, path);
                return Err(err);
            }
            for c in state
                .db
                .list::<content::Content>("installed_content")?
                .into_iter()
                .filter(|c| c.instance == id)
            {
                state.db.delete("installed_content", &c.id)?;
            }
            Ok(Value::Null)
        }
        "duplicate" => {
            unused(state, id)?;
            let entry = db::instance(&state.db, id)?;
            let next = add(
                state,
                Instance {
                    name: format!("{} Copy", entry.name),
                    custom_directory: String::new(),
                    ..entry.clone()
                },
            )?;
            let dest = state.directory(&next)?;
            if let Err(err) = content::duplicate(state, &entry, &dest) {
                let _ = std::fs::remove_dir_all(&dest);
                let _ = state.db.delete("instances", &next.id);
                return Err(err);
            }
            for mut item in state
                .db
                .list::<content::Content>("installed_content")?
                .into_iter()
                .filter(|c| c.instance == id)
            {
                item.instance = next.id.clone();
                item.id = format!("{}:{}", next.id, item.project);
                state.db.put("installed_content", &item.id, &item)?;
            }
            tell(next)
        }
        "previewImport" => content::preview(absolute(str_arg(body, "path")?)?),
        "launch" | "repair" | "install" | "import" | "pack" => {
            let label = match action {
                "import" => "Importing instance".into(),
                "pack" => "Installing Modrinth modpack".into(),
                "install" => format!("Installing content · {}", db::instance(&state.db, id)?.name),
                _ => db::instance(&state.db, id)?.name,
            };
            tell(new_job(app, state, action, body.clone(), label, id.into())?)
        }
        "stop" => {
            let stop = state
                .games
                .lock()
                .unwrap()
                .get(id)
                .cloned()
                .ok_or_else(|| anyhow!("This instance is not launching"))?;
            for job in state.jobs.lock().unwrap().values() {
                if job.snapshot().instance == id && job.snapshot().status != "running" {
                    job.cancel.store(true, Ordering::Relaxed);
                }
            }
            stop.send(true)
                .map_err(|_| anyhow!("The game has already exited"))?;
            Ok(Value::Null)
        }
        "downloads" => {
            let jobs = state.jobs.lock().unwrap();
            let mut rows: Vec<Progress> = state.db.list("download_history")?;
            for row in &mut rows {
                if let Some(job) = jobs.get(&row.id) {
                    *row = job.snapshot();
                    if job.paused.load(Ordering::Relaxed) {
                        row.status = "paused".into();
                    }
                } else if !matches!(row.status.as_str(), "completed" | "failed" | "cancelled") {
                    row.status = "failed".into();
                    row.error = "Interrupted when the launcher closed".into();
                }
            }
            tell(rows)
        }
        "retry" => {
            let prev: Value = state
                .db
                .get("launcher_settings", &format!("job:{id}"))?
                .ok_or_else(|| anyhow!("Retry details are not available"))?;
            let row: Progress = state
                .db
                .get("download_history", id)?
                .ok_or_else(|| anyhow!("Download no longer exists"))?;
            tell(new_job(
                app,
                state,
                field(&prev, "action"),
                prev["body"].clone(),
                row.label,
                row.instance,
            )?)
        }
        "pause" | "resume" | "cancel" => {
            let jobs = state.jobs.lock().unwrap();
            let job = jobs
                .get(id)
                .ok_or_else(|| anyhow!("The task has already finished"))?;
            if job.snapshot().status == "running" {
                bail!("Use Stop Game to close Minecraft");
            }
            if action == "cancel" {
                job.cancel.store(true, Ordering::Relaxed);
            } else {
                job.paused.store(action == "pause", Ordering::Relaxed);
            }
            Ok(Value::Null)
        }
        "clearDownloads" => {
            let jobs = state.jobs.lock().unwrap();
            for row in state.db.list::<Progress>("download_history")? {
                if !jobs.contains_key(&row.id) {
                    state.db.delete("download_history", &row.id)?;
                    state
                        .db
                        .delete("launcher_settings", &format!("job:{}", row.id))?;
                }
            }
            Ok(Value::Null)
        }
        "search" => content::search(state, arg(body, "search")?).await,
        "project" => content::project(state, id).await,
        "projectVersions" => {
            let entry = body["instance"]
                .as_str()
                .filter(|id| !id.is_empty())
                .map(|id| db::instance(&state.db, id))
                .transpose()?;
            tell(content::versions(state, id, entry.as_ref(), field(body, "category")).await?)
        }
        "installPlan" => tell(
            content::plan(
                state,
                &db::instance(&state.db, id)?,
                str_arg(body, "project")?,
                field(body, "version"),
            )
            .await?,
        ),
        "contents" => tell(local_content(state, &db::instance(&state.db, id)?)?),
        "deployDatapack" => {
            unused(state, id)?;
            let entry = db::instance(&state.db, id)?;
            let root = state.directory(&entry)?;
            let source = str_arg(body, "path")?;
            let world = str_arg(body, "world")?;
            if !source.starts_with("datapacks/")
                || files::safe_path(source)?.components().count() != 2
                || files::safe_path(world)?.components().count() != 1
                || source.ends_with(".disabled")
            {
                bail!("Choose an enabled data pack and a single world");
            }
            let source = files::child(&root, source)?;
            let world = files::child(&root, &format!("saves/{world}"))?;
            if !files::child(&world, "level.dat")?.is_file() {
                bail!("The selected folder is not an installed Minecraft world");
            }
            let filename = source
                .file_name()
                .and_then(|v| v.to_str())
                .ok_or_else(|| anyhow!("Invalid data pack filename"))?;
            let target = files::child(&world, &format!("datapacks/{filename}"))?;
            if target.exists() {
                bail!("This world already contains the selected data pack");
            }
            let parent = target
                .parent()
                .ok_or_else(|| anyhow!("No data pack directory"))?;
            std::fs::create_dir_all(parent)?;
            std::fs::copy(source, target)?;
            Ok(Value::Null)
        }
        "uploadContent" => {
            unused(state, id)?;
            let folder = content::directory(str_arg(body, "category")?)?;
            let source = absolute(str_arg(body, "path")?)?;
            let extension = source
                .extension()
                .and_then(|v| v.to_str())
                .unwrap_or_default()
                .to_ascii_lowercase();
            if (folder == "mods" && extension != "jar") || (folder != "mods" && extension != "zip")
            {
                bail!("Choose a JAR for mods or a ZIP for packs.");
            }
            let name = source
                .file_name()
                .and_then(|v| v.to_str())
                .ok_or_else(|| anyhow!("File has no filename"))?;
            let dest = files::child(
                &state.directory(&db::instance(&state.db, id)?)?,
                &format!("{folder}/{name}"),
            )?;
            if dest.exists() {
                bail!("A file with that name already exists.");
            }
            std::fs::create_dir_all(
                dest.parent()
                    .ok_or_else(|| anyhow!("Invalid destination"))?,
            )?;
            std::fs::copy(source, dest)?;
            Ok(Value::Null)
        }
        "toggleContent" | "removeContent" => {
            unused(state, id)?;
            let root = state.directory(&db::instance(&state.db, id)?)?;
            let path = str_arg(body, "path")?;
            if !["mods/", "resourcepacks/", "shaderpacks/", "datapacks/"]
                .iter()
                .any(|p| path.starts_with(p))
            {
                bail!("Invalid content path");
            }
            let from = files::child(&root, path)?;
            if from.is_dir() {
                bail!("Use the Files tab for directories");
            }
            let item = state
                .db
                .list::<content::Content>("installed_content")?
                .into_iter()
                .find(|c| c.instance == id && c.file == path);
            if action == "removeContent" {
                std::fs::remove_file(from)?;
                if let Some(item) = item {
                    state.db.delete("installed_content", &item.id)?;
                }
            } else {
                let to = path
                    .strip_suffix(".disabled")
                    .map(str::to_owned)
                    .unwrap_or_else(|| format!("{path}.disabled"));
                let dest = files::child(&root, &to)?;
                if dest.exists() {
                    bail!("A file with the target name already exists");
                }
                std::fs::rename(from, dest)?;
                if let Some(mut item) = item {
                    item.file = to;
                    state.db.put("installed_content", &item.id, &item)?;
                }
            }
            Ok(Value::Null)
        }
        "fileList" | "fileAction" | "instanceInfo" => instance_files(state, action, body),
        "addSkin" => {
            let (image, slim) = validate_image(&skin_bytes(state, body).await?, true)?;
            let id = Uuid::new_v4().to_string();
            let model = match body["model"].as_str() {
                Some("slim") => "slim",
                Some("default") => "default",
                _ if slim => "slim",
                _ => "default",
            };
            let row = Skin {
                id: id.clone(),
                name: name(str_arg(body, "name")?)?,
                image: image_data(&image),
                model: model.into(),
                favorite: false,
            };
            std::fs::write(state.root.join("skins").join(format!("{id}.png")), image)?;
            state.db.put("skin_library", &id, &row)?;
            tell(row)
        }
        "editSkin" | "deleteSkin" | "exportSkin" | "applySkin" => {
            let preset = if matches!(action, "applySkin" | "exportSkin") {
                built_in_skin(id)
            } else {
                None
            };
            let mut skin = match preset {
                Some(skin) => skin,
                None => state
                    .db
                    .get::<Skin>("skin_library", id)?
                    .ok_or_else(|| anyhow!("Select a library skin"))?,
            };
            match action {
                "editSkin" => {
                    if let Some(value) = body["name"].as_str() {
                        skin.name = name(value)?;
                    }
                    if let Some(value) = body["favorite"].as_bool() {
                        skin.favorite = value;
                    }
                    if let Some(value) = body["model"].as_str() {
                        if !matches!(value, "slim" | "default") {
                            bail!("Unknown skin model");
                        }
                        skin.model = value.into();
                    }
                    state.db.put("skin_library", id, &skin)?;
                }
                "deleteSkin" => {
                    state.db.delete("skin_library", id)?;
                    let _ =
                        std::fs::remove_file(state.root.join("skins").join(format!("{id}.png")));
                }
                "exportSkin" => write_new(
                    absolute(str_arg(body, "path")?)?,
                    &decode_image(&skin.image)?,
                )?,
                _ => {
                    let account = db::identity(&state.db, &state.settings()?.active_account)?;
                    auth::change_skin(state, &account, &skin, decode_image(&skin.image)?).await?;
                }
            }
            Ok(Value::Null)
        }
        "image" => {
            let (image, _) = validate_image(
                &read_limited(absolute(str_arg(body, "path")?)?, 8 * 1024 * 1024)?,
                false,
            )?;
            tell(image_data(&image))
        }
        "draft" => {
            let draft = &body["draft"];
            if !draft.is_null() {
                validate_image(&decode_image(field(draft, "image"))?, true)?;
            }
            state.db.put("launcher_settings", "skin-draft", draft)?;
            Ok(Value::Null)
        }
        "cosmetics" | "savePreset" | "deletePreset" => {
            if action == "deletePreset" {
                state.db.delete("cosmetic_presets", id)?;
                return Ok(Value::Null);
            }
            let value = &body["value"];
            if !value.is_object() || value.to_string().len() > 20000 {
                bail!("Invalid wardrobe configuration");
            }
            if action == "cosmetics" {
                state.db.put("equipped_cosmetics", "local", value)?;
            } else {
                let id = Uuid::new_v4().to_string();
                state.db.put(
                    "cosmetic_presets",
                    &id,
                    &json!({"id":id,"name":name(str_arg(body,"name")?)?,"value":value}),
                )?;
            }
            Ok(Value::Null)
        }
        "java" => tell(java::detect(state).await?),
        "storage" => {
            let paths = [
                "instances",
                "libraries",
                "assets",
                "versions",
                "runtimes",
                "cache",
                "downloads",
                "backups",
                "database",
                "skins",
                "cosmetics",
                "logs",
            ];
            Ok(Value::Object(
                paths
                    .into_iter()
                    .map(|p| (p.into(), json!(size(&state.root.join(p)))))
                    .collect(),
            ))
        }
        "clearCache" => {
            if !state.jobs.lock().unwrap().is_empty() {
                bail!("Wait for current tasks before clearing cache");
            }
            for folder in ["cache", "downloads"] {
                let root = state.root.join(folder);
                for path in std::fs::read_dir(&root)? {
                    let item = path?;
                    let path = files::child(&root, &item.file_name().to_string_lossy())?;
                    if path.is_dir() {
                        std::fs::remove_dir_all(path)?;
                    } else {
                        std::fs::remove_file(path)?;
                    }
                }
            }
            Ok(Value::Null)
        }
        "openRoot" => {
            open::that_detached(&state.root)?;
            Ok(Value::Null)
        }
        "backupLauncher" | "restoreLauncher" | "clearLogs" => {
            let operation = action.to_owned();
            let resource = field(
                body,
                if action == "backupLauncher" {
                    "destination"
                } else {
                    "source"
                },
            );
            let path = if action == "clearLogs" {
                None
            } else {
                Some(absolute(resource)?.to_path_buf())
            };
            let app = app.clone();
            tokio::task::spawn_blocking(move || {
                let state = app.state::<State>();
                match (operation.as_str(), path) {
                    ("backupLauncher", Some(path)) => crate::backup::backup(&state, &path),
                    ("restoreLauncher", Some(path)) => crate::backup::restore(&state, &path),
                    _ => crate::backup::clear_logs(&state),
                }
            })
            .await??;
            Ok(Value::Null)
        }
        "external" => {
            let url = url::Url::parse(str_arg(body, "url")?)?;
            if !matches!(url.scheme(), "https")
                || url.host().is_none()
                || !url.username().is_empty()
                || url.password().is_some()
            {
                bail!("Open a valid HTTPS address");
            }
            open::that_detached(url.as_str())?;
            Ok(Value::Null)
        }
        "updateConfigured" => Ok(json!(crate::signed_updates(app.config()))),
        "ensureUpdateIdle" => {
            if !state.jobs.lock().unwrap().is_empty() {
                bail!("Close Minecraft and finish active launcher tasks before updating.");
            }
            Ok(Value::Null)
        }
        _ => bail!("Unknown launcher operation"),
    }
}
fn instance_files(state: &State, action: &str, body: &Value) -> Result<Value> {
    let id = str_arg(body, "id")?;
    let entry = db::instance(&state.db, id)?;
    let root = state.directory(&entry)?;
    let rel = field(body, "path");
    let path = if rel.is_empty() {
        root.clone()
    } else {
        files::child(&root, rel)?
    };
    if action == "instanceInfo" {
        return Ok(
            json!({"directory":root,"size":size(&root),"content":local_content(state,&entry)?.len()}),
        );
    }
    if action == "fileList" {
        return tell(files::contents(&path)?);
    }
    let operation = str_arg(body, "operation")?;
    if matches!(
        operation,
        "delete" | "rename" | "create" | "upload" | "restore" | "backup" | "exportInstance"
    ) {
        unused(state, id)?;
    }
    if rel.starts_with(".eclipe-instance") && !matches!(operation, "path") {
        bail!("The instance ownership marker is managed by Eclipe");
    }
    match operation {
        "open" => {
            if path.is_file() {
                open::that_detached(
                    path.parent()
                        .ok_or_else(|| anyhow!("No containing folder"))?,
                )?;
            } else {
                open::that_detached(&path)?;
            }
        }
        "path" => return tell(path),
        "text" => {
            return tell(
                String::from_utf8_lossy(&read_limited(&path, 8 * 1024 * 1024)?).into_owned(),
            )
        }
        "image" => {
            let (image, _) = validate_image(&read_limited(&path, 12 * 1024 * 1024)?, false)?;
            return tell(image_data(&image));
        }
        "delete" => {
            if rel.is_empty() {
                bail!("Delete instances from their management page");
            }
            if path.is_dir() {
                std::fs::remove_dir_all(&path)?;
            } else {
                std::fs::remove_file(&path)?;
            }
        }
        "rename" | "create" => {
            if operation == "rename" && rel.is_empty() {
                bail!("Rename instances from their management page");
            }
            let name = str_arg(body, "name")?;
            if files::safe_path(name)?.components().count() != 1 || name.starts_with(".eclipe") {
                bail!("Choose a single filename");
            }
            let parent = if operation == "rename" {
                path.parent().ok_or_else(|| anyhow!("Cannot rename root"))?
            } else {
                &path
            };
            let dest = files::child(parent, name)?;
            if dest.exists() {
                bail!("The target name already exists");
            }
            if operation == "rename" {
                std::fs::rename(&path, &dest)?;
            } else {
                std::fs::create_dir(dest)?;
            }
        }
        "upload" => {
            let source = absolute(str_arg(body, "source")?)?;
            let name = source
                .file_name()
                .and_then(|v| v.to_str())
                .ok_or_else(|| anyhow!("Missing file name"))?;
            if name.starts_with(".eclipe") {
                bail!("Reserved launcher filename");
            }
            let dest = files::child(&path, name)?;
            if dest.exists() {
                bail!("The destination file already exists");
            }
            std::fs::copy(source, dest)?;
        }
        "save" => write_new(
            absolute(str_arg(body, "destination")?)?,
            &read_limited(&path, 64 * 1024 * 1024)?,
        )?,
        "backup" | "exportInstance" => {
            let backup = body["destination"]
                .as_str()
                .map(absolute)
                .transpose()?
                .map(Path::to_path_buf)
                .unwrap_or_else(|| {
                    state
                        .root
                        .join("backups")
                        .join(format!("{}-{}.zip", entry.id, Uuid::new_v4()))
                });
            if backup.exists() || backup.starts_with(&path) {
                bail!("Choose a new ZIP location outside the source folder");
            }
            if operation == "exportInstance" {
                let marker = root.join("eclipe-instance.json");
                if marker.exists() {
                    bail!("The instance already contains a file named eclipe-instance.json");
                }
                std::fs::write(&marker, serde_json::to_vec(&entry)?)?;
                let result = files::pack(&root, &backup);
                let _ = std::fs::remove_file(marker);
                result?;
            } else {
                files::pack(&path, &backup)?;
            }
            return tell(backup);
        }
        "restore" => {
            let source = absolute(str_arg(body, "source")?)?;
            let name = str_arg(body, "name")?;
            if files::safe_path(name)?.components().count() != 1 {
                bail!("Choose one new world folder name");
            }
            let dest = files::child(&path, name)?;
            if dest.exists() {
                bail!("A folder with that name already exists");
            }
            let stage = path.join(format!(".restore-{}", Uuid::new_v4()));
            std::fs::create_dir_all(&stage)?;
            let result = files::extract(source, &stage, None, &[])
                .and_then(|_| Ok(std::fs::rename(&stage, &dest)?));
            if result.is_err() {
                let _ = std::fs::remove_dir_all(stage);
            }
            result?;
        }
        _ => bail!("Unsupported file operation"),
    }
    Ok(Value::Null)
}
