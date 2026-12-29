#!/bin/sh
#
# install.sh - installs the mod on the unit. Run by custom.sh from the M.I.B.
# SD card:  sh install.sh /path/to/mod/fullscreen-rvc
#
#   1. checks the package on the card, the firmware, the unit's HMI code and
#      the files it is about to replace, and stops before the first write if
#      anything is off: it installs everything or nothing
#   2. replaces 15 images, 4 .kzb files and displaymanager.json
#   3. adds one jar to the HMI's jars folder
#
# Nothing else is written to the unit. Running it again is safe; files already
# in place are left alone.

P=${1:-${0%/*}}
. "$P/lib.sh"

VERSION=""
[ -f "$P/VERSION" ] && read -r VERSION < "$P/VERSION"
say "install $VERSION"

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

if ! fullscreen_targets_exist; then
    say "!! Some camera files are not on this unit where expected. Nothing was changed."
    exit 1
fi

# The jar replaces classes of one exact build of the HMI code.
say "checking the unit's HMI code (a few seconds)..."
if ! lsd_matches; then
    if [ ! -f "$LSD_JXE" ]; then
        say "!! $LSD_JXE not found, cannot check the HMI code."
    else
        say "!! lsd.jxe on this unit is not the one the jar was built from."
        say "!!   found    ${LSD_FOUND:-nothing}"
        say "!!   expected $LSD_WANT"
    fi
    say "!! Nothing was changed."
    exit 1
fi

# ---------------------------------------------------------------- writes
make_writable
if ! can_write "$LSD"; then
    say "!! /mnt/app could not be made writable. Nothing was changed."
    exit 1
fi
if ! can_write "$DM_DIR"; then
    say "!! /mnt/system could not be made writable. Nothing was changed."
    make_readonly
    exit 1
fi
# The unit's start script loads every jar in this folder; a unit that never
# had one installed may not have the folder yet.
mkdir -p "$JARS" 2>/dev/null
if [ ! -d "$JARS" ]; then
    say "!! The jars folder could not be created. Nothing was changed."
    make_readonly
    exit 1
fi

# install_group LABEL SRC DEST FILE...
install_group() {
    label=$1; src=$2; dest=$3
    shift 3
    written=0; kept=0
    for f in "$@"; do
        if same_file "$src/$f" "$dest/$f"; then
            kept=$((kept + 1))
            continue
        fi
        if ! put_file "$src/$f" "$dest/$f" 644; then
            say "!! could not write $f"
            return 1
        fi
        written=$((written + 1))
    done
    say "$label: $written written, $kept already in place"
    return 0
}

# displaymanager.json goes last of the camera files: it is the one that
# switches the camera picture to fullscreen, and the new images belong with it.
FAILED=0
install_group "images" "$P/fullscreen/images" "$IMAGES" $IMAGE_FILES \
    && install_group "kzbs" "$P/fullscreen/kzbs" "$KZBS" $KZB_FILES \
    && install_group "displaymanager.json" "$P/fullscreen" "$DM_DIR" $DM_FILES \
    || FAILED=1

if [ "$FAILED" = 0 ]; then
    if same_file "$P/left-drawer/$JAR" "$JARS/$JAR"; then
        say "$JAR: already in place"
    elif put_file "$P/left-drawer/$JAR" "$JARS/$JAR" 755; then
        say "$JAR: written"
    else
        say "!! could not write $JAR"
        FAILED=1
    fi
fi

[ "$FAILED" = 0 ] && drop_old_state
make_readonly

if [ "$FAILED" != 0 ]; then
    say "!! Stopped part way. Run it again, or run the uninstall package."
    exit 1
fi
say "Installed."
exit 0
