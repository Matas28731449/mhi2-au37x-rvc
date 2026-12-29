#!/bin/sh
# Builds rvc_left_drawer.jar from the unit's own HMI classes.
#
# Needs:
#   LSD_JAR  lsd.jxe of your unit converted to a jar (github.com/luka-dev/jxe2jar)
#   JCL_JAR  the unit's Java class library (ships with jxe2jar under libs/jcl/)
#   a JDK 17 or newer on PATH (its bundled ASM copy is used; nothing to download)
#
# Both default to the local, git-ignored _workspace/ folder.
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
LSD_JAR=${LSD_JAR:-$HERE/../_workspace/out/lsd.jar}
JCL_JAR=${JCL_JAR:-$HERE/../_workspace/tools/jxe2jar/libs/jcl/MHI2_ER_AU37x_P5089_MU1326/jcl.jar}
OUT=$HERE/rvc_left_drawer.jar
BUILD=$HERE/build

DFM=de/esolutions/hmi/widgets/audi/evo/DrawerFocusManager.class
POPUP=de/esolutions/hmi/widgets/audi/evo/widgets/PopupDrawerController.class
RENDERER=de/esolutions/hmi/widgets/audi/evo/high/widgets/PopupDrawerRendererHigh.class
ASM="--add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"

for f in "$LSD_JAR" "$JCL_JAR"; do
    [ -f "$f" ] || { echo "missing: $f (set LSD_JAR / JCL_JAR)" >&2; exit 1; }
done

rm -rf "$BUILD"
mkdir -p "$BUILD/tool" "$BUILD/stock" "$BUILD/patched" "$BUILD/helper" "$BUILD/jar"

# 1. the patch tool
javac -nowarn $ASM -d "$BUILD/tool" "$HERE/tool/Patcher.java"

# 2. the three stock classes, straight from the unit's own lsd.jar, patched
unzip -q -o "$LSD_JAR" "$DFM" "$POPUP" "$RENDERER" -d "$BUILD/stock"
java $ASM -cp "$BUILD/tool" Patcher dfm "$BUILD/stock/$DFM" "$BUILD/patched/$DFM"
java $ASM -cp "$BUILD/tool" Patcher popup "$BUILD/stock/$POPUP" "$BUILD/patched/$POPUP"
java $ASM -cp "$BUILD/tool" Patcher renderer "$BUILD/stock/$RENDERER" "$BUILD/patched/$RENDERER"

# 3. the helper, compiled against the unit's class library, then rewritten to
#    class-file version 46 for the unit's J9 VM
javac -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$JCL_JAR" \
    -cp "$BUILD/patched:$LSD_JAR" -d "$BUILD/helper" \
    "$HERE/src/rvcmod/leftdrawer/LeftDrawer.java"
java $ASM -cp "$BUILD/tool" Patcher downgrade \
    "$BUILD/helper/rvcmod/leftdrawer/LeftDrawer.class" "$BUILD/jar/rvcmod/leftdrawer/LeftDrawer.class"

# 4. the jar: only these four classes, stored without a manifest
cp -R "$BUILD/patched/de" "$BUILD/jar/"
find "$BUILD/jar" -exec touch -t 202601010000 {} +
rm -f "$OUT"
(cd "$BUILD/jar" && find de rvcmod -type f | LC_ALL=C sort | zip -q -X -@ "$OUT")

unzip -l "$OUT"
shasum -a 256 "$OUT"
