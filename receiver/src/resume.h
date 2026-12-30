/* Music that stops by itself right after CarPlay took it over: the phone plays for about a second and pauses, because the
 * car leaves its Bluetooth source at that moment (its media player sends "pause", or the phone loses that output). If this
 * happens within WINDOW ms of the first sound of a session, nobody touched the car's controls just before, no call or Siri
 * runs and the car did not ask for silence, a "play" is sent - the key that only starts, never the play/pause one, so one
 * too many does no harm. At most TRIES times.
 * It goes by the sound itself. The first version waited for the phone to report "paused", which comes over a second channel
 * that is only up some seconds after the music: it hardly ever acted. Pure, host-tested. */
#ifndef WCAR_RESUME_H
#define WCAR_RESUME_H
#define RESUME_WINDOW_MS 15000
#define RESUME_SETTLE_MS   600
#define RESUME_GAP_MS     1800
#define RESUME_USER_MS    2500
#define RESUME_TRIES         4
typedef struct { long first, sound, sent, touched; unsigned input; int tries, done, known; } resume;
static inline void resume_reset(resume *r) { r->first = r->sound = r->sent = r->touched = -1; r->input = 0; r->known = 0; r->tries = 0; r->done = 0; }
/* sound: time of the last audible music of this session, -1 none yet; free: no call, no Siri, no silence asked for;
 * input: counter of touches and keys. 1 = send "play" now */
static inline int resume_step(resume *r, long sound, int free, unsigned input, long now)
{
    if (r->done) return 0;
    if (!r->known) { r->known = 1; r->input = input; }                    /* the counter runs since the program started */
    if (input != r->input) { r->input = input; r->touched = now; }
    if (sound < 0) return 0;
    if (r->first < 0) r->first = sound;
    r->sound = sound;
    if (now - r->first > RESUME_WINDOW_MS || now < r->first) { r->done = 1; return 0; }
    if (!free || now - sound < RESUME_SETTLE_MS) return 0;
    if (r->touched >= 0 && r->touched >= sound - RESUME_USER_MS) { r->done = 1; return 0; }   /* the user stopped it */
    if (r->sent >= 0 && now - r->sent < RESUME_GAP_MS) return 0;
    r->sent = now;
    if (++r->tries >= RESUME_TRIES) r->done = 1;
    return 1;
}
#endif
