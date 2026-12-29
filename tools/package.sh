#!/bin/sh
# Builds the two SD card archives into dist/:
#   mhi2-au37x-rvc-<version>-install-sd.zip     scripts, modified files, jar
#   mhi2-au37x-rvc-<version>-uninstall-sd.zip   scripts, stock files
# plus SHA256SUMS. Usage: tools/package.sh [version]
#
# Each archive holds one folder, mod, to be merged into the mod folder of the
# M.I.B. SD card, and only the files its own script needs.
set -eu

REPO=$(cd "$(dirname "$0")/.." && pwd)
VER=${1:-dev}
NAME=mhi2-au37x-rvc-$VER
DIST=$REPO/dist
MOD=$REPO/fullscreen-camera/MHI2_AU37x
STAMP="$VER ($(date -u +%Y-%m-%d))"
if command -v sha1sum >/dev/null 2>&1; then SHA1=sha1sum; else SHA1="shasum -a 1"; fi

rm -rf "$DIST"
mkdir -p "$DIST"

# build MODE DIR FILES: MODE is install or uninstall, DIR the payload folder
# that holds its 20 camera files, FILES the number of MANIFEST entries.
build() {
    mode=$1; dir=$2; files=$3
    STAGE=$DIST/stage-$mode
    PAY=$STAGE/mod/fullscreen-rvc
    mkdir -p "$PAY/$dir/images" "$PAY/$dir/kzbs"

    cp "$REPO/sd/command.sh" "$REPO/sd/custom.sh" "$STAGE/mod/"
    cp "$REPO/sd/$mode.sh" "$REPO/sd/lib.sh" "$PAY/"
    chmod 755 "$STAGE/mod/command.sh" "$STAGE/mod/custom.sh" "$PAY/$mode.sh"

    if [ "$mode" = install ]; then
        src=$MOD/modification
        mkdir -p "$PAY/left-drawer"
        cp "$REPO/left-drawer/rvc_left_drawer.jar" "$PAY/left-drawer/"
        extra="
mod/fullscreen-rvc/left-drawer/rvc_left_drawer.jar"
    else
        src=$MOD/_originals
        extra=""
    fi
    cp "$src/displaymanager.json" "$PAY/$dir/"
    cp "$src/"*.png "$PAY/$dir/images/"
    cp "$src/"*.kzb "$PAY/$dir/kzbs/"

    echo "$STAMP" > "$PAY/VERSION"
    echo "$mode" > "$PAY/MODE"

    # The scripts run on the unit's shell straight from a FAT card: a carriage
    # return in any of them would stop it at the first line.
    for f in "$STAGE/mod/command.sh" "$STAGE/mod/custom.sh" "$PAY/$mode.sh" "$PAY/lib.sh"; do
        sh -n "$f"
        if LC_ALL=C grep -q "$(printf '\r')" "$f"; then echo "carriage return in $f" >&2; exit 1; fi
        case "$(head -c 9 "$f")" in
            '#!/bin/sh'|'# lib.sh '*) ;;
            *) echo "unexpected first line in $f" >&2; exit 1 ;;
        esac
    done

    # cksum, sha1, size and path of every payload file; the script checks the
    # card against this before it writes anything.
    (cd "$PAY" && find . -type f ! -name MANIFEST | sed 's#^\./##' | LC_ALL=C sort | while read -r f; do
        set -- $(cksum "$f")
        crc=$1; size=$2
        set -- $($SHA1 "$f")
        echo "$crc $1 $size $f"
    done) > "$PAY/MANIFEST"

    # Exactly the files this package's script needs, nothing else.
    expected="mod/command.sh
mod/custom.sh
mod/fullscreen-rvc/$dir/displaymanager.json
mod/fullscreen-rvc/$mode.sh
mod/fullscreen-rvc/MANIFEST
mod/fullscreen-rvc/MODE
mod/fullscreen-rvc/VERSION$extra
mod/fullscreen-rvc/lib.sh"
    expected=$(echo "$expected" | LC_ALL=C sort)
    actual=$(cd "$STAGE" && find mod -type f ! -name '*.png' ! -name '*.kzb' | LC_ALL=C sort)
    [ "$actual" = "$expected" ] || { echo "$mode: unexpected package contents:" >&2; echo "$actual" >&2; exit 1; }
    [ "$(ls "$PAY/$dir/images" | wc -l | tr -d ' ')" = 15 ] || { echo "$mode: expected 15 images" >&2; exit 1; }
    [ "$(ls "$PAY/$dir/kzbs" | wc -l | tr -d ' ')" = 4 ] || { echo "$mode: expected 4 kzb files" >&2; exit 1; }
    [ "$(wc -l < "$PAY/MANIFEST" | tr -d ' ')" = "$files" ] || { echo "$mode: MANIFEST: expected $files entries" >&2; exit 1; }

    (cd "$STAGE" && zip -q -r -X "$DIST/$NAME-$mode-sd.zip" mod)
    rm -rf "$STAGE"
}

# MANIFEST entries: MODE, VERSION, lib.sh, the script, 20 camera files; the
# install package has the jar on top.
build install fullscreen 25
build uninstall stock 24

(cd "$DIST" && if command -v sha256sum >/dev/null 2>&1; then sha256sum ./*.zip; else shasum -a 256 ./*.zip; fi | sed 's#\./##') > "$DIST/SHA256SUMS"
ls -l "$DIST"
