"""Archive the reproducible project source and bundled artwork."""
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(__file__).resolve().parents[1]
version = json.loads((root / "src-tauri/tauri.conf.json").read_text(encoding="utf-8"))["version"]
archive = root / f"Eclipe-Client-{version}-source.zip"
files = [
    ".env.example", ".gitignore", "README.md", "LICENSE", "index.html",
    "package.json", "package-lock.json", "tsconfig.json", "vite.config.ts",
    "setup.bat", "dev.bat", "build.bat",
]
folders = ["src", "public", "tests", "scripts", "src-tauri/src", "src-tauri/icons", "src-tauri/capabilities"]
for folder in folders:
    files.extend(str(p.relative_to(root)) for p in (root / folder).rglob("*") if p.is_file() and "__pycache__" not in p.parts)
files.extend(f"src-tauri/{name}" for name in ["Cargo.toml", "Cargo.lock", "build.rs", "tauri.conf.json", "installer-hooks.nsh"])
files.extend(str(p.relative_to(root)) for p in (root / "src-tauri/resources").iterdir() if p.is_file())
files.extend(f"game-menu/{name}" for name in ["build.gradle", "settings.gradle", "gradlew", "gradlew.bat"])
for folder in ["game-menu/src", "game-menu/gradle"]:
    files.extend(str(p.relative_to(root)) for p in (root / folder).rglob("*") if p.is_file())
with ZipFile(archive, "w", ZIP_DEFLATED, compresslevel=7) as bundle:
    for name in sorted(files):
        bundle.write(root / name, f"Eclipe-Client/{Path(name).as_posix()}")
with ZipFile(archive) as bundle:
    invalid = bundle.testzip()
    if invalid:
        raise RuntimeError(f"Invalid archive entry {invalid}")
print(archive)
