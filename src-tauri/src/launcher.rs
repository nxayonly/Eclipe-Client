use crate::{
    auth,
    db::{self, Instance},
    files, game_menu, java, loaders,
    net::{self, FileSpec, Job},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use serde_json::{json, Value};
use std::{
    collections::{HashMap, HashSet},
    path::{Path, PathBuf},
    process::Stdio,
    sync::Arc,
    time::Instant,
};
use tauri::{Emitter, Manager};
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};

pub fn rules(value: &Value, features: &HashMap<&str, bool>) -> bool {
    let Some(rules) = value.as_array() else {
        return true;
    };
    let mut allowed = false;
    for rule in rules {
        let os = &rule["os"];
        if os["name"].as_str().is_some_and(|x| x != "windows") {
            continue;
        }
        if os["arch"]
            .as_str()
            .is_some_and(|x| !matches!(x, "x86_64" | "amd64" | "x64"))
        {
            continue;
        }
        if os["version"]
            .as_str()
            .is_some_and(|p| !windows_version_matches(p))
        {
            continue;
        }
        if rule["features"].as_object().is_some_and(|map| {
            map.iter().any(|(k, v)| {
                features.get(k.as_str()).copied().unwrap_or(false)
                    != v.as_bool().unwrap_or_default()
            })
        }) {
            continue;
        }
        allowed = rule["action"] == "allow";
    }
    allowed
}
fn windows_version_matches(pattern: &str) -> bool {
    use std::sync::OnceLock;
    static BUILD: OnceLock<String> = OnceLock::new();
    let version = BUILD.get_or_init(|| {
        let comspec = std::env::var_os("SystemRoot")
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("C:/Windows"))
            .join("System32/cmd.exe");
        let mut cmd = std::process::Command::new(comspec);
        #[cfg(windows)]
        {
            use std::os::windows::process::CommandExt;
            cmd.creation_flags(0x08000000);
        }
        cmd.args(["/d", "/c", "ver"])
            .output()
            .ok()
            .and_then(|out| {
                let text = String::from_utf8_lossy(&out.stdout);
                text.split(|c: char| !(c.is_ascii_digit() || c == '.'))
                    .find(|s| s.contains('.') && s.bytes().any(|v| v.is_ascii_digit()))
                    .map(str::to_owned)
            })
            .unwrap_or_else(|| "10.0".into())
    });
    regex::Regex::new(pattern).is_ok_and(|r| r.is_match(version))
}
fn argument_values(values: &Value, features: &HashMap<&str, bool>) -> Vec<String> {
    let mut result = Vec::new();
    for arg in values.as_array().into_iter().flatten() {
        if let Some(arg) = arg.as_str() {
            result.push(arg.into());
        } else if rules(&arg["rules"], features) {
            match &arg["value"] {
                Value::String(s) => result.push(s.clone()),
                Value::Array(a) => {
                    result.extend(a.iter().filter_map(Value::as_str).map(str::to_owned))
                }
                _ => {}
            }
        }
    }
    result
}
fn substitute(arg: &str, values: &HashMap<&str, String>) -> Result<String> {
    let mut remainder = arg;
    let mut output = String::new();
    while let Some((before, tail)) = remainder.split_once("${") {
        output.push_str(before);
        let (key, next) = tail
            .split_once('}')
            .ok_or_else(|| anyhow!("Malformed launch argument"))?;
        let value = values.get(key).ok_or_else(|| {
            anyhow!("This Minecraft build requires an unsupported launch property: {key}")
        })?;
        output.push_str(value);
        remainder = next;
    }
    output.push_str(remainder);
    Ok(output)
}

