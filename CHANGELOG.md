# Changelog

Each `## vX.Y.Z` section becomes the notes of that release.

## v0.1.0-beta.2

- The archives are now named `mhi2-au37x-rvc-…-install-sd.zip` and `mhi2-au37x-rvc-…-uninstall-sd.zip`, after the repository. Their contents are the same as in v0.1.0-beta.1.
- The left-side options list still has not been tried on a car. To install without it, put an empty file named `SKIP_LEFT_DRAWER` into `mod/improved-rvc/` on the card.

## v0.1.0-beta.1

First packaged build, for `MHI2_ER_AU37x_P5089` (MU1326) only.

- Fullscreen rear-view camera, unchanged from [mrfixpl/Audi-MHI2-RVC-fullscreen](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen).
- Parking options list and its hint icon on the left edge, opened with the left softkey or by pushing the rotary knob left. **This part has passed its desktop tests but has not been tried on a car yet.** To install without it, put an empty file named `SKIP_LEFT_DRAWER` into `mod/improved-rvc/` on the card.
- Install and uninstall from the M.I.B. SD card (`Advanced Settings → Run individual script`). The installer checks the firmware and every file on the card before it writes anything.
