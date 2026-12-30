package de.vw.mib.asl.internal.carplay.wcarhmi;

import org.dsi.ifc.smartphoneintegration.Device;

/** D-129 host test: when the plugged-in iPhone is held, and what App-Connect's list loses. */
public class WirelessFirstTest {
    static int fails;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        long t = 1000000L;
        WirelessFirstPolicy p = new WirelessFirstPolicy();
        check(!p.want(t), "before the first poll: stock");
        p.step(true, true, 0, t);
        check(p.want(t + 59000L), "phone remembered: held during the first minute");
        check(!p.want(t + 60000L), "then the cable may start");
        p.step(true, true, 0, t + 100000L);
        p.plugged(t + 100000L);
        check(p.want(t + 119000L) && !p.want(t + 120000L), "plugged in without a session: 20 s for wireless");
        p.step(true, true, StatusV2.BT_LINK, t + 110000L);
        check(p.want(t + 169000L), "phone on its way: held on");
        check(!p.want(t + 170000L), "an attempt that never becomes a session ends after a minute");
        p.step(true, true, StatusV2.CONNECTED, t + 120000L);
        check(p.want(t + 9000000L), "session up: held as long as it runs");
        p.step(true, true, 1, t + 10000000L);
        check(p.want(t + 10059000L) && !p.want(t + 10060000L), "session lost: a minute to come back, then the cable");

        p = new WirelessFirstPolicy();
        p.step(true, false, 0, t);
        p.plugged(t);
        check(!p.want(t), "no wireless phone remembered: cable at once");
        p.step(true, false, StatusV2.CONNECTED, t);
        check(p.want(t), "but never during a session");
        p.step(true, false, 1, t + 200000L);
        check(p.want(t + 259000L) && !p.want(t + 260000L), "after a session it has a minute to come back, remembered phone or not");
        p.step(false, true, StatusV2.CONNECTED, t);
        check(!p.want(t), "switched off: stock");

        Device phone = new Device(3, "Phone", 1, "x", 4), fresh = new Device(4, "New", 1, "y", 2), android = new Device(5, "A", 1, "z", 8);
        Device[] left = WirelessFirst.strip(new Device[]{phone, android, fresh});
        check(left.length == 1 && left[0] == android, "iPhones leave the list, an Android phone stays");
        check(WirelessFirst.apples(new Device[]{phone, android, fresh}) == 2 && WirelessFirst.apples(null) == 0, "count");
        check(WirelessFirst.strip(new Device[0]).length == 0, "empty list");

        // D-131: the music goes on when plugging in paused it
        PlugResume r = new PlugResume();
        r.step("play", false, t);
        r.plugged(t + 500L);
        check(!r.step("pause", false, t + 1500L), "paused by the plug: first let the phone settle");
        check(r.step("pause", false, t + 3500L), "then play on");
        check(!r.step("pause", false, t + 4500L), "once only");
        r.step("play", false, t + 10000L);
        r.plugged(t + 10500L);
        r.step("play", false, t + 14000L);
        check(!r.step("pause", false, t + 23000L), "a pause later is the user's");
        r.step("pause", false, t + 30000L);
        r.plugged(t + 31000L);
        check(!r.step("pause", false, t + 34000L), "it was paused before: stays paused");
        r.step("play", false, t + 40000L);
        r.plugged(t + 40500L);
        r.step("pause", true, t + 42000L);
        check(!r.step("pause", false, t + 44000L), "a call or Siri paused it: not ours");
        r = new PlugResume();
        r.plugged(t);
        check(!r.step("-", false, t + 3000L) && !r.step("pause", false, t + 4000L), "play state unknown before: nothing");
        if (fails > 0) {
            System.out.println("FAILED " + fails);
            System.exit(1);
        }
        System.out.println("ALL PASS");
    }
}
