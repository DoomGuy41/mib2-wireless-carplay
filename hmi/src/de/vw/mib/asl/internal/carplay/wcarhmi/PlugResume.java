package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * D-131: plugging the phone in must not stop the music. The phone may still pause in the moment before it leaves the USB
 * audio mode; when it played right before the plug and says "pause" within a few seconds after it, it is asked to play on,
 * once. Pure and synchronized: the App-Connect thread reports the plug, the poller feeds the phone's play state.
 */
final class PlugResume {
    static final long SETTLE_MS = 2500L;      // the phone is out of the USB audio mode by then
    static final long WINDOW_MS = 12000L;     // a pause later than this is the user's
    static final long FRESH_MS = 4000L;       // "played right before"
    private long playedAt = -1L, pluggedAt = -1L;
    private boolean armed;

    synchronized void plugged(long now) {
        this.armed = this.playedAt >= 0L && now >= this.playedAt && now - this.playedAt <= FRESH_MS;
        this.pluggedAt = now;
    }

    /** every poll; status as iap2btd writes it (play, pause, ...), busy = a call or Siri; true = send "play" now */
    synchronized boolean step(String status, boolean busy, long now) {
        if (this.armed && (busy || now < this.pluggedAt || now - this.pluggedAt > WINDOW_MS)) {
            this.armed = false;
        }
        if ("play".equals(status)) {
            this.playedAt = now;
        } else if (this.armed && "pause".equals(status) && now - this.pluggedAt >= SETTLE_MS) {
            this.armed = false;
            return true;
        }
        return false;
    }
}
