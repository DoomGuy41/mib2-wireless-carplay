#!/usr/bin/env python3
"""Makes the Mib2WCP SD card from a firmware folder of your own unit.

  python3 mib2wcp.py                       asks for the firmware folder, does the rest
  python3 mib2wcp.py --firmware FOLDER     the same without the question

For developers:
  --lsd-jar JAR     interface classes that are converted already (instead of --firmware)
  --jdk FOLDER      a Java 8 JDK of your own       --asm JARS   asm and asm-tree 9.x
  --native build    parts for the unit from the build folders (each build.sh) instead of builder/prebuilt
  --tests           run the interface tests too     --jar-only   stop after ClusterText.jar
  --out FOLDER      where the result goes (default: builder/out)

What is downloaded (Java 8, jxe2jar, ASM: about 150 MB, once, into builder/cache) is compared with downloads.json.
Nothing of the firmware leaves the computer."""
import argparse, concurrent.futures, hashlib, json, os, platform, re, shutil, stat, subprocess, sys, tempfile, time, urllib.request, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import firmware

LSD_JXE = "09167f1d0ae5340e992821bf92a56bcc5d45965b1dc24af3e4cc9d096a07507a"
UNIT = ["de/vw/mib/asl/internal/carplay/common/PopupHandler",
        "de/vw/mib/asl/framework/internal/diagnosis/config/AccessImpl",
        "de/vw/mib/widgets/controller/DefaultCanvasController",
        "de/vw/mib/bap/mqbab2/telephone/functions/carplay/TelephoneBindingFactoryCarPlay",
        "de/vw/mib/bap/mqbab2/audiosd/functions/PreferredList",
        "de/vw/mib/bap/mqbab2/audiosd/functions/CurrentStationInfo"]
# file on the card: (made by the build.sh of this folder, name in prebuilt)
NATIVE = {"w2/wcard_v2": "receiver/bin/wcard_v2", "wcar_selftest": "receiver/bin/wcar_selftest", "w2/iap2btd": "iap2-engine/bin/iap2btd",
          "w2/pmlink": "pmlink/out/pmlink", "w2/libwirednav.so": "wired-cluster-nav/bin/libwirednav.so",
          "w2/PhoneCustomer/libbtiap.so": "btstack-inject/bin/libbtiap.so"}
SCRIPTS = {"w2/install.sh": "receiver/install.sh", "w2/uninstall.sh": "receiver/uninstall.sh",
           "w2/mm-ipod.sh": "wired-cluster-nav/mm-ipod.sh", "w2/PhoneCustomer/btstack": "btstack-inject/btstack_wrapper.sh",
           "LICENSE.txt": "LICENSE", "LICENSE-EXCEPTION.md": "LICENSE-EXCEPTION.md"}


class Stop(Exception):
    pass


def say(s):
    print(s, flush=True)


def step(s):
    say("\n== " + s)


