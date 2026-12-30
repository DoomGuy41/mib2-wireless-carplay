/* host test: music packets in order, holes hidden, the reserve kept (audfix.h + cushion.h) */
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <math.h>
#include "plat.h"
#include "cushion.h"
#include "audfix.h"
#include "media.h"
static int fails;
static void check(int ok, const char *what) { printf("%s %s\n", ok ? "PASS" : "FAIL", what); if (!ok) fails++; }
static u32 got[70000], ng, gone;
static void out(void *c, const u8 *p, u32 len, u32 missing) { (void)c; (void)len; u32 v; memcpy(&v, p, 4); gone += missing; if (ng < 70000) got[ng++] = v; }
static void put(jbuf *j, u32 n, long now) { u8 b[300]; memcpy(b, &n, 4); jb_put(j, b, 300, (u16)(n + 65500), now, out, 0); }
static int rising(void) { for (u32 i = 1; i < ng; i++) if (got[i] <= got[i - 1]) return 0; return 1; }

/* a drive: every 1024/48000 s a packet; arrival times as given; the output takes 480 frames every 10 ms. old = the way it was */
typedef struct { u32 dry, silent_ms, cut_ms, hidden; int low; } drive;
static jbuf J; static hide H; static glue G; static cushion C;
static double fifo; static drive D; static int old; static u32 last_n; static int have_last;
static void play(void *c, const u8 *p, u32 len, u32 missing)
{
    (void)c; (void)p; (void)len;
    static short pcm[2048], fit[2048 + 16];
    int mode = glue_step(&G, (int)fifo, (int)(C.want / 4));
    for (u32 m = 0; m < missing && m < HIDE_MAX; m++) { u32 n = hide_make(&H, pcm); D.hidden++; fifo += n; }
    memset(pcm, 1, sizeof pcm); hide_seen(&H, pcm, 1024, 2);
    fifo += glue_apply(mode, pcm, 1024, 2, fit);
}
static drive run(int is_old, double loss, double swap, int stall_every_ms, int stall_ms, double ppm, int seconds)
{
    static struct { double t; u32 n; } q[512]; int nq = 0;
    old = is_old; memset(&D, 0, sizeof D); jb_reset(&J); hide_reset(&H); glue_reset(&G); fifo = 0; have_last = 0; srand(5);
    cushion_init(&C, 48000, 2, old ? 150 : MUSIC_RESERVE_MS); if (!old) C.again = C.want / 2;
    u32 n = 0; double ts = 0, front = 0; int started = 0; D.low = 100000;
    for (int ms = 0; ms < seconds * 1000; ms++) {
        while (ts <= ms) {
            double at = ts + rand() % 12, in = fmod(ts, stall_every_ms);
            if (in < stall_ms) at += stall_ms - in;                     /* the radio was away: all of it comes together */
            if (at < front) at = front;                                 /* a radio link keeps the order ... */
            front = at;
            if (rand() < swap * RAND_MAX) at += 45;                     /* ... but for the odd packet */
            if (rand() >= loss * RAND_MAX && nq < 512) { q[nq].t = at; q[nq++].n = n; }
            n++; ts += 1024.0 / 48.0 * (1 + ppm / 1e6);
        }
        for (int i = 0; i < nq; i++) if (q[i].t <= ms) {
            u32 k = q[i].n; nq--; for (int m = i; m < nq; m++) q[m] = q[m + 1];     /* what comes together keeps its order */
            i--;
            if (old) { if (have_last && (int)(k - last_n) <= 0) { D.cut_ms += 21; continue; } if (have_last) D.cut_ms += (k - last_n - 1) * 21; last_n = k; have_last = 1; fifo += 1024; }
            else { u8 b[8] = { 0 }; jb_put(&J, b, 8, (u16)k, ms, play, 0); }
        }
        if (!old) jb_poll(&J, play, 0, ms);
        if (ms % 10 == 0) {
            u32 dry = C.dry, w = cushion_take(&C, (u32)fifo * 4, 1920);
            if (w) started = 1; else if (started) D.silent_ms += 10;
            if (w && w < 1920) D.silent_ms += 10 - w / 192;
            fifo -= w / 4; D.dry += C.dry - dry;
            if (ms > 300000 && (int)fifo / 48 < D.low) D.low = (int)fifo / 48;
        }
    }
    return D;
}

