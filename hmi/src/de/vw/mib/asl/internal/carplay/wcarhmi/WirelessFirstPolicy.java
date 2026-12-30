package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * D-129 (owner: "wireless usually connects automatically, so it should take priority. when plugged in, wired should not
 * start"): when an iPhone on the cable is kept from the stock software. Pure and synchronized: the poller feeds it, the
 * App-Connect thread asks it.
 *   - a wireless session is up: always;
 *   - the phone is on its way (Bluetooth link up, no session yet): for ATTEMPT_MS, so a failed attempt cannot hold it for ever;
 *   - a phone is remembered and wireless still has its chance: START_MS after the start, PLUG_MS after plugging in,
 *     RETRY_MS after a session ended. After that the cable works as in a stock car.
 */
final class WirelessFirstPolicy {
    static final long START_MS = 60000L;
    static final long PLUG_MS = 20000L;
    static final long RETRY_MS = 60000L;
    static final long ATTEMPT_MS = 60000L;

    private boolean on, known, session, seen;     // seen: a session ran since the start, so there is a wireless phone
    private long now, until = -1L, linkedAt = -1L;

    /** every poll: `known` = a wireless phone is remembered and the wireless stack is not switched off */
    synchronized void step(boolean on, boolean known, int stage, long now) {
        this.now = now;
        this.on = on;
        this.known = known || this.seen;
        if (this.until < 0L) {
            this.until = now + START_MS;
        }
        boolean up = stage >= StatusV2.CONNECTED;
        if (this.session && !up) {
            this.until = now + RETRY_MS;
        }
        this.session = up;
        this.seen |= up;
        if (stage < StatusV2.BT_LINK) {
            this.linkedAt = -1L;
        } else if (this.linkedAt < 0L) {
            this.linkedAt = now;
        }
    }

    synchronized void plugged(long now) {
        if (this.until < now + PLUG_MS) {
            this.until = now + PLUG_MS;
        }
    }

    synchronized boolean want(long now) {
        if (!this.on || this.now == 0L) {
            return false;
        }
        return this.session || this.linkedAt >= 0L && now - this.linkedAt < ATTEMPT_MS || this.known && now < this.until;
    }

    synchronized boolean session() {
        return this.session;
    }
}
