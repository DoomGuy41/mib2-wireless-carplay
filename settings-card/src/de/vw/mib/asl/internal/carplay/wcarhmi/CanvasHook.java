package de.vw.mib.asl.internal.carplay.wcarhmi;

import de.vw.mib.event.TouchEvent;
import de.vw.mib.widgets.models.CanvasModel;

/** Called first by the patched DefaultCanvasController.consumeTouchEvent: hands touches of the CarPlay canvas to CanvasTouch. */
public final class CanvasHook {
    private CanvasHook() {
    }

    /** @return true = the touch belongs to the wireless session, the stock widget must not see it */
    public static boolean consume(Object widget, TouchEvent e) {
        try {
            CanvasModel m = (CanvasModel) widget;
            if (m.get_displayable() != CanvasModel.DISPLAYABLE_EXTERNAL_SMARTPHONE) {
                return false;
            }
            return CanvasTouch.onCanvasTouch(e.getType(), e.getX() - m.getAbsX(), e.getY() - m.getAbsY(), m.get_width(), m.get_height());
        } catch (Throwable t) {
            return false;
        }
    }
}