pub async fn versions(state: &State) -> Result<Value> {
    net::cached(state, net::MANIFEST, 3600).await
}
async fn metadata(state: &State, version: &str, job: &Job) -> Result<Value> {
    loaders::token(version)?;
    let manifest = net::cached_for_job(state, net::MANIFEST, 3600, job).await?;
    let version = manifest["versions"]
        .as_array()
        .and_then(|versions| versions.iter().find(|entry| entry["id"] == version))
        .ok_or_else(|| anyhow!("This version is missing from the official Minecraft manifest"))?;
    let path = files::child(
        &state.root.join("versions"),
        &format!("{0}/{0}.json", version["id"].as_str().unwrap_or_default()),
    )?;
    net::fetch(state, &net::spec(version, path.clone())?, job).await?;
    Ok(serde_json::from_slice(&tokio::fs::read(path).await?)?)
}
fn merge_libraries(base: &Value, loader: &Value) -> Vec<Value> {
    let mut keys = HashSet::new();
    let mut output = Vec::new();
    for entry in loader["libraries"]
        .as_array()
        .into_iter()
        .flatten()
        .chain(base["libraries"].as_array().into_iter().flatten())
    {
        let key = loaders::dedup_key(entry["name"].as_str().unwrap_or_default());
        if rules(&entry["rules"], &HashMap::new()) && keys.insert(key) {
            output.push(entry.clone());
        }
    }
    output
}
async fn libraries(
    state: &State,
    entries: &[Value],
    job: &Job,
) -> Result<(Vec<PathBuf>, Vec<(PathBuf, Vec<String>)>)> {
    let dir = state.root.join("libraries");
    let mut downloads = HashMap::new();
    let mut classpath = Vec::new();
    let mut natives = Vec::new();
    for item in entries {
        let coord = item["name"]
            .as_str()
            .ok_or_else(|| anyhow!("Library has no coordinate"))?;
        let download = &item["downloads"]["artifact"];
        if let Some(classifier) = item["natives"]["windows"].as_str() {
            let classifier = classifier.replace("${arch}", "64");
            let classifier_spec = &item["downloads"]["classifiers"][&classifier];
            let path = classifier_spec["path"]
                .as_str()
                .map(str::to_owned)
                .map(Ok)
                .unwrap_or_else(|| loaders::coordinate(&format!("{coord}:{classifier}")))?;
            let path = files::child(&dir, &path)?;
            let mut spec = net::spec(classifier_spec, path.clone()).unwrap_or_else(|_| FileSpec {
                url: format!(
                    "https://libraries.minecraft.net/{}",
                    path.strip_prefix(&dir)
                        .unwrap_or(&path)
                        .to_string_lossy()
                        .replace('\\', "/")
                ),
                path: path.clone(),
                size: 0,
                hash: String::new(),
            });
            if !job.offline && spec.hash.is_empty() && !path.is_file() {
                spec.hash = artifact_hash(state, &spec.url).await?;
            }
            downloads.insert(path.clone(), spec);
            let excluded = item["extract"]["exclude"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
                .map(str::to_owned)
                .collect();
            natives.push((path, excluded));
        }
        if !download.is_null() || item["natives"].is_null() || item["downloads"].is_null() {
            let rel = match download["path"].as_str() {
                Some(path) => path.to_owned(),
                None => loaders::coordinate(coord)?,
            };
            let path = files::child(&dir, &rel)?;
            let mut spec = if let Ok(spec) = net::spec(download, path.clone()) {
                spec
            } else {
                let base = item["url"]
                    .as_str()
                    .unwrap_or("https://libraries.minecraft.net/");
                FileSpec {
                    url: format!("{}/{rel}", base.trim_end_matches('/')),
                    path: path.clone(),
                    size: download["size"].as_u64().unwrap_or_default(),
                    hash: download["sha1"].as_str().unwrap_or_default().into(),
                }
            };
            if spec.url.is_empty() && item["downloads"]["artifact"]["url"] == "" {
                if !path.is_file() {
                    continue;
                }
            } else {
                if !job.offline && spec.hash.is_empty() && !path.is_file() {
                    spec.hash = artifact_hash(state, &spec.url).await?;
                }
                downloads.insert(path.clone(), spec);
            }
            classpath.push(path);
        }
    }
    net::batch(
        state,
        downloads.into_values().collect(),
        job,
        "Downloading libraries and natives",
    )
    .await?;
    Ok((classpath, natives))
}
async fn artifact_hash(state: &State, url: &str) -> Result<String> {
    let url = url::Url::parse(&format!("{url}.sha1"))?;
    if !net::approved(&url) {
        bail!("Untrusted library origin");
    }
    let checksum = state
        .http()?
        .get(url)
        .send()
        .await?
        .error_for_status()?
        .text()
        .await?;
    let hash = checksum.split_whitespace().next().unwrap_or_default();
    if hash.len() != 40 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
        bail!("Invalid Maven checksum");
    }
    Ok(hash.into())
}
async fn assets(state: &State, profile: &Value, game: &Path, job: &Job) -> Result<String> {
    let desc = &profile["assetIndex"];
    let index = desc["id"]
        .as_str()
        .or_else(|| profile["assets"].as_str())
        .unwrap_or("legacy");
    loaders::token(index)?;
    if desc.is_null() {
        return Ok(index.into());
    }
    let dir = state.root.join("assets");
    let path = dir.join("indexes").join(format!("{index}.json"));
    net::fetch(state, &net::spec(desc, path.clone())?, job).await?;
    let data: Value = serde_json::from_slice(&tokio::fs::read(path).await?)?;
    let objects = data["objects"]
        .as_object()
        .ok_or_else(|| anyhow!("Invalid Minecraft asset index"))?;
    let mut downloads = HashMap::new();
    for obj in objects.values() {
        let hash = obj["hash"]
            .as_str()
            .filter(|h| h.len() == 40 && h.bytes().all(|b| b.is_ascii_hexdigit()))
            .ok_or_else(|| anyhow!("Invalid Minecraft asset hash"))?;
        let path = format!("{}/{hash}", &hash[..2]);
        downloads.entry(hash).or_insert_with(|| FileSpec {
            path: dir.join("objects").join(&path),
            url: format!("https://resources.download.minecraft.net/{path}"),
            hash: hash.into(),
            size: obj["size"].as_u64().unwrap_or_default(),
        });
    }
    net::batch(
        state,
        downloads.into_values().collect(),
        job,
        "Downloading Minecraft assets",
    )
    .await?;
    let mut roots = Vec::new();
    if data["virtual"] == true {
        roots.push(dir.join("virtual").join(index));
    }
    if data["map_to_resources"] == true {
        roots.push(game.join("resources"));
    }
    for root in roots {
        for (name, obj) in objects {
            let hash = obj["hash"].as_str().unwrap_or_default();
            let dest = files::child(&root, name)?;
            let original = dir.join("objects").join(&hash[..2]).join(hash);
            if let Some(parent) = dest.parent() {
                tokio::fs::create_dir_all(parent).await?;
            }
            if !net::verify(&dest, obj["size"].as_u64().unwrap_or_default(), hash).await? {
                tokio::fs::copy(&original, &dest).await?;
            }
        }
    }
    Ok(index.into())
}
pub struct Prepared {
    pub java: PathBuf,
    pub client: PathBuf,
    pub base: Value,
    pub loader: Value,
    pub game: PathBuf,
    pub native_dir: PathBuf,
    pub classpath: Vec<PathBuf>,
    pub index: String,
    pub logging: Option<String>,
}
pub async fn prepare(state: &State, instance: &Instance, job: &Job) -> Result<Prepared> {
    let _engine = state.engine_lock.lock().await;
    job.ready().await?;
    job.phase("checking", "Checking Minecraft installation", 0);
    let game = state.directory(instance)?;
    for name in [
        "mods",
        "resourcepacks",
        "shaderpacks",
        "saves",
        "screenshots",
        "config",
        "logs",
        "datapacks",
    ] {
        std::fs::create_dir_all(files::child(&game, name)?)?;
    }
    let base = metadata(state, &instance.version, job).await?;
    let java = java::select(state, instance, &base, job).await?;
    let client = state
        .root
        .join("versions")
        .join(&instance.version)
        .join(format!("{}.jar", instance.version));
    let client_spec = net::spec(&base["downloads"]["client"], client.clone())?;
    net::batch(
        state,
        vec![client_spec],
        job,
        "Downloading Minecraft client",
    )
    .await?;
    let loader = loaders::profile(state, instance, job).await?;
    if let Some((archive, installer)) = loader.installer.as_ref().filter(|_| !job.offline) {
        loaders::embedded_libs(state, archive, installer)?;
        if let Some(items) = installer["libraries"].as_array() {
            let entries: Vec<_> = items
                .iter()
                .filter(|i| i["downloads"]["artifact"]["url"] != "")
                .cloned()
                .collect();
            libraries(state, &entries, job).await?;
        }
        loaders::processors(state, &java, &client, archive, installer, job).await?;
    }
    let entries = merge_libraries(&base, &loader.metadata);
    let (classpath, natives) = libraries(state, &entries, job).await?;
    let native_dir = files::child(&game, ".eclipe/natives")?;
    std::fs::create_dir_all(&native_dir)?;
    for (path, mut excluded) in natives {
        excluded.push("META-INF/".into());
        files::extract(&path, &native_dir, None, &excluded)?;
    }
    let index = assets(state, &base, &game, job).await?;
    let logging = if let (Some(id), Some(argument)) = (
        base["logging"]["client"]["file"]["id"].as_str(),
        base["logging"]["client"]["argument"].as_str(),
    ) {
        let path = files::child(&state.root.join("assets/log_configs"), id)?;
        net::fetch(
            state,
            &net::spec(&base["logging"]["client"]["file"], path.clone())?,
            job,
        )
        .await?;
        Some(argument.replace("${path}", &path.to_string_lossy()))
    } else {
        None
    };
    Ok(Prepared {
        java,
        client,
        base,
        loader: loader.metadata,
        // Java and native libraries can reject Windows verbatim paths.
        game: dunce::simplified(&game).to_path_buf(),
        native_dir: dunce::simplified(&native_dir).to_path_buf(),
        classpath,
        index,
        logging,
    })
}
fn arguments(
    state: &State,
    instance: &Instance,
    prepared: &Prepared,
    session: &auth::GameSession,
) -> Result<Vec<String>> {
    let account = &session.account;
    let settings = state.settings()?;
    let assets = state.root.join("assets");
    let libraries = state.root.join("libraries");
    let custom_resolution = true;
    let features = HashMap::from([("has_custom_resolution", custom_resolution)]);
    let classpath = std::env::join_paths(prepared.classpath.iter().chain([&prepared.client]))?;
    let ty = prepared.base["type"].as_str().unwrap_or("release");
    let id = prepared.loader["id"].as_str().unwrap_or(&instance.version);
    let width = if instance.width > 0 {
        instance.width
    } else {
        settings.width
    };
    let height = if instance.height > 0 {
        instance.height
    } else {
        settings.height
    };
    let min = if instance.min_ram > 0 {
        instance.min_ram
    } else {
        settings.min_ram
    };
    let max = if instance.max_ram > 0 {
        instance.max_ram
    } else {
        settings.max_ram
    };
    if !(256..=131072).contains(&max) || !(256..=max).contains(&min) {
        bail!("RAM settings are invalid");
    }
    let game_assets = assets.join("virtual").join(&prepared.index);
    let legacy_session = if session.offline {
        "0".into()
    } else {
        format!("token:{}:{}", session.ticket, account.id)
    };
    let vars = HashMap::from([
        ("auth_player_name", account.name.clone()),
        ("auth_uuid", account.id.clone()),
        ("auth_access_token", session.ticket.clone()),
        ("auth_session", legacy_session),
        ("auth_xuid", session.xuid.clone()),
        ("clientid", session.client_id.clone()),
        (
            "user_type",
            if account.kind == "offline" {
                "legacy".into()
            } else {
                "msa".into()
            },
        ),
        ("user_properties", "{}".into()),
        ("version_name", id.into()),
        ("version_type", ty.into()),
        ("assets_index_name", prepared.index.clone()),
        (
            "game_directory",
            prepared.game.to_string_lossy().into_owned(),
        ),
        ("assets_root", assets.to_string_lossy().into_owned()),
        (
            "game_assets",
            (if game_assets.is_dir() {
                game_assets
            } else {
                assets
            })
            .to_string_lossy()
            .into_owned(),
        ),
        (
            "natives_directory",
            prepared.native_dir.to_string_lossy().into_owned(),
        ),
        ("classpath", classpath.to_string_lossy().into_owned()),
        ("classpath_separator", ";".into()),
        (
            "library_directory",
            libraries.to_string_lossy().into_owned(),
        ),
        ("launcher_name", "EclipeClient".into()),
        ("launcher_version", env!("CARGO_PKG_VERSION").into()),
        ("resolution_width", width.to_string()),
        ("resolution_height", height.to_string()),
    ]);
    let mut args = vec![format!("-Xms{min}M"), format!("-Xmx{max}M")];
    let jvm = if instance.jvm.is_empty() {
        &settings.jvm
    } else {
        &instance.jvm
    };
    if jvm.trim().is_empty() {
        args.extend([
            "-XX:+UnlockExperimentalVMOptions".into(),
            "-XX:+UseG1GC".into(),
            "-XX:G1NewSizePercent=20".into(),
            "-XX:G1ReservePercent=20".into(),
            "-XX:MaxGCPauseMillis=25".into(),
            "-XX:G1HeapRegionSize=32M".into(),
            "-XX:+ParallelRefProcEnabled".into(),
            "-XX:+PerfDisableSharedMem".into(),
        ]);
    } else {
        args.extend(shell_words::split(jvm).context("Invalid JVM arguments")?);
    }
    let mut jvm_args = argument_values(&prepared.base["arguments"]["jvm"], &features);
    if jvm_args.is_empty() {
        jvm_args.extend([
            "-Djava.library.path=${natives_directory}".into(),
            "-cp".into(),
            "${classpath}".into(),
        ]);
    }
    jvm_args.extend(argument_values(
        &prepared.loader["arguments"]["jvm"],
        &features,
    ));
    for arg in jvm_args {
        args.push(substitute(&arg, &vars)?);
    }
    if let Some(logging) = &prepared.logging {
        args.push(logging.clone());
    }
    let main = prepared.loader["mainClass"]
        .as_str()
        .or_else(|| prepared.base["mainClass"].as_str())
        .ok_or_else(|| anyhow!("Minecraft metadata contains no main class"))?;
    args.push(main.into());
    let legacy = prepared.loader["minecraftArguments"]
        .as_str()
        .or_else(|| prepared.base["minecraftArguments"].as_str());
    let mut game = if let Some(legacy) = legacy {
        shell_words::split(legacy)?
    } else {
        argument_values(&prepared.base["arguments"]["game"], &features)
    };
    game.extend(argument_values(
        &prepared.loader["arguments"]["game"],
        &features,
    ));
    if legacy.is_some() {
        game.extend([
            "--width".into(),
            width.to_string(),
            "--height".into(),
            height.to_string(),
        ]);
    }
    for arg in game {
        args.push(substitute(&arg, &vars)?);
    }
    if instance.fullscreen.unwrap_or(settings.fullscreen) {
        args.extend(["--fullscreen".into(), "true".into()]);
    }
    Ok(args)
}
const ECLIPE_GUI_PACK_NAME: &str = "eclipe-eclipse-ui.zip";
const ECLIPE_GUI_PACK_ID: &str = "file/eclipe-eclipse-ui.zip";
const ECLIPE_GUI_PACK: &[u8] = include_bytes!("../resources/eclipe-eclipse-ui.zip");

