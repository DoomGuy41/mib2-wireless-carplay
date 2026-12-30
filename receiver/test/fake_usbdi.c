/* A pretend libusbdi with one iPhone and a pretend usblauncher that puts it into configuration 2, driven by files in $FAKE_DIR:
 * "phone" = it is plugged in. Every step goes to $FAKE_DIR/usb.log. A wrong call ends the program. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <pthread.h>
typedef struct { uint32_t vendor, device, dclass, subclass, protocol; } ident_t;
typedef struct { uint8_t path, devno; uint16_t generation; ident_t ident; uint32_t config, iface, alternate; } inst_t;
typedef struct { uint32_t n; void (*in)(void *, inst_t *), (*out)(void *, inst_t *), *event; } funcs_t;
typedef struct { const char *path; uint16_t vusb, vusbd; uint32_t flags; int argc; char **argv; uint32_t evtbufsz; ident_t *ident; funcs_t *funcs; uint16_t wait; uint8_t prio; } parm_t;
static funcs_t *F; static int conf, on, devno, open_, attached, urb[8]; static uint8_t *data; static pthread_t T; static volatile int stop;
static const char *path(const char *n) { static __thread char b[300]; snprintf(b, sizeof b, "%s/%s", getenv("FAKE_DIR"), n); return b; }
static void say(const char *s, int v) { FILE *f = fopen(path("usb.log"), "a"); if (f) { fprintf(f, "%s %d\n", s, v); fclose(f); } }
#define must(x) do { if (!(x)) { say("WRONG CALL line", __LINE__); _exit(99); } } while (0)
static void *life(void *a) { (void)a; int ms = 0; while (!stop) { usleep(10000); ms += 10; int now = !access(path("phone"), 0);
  inst_t i; memset(&i, 0, sizeof i); i.devno = (uint8_t)devno; i.ident.vendor = 0x5ac; i.ident.device = 0x12a8;
  if (now && !on) { on = 1; ms = 0; conf = 0; i.devno = (uint8_t)++devno; F->in(0, &i); i.iface = 1; F->in(0, &i); }
  if (!now && on) { on = 0; F->out(0, &i); }
  if (on && ms == 200) { conf = 2; say("launcher", 2); } } return 0; }
int usbd_connect(parm_t *p, void **c) { must(p->vusb == 0x110 && p->vusbd == 0x101 && !strcmp(p->path, "/dev/io-usb/otg") && p->ident->vendor == 0x5ac && !open_); F = p->funcs; open_ = 1; on = 0; stop = 0; *c = &open_; pthread_create(&T, 0, life, 0); say("connect", 0); return 0; }
int usbd_disconnect(void *c) { must(c == &open_ && open_ && !attached); stop = 1; pthread_join(T, 0); open_ = 0; say("disconnect", 0); return 0; }
int usbd_attach(void *c, inst_t *i, size_t n, void **d) { must(c == &open_ && !n && i->devno == devno && i->iface == 0xffffffffu); attached++; *d = &conf; return 0; }
int usbd_detach(void *d) { must(d == &conf && attached); attached--; return 0; }
int usbd_open_pipe(void *d, const void *e, void **p) { must(d == &conf && ((const uint8_t *)e)[1] == 1); *p = &attached; return 0; }
int usbd_close_pipe(void *p) { must(p == &attached); return 0; }
int usbd_select_config(void *d, uint8_t c) { must(d == &conf && c >= 1 && c <= 4); conf = c; say("config", c); return 0; }
void *usbd_alloc(size_t n) { return malloc(n); } int usbd_free(void *p) { free(p); return 0; }
void *usbd_alloc_urb(void *l) { must(!l); return urb; } void *usbd_free_urb(void *u) { must(u == urb); return 0; }
int usbd_setup_vendor(void *u, uint32_t fl, uint16_t rq, uint16_t ty, uint16_t v, uint16_t ix, void *b, uint32_t n) { must(u == urb && fl == 5 && rq == 8 && !ty && !v && !ix && n == 1); data = b; return 0; }
int usbd_io(void *u, void *p, void *f, void *a, uint32_t t) { must(u == urb && p == &attached && !f && !a && t); if (!on) return 19; data[0] = (uint8_t)conf; return 0; }
int usbd_urb_status(void *u, uint32_t *s, uint32_t *l) { must(u == urb); *s = 0x01000000u; *l = 1; return 0; }
