#!/usr/bin/env python3
"""Stage the extension JAR for a GitHub release."""
from pathlib import Path
import shutil
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
VERSION = (ROOT / "VERSION").read_text(encoding="ascii").strip()


def build():
    extension = ROOT / "build" / "blueobjects.jar"
    if not extension.is_file():
        raise SystemExit("Build the extension first with ./build.sh.")
    with ZipFile(extension) as jar:
        manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8").splitlines()
    if f"Implementation-Version: {VERSION}" not in manifest:
        raise SystemExit("The extension version is out of date. Rerun ./build.sh.")

    target = ROOT / "dist" / f"release-v{VERSION}"
    target.mkdir(parents=True, exist_ok=True)
    output = target / extension.name
    with tempfile.TemporaryDirectory(dir=target.parent) as temp:
        jar = Path(temp) / extension.name
        shutil.copyfile(extension, jar)
        jar.replace(output)
    print(output)


if __name__ == "__main__":
    build()
