# Mib2WCP changelog

The app = the settings-page card in `settings-card/`. Only for `MHI2_ER_VWG13_K4525`. French version on the card: `mod/wcarui/CHANGELOG.txt`.

## V8.0 (30 December 2026, not tried in a car yet)
**Added**
- The car calls the remembered iPhone itself as soon as Bluetooth is up
- Music packets that arrive out of order are put back in order; lost ones are concealed instead of leaving a hole
- A failed start is tried again every 60 s, 10 times at most
- Microphone converted to the stream's rate (devkapa)
- `builder/`: makes the card from the firmware folder

**Fixed**
- Music pausing itself at the start: the phone's Bluetooth music link is dropped before the switch to CarPlay, and playback is asked for again as soon as the sound stops
- The music reserve announced in V5 was never active (stream 102 was renamed to 100 before the test). Now active, 800 ms
- The car stayed discoverable over Bluetooth during the whole session, on the radio chip the Wi-Fi uses

**Changed**
- Name and version shown on App-Connect > Settings
- Start: Ed25519 in extended coordinates (about 70 times faster), firewall and TCP values set in the background, shorter waits
- Sound runs at a higher priority than picture and interface
- Lighter background monitor, logs copied to the card every 2 minutes instead of 20 seconds

## V7 (27 December 2026)
**Added** mute pauses the music on the phone, unmute resumes it. **Fixed** sound staying off after a mute.

## V6 (27 December 2026)
**Fixed** spoken directions missing from the speakers.

## V5 (27 December 2026)
**Fixed** damaged blocks staying in the picture; first attempt at the pause at the start (not enough, redone in V8.0); false "session lost" after changing a picture setting.
**Added** sound reserve (inactive by mistake until V8.0); the log tells whether a cut came from the Wi-Fi or from the unit.

## V4 (27 December 2026): V3 merged with devkapa's version of 26 December
**Added** calls, network name and signal bars on the cluster without having used the cable; all turns of a long route.
**Changed** long titles are shown page by page. **Fixed** Bluetooth missing its start on a busy unit.

## V3 (26 December 2026)
**Added** rows for the bar's side, frame rate, resolution, icon size and look; turn arrows on the cluster (Apple Maps).
**Fixed** stuck on "opening CarPlay" after ignition off and on. **Changed** Bluetooth module in place before the car starts Bluetooth. **Removed** duplicate album line.

## V2 (26 December 2026)
**Added** all-in-one card, installed once, with tick boxes on App-Connect > Settings. **Removed** the one-hour limit of the trial cards.

## V1 (26 December 2026)
Not usable: two file names differed only in case.
