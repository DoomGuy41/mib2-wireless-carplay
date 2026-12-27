package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * The way of the spoken directions (AirPlay stream 101) to the speakers: sound connection 154, CL_ANN_AMP_DIO_ANNOUNCEMENT.
 * Stock opens it when a CarPlay session starts and closes it when the session ends (ASLHandler.handleAslApiASL_
 * SMARTPHONEINTEGRATION_CONNECTION_ESTABLISHED_CARPLAY / _LOST_CARPLAY). The 155 that AudioChannelPolicy ALT opens during a
 * prompt is CL_ANN_AMP_DIO_LOWERING: it only turns the music down. Without 154 the music was lowered and nobody spoke
 * (27/12/2026). Asked for again when it was refused or the car closed it. Pure, host-tested in AudioFocusTest.
 */
public final class VoicePolicy {
    public static final int CHANNEL = 154;
    public static final int NONE = 0;
    public static final int SET = 1;
    public static final int RELEASE = 2;
    static final long AGAIN_MS = 5000L;
    static final long GONE_MS = 3000L;       // a session that is away for a moment keeps it

    private boolean ours;
    private long askedAt = -1L;
    private long wantedAt = -1L;
    private int tries;

    /**
     * @param session        our session is up, no cable phone, no call of the car
     * @param stockConnected a session over the cable: stock owns the connection now
     * @param status         its stock status: 0 closed, 2 asked for, 3 open
     */
    public int step(boolean session, boolean stockConnected, int status, long now) {
        if (stockConnected) {
            this.ours = false;
            this.askedAt = -1L;
            this.tries = 0;
            return NONE;
        }
        if (session) {
            this.wantedAt = now;
            if (status == 3) {
                this.tries = 0;
                return NONE;
            }
            if (this.askedAt >= 0L && now >= this.askedAt && now - this.askedAt < AGAIN_MS * (this.tries > 5 ? 6 : 1)) {
                return NONE;
            }
            this.ours = true;
            this.askedAt = now;
            this.tries++;
            return SET;
        }
        if (this.ours && (now - this.wantedAt > GONE_MS || now < this.wantedAt)) {
            this.ours = false;
            this.askedAt = -1L;
            this.tries = 0;
            return status != 0 ? RELEASE : NONE;
        }
        return NONE;
    }

    public int tries() {
        return this.tries;
    }
}
