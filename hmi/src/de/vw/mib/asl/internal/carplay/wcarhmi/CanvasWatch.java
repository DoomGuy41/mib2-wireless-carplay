package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * D-128: the CarPlay layer is black after every return to it until the phone sends a picture, and the phone sends one
 * only when its screen changes or when asked. The policy counts a return only after two polls (2 s) away, so a short trip
 * to another screen, or the rear camera, was never answered with a request: black until a tap. This looks five times a
 * second and asks at once when the layer comes back; a second request 1 s later covers a layer that is up a little late.
 */
final class CanvasWatch {
    static final long AGAIN_MS = 1000L;

    private int last = -1;
    private long againAt = -1L;
    private boolean gone;
    int returns;

    /** shown: 1 on screen, 0 not, -1 unreadable (no change). true = ask the phone for a picture now */
    boolean step(int shown, long now) {
        if (shown == 0) {
            this.last = 0;
            this.gone = true;
            this.againAt = -1L;
            return false;
        }
        if (shown == 1 && this.last == 0) {
            this.last = 1;
            this.returns++;
            this.againAt = now + AGAIN_MS;
            return true;
        }
        if (shown == 1) {
            this.last = 1;
        }
        if (this.againAt >= 0L && (now >= this.againAt || now < this.againAt - AGAIN_MS)) {
            this.againAt = -1L;
            return true;
        }
        return false;
    }

    /** was the layer away since the last call, however briefly */
    boolean takeGone() {
        boolean g = this.gone;
        this.gone = false;
        return g;
    }

    /** no session: forget everything */
    void reset() {
        this.last = -1;
        this.againAt = -1L;
        this.gone = false;
    }
}
