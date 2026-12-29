#!/bin/sh
# Desktop test of rvc_left_drawer.jar: loads the patched classes ahead of the
# stock ones (as the unit does), with every class verified by the JVM, and
# checks positions and key mapping on a fake scene. Build first (build.sh).
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
LSD_JAR=${LSD_JAR:-$HERE/../_workspace/out/lsd.jar}
JAR=$HERE/rvc_left_drawer.jar
OUT=$HERE/build/test

for f in "$LSD_JAR" "$JAR"; do
    [ -f "$f" ] || { echo "missing: $f" >&2; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$OUT"
javac -nowarn -d "$OUT" "$HERE/test/stub/de/esolutions/graphics/ealswigJNI.java"
javac -nowarn -cp "$OUT:$JAR:$LSD_JAR" -d "$OUT" "$HERE/test/Harness.java"
java -Xverify:all -cp "$OUT:$JAR:$LSD_JAR" Harness