fn apply_eclipe_gui_pack(game: &Path) -> Result<()> {
    let packs_dir = game.join("resourcepacks");
    std::fs::create_dir_all(&packs_dir)?;
    let pack_path = packs_dir.join(ECLIPE_GUI_PACK_NAME);
    let needs_write = std::fs::metadata(&pack_path)
        .map(|m| m.len() != ECLIPE_GUI_PACK.len() as u64)
        .unwrap_or(true);
    if needs_write {
        std::fs::write(&pack_path, ECLIPE_GUI_PACK)
            .context("Could not install the Eclipe GUI resource pack")?;
    }
    let options_path = game.join("options.txt");
    let content = std::fs::read_to_string(&options_path).unwrap_or_default();
    let mut found = false;
    let mut lines: Vec<String> = content
        .lines()
        .map(|line| {
            if let Some(rest) = line.strip_prefix("resourcePacks:") {
                found = true;
                if let Ok(mut list) = serde_json::from_str::<Vec<String>>(rest.trim()) {
                    if !list.iter().any(|item| item == ECLIPE_GUI_PACK_ID) {
                        list.push(ECLIPE_GUI_PACK_ID.to_owned());
                    }
                    return format!(
                        "resourcePacks:{}",
                        serde_json::to_string(&list).unwrap_or_else(|_| rest.to_owned())
                    );
                }
            }
            line.to_owned()
        })
        .collect();
    if !found {
        lines.push(format!(
            "resourcePacks:{}",
            serde_json::to_string(&vec!["vanilla", ECLIPE_GUI_PACK_ID])?
        ));
    }
    std::fs::write(&options_path, format!("{}\n", lines.join("\n")))
        .context("Could not update options.txt for the Eclipe GUI pack")?;
    Ok(())
}

