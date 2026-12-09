#!/usr/bin/env python3
"""Package BlueObjects with the official BlueJ 6.0.1 Windows x64 bundle."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
HERE = ROOT / "portable"
BLUEJ_URL = "https://github.com/k-pet-group/BlueJ-Greenfoot/releases/download/BLUEJ-RELEASE-6.0.1/BlueJ-windows-6.0.1.zip"
BLUEJ_SHA = "c2efbb012ff1f5f56caf500d8ee1b00552ddce35bf263fab11e35cc0a4fbb971"
VERSION = (ROOT / "VERSION").read_text(encoding="ascii").strip()
NAME = f"BlueObjects-Portable-{VERSION}-win-x64"


def build(options):
    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    extension = ROOT / "build/blueobjects.jar"
    if not extension.is_file():
        raise FileNotFoundError("Build the extension first with ./build.sh")
    with ZipFile(extension) as jar:
        manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8").splitlines()
    if f"Implementation-Version: {VERSION}" not in manifest:
        raise ValueError("The extension version is out of date. Rerun ./build.sh.")
    output = dist / (NAME + ".zip")
    java_bin = Path(options.jdk) / "bin" if options.jdk else None

    with tempfile.TemporaryDirectory(prefix="blueobjects-", dir=dist) as temp:
        work = Path(temp)
        archive_path = options.bluej_zip
        if archive_path is None:
            archive_path = work / "BlueJ-windows.zip"
            with urllib.request.urlopen(BLUEJ_URL, timeout=90) as response, archive_path.open("wb") as out:
                shutil.copyfileobj(response, out)
        with archive_path.open("rb") as source:
            if hashlib.file_digest(source, "sha256").hexdigest() != BLUEJ_SHA:
                raise ValueError("BlueJ archive has unexpected SHA-256; refusing to package")

        package = work / NAME
        package.mkdir()
        with ZipFile(archive_path) as archive:
            archive.extractall(package)
        # Always start BlueJ through the launcher that sets isolation and agent arguments.
        (package / "bluej.exe").unlink(missing_ok=True)
        bluej = package / "bluej"
        (bluej / "BlueJ.exe").unlink(missing_ok=True)
        lib = bluej / "lib"
        extensions = lib / "extensions2"
        extensions.mkdir(exist_ok=True)
        shutil.copyfile(extension, extensions / "blueobjects.jar")

        classes = work / "classes"
        classes.mkdir()
        javac = str(java_bin / "javac") if java_bin else "javac"
        jar = str(java_bin / "jar") if java_bin else "jar"
        subprocess.run([javac, "--release", "21", "-encoding", "UTF-8", "-d", str(classes),
                        str(HERE / "PortableLauncher.java")], check=True)
        subprocess.run([jar, "--create", "--file", str(package / "launcher.jar"), "--main-class",
                        "blueobjects.portable.PortableLauncher", "-C", str(classes), "."], check=True)

        starter = (HERE / "BlueObjects.cmd").read_text(encoding="ascii")
        (package / "BlueObjects.cmd").write_bytes(starter.replace("\n", "\r\n").encode("ascii"))
        shutil.copyfile(HERE / "ANLEITUNG.md", package / "ANLEITUNG.md")
        staged = work / output.name
        with ZipFile(staged, "w", ZIP_DEFLATED, compresslevel=1) as archive:
            for file in sorted(package.rglob("*")):
                if file.is_file():
                    archive.write(file, file.relative_to(work))
        staged.replace(output)
    return output


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bluej-zip", type=Path, help="Use a previously downloaded official BlueJ ZIP")
    parser.add_argument("--jdk", type=Path, default=os.environ.get("JAVA_HOME"))
    print(build(parser.parse_args()))
