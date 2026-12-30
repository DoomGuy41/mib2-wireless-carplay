/* Music over Wi-Fi (stream 102, one AAC frame of 21 ms per UDP packet) without audible holes. Pure, host-tested.
 *  1. order: a packet that overtook another waits for it, at most JB_WAIT_MS - the reserve plays meanwhile. Before, the late
 *     one was thrown away and every swap was a skip. (The stock receiver has such a buffer too: RTPJitterBuffer.)
 *  2. hide:  a packet that never comes is replaced by the sound around it, fading out, instead of cutting 21 ms from the song.
 *  3. glue:  a reserve that got smaller grows again: 0.4 % slower until it is back, 0.1 % faster when far too much waits.
 *     That also takes up the difference between the phone's clock and the car's. */
#ifndef WCAR_AUDFIX_H
#define WCAR_AUDFIX_H
#define JB_SLOTS   32
#define JB_PKT     2560
#define JB_WAIT_MS 150
typedef struct { u8 d[JB_PKT]; u32 len; int used; } jbslot;
typedef struct { jbslot s[JB_SLOTS]; int on, held; u16 next; long since; u32 swapped, lost, late; } jbuf;
/* missing: packets that are gone for good right before this one */
typedef void (*jb_out)(void *ctx, const u8 *pkt, u32 len, u32 missing);
static inline void jb_reset(jbuf *j) { for (int i = 0; i < JB_SLOTS; i++) j->s[i].used = 0; j->on = j->held = 0; j->since = 0; }
static inline void jb_run(jbuf *j, jb_out out, void *ctx, long now)
{
    while (j->held && j->s[j->next % JB_SLOTS].used) {
        jbslot *s = &j->s[j->next % JB_SLOTS];
        s->used = 0; j->held--; j->next++; j->since = now;
        out(ctx, s->d, s->len, 0);
    }
}
static inline void jb_skip(jbuf *j, jb_out out, void *ctx, long now)     /* the oldest hole is given up */
{
    u32 miss = 0;
    if (!j->held) return;
    while (!j->s[j->next % JB_SLOTS].used) { j->next++; miss++; }
    j->lost += miss;
    jbslot *s = &j->s[j->next % JB_SLOTS];
    s->used = 0; j->held--; j->next++; j->since = now;
    out(ctx, s->d, s->len, miss);
    jb_run(j, out, ctx, now);
}
static inline void jb_poll(jbuf *j, jb_out out, void *ctx, long now)
{
    if (j->held && (now - j->since >= JB_WAIT_MS || now < j->since)) jb_skip(j, out, ctx, now);
}
static inline void jb_put(jbuf *j, const u8 *pkt, u32 len, u16 seq, long now, jb_out out, void *ctx)
{
    int d = j->on ? (int)(s16)(u16)(seq - j->next) : 0;
    if (!j->on || d <= -JB_SLOTS * 8 || d >= JB_SLOTS * 8) {             /* the first one, or the phone started anew */
        while (j->held) jb_skip(j, out, ctx, now);
        j->on = 1; j->next = seq; d = 0;
    }
    if (d < 0) { j->late++; return; }                                    /* twice, or after we gave it up */
    while (d >= JB_SLOTS && j->held) { jb_skip(j, out, ctx, now); d = (int)(s16)(u16)(seq - j->next); if (d < 0) return; }
    if (d >= JB_SLOTS || len > JB_PKT) {                                 /* a hole wider than the buffer */
        while (j->held) jb_skip(j, out, ctx, now);
        d = (int)(s16)(u16)(seq - j->next); if (d < 0) d = 0;
        j->lost += (u32)d; j->next = (u16)(seq + 1); j->since = now;
        out(ctx, pkt, len, (u32)d);
        return;
    }
    if (d == 0) {
        if (j->held) j->swapped++;
        j->next++; j->since = now;
        out(ctx, pkt, len, 0);
        jb_run(j, out, ctx, now);
        return;
    }
    jbslot *s = &j->s[seq % JB_SLOTS];
    if (s->used) { j->late++; return; }
    if (!j->held) j->since = now;
    memcpy(s->d, pkt, len); s->len = len; s->used = 1; j->held++;
}

