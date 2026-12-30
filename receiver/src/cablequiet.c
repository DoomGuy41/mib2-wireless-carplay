/* cablequiet - a phone on the cable only charges while wireless CarPlay goes first (D-131).
 *
 * The unit's usblauncher puts every plugged-in iPhone into its USB configuration 2 (iPod audio + HID) as soon as it sees it.
 * In a stock car CarPlay follows within a second; since D-129 it does not, the phone stayed in that mode, sent its sound to
 * the "Dock Connector" and the music stopped. While the HMI's hold file exists, this program puts such a phone into
 * configuration 1 (pictures only, no sound); when the file goes, the phone gets the configuration back that usblauncher gave
 * it, and the connection to the USB server is closed before CarPlay over the cable swaps the USB roles.
 *   cablequiet [-f hold file] [-l log] [-u /dev/io-usb/otg]
 * Structures and calls: read off the unit's libusbdi.so.2 (as in the DAB receiver's usb.c). */
#include "plat.h"
#ifndef USBDI
#define USBDI "libusbdi.so.2"
#endif
#define APPLE 0x05ac
#define QUIET 1
typedef struct { u32 vendor, device, dclass, subclass, protocol; } ident_t;
typedef struct { u8 path, devno; u16 generation; ident_t ident; u32 config, iface, alternate; } inst_t;
typedef struct { u32 n; void (*in)(void *, inst_t *), (*out)(void *, inst_t *), (*event)(void *, inst_t *, u16); } funcs_t;
typedef struct { const char *path; u16 vusb, vusbd; u32 flags; int argc; char **argv; u32 evtbufsz; ident_t *ident; funcs_t *funcs; u16 wait; u8 prio; } parm_t;
static struct {
    int (*connect)(parm_t *, void **), (*disconnect)(void *), (*attach)(void *, inst_t *, size_t, void **), (*detach)(void *),
        (*open_pipe)(void *, const void *, void **), (*close_pipe)(void *), (*select_config)(void *, u8), (*free_)(void *),
        (*setup_vendor)(void *, u32, u16, u16, u16, u16, void *, u32), (*io)(void *, void *, void *, void *, u32), (*urb_status)(void *, u32 *, u32 *);
    void *(*alloc)(size_t), *(*alloc_urb)(void *), *(*free_urb)(void *);
} U;
typedef struct { int seen; u8 path, devno; int gone; void *dev, *pipe; int was, fixes, errors; long at, next; } phone_t;
static phone_t P[4];                 /* seen/gone are set by the library's thread, the rest is the main thread's */
static int busy;
static void *conn;
static const char *hold = "/dev/shmem/wcar_cable.hold", *port = "/dev/io-usb/otg";

static void lock(void) { while (__atomic_exchange_n(&busy, 1, __ATOMIC_ACQUIRE)) usleep(500); }
static void unlock(void) { __atomic_store_n(&busy, 0, __ATOMIC_RELEASE); }
static int there(const char *p) { int fd = open(p, O_RDONLY); if (fd < 0) return 0; close(fd); return 1; }

static void plugged(void *c, inst_t *i)
{
    int k; (void)c;
    if (i->ident.vendor != APPLE) return;
    lock();
    for (k = 0; k < 4; k++) if (P[k].seen && !P[k].gone && P[k].path == i->path && P[k].devno == i->devno) break;   /* once per interface */
    if (k == 4) for (k = 0; k < 4; k++) if (!P[k].seen) {
        memset(&P[k], 0, sizeof P[k]); P[k].path = i->path; P[k].devno = i->devno; P[k].seen = 1; break;
    }
    unlock();
}
static void pulled(void *c, inst_t *i)
{
    int k; (void)c;
    lock();
    for (k = 0; k < 4; k++) if (P[k].seen && P[k].path == i->path && P[k].devno == i->devno) P[k].gone = 1;
    unlock();
}

static int load(void)
{
    void *l = dlopen(USBDI, RTLD_LAZY);
    if (!l) return -1;
#define GET(f, n) if (!(*(void **)&U.f = dlsym(l, "usbd_" n))) { wlog("no usbd_" n "\n"); return -1; }
    GET(connect, "connect") GET(disconnect, "disconnect") GET(attach, "attach") GET(detach, "detach") GET(open_pipe, "open_pipe")
    GET(close_pipe, "close_pipe") GET(select_config, "select_config") GET(free_, "free") GET(setup_vendor, "setup_vendor") GET(io, "io")
    GET(urb_status, "urb_status") GET(alloc, "alloc") GET(alloc_urb, "alloc_urb") GET(free_urb, "free_urb")
    return 0;
}

