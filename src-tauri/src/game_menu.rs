use crate::{auth::GameSession, commands, db::Instance, files, State};
use anyhow::{Context, Result};
use base64::{engine::general_purpose::STANDARD, Engine};
use serde_json::{json, Map, Value};
use std::{fs, path::PathBuf};
use uuid::Uuid;

const MENU_GAME_VERSION: &str = "1.21.11";
const MENU_JAR_NAME: &str = "eclipe-arcanum-menu-1.21.11.jar";
const MENU_JAR: &[u8] = include_bytes!("../resources/eclipe-arcanum-menu-1.21.11.jar");

pub fn supported(instance: &Instance) -> bool {
    instance.loader == "fabric"
        && instance.version == MENU_GAME_VERSION
        && semver::Version::parse(&instance.loader_version).is_ok_and(|version| {
            version
                .cmp_precedence(&semver::Version::new(0, 17, 3))
                .is_ge()
        })
}

/// Keeps the launch profile alive for the child Java process and removes it when the child exits.
pub struct MenuLaunch {
    profile: PathBuf,
}

impl MenuLaunch {
    pub fn prepare(
        state: &State,
        game: &std::path::Path,
        session: &GameSession,
        args: &mut Vec<String>,
    ) -> Result<Self> {
        let directory = files::child(game, ".eclipe")?;
        fs::create_dir_all(&directory)?;
        let jar = files::child(&directory, MENU_JAR_NAME)?;
        if !fs::read(&jar).is_ok_and(|bytes| bytes == MENU_JAR) {
            let staging = directory.join(format!("menu-{}.tmp", Uuid::new_v4()));
            let update = fs::write(&staging, MENU_JAR).and_then(|()| fs::rename(&staging, &jar));
            if update.is_err() {
                let _ = fs::remove_file(&staging);
            }
            update.context("Could not install the Eclipe in-game menu")?;
        }

        let settings = state.settings()?;
        let wardrobe = state
            .db
            .get::<Value>("equipped_cosmetics", "local")?
            .unwrap_or_default();
        let equipped: Map<String, Value> = wardrobe["equipped"]
            .as_object()
            .into_iter()
            .flatten()
            .filter(|(_, item)| item.is_string())
            .map(|(slot, item)| (slot.clone(), item.clone()))
            .collect();
        let account = &session.account;
        let local_skin = commands::decode_image(&account.skin)
            .ok()
            .and_then(|bytes| commands::validate_image(&bytes, true).ok())
            .map(|(png, _)| STANDARD.encode(png));
        let profile = json!({
            "playerId": account.id,
            "localSkin": local_skin,
            "skinUrl": official_texture(&account.skin),
            "capeUrl": official_texture(&account.cape),
            "model": account.model,
            "offline": session.offline,
            "motion": settings.motion,
            "animationIntensity": settings.animation_intensity,
            "lowPerformance": settings.low_performance,
            "equipped": equipped,
            "color": wardrobe["color"].as_str(),
            "particleColor": wardrobe["particleColor"].as_str(),
        });
        let launch = Self {
            profile: directory.join(format!("menu-profile-{}.json", Uuid::new_v4())),
        };
        fs::write(&launch.profile, serde_json::to_vec(&profile)?)
            .context("Could not prepare the Eclipe menu player profile")?;

        // Place the JVM property before Minecraft's main class. Fabric consumes the extra mod
        // argument itself, so the instance mods directory and user JVM properties stay intact.
        args.insert(
            0,
            format!("-Declipe.menu.profile={}", launch.profile.display()),
        );
        args.extend([
            "--fabric.addMods".into(),
            format!(".eclipe/{MENU_JAR_NAME}"),
        ]);
        Ok(launch)
    }
}

impl Drop for MenuLaunch {
    fn drop(&mut self) {
        let _ = fs::remove_file(&self.profile);
    }
}

fn official_texture(value: &str) -> Option<&str> {
    let hash = value.strip_prefix("https://textures.minecraft.net/texture/")?;
    ((32..=64).contains(&hash.len()) && hash.bytes().all(|byte| byte.is_ascii_hexdigit()))
        .then_some(value)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::auth;

    #[test]
    fn fabric_menu_uses_the_active_profile_and_preserves_existing_mods() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let state = State::new(temp.path().join("launcher"))?;
        let game = temp.path().join("a game with spaces");
        let mods = game.join("mods");
        fs::create_dir_all(&mods)?;
        let existing_mod = mods.join("existing.jar");
        fs::write(&existing_mod, b"existing content")?;

        let mut account = auth::offline("ArcanumTester")?;
        account.model = "slim".into();
        let skin = include_bytes!("../../public/default-skins/lunar.png");
        account.skin = format!("data:image/png;base64,{}", STANDARD.encode(skin));
        let session = GameSession {
            account,
            offline: true,
            ticket: "test-access-token".into(),
            xuid: "test-xuid".into(),
            client_id: "test-client-id".into(),
            expires: 0,
        };
        state.db.put(
            "equipped_cosmetics",
            "local",
            &json!({"equipped":{"Capes":"cape-lunar", "unknown":42}}),
        )?;
        let mut args = vec!["-Dfabric.addMods=another.jar".into(), "Main".into()];
        let launch = MenuLaunch::prepare(&state, &game, &session, &mut args)?;
        let profile_path = launch.profile.clone();
        let text = fs::read_to_string(&profile_path)?;
        let profile: Value = serde_json::from_str(&text)?;
        assert_eq!(profile["playerId"], session.account.id);
        assert_eq!(profile["model"], "slim");
        assert_eq!(profile["offline"], true);
        assert!(profile["localSkin"].is_string());
        assert_eq!(profile["equipped"], json!({"Capes":"cape-lunar"}));
        assert!(!text.contains(&session.ticket));
        assert!(!text.contains(&session.xuid));
        assert_eq!(
            args[0],
            format!("-Declipe.menu.profile={}", profile_path.display())
        );
        assert_eq!(args[1], "-Dfabric.addMods=another.jar");
        assert_eq!(args[2], "Main");
        assert_eq!(args[3], "--fabric.addMods");
        assert_eq!(fs::read(game.join(&args[4]))?, MENU_JAR);
        assert_eq!(fs::read(existing_mod)?, b"existing content");
        drop(launch);
        assert!(!profile_path.exists());
        Ok(())
    }

    #[test]
    fn installs_the_menu_only_for_compatible_fabric_instances() {
        let mut instance = Instance {
            loader: "fabric".into(),
            version: "1.21.11".into(),
            loader_version: "0.17.3".into(),
            ..Default::default()
        };
        assert!(supported(&instance));
        instance.loader_version = "0.17.3-beta.1".into();
        assert!(!supported(&instance));
        instance.loader_version = "0.20.1".into();
        instance.version = "1.21.10".into();
        assert!(!supported(&instance));
    }
}