fn apply_low_pc_boost(game: &Path) -> Result<()> {
    let options_path = game.join("options.txt");
    let content = std::fs::read_to_string(&options_path).unwrap_or_default();
    let overrides: [(&str, &str); 12] = [
        ("renderDistance", "4"),
        ("simulationDistance", "4"),
        ("enableVsync", "false"),
        ("maxFps", "260"),
        ("graphicsMode", "0"),
        ("fancyGraphics", "false"),
        ("ao", "0"),
        ("particles", "2"),
        ("renderClouds", "\"false\""),
        ("entityShadows", "false"),
        ("biomeBlendRadius", "0"),
        ("mipmapLevels", "0"),
    ];
    let mut seen = HashSet::new();
    let mut lines: Vec<String> = content
        .lines()
        .map(|line| {
            if let Some((key, _)) = line.split_once(':') {
                if let Some((_, val)) = overrides.iter().find(|(k, _)| *k == key) {
                    seen.insert(key);
                    return format!("{key}:{val}");
                }
            }
            line.to_owned()
        })
        .collect();
    for (key, val) in overrides {
        if !seen.contains(key) {
            lines.push(format!("{key}:{val}"));
        }
    }
    std::fs::write(&options_path, format!("{}\n", lines.join("\n")))
        .context("Could not apply Low-PC FPS Boost to options.txt")?;
    Ok(())
}