def bar(i, n, what):
    if i == n or i % max(1, n // 100) == 0:
        end = "\n" if i == n else ""
        if sys.stdout.isatty():
            print("\r   %s %3d %%" % (what, 100 * i // n), end=end, flush=True)
        elif i == n:
            say("   %s 100 %%" % what)


def sha(b):
    return hashlib.sha256(b).hexdigest()


def read(p):
    with open(p, "rb") as f:
        return f.read()


def write(p, b, run=False):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    tmp = p + ".part"
    with open(tmp, "wb") as f:
        f.write(b)
    os.replace(tmp, p)
    if run:
        os.chmod(p, 0o755)


def text(p):
    """a text file of this repository as the unit needs it, whatever the download did to its line ends"""
    return read(p).replace(b"\r\n", b"\n")


def app_name():
    s = text(os.path.join(ROOT, "hmi/src/de/vw/mib/asl/internal/carplay/wcarhmi/AppName.java")).decode()
    return re.search(r'NAME = "(Mib2WCP V[0-9.]+)"', s).group(1)


# ---------------------------------------------------------------- downloads

class Downloads:
    def __init__(self, cache):
        self.cache = cache
        self.m = json.loads(read(os.path.join(HERE, "downloads.json")))
        self.base = "https://raw.githubusercontent.com/%s/%s/" % (self.m["repository"], self.m["commit"])

    def one(self, src, dst, size, want, run):
        if os.path.isfile(dst) and os.path.getsize(dst) == size and sha(read(dst)) == want:
            return
        for n in range(4):
            try:
                with urllib.request.urlopen(self.base + src, timeout=60) as r:
                    b = r.read()
                if sha(b) == want:
                    write(dst, b, run)
                    return
                why = "not the expected content"
            except OSError as e:
                why = str(e)
            time.sleep(1 + 2 * n)
        raise Stop("download of %s failed: %s\nCheck the internet connection and start again; what is there already is kept." % (src, why))

    def all(self, what, jobs):
        with concurrent.futures.ThreadPoolExecutor(12) as ex:
            fs = [ex.submit(self.one, *j) for j in jobs]
            try:
                for i, f in enumerate(concurrent.futures.as_completed(fs), 1):
                    f.result()
                    bar(i, len(fs), what)
            except BaseException:
                for f in fs:
                    f.cancel()
                raise

    def tools(self, kind):
        self.all(kind, [(p, os.path.join(self.cache, p), v[0], v[1], False) for p, v in self.m[kind].items()])
        return [os.path.join(self.cache, p) for p in self.m[kind]]

    def jdk(self):
        system, cpu = platform.system(), platform.machine().lower()
        key = {"Windows": "windows-x64", "Linux": "linux-x64", "Darwin": "macos-arm64"}.get(system)
        if key is None or (system == "Linux" and cpu not in ("x86_64", "amd64")) or (system == "Darwin" and cpu != "arm64"):
            raise Stop("no ready-made Java 8 for this computer (%s %s): install a Java 8 JDK and give its folder with --jdk" % (system, cpu))
        j = self.m["jdk"][key]
        home = os.path.join(self.cache, "jdk8-" + key)
        self.all("Java 8", [(j["root"] + p, os.path.join(home, p), v[0], v[1], len(v) > 2) for p, v in j["files"].items()])
        return home


def exe(jdk, name):
    p = os.path.join(jdk, "bin", name + (".exe" if os.name == "nt" else ""))
    if not os.path.isfile(p):
        raise Stop("no %s in %s: a Java 8 JDK is needed" % (name, jdk))
    return p


def run(cmd, **kw):
    env = dict(os.environ)
    for k in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(k, None)
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env, **kw)
    return r.returncode, r.stdout.decode("utf-8", "replace")


# ---------------------------------------------------------------- the interface part

def convert(folder, work, dl):
    """firmware folder -> jar of the unit's interface classes"""
    step("interface classes out of the firmware")
    jar = os.path.join(work, "lsd.jar")
    conv = dl.tools("converter")
    tool = [p for p in conv if p.endswith("jxe2jar.py")][0]
    b = firmware.interface(folder, lambda i, n: bar(i, n, "unpacking"))
    if sha(b) != LSD_JXE:
        raise Stop("the interface in this firmware is not the one of %s (MU1367)" % firmware.TRAIN)
    jxe = os.path.join(work, "lsd.jxe")
    write(jxe, b)
    say("   converting (2 to 5 minutes) ...")
    rc, out = run([sys.executable, tool, jxe, jar], cwd=os.path.dirname(tool))
    if rc or not os.path.isfile(jar):
        raise Stop("conversion failed:\n" + out[-2000:])
    os.remove(jxe)
    return jar


def javac(jdk, args, files, work):
    lst = os.path.join(work, "files.lst")
    with open(lst, "w", encoding="utf-8") as f:
        for p in files:
            f.write('"%s"\n' % p.replace("\\", "/"))
    return run([exe(jdk, "javac"), "-J-Xmx1g", "-nowarn", "-encoding", "UTF-8"] + args + ["@" + lst])


def java_files(*folders):
    r = []
    for x in folders:
        for d, _, fs in os.walk(os.path.join(ROOT, x)):
            r += [os.path.join(d, f) for f in fs if f.endswith(".java")]
    return sorted(r)


def interface_jar(lsd, jdk, asm, work, tests):
    java = exe(jdk, "java")
    cls, unit, tool = (os.path.join(work, x) for x in ("classes", "unit", "tool"))
    for d in (cls, unit, tool):
        shutil.rmtree(d, ignore_errors=True)
        os.makedirs(d)
    step("the unit's six classes, calls added")
    with zipfile.ZipFile(lsd) as z:
        for c in UNIT:
            try:
                write(os.path.join(unit, c + ".class"), z.read(c + ".class"))
            except KeyError:
                raise Stop("%s is missing in %s" % (c, lsd))
    rc, out = javac(jdk, ["-cp", asm, "-d", tool], java_files("settings-card/patch"), work)
    if rc:
        raise Stop(out)
    cp = tool + os.pathsep + asm
    popup = os.path.join(cls, UNIT[0] + ".class")
    for cmd in (["PatchShadows", unit, cls], ["Behind", popup, popup + ".new"]):
        rc, out = run([java, "-cp", cp] + cmd)
        if rc:
            raise Stop("a class is not as expected:\n" + out)
        say("   " + out.strip().replace("\n", "\n   "))
    os.replace(popup + ".new", popup)

    step("our classes")
    src = java_files("hmi/src", "settings-card/src")
    rc, out = javac(jdk, ["-source", "1.3", "-target", "1.3", "-bootclasspath", cls + os.pathsep + lsd, "-classpath",
                          os.path.join(work, "none"), "-d", cls], src, work)
    if rc:
        raise Stop(out)
    names = []
    for d, _, fs in os.walk(cls):
        for f in fs:
            p = os.path.join(d, f)
            b = read(p)
            if b[:4] != b"\xca\xfe\xba\xbe" or b[6] << 8 | b[7] > 47:
                raise Stop("newer than the unit's Java: " + f)
            names.append(os.path.relpath(p, cls).replace(os.sep, "/"))
    if len(names) < len(src):
        raise Stop("only %d classes from %d files" % (len(names), len(src)))
    say("   %d classes, none newer than the unit's Java" % len(names))
    if tests:
        run_tests(java, jdk, lsd, cls, work)
    jar = os.path.join(work, "ClusterText.jar")
    pack(jar, [(n, read(os.path.join(cls, n)), False) for n in sorted(names)])
    return jar


def run_tests(java, jdk, lsd, cls, work):
    step("tests")
    td = os.path.join(work, "test")
    shutil.rmtree(td, ignore_errors=True)
    os.makedirs(td)
    rc, out = javac(jdk, ["-cp", cls + os.pathsep + lsd, "-d", td], java_files("hmi/test", "settings-card/test"), work)
    if rc:
        raise Stop(out)
    base = os.path.join(ROOT, "hmi", "test")
    names = sorted(os.path.relpath(p, base)[:-5].replace(os.sep, ".") for p in java_files("hmi/test") if p.endswith("Test.java"))
    bad = []
    for t in ["de.vw.mib.asl.internal.carplay.metalog.RowsTest"] + names:
        short = t.split(".")[-1]
        rc, out = run([java, "-cp", os.pathsep.join((td, cls, lsd)), t, os.path.join(td, "tmp_" + short), lsd], cwd=os.path.join(ROOT, "hmi"), timeout=300)
        write(os.path.join(td, t + ".log"), out.encode())
        say("   %s %s" % ("FAIL " if rc else "ok   ", short))
        if rc:
            bad.append(short)
    if bad and os.environ.get("ALLOW_FAIL") != "1":
        raise Stop("tests failed: %s (logs in %s; ALLOW_FAIL=1 goes on)" % (", ".join(bad), td))


def pack(path, items):
    """a zip that depends on its content only"""
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for name, b, ex in items:
            i = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            i.compress_type = zipfile.ZIP_DEFLATED
            i.create_system = 3
            i.external_attr = (stat.S_IFREG | (0o755 if ex else 0o644)) << 16
            z.writestr(i, b)


# ---------------------------------------------------------------- the card

def card(jar, native, out, app):
    step("card")
    pre = os.path.join(HERE, "prebuilt")
    if native == "prebuilt":
        for line in text(os.path.join(pre, "SHA256SUMS")).decode().split("\n"):
            if line:
                want, name = line.split()
                if sha(read(os.path.join(pre, name))) != want:
                    raise Stop("builder/prebuilt/%s is damaged: download the repository again" % name)
    files = {}
    src = os.path.join(ROOT, "settings-card", "card", "mod")
    for d, _, fs in os.walk(src):
        for f in fs:
            p = os.path.join(d, f)
            files[os.path.relpath(p, src).replace(os.sep, "/")] = text(p).replace(b"@APP@", app.encode())
    ui = {n: text(os.path.join(ROOT, p)) for n, p in SCRIPTS.items()}
    for n, p in NATIVE.items():
        q = os.path.join(ROOT, p) if native == "build" else os.path.join(pre, os.path.basename(p))
        if not os.path.isfile(q):
            raise Stop("missing: " + q)
        ui[n] = read(q)
    ui["ClusterText.jar"] = read(jar)
    ui["jar_size.txt"] = b"%d\n" % len(ui["ClusterText.jar"])
    for n, b in ui.items():
        files["wcarui/" + n] = b
    w2 = {n[len("wcarui/w2/"):]: b for n, b in files.items() if n.startswith("wcarui/w2/")}
    if len(w2) != 10:
        raise Stop("the wireless part has %d files instead of 10" % len(w2))
    files["wcarui/files.txt"] = "".join("%s %d\n" % (n, len(w2[n])) for n in sorted(w2)).encode()      # what the installer copies
    if len({n.lower() for n in files}) != len(files):
        raise Stop("two names on the card differ only in case")
    # the two texts next to the folder, for reading on the computer (CRLF: older Notepad)
    top = {n: files["wcarui/" + n].replace(b"\n", b"\r\n") for n in ("README.txt", "CHANGELOG.txt")}
    shutil.rmtree(os.path.join(out, "mod"), ignore_errors=True)
    items = [(n, b, False) for n, b in top.items()]
    for n in sorted(files):
        ex = n.endswith(".sh") or n.startswith("wcarui/w2/") or n == "wcarui/wcar_selftest"
        items.append(("mod/" + n, files[n], ex))
    for n, b, ex in items:
        write(os.path.join(out, n), b, ex)
    z = os.path.join(out, app.replace(" ", "_") + ".zip")
    pack(z, items)
    return z


# ---------------------------------------------------------------- what the user sees

def ask_folder():
    say("Choose the firmware folder (the one with metainfo2.txt and MMX2) ...")
    try:
        import tkinter
        from tkinter import filedialog
        w = tkinter.Tk()
        w.withdraw()
        w.attributes("-topmost", True)
        d = filedialog.askdirectory(parent=w, mustexist=True, title="Firmware folder of %s" % firmware.TRAIN)
        w.destroy()
    except Exception:                                    # no window system: type it
        d = input("Folder: ").strip().strip('"').strip("'")
    if not d:
        raise Stop("no folder chosen")
    return d


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("--firmware"); a.add_argument("--lsd-jar"); a.add_argument("--jdk"); a.add_argument("--asm")
    a.add_argument("--native", choices=("prebuilt", "build"), default="prebuilt")
    a.add_argument("--tests", action="store_true"); a.add_argument("--jar-only", action="store_true")
    a.add_argument("--out", default=os.path.join(HERE, "out")); a.add_argument("--cache", default=os.path.join(HERE, "cache"))
    a = a.parse_args()
    if sys.version_info < (3, 8):
        raise Stop("Python 3.8 or newer is needed")
    app = app_name()
    say("%s - builder" % app)
    out = os.path.abspath(a.out)
    dl = Downloads(os.path.abspath(a.cache))
    if a.lsd_jar and not os.path.isfile(a.lsd_jar):
        raise Stop("no such file: " + a.lsd_jar)
    folder = None if a.lsd_jar else (a.firmware or ask_folder())
    if folder:
        say("   found: " + firmware.locate(folder)[0])          # a wrong folder is said before anything is downloaded
    step("tools")
    jdk = os.path.abspath(a.jdk) if a.jdk else dl.jdk()
    asm = a.asm or os.pathsep.join(dl.tools("asm"))
    rc, v = run([exe(jdk, "javac"), "-version"])
    if rc or "1.8" not in v:
        raise Stop("Java 8 is needed, this is: " + v.strip())
    os.makedirs(out, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="mib2wcp_") as tmp:
        work = os.path.join(out, "work") if a.tests or a.jar_only else tmp
        os.makedirs(work, exist_ok=True)
        lsd = os.path.abspath(a.lsd_jar) if a.lsd_jar else convert(folder, tmp, dl)
        jar = interface_jar(lsd, jdk, asm, work, a.tests)
        if a.jar_only:
            shutil.copyfile(jar, os.path.join(out, "ClusterText.jar"))
            say("\nDONE: " + os.path.join(out, "ClusterText.jar"))
            return
        z = card(jar, a.native, out, app)
    say("\nDONE: %s\nUnzip it, copy the folder \"mod\" to the root of the M.I.B. SD card, then follow README.txt." % z)
    say("Keep it for yourself: it holds six of the unit's own classes, so it must not be passed on.")


if __name__ == "__main__":
    try:
        main()
    except (Stop, firmware.NotFound) as e:
        say("\nSTOPPED: %s" % e)
        sys.exit(1)
    except KeyboardInterrupt:
        say("\nSTOPPED")
        sys.exit(1)
