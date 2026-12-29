# Audi MHI2 High Improved Rear View Camera

Rear-view camera improvements for the Audi MIB2 High MMI (MHI2, Harman).

| Part | What it does | Status |
| --- | --- | --- |
| [`fullscreen-camera/`](fullscreen-camera/) | Shows the camera picture across the whole screen, with the parking-sensor view drawn over it on the right | From [mrfixpl/Audi-MHI2-RVC-fullscreen](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen), with the camera's blank side edges trimmed |
| [`left-drawer/`](left-drawer/) | Moves the hint tab of the parking-sensor popup and the line it sits on to the left screen edge, and opens the popup's options list with the left softkey instead of the right | New. Tab, line, keys, softkey light and the trimmed camera edges confirmed on a car; **removing the camera view's second line and the 6 px shift of the list have passed desktop tests only** |

The SD card package installs both parts as one set.

## Supported units

Audi A3/S3/RS3 (8V) with MIB2 High, hardware MU1326, firmware `MHI2_ER_AU37x_P5089`.

The left-drawer jar replaces two classes of that exact firmware, so the installer refuses any other firmware train or version.

## What it changes on the unit

Everything the mod touches, all of it put back or removed by the uninstall package:

| On the unit | Change | What for |
| --- | --- | --- |
| `/mnt/system/etc/eso/production/displaymanager.json` | 1 file replaced | tells the unit where on the screen to draw the camera picture and which part of the camera's signal to use: the whole screen instead of the small stock window |
| `/mnt/app/eso/hmi/lsd/images/HMIEarlyAppsEvoHighScale/` | 15 images replaced | the parking view's backgrounds and frames, made transparent so the fullscreen picture shows through |
| `/mnt/app/eso/hmi/lsd/kzbs/HMISystemEvoHighScale/` | 4 `.kzb` files replaced | the sensor drawing (car and segments), without its opaque background |
| `/mnt/app/eso/hmi/lsd/jars/rvc_left_drawer.jar` | 1 file added (and the `jars` folder, if the unit has none yet) | the hint tab, line, list and keys on the left |

Nothing else is written: not the HMI code (`lsd.jxe`), the boot image, coding or adaptations. The two partitions are made writable for the few seconds the script runs and read-only again afterwards. On the SD card the script leaves a copy of its on-screen log, `mod/fullscreen-rvc/last_run.log`.

## Before you start

- Use at your own risk. A broken HMI file can leave the screen black; the way back is then to delete `/mnt/app/eso/hmi/lsd/jars/rvc_left_drawer.jar` over SSH and reboot.
- Take a full backup of the unit first (for example with the M.I.B. toolbox) and keep it off the internet: it contains your VIN and licence data.
- If something else already changed one of the 20 camera files, the installer replaces it and the uninstaller puts the stock P5089 file back, not the changed one.
- Not for commercial use.

## Install from the M.I.B. SD card

This is the normal way. It needs the SD card your unit's [M.I.B.](https://github.com/Mr-MIBonk/M.I.B._More-Incredible-Bash) runs from, V3.6 or later.

