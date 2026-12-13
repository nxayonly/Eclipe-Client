use crate::{
    db::Instance,
    files, loaders,
    net::{self, FileSpec, Job, MODRINTH},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    collections::{HashMap, HashSet, VecDeque},
    path::{Path, PathBuf},
};
use uuid::Uuid;

#[derive(Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Search {
    pub query: String,
    pub category: String,
    pub game: String,
    pub loader: String,
    pub client: String,
    pub server: String,
    pub license: String,
    pub sort: String,
    pub offset: u32,
}
impl Default for Search {
    fn default() -> Self {
        Self {
            query: String::new(),
            category: "mod".into(),
            game: String::new(),
            loader: String::new(),
            client: String::new(),
            server: String::new(),
            license: String::new(),
            sort: "relevance".into(),
            offset: 0,
        }
    }
}
#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Content {
    pub id: String,
    pub instance: String,
    pub project: String,
    pub title: String,
    pub category: String,
    pub version: String,
    pub version_id: String,
    pub file: String,
    pub size: u64,
    pub icon: String,
}
pub fn directory(category: &str) -> Result<&'static str> {
    match category {
        "mod" => Ok("mods"),
        "resourcepack" => Ok("resourcepacks"),
        "shader" => Ok("shaderpacks"),
        "datapack" => Ok("datapacks"),
        _ => bail!("Unknown content category"),
    }
}
pub async fn search(state: &State, search: Search) -> Result<Value> {
    if !matches!(
        search.category.as_str(),
        "mod" | "modpack" | "resourcepack" | "shader" | "datapack"
    ) {
        bail!("Unknown Modrinth category");
    }
    let sort = match search.sort.as_str() {
        "downloads" | "follows" | "updated" | "newest" => search.sort.as_str(),
        _ => "relevance",
    };
    let mut url = url::Url::parse(&format!("{MODRINTH}/search"))?;
    let mut facets = vec![vec![format!("project_type:{}", search.category)]];
    let loader = if matches!(search.category.as_str(), "mod" | "modpack") {
        search.loader
    } else {
        String::new()
    };
    for (key, value) in [
        ("versions", search.game),
        ("categories", loader),
        ("client_side", search.client),
        ("server_side", search.server),
        ("license", search.license),
    ] {
        if !value.is_empty() && value != "vanilla" {
            facets.push(vec![format!("{key}:{value}")]);
        }
    }
    url.query_pairs_mut()
        .append_pair("query", &search.query.chars().take(100).collect::<String>())
        .append_pair("facets", &serde_json::to_string(&facets)?)
        .append_pair("index", sort)
        .append_pair("limit", "18")
        .append_pair("offset", &search.offset.to_string());
    net::cached(state, url.as_str(), 180).await
}
pub async fn project(state: &State, id: &str) -> Result<Value> {
    net::cached(
        state,
        &format!("{MODRINTH}/project/{}", loaders::token(id)?),
        300,
    )
    .await
}
fn game_series(version: &str) -> &str {
    let mut dots = version.match_indices('.');
    if let (Some(_), Some((second, _))) = (dots.next(), dots.next()) {
        &version[..second]
    } else {
        version
    }
}
fn compatible(version: &Value, instance: &Instance, category: &str) -> bool {
    if matches!(category, "resourcepack" | "shader" | "datapack") {
        return true;
    }
    let game = version["game_versions"]
        .as_array()
        .is_some_and(|v| v.iter().any(|v| v == &instance.version));
    if !game {
        return false;
    }
    version["loaders"]
        .as_array()
        .is_some_and(|v| v.iter().any(|v| v == &instance.loader))
}
pub async fn versions(
    state: &State,
    id: &str,
    instance: Option<&Instance>,
    category: &str,
) -> Result<Vec<Value>> {
    let token = loaders::token(id)?;
    let mut url = url::Url::parse(&format!("{MODRINTH}/project/{token}/version"))?;
    if let Some(instance) = instance {
        url.query_pairs_mut()
            .append_pair("game_versions", &json!([instance.version]).to_string());
        if category == "mod" {
            url.query_pairs_mut()
                .append_pair("loaders", &json!([instance.loader]).to_string());
        }
    }
    let versions = net::cached(state, url.as_str(), 300).await?;
    let exact: Vec<Value> = versions
        .as_array()
        .into_iter()
        .flatten()
        .filter(|v| instance.is_none_or(|instance| compatible(v, instance, category)))
        .cloned()
        .collect();
    if !exact.is_empty() || instance.is_none() || category == "mod" {
        return Ok(exact);
    }
    let all = net::cached(
        state,
        &format!("{MODRINTH}/project/{token}/version"),
        300,
    )
    .await?;
    let all_list: Vec<Value> = all.as_array().cloned().unwrap_or_default();
    if let Some(instance) = instance {
        let series = game_series(&instance.version);
        let series_matches: Vec<Value> = all_list
            .iter()
            .filter(|v| {
                v["game_versions"].as_array().is_some_and(|gs| {
                    gs.iter().any(|g| {
                        g.as_str()
                            .is_some_and(|s| s == series || s.starts_with(&format!("{series}.")))
                    })
                })
            })
            .cloned()
            .collect();
        if !series_matches.is_empty() {
            return Ok(series_matches);
        }
    }
    Ok(all_list)
}
fn recommended(versions: Vec<Value>) -> Option<Value> {
    versions
        .iter()
        .find(|v| v["version_type"] == "release")
        .cloned()
        .or_else(|| versions.into_iter().next())
}
fn primary(version: &Value) -> Result<&Value> {
    let files = version["files"]
        .as_array()
        .ok_or_else(|| anyhow!("This Modrinth version has no files"))?;
    files
        .iter()
        .find(|f| f["primary"] == true)
        .or_else(|| files.first())
        .ok_or_else(|| anyhow!("This Modrinth version has no downloadable file"))
}
fn file_spec(file: &Value, path: PathBuf) -> Result<FileSpec> {
    let hash = file["hashes"]["sha512"]
        .as_str()
        .or_else(|| file["hashes"]["sha1"].as_str())
        .ok_or_else(|| anyhow!("Modrinth file has no verification hash"))?;
    Ok(FileSpec {
        url: file["url"]
            .as_str()
            .ok_or_else(|| anyhow!("Modrinth file URL missing"))?
            .into(),
        hash: hash.into(),
        path,
        size: file["size"].as_u64().unwrap_or_default(),
    })
}
async fn resolve(
    state: &State,
    instance: &Instance,
    id: &str,
    selected: &str,
) -> Result<Vec<(Value, Value)>> {
    let mut todo = VecDeque::from([(id.to_owned(), selected.to_owned())]);
    let mut seen = HashMap::<String, String>::new();
    let mut result = Vec::new();
    while let Some((mut id, selected)) = todo.pop_front() {
        if result.len() > 128 || todo.len() > 1024 {
            bail!("Dependency graph is too large");
        }
        let by_id = if selected.is_empty() {
            None
        } else {
            Some(
                net::cached(
                    state,
                    &format!("{MODRINTH}/version/{}", loaders::token(&selected)?),
                    600,
                )
                .await?,
            )
        };
        if id.is_empty() {
            id = by_id
                .as_ref()
                .and_then(|v| v["project_id"].as_str())
                .ok_or_else(|| anyhow!("A required dependency has no project or version"))?
                .into();
        }
        let info = project(state, &id).await?;
        let kind = info["project_type"].as_str().unwrap_or("mod");
        directory(kind)?;
        let project_id = info["id"].as_str().unwrap_or(&id).to_owned();
        if let Some(prior) = seen.get(&project_id) {
            if !selected.is_empty() && prior != &selected {
                bail!("Conflicting versions are required for {}", info["title"]);
            }
            continue;
        }
        let chosen = match by_id {
            Some(by_id)
                if by_id["project_id"] == project_id && compatible(&by_id, instance, kind) =>
            {
                by_id
            }
            Some(_) => bail!("A dependency or selected version is incompatible with this instance"),
            None => recommended(versions(state, &project_id, Some(instance), kind).await?)
                .ok_or_else(|| {
                    anyhow!(
                        "No compatible version of {} for {} {}",
                        info["title"],
                        instance.loader,
                        instance.version
                    )
                })?,
        };
        seen.insert(project_id, chosen["id"].as_str().unwrap_or_default().into());
        for dep in chosen["dependencies"]
            .as_array()
            .into_iter()
            .flatten()
            .filter(|v| v["dependency_type"] == "required")
        {
            todo.push_back((
                dep["project_id"].as_str().unwrap_or_default().into(),
                dep["version_id"].as_str().unwrap_or_default().into(),
            ));
        }
        result.push((info, chosen));
    }
    let projects: HashSet<_> = result
        .iter()
        .filter_map(|(p, _)| p["id"].as_str())
        .collect();
    let installed = state.db.list::<Content>("installed_content")?;
    for (_, version) in &result {
        for dep in version["dependencies"]
            .as_array()
            .into_iter()
            .flatten()
            .filter(|d| d["dependency_type"] == "incompatible")
        {
            if let Some(project) = dep["project_id"].as_str() {
                if projects.contains(project)
                    || installed
                        .iter()
                        .any(|c| c.instance == instance.id && c.project == project)
                {
                    bail!("An installed or selected project is marked incompatible by Modrinth: {project}");
                }
            }
        }
    }
    Ok(result)
}
pub async fn plan(
    state: &State,
    instance: &Instance,
    id: &str,
    version: &str,
) -> Result<Vec<Value>> {
    Ok(resolve(state, instance, id, version)
        .await?
        .into_iter()
        .map(|(p, v)| json!({"title":p["title"],"project":p["id"],"version":v["version_number"]}))
        .collect())
}
pub async fn install(
    state: &State,
    instance: &Instance,
    id: &str,
    selected: &str,
    job: &Job,
) -> Result<()> {
    job.phase(
        "checking",
        "Resolving compatible versions and dependencies",
        0,
    );
    let targets = resolve(state, instance, id, selected).await?;
    let game = state.directory(instance)?;
    let cache = state.root.join("downloads");
    let installed = state.db.list::<Content>("installed_content")?;
    let mut plan = Vec::new();
    let mut filenames = HashSet::new();
    for (project, version) in targets {
        let file = primary(&version)?;
        let filename = file["filename"]
            .as_str()
            .ok_or_else(|| anyhow!("Missing content filename"))?;
        if files::safe_path(filename)?.components().count() != 1 {
            bail!("Unsafe content filename");
        }
        let project_id = project["id"].as_str().unwrap_or_default();
        let category = project["project_type"].as_str().unwrap_or("mod");
        let group = directory(category)?;
        let version_id = loaders::token(version["id"].as_str().unwrap_or_default())?;
        let cache_path = files::child(&cache, &format!("{version_id}/{filename}"))?;
        let mut name = filename.to_owned();
        let linked = installed
            .iter()
            .find(|c| c.instance == instance.id && c.project == project_id);
        if linked.is_some_and(|c| c.file.ends_with(".disabled")) {
            name.push_str(".disabled");
        }
        let new_file = format!("{group}/{name}");
        let target = files::child(&game, &new_file)?;
        if !filenames.insert(new_file.to_lowercase()) {
            bail!("Two selected items use the same filename: {name}");
        }
        let row = Content {
            id: format!("{}:{project_id}", instance.id),
            instance: instance.id.clone(),
            project: project_id.into(),
            title: project["title"].as_str().unwrap_or(filename).into(),
            category: category.into(),
            version: version["version_number"]
                .as_str()
                .unwrap_or_default()
                .into(),
            version_id: version_id.into(),
            file: new_file,
            size: file["size"].as_u64().unwrap_or_default(),
            icon: project["icon_url"].as_str().unwrap_or_default().into(),
        };
        plan.push((row, file_spec(file, cache_path)?, target, linked.cloned()));
    }
    net::batch(
        state,
        plan.iter().map(|v| v.1.clone()).collect(),
        job,
        "Downloading Modrinth files",
    )
    .await?;
    job.ready().await?;
    job.phase("installing", "Installing verified content", 0);
    for (row, source, target, prior) in plan {
        let parent = target
            .parent()
            .ok_or_else(|| anyhow!("Missing content directory"))?;
        tokio::fs::create_dir_all(parent).await?;
        let temp = parent.join(format!(".eclipe-{}.part", Uuid::new_v4()));
        let result = async {
            tokio::fs::copy(&source.path, &temp).await?;
            tokio::fs::rename(&temp, &target).await?;
            state.db.put("installed_content", &row.id, &row)?;
            if let Some(prior) = prior {
                if prior.file != row.file {
                    let old = files::child(&game, &prior.file)?;
                    if old.exists() {
                        tokio::fs::remove_file(old).await?;
                    }
                }
            }
            Ok::<(), anyhow::Error>(())
        }
        .await;
        if result.is_err() {
            let _ = tokio::fs::remove_file(temp).await;
        }
        result?;
    }
    Ok(())
}
pub async fn pack_download(state: &State, id: &str, version: &str, job: &Job) -> Result<PathBuf> {
    let chosen = if version.is_empty() {
        recommended(versions(state, id, None, "modpack").await?)
            .ok_or_else(|| anyhow!("This pack has no published version"))?
    } else {
        net::cached(
            state,
            &format!("{MODRINTH}/version/{}", loaders::token(version)?),
            600,
        )
        .await?
    };
    let version = loaders::token(chosen["id"].as_str().unwrap_or_default())?;
    let file = primary(&chosen)?;
    let path = state
        .root
        .join("downloads")
        .join(format!("{version}.mrpack"));
    net::batch(
        state,
        vec![file_spec(file, path.clone())?],
        job,
        "Downloading Modrinth modpack",
    )
    .await?;
    Ok(path)
}

