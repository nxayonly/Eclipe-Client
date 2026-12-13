use crate::{
    db::{now, Settings},
    State,
};
use anyhow::{anyhow, bail, Context, Result};
use futures::StreamExt;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sha1::Sha1;
use sha2::{Digest, Sha512};
use std::{
    path::Path,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc,
    },
    time::{Duration, Instant},
};
use tokio::io::{AsyncReadExt, AsyncWriteExt};

pub const MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
pub const MODRINTH: &str = "https://api.modrinth.com/v2";
pub fn approved(url: &url::Url) -> bool {
    if url.scheme() != "https"
        || !url.username().is_empty()
        || url.password().is_some()
        || url.port().is_some()
    {
        return false;
    }
    let host = url.host_str().unwrap_or_default();
    [
        "mojang.com",
        "minecraft.net",
        "minecraftservices.com",
        "modrinth.com",
        "modrinthcdn.com",
        "fabricmc.net",
        "quiltmc.org",
        "minecraftforge.net",
        "neoforged.net",
        "maven.neoforged.net",
        "maven.apache.org",
        "repo.maven.apache.org",
        "repo1.maven.org",
        "maven.minecraftforge.net",
        "curseforge.com",
        "github.com",
        "githubusercontent.com",
        "azureedge.net",
        "xboxlive.com",
        "login.microsoftonline.com",
    ]
    .iter()
    .any(|domain| host == *domain || host.ends_with(&format!(".{domain}")))
}
pub fn client(settings: &Settings) -> Result<reqwest::Client> {
    let mut builder = reqwest::Client::builder()
        .user_agent(concat!("EclipeClient/", env!("CARGO_PKG_VERSION"), " (com.eclipe.arcanum)"))
        .timeout(Duration::from_secs(settings.timeout.clamp(10, 300)))
        .connect_timeout(Duration::from_secs(settings.timeout.clamp(10, 45)))
        .redirect(reqwest::redirect::Policy::custom(|attempt| {
            if attempt.previous().len() >= 5 || !approved(attempt.url()) {
                attempt.error("Untrusted redirect")
            } else {
                attempt.follow()
            }
        }));
    if !settings.proxy.trim().is_empty() {
        builder = builder.proxy(reqwest::Proxy::all(&settings.proxy)?);
    }
    Ok(builder.build()?)
}
pub async fn json(http: &reqwest::Client, url: &str) -> Result<Value> {
    let url = url::Url::parse(url)?;
    if !approved(&url) {
        bail!("Source URL is outside the launcher allowlist");
    }
    Ok(http
        .get(url)
        .send()
        .await?
        .error_for_status()?
        .json()
        .await?)
}
fn cache_path(state: &State, url: &str) -> std::path::PathBuf {
    state
        .root
        .join("cache")
        .join(format!("{:x}.json", Sha1::digest(url)))
}
pub async fn cached_for_job(state: &State, url: &str, max_age: u64, job: &Job) -> Result<Value> {
    if !job.offline {
        return cached(state, url, max_age).await;
    }
    let data = tokio::fs::read(cache_path(state, url))
        .await
        .context("Required version metadata is missing. Repair the instance while online.")?;
    serde_json::from_slice(&data)
        .context("Cached version metadata is unreadable. Repair the instance while online.")
}
pub async fn cached(state: &State, url: &str, max_age: u64) -> Result<Value> {
    let path = cache_path(state, url);
    let local = || -> Result<Value> { Ok(serde_json::from_slice(&std::fs::read(&path)?)?) };
    if path
        .metadata()
        .ok()
        .and_then(|m| m.modified().ok())
        .and_then(|t| t.elapsed().ok())
        .is_some_and(|a| a.as_secs() <= max_age)
    {
        if let Ok(v) = local() {
            return Ok(v);
        }
    }
    match json(&state.http()?, url).await {
        Ok(value) => {
            let tmp = path.with_extension(uuid::Uuid::new_v4().to_string());
            tokio::fs::write(&tmp, serde_json::to_vec(&value)?).await?;
            tokio::fs::rename(&tmp, &path).await?;
            Ok(value)
        }
        Err(err) => local().context(err.to_string()),
    }
}

