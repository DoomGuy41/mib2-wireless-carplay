package de.vw.mib.asl.internal.carplay.wcarhmi;

import de.vw.mib.asl.internal.smartphoneintegration.common.DeviceASLExtended;
import de.vw.mib.asl.internal.smartphoneintegration.common.SmartPhoneIntegrationGlobalProperyAccessor;
import de.vw.mib.asl.internal.smartphoneintegration.target.DSIHandler;
import de.vw.mib.asl.internal.smartphoneintegration.target.HsmTarget;
import java.lang.reflect.Field;
import org.dsi.ifc.smartphoneintegration.Device;

/**
 * D-129: wireless CarPlay keeps its place when the phone is plugged in to charge.
 *
 * Stock: the USB side reports the iPhone (updateDiscoveredDevices), App-Connect finds it in its list of known phones and
 * calls connectDevice; only then dio_manager starts, the USB roles are swapped and mm-ipod takes the authentication
 * chip (FACT-VEHICLE trial 15: list 28.648 s, connect 28.656 s, role swap after it). So the phone is kept out of the
 * list App-Connect gets: no connect, no popup, no role swap - it only charges - and everything of ours that stands
 * down for a cable phone (StockGate, the list row) keeps running, because App-Connect sees no phone.
 *
 * How: HsmTarget hands every list to its private static DSIHandler; this subclass takes that place. When the wireless
 * side has had its chance (WirelessFirstPolicy) the real list is handed on and stock connects as if just plugged in.
 * A cable session that already runs is never touched. Android phones pass unchanged.
 *
 * D-131: the unit has put the phone into its USB audio mode by then (sound to the "Dock Connector", music paused). While
 * HOLD exists, cablequiet takes it out of that mode; the file goes before the phone is handed to App-Connect.
 * All methods run on the App-Connect thread except the policy's step and quiet(). Marker wcarhmi.nowfirst = as stock.
 */
final class WirelessFirst extends DSIHandler {
    static final int APPLE = 2 | 4 | 16;                 // SmartPhoneIntegrationHelper.isAppleDevice
    static final WirelessFirstPolicy POLICY = new WirelessFirstPolicy();
    /** poller: the feature is switched on */
    static volatile boolean enabled;
    static String HOLD = "/dev/shmem/wcar_cable.hold";
    static final PlugResume RESUME = new PlugResume();
    private static int flagged = -1;                     // the HOLD file: -1 unknown, 0 absent, 1 there
    private static WirelessFirst instance;
    private static volatile boolean broken;

    private final AslHmiSink.Log log;
    private Device[] real;                               // what the USB side reported last
    private Device[] given;                              // what App-Connect was given last
    private volatile boolean hold;
    private boolean busy;

    WirelessFirst(HsmTarget t, AslHmiSink.Log log) {
        super(t);
        this.log = log;
    }

    /** App-Connect thread, every second: take the handler's place once, then follow the policy. Never throws. */
    static void sync(Object smiTarget, AslHmiSink.Log log) {
        if (broken) {
            return;
        }
        try {
            if (instance == null) {
                if (!enabled) {
                    return;
                }
                HsmTarget t = (HsmTarget) smiTarget;
                Field f = HsmTarget.class.getDeclaredField("dsihandler");
                f.setAccessible(true);
                Object cur = f.get(null);
                if (cur == null) {
                    return;
                }
                if (cur.getClass() != DSIHandler.class) {
                    throw new IllegalStateException("unexpected handler " + cur.getClass().getName());
                }
                WirelessFirst w = new WirelessFirst(t, log);
                w.given = w.real = listed();
                f.set(null, w);
                instance = w;
                log.log("cable: wireless comes first (" + (w.real == null ? 0 : w.real.length) + " device(s) listed already)");
            }
            instance.follow(System.currentTimeMillis());
        } catch (Throwable t) {
            broken = true;
            quiet();
            log.log("cable: wireless-first off for this run (" + t + ")");
        }
    }

