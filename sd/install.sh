#!/bin/sh
#
# install.sh - installs both parts on the unit. Run by custom.sh from the
# M.I.B. SD card:  sh install.sh /path/to/mod/improved-rvc
#
#   1. checks the package on the card, the firmware and the target files,
#      and stops before the first write if anything is off
#   2. fullscreen camera: replaces 15 images, 4 .kzb files and
#      displaymanager.json; a file that is neither stock, nor this mod, nor
#      an earlier release of it is saved first, for the uninstall
#   3. left-side options list: adds one jar to the HMI's jars folder
#
# Running it again is safe; files already in place are left alone.

P=${1:-${0%/*}}
. "$P/lib.sh"

VERSION=""
[ -f "$P/VERSION" ] && read -r VERSION < "$P/VERSION"
say "install $VERSION"

WANT_FULLSCREEN=1
WANT_DRAWER=1
[ -f "$P/SKIP_FULLSCREEN" ] && { WANT_FULLSCREEN=0; say "SKIP_FULLSCREEN: leaving the camera files alone"; }
[ -f "$P/SKIP_LEFT_DRAWER" ] && { WANT_DRAWER=0; say "SKIP_LEFT_DRAWER: leaving the options list alone"; }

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

check_firmware
if [ "$FIRMWARE" != "ok" ]; then
    say "!! This package is only for $TRAIN_WANTED. Nothing was changed."
    exit 1
fi

if [ "$WANT_FULLSCREEN" = 1 ] && ! fullscreen_targets_exist; then
    say "!! Some camera files are not on this unit where expected."
    say "!! Fullscreen camera: skipped, nothing of it was changed."
    WANT_FULLSCREEN=0
    SKIPPED=1
fi

if [ "$WANT_DRAWER" = 1 ]; then
    if [ ! -d "$JARS" ]; then
        say "!! No jars folder on this unit. Left-side options list: skipped."
        WANT_DRAWER=0
        SKIPPED=1
    else
        say "checking the unit's HMI code (a few seconds)..."
        if ! lsd_matches; then
            if [ ! -f "$LSD_JXE" ]; then
                say "!! $LSD_JXE not found, cannot check the HMI code."
            else
                say "!! lsd.jxe on this unit is not the one the jar was built from."
                say "!!   found    ${LSD_FOUND:-nothing}"
                say "!!   expected $LSD_WANT"
            fi
            say "!! Left-side options list: skipped."
            WANT_DRAWER=0
            SKIPPED=1
        fi
    fi
fi

if [ "$WANT_FULLSCREEN" = 0 ] && [ "$WANT_DRAWER" = 0 ]; then
    say "!! Nothing to install. Nothing was changed."
    exit 1
fi

# ---------------------------------------------------------------- writes
make_writable
mkdir -p "$STATE" 2>/dev/null
if ! can_write "$STATE"; then
    say "!! /mnt/app could not be made writable. Nothing was changed."
    exit 1
fi
if [ "$WANT_FULLSCREEN" = 1 ] && ! can_write "$DM_DIR"; then
    say "!! /mnt/system could not be made writable. Nothing was changed."
    make_readonly
    exit 1
fi

# install_group LABEL SRC STOCK EARLIER DEST BACKUP FILE...
# EARLIER holds files as earlier releases of this package installed them: such
# a file on the unit is this mod's own and is replaced without saving it.
install_group() {
    label=$1; src=$2; stock=$3; earlier=$4; dest=$5; bak=$6
    shift 6
    written=0; kept=0; saved=0
    for f in "$@"; do
        if same_file "$src/$f" "$dest/$f"; then
            kept=$((kept + 1))
            continue
        fi
        if [ ! -f "$bak/$f" ] && ! same_file "$stock/$f" "$dest/$f" && ! same_file "$earlier/$f" "$dest/$f"; then
            mkdir -p "$bak" 2>/dev/null
            if ! put_file "$dest/$f" "$bak/$f" 644; then
                say "!! could not save the unit's own $f"
                return 1
            fi
            saved=$((saved + 1))
        fi
        if ! put_file "$src/$f" "$dest/$f" 644; then
            say "!! could not write $f"
            return 1
        fi
        written=$((written + 1))
    done
    say "$label: $written written, $kept already in place"
    [ "$saved" = 0 ] || say "  ($saved were neither stock nor this mod: saved for the uninstall)"
    return 0
}

FAILED=0
if [ "$WANT_FULLSCREEN" = 1 ]; then
    # displaymanager.json goes last: it is the file that switches the camera
    # picture to fullscreen, and the new images belong with it.
    install_group "images" "$P/fullscreen/images" "$P/stock/images" "$P/earlier/images" "$IMAGES" "$BACKUP/images" $IMAGE_FILES \
        && install_group "kzbs" "$P/fullscreen/kzbs" "$P/stock/kzbs" "$P/earlier/kzbs" "$KZBS" "$BACKUP/kzbs" $KZB_FILES \
        && install_group "displaymanager.json" "$P/fullscreen" "$P/stock" "$P/earlier" "$DM_DIR" "$BACKUP" $DM_FILES \
        || FAILED=1
fi

if [ "$FAILED" = 0 ] && [ "$WANT_DRAWER" = 1 ]; then
    if same_file "$P/left-drawer/$JAR" "$JARS/$JAR"; then
        say "$JAR: already in place"
    elif put_file "$P/left-drawer/$JAR" "$JARS/$JAR" 755; then
        say "$JAR: written"
    else
        say "!! could not write $JAR"
        FAILED=1
    fi
fi

if [ "$FAILED" = 0 ]; then
    echo "$VERSION" > "$STATE/VERSION" 2>/dev/null
fi
make_readonly

if [ "$FAILED" != 0 ]; then
    say "!! Stopped part way. Run it again, or run the uninstall package."
    exit 1
fi
if [ "${SKIPPED:-0}" = 1 ]; then
    say "Installed, except the part marked !! above."
else
    say "Installed."
fi
exit 0
