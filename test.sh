#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
test -f build/blueobjects.jar || { echo "Run ./build.sh first"; exit 1; }
testdir="$(mktemp -d)"
trap 'rm -rf "$testdir"' EXIT
mkdir -p "$testdir/project" "$testdir/driver"
"${JAVA_BIN}javac" --release 21 -cp build/blueobjects.jar -d "$testdir/driver" \
  portable/PortableLauncher.java $(find src/test/java -name "*.java")
"${JAVA_BIN}javac" --release 21 -g -cp "$testdir/driver" -d "$testdir/project" src/test/fixture/*.java
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.agent.VisibleReachabilityTest
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ui.MethodRowsTest
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ui.SequenceHistoryTest
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ui.SequenceViewportTest
"${JAVA_BIN}java" -cp "$testdir/driver" blueobjects.portable.LauncherConfigTest "$testdir/portable"
if [[ -n ${BLUEJ_LIB:-} ]]; then
  diagram_cp="$testdir/driver:build/blueobjects.jar:$BLUEJ_LIB/*"
  "${JAVA_BIN}javac" --release 21 -cp "$diagram_cp" -d "$testdir/driver" src/test/diagram/blueobjects/ui/*.java
  "${JAVA_BIN}java" -cp "$diagram_cp" blueobjects.ui.RouteSpacingTest
  "${JAVA_BIN}java" -cp "$diagram_cp" blueobjects.ui.SequenceActivationTest
  "${JAVA_BIN}java" -cp "$diagram_cp" blueobjects.ui.SequenceArrowTest
fi
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.AgentIntegrationTest \
  build/blueobjects.jar "$testdir/project" "$testdir/exchange"
"${JAVA_BIN}java" -cp "$testdir/driver:build/blueobjects.jar" blueobjects.ValueFlowIntegrationTest \
  build/blueobjects.jar "$testdir/project" "$testdir/values-exchange"