int main(void)
{
    static jbuf j; u32 i; jb_reset(&j);
    for (i = 0; i < 60000; i++) put(&j, i, i * 21);
    check(ng == 60000 && rising() && !gone, "in order (and past 65535): passed on as they are");
    jb_reset(&j); ng = gone = 0;
    put(&j, 0, 0); put(&j, 2, 21); put(&j, 3, 42); check(ng == 1, "a hole: the next ones wait");
    put(&j, 1, 60); check(ng == 4 && rising() && !gone && j.swapped == 1, "the late one comes: all in order, nothing lost");
    put(&j, 1, 61); check(ng == 4 && j.late == 1, "the same again: dropped");
    put(&j, 6, 100); jb_poll(&j, out, 0, 200); check(ng == 4, "waits");
    jb_poll(&j, out, 0, 250); check(ng == 5 && gone == 2 && got[4] == 6, "given up after 150 ms: two missing");
    put(&j, 40, 300); put(&j, 42, 310); put(&j, 90, 320); jb_poll(&j, out, 0, 500); jb_poll(&j, out, 0, 900); check(rising() && gone == 2 + 33 + 1 + 47, "wide holes counted, order kept");
    put(&j, 30000, 1000); check(got[ng - 1] == 30000, "the phone starts anew: goes on at once");
    srand(3); jb_reset(&j); ng = gone = 0; u32 lost = 0; static u32 w[60000];
    for (i = 0; i < 60000; i++) w[i] = i;
    for (i = 0; i + 6 < 60000; i++) if (rand() % 9 == 0) { u32 k = i + 1 + (u32)rand() % 5, t = w[i]; w[i] = w[k]; w[k] = t; }
    for (i = 0; i < 60000; i++) { if (rand() % 50 == 0) { lost++; continue; } put(&j, w[i], i * 21); jb_poll(&j, out, 0, i * 21); }
    jb_poll(&j, out, 0, 60000 * 21 + 500);
    printf("     %u sent, %u lost on the way, %u played, %u reported missing, %u late\n", i, lost, ng, gone, j.late);
    check(rising() && ng + gone + j.late >= 59990 && ng > 60000 - lost - 700, "a mess of swaps and losses: right order, all accounted for");

    static short a[2048], b[2048 + 16]; hide_reset(&H); check(hide_make(&H, a) == 0, "nothing heard yet: nothing made up");
    double jump = 0, prev = 0; int big_e = 0;
    for (int k = 0; k < 12; k++) {
        if (k == 4 || k == 5 || k == 9) hide_make(&H, a);
        else { for (int s = 0; s < 1024; s++) a[2 * s] = a[2 * s + 1] = (short)(9000 * sin((k * 1024 + s) * 2 * M_PI * 440 / 48000)); hide_seen(&H, a, 1024, 2); }
        for (int s = 0; s < 1024; s++) { double d = fabs(a[2 * s] - prev); if (d > jump) jump = d; prev = a[2 * s]; if (abs(a[2 * s]) > 9100) big_e = 1; }
    }
    printf("     largest step in a 440 Hz tone with hidden holes: %.0f (the tone's own: 518)\n", jump);
    check(jump < 1400 && !big_e, "hidden holes make no click");
    for (int s = 0; s < 1024; s++) a[2 * s] = a[2 * s + 1] = (short)(9000 * sin(s * 2 * M_PI * 440 / 48000));
    int okl = 1;
    for (int m = -1; m <= 1; m++) { u32 n = glue_apply(m, a, 1024, 2, b); double jj = 0; for (u32 s = 1; s < n; s++) if (fabs((double)b[2 * s] - b[2 * s - 2]) > jj) jj = fabs((double)b[2 * s] - b[2 * s - 2]);
        printf("     fit %d: %u frames, largest step %.0f\n", m, n, jj); okl &= n == (m > 0 ? 1028u : m < 0 ? 1023u : 1024u) && jj < 900; }
    check(okl, "stretching and shortening: 4 more, 1 less, no click");

    struct { const char *n; double loss, swap; int every, ms; double ppm; } t[] = {
        { "clean link", 0, 0, 60000, 0, 0 }, { "stalls of 300 ms every 7 s", 0, 0, 7000, 300, 0 }, { "stalls of 500 ms every 20 s", 0, 0, 20000, 500, 0 },
        { "1 % lost, 1 % swapped", .01, .01, 60000, 0, 0 }, { "clocks 100 ppm apart", 0, 0, 60000, 0, 100 }, { "clocks -100 ppm apart", 0, 0, 60000, 0, -100 },
        { "everything together", .005, .01, 9000, 400, 80 } };
    int good = 1;
    for (u32 k = 0; k < sizeof t / sizeof *t; k++) {
        drive o = run(1, t[k].loss, t[k].swap, t[k].every, t[k].ms, t[k].ppm, 3600), n = run(0, t[k].loss, t[k].swap, t[k].every, t[k].ms, t[k].ppm, 3600);
        printf("     %-28s an hour before: %4u breaks, %6u ms silent, %6u ms cut | now: %u breaks, %u ms silent, %u packets hidden, reserve never under %d ms\n",
               t[k].n, o.dry, o.silent_ms, o.cut_ms, n.dry, n.silent_ms, n.hidden, n.low);
        good &= n.dry == 0;
    }
    check(good, "an hour of driving on a bad link: the output never runs dry");
    printf(fails ? "%d FAILED\n" : "test_audfix: all passed\n", fails);
    return fails != 0;
}
