"""Finds the unit's interface classes in a firmware folder. Python only, nothing to install.

mifs-stage2.img is an 'LZOZ' container: magic, block size, compressed sizes up to a 0, then LZO1Z blocks from 0x800, each on a
512-byte border. Unpacked it is a QNX image file system; the interface is the file eso/hmi/lsd/lsd.jxe in it."""
import os, stat, struct

TRAIN = "MHI2_ER_VWG13_K4525"
STAGE2_SIZE = 48234496


class NotFound(Exception):
    pass


def lzo1z(src, limit):
    """one LZO1Z block (format as in the LZO library's lzo1z_decompress)"""
    out = bytearray()
    ip, last = 0, 0
    M2_MAX = 0x700

    def copy(dist, n):
        p = len(out) - dist
        if dist <= 0 or p < 0:
            raise ValueError("bad distance")
        if dist >= n:
            out.extend(out[p:p + n])
        else:
            part = bytes(out[p:])
            out.extend((part * (n // dist + 1))[:n])

    t = src[0]
    if t > 17:
        ip, n = 1 + t - 17, t - 17
        out += src[1:ip]
        state = "next" if n < 4 else "first"
    else:
        state = "run"
    while True:
        if len(out) > limit:
            raise ValueError("block too long")
        if state == "run":
            t = src[ip]; ip += 1
            if t < 16:
                if t == 0:
                    while src[ip] == 0:
                        t += 255; ip += 1
                    t += 15 + src[ip]; ip += 1
                out += src[ip:ip + t + 3]; ip += t + 3
                state = "first"
        if state == "first":
            t = src[ip]; ip += 1
            if t < 16:
                last = 1 + M2_MAX + (t << 6) + (src[ip] >> 2); ip += 1
                copy(last, 3)
                t = -1
        elif state == "next":
            t = src[ip]; ip += 1
        if t >= 64:
            off = t & 0x1f
            if off < 0x1c:
                last = 1 + (off << 6) + (src[ip] >> 2); ip += 1
            copy(last, (t >> 5) + 1)
        elif t >= 32:
            t &= 31
            if t == 0:
                while src[ip] == 0:
                    t += 255; ip += 1
                t += 31 + src[ip]; ip += 1
            last = 1 + (src[ip] << 6) + (src[ip + 1] >> 2); ip += 2
            copy(last, t + 2)
        elif t >= 16:
            far = (t & 8) << 11
            t &= 7
            if t == 0:
                while src[ip] == 0:
                    t += 255; ip += 1
                t += 7 + src[ip]; ip += 1
            far += (src[ip] << 6) + (src[ip + 1] >> 2); ip += 2
            if far == 0:
                return bytes(out)
            last = far + 0x4000
            copy(last, t + 2)
        elif t >= 0:
            last = 1 + (t << 6) + (src[ip] >> 2); ip += 1
            copy(last, 2)
        n = src[ip - 1] & 3
        if n:
            out += src[ip:ip + n]; ip += n
            state = "next"
        else:
            state = "run"


class Image:
    """reads any part of the unpacked image; only the blocks that are needed are unpacked"""

    def __init__(self, path):
        with open(path, "rb") as f:
            self.d = f.read()
        if self.d[:4] != b"LZOZ":
            raise NotFound("%s is not an LZOZ image" % path)
        self.bs = struct.unpack_from("<I", self.d, 4)[0]
        self.at, o, p = [], 8, 0x800
        while True:
            n = struct.unpack_from("<I", self.d, o)[0]; o += 4
            if n == 0:
                break
            self.at.append((p, n)); p = (p + n + 511) & ~511
        self.done = {}

    def block(self, i):
        if i not in self.done:
            p, n = self.at[i]
            self.done[i] = lzo1z(self.d[p:p + n], self.bs)
        return self.done[i]

    def read(self, off, n, progress=None):
        parts, end = [], off + n
        first, lastb = off // self.bs, (end - 1) // self.bs
        for i in range(first, lastb + 1):
            b = self.block(i)
            parts.append(b[max(0, off - i * self.bs):end - i * self.bs])
            if progress:
                progress(i - first + 1, lastb - first + 1)
        r = b"".join(parts)
        if len(r) != n:
            raise ValueError("image is shorter than its index says")
        return r

    def find(self, name):
        if self.read(0, 7) != b"imagefs":
            raise NotFound("no file system inside the image")
        _, dirsize, dirat = struct.unpack("<III", self.read(8, 12))
        d, o = self.read(0, dirsize), dirat
        while o + 32 < len(d):
            size = struct.unpack_from("<H", d, o)[0]
            if size == 0:
                break
            mode = struct.unpack_from("<I", d, o + 8)[0]
            if stat.S_ISREG(mode) and d[o + 32:o + size].split(b"\0")[0].decode("latin-1").endswith(name):
                return struct.unpack_from("<II", d, o + 24)
            o += size
        raise NotFound(name + " is not in the image")


def locate(folder):
    """the stage-2 image for this unit, wherever the firmware lies below the chosen folder"""
    found, trains = [], set()
    for d, dirs, files in os.walk(folder):
        dirs[:] = [x for x in dirs if not x.startswith(".")]
        low = {f.lower(): f for f in files}
        if "mifs-stage2.img" in low:
            found.append(os.path.join(d, low["mifs-stage2.img"]))
        if "metainfo2.txt" in low:
            with open(os.path.join(d, low["metainfo2.txt"]), encoding="latin-1") as f:
                for line in f:
                    if line.lower().startswith("release") and "MHI2_" in line:
                        trains.add(line.split('"')[1])
    if not found:
        raise NotFound("no mifs-stage2.img below " + folder + " - choose the folder that holds metainfo2.txt and MMX2")
    if trains and not any(t.startswith(TRAIN) for t in trains):
        raise NotFound("this firmware is %s; the app is only for %s" % (", ".join(sorted(trains)), TRAIN))
    found.sort(key=lambda p: (os.path.getsize(p) != STAGE2_SIZE, p))
    return found


def interface(folder, progress=None):
    """-> bytes of lsd.jxe"""
    why = None
    for p in locate(folder):
        try:
            img = Image(p)
            off, n = img.find("lsd.jxe")
            return img.read(off, n, progress)
        except (NotFound, ValueError, IndexError) as e:
            why = "%s: %s" % (p, e)
    raise NotFound(why)
