@APP@ - WIRELESS CARPLAY FOR VW DISCOVER PRO 9.2" (G13)
Settings page in App-Connect, installed with M.I.B. What changed: CHANGELOG.txt


IF AN EARLIER VERSION (V3 TO V7) IS INSTALLED
Do only part A and part B. No need to remove it, to pair again or to set anything again.
To go back: run the card of the earlier version the same way.


ONLY FOR THIS UNIT
Firmware MHI2_ER_VWG13_K4525 (MU1367). The installer refuses any other firmware.
Earlier versions run in one car, a Golf 7 GTE. @APP@ has only run in an emulated unit with the real firmware so far.
Use it at your own risk.


YOU NEED
- The unit already set up with M.I.B. and the green menu (GEM), and CarPlay working by cable
- Your M.I.B. SD card
- A computer to copy the files


A. PREPARE THE SD CARD (on the computer)
1. Unzip the file. You get a folder named "mod" and two text files.
2. Open the M.I.B. SD card. If it already has a "mod" folder, rename that one to "mod_old".
3. Copy the new "mod" folder to the root of the card (not inside another folder).
4. Check that the lock switch of the card is off, then eject it properly.


B. INSTALL (in the car)
1. Park. Connect a battery charger or leave the car on, so the battery holds.
2. Put the card in slot SD1.
3. Open the green menu (usually: hold MENU for about 10 seconds).
4. Go to: m.i.b. > advanced settings > run individual script (called "run custom script" in some versions).
5. Choose "Run /mod/custom.sh from m.i.b. SD".
6. Wait 1 to 2 minutes, until you read INSTALLED. Until then, do not press Back, remove the card or cut the power.
7. Restart the unit: hold the power button for about 10 seconds.


C. FIRST CONNECTION
1. On the unit, switch on the Wi-Fi hotspot in the Wi-Fi settings.
2. On the iPhone, switch on Wi-Fi, Bluetooth and Siri. Unplug the cable.
3. Pair the iPhone with the car by Bluetooth, if it is not paired yet.
4. On the unit, open App-Connect > Settings and tick:
     - @APP@
     - Start Mib2WCP automatically
5. Unlock the iPhone and accept CarPlay when it asks.
6. Restart the unit once more. From now on CarPlay starts by itself, and faster.


D. SETTINGS (App-Connect > Settings, tap a row to change it)
- Keep CarPlay visible behind pop-ups
- CarPlay bar: left, right, bottom, automatic
- Images: 30 or 60 per second
- Resolution: normal, lower, higher
- Icon size: normal, large, small
- Look: with the car's lights, light, dark
CarPlay closes for a few seconds after a change, then comes back. This is normal.
All rows except the first count for wireless CarPlay only, not for the cable.


E. IF IT DOES NOT CONNECT
1. Read the "@APP@" row: it says how far the connection got.
2. Untick it, wait until the row shows only "@APP@" again, then tick it.
3. Still nothing after a few minutes: forget the car on the iPhone and the iPhone on the car, then pair again from the iPhone.
4. To look for the cause: leave the SD card in for a few minutes with Mib2WCP on (a copy is made every 2 minutes). The logs are then in mod/wcarui/logs.
   They contain no Wi-Fi password, but they do contain the names and Bluetooth addresses of the phone and the car.


F. REMOVE IT
Do this before any firmware update.
1. On the SD card, open mod/wcarui/mode.txt, replace the word install by restore, and save.
2. Run the card again (part B, steps 2 to 5) and wait for "original interface restored".
3. Restart the unit.


G. IF THE SCREEN STAYS BLACK OR FROZEN AFTER INSTALLING
1. Hold the power button for about 10 seconds to restart.
2. As soon as the first screen appears, hold it again for about 10 seconds. The next start uses the original interface once.
3. Then remove it with part F.
4. If that does not help, reinstall the unit's full original firmware from an SD card.


GOOD TO KNOW
- Turn arrows on the cluster depend on the app: Apple Maps sends them, Waze sends nothing to the car.
- The song title and artist show on the cluster. Titles of up to two lines stand still, longer ones change page.


CREDITS
Source and builder: https://github.com/DoomGuy41/mib2-wireless-carplay
Wireless part based on https://github.com/devkapa/mib2-wireless-carplay (GPL-3.0, see LICENSE.txt in mod/wcarui).
Not affiliated with VW, Harman or Apple.
