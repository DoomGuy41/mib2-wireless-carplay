/* What to do after a video frame was lost. Every H.264 frame is a change to the ones before it, and iOS sends a full picture
 * (key frame) only when asked: one lost frame leaves grey or smeared blocks for as long as the phone does not redraw them.
 * So: ask for a key frame at once, again while none came, and keep the last good picture until then - but not longer than
 * HOLD ms, a damaged moving picture is better than a frozen one. The stock receiver asks as well (ScreenStreamReportBadFrames
 * -> forceKeyFrame). Pure, host-tested. */
#ifndef WCAR_VRECOVER_H
#define WCAR_VRECOVER_H
#define VREC_HOLD_MS  1500
#define VREC_ASK_MS    700
#define VREC_ASK_MAX     8
typedef struct {
    int wait;               /* 1 = the decoder's picture is not whole, a key frame is wanted */
    int hold;               /* 1 = do not feed frames that build on the lost one */
    long since, asked;
    unsigned asks;          /* since the loss */
    unsigned losses, skipped;
} vrec;
/* hold = 0: the decoder has just been started, there is no good picture to keep */
static inline void vrec_loss(vrec *v, long now, int hold)
{
    v->losses++;
    if (!v->wait) { v->since = now; v->asks = 0; v->hold = hold; }
    else if (v->asks >= VREC_ASK_MAX) { v->asks = 0; }           /* lost again after giving up: ask again */
    v->wait = 1;
}
/* 1 = send the request now */
static inline int vrec_ask(vrec *v, long now)
{
    if (!v->wait || v->asks >= VREC_ASK_MAX) return 0;
    if (v->asks && now - v->asked < VREC_ASK_MS && now >= v->asked) return 0;
    v->asks++; v->asked = now;
    return 1;
}
/* 1 = feed this frame, 0 = leave it out */
static inline int vrec_gate(vrec *v, int is_key, long now)
{
    if (!v->wait) return 1;
    if (is_key) { v->wait = 0; return 1; }
    if (v->hold && (now - v->since >= VREC_HOLD_MS || now < v->since)) v->hold = 0;
    if (!v->hold) return 1;
    v->skipped++;
    return 0;
}
#endif
