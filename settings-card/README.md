# Settings-page card

An SD card for [M.I.B.](https://github.com/Mr-MIBonk/M.I.B._More-Incredible-Bash) that installs wireless CarPlay with rows on **App-Connect > Settings**.
Only for VW Discover Pro 9.2" (G13), train `MHI2_ER_VWG13_K4525`; the installer refuses other firmware.

There is no ready-made card here: its `ClusterText.jar` contains six of the unit's own classes with a few calls added, so
everybody has to make it from their own unit's software.

## Build

1. Build the parts for the unit as described in the main README: `btstack-inject`, `pmlink`, `receiver`, `iap2-engine`, `wired-cluster-nav`
   (each `build.sh`; they link against libraries from your own unit).
2. Convert your unit's `lsd.jxe` to a jar with [jxe2jar](https://github.com/luka-dev/jxe2jar).
3. Make the card:

   ```sh
   LSD_JAR=lsd.jar JDK=/path/to/jdk8 ASM=asm-9.7.jar:asm-tree-9.7.jar settings-card/build.sh
   ```

   The result is `settings-card/out/card/mod`. Copy it to the root of the M.I.B. card and follow `mod/wcarui/README.txt`.

`LogStallTest` ("older logger: all lines, in order") fails on Linux here; `ALLOW_FAIL=1` goes on in spite of a failed test.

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
