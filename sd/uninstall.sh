#!/bin/sh
#
# uninstall.sh - removes both parts. Run by custom.sh from the M.I.B. SD card
# when the package's MODE file says "uninstall":
#     sh uninstall.sh /path/to/mod/fullscreen-rvc
#
#   1. removes the left-drawer jar
#   2. puts back the stock P5089 camera files from the card
#
# Safe to run when nothing, or only one part, is installed.

P=${1:-${0%/*}}
. "$P/lib.sh"

VERSION=""
[ -f "$P/VERSION" ] && read -r VERSION < "$P/VERSION"
say "uninstall $VERSION"

# ---------------------------------------------------------------- checks, no writes
if ! find_sum_tool; then
    say "!! No working cksum or sha1sum found (M.I.B.'s card has one), or the"
    say "!! package on the card is incomplete. Nothing was changed."
    exit 1
fi

if ! verify_payload; then
    say "!! The package on the card is incomplete. Copy it again. Nothing was changed."
    exit 1
fi
say "package on the card: ok"

# Stock files from the card only go onto the firmware they came from.
check_firmware
if [ "$FIRMWARE" != "ok" ]; then
    say "!! Not $TRAIN_WANTED: the jar is removed, the camera files are left alone."
fi

# ---------------------------------------------------------------- writes
make_writable
if ! can_write "$LSD"; then
    say "!! /mnt/app could not be made writable. Nothing was changed."
    exit 1
fi
if [ -d "$DM_DIR" ] && ! can_write "$DM_DIR"; then
    say "!! /mnt/system could not be made writable. Nothing was changed."
    make_readonly
    exit 1
fi

FAILED=0

if [ -f "$JARS/$JAR" ]; then
    if rm -f "$JARS/$JAR" 2>/dev/null && [ ! -f "$JARS/$JAR" ]; then
        say "$JAR: removed"
    else
        say "!! could not remove $JAR"
        FAILED=1
    fi
else
    say "$JAR: was not installed"
fi

# restore_group LABEL STOCK DEST FILE...
restore_group() {
    label=$1; stock=$2; dest=$3
    shift 3
    restored=0; kept=0; left=0
    for f in "$@"; do
        if [ "$FIRMWARE" != "ok" ] || [ ! -f "$dest/$f" ]; then
            left=$((left + 1))
            continue
        fi
        if same_file "$stock/$f" "$dest/$f"; then
            kept=$((kept + 1))
            continue
        fi
        if ! put_file "$stock/$f" "$dest/$f" 644; then
            say "!! could not put back $f"
            return 1
        fi
        restored=$((restored + 1))
    done
    say "$label: $restored put back, $kept already original"
    [ "$left" = 0 ] || say "  ($left left untouched)"
    return 0
}

# displaymanager.json first: it switches the camera picture back.
restore_group "displaymanager.json" "$P/stock" "$DM_DIR" $DM_FILES \
    && restore_group "images" "$P/stock/images" "$IMAGES" $IMAGE_FILES \
    && restore_group "kzbs" "$P/stock/kzbs" "$KZBS" $KZB_FILES \
    || FAILED=1

[ "$FAILED" = 0 ] && drop_old_state
make_readonly

if [ "$FAILED" != 0 ]; then
    say "!! Stopped part way. Run it again."
    exit 1
fi
say "Uninstalled."
exit 0
