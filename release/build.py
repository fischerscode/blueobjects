#!/usr/bin/env python3
"""Stage the extension and the separate classroom examples for a GitHub release."""
from pathlib import Path
import shutil
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile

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

    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    target = dist / f"release-v{VERSION}"
    target.mkdir(exist_ok=True)
    examples = ROOT / "examples"
    archive_name = f"BlueObjects-Beispiele-{VERSION}.zip"
    with tempfile.TemporaryDirectory(dir=dist) as temp:
        jar = Path(temp) / extension.name
        archive = Path(temp) / archive_name
        shutil.copyfile(extension, jar)
        with ZipFile(archive, "w", ZIP_DEFLATED) as out:
            for name in ("Liste", "Verleih"):
                project = examples / name
                out.write(project / "package.bluej", f"{name}/package.bluej")
                for source in sorted(project.rglob("*.java")):
                    out.write(source, source.relative_to(examples))
        for asset in (jar, archive):
            output = target / asset.name
            asset.replace(output)
            print(output)


if __name__ == "__main__":
    build()
