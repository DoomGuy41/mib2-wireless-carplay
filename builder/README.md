# Build Mib2WCP yourself

You choose the firmware folder, the builder does the rest. The result is the SD card content for
[M.I.B.](https://github.com/Mr-MIBonk/M.I.B._More-Incredible-Bash): `builder/out/Mib2WCP_Vx.x.zip` and the same unzipped, `builder/out/mod`.

There is no ready-made card to download, because one of its files contains six of the unit's own classes with a few calls added.
So everybody makes it from the firmware of their own unit, and keeps it.

## You need

- The firmware **MHI2_ER_VWG13_K4525** (MU1367) as a folder on your computer: the one with `metainfo2.txt` and `MMX2`. No other firmware works.
- Internet for the first run (about 150 MB), 1 GB of free space, about 5 to 10 minutes
- Windows 10/11 (64 bit), Linux (x86-64) or a Mac with an Apple chip. Other computers: a Java 8 JDK of your own, `--jdk FOLDER`

## Do it

1. Download this repository: **Code > Download ZIP**, branch `app-connect-settings`, and unzip it.
2. Open the folder `builder` and start
   - Windows: `build_windows.bat` (if Python is missing, it asks Windows to install it)
   - Linux, Mac: `build_linux_mac.sh` in a terminal
3. Choose the firmware folder.
4. Wait for `DONE`, then copy `out/mod` to the root of the M.I.B. SD card and follow `out/README.txt`.

Without the question: `python3 mib2wcp.py --firmware FOLDER`. All options: `python3 mib2wcp.py --help`.

## What it does

1. Finds `mifs-stage2.img` below the folder and unpacks the interface file `lsd.jxe` from it (`firmware.py`, plain Python); stops if it is
   not the one of K4525.
2. Downloads [jxe2jar](https://github.com/luka-dev/jxe2jar), a Java 8 JDK and ASM, at one fixed revision, and compares every file with
   `downloads.json` (SHA-256). They stay in `builder/cache`.
3. Converts the interface to a jar, adds our calls to six classes, compiles our Java part.
4. Puts the card together with the parts in `prebuilt/`, which run on the unit.

Nothing of the firmware leaves your computer.

## The parts in `prebuilt/`

Compiled from this repository, checked against `prebuilt/SHA256SUMS` in every build. To make them yourself: clang, `arm-none-eabi` binutils,
the libraries of your own unit in `unit-files/`, then `build.sh` in `btstack-inject`, `pmlink`, `receiver`, `iap2-engine` and
`wired-cluster-nav`, and `settings-card/build.sh` for the card (it runs the interface tests too).

## If it stops

| Message | What to do |
|---|---|
| no mifs-stage2.img below ... | choose the folder that contains `metainfo2.txt` and `MMX2` |
| this firmware is ... | another firmware; the app does not work on it |
| download of ... failed | start it again, what is there already is kept |
| no ready-made Java 8 for this computer | install a Java 8 JDK and add `--jdk FOLDER` |

Tried from start to end on Linux. The Windows and Mac start files have not been tried yet: please report what happens.