async fn launch_game(
    app: &tauri::AppHandle,
    state: &State,
    instance: &mut Instance,
    prepared: &Prepared,
    job: &Job,
    session: auth::GameSession,
    mut stop: tokio::sync::watch::Receiver<bool>,
) -> Result<()> {
    apply_eclipe_gui_pack(&prepared.game)?;
    if state.settings()?.low_performance {
        apply_low_pc_boost(&prepared.game)?;
    }
    let mut args = arguments(state, instance, prepared, &session)?;
    let _menu = if game_menu::supported(instance) {
        Some(game_menu::MenuLaunch::prepare(
            state,
            &prepared.game,
            &session,
            &mut args,
        )?)
    } else {
        None
    };
    let ticket = session.ticket;
    let log_root = files::child(&prepared.game, ".eclipe")?;
    std::fs::create_dir_all(&log_root)?;
    let log = tokio::fs::File::create(log_root.join("console.log")).await?;
    job.ready().await?;
    if *stop.borrow() {
        bail!("Launch cancelled");
    }
    job.phase("launching", "Starting Minecraft", 0);
    let mut child = java::command(&prepared.java)
        .args(args)
        .current_dir(&prepared.game)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .kill_on_drop(true)
        .spawn()
        .context("Java could not start Minecraft")?;
    let pid = child.id().unwrap_or_default();
    let started = Instant::now();
    let settings = state.settings()?;
    let _ = app.emit("game-process", json!({"id":instance.id,"pid":pid}));
    job.phase("running", &format!("Minecraft is running · PID {pid}"), 0);
    instance.last_played = db::now();
    state.db.put("instances", &instance.id, instance)?;
    if settings.hide_game {
        if let Some(w) = app.get_webview_window("main") {
            let _ = w.hide();
        }
    }
    let out = BufReader::new(
        child
            .stdout
            .take()
            .ok_or_else(|| anyhow!("Minecraft output is unavailable"))?,
    );
    let err = BufReader::new(
        child
            .stderr
            .take()
            .ok_or_else(|| anyhow!("Minecraft error output is unavailable"))?,
    );
    let logger = Arc::new(tokio::sync::Mutex::new(log));
    let (a, b) = (
        tokio::spawn(stream_log(
            out,
            logger.clone(),
            app.clone(),
            instance.id.clone(),
            ticket.clone(),
        )),
        tokio::spawn(stream_log(
            err,
            logger,
            app.clone(),
            instance.id.clone(),
            ticket,
        )),
    );
    let mut stopped = false;
    let outcome = tokio::select! {
        status = child.wait() => status,
        _ = stop.changed() => { stopped = true; let _ = child.start_kill(); child.wait().await },
    };
    if settings.hide_game && settings.restore_game {
        crate::show_window(app);
    }
    let _ = tokio::time::timeout(std::time::Duration::from_secs(2), async {
        let _ = tokio::join!(a, b);
    })
    .await;
    instance.playtime += started.elapsed().as_secs();
    state.db.put("instances", &instance.id, instance)?;
    state.db.put(
        "playtime_statistics",
        &instance.id,
        &json!({"id":instance.id,"seconds":instance.playtime,"lastPlayed":instance.last_played}),
    )?;
    let status = outcome?;
    let _ = app.emit(
        "game-process",
        json!({"id":instance.id,"pid":null,"exitCode":status.code()}),
    );
    if !stopped && !status.success() {
        bail!(
            "Minecraft exited with {}. Open the instance Logs tab for details.",
            status
        );
    }
    Ok(())
}
fn sanitize(line: &str, ticket: &str) -> String {
    if ticket.len() < 10 {
        line.into()
    } else {
        line.replace(ticket, "[redacted]")
    }
}
async fn stream_log<R: tokio::io::AsyncRead + Unpin>(
    reader: BufReader<R>,
    logger: Arc<tokio::sync::Mutex<tokio::fs::File>>,
    app: tauri::AppHandle,
    id: String,
    ticket: String,
) {
    let mut lines = reader.lines();
    while let Ok(Some(line)) = lines.next_line().await {
        let redacted = sanitize(&line, &ticket);
        {
            let mut lock = logger.lock().await;
            let _ = lock.write_all(redacted.as_bytes()).await;
            let _ = lock.write_all(b"\n").await;
        }
        let _ = app.emit("game-log", json!({"id":id,"line":redacted}));
    }
}
fn has_flashback_mod(mods_dir: &Path) -> bool {
    std::fs::read_dir(mods_dir)
        .ok()
        .into_iter()
        .flatten()
        .filter_map(Result::ok)
        .any(|entry| {
            let name = entry.file_name().to_string_lossy().to_ascii_lowercase();
            name.contains("flashback") && (name.ends_with(".jar") || name.ends_with(".jar.disabled"))
        })
}

