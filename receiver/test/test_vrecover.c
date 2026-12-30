/* test_vrecover.c - host test: no frame is left out of a burst, and the repair after a lost one (vrecover.h) */
#include <stdio.h>
#include <string.h>
#include "plat.h"
#include "content.h"
#include "vrecover.h"
#include "resume.h"
#include "mute.h"
static int fails;
static void check(int ok, const char *what) { printf("%s %s\n", ok ? "PASS" : "FAIL", what); if (!ok) fails++; }
static u8 big[600 * 1024];
static u32 mk(u32 n, u32 len) { big[0] = (u8)((len - 4) >> 24); big[1] = (u8)((len - 4) >> 16); big[2] = (u8)((len - 4) >> 8); big[3] = (u8)(len - 4); big[4] = 0x41; memcpy(big + len - 4, &n, 4); return len; }
static u32 num(const content_au *a) { u32 n; memcpy(&n, a->data + a->len - 4, 4); return n; }

int main(void)
{
    content_au a; u32 i, ok;
    content_reset();
    for (i = 0; i < 40; i++) content_screen_avcc_frame(big, mk(i, 1500), 0);          /* one network read after a stall */
    for (i = 0, ok = 0; content_screen_next(&a); i++) ok += num(&a) == i && a.len == 1500;
    printf("     burst of 40 frames: %u reach the decoder, %u dropped\n", ok, content_screen_dropped());
    check(ok == 40 && !content_screen_dropped(), "burst: every frame in order");
#ifdef CONTENT_BACKLOG_MAX
    /* mixed sizes, a decoder that is slower than the network and refuses now and then */
    u32 in = 0, out = 0, bad = 0, seed = 7, peak = 0;
    content_reset();
    while (out < 60000) {
        for (int k = 0; k < 12 && !content_screen_full(); k++) {
            seed = seed * 1103515245u + 12345u;
            u32 len = in % 997 == 0 ? 500 * 1024 : in % 90 == 0 ? 90000 : 40 + (seed >> 16) % 9000;
            content_screen_avcc_frame(big, mk(in++, len), 0);
        }
        if (content_screen_waiting() > peak) peak = content_screen_waiting();
        for (u32 k = 0; k < 1 + (seed >> 8) % 12 && content_screen_next(&a); k++) {
            if ((seed >> 5) % 7 == 0) { content_screen_unget(); break; }
            bad += num(&a) != out; out++;
        }
        seed = seed * 1103515245u + 12345u;
    }
    printf("     %u frames, up to %u waiting\n", out, peak);
    check(!bad && !content_screen_dropped(), "slow decoder: nothing lost, nothing twice, right order");
#endif
    vrec v; memset(&v, 0, sizeof v);
    check(vrec_gate(&v, 0, 100) && !vrec_ask(&v, 100), "whole picture: frames pass, nothing asked");
    vrec_loss(&v, 1000, 1);
    check(vrec_ask(&v, 1000) && !vrec_ask(&v, 1300) && vrec_ask(&v, 1700), "loss: asked at once, again after 0.7 s");
    check(!vrec_gate(&v, 0, 1100) && !vrec_gate(&v, 0, 2400) && v.skipped == 2, "loss: the good picture stays");
    check(vrec_gate(&v, 1, 2450) && vrec_gate(&v, 0, 2460) && !vrec_ask(&v, 9000), "key frame: all passes again");
    vrec_loss(&v, 5000, 1);
    check(!vrec_gate(&v, 0, 6499) && vrec_gate(&v, 0, 6500) && v.wait, "no key frame: never frozen for more than 1.5 s");
    for (i = 0; vrec_ask(&v, 5000 + (long)i * 700); i++) {}
    check(i == VREC_ASK_MAX, "a phone that never answers is not asked for ever");
    vrec_loss(&v, 90000, 1);
    check(vrec_ask(&v, 90000), "the next loss asks again");
    memset(&v, 0, sizeof v); vrec_loss(&v, 10, 0);
    check(vrec_gate(&v, 0, 11) && vrec_ask(&v, 11), "start without a key frame: shown, and asked");
    resume m; resume_reset(&m); int sent = 0; long t;
    for (t = 0; t < 30000; t += 100) sent += resume_step(&m, t < 1100 ? t : t < 2600 ? 1000 : t, 1, 5, t);
    check(sent == 1, "music pauses by itself after a second: play sent, once when it helps");
    resume_reset(&m);
    for (sent = 0, t = 1000; t < 40000; t += 100) sent += resume_step(&m, 1000, 1, 5, t);
    check(sent == RESUME_TRIES, "it does not help: a few tries, not for ever");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 40000; t += 100) sent += resume_step(&m, t < 16000 ? t : 16000, 1, 5, t);
    check(!sent, "a pause later on is the user's");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 9000; t += 100) sent += resume_step(&m, t < 4000 ? t : 4000, 1, t < 3500 ? 5 : 6, t);
    check(!sent, "the user touched something just before: nothing sent");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 9000; t += 100) sent += resume_step(&m, t < 5000 ? t : t < 6500 ? 5000 : t, 1, t < 300 ? 5 : 6, t);
    check(sent == 1, "a touch long before does not count");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 9000; t += 100) sent += resume_step(&m, t < 1000 ? t : 1000, 0, 5, t);
    check(!sent, "a call, Siri or the car's own source: nothing sent");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 20000; t += 100) sent += resume_step(&m, -1, 1, 5, t);
    check(!sent, "no music at all: nothing is started");
    mutest u; int k[3] = { 0, 0, 0 };