1. Download `mhi2-au37x-rvc-…-install-sd.zip` from the [latest release](https://github.com/Matas28731449/mhi2-au37x-rvc/releases) and unpack it. It holds one folder, `mod`, with three items in it: `command.sh`, `custom.sh` and the folder `fullscreen-rvc`.
2. Copy those three items into the `mod` folder that is already on the M.I.B. card. Do not drag the unpacked `mod` folder itself onto the card: on a Mac, Finder replaces the folder instead of merging, and M.I.B.'s own files in `mod` would be gone. Eject the card properly.
3. Put the card into SD slot 1 and open M.I.B. in the unit's engineering menu.
4. Run `Advanced Settings → Run individual script`. It runs `/mod/command.sh` from the card.
5. Read the lines on screen. The last one is `DONE. Now reboot the unit.`, or `!! NOT DONE` with the reason in the lines marked `!!` above it.
6. Reboot. On the A3 8V: hold NAV/MAP + RADIO + the rotary knob until the screen goes dark.

Before it writes anything the installer checks that every file on the card is intact, that the firmware is `MHI2_ER_AU37x_P5089`, that the unit's `lsd.jxe` is the exact file the jar was built from, and that the files it is about to replace exist. If any of that is off it installs nothing. Running it again is harmless.

A copy of the on-screen log is left on the card as `mod/fullscreen-rvc/last_run.log`.

Updating from v0.1.5 or older: delete the old `improved-rvc` folder from the card's `mod` folder; it is no longer used.

### Uninstall

Same steps with `mhi2-au37x-rvc-…-uninstall-sd.zip`; copying it over the install package on the card is fine. It removes the jar and puts the stock P5089 camera files back from the card.

### What is in the packages

Each archive holds only what its own script needs:

| On the card | Install | Uninstall | Purpose |
| --- | --- | --- | --- |
| `mod/command.sh` | ✓ | ✓ | what `Run individual script` starts; hands over to `custom.sh` |
| `mod/custom.sh` | ✓ | ✓ | finds `fullscreen-rvc` and runs the script `MODE` names; also what the older `Run Custom Script` menu item starts |
| `mod/fullscreen-rvc/MODE` | ✓ | ✓ | `install` or `uninstall` |
| `mod/fullscreen-rvc/lib.sh` | ✓ | ✓ | shared by both scripts |
| `mod/fullscreen-rvc/MANIFEST`, `VERSION` | ✓ | ✓ | checksums of every file of that archive, and the release |
| `mod/fullscreen-rvc/install.sh` | ✓ | | the installer |
| `mod/fullscreen-rvc/fullscreen/` | ✓ | | the modified `displaymanager.json`, 15 images, 4 `.kzb` files |
| `mod/fullscreen-rvc/left-drawer/rvc_left_drawer.jar` | ✓ | | the options-list patch |
| `mod/fullscreen-rvc/uninstall.sh` | | ✓ | the uninstaller |
| `mod/fullscreen-rvc/stock/` | | ✓ | the stock versions of the same 20 files |

## Fullscreen camera

The stock software shows only the middle of the camera's picture, in a 528×384 window. With the mod the whole picture is shown across the screen, above the bottom bar:

| | Stock | With the mod |
| --- | --- | --- |
| Picture on screen | 528×384 px | 800×438 px, 73% larger |
| Part of the camera's frame shown | the middle | all of it: 32% more to the sides, 25% more top to bottom |
| Sensor view | opaque strip on the right | drawn over the picture on the right |

To fill the screen the picture is stretched: things look about 15% wider and 9% shorter than the stock software draws them. Heights and positions up and down the screen, which is how distance is read, are not affected by the sideways stretch.

The modified files are in [`fullscreen-camera/MHI2_AU37x/modification/`](fullscreen-camera/MHI2_AU37x/modification/), the stock ones in [`_originals/`](fullscreen-camera/MHI2_AU37x/_originals/). `displaymanager.json` differs from the upstream mod in one place: the camera's line is 720 samples wide and its first and last few are blank, so 12 are cut off each side instead of being shown as black bars.

## Options list on the left

When the car reverses, the MMI shows the camera view as the screen and, on top of it, the parking-sensor popup: the strip at the right edge with the car and the sensor segments. The options list ("End system", volumes, …), the small red hint tab and the thin line the tab sits on belong to that popup.

The stock list already opens left of the popup, at 21–506 px of 800, so it does not cover the sensor view. It is only shifted 6 px to the right, to clear the tab that now sits at its left end. What the stock layout has on the right is everything that leads to it: the line, the tab, the softkey and the softkey's light.

Only while one of the four full-screen parking views is the current screen (camera, sensors only, park assist, trailer assist) and the MMI language is left-to-right:

| | Stock | With the patch |
| --- | --- | --- |
| Line | down the popup's left border (526 px), drawn twice: once by the popup, once by the camera view under it | the popup's is down the left screen edge; the camera view's is not drawn |
| Hint tab | sticks out of the line to the left (about 502–523 px) | sticks out of the line to the right (about 8–29 px), turned around |
| Options list | 21–506 px, left of the sensor view | 27–512 px, same size, still left of the sensor view (which starts at 515) |
| Left softkey | nothing | opens / closes the list |
| Right softkey | opens / closes the list | nothing |
| Rotary pushed left | closes an open list | opens / closes the list |
| Rotary pushed right | opens / closes the list | closes the list if it is open, otherwise nothing |
| Softkey lit while the list is open | right | left |
| Sensor view | right side | right side, untouched |

When the same popup appears over any other screen (radio, map, CarPlay, …) it is exactly as stock, and no other popup or options list is changed.

Things to expect:

- The list's opening animation is the stock one: it grows out of the popup's side toward its place on the left.
- The hint tab is the stock artwork turned around, the way the stock software shows it for right-to-left languages.
- While the popup is there, the drawer keys do not open the screen's own option drawer. In the stock layout the popup takes the right softkey first, so that drawer was not reachable there either.
- The line and the tab slide in together with the popup when the popup appears.
- Any error inside the patch falls back to the stock behaviour.

## Together with the CarPlay mod

[chefranov/mhi2-au37x-carplay](https://github.com/chefranov/mhi2-au37x-carplay) keeps its jars in the same folder. The two do not replace any of the same classes. Its installer stops when it finds a jar it does not know, so run this project's uninstall package (or remove `rvc_left_drawer.jar`) before reinstalling or updating that mod, and install again afterwards. Both projects use `mod/command.sh` and `mod/custom.sh` on the card, so whichever package you copied last is the one that runs.

## Releases

Releases are always tagged `v<major>.<minor>.<patch>`, for example `v0.1.0`. Each one has the install archive, the uninstall archive and `SHA256SUMS`; what changed is in [CHANGELOG.md](CHANGELOG.md).

## Credits and licence

- Fullscreen camera mod: [mrfixpl](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen), copied at commit `f8dc980`. That project has no licence file and asks that it not be used commercially.
- `lsd.jxe` converter: [luka-dev/jxe2jar](https://github.com/luka-dev/jxe2jar).
- The images, `.kzb` and `.json` files, and the two patched classes inside `rvc_left_drawer.jar`, are modified parts of Audi/Harman firmware and remain their owners' property.
