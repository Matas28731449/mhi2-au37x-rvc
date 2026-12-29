# lib.sh - shared by install.sh and uninstall.sh. Sourced, never run.
#
# Written for the unit's /bin/sh (QNX ksh) and the few tools its main
# processor has: cat chmod cp ls mkdir mount mv rm sync. There is no find,
# awk, sed, cmp or dirname to rely on.

ROOT=${RVC_TEST_ROOT:-}     # set only by the desktop test (tools/test-sd.sh)

APP=$ROOT/net/mmx/mnt/app
SYS=$ROOT/net/mmx/mnt/system
LSD=$APP/eso/hmi/lsd
JARS=$LSD/jars
# The HMI code itself is not in that folder: it is part of the boot image.
# M.I.B.'s backup reads it from here too.
LSD_JXE=$ROOT/net/mmx/ifs/lsd.jxe
IMAGES=$LSD/images/HMIEarlyAppsEvoHighScale
KZBS=$LSD/kzbs/HMISystemEvoHighScale
DM_DIR=$SYS/etc/eso/production
# Releases up to v0.1.5 kept a note of the installed version here.
OLD_STATE=$APP/root/improved-rvc

JAR=rvc_left_drawer.jar
DM_FILES="displaymanager.json"
IMAGE_FILES="2100002.png 2100003.png 2100137.png 2100145.png 2100146.png 2100147.png 2100148.png 2100149.png 2100150.png 2100151.png 2100152.png 2100153.png 2100154.png 2100155.png 2100156.png"
KZB_FILES="OPS_AU370.kzb OPS_AU371.kzb OPS_AU373.kzb OPS_AU375.kzb"

# The only firmware this is made for, and the HMI code the jar was built from
# (size, POSIX cksum and SHA-1 of its lsd.jxe).
TRAIN_WANTED=MHI2_ER_AU37x_P5089
LSD_SIZE=${RVC_TEST_LSD_SIZE:-60645336}
LSD_CRC=${RVC_TEST_LSD_CRC:-1213418987}
LSD_SHA=${RVC_TEST_LSD_SHA:-8f490536cdedb5ce8594a36fb18b00475d8c8eff}

LOG=/dev/null
for d in "${TMPDIR:-}" /tmp /dev/shmem; do
    if [ -n "$d" ] && [ -d "$d" ] && ( echo "" > "$d/fullscreen-rvc.log" ) 2>/dev/null; then
        LOG=$d/fullscreen-rvc.log
        break
    fi
done

say() {
    echo "$*"
    echo "$*" >> "$LOG" 2>/dev/null
}

# size_of FILE -> its size in bytes, empty when it does not exist
size_of() {
    [ -f "$1" ] || return 0
    set -- $(ls -l "$1" 2>/dev/null)
    echo "${5:-}"
}

# Finds a checksum tool that works here: cksum, or sha1sum (M.I.B. carries one
# on its card). Each candidate has to reproduce the checksum MANIFEST lists
# for the VERSION file, so a tool that is missing, does not run on this
# processor or uses another algorithm is passed over. Sizes alone are not
# enough: the stock and the modified .kzb files are exactly the same size.
SUM=""
KIND=""
find_sum_tool() {
    want_crc=""; want_sha=""
    [ -f "$P/MANIFEST" ] || return 1
    while read -r crc sha size path; do
        if [ "$path" = "VERSION" ]; then
            want_crc=$crc
            want_sha=$sha
        fi
    done < "$P/MANIFEST"
    [ -n "$want_crc" ] && [ -n "$want_sha" ] || return 1
    for t in "cksum" "/usr/bin/cksum" "/net/rcc/usr/bin/cksum" "on -f rcc /net/rcc/usr/bin/cksum"; do
        [ -z "${RVC_TEST_NO_CKSUM:-}" ] || break      # desktop test: force the sha1sum path
        set -- $($t "$P/VERSION" 2>/dev/null)
        if [ "${1:-}" = "$want_crc" ]; then SUM=$t; KIND=crc; return 0; fi
    done
    for t in "sha1sum" "${P%/mod/*}/apps/sbin/sha1sum" "/net/mmx/fs/sda0/apps/sbin/sha1sum" \
             "/net/rcc/usr/bin/sha1sum" "on -f rcc /net/rcc/usr/bin/sha1sum"; do
        set -- $($t "$P/VERSION" 2>/dev/null)
        if [ "${1:-}" = "$want_sha" ]; then SUM=$t; KIND=sha; return 0; fi
    done
    return 1
}

