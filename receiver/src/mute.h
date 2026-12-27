/* The car's mute key. With the cable the car borrows the phone's main sound while it is muted (the phone pauses) and gives
 * it back afterwards (the phone goes on). Our interface part asks for the same: quiet, later back. This part looks after
 * it: a phone that goes on playing in spite of the borrow gets the "pause" key, one that stays silent afterwards gets
 * "play" - the keys that only stop and only start, each at most once, and "play" only if music ran before.
 * Pure, host-tested. */
#ifndef WCAR_MUTE_H
#define WCAR_MUTE_H
#define MUTE_CHECK_MS 2500
#define MUTE_GIVEUP_MS 6000
enum { MUTE_NONE, MUTE_KEY_PAUSE, MUTE_KEY_PLAY };
typedef struct { int st, music, away; long at; } mutest;     /* st: 0 idle, 1 quiet, 2 quiet and checked, 3 back */
static inline void mute_reset(mutest *m) { m->st = m->music = m->away = 0; m->at = 0; }
static inline void mute_quiet(mutest *m, int playing, long now)
{
    if (m->st == 1 || m->st == 2) return;
    m->music = playing || (m->st == 3 && m->music);          /* muted again before the music came back */
    m->st = 1; m->away = 0; m->at = now;
}
static inline void mute_back(mutest *m, long now)
{
    if (m->st == 1 || m->st == 2) { m->st = m->music ? 3 : 0; m->at = now; }
}
/* playing: music arrives; owner: whose the main sound is (1 phone, 2 car); free: no call, no Siri */
static inline int mute_step(mutest *m, int playing, int owner, int free, long now)
{
    if (m->st == 1) {
        if (owner == 2) m->away = 1;
        if (m->away) { m->st = 2; return MUTE_NONE; }        /* the phone gave it away: what starts later is the user's */
        if (now - m->at < MUTE_CHECK_MS) return MUTE_NONE;
        m->st = 2;
        return playing && free ? MUTE_KEY_PAUSE : MUTE_NONE;
    }
    if (m->st == 3) {
        if (now - m->at < MUTE_CHECK_MS) return MUTE_NONE;
        if (playing || now - m->at > MUTE_GIVEUP_MS) { mute_reset(m); return MUTE_NONE; }
        if (!free) return MUTE_NONE;
        mute_reset(m);
        return MUTE_KEY_PLAY;
    }
    return MUTE_NONE;
}
#endif
