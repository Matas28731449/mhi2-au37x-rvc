#!/bin/sh
# Runs the two SD card archives against a fake unit on this computer, the way
# M.I.B.'s "Run individual script" runs them: unpacked into the mod folder of
# a card at /net/mmx/fs/sda0 and started as /net/mmx/fs/sda0/mod/command.sh.
#
# Usage: tools/test-sd.sh [shell ...]     default: sh
# Every scenario runs once per shell (try dash and ksh; the unit has QNX ksh).
set -u

REPO=$(cd "$(dirname "$0")/.." && pwd)
WORK=${TMPDIR:-/tmp}/improved-rvc-test.$$
MOD=$REPO/fullscreen-camera/MHI2_AU37x
trap 'rm -rf "$WORK"' EXIT

sh "$REPO/tools/package.sh" v9.9.9 > /dev/null || { echo "package.sh failed"; exit 1; }
INSTALL_ZIP=$(ls "$REPO"/dist/*-install-sd.zip)
UNINSTALL_ZIP=$(ls "$REPO"/dist/*-uninstall-sd.zip)

checks=0
failures=0
ok()   { checks=$((checks + 1)); }
fail() { checks=$((checks + 1)); failures=$((failures + 1)); echo "  FAIL  $*"; }
same()    { cmp -s "$1" "$2" && ok || fail "$3"; }
differ()  { cmp -s "$1" "$2" && fail "$3" || ok; }
exists()  { [ -e "$1" ] && ok || fail "$2"; }
missing() { [ -e "$1" ] && fail "$2" || ok; }
said()    { grep -q -- "$1" "$OUT" && ok || { fail "output lacks: $1"; sed 's/^/        | /' "$OUT"; }; }
rc_is()   { [ "$RC" = "$1" ] && ok || fail "$2 (exit $RC)"; }

T=$WORK/unit
CARD=$T/net/mmx/fs/sda0
APP=$T/net/mmx/mnt/app
LSD=$APP/eso/hmi/lsd
LSD_JXE=$T/net/mmx/ifs/lsd.jxe      # where the real unit keeps it (boot image)
IMAGES=$LSD/images/HMIEarlyAppsEvoHighScale
KZBS=$LSD/kzbs/HMISystemEvoHighScale
DM=$T/net/mmx/mnt/system/etc/eso/production/displaymanager.json
JAR=$LSD/jars/rvc_left_drawer.jar
STATE=$APP/root/improved-rvc
STUB=$WORK/stub
OUT=$WORK/out.txt
RC=0

fresh_unit() {      # a stock P5089 unit with an M.I.B. card in slot 1
    rm -rf "$T"
    mkdir -p "$IMAGES" "$KZBS" "$LSD/jars" "$T/net/mmx/mnt/system/etc/eso/production" \
             "$T/net/rcc/mnt/efs-persist/SWDL" "$T/tmp" "$T/net/mmx/ifs" "$CARD/mod/gem" "$CARD/apps/sbin"
    cp "$MOD"/_originals/*.png "$IMAGES/"
    cp "$MOD"/_originals/*.kzb "$KZBS/"
    cp "$MOD/_originals/displaymanager.json" "$DM"
    echo "not a real jar" > "$LSD/jars/other_mod.jar"
    echo "stand-in for the unit's HMI code" > "$LSD_JXE"
    printf 'MHI2_ER_AU37x_P5089\n1e8a0ccc\n' > "$T/net/rcc/mnt/efs-persist/SWDL/CachedTrain.txt"
    echo "M.I.B. file that must survive" > "$CARD/mod/gem/keep.txt"
    set -- $(cksum "$LSD_JXE")
    LSD_CRC=$1; LSD_SIZE=$2
    if command -v sha1sum > /dev/null 2>&1; then set -- $(sha1sum "$LSD_JXE"); else set -- $(shasum -a 1 "$LSD_JXE"); fi
    LSD_SHA=$1
}

card() {            # card ZIP: copy an archive onto the card, merged into what is there
    (cd "$CARD" && unzip -q -o "$1")
}

run() {             # run [VAR=value ...]: what "Run individual script" does
    env RVC_TEST_ROOT="$T" TMPDIR="$T/tmp" PATH="$STUB:$PATH" \
        RVC_TEST_LSD_SIZE="$LSD_SIZE" RVC_TEST_LSD_CRC="$LSD_CRC" RVC_TEST_LSD_SHA="$LSD_SHA" "$@" \
        "$SHELL_ABS" "$CARD/mod/command.sh" > "$OUT" 2>&1
    RC=$?
}

all_modified() {
    for f in "$MOD"/modification/*.png; do same "$f" "$IMAGES/${f##*/}" "$1: ${f##*/} is not the modified file"; done
    for f in "$MOD"/modification/*.kzb; do same "$f" "$KZBS/${f##*/}" "$1: ${f##*/} is not the modified file"; done
    same "$MOD/modification/displaymanager.json" "$DM" "$1: displaymanager.json is not the modified file"
}
all_stock() {
    for f in "$MOD"/_originals/*.png; do same "$f" "$IMAGES/${f##*/}" "$1: ${f##*/} is not stock"; done
    for f in "$MOD"/_originals/*.kzb; do same "$f" "$KZBS/${f##*/}" "$1: ${f##*/} is not stock"; done
    same "$MOD/_originals/displaymanager.json" "$DM" "$1: displaymanager.json is not stock"
}
no_leftovers() {
    [ -z "$(find "$T/net/mmx/mnt" -name '*.new' -o -name '.rvc_write_test')" ] && ok || fail "$1: temporary files left on the unit"
}

