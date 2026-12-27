/* Music that stops by itself right after CarPlay took it over: the phone plays for about a second and pauses, because the
 * car leaves its Bluetooth source at that moment (its media player sends "pause", or the phone loses that output). If this
 * happens within WINDOW ms of the first sound of a session, and nobody touched the car's controls, no call or Siri runs and
 * the phone still owns the sound, a "play" is sent - the key that only starts, never the play/pause one. At most TRIES
 * times. Pure, host-tested. */
#ifndef WCAR_RESUME_H
#define WCAR_RESUME_H
#define RESUME_WINDOW_MS 10000
#define RESUME_SETTLE_MS   700
#define RESUME_TRIES         2
typedef struct { long first, paused; unsigned input; int tries, done; } resume;
static inline void resume_reset(resume *r) { r->first = r->paused = -1; r->input = 0; r->tries = 0; r->done = 0; }
/* playing: music arrives from the phone; status: 'p' play, 'z' pause, 0 unknown/other; free: no call, no Siri, the phone
 * owns the sound; input: counter of touches and keys. 1 = send "play" now */
static inline int resume_step(resume *r, int playing, int status, int free, unsigned input, long now)
{
    if (r->done) return 0;
    if (r->first < 0) {
        if (!playing || status == 'z') return 0;
        r->first = now; r->input = input;
        return 0;
    }
    if (input != r->input || now - r->first > RESUME_WINDOW_MS || now < r->first) { r->done = 1; return 0; }
    if (status != 'z' || !free) { r->paused = -1; return 0; }
    if (r->paused < 0) { r->paused = now; return 0; }
    if (now - r->paused < RESUME_SETTLE_MS) return 0;
    r->paused = -1;
    if (++r->tries >= RESUME_TRIES) r->done = 1;
    return 1;
}
#endif
