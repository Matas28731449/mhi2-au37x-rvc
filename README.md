![Fullscreen rear-view camera on an Audi A3 MMI](./preview/fullscreen-camera.jpg)

# Audi MHI2 High Improved Rear View Camera

Rear-view camera improvements for the Audi MIB2 High MMI (MHI2, Harman).

| Part | What it does | Status |
| --- | --- | --- |
| [`fullscreen-camera/`](fullscreen-camera/) | Shows the camera picture across the whole screen, with the parking-sensor view drawn over it on the right | From [mrfixpl/Audi-MHI2-RVC-fullscreen](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen), unchanged |
| [`left-drawer/`](left-drawer/) | Moves the parking options list and its hint icon from the right edge to the left edge, so the list no longer covers the sensor view | New. Passes its desktop test; **not yet tried on a car** |

The two parts are independent. Install either or both.

## Supported units

Audi A3/S3/RS3 (8V) with MIB2 High, hardware MU1326, firmware `MHI2_ER_AU37x_P5089`.

The left-drawer jar replaces two classes of that exact firmware. Do not put it on any other firmware train or version: rebuild it from that unit's own `lsd.jxe` instead (see [Building](#building-the-left-drawer-jar)).

## Before you start

- Use at your own risk. A broken HMI file can leave the screen black until you remove it over SSH.
- Take a full backup of the unit first (for example with the M.I.B. toolbox) and keep it off the internet: it contains your VIN and licence data.
- Not for commercial use.

## Install from the M.I.B. SD card

This is the normal way. It needs the SD card your unit's [M.I.B.](https://github.com/Mr-MIBonk/M.I.B._More-Incredible-Bash) runs from, V3.6 or later.

