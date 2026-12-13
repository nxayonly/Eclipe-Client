use anyhow::{anyhow, bail, Result};
use serde_json::{json, Value};
use std::{
    fs, io,
    path::{Component, Path, PathBuf},
};
use uuid::Uuid;

pub fn safe_path(value: &str) -> Result<PathBuf> {
    let path = Path::new(value);
    if value.is_empty() || value.contains([':', '\0']) || path.is_absolute() {
        bail!("Invalid relative path");
    }
    for part in path.components() {
        let Component::Normal(name) = part else {
            bail!("Path escapes its directory");
        };
        let name = name
            .to_str()
            .ok_or_else(|| anyhow!("Invalid filename encoding"))?;
        let stem = name.split('.').next().unwrap_or_default().to_uppercase();
        if name.ends_with([' ', '.'])
            || name
                .chars()
                .any(|c| c.is_control() || "<>\"|?*".contains(c))
            || matches!(
                stem.as_str(),
                "CON" | "PRN" | "AUX" | "NUL" | "CONIN$" | "CONOUT$"
            )
            || ((stem.starts_with("COM") || stem.starts_with("LPT"))
                && stem[3..]
                    .chars()
                    .next()
                    .is_some_and(|c| "123456789¹²³".contains(c)))
        {
            bail!("Invalid Windows filename");
        }
    }
    Ok(path.to_path_buf())
}
pub fn child(root: &Path, name: &str) -> Result<PathBuf> {
    let path = safe_path(name)?;
    let mut target = root.to_path_buf();
    for component in path.components() {
        target.push(component);
        match fs::symlink_metadata(&target) {
            Ok(meta) => {
                #[cfg(windows)]
                {
                    use std::os::windows::fs::MetadataExt;
                    if meta.file_attributes() & 0x400 != 0 {
                        bail!("Reparse points are unavailable.");
                    }
                }
                if meta.file_type().is_symlink() {
                    bail!("Symbolic links are unavailable.");
                }
            }
            Err(err) if err.kind() == io::ErrorKind::NotFound => {}
            Err(err) => return Err(err.into()),
        }
    }
    Ok(target)
}
pub fn archive_name(value: &str) -> Result<String> {
    if value.contains('\\') || value.split('/').any(|p| matches!(p, "." | "..")) {
        bail!("Unsafe archive entry");
    }
    let name = value.trim_end_matches('/');
    safe_path(name)?;
    Ok(name.into())
}
pub fn extract(path: &Path, root: &Path, prefix: Option<&str>, exclude: &[String]) -> Result<()> {
    let mut zip = zip::ZipArchive::new(fs::File::open(path)?)?;
    let mut total = 0u64;
    for i in 0..zip.len() {
        let file = zip.by_index(i)?;
        archive_name(file.name())?;
        if file
            .unix_mode()
            .is_some_and(|mode| mode & 0o170000 == 0o120000)
        {
            bail!("Archive contains a symbolic link");
        }
        total = total
            .checked_add(file.size())
            .ok_or_else(|| anyhow!("Archive is too large"))?;
        if total > 48 * 1024 * 1024 * 1024 {
            bail!("Unpacked archive exceeds 48 GB");
        }
    }
    for i in 0..zip.len() {
        let mut file = zip.by_index(i)?;
        let name = match prefix {
            Some(prefix) => match file.name().strip_prefix(prefix) {
                Some(v) => v.to_owned(),
                None => continue,
            },
            None => file.name().to_owned(),
        };
        if name.is_empty() || exclude.iter().any(|p| name.starts_with(p)) {
            continue;
        }
        let output = child(root, &archive_name(&name)?)?;
        if file.is_dir() {
            fs::create_dir_all(output)?;
            continue;
        }
        if let Some(parent) = output.parent() {
            fs::create_dir_all(parent)?;
        }
        io::copy(&mut file, &mut fs::File::create(output)?)?;
    }
    Ok(())
}
pub fn pack(source: &Path, target: &Path) -> Result<()> {
    let tmp = target.with_extension(format!("{}.tmp", Uuid::new_v4()));
    let mut zip = zip::ZipWriter::new(fs::File::create(&tmp)?);
    let result = (|| -> Result<()> {
        zip_dir(&mut zip, source, source)?;
        zip.finish()?;
        fs::rename(&tmp, target)?;
        Ok(())
    })();
    if result.is_err() {
        let _ = fs::remove_file(&tmp);
    }
    result
}
fn zip_dir(zip: &mut zip::ZipWriter<fs::File>, base: &Path, dir: &Path) -> Result<()> {
    for item in fs::read_dir(dir)? {
        let path = item?.path();
        let relative = path
            .strip_prefix(base)?
            .to_string_lossy()
            .replace('\\', "/");
        child(base, &relative)?;
        let option = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated)
            .large_file(true);
        if path.is_dir() {
            zip.add_directory(format!("{relative}/"), option)?;
            zip_dir(zip, base, &path)?;
        } else if path.is_file() {
            zip.start_file(relative, option)?;
            io::copy(&mut fs::File::open(path)?, zip)?;
        }
    }
    Ok(())
}
pub fn contents(root: &Path) -> Result<Vec<Value>> {
    if !root.exists() {
        return Ok(vec![]);
    }
    let mut entries = Vec::new();
    for item in fs::read_dir(root)? {
        let item = item?;
        let name = item.file_name().to_string_lossy().into_owned();
        if child(root, &name).is_err() {
            continue;
        }
        let meta = item.metadata()?;
        let modified = meta
            .modified()
            .ok()
            .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
            .map(|d| d.as_secs());
        entries.push(json!({ "name": name, "directory": meta.is_dir(), "size": meta.len(), "modified": modified }));
    }
    entries.sort_by_key(|e| {
        (
            !e["directory"].as_bool().unwrap_or_default(),
            e["name"].to_string().to_lowercase(),
        )
    });
    Ok(entries)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejects_unsafe_paths() {
        for path in [
            "../a",
            "mods/../secret",
            "C:/Windows",
            "/secret",
            "mods/NUL.txt",
            "file. ",
            "mods/COM1.jar",
        ] {
            assert!(safe_path(path).is_err(), "{path}");
        }
        assert!(archive_name("mods\\bad.jar").is_err());
        assert!(safe_path("mods/my-resource.jar").is_ok());
    }
    #[test]
    fn archive_roundtrip_and_escape_rejection() {
        let tmp = tempfile::tempdir().unwrap();
        let source = tmp.path().join("source");
        let dest = tmp.path().join("dest");
        fs::create_dir(&source).unwrap();
        fs::write(source.join("test.txt"), "hello").unwrap();
        let archive = tmp.path().join("backup.zip");
        pack(&source, &archive).unwrap();
        extract(&archive, &dest, None, &[]).unwrap();
        assert_eq!(fs::read_to_string(dest.join("test.txt")).unwrap(), "hello");
        let malicious = tmp.path().join("unsafe.zip");
        let mut zip = zip::ZipWriter::new(fs::File::create(&malicious).unwrap());
        zip.start_file("../oops", zip::write::SimpleFileOptions::default())
            .unwrap();
        zip.finish().unwrap();
        assert!(extract(&malicious, &dest, None, &[]).is_err());
    }
}
