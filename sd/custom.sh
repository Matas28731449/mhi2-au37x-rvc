#!/bin/sh
#
# custom.sh - finds the improved-rvc folder on the SD card and runs its
# installer or its uninstaller. Which one is written in the folder's MODE
# file ("install" or "uninstall"); the two release archives differ only in
# that file, so copying one over the other on the card switches cleanly.
#
# Started by command.sh (M.I.B. V3.6+, "Run individual script") or directly
# by M.I.B.'s older "Run Custom Script".
#
# Optional empty files inside /mod/improved-rvc/ on the card, for installing:
#   SKIP_LEFT_DRAWER   install only the fullscreen camera
#   SKIP_FULLSCREEN    install only the left-side options list

echo "=== Audi MHI2 High Improved Rear View Camera ==="

HERE=${0%/*}
[ "$HERE" = "$0" ] && HERE=.

PAYLOAD=""
for d in "$HERE/improved-rvc" /net/mmx/fs/sda0/mod/improved-rvc /net/mmx/fs/sda1/mod/improved-rvc; do
    if [ -f "$d/install.sh" ] && [ -f "$d/uninstall.sh" ] && [ -f "$d/lib.sh" ]; then
        PAYLOAD=$d
        break
    fi
done

if [ -z "$PAYLOAD" ]; then
    echo "!! The improved-rvc folder was not found next to this script."
    echo "!! It belongs in the mod folder of the SD card: /mod/improved-rvc/"
    echo "!! Nothing was changed."
    exit 1
fi

MODE=""
[ -f "$PAYLOAD/MODE" ] && read -r MODE < "$PAYLOAD/MODE"
case "$MODE" in
    install)
        sh "$PAYLOAD/install.sh" "$PAYLOAD"
        RC=$? ;;
    uninstall)
        sh "$PAYLOAD/uninstall.sh" "$PAYLOAD"
        RC=$? ;;
    *)
        echo "!! /mod/improved-rvc/MODE on the card is missing or unreadable."
        echo "!! Copy the package to the card again. Nothing was changed."
        exit 1 ;;
esac

# Keep a copy of the log on the card; the one on the unit is gone after a reboot.
for d in "${TMPDIR:-}" /tmp /dev/shmem; do
    if [ -n "$d" ] && [ -f "$d/improved-rvc.log" ]; then
        mount -uw "${PAYLOAD%/mod/*}" 2>/dev/null
        cp "$d/improved-rvc.log" "$PAYLOAD/last_run.log" 2>/dev/null \
            && sync && echo "Log saved on the card: mod/improved-rvc/last_run.log"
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
