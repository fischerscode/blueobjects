#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
test -f build/blueobjects.jar || { echo "Run ./build.sh first"; exit 1; }
testdir="$(mktemp -d)"
trap 'rm -rf "$testdir"' EXIT
mkdir -p "$testdir/project" "$testdir/driver"
"${JAVA_BIN}javac" --release 21 -cp build/blueobjects.jar -d "$testdir/driver" $(find src/test/java -name "*.java")
"${JAVA_BIN}javac" --release 21 -g -cp "$testdir/driver" -d "$testdir/project" src/test/fixture/*.java
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.agent.VisibleReachabilityTest
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ui.MethodRowsTest
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.AgentIntegrationTest \
  build/blueobjects.jar "$testdir/project" "$testdir/exchange"
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ValueFlowIntegrationTest \
  build/blueobjects.jar "$testdir/project" "$testdir/values-exchange"
