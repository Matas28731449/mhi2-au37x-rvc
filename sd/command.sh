#!/bin/sh
#
# command.sh - entry point for M.I.B. V3.6 and later.
#
# M.I.B.'s "Advanced Settings -> Run individual script" runs exactly one file,
# /mod/command.sh on the M.I.B. SD card (it prints "Nothing to do!" when that
# file is missing). This hands over to custom.sh beside it, which is also what
# the older "Run Custom Script" menu item runs, so both menus do the same.

HERE=${0%/*}
[ "$HERE" = "$0" ] && HERE=.
[ -f "$HERE/custom.sh" ] || HERE=/net/mmx/fs/sda0/mod

if [ ! -f "$HERE/custom.sh" ]; then
    echo "!! custom.sh is missing from the mod folder of the SD card."
    echo "!! Copy command.sh, custom.sh and the fullscreen-rvc folder into /mod/."
    exit 1
fi

sh "$HERE/custom.sh"
