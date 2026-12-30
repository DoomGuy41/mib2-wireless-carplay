/* D-130: the microphone's 16 kHz -> the stream's rate: length, pitch, level, no seams between blocks, mirror images gone */
#include "t.h"
#include <math.h>
#include <stdlib.h>
#include "micres.h"
static short in[32000], out[100000], two[100000];
static u32 run(u32 rate, u32 block, short *o)
{
    static micres r; u32 k = 0, i = 0;
    T_OK(micres_open(&r, rate) == 0, "%u Hz opens", rate);
    while (i < 32000) {
        u32 n = block ? block : 1 + (u32)rand() % 700; if (n > 32000 - i) n = 32000 - i; if (n > micres_room(&r)) n = micres_room(&r);
        micres_push(&r, in + i, n); i += n;
        for (u32 m; (m = micres_pull(&r, o + k, block ? 100000 - k : 1 + (u32)rand() % 90)) != 0;) k += m;
    }
    return k;
}
static double fit(const short *s, u32 n, double f, double rate, double *snr)
{
    double a = 0, b = 0, e = 0;
    for (u32 i = 0; i < n; i++) { double w = 2 * M_PI * f * i / rate; a += s[i] * sin(w); b += s[i] * cos(w); }
    a *= 2.0 / n; b *= 2.0 / n;
    for (u32 i = 0; i < n; i++) { double w = 2 * M_PI * f * i / rate, d = s[i] - a * sin(w) - b * cos(w); e += d * d; }
    double amp = sqrt(a * a + b * b); *snr = 10 * log10(amp * amp / 2 / (e / n + 1e-9)); return amp;
}
int main(void)
{
    static const u32 R[] = { 8000, 12000, 16000, 24000, 32000, 48000 };
    static micres r;
    T_OK(micres_open(&r, 44100) == -1, "44.1 kHz refused");
    for (int k = 0; k < 6; k++) for (int t = 0; t < 3; t++) {
        double f = t == 0 ? 300 : t == 1 ? 1000 : R[k] >= 16000 ? 5000 : 2000, snr;
        for (int i = 0; i < 32000; i++) in[i] = (short)lrint(12000 * sin(2 * M_PI * f * i / 16000));
        u32 n = run(R[k], 320, out), want = R[k] * 2;
        T_OK(n <= want && n + R[k] / 500 >= want, "%u Hz: 2 s stay 2 s (%u of %u samples)", R[k], n, want);
        double amp = fit(out + R[k] / 4, R[k], f, R[k], &snr);
        T_OK(snr > 60, "%u Hz: %.0f Hz stays a clean %.0f Hz (SNR %.1f dB)", R[k], f, f, snr);
        T_OK(fabs(20 * log10(amp / 12000)) < 0.5, "%u Hz: %.0f Hz keeps its level (%.0f)", R[k], f, amp);
        u32 m = run(R[k], 0, two);
        T_OK(m == n && !memcmp(out, two, n * 2), "%u Hz: any block sizes give the same samples (%u, %u)", R[k], m, n);
    }
    for (int i = 0; i < 32000; i++) in[i] = (short)(i & 32 ? 32767 : -32768);     /* full-scale square: clipped, never wrapped */
    u32 n = run(48000, 320, out), bad = 0;
    for (u32 i = 600; i + 96 * 2 < n; i++) if (abs(out[i] - out[i + 192]) > 2) bad++;
    T_OK(!bad, "full scale does not wrap (%u)", bad);
    for (int i = 0; i < 32000; i++) in[i] = (short)lrint(12000 * sin(2 * M_PI * 5500 * i / 16000));
    n = run(8000, 320, out); int top = 0; for (u32 i = 100; i < n; i++) if (abs(out[i]) > top) top = abs(out[i]);
    T_OK(top < 40, "8 kHz: what does not fit is filtered out (%d)", top);
    return t_done("test_micres");
}
