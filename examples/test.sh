#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
"${JAVA_BIN}javac" --release 21 -d "$out" Liste/*.java tests/ListeTest.java
"${JAVA_BIN}java" -ea -cp "$out" ListeTest
"${JAVA_BIN}javac" --release 21 -d "$out" Kompositum/*.java tests/DateibaumTest.java
"${JAVA_BIN}java" -ea -cp "$out" DateibaumTest
