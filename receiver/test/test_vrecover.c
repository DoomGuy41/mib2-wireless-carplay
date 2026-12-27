/* test_vrecover.c - host test: no frame is left out of a burst, and the repair after a lost one (vrecover.h) */
#include <stdio.h>
#include <string.h>
#include "plat.h"
#include "content.h"
#include "vrecover.h"
#include "resume.h"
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
    for (t = 0; t < 1200; t += 250) sent += resume_step(&m, 1, 'p', 1, 5, t);
    for (; t < 2500; t += 250) sent += resume_step(&m, 0, 'z', 1, 5, t);
    check(sent == 1, "music pauses by itself after a second: play sent once");
    for (; t < 30000; t += 250) sent += resume_step(&m, 1, t > 15000 ? 'z' : 'p', 1, 5, t);
    check(sent == 1, "a pause later on is the user's");
    resume_reset(&m); resume_step(&m, 1, 'p', 1, 5, 0);
    for (sent = 0, t = 1000; t < 9000; t += 250) sent += resume_step(&m, 0, 'z', 1, 6, t);
    check(!sent, "the user touched something: nothing sent");
    resume_reset(&m); resume_step(&m, 1, 'p', 1, 5, 0);
    for (sent = 0, t = 1000; t < 9000; t += 250) sent += resume_step(&m, 0, 'z', 0, 5, t);
    check(!sent, "a call, Siri or the car's own source: nothing sent");
    resume_reset(&m);
    for (sent = 0, t = 0; t < 20000; t += 250) sent += resume_step(&m, 0, 'z', 1, 5, t);
    check(!sent, "music that was paused before stays paused");
    resume_reset(&m); resume_step(&m, 1, 'p', 1, 5, 0);
    for (sent = 0, t = 1000; t < 9000; t += 250) sent += resume_step(&m, 0, 'z', 1, 5, t);
    check(sent == 2, "at most two tries");
    printf(fails ? "%d FAILED\n" : "VRECOVER ALL PASS\n", fails);
    return fails != 0;
}
