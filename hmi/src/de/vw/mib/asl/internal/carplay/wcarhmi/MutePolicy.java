package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * The car's mute key while our wireless session plays; pure decision logic, host-tested in AudioFocusTest.
 *
 * With the cable, stock borrows the phone's main sound as soon as CarPlay is not audible (CarPlayAudiohandling
 * .checkAudibleStatus -> borrowMainAudio: the phone pauses, its stream ends) and gives it back when it is audible again
 * (unborrowMainAudio: the phone goes on, a new stream begins). All of it sits behind properties.isConnected(), which is
 * false without a cable: our phone played on into an output the car had paused, and after the mute nothing was heard.
 */
public final class MutePolicy {
    public static final int NONE = 0;
    public static final int QUIET = 1;       // muted: ask the phone to pause, keep the car's volume of CarPlay unlocked
    public static final int BACK = 2;        // over: give the sound back
    public static final int UNMUTE = 3;      // the user started music on the phone or the screen while muted: end the mute
    static final long STUCK_MS = 15000L;     // no mute any more, yet never reported as audible
    static final long RETURN_MS = 15000L;    // the route waits this long for the music to come back

    private boolean muted;
    private boolean away;            // the phone gave its main sound away since the mute
    private long mutedAt = -1L;      // last time the mute was seen
    private long backAt = -1L;

    /**
     * @param session our session is up, no cable, no call of the car
     * @param ours    CarPlay is the car's source and its connection 162 is open
     * @param mute    stock getCurrentMuteState(): the mute is the car's active connection
     * @param audible stock getCurrentAudibleState(): CarPlay can be heard
     * @param media   music arrives from the phone
     * @param maud    the phone's main-sound owner: 1 phone, 2 car
     */
    public int step(boolean session, boolean ours, boolean mute, boolean audible, boolean media, int maud, long now) {
        if (!session || !ours) {
            this.muted = false;      // session over, or another source: AudioFocusPolicy looks after that
            this.away = false;
            this.backAt = -1L;
            return NONE;
        }
        if (!this.muted) {
            if (!mute) {
                return NONE;
            }
            this.muted = true;
            this.away = false;
            this.mutedAt = now;
            return QUIET;
        }
        if (mute) {
            this.mutedAt = now;
            if (maud == 2) {
                this.away = true;
            } else if (maud == 1 && this.away && media) {
                this.away = false;
                return UNMUTE;
            }
            return NONE;
        }
        // a spoken direction on top of the mute hides it for a moment: only "audible" ends it
        if (audible || now < this.mutedAt || now - this.mutedAt > STUCK_MS) {
            this.muted = false;
            this.backAt = now;
            return BACK;
        }
        return NONE;
    }

    public boolean muted() {
        return this.muted;
    }

    /** the phone is silent because of the mute: CarPlay stays the car's source */
    public boolean holds(long now) {
        return this.muted || this.backAt >= 0L && now >= this.backAt && now - this.backAt < RETURN_MS;
    }
}
