use crate::{
    db::Instance,
    files, java,
    net::{self, FileSpec, Job},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    io::Read,
    path::{Path, PathBuf},
    process::Stdio,
};

const FABRIC: &str = "https://meta.fabricmc.net/v2";
const QUILT: &str = "https://meta.quiltmc.org/v3";
const FORGE: &str = "https://maven.minecraftforge.net/net/minecraftforge/forge";
const NEO: &str = "https://maven.neoforged.net/releases/net/neoforged";
pub fn token(input: &str) -> Result<&str> {
    if input.is_empty()
        || input.len() > 100
        || !input
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || b"._+-".contains(&c))
        || matches!(input, "." | "..")
    {
        bail!("Invalid version identifier");
    }
    Ok(input)
}
pub async fn versions(state: &State, game: &str, loader: &str) -> Result<Vec<Value>> {
    let game = token(game)?;
    match loader {
        "vanilla" => Ok(vec![]),
        "fabric" | "quilt" => {
            let base = if loader == "fabric" { FABRIC } else { QUILT };
            let value = net::cached(state, &format!("{base}/versions/loader/{game}"), 1800).await?;
            Ok(value
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(|item| {
                    let v = item["loader"]["version"].as_str()?;
                    let stable = item["loader"]["stable"]
                        .as_bool()
                        .unwrap_or_else(|| !v.contains('-'));
                    Some(json!({"id":v,"stable":stable,"recommended":false}))
                })
                .collect())
        }
        "forge" => {
            let all = net::cached(
                state,
                "https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json",
                3600,
            )
            .await?;
            let promotions = net::cached(
                state,
                "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json",
                3600,
            )
            .await
            .unwrap_or_default();
            let pick = format!("{game}-recommended");
            Ok(all[game].as_array().into_iter().flatten().rev().filter_map(|v| {
                let version = v.as_str()?.strip_prefix(&format!("{game}-"))?;
                Some(json!({"id":version,"stable":true,"recommended":promotions["promos"][&pick] == version}))
            }).collect())
        }
        "neoforge" => {
            let legacy = game.starts_with("1.");
            let rest = game.strip_prefix("1.").unwrap_or(game);
            let mut parts = rest.split('.');
            let minor = parts.next().unwrap_or_default();
            let patch = parts.next().unwrap_or("0");
            if minor == "20" && patch == "1" {
                let xml = state
                    .http()?
                    .get(format!("{NEO}/forge/maven-metadata.xml"))
                    .send()
                    .await?
                    .error_for_status()?
                    .text()
                    .await?;
                return Ok(xml
                    .match_indices("<version>")
                    .collect::<Vec<_>>()
                    .into_iter()
                    .rev()
                    .filter_map(|(start, tag)| {
                        xml[start + tag.len()..]
                            .split_once("</version>")
                            .map(|v| v.0)
                    })
                    .filter_map(|v| v.strip_prefix("1.20.1-"))
                    .map(|v| json!({"id":v,"stable":true}))
                    .collect());
            }
            let hotfix = parts.next().unwrap_or("0");
            if game.contains('-')
                || parts.next().is_some()
                || [minor, patch, hotfix]
                    .iter()
                    .any(|part| part.is_empty() || !part.bytes().all(|b| b.is_ascii_digit()))
            {
                return Ok(vec![]);
            }
            let select = if legacy {
                format!("{minor}.{patch}.")
            } else {
                format!("{minor}.{patch}.{hotfix}.")
            };
            let xml = state
                .http()?
                .get(format!("{NEO}/neoforge/maven-metadata.xml"))
                .send()
                .await?
                .error_for_status()?
                .text()
                .await?;
            Ok(xml
                .match_indices("<version>")
                .collect::<Vec<_>>()
                .into_iter()
                .rev()
                .filter_map(|(start, tag)| {
                    xml[start + tag.len()..]
                        .split_once("</version>")
                        .map(|v| v.0)
                })
                .filter(|v| v.starts_with(&select))
                .map(|v| json!({"id":v,"stable":!v.contains('-'),"recommended":false}))
                .collect())
        }
        _ => bail!("Unrecognized mod loader"),
    }
}
pub fn coordinate(value: &str) -> Result<String> {
    let (name, extension) = value.split_once('@').unwrap_or((value, "jar"));
    let parts: Vec<_> = name.split(':').collect();
    if !(3..=4).contains(&parts.len()) {
        bail!("Invalid Maven coordinate {name}");
    }
    for part in parts.iter().copied().chain([extension]) {
        token(part)?;
    }
    let (group, artifact, version) = (parts[0].replace('.', "/"), parts[1], parts[2]);
    let suffix = parts
        .get(3)
        .map(|value| format!("-{value}"))
        .unwrap_or_default();
    let path = format!("{group}/{artifact}/{version}/{artifact}-{version}{suffix}.{extension}");
    files::safe_path(&path)?;
    Ok(path)
}
pub fn dedup_key(value: &str) -> String {
    let mut parts = value.split(':');
    let group = parts.next().unwrap_or_default();
    let artifact = parts.next().unwrap_or_default();
    let _ = parts.next();
    format!("{group}:{artifact}:{}", parts.next().unwrap_or_default())
}
fn embedded(archive: &Path, name: &str) -> Result<Value> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(archive)?)?;
    let file = zip.by_name(name)?;
    if file.size() > 16 * 1024 * 1024 {
        bail!("Installer metadata is too large");
    }
    Ok(serde_json::from_reader(file)?)
}
pub struct Loader {
    pub metadata: Value,
    pub installer: Option<(PathBuf, Value)>,
}
pub async fn profile(state: &State, instance: &Instance, job: &Job) -> Result<Loader> {
    if instance.loader == "vanilla" {
        return Ok(Loader {
            metadata: Value::Null,
            installer: None,
        });
    }
    let game = token(&instance.version)?;
    let version = token(&instance.loader_version)?;
    if matches!(instance.loader.as_str(), "fabric" | "quilt") {
        let base = if instance.loader == "fabric" {
            FABRIC
        } else {
            QUILT
        };
        let metadata = net::cached_for_job(
            state,
            &format!("{base}/versions/loader/{game}/{version}/profile/json"),
            86400,
            job,
        )
        .await?;
        if metadata["inheritsFrom"]
            .as_str()
            .is_some_and(|base| base != game)
        {
            bail!("This loader profile targets a different Minecraft version.");
        }
        return Ok(Loader {
            metadata,
            installer: None,
        });
    }
    let (base, artifact) = match instance.loader.as_str() {
        "forge" => (FORGE.into(), format!("forge-{game}-{version}")),
        "neoforge" if game == "1.20.1" => {
            (format!("{NEO}/forge"), format!("forge-{game}-{version}"))
        }
        "neoforge" => (format!("{NEO}/neoforge"), format!("neoforge-{version}")),
        _ => bail!("Unrecognized mod loader"),
    };
    let full_version = if instance.loader == "forge" || game == "1.20.1" {
        format!("{game}-{version}")
    } else {
        version.into()
    };
    let source = format!("{base}/{full_version}/{artifact}-installer.jar");
    let path = state
        .root
        .join("cache")
        .join(format!("{artifact}-installer.jar"));
    let mut hash = String::new();
    if !job.offline {
        let checksum = state
            .http()?
            .get(format!("{source}.sha1"))
            .send()
            .await?
            .error_for_status()?
            .text()
            .await?;
        hash = checksum
            .split_whitespace()
            .next()
            .filter(|s| s.len() == 40 && s.bytes().all(|c| c.is_ascii_hexdigit()))
            .ok_or_else(|| anyhow!("Installer SHA-1 is invalid"))?
            .into();
        job.phase("installing", "Downloading loader installer", 0);
    }
    net::fetch(
        state,
        &FileSpec {
            url: source,
            path: path.clone(),
            hash,
            size: 0,
        },
        job,
    )
    .await?;
    let installer = embedded(&path, "install_profile.json")?;
    if installer["minecraft"]
        .as_str()
        .is_some_and(|base| base != game)
    {
        bail!("This installer targets a different Minecraft version.");
    }
    if let Some(legacy) = installer.get("versionInfo") {
        if legacy.is_object() {
            return Ok(Loader {
                metadata: legacy.clone(),
                installer: Some((path, installer)),
            });
        }
    }
    let metadata =
        embedded(&path, "version.json").context("This loader installer has no client profile")?;
    if metadata["inheritsFrom"]
        .as_str()
        .is_some_and(|base| base != game)
    {
        bail!("This loader profile inherits a different Minecraft version.");
    }
    Ok(Loader {
        metadata,
        installer: Some((path, installer)),
    })
}
pub fn embedded_libs(state: &State, archive: &Path, installer: &Value) -> Result<()> {
    files::extract(archive, &state.root.join("libraries"), Some("maven/"), &[])?;
    if let (Some(file), Some(coord)) = (
        installer["install"]["filePath"].as_str(),
        installer["install"]["path"].as_str(),
    ) {
        let mut zip = zip::ZipArchive::new(std::fs::File::open(archive)?)?;
        let mut item = zip.by_name(file)?;
        let target = files::child(&state.root.join("libraries"), &coordinate(coord)?)?;
        if let Some(parent) = target.parent() {
            std::fs::create_dir_all(parent)?;
        }
        std::io::copy(&mut item, &mut std::fs::File::create(target)?)?;
    }
    Ok(())
}
fn resolve(
    value: &str,
    values: &HashMap<String, String>,
    library: &Path,
    scratch: &Path,
) -> Result<String> {
    if let Some(key) = value.strip_prefix('{').and_then(|v| v.strip_suffix('}')) {
        let item = values
            .get(key)
            .ok_or_else(|| anyhow!("Missing loader installer value {key}"))?;
        if item.starts_with('{') {
            bail!("Nested processor variable");
        }
        return resolve(item, values, library, scratch);
    }
    if let Some(coord) = value.strip_prefix('[').and_then(|v| v.strip_suffix(']')) {
        return Ok(files::child(library, &coordinate(coord)?)?
            .to_string_lossy()
            .into_owned());
    }
    if let Some(text) = value.strip_prefix('\'').and_then(|v| v.strip_suffix('\'')) {
        return Ok(text.into());
    }
    if let Some(path) = value.strip_prefix('/') {
        return Ok(files::child(scratch, path)?.to_string_lossy().into_owned());
    }
    Ok(value.into())
}
pub async fn processors(
    state: &State,
    java_path: &Path,
    client: &Path,
    archive: &Path,
    installer: &Value,
    job: &Job,
) -> Result<()> {
    let Some(processors) = installer["processors"].as_array() else {
        return Ok(());
    };
    let lib = state.root.join("libraries");
    let scratch = state
        .root
        .join("cache")
        .join(format!("processor-{}", uuid::Uuid::new_v4()));
    std::fs::create_dir_all(&scratch)?;
    let result = async {
        files::extract(archive, &scratch.join("data"), Some("data/"), &[])?;
        let mut vars = HashMap::from([
            ("SIDE".into(), "client".into()),
            (
                "MINECRAFT_JAR".into(),
                client.to_string_lossy().into_owned(),
            ),
            (
                "MINECRAFT_VERSION".into(),
                installer["minecraft"].as_str().unwrap_or_default().into(),
            ),
            ("ROOT".into(), state.root.to_string_lossy().into_owned()),
            ("LIBRARY_DIR".into(), lib.to_string_lossy().into_owned()),
            ("INSTALLER".into(), archive.to_string_lossy().into_owned()),
        ]);
        for (key, item) in installer["data"].as_object().into_iter().flatten() {
            if let Some(value) = item["client"].as_str() {
                vars.insert(key.clone(), value.into());
            }
        }
        for (index, p) in processors.iter().enumerate() {
            if p["sides"]
                .as_array()
                .is_some_and(|sides| !sides.iter().any(|s| s == "client"))
            {
                continue;
            }
            job.ready().await?;
            job.phase(
                "installing",
                &format!(
                    "Running loader processor {} of {}",
                    index + 1,
                    processors.len()
                ),
                0,
            );
            let outputs = p["outputs"]
                .as_object()
                .map(|outputs| {
                    outputs
                        .iter()
                        .map(|(path, hash)| -> Result<_> {
                            Ok((
                                PathBuf::from(resolve(path, &vars, &lib, &scratch)?),
                                resolve(hash.as_str().unwrap_or_default(), &vars, &lib, &scratch)?,
                            ))
                        })
                        .collect::<Result<Vec<_>>>()
                })
                .transpose()?
                .unwrap_or_default();
            let mut already_done = !outputs.is_empty();
            for (path, hash) in &outputs {
                if !net::verify(path, 0, hash).await? {
                    already_done = false;
                    break;
                }
            }
            if already_done {
                continue;
            }
            let coord = p["jar"]
                .as_str()
                .ok_or_else(|| anyhow!("Installer processor has no executable library"))?;
            let jar = files::child(&lib, &coordinate(coord)?)?;
            let mut cp = vec![jar.clone()];
            for value in p["classpath"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
            {
                cp.push(files::child(&lib, &coordinate(value)?)?);
            }
            let text = {
                let mut zip = zip::ZipArchive::new(std::fs::File::open(&jar)?)?;
                let mut text = String::new();
                zip.by_name("META-INF/MANIFEST.MF")?
                    .take(65536)
                    .read_to_string(&mut text)?;
                text.replace("\r\n ", "").replace("\n ", "")
            };
            let main = text
                .lines()
                .find_map(|line| line.strip_prefix("Main-Class: "))
                .ok_or_else(|| anyhow!("Processor JAR lacks a Main-Class"))?;
            let mut cmd = java::command(java_path);
            cmd.kill_on_drop(true)
                .current_dir(&scratch)
                .stdin(Stdio::null())
                .arg("-cp")
                .arg(std::env::join_paths(cp)?)
                .arg(main);
            for arg in p["args"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
            {
                cmd.arg(resolve(arg, &vars, &lib, &scratch)?);
            }
            let result =
                tokio::time::timeout(std::time::Duration::from_secs(600), cmd.output()).await??;
            if !result.status.success() {
                let tail: String = String::from_utf8_lossy(&result.stderr)
                    .lines()
                    .rev()
                    .take(4)
                    .collect::<Vec<_>>()
                    .into_iter()
                    .rev()
                    .collect::<Vec<_>>()
                    .join(" ");
                bail!("Loader processor {main} failed ({}). {tail}", result.status);
            }
            for (path, hash) in outputs {
                if !net::verify(&path, 0, &hash).await? {
                    bail!(
                        "Loader processor produced a missing or corrupt output: {}",
                        path.display()
                    );
                }
            }
        }
        Ok(())
    }
    .await;
    let _ = std::fs::remove_dir_all(&scratch);
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn resolves_classified_artifact() {
        assert_eq!(
            coordinate("net.fabricmc:fabric-loader:0.18.0:client").unwrap(),
            "net/fabricmc/fabric-loader/0.18.0/fabric-loader-0.18.0-client.jar"
        );
        assert!(coordinate("../evil:loader:0.1").is_err());
    }
}
