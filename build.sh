#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${BLUEJ_LIB:?Set BLUEJ_LIB to the lib directory of BlueJ 6 (contains bluej.jar and JavaFX jars)}"
: "${ASM_DIR:?Set ASM_DIR to a directory containing ASM 9.9 core, commons, tree and analysis jars}"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
version=$(< VERSION)
mkdir -p build/classes build/bundle
rm -rf build/classes build/bundle
mkdir -p build/classes build/bundle
"${JAVA_BIN}javac" --release 21 -encoding UTF-8 -cp "$BLUEJ_LIB/*:$ASM_DIR/*" -d build/classes $(find src/main/java -name '*.java')
if [ -d src/main/resources ]; then cp -r src/main/resources/. build/classes/; fi
cp -r build/classes/. build/bundle/
for dependency in asm asm-commons asm-tree asm-analysis; do
  (cd build/bundle && "${JAVA_BIN}jar" xf "$ASM_DIR/$dependency-9.9.jar")
done
rm -f build/bundle/module-info.class build/bundle/META-INF/MANIFEST.MF
find build/bundle/META-INF -name module-info.class -delete
cp licenses/ASM.txt build/bundle/META-INF/LICENSE-ASM.txt
cat > build/manifest.mf <<MANIFEST
Manifest-Version: 1.0
Implementation-Version: $version
Main-Class: blueobjects.ui.BlueObjectsExtension
Premain-Class: blueobjects.agent.Agent

MANIFEST
"${JAVA_BIN}jar" cfm build/blueobjects.jar build/manifest.mf -C build/bundle .
echo "Built build/blueobjects.jar"
