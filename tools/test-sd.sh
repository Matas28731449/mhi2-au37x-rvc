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
OLD_STATE=$APP/root/improved-rvc     # what releases up to v0.1.5 left on the unit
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
    missing "$APP/root" "the installer left something of its own on the unit"
    exists "$CARD/mod/gem/keep.txt" "M.I.B.'s own mod files were touched"
    exists "$CARD/mod/fullscreen-rvc/last_run.log" "no log copy on the card"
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
    all_stock "uninstall"; missing "$JAR" "jar still there"; missing "$APP/root" "something left on the unit"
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
    all_stock "other firmware"; missing "$JAR" "jar installed on other firmware"; missing "$APP/root" "something written on other firmware"

    echo " 7 different HMI code: nothing is installed"
    fresh_unit; card "$INSTALL_ZIP"; echo "changed" >> "$LSD_JXE"
    run
    rc_is 1 "different lsd.jxe"; said "not the one the jar was built from"; said "!!   expected "; said "Nothing was changed"; said "NOT DONE"
    all_stock "different lsd.jxe"; missing "$JAR" "jar installed on different HMI code"; no_leftovers "different lsd.jxe"

    echo " 7b HMI code not where it is expected: nothing is installed, and it says so"
    fresh_unit; card "$INSTALL_ZIP"; rm "$LSD_JXE"
    run
    rc_is 1 "missing lsd.jxe"; said "ifs/lsd.jxe not found"; said "Nothing was changed"
    all_stock "missing lsd.jxe"; missing "$JAR" "jar installed without checking the HMI code"

    echo " 7c a same-named file in the jars' parent folder is not taken for the HMI code"
    fresh_unit; card "$INSTALL_ZIP"; cp "$LSD_JXE" "$LSD/lsd.jxe"; echo "changed" >> "$LSD_JXE"
    run
    rc_is 1 "decoy lsd.jxe"; all_stock "decoy lsd.jxe"; missing "$JAR" "jar installed from a decoy check"

    echo " 7d a camera file missing on the unit: nothing is installed"
    fresh_unit; card "$INSTALL_ZIP"; rm "$IMAGES/2100003.png"
    run
    rc_is 1 "camera file missing"; said "not on this unit where expected"; missing "$JAR" "jar installed although the camera part cannot be"
    same "$MOD/_originals/displaymanager.json" "$DM" "displaymanager.json written although the install stopped"

    echo " 7e a unit without a jars folder: the folder is made and everything is installed"
    fresh_unit; rm -rf "$LSD/jars"; card "$INSTALL_ZIP"
    run
    rc_is 0 "no jars folder"; said "Installed."; all_modified "no jars folder"
    same "$REPO/left-drawer/rvc_left_drawer.jar" "$JAR" "jar not installed into a new jars folder"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall, jars folder was new"; all_stock "uninstall, jars folder was new"; missing "$JAR" "jar still there"

    echo " 8 a file damaged on the card: nothing is written"
    fresh_unit; card "$INSTALL_ZIP"; echo "x" >> "$CARD/mod/fullscreen-rvc/fullscreen/kzbs/OPS_AU370.kzb"
    run
    rc_is 1 "damaged card"; said "damaged on the card: fullscreen/kzbs/OPS_AU370.kzb"
    all_stock "damaged card"; missing "$JAR" "jar installed from a damaged card"
    fresh_unit; card "$INSTALL_ZIP"; rm "$CARD/mod/fullscreen-rvc/left-drawer/rvc_left_drawer.jar"
    run
    rc_is 1 "file missing on card"; all_stock "file missing on card"
    fresh_unit; card "$INSTALL_ZIP"; card "$UNINSTALL_ZIP"; echo "x" >> "$CARD/mod/fullscreen-rvc/stock/images/2100002.png"
    cp "$MOD"/modification/*.png "$IMAGES/"
    run
    rc_is 1 "damaged stock file on card"; said "damaged on the card: stock/images/2100002.png"
    same "$MOD/modification/2100002.png" "$IMAGES/2100002.png" "uninstall wrote from a damaged card"

    echo " 9 same-size files are told apart (stock and modified .kzb are equal in size)"
    fresh_unit; card "$INSTALL_ZIP"; run
    differ "$MOD/_originals/OPS_AU370.kzb" "$KZBS/OPS_AU370.kzb" "kzb was skipped as 'already in place'"

    echo "10 a camera file something else had changed is replaced, and the uninstall ends at stock"
    fresh_unit; card "$INSTALL_ZIP"; echo "# another tweak" >> "$DM"
    run
    rc_is 0 "install over a changed file"; said "displaymanager.json: 1 written, 0 already in place"
    all_modified "install over a changed file"; missing "$APP/root" "something saved on the unit"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall after a changed file"; all_stock "uninstall after a changed file"

    echo "11 camera mod already installed by hand (upstream's displaymanager.json): uninstall still ends at stock"
    fresh_unit; cp "$MOD"/modification/*.png "$IMAGES/"; cp "$MOD"/modification/*.kzb "$KZBS/"
    sed -e 's/"x": 12,/"x": 0,/' -e 's/"w": 696,/"w": 720,/' "$MOD/modification/displaymanager.json" > "$DM"
    differ "$MOD/modification/displaymanager.json" "$DM" "the stand-in for upstream's file equals this mod's"
    card "$INSTALL_ZIP"; run
    rc_is 0 "install over manual mod"; said "images: 0 written, 15 already in place"; said "displaymanager.json: 1 written"
    all_modified "install over manual mod"
    card "$UNINSTALL_ZIP"; run
    all_stock "uninstall after manual mod"

    echo "12 upgrade from a release up to v0.1.5: the note it kept on the unit is removed"
    fresh_unit; card "$INSTALL_ZIP"; mkdir -p "$OLD_STATE"; echo "v0.1.5 (2026-12-29)" > "$OLD_STATE/VERSION"
    run
    rc_is 0 "upgrade"; all_modified "upgrade"; missing "$OLD_STATE" "the old note is still on the unit"
    mkdir -p "$OLD_STATE"; echo "v0.1.5" > "$OLD_STATE/VERSION"; card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall after upgrade"; all_stock "uninstall after upgrade"; missing "$OLD_STATE" "the old note is still on the unit after the uninstall"
    fresh_unit; card "$INSTALL_ZIP"; mkdir -p "$OLD_STATE/backup"; echo "saved by v0.1.x" > "$OLD_STATE/backup/displaymanager.json"
    run
    rc_is 0 "upgrade with saved files"; said "left there"; exists "$OLD_STATE/backup/displaymanager.json" "files an earlier release saved were deleted"
    card "$UNINSTALL_ZIP"; run
    rc_is 0 "uninstall with saved files"; said "left there"; all_stock "uninstall with saved files"
    exists "$OLD_STATE/backup/displaymanager.json" "files an earlier release saved were deleted by the uninstall"

    echo "12b the old option files do nothing any more"
    fresh_unit; card "$INSTALL_ZIP"; : > "$CARD/mod/fullscreen-rvc/SKIP_LEFT_DRAWER"; : > "$CARD/mod/fullscreen-rvc/SKIP_FULLSCREEN"; run
    rc_is 0 "old option files"; all_modified "old option files"; exists "$JAR" "jar missing although option files are gone"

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
    rm "$CARD/mod/fullscreen-rvc/MODE"; run
    rc_is 1 "MODE missing"; said "MODE on the card is missing"; all_stock "MODE missing"

    echo "15b each package works alone on the card, and holds only what its script needs"
    fresh_unit; card "$INSTALL_ZIP"
    missing "$CARD/mod/fullscreen-rvc/stock" "the install package carries the stock files"
    missing "$CARD/mod/fullscreen-rvc/uninstall.sh" "the install package carries the uninstaller"
    run; rc_is 0 "install package alone"; all_modified "install package alone"
    rm -rf "$CARD/mod/fullscreen-rvc" "$CARD/mod/command.sh" "$CARD/mod/custom.sh"; card "$UNINSTALL_ZIP"
    missing "$CARD/mod/fullscreen-rvc/fullscreen" "the uninstall package carries the modified files"
    missing "$CARD/mod/fullscreen-rvc/left-drawer" "the uninstall package carries the jar"
    missing "$CARD/mod/fullscreen-rvc/install.sh" "the uninstall package carries the installer"
    run; rc_is 0 "uninstall package alone"; said "Uninstalled."; all_stock "uninstall package alone"; missing "$JAR" "jar still there"

    echo "15c MODE and the rest of the card from different packages: nothing is written"
    fresh_unit; card "$INSTALL_ZIP"; echo uninstall > "$CARD/mod/fullscreen-rvc/MODE"; run
    rc_is 1 "install package with MODE uninstall"; said "uninstall.sh is missing on the card"; all_stock "install package with MODE uninstall"
    fresh_unit; card "$UNINSTALL_ZIP"; card "$INSTALL_ZIP"; echo uninstall > "$CARD/mod/fullscreen-rvc/MODE"
    cp "$MOD"/modification/*.png "$IMAGES/"; run
    rc_is 1 "both scripts on the card, MODE changed by hand"; said "damaged on the card: MODE"; said "Nothing was changed"
    same "$MOD/modification/2100002.png" "$IMAGES/2100002.png" "uninstall ran against the install package's file list"

    echo "16 command.sh alone on the card"
    fresh_unit; card "$INSTALL_ZIP"; rm -rf "$CARD/mod/fullscreen-rvc"; run
    rc_is 1 "payload missing"; said "fullscreen-rvc folder was not found"
}

for SHELL_UT in "${@:-sh}"; do
    if command -v "$SHELL_UT" > /dev/null 2>&1; then scenarios; else echo "== shell: $SHELL_UT not found, skipped"; fi
done

echo
echo "$checks checks, $failures failed"
[ "$failures" = 0 ]