1. Download `mhi2-au37x-rvc-…-install-sd.zip` from the [latest release](https://github.com/Matas28731449/mhi2-au37x-rvc/releases) and unpack it. It holds one folder, `mod`, with three items in it: `command.sh`, `custom.sh` and the folder `improved-rvc`.
2. Copy those three items into the `mod` folder that is already on the M.I.B. card. Do not drag the unpacked `mod` folder itself onto the card: on a Mac, Finder replaces the folder instead of merging, and M.I.B.'s own files in `mod` would be gone. Eject the card properly.
3. Put the card into SD slot 1 and open M.I.B. in the unit's engineering menu.
4. Run `Advanced Settings → Run individual script`. It runs `/mod/command.sh` from the card.
5. Read the lines on screen. The last one is `DONE. Now reboot the unit.`, or `!! NOT DONE` with the reason in the lines marked `!!` above it.
6. Reboot. On the A3 8V: hold NAV/MAP + RADIO + the rotary knob until the screen goes dark.

Before it writes anything the installer checks that every file on the card is intact, that the firmware is `MHI2_ER_AU37x_P5089`, and that the files it is about to replace exist. The left-drawer jar is installed only if the unit's `lsd.jxe` is the exact file the jar was built from. Running it again is harmless.

To install only one part, put an empty file with one of these names into `mod/improved-rvc/` on the card:

| File | Effect |
| --- | --- |
| `SKIP_LEFT_DRAWER` | fullscreen camera only |
| `SKIP_FULLSCREEN` | left-side options list only |

A copy of the on-screen log is left on the card as `mod/improved-rvc/last_run.log`.

### Uninstall

Same steps with `mhi2-au37x-rvc-…-uninstall-sd.zip`; copying it over the install package on the card is fine. It removes the jar and puts the camera files back: the unit's own copy where the installer had to save one, otherwise the stock P5089 file from the card.

### What is in the packages

Both archives hold the same files and differ only in `MODE`:

| On the card | Purpose |
| --- | --- |
| `mod/command.sh` | what `Run individual script` starts; hands over to `custom.sh` |
| `mod/custom.sh` | finds `improved-rvc` and runs the installer or uninstaller; also what the older `Run Custom Script` menu item starts |
| `mod/improved-rvc/MODE` | `install` or `uninstall` |
| `mod/improved-rvc/install.sh`, `uninstall.sh`, `lib.sh` | the scripts |
| `mod/improved-rvc/MANIFEST`, `VERSION` | checksums of every file, and the release |
| `mod/improved-rvc/fullscreen/` | the modified `displaymanager.json`, 15 images, 4 `.kzb` files |
| `mod/improved-rvc/stock/` | the stock versions of the same 20 files, for the uninstall |
| `mod/improved-rvc/left-drawer/rvc_left_drawer.jar` | the options-list patch |

## Install by hand over SSH

The rest of this page describes each part and how to copy it yourself.

### Connecting

SSH access and the root password are described in the [upstream project](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen) and its [wiki page](http://wiki.mib-helper.com/index.php?title=Audi_MHI2_RVC_fullscreen_patch).

```bash
ssh -oHostKeyAlgorithms=+ssh-rsa -oMACs=hmac-sha1 root@10.173.189.1
```

`10.173.189.1` is the unit on its own WLAN hotspot; over a D-Link USB Ethernet adapter it is `172.16.250.248`.

On the unit, make the two partitions writable before copying anything, and read-only again when you are done:

```bash
mount -uw /net/mmx/mnt/app && mount -uw /net/mmx/mnt/system
```

```bash
mount -ur /net/mmx/mnt/app && mount -ur /net/mmx/mnt/system
```

## Part 1: fullscreen camera

Files are in [`fullscreen-camera/MHI2_AU37x/modification/`](fullscreen-camera/MHI2_AU37x/modification/); the stock files they replace are in [`_originals/`](fullscreen-camera/MHI2_AU37x/_originals/).

| Files | Destination on the unit |
| --- | --- |
| `displaymanager.json` | `/mnt/system/etc/eso/production/` |
| `21000*.png`, `21001*.png` | `/mnt/app/eso/hmi/lsd/images/HMIEarlyAppsEvoHighScale/` |
| `OPS_AU37*.kzb` | `/mnt/app/eso/hmi/lsd/kzbs/HMISystemEvoHighScale/` |

The PNGs in `_kzb/` are the textures packed inside the `.kzb` files, kept for reference; they are not copied to the unit.

From the `modification` folder on your computer, with the partitions writable:

```bash
scp -O -oHostKeyAlgorithms=+ssh-rsa -oMACs=hmac-sha1 displaymanager.json root@10.173.189.1:/mnt/system/etc/eso/production/
```

```bash
scp -O -oHostKeyAlgorithms=+ssh-rsa -oMACs=hmac-sha1 *.png root@10.173.189.1:/mnt/app/eso/hmi/lsd/images/HMIEarlyAppsEvoHighScale/
```

```bash
scp -O -oHostKeyAlgorithms=+ssh-rsa -oMACs=hmac-sha1 OPS_*.kzb root@10.173.189.1:/mnt/app/eso/hmi/lsd/kzbs/HMISystemEvoHighScale/
```

Reboot the unit. To go back, copy the files from `_originals` the same way.

## Part 2: options list on the left

### What changes

Only while one of the four full-screen parking views is shown (camera, sensors only, park assist, trailer assist) and the MMI language is left-to-right:

| | Stock | With the patch |
| --- | --- | --- |
| Hint icon (closed list) | right edge | left edge |
| Options list | slides in from the right, covers the sensor view | slides in from the left, at 35–621 px of 800 |
| Text in the list | left-aligned | left-aligned, layout inside the list unchanged |
| Left softkey | nothing | opens / closes the list |
| Right softkey | opens / closes the list | nothing |
| Rotary pushed left | nothing | opens the list |
| Rotary pushed right | opens the list | closes the list if it is open, otherwise nothing |
| Sensor view | right side | right side, untouched |

Every other screen, and every other options list, behaves as stock. The small parking-sensor popup that appears over other screens is not changed.

Things to expect:

- The hint icon is the stock artwork mirrored, so its arrow points the other way.
- With the list open, its right edge (621 px) still overlaps the left 95 px of the sensor view (526–798 px). Stock covers nearly all of it.
- The title bar still shrinks toward the top left when the list opens, as in stock.
- If the patch cannot find the list panel, the list opens on the right as in stock rather than risk mirrored text.
- Any error inside the patch falls back to the stock behaviour.

### Install by hand

The unit's start script puts every jar in `/mnt/app/eso/hmi/lsd/jars/` ahead of the stock HMI code, so installing is copying one file. Nothing stock is overwritten.

From this repository, with the partitions writable:

```bash
scp -O -oHostKeyAlgorithms=+ssh-rsa -oMACs=hmac-sha1 left-drawer/rvc_left_drawer.jar root@10.173.189.1:/mnt/app/eso/hmi/lsd/jars/
```

If the `jars` folder does not exist yet, create it on the unit first with `mkdir -p /net/mmx/mnt/app/eso/hmi/lsd/jars`.

Check on the unit that the size matches the file here (`ls -l left-drawer/rvc_left_drawer.jar`), then reboot:

```bash
ls -l /net/mmx/mnt/app/eso/hmi/lsd/jars/rvc_left_drawer.jar
```

### Remove

On the unit, with the partitions writable, then reboot:

```bash
rm /net/mmx/mnt/app/eso/hmi/lsd/jars/rvc_left_drawer.jar
```

### Together with the CarPlay mod

[chefranov/mhi2-au37x-carplay](https://github.com/chefranov/mhi2-au37x-carplay) keeps its jars in the same folder. The two do not replace any of the same classes. Its installer stops when it finds a jar it does not know, so run this project's uninstall package (or remove `rvc_left_drawer.jar`) before reinstalling or updating that mod, and install again afterwards. Both projects use `mod/command.sh` and `mod/custom.sh` on the card, so whichever package you copied last is the one that runs.

## Building the left-drawer jar

You need the HMI code of your own unit; it is not in this repository.

1. Copy `/mnt/app/eso/hmi/lsd/lsd.jxe` from the unit (it is also inside an M.I.B. backup).
2. Convert it to a jar with [luka-dev/jxe2jar](https://github.com/luka-dev/jxe2jar). That project also ships the unit's class library, `libs/jcl/MHI2_ER_AU37x_P5089_MU1326/jcl.jar`.
3. Build and test with a JDK 17 or newer:

```bash
LSD_JAR=/path/to/lsd.jar JCL_JAR=/path/to/jcl.jar sh left-drawer/build.sh
```

```bash
LSD_JAR=/path/to/lsd.jar sh left-drawer/test.sh
```

Without the variables both scripts look in a local `_workspace/` folder, which git ignores.

| File | Purpose |
| --- | --- |
| [`src/rvcmod/leftdrawer/LeftDrawer.java`](left-drawer/src/rvcmod/leftdrawer/LeftDrawer.java) | All of the patch's logic |
| [`tool/Patcher.java`](left-drawer/tool/Patcher.java) | Adds thin wrappers to the two stock classes that call into `LeftDrawer`, and writes classes in the format the unit's Java VM accepts |
| [`test/Harness.java`](left-drawer/test/Harness.java) | Desktop test: runs the patched classes on a fake scene and checks positions, text flips and key mapping |

### How it works

The HMI draws the open list and the closed hint icon on two render layers of their own, and can mirror each layer; that is how the stock HMI puts the drawer on the left for right-to-left languages. While a parking view is shown, the patch mirrors those two layers and nothing else, then mirrors the list panel back around its own box. Inside the panel the two mirrors cancel, so rows, text and scrollbar look exactly as stock. The rows are drawn into an offscreen texture that the panel displays, which is why the panel is un-mirrored as a whole rather than text by text.

The patched classes are `DrawerFocusManager` (screen changes, softkeys, rotary pushes) and `WrappedNode3D` (the horizontal flip of a scene node). Each wrapper catches every error and falls back to the stock method.

## Releases

Releases are always tagged `v<major>.<minor>.<patch>`, for example `v0.1.0`. Pushing such a tag makes [the workflow](.github/workflows/release.yml) publish a release with the install and uninstall archives and `SHA256SUMS`; the notes are that tag's section of [CHANGELOG.md](CHANGELOG.md). Every other push builds the same archives as a workflow artifact. The workflow cannot rebuild the jar, because that needs the unit's HMI code, so it packages the committed one after checking its contents.

```bash
sh tools/package.sh v0.0.0
```

```bash
sh tools/test-sd.sh sh dash ksh
```

The first builds both archives into `dist/`. The second runs them against a fake unit under each shell named: install, repeat, uninstall, wrong firmware, damaged card and more.

## Contributing

Changes come in as pull requests and are merged only after the owner's review; see [CONTRIBUTING.md](CONTRIBUTING.md).

## Credits and licence

- Fullscreen camera mod: [mrfixpl](https://github.com/mrfixpl/Audi-MHI2-RVC-fullscreen), copied at commit `f8dc980`. That project has no licence file and asks that it not be used commercially.
- `lsd.jxe` converter: [luka-dev/jxe2jar](https://github.com/luka-dev/jxe2jar).
- The images, `.kzb` and `.json` files, and the two patched classes inside `rvc_left_drawer.jar`, are modified parts of Audi/Harman firmware and remain their owners' property.