#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Progress {
    pub id: String,
    pub label: String,
    pub instance: String,
    pub status: String,
    pub task: String,
    pub done: u64,
    pub total: u64,
    pub speed: u64,
    pub updated: u64,
    pub error: String,
}
pub struct Job {
    pub row: std::sync::Mutex<Progress>,
    pub cancel: AtomicBool,
    pub paused: AtomicBool,
    pub offline: bool,
    started: std::sync::Mutex<Instant>,
}
impl Job {
    pub fn new(id: String, label: String, instance: String, offline: bool) -> Arc<Self> {
        Arc::new(Self {
            row: Progress {
                id,
                label,
                instance,
                status: "queued".into(),
                task: String::new(),
                done: 0,
                total: 0,
                speed: 0,
                updated: now(),
                error: String::new(),
            }
            .into(),
            cancel: false.into(),
            paused: false.into(),
            offline,
            started: Instant::now().into(),
        })
    }
    pub fn snapshot(&self) -> Progress {
        self.row.lock().unwrap().clone()
    }
    pub fn phase(&self, status: &str, task: &str, total: u64) {
        let mut row = self.row.lock().unwrap();
        row.status = status.into();
        row.task = task.into();
        row.total = total;
        row.done = 0;
        row.speed = 0;
        row.updated = now();
        *self.started.lock().unwrap() = Instant::now();
    }
    pub fn finish(&self, result: &Result<()>) {
        let mut row = self.row.lock().unwrap();
        row.status = match (result.is_ok(), self.cancel.load(Ordering::Relaxed)) {
            (true, _) => "completed",
            (_, true) => "cancelled",
            _ => "failed",
        }
        .into();
        row.error = result
            .as_ref()
            .err()
            .map(|e| format!("{e:#}"))
            .unwrap_or_default();
        row.speed = 0;
        row.updated = now();
    }
    fn advance(&self, bytes: u64, transferring: bool) {
        let mut row = self.row.lock().unwrap();
        row.done += bytes;
        if transferring {
            row.speed = (row.done as f64
                / self
                    .started
                    .lock()
                    .unwrap()
                    .elapsed()
                    .as_secs_f64()
                    .max(0.1)) as u64;
        }
        row.updated = now();
    }
    pub async fn ready(&self) -> Result<()> {
        loop {
            if self.cancel.load(Ordering::Relaxed) {
                bail!("Download cancelled");
            }
            if !self.paused.load(Ordering::Relaxed) {
                return Ok(());
            }
            tokio::time::sleep(Duration::from_millis(125)).await;
        }
    }
}
#[derive(Clone)]
pub struct FileSpec {
    pub url: String,
    pub path: std::path::PathBuf,
    pub hash: String,
    pub size: u64,
}
pub fn spec(value: &Value, path: std::path::PathBuf) -> Result<FileSpec> {
    Ok(FileSpec {
        url: value["url"]
            .as_str()
            .ok_or_else(|| anyhow!("Download URL missing"))?
            .into(),
        path,
        hash: value["sha1"].as_str().unwrap_or_default().into(),
        size: value["size"].as_u64().unwrap_or_default(),
    })
}
pub async fn verify(path: &Path, size: u64, hash: &str) -> Result<bool> {
    let Ok(mut file) = tokio::fs::File::open(path).await else {
        return Ok(false);
    };
    let length = file.metadata().await?.len();
    if length == 0 || (size > 0 && length != size) {
        return Ok(false);
    }
    if hash.is_empty() {
        return Ok(true);
    }
    let mut sha1 = Sha1::new();
    let mut sha512 = Sha512::new();
    let mut buffer = vec![0u8; 65536];
    loop {
        let length = file.read(&mut buffer).await?;
        if length == 0 {
            break;
        }
        if hash.len() == 128 {
            sha512.update(&buffer[..length]);
        } else {
            sha1.update(&buffer[..length]);
        }
    }
    let actual = if hash.len() == 128 {
        format!("{:x}", sha512.finalize())
    } else {
        format!("{:x}", sha1.finalize())
    };
    Ok(actual.eq_ignore_ascii_case(hash))
}
struct DownloadSlot<'a>(&'a std::sync::atomic::AtomicUsize);
impl Drop for DownloadSlot<'_> {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::Release);
    }
}
async fn download_slot<'a>(state: &'a State, limit: usize, job: &Job) -> Result<DownloadSlot<'a>> {
    loop {
        job.ready().await?;
        if state
            .active_downloads
            .try_update(Ordering::AcqRel, Ordering::Acquire, |active| {
                (active < limit).then_some(active + 1)
            })
            .is_ok()
        {
            return Ok(DownloadSlot(&state.active_downloads));
        }
        tokio::time::sleep(Duration::from_millis(60)).await;
    }
}
struct Temporary(std::path::PathBuf);
impl Drop for Temporary {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}
pub async fn fetch(state: &State, file: &FileSpec, job: &Job) -> Result<()> {
    job.ready().await?;
    if verify(&file.path, file.size, &file.hash).await? {
        job.advance(file.size, false);
        return Ok(());
    }
    if job.offline {
        bail!(
            "{} is missing or damaged. Repair the instance while online.",
            file.path.file_name().unwrap_or_default().to_string_lossy()
        );
    }
    let url = url::Url::parse(&file.url)?;
    if !approved(&url) {
        bail!(
            "Untrusted file origin: {}",
            url.host_str().unwrap_or_default()
        );
    }
    let parent = file
        .path
        .parent()
        .ok_or_else(|| anyhow!("Missing destination directory"))?;
    tokio::fs::create_dir_all(parent).await?;
    let settings = state.settings()?;
    let _slot = download_slot(state, settings.connections.clamp(1, 16), job).await?;
    let http = state.http()?;
    let mut last = None;
    for attempt in 0..=settings.retries.min(5) {
        job.ready().await?;
        let temporary = Temporary(parent.join(format!(".eclipe-{}.part", uuid::Uuid::new_v4())));
        let temporary_path = &temporary.0;
        let mut received = 0u64;
        let mut counted = 0u64;
        let result = async {
            let response = http
                .get(url.clone())
                .timeout(Duration::from_secs(7200))
                .send()
                .await?
                .error_for_status()?;
            let expected = response.content_length().unwrap_or_default();
            let mut stream = response.bytes_stream();
            let mut writer = tokio::fs::File::create(temporary_path).await?;
            let start = Instant::now();
            loop {
                job.ready().await?;
                let next = tokio::select! {
                    chunk = stream.next() => chunk,
                    _ = tokio::time::sleep(Duration::from_millis(250)) => continue,
                };
                let Some(chunk) = next else {
                    break;
                };
                let buffer = chunk?;
                received += buffer.len() as u64;
                if file.size > 0 && received > file.size {
                    bail!("Download exceeds its declared size");
                }
                if received > 4 * 1024 * 1024 * 1024 {
                    bail!("Download exceeds the launcher file limit");
                }
                writer.write_all(&buffer).await?;
                job.advance(buffer.len() as u64, true);
                counted += buffer.len() as u64;
                if settings.bandwidth > 0 {
                    let target = Duration::from_secs_f64(
                        received as f64
                            * state.active_downloads.load(Ordering::Relaxed).max(1) as f64
                            / settings.bandwidth as f64,
                    );
                    let end = start + target;
                    while Instant::now() < end {
                        job.ready().await?;
                        tokio::time::sleep(
                            end.saturating_duration_since(Instant::now())
                                .min(Duration::from_millis(125)),
                        )
                        .await;
                    }
                }
            }
            writer.sync_all().await?;
            drop(writer);
            if !verify(
                temporary_path,
                if file.size == 0 { expected } else { file.size },
                &file.hash,
            )
            .await?
            {
                bail!("File integrity check failed");
            }
            job.ready().await?;
            tokio::fs::rename(temporary_path, &file.path).await?;
            Ok::<(), anyhow::Error>(())
        }
        .await;
        match result {
            Ok(()) => return Ok(()),
            Err(err) => {
                {
                    let mut row = job.row.lock().unwrap();
                    row.done = row.done.saturating_sub(counted);
                }
                last = Some(err);
                if attempt < settings.retries.min(5) {
                    tokio::time::sleep(Duration::from_millis(250 * (attempt + 1) as u64)).await;
                }
            }
        }
    }
    Err(last.unwrap_or_else(|| anyhow!("Download failed"))).with_context(|| {
        format!(
            "Could not download {}",
            file.path.file_name().unwrap_or_default().to_string_lossy()
        )
    })
}
pub async fn batch(state: &State, files: Vec<FileSpec>, job: &Job, task: &str) -> Result<()> {
    let (status, task) = if job.offline {
        ("checking", "Checking installed files")
    } else {
        ("downloading", task)
    };
    job.phase(status, task, files.iter().map(|f| f.size).sum());
    let parallel = state.settings()?.connections.clamp(1, 16);
    let mut pending = futures::stream::iter(
        files
            .into_iter()
            .map(|spec| async move { fetch(state, &spec, job).await }),
    )
    .buffer_unordered(parallel);
    while let Some(result) = pending.next().await {
        result?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn offline_job_uses_cached_metadata_and_files() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let state = State::new(temp.path().into())?;
        let job = Job::new("offline".into(), "Offline test".into(), String::new(), true);
        assert!(cached_for_job(&state, MANIFEST, 0, &job)
            .await
            .unwrap_err()
            .to_string()
            .contains("metadata is missing"));
        tokio::fs::write(cache_path(&state, MANIFEST), b"{\"versions\":[]}").await?;
        assert_eq!(
            cached_for_job(&state, MANIFEST, 0, &job).await?["versions"],
            serde_json::json!([])
        );

        let spec = FileSpec {
            url: "invalid download URL".into(),
            path: temp.path().join("cached.jar"),
            hash: format!("{:x}", Sha1::digest(b"verified")),
            size: 8,
        };
        assert!(fetch(&state, &spec, &job)
            .await
            .unwrap_err()
            .to_string()
            .contains("missing or damaged"));
        tokio::fs::write(&spec.path, b"verified").await?;
        fetch(&state, &spec, &job).await?;
        tokio::fs::write(&spec.path, b"modified").await?;
        assert!(fetch(&state, &spec, &job)
            .await
            .unwrap_err()
            .to_string()
            .contains("missing or damaged"));
        Ok(())
    }
    #[tokio::test]
    async fn verifies_content_hash() {
        let folder = tempfile::tempdir().unwrap();
        let path = folder.path().join("file");
        tokio::fs::write(&path, b"abc").await.unwrap();
        assert!(verify(&path, 3, "a9993e364706816aba3e25717850c26c9cd0d89d")
            .await
            .unwrap());
        assert!(
            !verify(&path, 3, "a9993e364706816aba3e25717850c26c9cd0d899")
                .await
                .unwrap()
        );
        assert!(!verify(&path, 4, "").await.unwrap());
    }
    #[tokio::test]
    async fn cancellation_exits_even_when_paused() {
        let job = Job::new("1".into(), "Test".into(), String::new(), false);
        job.paused.store(true, Ordering::Relaxed);
        job.cancel.store(true, Ordering::Relaxed);
        assert!(job.ready().await.is_err());
    }
}
