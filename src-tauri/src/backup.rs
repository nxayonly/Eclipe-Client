use crate::{
    content::Content,
    db::{Account, Instance, Settings, Skin},
    files, State,
};
use anyhow::{anyhow, bail, Result};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::{fs, path::Path};
use uuid::Uuid;

#[derive(Deserialize, Serialize)]
struct Backup {
    version: u32,
    settings: Settings,
    accounts: Vec<Account>,
    instances: Vec<Instance>,
    content: Vec<Content>,
    skins: Vec<Skin>,
    cosmetics: Option<Value>,
    presets: Vec<Value>,
}
fn unused(state: &State) -> Result<()> {
    if !state.jobs.lock().unwrap().is_empty() {
        bail!("Wait for active launcher tasks to finish");
    }
    Ok(())
}
pub fn backup(state: &State, destination: &Path) -> Result<()> {
    unused(state)?;
    if destination.exists() {
        bail!("Choose a new ZIP file for this backup");
    }
    let dir = state
        .root
        .join("backups")
        .join(format!(".backup-{}", Uuid::new_v4()));
    fs::create_dir_all(dir.join("archives"))?;
    let outcome = (|| {
        let data = Backup {
            version: 1,
            settings: state.settings()?,
            accounts: state
                .db
                .list::<Account>("accounts")?
                .into_iter()
                .filter(|a| a.kind == "offline")
                .collect(),
            instances: state.db.list("instances")?,
            content: state.db.list("installed_content")?,
            skins: state.db.list("skin_library")?,
            cosmetics: state.db.get("equipped_cosmetics", "local")?,
            presets: state.db.list("cosmetic_presets")?,
        };
        fs::write(dir.join("eclipe-backup.json"), serde_json::to_vec(&data)?)?;
        for instance in &data.instances {
            let source = state.directory(instance)?;
            if destination
                .parent()
                .and_then(|p| p.canonicalize().ok())
                .is_some_and(|p| source.canonicalize().is_ok_and(|s| p.starts_with(s)))
            {
                bail!("Save the backup outside all instance directories.");
            }
            let output = files::child(&dir.join("archives"), &format!("{}.zip", instance.id))?;
            if source.is_dir() {
                files::pack(&source, &output)?;
            }
        }
        files::pack(&dir, destination)
    })();
    let _ = fs::remove_dir_all(dir);
    outcome
}
pub fn restore(state: &State, source: &Path) -> Result<()> {
    unused(state)?;
    let staging = state
        .root
        .join("backups")
        .join(format!(".restore-{}", Uuid::new_v4()));
    fs::create_dir_all(&staging)?;
    let outcome = (|| {
        files::extract(source, &staging, None, &[])?;
        let meta = staging.join("eclipe-backup.json");
        if fs::metadata(&meta)?.len() > 128 * 1024 * 1024 {
            bail!("Backup metadata exceeds the size limit");
        }
        let data: Backup = serde_json::from_slice(&fs::read(meta)?)?;
        if data.version != 1 {
            bail!("Unsupported launcher backup version");
        }
        let mut copies = Vec::new();
        let mut selected_copy = None;
        for mut instance in data.instances {
            let source_id = Uuid::parse_str(&instance.id)?.to_string();
            let source = files::child(&staging.join("archives"), &format!("{source_id}.zip"))?;
            let id = Uuid::new_v4().to_string();
            if source_id == data.settings.selected_instance {
                selected_copy = Some(id.clone());
            }
            let destination = staging.join(&id);
            fs::create_dir(&destination)?;
            if source.is_file() {
                files::extract(
                    &source,
                    &destination,
                    None,
                    &[".eclipe-instance".into(), ".eclipe/".into()],
                )?;
            }
            fs::write(destination.join(".eclipe-instance"), &id)?;
            instance.id = id.clone();
            instance.custom_directory.clear();
            instance.java.clear();
            instance.jvm.clear();
            instance.installed = false;
            crate::commands::validate_instance(&mut instance)?;
            let items = data
                .content
                .iter()
                .filter(|c| c.instance == source_id)
                .filter_map(|item| {
                    let path = files::child(&destination, &item.file).ok()?;
                    if !path.is_file() {
                        return None;
                    }
                    let mut item = item.clone();
                    item.instance = id.clone();
                    item.id = format!("{id}:{}", item.project);
                    Some(item)
                })
                .collect::<Vec<_>>();
            copies.push((destination, instance, items));
        }
        let mut current = state.settings()?;
        let mut writes = Vec::new();
        for (source, instance, items) in &copies {
            writes.push((
                "instances",
                instance.id.clone(),
                serde_json::to_value(instance)?,
            ));
            for item in items {
                writes.push((
                    "installed_content",
                    item.id.clone(),
                    serde_json::to_value(item)?,
                ));
            }
            if !source.is_dir() {
                return Err(anyhow!("Missing staged instance"));
            }
        }
        for account in data.accounts {
            if account.kind == "offline"
                && account.id == crate::auth::offline(&account.name)?.id
                && state.db.get::<Account>("accounts", &account.id)?.is_none()
            {
                writes.push((
                    "accounts",
                    account.id.clone(),
                    serde_json::to_value(account)?,
                ));
            }
        }
        for mut skin in data.skins {
            crate::commands::validate_image(&crate::commands::decode_image(&skin.image)?, true)?;
            skin.id = Uuid::new_v4().to_string();
            writes.push(("skin_library", skin.id.clone(), serde_json::to_value(skin)?));
        }
        if let Some(cosmetics) = data.cosmetics {
            writes.push(("equipped_cosmetics", "local".into(), cosmetics));
        }
        for mut preset in data.presets {
            if preset.is_object() {
                let id = Uuid::new_v4().to_string();
                preset["id"] = Value::String(id.clone());
                writes.push(("cosmetic_presets", id, preset));
            }
        }
        current.theme = data.settings.theme;
        current.background = data.settings.background;
        if let Some(selected) = selected_copy {
            current.selected_instance = selected;
        }
        if crate::commands::hex(&data.settings.primary) {
            current.primary = data.settings.primary;
        }
        if crate::commands::hex(&data.settings.secondary) {
            current.secondary = data.settings.secondary;
        }
        if crate::commands::hex(&data.settings.accent) {
            current.accent = data.settings.accent;
        }
        writes.push((
            "launcher_settings",
            "settings".into(),
            serde_json::to_value(current)?,
        ));
        let mut placed = Vec::new();
        let result = (|| {
            for (source, instance, _) in copies {
                let target = state.root.join("instances").join(instance.id);
                fs::rename(&source, &target)?;
                placed.push((source, target));
            }
            state.db.put_many(writes)?;
            Ok(())
        })();
        if result.is_err() {
            for (source, target) in placed.into_iter().rev() {
                let _ = fs::rename(target, source);
            }
        }
        result
    })();
    let _ = fs::remove_dir_all(staging);
    outcome
}
pub fn clear_logs(state: &State) -> Result<()> {
    unused(state)?;
    for instance in state.db.list::<Instance>("instances")? {
        let path = files::child(&state.directory(&instance)?, ".eclipe/console.log")?;
        if path.is_file() {
            fs::remove_file(path)?;
        }
    }
    Ok(())
}
