/* micres.c - see micres.h */
#include "micres.h"
#include "micres_tab.h"

int micres_open(micres *r, u32 rate)
{
    if (rate != 8000 && rate != 12000 && rate != 16000 && rate != 24000 && rate != 32000 && rate != 48000) return -1;
    memset(r, 0, sizeof(*r));
    r->step = MICRES_IN * 6u / rate;
    r->tab = rate == 8000 ? DN8 : rate == 12000 ? DN12 : UP;
    r->n = rate == MICRES_IN ? 0 : MICRES_TAPS / 2 - 1;      /* silence before the first sample */
    return 0;
}

u32 micres_room(const micres *r) { return MICRES_BUF - r->n; }

void micres_push(micres *r, const short *s, u32 n)
{
    if (n > MICRES_BUF - r->n) n = MICRES_BUF - r->n;
    memcpy(r->in + r->n, s, n * 2);
    r->n += n;
}

u32 micres_pull(micres *r, short *out, u32 cap)
{
    u32 k = 0, used;
    if (r->step == 6) {                                       /* 16 kHz: as it is */
        k = used = r->n < cap ? r->n : cap;
        memcpy(out, r->in, k * 2);
    } else {
        if (!r->step) return 0;
        while (k < cap && r->pos / 6 + MICRES_TAPS <= r->n) {
            const short *s = r->in + r->pos / 6, *c = r->tab[r->pos % 6];
            int a = 1 << 14;
            for (int i = 0; i < MICRES_TAPS; i++) a += (int)s[i] * c[i];
            a >>= 15;
            out[k++] = (short)(a > 32767 ? 32767 : a < -32768 ? -32768 : a);
            r->pos += r->step;
        }
        used = r->pos / 6;
        if (used > r->n) used = r->n;
        r->pos -= used * 6;
    }
    if (used) { memmove(r->in, r->in + used, (r->n - used) * 2); r->n -= used; }
    return k;
}
