# Changelog

Each `## vX.Y.Z` section becomes the notes of that release. Releases are always tagged `v<major>.<minor>.<patch>`.

## v0.1.0

First release, for `MHI2_ER_AU37x_P5089` (MU1326) only.

- Fullscreen rear-view camera, unchanged from [mrfixpl/Audi-MHI2-RVC-fullscreen](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen).
- Parking options list and its hint icon on the left edge, opened with the left softkey or by pushing the rotary knob left. **This part has passed its desktop tests but has not been tried on a car yet.** To install without it, put an empty file named `SKIP_LEFT_DRAWER` into `mod/improved-rvc/` on the card.
- Install and uninstall from the M.I.B. SD card (`Advanced Settings → Run individual script`). The installer checks the firmware and every file on the card before it writes anything.
