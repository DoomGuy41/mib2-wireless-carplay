/* D-130: the microphone's 16 kHz to the rate of the stream the phone asked for. The stock capture thread takes every third
 * sample of the 48 kHz input (libairplay 193a4fd9, 0x445e8), so whatever the stream is, it delivers 16 kHz mono. Sent as
 * 24 kHz that voice was 1.5 times too fast, with a hole after every packet. Integer only; the state is the caller's. */
#ifndef WCAR_MICRES_H
#define WCAR_MICRES_H
#include "plat.h"
#define MICRES_IN    16000u
#define MICRES_TAPS  32
#define MICRES_BUF   1024
typedef struct {
    u32 step, pos;               /* sixths of an input sample: per output sample / from the start of in[] */
    const short (*tab)[MICRES_TAPS];
    u32 n;                       /* samples in in[] */
    short in[MICRES_BUF];
} micres;
int micres_open(micres *r, u32 rate);                        /* 0 = ok, -1 = a rate that is not 8/12/16/24/32/48 kHz */
u32 micres_room(const micres *r);                            /* how many samples micres_push takes now */
void micres_push(micres *r, const short *s, u32 n);
u32 micres_pull(micres *r, short *out, u32 cap);             /* the samples that can be made now, at most cap */
#endif
