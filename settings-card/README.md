# Mib2WCP: the SD card

An SD card for [M.I.B.](https://github.com/Mr-MIBonk/M.I.B._More-Incredible-Bash) that installs wireless CarPlay with rows on **App-Connect > Settings**.
Only for VW Discover Pro 9.2" (G13), train `MHI2_ER_VWG13_K4525`; the installer refuses other firmware.

**To make the card: [`builder/README.md`](../builder/README.md).** Choose your firmware folder, the rest happens by itself.
Changes per version: [`CHANGELOG.md`](../CHANGELOG.md).

For developers, `build.sh` here makes the card from freshly built parts and runs the interface tests:

```sh
LSD_JAR=lsd.jar JDK=/path/to/jdk8 ASM=asm-9.7.jar:asm-tree-9.7.jar settings-card/build.sh      # result: settings-card/out/mod
```

`LogStallTest` ("older logger: all lines, in order") fails on Linux here; `ALLOW_FAIL=1` goes on in spite of a failed test.
The version number is in one place: `hmi/src/de/vw/mib/asl/internal/carplay/wcarhmi/AppName.java`.

## What is what

| File | What |
|---|---|
| `patch/PatchShadows.java`, `patch/Behind.java` | add our calls to the unit's six classes; stop when a class is not as expected |
| `src/` | the two small classes only this card needs: touch hook, song rows |
| `card/mod/command.sh` | installer and remover: checks firmware, card and encryption first, backs up, verifies every copy |
| `card/mod/wcarui/ui.sh` | starter on the unit: early Bluetooth, start, stop, restart after a failure, saves the pairing |
| `card/mod/wcarui/hook.txt` | lines added to the start script; a start that lasts under 90 s makes the next one original |

The rows themselves are in `hmi/src/.../wcarhmi/SettingsRows.java`, the picture settings in `receiver/src/wcard_v2.c` (`-z`).

## Removing it

Write `restore` in `mod/wcarui/mode.txt` and run the card again. Do this before any firmware update.
