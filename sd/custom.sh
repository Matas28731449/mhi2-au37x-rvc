#!/bin/sh
#
# custom.sh - finds the fullscreen-rvc folder on the SD card and runs its
# installer or its uninstaller. Which one is written in the folder's MODE
# file ("install" or "uninstall"). Each release archive brings its own MODE,
# script and file list, so copying one over the other on the card switches
# cleanly; what the other one left there is ignored.
#
# Started by command.sh (M.I.B. V3.6+, "Run individual script") or directly
# by M.I.B.'s older "Run Custom Script".

echo "=== Audi MHI2 High Improved Rear View Camera ==="

HERE=${0%/*}
[ "$HERE" = "$0" ] && HERE=.

PAYLOAD=""
for d in "$HERE/fullscreen-rvc" /net/mmx/fs/sda0/mod/fullscreen-rvc /net/mmx/fs/sda1/mod/fullscreen-rvc; do
    if [ -f "$d/lib.sh" ] && { [ -f "$d/install.sh" ] || [ -f "$d/uninstall.sh" ]; }; then
        PAYLOAD=$d
        break
    fi
done

if [ -z "$PAYLOAD" ]; then
    echo "!! The fullscreen-rvc folder was not found next to this script."
    echo "!! It belongs in the mod folder of the SD card: /mod/fullscreen-rvc/"
    echo "!! Nothing was changed."
    exit 1
fi

MODE=""
[ -f "$PAYLOAD/MODE" ] && read -r MODE < "$PAYLOAD/MODE"
case "$MODE" in
    install|uninstall)
        if [ ! -f "$PAYLOAD/$MODE.sh" ]; then
            echo "!! /mod/fullscreen-rvc/$MODE.sh is missing on the card."
            echo "!! Copy the package to the card again. Nothing was changed."
            exit 1
        fi
        sh "$PAYLOAD/$MODE.sh" "$PAYLOAD"
        RC=$? ;;
    *)
        echo "!! /mod/fullscreen-rvc/MODE on the card is missing or unreadable."
        echo "!! Copy the package to the card again. Nothing was changed."
        exit 1 ;;
esac

# Keep a copy of the log on the card; the one on the unit is gone after a reboot.
for d in "${TMPDIR:-}" /tmp /dev/shmem; do
    if [ -n "$d" ] && [ -f "$d/fullscreen-rvc.log" ]; then
        mount -uw "${PAYLOAD%/mod/*}" 2>/dev/null
        cp "$d/fullscreen-rvc.log" "$PAYLOAD/last_run.log" 2>/dev/null \
            && sync && echo "Log saved on the card: mod/fullscreen-rvc/last_run.log"
        break
    fi
done

echo ""
if [ "$RC" = "0" ]; then
    echo "DONE. Now reboot the unit."
else
    echo "!! NOT DONE (exit $RC). Read the lines marked !! above."
fi
exit $RC