#define RUN(from, to, play, own, fr) for (t = from; t < to; t += 250) k[mute_step(&u, play, own, fr, t)]++
#define CLR k[1] = k[2] = 0
    mute_reset(&u); RUN(0, 5000, 1, 1, 1); check(!k[1] && !k[2], "mute: nothing without a request");
    mute_quiet(&u, 1, 5000); RUN(5000, 6000, 1, 1, 1); RUN(6000, 60000, 0, 2, 1);
    mute_back(&u, 60000); RUN(60000, 61000, 0, 2, 1); RUN(61000, 90000, 1, 1, 1);
    check(!k[1] && !k[2] && !u.st, "mute: the phone pauses and goes on by itself - no key");
    mute_quiet(&u, 1, 100000); RUN(100000, 105000, 1, 1, 1); RUN(105000, 160000, 0, 1, 1);
    check(k[1] == 1 && !k[2], "mute: a phone that goes on playing gets pause, once");
    mute_back(&u, 160000); RUN(160000, 200000, 0, 1, 1); check(k[1] == 1 && k[2] == 1, "mute over: still silent - play, once");
    CLR; mute_quiet(&u, 0, 200000); RUN(200000, 210000, 0, 1, 1); mute_back(&u, 210000); RUN(210000, 230000, 0, 1, 1);
    check(!k[1] && !k[2], "mute without music: nothing is started afterwards");
    mute_quiet(&u, 1, 300000); RUN(300000, 301000, 0, 2, 1); RUN(301000, 320000, 1, 1, 1);
    check(!k[1], "mute: music the user starts meanwhile is left alone");
    mute_back(&u, 320000); RUN(320000, 340000, 0, 1, 0); check(!k[2] && !u.st, "mute over during a call: nothing started");
    mute_quiet(&u, 1, 400000); RUN(400000, 401000, 0, 2, 1); mute_back(&u, 401000); RUN(401000, 402000, 0, 2, 1);
    mute_quiet(&u, 0, 402000); RUN(402000, 410000, 0, 2, 1); mute_back(&u, 410000); RUN(410000, 430000, 0, 1, 1);
    check(k[2] == 1, "muted twice in a row: the music is not forgotten");
    printf(fails ? "%d FAILED\n" : "VRECOVER ALL PASS\n", fails);
    return fails != 0;
}
