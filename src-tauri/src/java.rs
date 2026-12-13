use crate::{
    db, files,
    net::{self, batch, Job},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use serde_json::{json, Value};
use std::{
    path::{Path, PathBuf},
    time::Duration,
};
use tokio::process::Command;

const RUNTIMES: &str = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";
pub fn command(path: &Path) -> Command {
    let mut command = Command::new(path);
    #[cfg(windows)]
    command.creation_flags(0x08000000);
    for key in [
        "JAVA_TOOL_OPTIONS",
        "_JAVA_OPTIONS",
        "JDK_JAVA_OPTIONS",
        "CLASSPATH",
    ] {
        command.env_remove(key);
    }
    command
}
fn properties(text: &str) -> Option<(u32, bool)> {
    let get = |key: &str| {
        text.lines().find_map(|line| {
            let (name, value) = line.trim().split_once(" = ")?;
            (name == key).then_some(value)
        })
    };
    let version = get("java.version")?;
    let major = version
        .trim_start_matches("1.")
        .split(['.', '-', '+'])
        .next()?
        .parse()
        .ok()?;
    let arch = get("os.arch")?;
    Some((major, matches!(arch, "amd64" | "x86_64")))
}
pub async fn inspect(path: &Path) -> Result<(u32, bool)> {
    let mut child = command(path);
    child
        .kill_on_drop(true)
        .args(["-XshowSettings:properties", "-version"]);
    let out = tokio::time::timeout(Duration::from_secs(10), child.output()).await??;
    if !out.status.success() {
        bail!("Java did not start successfully");
    }
    properties(&String::from_utf8_lossy(&out.stderr))
        .ok_or_else(|| anyhow!("Could not determine Java version and architecture"))
}
fn find(root: &Path, depth: usize, paths: &mut Vec<PathBuf>) {
    if depth == 0 {
        return;
    }
    for dir in std::fs::read_dir(root).into_iter().flatten().flatten() {
        if dir.file_type().is_ok_and(|v| v.is_dir() && !v.is_symlink()) {
            let path = dir.path();
            let candidate = path.join("bin").join("java.exe");
            if candidate.is_file() {
                paths.push(candidate);
            }
            find(&path, depth - 1, paths);
        }
    }
}
pub async fn detect(state: &State) -> Result<Vec<Value>> {
    let mut paths = vec![];
    if let Some(path) = std::env::var_os("JAVA_HOME") {
        paths.push(PathBuf::from(path).join("bin/java.exe"));
    }
    if let Some(path) = std::env::var_os("PATH") {
        paths.extend(std::env::split_paths(&path).map(|entry| entry.join("java.exe")));
    }
    for name in ["ProgramFiles", "LOCALAPPDATA"] {
        if let Some(root) = std::env::var_os(name) {
            let root = PathBuf::from(root);
            for entry in [
                "Java",
                "Eclipse Adoptium",
                "Microsoft",
                "Packages/Microsoft.4297127D64EC6_8wekyb3d8bbwe/LocalCache/Local/runtime",
            ] {
                find(&root.join(entry), 4, &mut paths);
            }
        }
    }
    find(&state.root.join("runtimes"), 3, &mut paths);
    paths.sort();
    paths.dedup();
    let mut result = vec![];
    for path in paths.into_iter().filter(|p| p.is_file()) {
        if let Ok((major, x64)) = inspect(&path).await {
            let data = json!({"path":path,"version":major,"x64":x64});
            state
                .db
                .put("java_runtimes", &path.to_string_lossy(), &data)?;
            result.push(data);
        }
    }
    Ok(result)
}
pub async fn select(
    state: &State,
    instance: &db::Instance,
    metadata: &Value,
    job: &Job,
) -> Result<PathBuf> {
    let settings = state.settings()?;
    let major = metadata["javaVersion"]["majorVersion"]
        .as_u64()
        .unwrap_or(8) as u32;
    let configured = if instance.java.is_empty() {
        &settings.java
    } else {
        &instance.java
    };
    if !configured.is_empty() {
        let path = PathBuf::from(configured);
        if !path.is_absolute()
            || !path
                .file_name()
                .is_some_and(|name| name.eq_ignore_ascii_case("java.exe"))
        {
            bail!("Select an absolute path to java.exe.");
        }
        let (installed, x64) = inspect(&path)
            .await
            .context("The selected Java executable is unusable")?;
        if !x64 || installed != major {
            bail!("This instance requires x64 Java {major}. The selected runtime is Java {installed}.");
        }
        return Ok(path);
    }
    if !settings.auto_java {
        bail!("Select a Java executable or enable automatic Java management.");
    }
    if let Some(runtime) = detect(state)
        .await?
        .into_iter()
        .find(|v| v["version"] == major && v["x64"] == true)
    {
        return Ok(PathBuf::from(runtime["path"].as_str().unwrap_or_default()));
    }
    if job.offline {
        bail!("Java {major} x64 is unavailable. Repair the instance while online.");
    }
    let component = metadata["javaVersion"]["component"]
        .as_str()
        .unwrap_or("jre-legacy");
    let index = net::cached(state, RUNTIMES, 86400).await?;
    let item = &index["windows-x64"][component][0];
    let label = item["version"]["name"]
        .as_str()
        .ok_or_else(|| anyhow!("Mojang does not list a Windows x64 runtime for {component}"))?;
    let base = files::child(
        &state.root.join("runtimes"),
        &format!("{component}/{label}"),
    )?;
    let manifest_file = base.join(".eclipe-runtime.json");
    let manifest_spec = net::spec(&item["manifest"], manifest_file.clone())?;
    net::fetch(state, &manifest_spec, job).await?;
    let manifest: Value = serde_json::from_slice(&tokio::fs::read(manifest_file).await?)?;
    let mut downloads = Vec::new();
    for (path, item) in manifest["files"]
        .as_object()
        .ok_or_else(|| anyhow!("Runtime manifest has no file map"))?
    {
        let target = files::child(&base, path)?;
        match item["type"].as_str() {
            Some("file") => downloads.push(net::spec(&item["downloads"]["raw"], target)?),
            Some("directory") => tokio::fs::create_dir_all(target).await?,
            _ => bail!("Unexpected Windows runtime file type at {path}"),
        }
    }
    batch(state, downloads, job, "Installing Java runtime").await?;
    let path = base.join("bin/java.exe");
    if inspect(&path).await? != (major, true) {
        bail!("Downloaded Java runtime does not match Java {major} x64");
    }
    state.db.put(
        "java_runtimes",
        &path.to_string_lossy(),
        &json!({"path": path,"version":major,"x64":true}),
    )?;
    Ok(path)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn parses_java_8_and_21() {
        assert_eq!(
            properties(" java.version = 1.8.0_81\n os.arch = amd64\n"),
            Some((8, true))
        );
        assert_eq!(
            properties(" java.version = 21.1+5\n os.arch = x86\n"),
            Some((21, false))
        );
    }
}