# sum_of FILE -> its checksum by the tool found above
sum_of() {
    set -- $($SUM "$1" 2>/dev/null)
    echo "${1:-}"
}

# same_file A B: both exist, same size, same checksum
same_file() {
    [ -n "$SUM" ] || return 1
    [ -f "$1" ] && [ -f "$2" ] || return 1
    [ "$(size_of "$1")" = "$(size_of "$2")" ] || return 1
    a=$(sum_of "$1")
    [ -n "$a" ] && [ "$a" = "$(sum_of "$2")" ]
}

# put_file SRC DEST MODE: copies beside the target, checks the copy, then
# moves it into place, so a failed copy never leaves a half-written file.
put_file() {
    rm -f "$2.new" 2>/dev/null
    if cp "$1" "$2.new" 2>/dev/null && same_file "$1" "$2.new"; then
        chmod "$3" "$2.new" 2>/dev/null
        mv -f "$2.new" "$2" 2>/dev/null && return 0
    fi
    rm -f "$2.new" 2>/dev/null
    return 1
}

# Checks every file of the package against MANIFEST (cksum, sha1, size, path).
# MODE is one of them, so a card holding parts of both packages is refused.
verify_payload() {
    bad=0
    while read -r crc sha size path; do
        [ -n "$path" ] || continue
        if [ "$KIND" = crc ]; then want=$crc; else want=$sha; fi
        if [ "$(size_of "$P/$path")" != "$size" ]; then
            say "!! missing or damaged on the card: $path"
            bad=1
        elif [ "$(sum_of "$P/$path")" != "$want" ]; then
            say "!! damaged on the card: $path"
            bad=1
        fi
    done < "$P/MANIFEST"
    return $bad
}

TRAIN=""
read_train() {
    for f in "$ROOT/net/rcc/mnt/efs-persist/SWDL/CachedTrain.txt" "$ROOT/mnt/efs-persist/SWDL/CachedTrain.txt"; do
        if [ -f "$f" ]; then
            read -r TRAIN < "$f"
            [ -n "$TRAIN" ] && return 0
        fi
    done
    return 1
}

# The unit's HMI code is the one the left-drawer jar was built from.
lsd_matches() {
    LSD_WANT=$LSD_SIZE
    LSD_FOUND=$(size_of "$LSD_JXE")
    [ "$LSD_FOUND" = "$LSD_WANT" ] || return 1
    if [ "$KIND" = crc ]; then LSD_WANT=$LSD_CRC; else LSD_WANT=$LSD_SHA; fi
    LSD_FOUND=$(sum_of "$LSD_JXE")
    [ "$LSD_FOUND" = "$LSD_WANT" ]
}

# Sets FIRMWARE to "ok" or "other" and says which.
FIRMWARE=other
check_firmware() {
    read_train
    case "$TRAIN" in
        "$TRAIN_WANTED"*)
            FIRMWARE=ok
            say "firmware: $TRAIN - ok" ;;
        "")
            if lsd_matches; then
                FIRMWARE=ok
                say "firmware: train not readable, HMI code is $TRAIN_WANTED - ok"
            else
                say "!! firmware: could not be identified"
            fi ;;
        *)
            say "!! firmware: $TRAIN" ;;
    esac
}

# Every file of the fullscreen camera mod already exists on the unit. The
# installer only ever replaces files, it never adds one the firmware lacks.
fullscreen_targets_exist() {
    for f in $DM_FILES; do [ -f "$DM_DIR/$f" ] || return 1; done
    for f in $IMAGE_FILES; do [ -f "$IMAGES/$f" ] || return 1; done
    for f in $KZB_FILES; do [ -f "$KZBS/$f" ] || return 1; done
    return 0
}

# can_write DIR: a test file can be created there
can_write() {
    ( echo test > "$1/.rvc_write_test" ) 2>/dev/null || return 1
    rm -f "$1/.rvc_write_test" 2>/dev/null
    return 0
}

# Removes the folder releases up to v0.1.5 left on the unit, unless it holds
# files one of them saved from this unit.
drop_old_state() {
    [ -d "$OLD_STATE" ] || return 0
    if [ -d "$OLD_STATE/backup" ]; then
        say "note: an earlier release saved files of this unit in"
        say "      $OLD_STATE/backup - left there"
        return 0
    fi
    rm -rf "$OLD_STATE" 2>/dev/null
}

make_writable() {
    mount -uw "$APP" 2>/dev/null
    mount -uw "$SYS" 2>/dev/null
}

make_readonly() {
    sync
    mount -ur "$APP" 2>/dev/null
    mount -ur "$SYS" 2>/dev/null
}
