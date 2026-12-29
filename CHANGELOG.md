# Changelog

Each `## vX.Y.Z` section becomes the notes of that release. Releases are always tagged `v<major>.<minor>.<patch>`.

## v0.1.2

The first try on a car showed that v0.1.1 moved the wrong list. The list and the red hint tab seen on the camera view belong to the parking-sensor popup, which has an options drawer of its own; v0.1.1 moved the screen's option drawer instead. This release moves the popup's.

- Hint tab: now at the left screen edge (it stayed on the popup's border before).
- Options list: opens against the left edge at its stock size and ends left of the sensor view (v0.1.1 opened a different, wider list there).
- Right softkey and rotary pushed right no longer open anything (they opened the stock list with mirror-written rows).
- Only while a parking view is the current screen; the popup over other screens is as stock.
- This layout has passed its desktop test and has not been tried on a car yet.

## v0.1.1

- Fixed: the installer looked for the unit's `lsd.jxe` in the wrong folder, never found it, and therefore always skipped the left-side options list ("lsd.jxe on this unit is not the one the jar was built from"). It now reads `/ifs/lsd.jxe`, where the unit keeps it, and says what it found when the check fails.
- The left-side options list has still not been tried on a car.

## v0.1.0

First release, for `MHI2_ER_AU37x_P5089` (MU1326) only.

- Fullscreen rear-view camera, unchanged from [mrfixpl/Audi-MHI2-RVC-fullscreen](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen).
- Parking options list and its hint icon on the left edge, opened with the left softkey or by pushing the rotary knob left. **This part has passed its desktop tests but has not been tried on a car yet.** To install without it, put an empty file named `SKIP_LEFT_DRAWER` into `mod/improved-rvc/` on the card.
- Install and uninstall from the M.I.B. SD card (`Advanced Settings → Run individual script`). The installer checks the firmware and every file on the card before it writes anything.