scenarios() {
    echo "== shell: $SHELL_UT"
    SHELL_ABS=$(command -v "$SHELL_UT")
    rm -rf "$STUB" "$WORK/tools"; mkdir -p "$STUB" "$WORK/tools"
    ln -s "$SHELL_ABS" "$STUB/sh"                        # the scripts call 'sh'
    for t in ls cp mv rm mkdir chmod sync cat; do ln -s "$(command -v $t)" "$WORK/tools/$t"; done
    printf '#!/bin/sh\necho "$*" >> "%s/mount.log"\n' "$WORK" > "$STUB/mount"
    chmod +x "$STUB/mount"

    echo " 1 install on a stock unit"
    fresh_unit; card "$INSTALL_ZIP"; : > "$WORK/mount.log"; run
    rc_is 0 "install"; said "firmware: MHI2_ER_AU37x_P5089 - ok"; said "package on the card: ok"
    said "images: 15 written, 0 already in place"; said "kzbs: 4 written"; said "rvc_left_drawer.jar: written"
    said "DONE. Now reboot the unit."
    all_modified "install"
    same "$REPO/left-drawer/rvc_left_drawer.jar" "$JAR" "jar not installed"
    missing "$STATE/backup" "stock files should not be backed up"
    exists "$STATE/VERSION" "no VERSION on the unit"
    exists "$CARD/mod/gem/keep.txt" "M.I.B.'s own mod files were touched"
    exists "$CARD/mod/improved-rvc/last_run.log" "no log copy on the card"
    exists "$LSD/jars/other_mod.jar" "another mod's jar was touched"
    no_leftovers "install"
    grep -q -- "-uw $APP" "$WORK/mount.log" && grep -q -- "-ur $APP" "$WORK/mount.log" && ok || fail "partitions not remounted"

    echo " 2 install again changes nothing"
    run
    rc_is 0 "second install"; said "images: 0 written, 15 already in place"; said "rvc_left_drawer.jar: already in place"
    all_modified "second install"

    echo " 3 uninstall package puts everything back"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall"; said "rvc_left_drawer.jar: removed"; said "images: 15 put back"; said "Uninstalled."
    all_stock "uninstall"; missing "$JAR" "jar still there"; missing "$STATE" "state folder still there"
    exists "$LSD/jars/other_mod.jar" "another mod's jar was removed"; no_leftovers "uninstall"

    echo " 4 uninstall when nothing is installed"
    run
    rc_is 0 "uninstall on stock"; said "was not installed"; said "images: 0 put back, 15 already original"
    all_stock "uninstall on stock"

    echo " 5 started directly, as M.I.B. does (shebang and execute bit)"
    fresh_unit; card "$INSTALL_ZIP"
    env RVC_TEST_ROOT="$T" TMPDIR="$T/tmp" PATH="$STUB:$PATH" RVC_TEST_LSD_SIZE="$LSD_SIZE" \
        RVC_TEST_LSD_CRC="$LSD_CRC" RVC_TEST_LSD_SHA="$LSD_SHA" "$CARD/mod/command.sh" > "$OUT" 2>&1
    RC=$?
    rc_is 0 "direct start"; all_modified "direct start"
    env RVC_TEST_ROOT="$T" TMPDIR="$T/tmp" PATH="$STUB:$PATH" RVC_TEST_LSD_SIZE="$LSD_SIZE" \
        RVC_TEST_LSD_CRC="$LSD_CRC" RVC_TEST_LSD_SHA="$LSD_SHA" "$CARD/mod/custom.sh" > "$OUT" 2>&1
    RC=$?
    rc_is 0 "custom.sh started directly (older M.I.B.)"; said "already in place"

    echo " 6 other firmware: nothing is written"
    fresh_unit; card "$INSTALL_ZIP"
    echo "MHI2_US_AUG22_K3346" > "$T/net/rcc/mnt/efs-persist/SWDL/CachedTrain.txt"
    run
    rc_is 1 "other firmware"; said "only for MHI2_ER_AU37x_P5089"; said "NOT DONE"
    all_stock "other firmware"; missing "$JAR" "jar installed on other firmware"; missing "$STATE" "state folder made"

    echo " 7 different HMI code: camera part only"
    fresh_unit; card "$INSTALL_ZIP"; echo "changed" >> "$LSD_JXE"
    run
    rc_is 0 "different lsd.jxe"; said "Left-side options list: skipped"; said "Installed, except"
    said "not the one the jar was built from"; said "!!   expected "
    all_modified "different lsd.jxe"; missing "$JAR" "jar installed on different HMI code"

    echo " 7b HMI code not where it is expected: camera part only, and it says so"
    fresh_unit; card "$INSTALL_ZIP"; rm "$LSD_JXE"
    run
    rc_is 0 "missing lsd.jxe"; said "ifs/lsd.jxe not found"; said "Left-side options list: skipped"
    all_modified "missing lsd.jxe"; missing "$JAR" "jar installed without checking the HMI code"

    echo " 7c a same-named file in the jars' parent folder is not taken for the HMI code"
    fresh_unit; card "$INSTALL_ZIP"; cp "$LSD_JXE" "$LSD/lsd.jxe"; echo "changed" >> "$LSD_JXE"
    run
    rc_is 0 "decoy lsd.jxe"; said "Left-side options list: skipped"; missing "$JAR" "jar installed from a decoy check"

    echo " 8 a file damaged on the card: nothing is written"
    fresh_unit; card "$INSTALL_ZIP"; echo "x" >> "$CARD/mod/improved-rvc/fullscreen/kzbs/OPS_AU370.kzb"
    run
    rc_is 1 "damaged card"; said "damaged on the card: fullscreen/kzbs/OPS_AU370.kzb"
    all_stock "damaged card"; missing "$JAR" "jar installed from a damaged card"
    fresh_unit; card "$INSTALL_ZIP"; rm "$CARD/mod/improved-rvc/left-drawer/rvc_left_drawer.jar"
    run
    rc_is 1 "file missing on card"; all_stock "file missing on card"

    echo " 9 same-size files are told apart (stock and modified .kzb are equal in size)"
    fresh_unit; card "$INSTALL_ZIP"; run
    differ "$MOD/_originals/OPS_AU370.kzb" "$KZBS/OPS_AU370.kzb" "kzb was skipped as 'already in place'"

    echo "10 the unit's own, non-stock file is saved and comes back"
    fresh_unit; card "$INSTALL_ZIP"; echo "# my own tweak" >> "$DM"; cp "$DM" "$WORK/own.json"
    run
    rc_is 0 "install over own file"; said "saved for the uninstall"
    same "$WORK/own.json" "$STATE/backup/displaymanager.json" "own file not saved"
    run; same "$WORK/own.json" "$STATE/backup/displaymanager.json" "saved file overwritten by a second install"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall to own file"; same "$WORK/own.json" "$DM" "own file not put back"

    echo "11 camera mod already installed by hand: uninstall still ends at stock"
    fresh_unit; cp "$MOD"/modification/*.png "$IMAGES/"; cp "$MOD"/modification/*.kzb "$KZBS/"
    cp "$MOD/modification/displaymanager.json" "$DM"
    card "$INSTALL_ZIP"; run
    rc_is 0 "install over manual mod"; said "images: 0 written, 15 already in place"; missing "$STATE/backup" "modified files saved as if stock"
    card "$UNINSTALL_ZIP"; run
    all_stock "uninstall after manual mod"

    echo "11b upgrade from an earlier release: its displaymanager.json is replaced, not saved as the unit's own"
    fresh_unit; cp "$MOD"/modification/*.png "$IMAGES/"; cp "$MOD"/modification/*.kzb "$KZBS/"
    cp "$REPO/sd/earlier/displaymanager.json" "$DM"
    differ "$REPO/sd/earlier/displaymanager.json" "$MOD/modification/displaymanager.json" "earlier file equals the current one"
    card "$INSTALL_ZIP"; run
    rc_is 0 "upgrade"; said "displaymanager.json: 1 written, 0 already in place"; said "images: 0 written, 15 already in place"
    all_modified "upgrade"; missing "$STATE/backup" "earlier release's file saved as if it were the unit's own"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall after upgrade"; all_stock "uninstall after upgrade"

    echo "12 option files"
    fresh_unit; card "$INSTALL_ZIP"; : > "$CARD/mod/improved-rvc/SKIP_LEFT_DRAWER"; run
    rc_is 0 "SKIP_LEFT_DRAWER"; all_modified "SKIP_LEFT_DRAWER"; missing "$JAR" "jar installed despite SKIP_LEFT_DRAWER"
    fresh_unit; card "$INSTALL_ZIP"; : > "$CARD/mod/improved-rvc/SKIP_FULLSCREEN"; run
    rc_is 0 "SKIP_FULLSCREEN"; all_stock "SKIP_FULLSCREEN"; exists "$JAR" "jar missing with SKIP_FULLSCREEN"

    echo "13 no cksum on the unit: M.I.B.'s sha1sum from the card is used"
    fresh_unit; card "$INSTALL_ZIP"
    if command -v sha1sum > /dev/null 2>&1; then
        printf '#!/bin/sh\nexec %s "$@"\n' "$(command -v sha1sum)"
    else
        printf '#!/bin/sh\nexec %s -a 1 "$@"\n' "$(command -v shasum)"
    fi > "$CARD/apps/sbin/sha1sum"
    chmod +x "$CARD/apps/sbin/sha1sum"
    run RVC_TEST_NO_CKSUM=1 PATH="$STUB:$WORK/tools"
    said "package on the card: ok"
    rc_is 0 "sha1sum path"; all_modified "sha1sum path"; exists "$JAR" "jar missing on sha1sum path"
    rm "$CARD/apps/sbin/sha1sum"; fresh_unit; card "$INSTALL_ZIP"
    run RVC_TEST_NO_CKSUM=1 PATH="$STUB:$WORK/tools"
    rc_is 1 "no checksum tool at all"; said "No working cksum or sha1sum"; said "Nothing was changed"; all_stock "no checksum tool"

    echo "14 partitions cannot be made writable: nothing is written"
    fresh_unit; card "$INSTALL_ZIP"; chmod 555 "$T/net/mmx/mnt/system/etc/eso/production"
    run
    chmod 755 "$T/net/mmx/mnt/system/etc/eso/production"
    rc_is 1 "read-only system"; said "could not be made writable"; all_stock "read-only system"; missing "$JAR" "jar written although the install stopped"

    echo "15 one package copied over the other: the last one copied decides"
    fresh_unit; card "$UNINSTALL_ZIP"; card "$INSTALL_ZIP"; run
    rc_is 0 "install copied over uninstall"; said "Installed."; all_modified "install copied over uninstall"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall copied over install"; said "Uninstalled."; all_stock "uninstall copied over install"
    rm "$CARD/mod/improved-rvc/MODE"; run
    rc_is 1 "MODE missing"; said "MODE on the card is missing"; all_stock "MODE missing"

    echo "16 command.sh alone on the card"
    fresh_unit; card "$INSTALL_ZIP"; rm -rf "$CARD/mod/improved-rvc"; run
    rc_is 1 "payload missing"; said "improved-rvc folder was not found"
}

for SHELL_UT in "${@:-sh}"; do
    if command -v "$SHELL_UT" > /dev/null 2>&1; then scenarios; else echo "== shell: $SHELL_UT not found, skipped"; fi
done

echo
echo "$checks checks, $failures failed"
[ "$failures" = 0 ]
