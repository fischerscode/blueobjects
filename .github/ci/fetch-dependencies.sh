#!/usr/bin/env bash
set -euo pipefail

deps=${1:?Pass the dependency output directory}
mkdir -p "$deps/bluej" "$deps/asm"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT

download() {
  local url=$1 file=$2 expected=$3
  curl --proto '=https' --fail --silent --show-error --location --retry 3 "$url" --output "$file"
  printf '%s  %s\n' "$expected" "$file" | sha256sum --check
}

bluej_release=https://github.com/k-pet-group/BlueJ-Greenfoot/releases/download/BLUEJ-RELEASE-6.0.1
download "$bluej_release/BlueJ-generic-6.0.1.jar" "$scratch/installer.jar" \
  43727fe3ce0db23f67d35f450a9f95801ff557ef935698be86b8a236622c45c6
unzip -p "$scratch/installer.jar" bluej-dist.jar > "$scratch/bluej-dist.jar"
unzip -p "$scratch/bluej-dist.jar" lib/bluej.jar > "$deps/bluej/bluej.jar"

maven=https://repo.maven.apache.org/maven2
javafx() {
  local module=javafx-$1 file=javafx-$1-23.0.2-linux.jar
  download "$maven/org/openjfx/$module/23.0.2/$file" "$deps/bluej/$file" "$2"
}
asm() {
  local module=$1 file=$1-9.9.jar
  download "$maven/org/ow2/asm/$module/9.9/$file" "$deps/asm/$file" "$2"
}

javafx base 93cf67fe6f0e2c0b6f6b3134aa218b576b144cb5e114d210651b2594a9d15640
javafx graphics 809376faff637c5bbbacbdff710e2e1f9d523c1e344020124a2735aca04daa28
javafx controls 2c10d1e7e9354e1cd573bde2e47a16c72cfb8e86604830ac29cd2b65523fd1ec
asm asm 03d99a74ad1ee5c71334ef67437f4ef4fe3488caa7c96d8645abc73c8e2017d4
asm asm-commons db2f6f26150bbe7c126606b4a1151836bcc22a1e05a423b3585698bece995ff8
asm asm-tree 42178f3775c9c63f9e5e1446747d29b4eca4d91bd6e75e5c43cfa372a47d38c6
asm asm-analysis 6a15d28e8bd29ba4fd5bca4baf9b50e8fba2d7b51fbf78cfa0c875a7214c678b
