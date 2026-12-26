package de.vw.mib.asl.internal.carplay.common;

import de.vw.mib.asl.framework.internal.framework.AbstractASLTarget;
import de.vw.mib.asl.framework.internal.impl.displaymanagement.DisplayManagementServicesProvider;

/**
 * Keeps CarPlay visible behind pop-ups. The stock HMI covers the CarPlay canvas with a black picture and asks the phone to
 * stop its video while any pop-up with buttons is open; here a pop-up counts only while the rear view camera is on the
 * screen (camera and CarPlay share one video layer, CarPlay cannot be shown then anyway). Voice control stays stock.
 */
public final class PopupBehind {
    private static final int POPUP_TIMER = 100015;      // EV_CARPLAY_POPUP_DELAY_TIMER -> PopupHandler.popupTimerElapsed()
    private static final int REAR_VIEW_CAMERA = 2;      // DisplayableServiceImpl mapping 17 -> 2
    private static boolean last;
    /** the owner's choice on the App-Connect settings page (SettingsRows); true = original behaviour */
    public static volatile boolean stock;

    private PopupBehind() {
    }

    /** Replaces properties.isPopupOpen() in PopupHandler.checkPopupState(). Any problem gives the stock behaviour. */
    public static boolean covers(boolean popupOpen, AbstractASLTarget target) {
        boolean covers = popupOpen;
        if (popupOpen && !stock) {
            try {
                covers = DisplayManagementServicesProvider.getServices().getDisplayableService().isDisplayableShown(REAR_VIEW_CAMERA);
                target.retriggerOrStartTimer(POPUP_TIMER, 1000L, false);   // the camera can come and go under an open pop-up
            } catch (Throwable t) {
                covers = true;
            }
        }
        if (popupOpen != last) {
            last = popupOpen;
            System.out.println("[PopupBehind] pop-up ".concat(popupOpen ? (covers ? "open: CarPlay covered" : "open: CarPlay stays") : "closed"));
        }
        return covers;
    }
}
