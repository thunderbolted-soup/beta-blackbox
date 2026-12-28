#!/usr/bin/env bash
# Декомпилирует Beta 1.7.3 с именами biny в local/mcsrc. Около минуты.
set -euo pipefail
cd "$(dirname "$0")/.."
jdk="$(ls -d "$HOME"/.jdks/corretto-21* 2>/dev/null | tail -1)"
export JAVA_HOME="${JAVA_HOME_21:-$(cygpath -m "${jdk:-$JAVA_HOME}")}"   # нужен JDK 21
tools/mcsrc/gradlew -p tools/mcsrc genSources --console=plain -q
jar=$(find tools/mcsrc/.gradle "$HOME/.gradle/caches/fabric-loom/minecraftMaven" -path '*merged*b1.7.3*' -name '*-sources.jar' -printf '%T@ %p\n' | sort -n | tail -1 | cut -d' ' -f2-)
rm -rf local/mcsrc; mkdir -p local/mcsrc
unzip -qo "$jar" -d local/mcsrc
echo "local/mcsrc: $(find local/mcsrc -name '*.java' | wc -l) файлов"
