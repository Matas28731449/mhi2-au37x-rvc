#!/bin/sh
# Builds the two SD card archives into dist/:
#   mhi2-au37x-rvc-<version>-install-sd.zip
#   mhi2-au37x-rvc-<version>-uninstall-sd.zip
# plus SHA256SUMS. Usage: tools/package.sh [version]
#
# Each archive holds one folder, mod, to be merged into the mod folder of the
# M.I.B. SD card. The two differ only in the MODE file (install / uninstall).
set -eu

REPO=$(cd "$(dirname "$0")/.." && pwd)
VER=${1:-dev}
NAME=mhi2-au37x-rvc-$VER
DIST=$REPO/dist
STAGE=$DIST/stage
PAY=$STAGE/mod/improved-rvc
MOD=$REPO/fullscreen-camera/MHI2_AU37x

rm -rf "$DIST"
mkdir -p "$PAY/fullscreen/images" "$PAY/fullscreen/kzbs" "$PAY/stock/images" "$PAY/stock/kzbs" "$PAY/earlier" "$PAY/left-drawer"

cp "$REPO/sd/command.sh" "$REPO/sd/custom.sh" "$STAGE/mod/"
cp "$REPO/sd/install.sh" "$REPO/sd/uninstall.sh" "$REPO/sd/lib.sh" "$PAY/"
chmod 755 "$STAGE/mod/command.sh" "$STAGE/mod/custom.sh" "$PAY/install.sh" "$PAY/uninstall.sh"

cp "$MOD/modification/displaymanager.json" "$PAY/fullscreen/"
cp "$MOD/modification/"*.png "$PAY/fullscreen/images/"
cp "$MOD/modification/"*.kzb "$PAY/fullscreen/kzbs/"
cp "$MOD/_originals/displaymanager.json" "$PAY/stock/"
# files as earlier releases installed them, so an upgrade knows them as its own
cp "$REPO/sd/earlier/displaymanager.json" "$PAY/earlier/"
cp "$MOD/_originals/"*.png "$PAY/stock/images/"
cp "$MOD/_originals/"*.kzb "$PAY/stock/kzbs/"
cp "$REPO/left-drawer/rvc_left_drawer.jar" "$PAY/left-drawer/"

echo "$VER ($(date -u +%Y-%m-%d))" > "$PAY/VERSION"

# The scripts run on the unit's shell straight from a FAT card: a carriage
# return in any of them would stop it at the first line.
for f in "$STAGE/mod/command.sh" "$STAGE/mod/custom.sh" "$PAY/install.sh" "$PAY/uninstall.sh" "$PAY/lib.sh"; do
    sh -n "$f"
    if LC_ALL=C grep -q "$(printf '\r')" "$f"; then echo "carriage return in $f" >&2; exit 1; fi
    case "$(head -c 9 "$f")" in
        '#!/bin/sh'|'# lib.sh '*) ;;
        *) echo "unexpected first line in $f" >&2; exit 1 ;;
    esac
done

# cksum, sha1, size and path of every payload file; the installer checks the
# card against this before it writes anything.
if command -v sha1sum >/dev/null 2>&1; then SHA1=sha1sum; else SHA1="shasum -a 1"; fi
(cd "$PAY" && find . -type f ! -name MANIFEST ! -name MODE | sed 's#^\./##' | LC_ALL=C sort | while read -r f; do
    set -- $(cksum "$f")
    crc=$1; size=$2
    set -- $($SHA1 "$f")
    echo "$crc $1 $size $f"
done) > "$PAY/MANIFEST"

# Exactly the files the installer needs, nothing else.
EXPECTED="$(cat <<LIST
mod/command.sh
mod/custom.sh
mod/improved-rvc/MANIFEST
mod/improved-rvc/VERSION
mod/improved-rvc/earlier/displaymanager.json
mod/improved-rvc/fullscreen/displaymanager.json
mod/improved-rvc/install.sh
mod/improved-rvc/left-drawer/rvc_left_drawer.jar
mod/improved-rvc/lib.sh
mod/improved-rvc/stock/displaymanager.json
mod/improved-rvc/uninstall.sh
LIST
)"
ACTUAL=$(cd "$STAGE" && find mod -type f ! -name '*.png' ! -name '*.kzb' | LC_ALL=C sort)
[ "$ACTUAL" = "$EXPECTED" ] || { echo "unexpected package contents:" >&2; echo "$ACTUAL" >&2; exit 1; }
for d in fullscreen stock; do
    [ "$(ls "$PAY/$d/images" | wc -l | tr -d ' ')" = 15 ] || { echo "$d: expected 15 images" >&2; exit 1; }
    [ "$(ls "$PAY/$d/kzbs" | wc -l | tr -d ' ')" = 4 ] || { echo "$d: expected 4 kzb files" >&2; exit 1; }
done
[ "$(wc -l < "$PAY/MANIFEST" | tr -d ' ')" = 46 ] || { echo "MANIFEST: expected 46 entries" >&2; exit 1; }

echo install > "$PAY/MODE"
(cd "$STAGE" && zip -q -r -X "$DIST/$NAME-install-sd.zip" mod)
echo uninstall > "$PAY/MODE"
(cd "$STAGE" && zip -q -r -X "$DIST/$NAME-uninstall-sd.zip" mod)
rm -rf "$STAGE"

(cd "$DIST" && if command -v sha256sum >/dev/null 2>&1; then sha256sum ./*.zip; else shasum -a 256 ./*.zip; fi | sed 's#\./##') > "$DIST/SHA256SUMS"
ls -l "$DIST"