#define HIDE_FR   2048                                                  /* frames of one packet at most */
#define HIDE_MAX  40                                                    /* longer holes only get this many packets */
#define HIDE_IN   96
typedef struct { short last[HIDE_FR * 2]; short end[2]; u32 fr, ch; int bad; } hide;
static inline void hide_reset(hide *h) { h->fr = 0; h->bad = 0; h->end[0] = h->end[1] = 0; }
static inline int hide_gain(int k) { static const short g[6] = { 256, 200, 130, 60, 15, 0 }; return g[k < 5 ? k : 5]; }
/* one packet of stand-in sound: the last one backwards, forwards, ... (no jump where they meet), fading; 0 = nothing to go by */
static inline u32 hide_make(hide *h, short *out)
{
    if (!h->fr) return 0;
    int g0 = hide_gain(h->bad), g1 = hide_gain(h->bad + 1), back = !(h->bad & 1);
    for (u32 i = 0; i < h->fr; i++) {
        u32 from = back ? h->fr - 1 - i : i;
        int g = g0 + (g1 - g0) * (int)i / (int)h->fr;
        for (u32 c = 0; c < h->ch; c++) h->end[c] = out[i * h->ch + c] = (short)(h->last[from * h->ch + c] * g / 256);
    }
    h->bad++;
    return h->fr;
}
/* a real packet: remembered, and joined smoothly to what was made up before it */
static inline void hide_seen(hide *h, short *pcm, u32 fr, u32 ch)
{
    if (fr > HIDE_FR || ch < 1 || ch > 2) { hide_reset(h); return; }
    if (h->bad && h->ch == ch)
        for (u32 i = 0; i < HIDE_IN && i < fr; i++)
            for (u32 c = 0; c < ch; c++) pcm[i * ch + c] = (short)((h->end[c] * (int)(HIDE_IN - i) + pcm[i * ch + c] * (int)i) / HIDE_IN);
    h->bad = 0; h->fr = fr; h->ch = ch;
    memcpy(h->last, pcm, fr * ch * 2);
}

typedef struct { int avg16, mode, seen; } glue;                          /* avg16: smoothed level in frames x 16 */
static inline void glue_reset(glue *g) { g->avg16 = 0; g->mode = 0; g->seen = 0; }
/* once per packet: frames waiting, frames wanted. 1 = stretch, -1 = shorten, 0 = as it is */
static inline int glue_step(glue *g, int level, int want)
{
    if (level < 0 || want <= 0) return 0;
    if (g->seen < 48) { g->avg16 += (level * 16 - g->avg16) / ++g->seen; return 0; }
    g->avg16 += (level * 16 - g->avg16) / 48;                            /* about a second */
    int l = g->avg16 / 16;
    if (!g->mode) g->mode = l * 10 < want * 7 ? 1 : l * 10 > want * 20 ? -1 : 0;
    else if (g->mode > 0 ? l * 20 >= want * 19 : l * 10 <= want * 13) g->mode = 0;
    return g->mode;
}
/* in -> out (room for fr + 4): 4 frames more or 1 less per packet; returns the new number */
static inline u32 glue_apply(int mode, const short *in, u32 fr, u32 ch, short *out)
{
    u32 n = 0, step = mode > 0 ? fr / 4 : fr;
    if (!mode || fr < 64) { memcpy(out, in, fr * ch * 2); return fr; }
    for (u32 i = 0; i < fr; i++) {
        if (mode < 0 && i == fr / 2) {                                   /* two frames become their mean */
            for (u32 c = 0; c < ch; c++) out[(n - 1) * ch + c] = (short)((in[(i - 1) * ch + c] + in[i * ch + c]) / 2);
            continue;
        }
        for (u32 c = 0; c < ch; c++) out[n * ch + c] = in[i * ch + c];
        n++;
        if (mode > 0 && i % step == step / 2) {
            for (u32 c = 0; c < ch; c++) out[n * ch + c] = (short)((in[i * ch + c] + in[(i + 1) * ch + c]) / 2);
            n++;
        }
    }
    return n;
}
#endif