static int config_of(phone_t *p)     /* GET_CONFIGURATION; -1 = no answer */
{
    void *u = U.alloc_urb(0); u8 *b = U.alloc(4); u32 st = 0, len = 0; int r = -1;
    if (u && b && !U.setup_vendor(u, 1 | 4, 8, 0, 0, 0, b, 1) && !U.io(u, p->pipe, 0, 0, 500)) {
        U.urb_status(u, &st, &len);
        if (st >> 24 == 1 && len == 1) r = b[0];
    }
    if (u) U.free_urb(u);
    if (b) U.free_(b);
    return r;
}

static void let_go(phone_t *p, int back)
{
    if (p->dev && back && p->was && !p->gone) {
        int r = U.select_config(p->dev, (u8)p->was);
        wlog("+%ld phone %d: configuration %d given back (%d)\n", now_ms() / 1000, p->devno, p->was, r);
    }
    if (p->pipe) U.close_pipe(p->pipe);
    if (p->dev) U.detach(p->dev);
    p->dev = p->pipe = 0;
    lock(); p->seen = 0; unlock();
}

static void look(phone_t *p, long now)
{
    static const u8 ep0[18] = { 18, 1, 0, 2, 0, 0, 0, 64 };
    if (p->gone) { let_go(p, 0); return; }
    if (now < p->next && p->next - now < 2000) return;    /* the unit sets its clock while it runs */
    if (!p->dev) {
        inst_t i; memset(&i, 255, sizeof i); i.path = p->path; i.devno = p->devno;
        if (!p->at) p->at = now;
        p->next = now + 100;
        if (U.attach(conn, &i, 0, &p->dev)) { p->dev = 0; if (++p->errors == 1) wlog("+%ld phone %d: attach refused\n", now / 1000, p->devno); return; }
        if (U.open_pipe(p->dev, ep0, &p->pipe)) { p->pipe = 0; U.detach(p->dev); p->dev = 0; if (++p->errors == 1) wlog("+%ld phone %d: no control pipe\n", now / 1000, p->devno); return; }
        wlog("+%ld phone %d on the cable\n", now / 1000, p->devno);
    }
    p->next = now + (now - p->at < 8000 ? 40 : 1000);     /* usblauncher picks its configuration within the first seconds */
    int c = config_of(p);
    if (c < 0) { p->errors++; return; }
    if (c > QUIET && p->fixes < 20 && there(hold)) {
        int r = U.select_config(p->dev, QUIET);
        p->fixes++; p->was = c;
        wlog("+%ld phone %d: configuration %d after %ld ms -> %d, it only charges (%d)\n", now / 1000, p->devno, c, now_ms() - p->at, QUIET, r);
    }
}

int main(int argc, char **argv)
{
    static ident_t apple = { APPLE, ~0u, ~0u, ~0u, ~0u };
    static funcs_t f = { 3, plugged, pulled, 0 };
    const char *log = 0; long tried = -100000, idle = 0; int k, told = 0;
    for (k = 1; k + 1 < argc; k += 2) {
        if (!strcmp(argv[k], "-f")) hold = argv[k + 1];
        else if (!strcmp(argv[k], "-l")) log = argv[k + 1];
        else if (!strcmp(argv[k], "-u")) port = argv[k + 1];
    }
    if (log) { int fd = open(log, O_WRONLY | O_CREAT | O_APPEND, 0644); if (fd >= 0) g_log_fd = fd; }
    if (load()) { wlog("cablequiet: the USB library is missing\n"); return 1; }
    wlog("cablequiet: ready\n");
    for (;;) {
        long now = now_ms(); int any = 0;
        if (!there(hold)) {
            if (conn) {
                for (k = 0; k < 4; k++) if (P[k].seen) let_go(&P[k], 1);
                U.disconnect(conn); conn = 0;
                for (k = 0; k < 4; k++) P[k].seen = 0;
            }
        } else if (!conn) {
            if (now - tried >= 500 || now < tried) {
                parm_t p; memset(&p, 0, sizeof p);
                p.path = port; p.vusb = 0x110; p.vusbd = 0x101; p.ident = &apple; p.funcs = &f;
                tried = idle = now;
                if (U.connect(&p, &conn)) { conn = 0; if (!told) { told = 1; wlog("+%ld no USB server at %s yet\n", now / 1000, port); } }
            }
        } else {
            for (k = 0; k < 4; k++) if (P[k].seen) { any = 1; look(&P[k], now); }
            if (any) idle = now;
            else if (now - idle > 15000 || now < idle) { void *c = conn; conn = 0; U.disconnect(c); }   /* the USB server may be another one by now */
        }
        usleep(40000);
    }
}