pub fn preview(path: &Path) -> Result<Value> {
    if path.is_dir() {
        return folder_info(path);
    }
    let mut zip = zip::ZipArchive::new(std::fs::File::open(path)?)?;
    let from = |zip: &mut zip::ZipArchive<std::fs::File>, name: &str| -> Result<Value> {
        let file = zip.by_name(name)?;
        if file.size() > 32 * 1024 * 1024 {
            bail!("Archive manifest is too large");
        }
        Ok(serde_json::from_reader(file)?)
    };
    if let Ok(body) = from(&mut zip, "modrinth.index.json") {
        if body["game"] != "minecraft" || body["formatVersion"] != 1 {
            bail!("Unsupported Modrinth pack format");
        }
        let deps = &body["dependencies"];
        let loader = ["fabric-loader", "quilt-loader", "forge", "neoforge"]
            .into_iter()
            .find(|key| deps[*key].is_string());
        return Ok(
            json!({"kind":"modrinth","name":body["name"],"description":body["summary"],"version":deps["minecraft"],
            "loader":loader.map(|v|v.trim_end_matches("-loader")).unwrap_or("vanilla"),"loaderVersion":loader.map(|v|deps[v].clone()).unwrap_or(json!("")),"manifest":body}),
        );
    }
    if let Ok(body) = from(&mut zip, "manifest.json") {
        if body["manifestType"] == "minecraftModpack" {
            let loader = body["minecraft"]["modLoaders"]
                .as_array()
                .and_then(|a| {
                    a.iter()
                        .find(|x| x["primary"] == true)
                        .or_else(|| a.first())
                })
                .and_then(|x| x["id"].as_str())
                .and_then(|s| s.split_once('-'))
                .unwrap_or(("vanilla", ""));
            return Ok(
                json!({"kind":"curseforge","name":body["name"],"version":body["minecraft"]["version"],"loader":loader.0,"loaderVersion":loader.1,"manifest":body}),
            );
        }
    }
    if let Ok(body) = from(&mut zip, "eclipe-instance.json") {
        return Ok(
            json!({"kind":"eclipe","name":body["name"],"version":body["version"],"loader":body["loader"],"loaderVersion":body["loaderVersion"],"instance":body}),
        );
    }
    if let Ok(body) = from(&mut zip, "mmc-pack.json") {
        return Ok(mmc_info(path, &body, true));
    }
    Ok(
        json!({"kind":"zip","name":path.file_stem(),"version":"","loader":"vanilla","loaderVersion":""}),
    )
}
fn mmc_info(path: &Path, value: &Value, archive: bool) -> Value {
    let mut version = "";
    let (mut loader, mut loader_version) = ("vanilla", "");
    for component in value["components"].as_array().into_iter().flatten() {
        let v = component["version"].as_str().unwrap_or_default();
        match component["uid"].as_str().unwrap_or_default() {
            "net.minecraft" => version = v,
            "net.minecraftforge" => {
                loader = "forge";
                loader_version = v;
            }
            "net.neoforged" => {
                loader = "neoforge";
                loader_version = v;
            }
            "net.fabricmc.fabric-loader" => {
                loader = "fabric";
                loader_version = v;
            }
            "org.quiltmc.quilt-loader" => {
                loader = "quilt";
                loader_version = v;
            }
            _ => {}
        }
    }
    json!({"kind":if archive{"multimc-zip"}else{"multimc"},"name":path.file_stem(),"version":version,"loader":loader,"loaderVersion":loader_version})
}
fn folder_info(path: &Path) -> Result<Value> {
    let pack = path.join("mmc-pack.json");
    if pack.is_file() {
        return Ok(mmc_info(
            path,
            &serde_json::from_slice(&std::fs::read(pack)?)?,
            false,
        ));
    }
    let profile = path.join("launcher_profiles.json");
    let version = if profile.is_file() {
        let value: Value = serde_json::from_slice(&std::fs::read(profile)?)?;
        value["profiles"]
            .as_object()
            .and_then(|p| {
                p.values()
                    .filter(|v| v["lastVersionId"].is_string())
                    .max_by_key(|v| v["lastUsed"].as_str().unwrap_or_default())
            })
            .and_then(|v| v["lastVersionId"].as_str())
            .filter(|v| *v != "latest-release" && *v != "latest-snapshot")
            .unwrap_or_default()
            .to_owned()
    } else {
        String::new()
    };
    Ok(
        json!({"kind":"folder","name":path.file_stem(),"version":version,"loader":"vanilla","loaderVersion":""}),
    )
}
fn copy_tree(source: &Path, target: &Path) -> Result<()> {
    std::fs::create_dir_all(target)?;
    for entry in std::fs::read_dir(source)? {
        let entry = entry?;
        let name = entry.file_name().to_string_lossy().into_owned();
        if matches!(
            name.as_str(),
            ".eclipe" | ".eclipe-instance" | "eclipe-instance.json"
        ) {
            continue;
        }
        let from = files::child(source, &name)?;
        let to = files::child(target, &name)?;
        if from.is_dir() {
            copy_tree(&from, &to)?;
        } else if from.is_file() {
            std::fs::copy(from, to)?;
        }
    }
    Ok(())
}
pub async fn unpack(
    state: &State,
    path: &Path,
    info: &Value,
    root: &Path,
    job: &Job,
) -> Result<()> {
    let manifest = &info["manifest"];
    match info["kind"].as_str().unwrap_or_default() {
        "modrinth" => {
            let mut downloads = Vec::new();
            for f in manifest["files"].as_array().into_iter().flatten() {
                if f["env"]["client"] == "unsupported" {
                    continue;
                }
                if f["env"]["client"] == "optional" {
                    continue;
                }
                let name = files::archive_name(f["path"].as_str().unwrap_or_default())?;
                let url = f["downloads"]
                    .as_array()
                    .into_iter()
                    .flatten()
                    .filter_map(Value::as_str)
                    .find(|url| url::Url::parse(url).ok().is_some_and(|u| net::approved(&u)))
                    .ok_or_else(|| anyhow!("No supported download origin for {name}"))?;
                let hash = f["hashes"]["sha512"]
                    .as_str()
                    .or_else(|| f["hashes"]["sha1"].as_str())
                    .ok_or_else(|| anyhow!("No hash for {name}"))?;
                downloads.push(FileSpec {
                    url: url.into(),
                    path: files::child(root, &name)?,
                    hash: hash.into(),
                    size: f["fileSize"].as_u64().unwrap_or_default(),
                });
            }
            net::batch(state, downloads, job, "Installing modpack files").await?;
            files::extract(path, root, Some("overrides/"), &[])?;
            files::extract(path, root, Some("client-overrides/"), &[])?;
        }
        "curseforge" => {
            let mut downloads = vec![];
            let entries = manifest["files"].as_array().cloned().unwrap_or_default();
            let required: Vec<_> = entries.iter().filter(|f| f["required"] != false).collect();
            if !required.is_empty() {
                let key = std::env::var("ECLIPE_CURSEFORGE_API_KEY").context(
                    "Set an authorized CurseForge API key to import packs that list hosted files.",
                )?;
                let http = state.http()?;
                for f in required {
                    job.ready().await?;
                    let project = f["projectID"]
                        .as_u64()
                        .ok_or_else(|| anyhow!("Invalid CurseForge project ID"))?;
                    let id = f["fileID"]
                        .as_u64()
                        .ok_or_else(|| anyhow!("Invalid CurseForge file ID"))?;
                    let file: Value = http
                        .get(format!(
                            "https://api.curseforge.com/v1/mods/{project}/files/{id}"
                        ))
                        .header("x-api-key", &key)
                        .send()
                        .await?
                        .error_for_status()?
                        .json()
                        .await?;
                    let data = &file["data"];
                    let url=data["downloadUrl"].as_str().filter(|s|!s.is_empty()).ok_or_else(||anyhow!("CurseForge listing {project}/{id} restricts third-party downloads. Supply a pack with permitted files."))?;
                    let hash = data["hashes"]
                        .as_array()
                        .into_iter()
                        .flatten()
                        .find(|x| x["algo"] == 1)
                        .and_then(|x| x["value"].as_str())
                        .ok_or_else(|| anyhow!("CurseForge file has no SHA-1 checksum"))?;
                    let name = data["fileName"]
                        .as_str()
                        .ok_or_else(|| anyhow!("Missing CurseForge filename"))?;
                    let area = if data["modules"]
                        .as_array()
                        .is_some_and(|a| a.iter().any(|v| v["name"] == "pack.mcmeta"))
                    {
                        "resourcepacks"
                    } else {
                        "mods"
                    };
                    if files::safe_path(name)?.components().count() != 1 {
                        bail!("Unsafe CurseForge filename");
                    }
                    downloads.push(FileSpec {
                        url: url.into(),
                        path: files::child(root, &format!("{area}/{name}"))?,
                        hash: hash.into(),
                        size: data["fileLength"].as_u64().unwrap_or_default(),
                    });
                }
            }
            net::batch(
                state,
                downloads,
                job,
                "Installing permitted CurseForge files",
            )
            .await?;
            let prefix = manifest["overrides"]
                .as_str()
                .unwrap_or("overrides")
                .trim_end_matches('/');
            files::safe_path(prefix)?;
            files::extract(path, root, Some(&format!("{prefix}/")), &[])?;
        }
        "multimc" => {
            let folder = if path.join(".minecraft").is_dir() {
                path.join(".minecraft")
            } else {
                path.join("minecraft")
            };
            copy_tree(&folder, root)?;
        }
        "multimc-zip" => {
            files::extract(path, root, Some(".minecraft/"), &[])?;
            files::extract(path, root, Some("minecraft/"), &[])?;
        }
        "folder" => {
            for name in [
                "mods",
                "resourcepacks",
                "shaderpacks",
                "saves",
                "screenshots",
                "config",
                "options.txt",
                "servers.dat",
                "datapacks",
            ] {
                let source = files::child(path, name)?;
                if source.is_dir() {
                    copy_tree(&source, &root.join(name))?;
                } else if source.is_file() {
                    std::fs::copy(source, root.join(name))?;
                }
            }
        }
        _ => files::extract(
            path,
            root,
            None,
            &[
                "eclipe-instance.json".into(),
                ".eclipe/".into(),
                ".eclipe-instance".into(),
            ],
        )?,
    }
    Ok(())
}
pub fn duplicate(state: &State, entry: &Instance, target: &Path) -> Result<()> {
    copy_tree(&state.directory(entry)?, target)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn compatibility_requires_matching_version_and_mod_loader() {
        let instance = Instance {
            version: "1.21.11".into(),
            loader: "fabric".into(),
            ..Default::default()
        };
        let version = json!({"game_versions":["1.21.11"],"loaders":["quilt"]});
        assert!(!compatible(&version, &instance, "mod"));
        assert!(compatible(&version, &instance, "resourcepack"));
    }
    #[test]
    fn detects_multimc_metadata() {
        let body = json!({"components":[{"uid":"net.minecraft","version":"1.21.11"},{"uid":"net.fabricmc.fabric-loader","version":"0.18.0"}]});
        let info = mmc_info(Path::new("Test"), &body, false);
        assert_eq!(info["loader"], "fabric");
        assert_eq!(info["version"], "1.21.11");
    }
}
