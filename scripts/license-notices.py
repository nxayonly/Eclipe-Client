"""Collect license declarations and notices from the installed production dependencies."""
import json
import os
from pathlib import Path
import re
import shutil
import subprocess

root = Path(__file__).resolve().parents[1]
notices = ["Eclipe Client — third-party dependency notices\n"]
seen = set()

def append(label, license_id, path):
    notices.append(f"\n{'=' * 70}\n{label} | {license_id or 'See package metadata'}\n")
    if not path or not path.is_dir():
        return
    for file in sorted(path.iterdir()):
        if not file.is_file() or not re.match(r"^(license|licence|copying|notice)([._-]|$)", file.name, re.I):
            continue
        if file.stat().st_size > 500_000:
            continue
        data = file.read_text(encoding="utf-8", errors="replace").strip()
        if data in seen or not data:
            continue
        seen.add(data)
        notices.append(f"\n{file.name}\n\n{data}\n")

lock = json.loads((root / "package-lock.json").read_text(encoding="utf-8"))
for name, package in sorted(lock["packages"].items()):
    if name and not package.get("dev") and (root / name / "package.json").is_file():
        resolved = json.loads((root / name / "package.json").read_text(encoding="utf-8"))
        append(f"{resolved['name']} {resolved['version']}", resolved.get("license"), root / name)

cargo_home = Path(os.environ.get("CARGO_HOME", Path.home() / ".cargo"))
cargo = shutil.which("cargo") or cargo_home / "bin" / "cargo.exe"
tree = subprocess.check_output(
    [str(cargo), "tree", "--manifest-path", str(root / "src-tauri" / "Cargo.toml"),
     "--target", "x86_64-pc-windows-msvc", "--edges", "normal", "--prefix", "none", "--format", "{p}|{l}"],
    encoding="utf-8",
)
for line in sorted(set(tree.splitlines())):
    match = re.match(r"^([^ ]+) v([^ |]+)(?: \(.+?\))?\|(.+?)(?: \(\*\))?$", line)
    if not match:
        continue
    name, version, license_id = match.groups()
    if name == "eclipe-client":
        continue
    locations = list((cargo_home / "registry" / "src").glob(f"*/{name}-{version}"))
    append(f"{name} {version}", license_id, locations[0] if locations else None)

(root / "public" / "licenses.txt").write_text("\n".join(notices), encoding="utf-8")