async fn ensure_flashback(state: &State, entry: &Instance, job: &Job) {
    if entry.loader != "fabric" || job.offline {
        return;
    }
    let Ok(game) = state.directory(entry) else {
        return;
    };
    if has_flashback_mod(&game.join("mods")) {
        return;
    }
    let _ = crate::content::install(state, entry, "4das1Fjq", "", job).await;
}

pub async fn run(
    app: &tauri::AppHandle,
    state: &State,
    instance: &str,
    job: &Job,
    launch: Option<(String, tokio::sync::watch::Receiver<bool>)>,
) -> Result<()> {
    let mut entry = db::instance(&state.db, instance)?;
    let game = if let Some((account_id, stop)) = launch {
        job.phase("checking", "Checking Minecraft account", 0);
        let session = if job.offline {
            auth::offline_session(state, &account_id)?
        } else {
            auth::game_session(state, &account_id, false).await?
        };
        Some((session, stop))
    } else {
        None
    };
    let prepared = prepare(state, &entry, job).await?;
    entry.installed = true;
    state.db.put("instances", &entry.id, &entry)?;
    if game.is_some() {
        ensure_flashback(state, &entry, job).await;
    }
    if let Some((mut session, stop)) = game {
        auth::launch_account(state, &session.account.id, session.offline)?.ensure_ready()?;
        if session.needs_refresh() {
            job.phase("checking", "Refreshing Minecraft session", 0);
            session = auth::game_session(state, &session.account.id, false).await?;
        }
        launch_game(app, state, &mut entry, &prepared, job, session, stop).await?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn passes_online_identity_to_minecraft() -> Result<()> {
        let root = tempfile::tempdir()?;
        let state = State::new(root.path().into())?;
        let instance = Instance {
            version: "1.21.11".into(),
            ..Default::default()
        };
        let prepared = Prepared {
            java: "java.exe".into(),
            client: "client.jar".into(),
            base: json!({"mainClass":"net.minecraft.client.main.Main","arguments":{"game":[
                "--username","${auth_player_name}","--uuid","${auth_uuid}",
                "--accessToken","${auth_access_token}","--userType","${user_type}",
                "--xuid","${auth_xuid}","--clientId","${clientid}"
            ]}}),
            loader: Value::Null,
            game: root.path().into(),
            native_dir: root.path().join("natives"),
            classpath: vec![],
            index: "1.21".into(),
            logging: None,
        };
        let local = auth::offline("TestPlayer")?;
        let profile = db::Account {
            id: uuid::Uuid::new_v4().simple().to_string(),
            kind: "microsoft".into(),
            ..local.clone()
        };
        let mut session = auth::GameSession {
            account: profile,
            offline: false,
            ticket: "test-game-ticket".into(),
            xuid: "12345".into(),
            client_id: uuid::Uuid::new_v4().to_string(),
            expires: db::now() + 3_600,
        };
        let online = arguments(&state, &instance, &prepared, &session)?;
        for (option, value) in [
            ("--username", "TestPlayer"),
            ("--uuid", session.account.id.as_str()),
            ("--accessToken", session.ticket.as_str()),
            ("--userType", "msa"),
            ("--xuid", session.xuid.as_str()),
            ("--clientId", session.client_id.as_str()),
        ] {
            assert!(online.windows(2).any(|args| args == [option, value]));
        }
        assert!(!online
            .iter()
            .any(|arg| matches!(arg.as_str(), "--disableMultiplayer" | "--disableChat")));

        session.offline = true;
        session.ticket = "0".into();
        session.client_id.clear();
        session.xuid.clear();
        let offline = arguments(&state, &instance, &prepared, &session)?;
        assert!(offline
            .windows(2)
            .any(|args| args == ["--accessToken", "0"]));
        assert!(offline
            .windows(2)
            .any(|args| args == ["--uuid", session.account.id.as_str()]));
        assert!(!offline.iter().any(|arg| arg == "--disableMultiplayer"));
        assert!(!offline.iter().any(|arg| arg == "--disableChat"));
        session.account = local;
        let local_args = arguments(&state, &instance, &prepared, &session)?;
        assert!(local_args
            .windows(2)
            .any(|args| args == ["--userType", "legacy"]));
        Ok(())
    }

    #[test]
    fn substitutes_without_reinterpreting_values() {
        let vars = HashMap::from([("token", "a${test}".into())]);
        assert_eq!(
            substitute("--auth=${token}", &vars).unwrap(),
            "--auth=a${test}"
        );
        assert!(substitute("${unknown}", &vars).is_err());
        assert_eq!(
            sanitize("ticket token-12345678", "token-12345678"),
            "ticket [redacted]"
        );
    }
    #[test]
    fn checks_features_and_os() {
        let filter = json!([{"action":"allow","os":{"name":"windows"}},{"action":"disallow","features":{"is_demo_user":true}}]);
        assert!(rules(&filter, &HashMap::new()));
        assert!(!rules(&filter, &HashMap::from([("is_demo_user", true)])));
    }

    #[test]
    fn applies_eclipe_gui_pack_without_duplicating_or_dropping_packs() -> Result<()> {
        let dir = tempfile::tempdir()?;
        apply_eclipe_gui_pack(dir.path())?;
        assert!(dir
            .path()
            .join("resourcepacks")
            .join(ECLIPE_GUI_PACK_NAME)
            .is_file());
        let first = std::fs::read_to_string(dir.path().join("options.txt"))?;
        assert!(first.contains("resourcePacks:[\"vanilla\",\"file/eclipe-eclipse-ui.zip\"]"));

        std::fs::write(
            dir.path().join("options.txt"),
            "fov:0.5\nresourcePacks:[\"vanilla\",\"file/custom.zip\"]\n",
        )?;
        apply_eclipe_gui_pack(dir.path())?;
        apply_eclipe_gui_pack(dir.path())?;
        let second = std::fs::read_to_string(dir.path().join("options.txt"))?;
        assert!(second.contains("fov:0.5"));
        assert!(second.contains("file/custom.zip"));
        assert_eq!(second.matches(ECLIPE_GUI_PACK_ID).count(), 1);
        Ok(())
    }

    #[test]
    fn applies_low_pc_boost_and_smooth_jvm_defaults() -> Result<()> {
        let dir = tempfile::tempdir()?;
        std::fs::write(dir.path().join("options.txt"), "fov:0.7\nrenderDistance:12\n")?;
        apply_low_pc_boost(dir.path())?;
        let text = std::fs::read_to_string(dir.path().join("options.txt"))?;
        assert!(text.contains("fov:0.7"));
        assert!(text.contains("renderDistance:4"));
        assert!(text.contains("mipmapLevels:0"));
        assert!(text.contains("maxFps:260"));
        Ok(())
    }

    #[test]
    fn detects_flashback_mod_enabled_or_disabled() -> Result<()> {
        let dir = tempfile::tempdir()?;
        assert!(!has_flashback_mod(dir.path()));
        std::fs::write(dir.path().join("flashback-0.39.10.jar.disabled"), b"")?;
        assert!(has_flashback_mod(dir.path()));
        Ok(())
    }
}
