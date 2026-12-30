# Mib2WCP: native wireless CarPlay for the VW MIB2 High (Harman MHI2)

**[Build it yourself](builder/README.md)** (choose your firmware folder, the rest happens by itself) · **[Changelog](CHANGELOG.md)**

Wireless CarPlay running **on the head unit itself**, with no dongle or adapter. A research project on one car:
VW Discover Pro, train `MHI2_ER_VWG13_K4525`, MU 1367 (QNX, Tegra 3). Other trains are untested; the Bluetooth part is
tied to exact binary hashes and refuses to load anywhere else.

> **This is a fork** of [devkapa/mib2-wireless-carplay](https://github.com/devkapa/mib2-wireless-carplay). The Bluetooth module, the iAP2
> engine, the CarPlay receiver and the cluster functions are devkapa's work. This fork adds a settings page on the unit,
> an SD card installer for M.I.B., and fixes found while running it in a second car.

## Screenshots

Taken with V8.0 in the unit's real interface, running in an emulator, with a simulated phone. A test picture stands in for CarPlay,
because there is no iPhone there. On a unit set to French, our rows are in French.

**App-Connect > Settings**: tap a row to change it. The first row also shows how far the connection got.

| | |
|---|---|
| ![Rows for start, automatic start, pop-ups, bar, images and resolution](docs/screenshots/settings-1.png) | ![Rows for icon size and look](docs/screenshots/settings-2.png) |

**A message of the car while CarPlay is on the screen**

| Original | With "Keep CarPlay visible behind pop-ups" |
|---|---|
| ![The message on a black screen](docs/screenshots/popup-original.png) | ![The message with CarPlay still visible behind it](docs/screenshots/popup-with-mib2wcp.png) |

**The iPhone is being connected**

<img src="docs/screenshots/connecting.png" alt="Message: connection will be established via Apple CarPlay" width="50%">

## What this fork adds

| Change | State |
|---|---|
| Rows on App-Connect > Settings: wireless CarPlay on/off, start by itself, CarPlay visible behind pop-ups | in use in the car |
| Rows for the picture: side of the CarPlay bar, 30/60 images, resolution, icon size, light or dark | in use in the car; each value tried on the emulated unit only |
| After ignition off and on, the car calls the phone again. Before, it stayed on "opening CarPlay": a lost Bluetooth link kept its last stage, and a phone that was only on the Wi-Fi counted as a running attempt | in use in the car; checked step by step on the emulated unit |
| Bluetooth module in place before the car's Bluetooth starts, from the card's own starter; waits for the hotspot instead of a fixed time | in use in the car; timed on the emulated unit |
| Turn symbols when the app names no kind of turn (from angle, text, lanes); the car now announces room for 50 turns | host-tested |
| Song text for a cluster that gives the title two lines: what fits stands still, a longer title or artist changes page (devkapa's pages, two lines at a time). A `clustertext.width` marker gives the one-line pages back | host-tested |
| After a Bluetooth restart the installer waits for the module instead of looking once: on a busy unit the session stayed without Bluetooth | emulated unit |
| Lasting picture faults: up to 1024 frames wait for the decoder instead of 6, a frame the busy decoder refuses is handed over again, and after a loss a key frame is asked for (`receiver/src/vrecover.h`) | fault seen in the car, cause reproduced and fixed on the host (`receiver/test/run_video.sh`) |
| Music pausing by itself a second after the start: the phone's Bluetooth music link is dropped before the switch to CarPlay (`SourceHandover`), and "play" is sent when the sound stops within the first 15 s without a touch (`receiver/src/resume.h`) | seen in the car, a first fix was not enough; this one host-tested, cause not proven by a car log |
| The car calls the remembered phone itself as soon as its Bluetooth is up, instead of waiting for the phone (`BtDsi.pageStep`) | host-tested |
| Spoken directions were silent, only the music went down: the car's sound connection for them (154, `CL_ANN_AMP_DIO_ANNOUNCEMENT`) was never opened. It is now, for the whole session as stock does (`VoicePolicy`) | fault reported from the car; fix host-tested |
| The car's mute key: the phone played on, and after the mute no sound came back. Stock borrows the phone's main sound while CarPlay is muted and gives it back afterwards, but only for a cable session. We do the same now (`MutePolicy`, `changeModes` borrow/unborrow), keep CarPlay the car's source meanwhile, keep the volume of 162 unlocked and open the sound output anew afterwards. A phone that does not follow gets the pause or play key (`mute.h`) | fault reported from the car, its exact cause there not proven; fix host-tested, car side also in an emulated unit |
| Music without holes: packets put back in order, lost ones concealed, 800 ms in reserve (`receiver/src/audfix.h`), the car no longer discoverable during a session, sound at a higher priority; a log line that tells radio gaps from delays of the program | host-tested (one simulated hour with 1 % lost and 1 % swapped: 469 breaks before, 0 now) |
| Shorter start: Ed25519 about 70 times faster, firewall and TCP values set in the background, waits of 0.25 s, a failed start tried again | emulated unit |
| The album line on the cluster stays empty, it often repeated the title | in use in the car |
| K4525's shell passes SIGTERM on to its process group: scripts are now ended with `kill -9` | emulated unit |
| The six HMI classes that are not here can be made from your own unit's software (`settings-card/patch/`) | in use in the car |

"In use in the car" is about the version **before** the merge with devkapa's changes of 26 December 2026. The merged code in this branch
has run on the emulated unit with the real firmware (install over the earlier version, early and late Bluetooth start, a simulated
phone with music, a changing route and a call), but not in a car yet. How to build the card: `builder/README.md`.

## State of the original project

This is devkapa's own table, about his car.

| Feature | State |
|---|---|
| Wireless CarPlay: Bluetooth hand-over, picture, sound, touch, Siri, steering wheel keys | works in the car (2.4 GHz) |
| Song title and artist on the instrument cluster | works in the car |
| Song text on one line | the rolling version still jumped between lines in the car; now shown in standing pages, host-tested |
| CarPlay directions on the cluster's navigation page | in the car they appeared, but with wrong turns and streets on longer routes (only 8 turns were kept); fixed, passes on the emulated unit with a 40-turn route, not yet in the car again |
| The same directions with CarPlay over the cable | host-tested and run inside the unit's own iAP2 driver under emulation, not yet run in the car |
| Recent calls, dial, answer and hang up from the cluster; call sound; network and bars | in the car dialling worked, calls had no sound and the network was unknown when no cable session came first; fixed, passes on the emulated unit, not yet in the car again |
| Two map apps open: the idle one no longer clears the directions of the guiding one; after a call the CarPlay sound source is kept 15 s so that the radio does not cut in | host-tested; not run in a car |
| Lanes, exit numbers, phone battery, missed calls, favourites on the cluster; radio arrow keys follow the radio setting | host-tested; unknown which of these this cluster draws |
| 2.4 GHz tuning (20 MHz, more transmit power, larger buffers, phone link statistics) | host-tested; its effect is not measured |
| Plugging the phone in to charge does not start CarPlay over the cable while wireless is up or on its way | works in the car, but the phone then moved its sound to "Dock Connector"; fix (`receiver/src/cablequiet.c`) tested on a fake USB stack only |
| Your voice in calls | garbled in the car: the microphone always delivers 16 kHz and was sent as 24/48 kHz; converted now (`receiver/src/micres.c`), not yet in the car |
| "For your own safety" message at the start: a tick box in Settings > Screen turns it off, and CarPlay is no longer black underneath it | the switch works in the car |
| Permanent install without an SD card | works in the car; the start was slow because Bluetooth was restarted. Its module now goes in place before Bluetooth starts (emulated unit only so far) |
| 5 GHz | the phone never joined the unit's 5 GHz network; not pursued |

Directions depend on the app: the phone has to send iAP2 route guidance. Whether Waze does is open:
others report that it sends no turns, while the press reported cluster support in some cars from version 5.4 on. With Waze our cluster page stayed empty.

## How it works

| Directory | What |
|---|---|
| `btstack-inject/` | small module loaded into the unit's Bluetooth stack: adds the iAP2 service record and a data bridge |
| `iap2-engine/` | iAP2 over Bluetooth: identification, authentication through **the car's own** Apple chip, Wi-Fi hand-over, now playing, route guidance, calls |
| `wired-cluster-nav/` | library loaded into the stock `mm-ipod`: asks for route guidance when CarPlay runs over the cable |
| `receiver/` | the AirPlay/CarPlay receiver: pairing, encrypted control, H.264 to the unit's decoder, audio, touch, install scripts |
| `receiver/perm/` | the permanent install: start gate, supervisor, installer, uninstaller |
| `hmi/` | Java side in the unit's HMI: status popups, CarPlay screen, keys, cluster text, directions, calls |
| `builder/` | this fork: makes the SD card from your firmware folder |
| `settings-card/` | this fork: installer and starter on the card, class patcher |
| `pmlink/`, `sdcard/`, `tools/` | path-manager helper, SD card scripts, link-stub generator |

`receiver/ARCHITECTURE.md` has the details. Trial and decision numbers in comments (`D-0xx`) refer to the private lab log.

## What is not here

No VW firmware, no maps, no extracted keys, no ready-made card. The compiled parts of this repository are in `builder/prebuilt/`. Six HMI classes replace or change VW
classes and are left out, so `hmi/` does not build a complete jar by itself: `CurrentStationInfo`, `PopupHandler`, `AccessImpl`,
`DefaultCanvasController`, `TelephoneBindingFactoryCarPlay`, `PreferredList`. The builder makes them from your own unit's
classes; do not publish the jar that comes out. The ARM builds link against libraries from your own unit.
Some dry runs need files from your own unit in `unit-files/` (`etc/mm/iap2.cfg`, `mnt/app/eso/hmi/lsd/lsd.sh`).

## Tests (macOS)

```sh
cd receiver && ./build_host.sh        # C tests + loopback session; needs python3 with "cryptography"
cd iap2-engine && ./build_host.sh     # iAP2 tests + a simulated phone
wired-cluster-nav/build.sh            # host tests; the ARM build and the emulated driver need files from your unit
receiver/test/dryrun_parallel.sh      # installer on a fake unit, 4 shells (needs unit-files/)
settings-card/test/test_starter.sh    # the card's starter on a fake unit (needs mksh)
settings-card/test/test_installer.sh  # the card's installer on a fake unit (needs the finished card and unit-files/)
receiver/test/check_perm.sh           # permanent install on a fake unit (needs unit-files/)
```

## Safety

This changes software in a car. It can leave you with a head unit that needs recovery. Have a full backup and a way
back first, and test only while parked. No warranty.

## Testing without a car

[devkapa/mhi2-emulator](https://github.com/devkapa/mhi2-emulator) runs the unit's own QNX, Java machine and HMI on a computer, in a window, from your own firmware.

## Related work

Independent projects on the same or sibling units, whose published findings were useful to compare with:
[tomasz-twardzicki/MHI2-Carplay-Maps](https://github.com/tomasz-twardzicki/MHI2-Carplay-Maps),
[chrzanowy/mhi2-wireless-carplay](https://github.com/chrzanowy/mhi2-wireless-carplay),
[elibosley/mib2-carplay-cluster](https://github.com/elibosley/mib2-carplay-cluster),
[luka-dev/mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi).

## Licence

The project's own code is under the GNU GPL, version 3 (`LICENSE`), with an additional permission for the Helix decoder and the unit's
own software (`LICENSE-EXCEPTION.md`). Third-party code keeps
its own terms: libopus (BSD, `receiver/third_party/opus-1.5.2/COPYING`) and the Helix AAC decoder (RPSL/RCSL, texts in
`receiver/third_party/helix-aac/`).

Not affiliated with Volkswagen, Harman or Apple. CarPlay, AirPlay and Siri are trademarks of Apple Inc.
