# Contributing

This project has one owner, [@Matas28731449](https://github.com/Matas28731449). Nothing reaches `main` or a release without the owner's review and acceptance.

## How to propose a change

1. Fork the repository and make your change on a branch of your fork.
2. Open a pull request against `main` and say what you changed, which firmware you tested on, and how.
3. The workflow has to pass: it checks the jar and runs both SD card packages against a fake unit.
4. The owner reviews it. Only the owner merges, and may ask for changes or decline.

Nobody else can push to `main`, force-push, delete the branch, or create release tags. Releases are tagged `v<major>.<minor>.<patch>` by the owner only.

## What a pull request may contain

- Changes to sources, scripts, tests and documentation.
- **No rebuilt `rvc_left_drawer.jar`.** A binary cannot be reviewed. Change `left-drawer/src` or `left-drawer/tool`; if the change is accepted, the owner rebuilds the jar from the unit's own HMI code.
- **No firmware.** Never add `lsd.jxe`, converted or decompiled HMI code, unit backups, or anything holding a VIN or licence data.
- New or changed image, `.kzb` and `.json` files only together with the stock original they replace, so the uninstall can put it back.

## Testing

```bash
sh tools/test-sd.sh sh dash ksh
```

For changes to the jar's sources, build and run the desktop test as described in the README. Say plainly in the pull request what you did not or could not test, on-car behaviour included.
