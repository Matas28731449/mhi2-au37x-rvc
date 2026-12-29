# Changelog

Each `## vX.Y.Z` section becomes the notes of that release. Releases are always tagged `v<major>.<minor>.<patch>`.

## v0.1.6

Slimmer SD card package; nothing changes on screen. The reworked installer has passed desktop tests only.

- The folder on the card is `mod/fullscreen-rvc` instead of `mod/improved-rvc`. Delete the old one from the card.
- The option files `SKIP_LEFT_DRAWER` and `SKIP_FULLSCREEN` are gone: the package installs as one set.
- The installer no longer saves a camera file that something else had changed, and the package no longer carries the `earlier` folder that this needed. The uninstall always puts the stock P5089 files back.
- The two archives no longer hold the same files: the install archive has the modified files and the jar, the uninstall archive the stock files. Each is about half the size it was.
- The install is all or nothing. If the unit's HMI code is not the one the jar was built from, nothing is installed; before, the camera part was installed alone.
- A unit without a `jars` folder gets one made, instead of the jar being skipped.
- `CONTRIBUTING.md` and `.github/CODEOWNERS` are removed.
- The picture taken from the upstream mod is removed from the README.
- README: the manual install over SSH, the build steps and the description of the patch's internals are removed; the camera section now gives the figures for the larger picture.
- Nothing of the installer's own is kept on the unit any more. The note of the installed version that releases up to v0.1.5 left in `/mnt/app/root/improved-rvc` is removed by the next install or uninstall.

## v0.1.5

- With the tab at the left edge, its corner overlapped the top-left corner of the open list by about 5 px; in the stock layout the two only touch. The list is now shifted 6 px to the right while a parking view is shown (27–512 px instead of 21–506): the mirror image of the stock spacing plus 2 px. It keeps its size and ends 3 px before the sensor view.
- Passed desktop tests only.

## v0.1.4

v0.1.3 was confirmed on a car: list on the left at its stock size, line and tab at the left screen edge, left softkey lit, no black bars at the sides. One faint line was still left at the popup's old border.

- That line is a second copy: the camera view (and the trailer view) draws the same line image under the popup's, at the same place. v0.1.3 moved only the popup's. The view's copy is now made fully transparent while the view is the current screen. No image is changed, so the line at the left edge stays.
- Passed desktop tests only.

## v0.1.3

The second try on a car showed that v0.1.2 put the options list on the wrong side. The stock list already opens left of the sensor view (21–506 px); v0.1.1's photo, which the "stock position" had been read from, showed that release's own mirroring. v0.1.2 mirrored the list once more, onto the sensor view. The list is now left where the stock software puts it.

- Options list: no longer moved. Left softkey and rotary pushed left still open and close it; the right softkey still does nothing.
- The thin line on the popup's left border is moved to the left screen edge, and the hint tab sticks out of it into the screen.
- While the list is open the left softkey is lit instead of the right.
- Fullscreen camera: 12 blank samples are cut off each side of the camera's line, which removes the black bars at the sides. `displaymanager.json` therefore differs from the upstream mod now; installing over an earlier release replaces it.
- The jar replaces two classes instead of three (`PopupDrawerRendererHigh` is stock again).
- The tab at the left edge and the keys were confirmed on a car with v0.1.2. The line, the softkey light and the trimmed edges have passed desktop tests only.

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