    /** the HOLD file follows the decision: written by the poller, taken away at once by whoever ends the hold */
    static synchronized void quiet() {
        WirelessFirst w = instance;
        int want = w != null && w.hold && enabled && !broken ? 1 : 0;
        if (want == flagged) {
            return;
        }
        if (want == 0) {
            WcarHmiBridge.deleteQuietly(HOLD);
            flagged = 0;
        } else if (WcarHmiBridge.writeSmall(HOLD, "1\n")) {
            flagged = 1;
        }
    }

    private static Device[] listed() throws Exception {
        SmartPhoneIntegrationGlobalProperyAccessor smi = StockGate.smi();
        DeviceASLExtended[] d = smi == null ? null : smi.getDsiDevicelistASLExtended();
        if (d == null || d.length == 0) {
            return null;
        }
        Device[] out = new Device[d.length];
        for (int i = 0; i < d.length; i++) {
            out[i] = d[i].getDsiDevice();
        }
        return out;
    }

    /** the list without iPhones */
    static Device[] strip(Device[] in) {
        int n = 0;
        for (int i = 0; i < in.length; i++) {
            if (!apple(in[i])) {
                n++;
            }
        }
        Device[] out = new Device[n];
        n = 0;
        for (int i = 0; i < in.length; i++) {
            if (!apple(in[i])) {
                out[n++] = in[i];
            }
        }
        return out;
    }

    private static boolean apple(Device d) {
        return d != null && (d.getConnectionMethod() & APPLE) != 0;
    }

    static int apples(Device[] d) {
        return d == null ? 0 : d.length - strip(d).length;
    }

    private static boolean same(Device[] a, Device[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (a[i].getDeviceID() != b[i].getDeviceID() || a[i].getConnectionMethod() != b[i].getConnectionMethod()) {
                return false;
            }
        }
        return true;
    }

    /** App-Connect has a cable connection running, starting, or a question about one on the screen */
    private static boolean cableBusy() throws Exception {
        SmartPhoneIntegrationGlobalProperyAccessor smi = StockGate.smi();
        return smi == null || smi.getCurrentConnectionState() != 0 || smi.isCarPlayConnectionConfirmPopupActive();
    }

    /** decide; true = the decision changed */
    private boolean decide(long now) throws Exception {
        boolean want = POLICY.want(now);
        boolean next = want && (this.hold || !cableBusy());
        if (next == this.hold) {
            return false;
        }
        this.hold = next;
        if (!next) {
            quiet();                                     // the USB side is stock again before App-Connect connects
        }
        return true;
    }

    private void follow(long now) throws Exception {
        if (this.decide(now) && apples(this.real) > 0) {
            this.log.log(this.hold ? "cable: iPhone on the cable, wireless goes first - it only charges"
                    : "cable: no wireless session - the iPhone on the cable is handed to App-Connect");
            this.hand();
        }
    }

    private void hand() {
        Device[] out = this.hold ? strip(this.real) : this.real;
        if (this.hold && same(out, this.given)) {
            return;                                      // nothing new for App-Connect
        }
        this.given = out;
        this.busy = true;
        try {
            super.handleDsiApiUpdateDiscoveredDevices(out);
        } finally {
            this.busy = false;
        }
    }

    public void handleDsiApiUpdateDiscoveredDevices(Device[] list) {
        if (list == null || broken) {
            super.handleDsiApiUpdateDiscoveredDevices(list);
            return;
        }
        try {
            long now = System.currentTimeMillis();
            boolean plug = apples(list) > apples(this.real);
            this.real = list;
            if (plug) {
                POLICY.plugged(now);
            }
            this.decide(now);
            if (plug) {
                if (this.hold && POLICY.session()) {
                    RESUME.plugged(now);
                }
                this.log.log("cable: iPhone plugged in - " + (this.hold ? "wireless " + (POLICY.session() ? "is on" : "goes first")
                        + ", it only charges" : "left to App-Connect"));
            }
        } catch (Throwable t) {
            broken = true;
            this.hold = false;
            quiet();
            this.log.log("cable: wireless-first off for this run (" + t + ")");
        }
        this.hand();
    }

    /** stock also calls this directly after a USB reset, with a list that has no new device */
    public void updateHmiDeviceList(Device[] list) {
        if (!this.busy && list != null) {
            this.real = list;
            if (this.hold) {
                list = strip(list);
            }
            this.given = list;
        }
        super.updateHmiDeviceList(list);
    }
}
