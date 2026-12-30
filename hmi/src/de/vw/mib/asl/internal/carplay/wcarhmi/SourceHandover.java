package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * From the car's Bluetooth player to CarPlay without a pause; pure decision logic, host-tested in AudioFocusTest.
 *
 * The music paused itself about a second after CarPlay had taken it over: when the car leaves its Bluetooth source, its
 * player tells the phone to pause - the same phone that now plays through CarPlay. Over the cable the phone's Bluetooth
 * music link (A2DP with its remote control, AVRCP) is gone by then. Ours was dropped 4 to 7 s after the source change.
 * So: with the first music of a session the link is dropped first, and the source is asked for when it is gone, or
 * after WAIT_MS at the latest.
 */
final class SourceHandover {
    static final long WAIT_MS = 1500L;
    static final long ASK_MS = 500L;

    private boolean done;
    private long since = -1L;
    private long askedAt = -1L;
    private boolean ask;

    /**
     * @param session  our session is up
     * @param wants    music arrives and would start a source request now
     * @param link     the phone's Bluetooth music link: 1 up, 0 down, -1 not known
     * @return true = hold the source request back
     */
    boolean hold(boolean session, boolean wants, int link, long now) {
        this.ask = false;
        if (!session) {
            this.done = false;
            this.since = -1L;
            this.askedAt = -1L;
            return false;
        }
        if (link == 1 && (this.askedAt < 0L || now < this.askedAt || now - this.askedAt >= (this.done ? 10000L : ASK_MS))) {
            this.askedAt = now;
            this.ask = true;              // as soon as the session is up, music or not
        }
        if (this.done || !wants) {
            return false;
        }
        if (this.since < 0L || now < this.since) {
            this.since = now;
        }
        if (link != 1 || now - this.since >= WAIT_MS) {
            this.done = true;
            return false;
        }
        return true;
    }

    /** the last step says: drop the link now */
    boolean ask() {
        return this.ask;
    }
}
