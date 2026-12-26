import de.vw.mib.asl.internal.carplay.metalog.*;
import de.vw.mib.bap.mqbab2.generated.audiosd.serializer.CurrentStationInfo_Status;
public class RowsTest {
    static int bad;
    static String run(int conn) throws Exception {
        CurrentStationInfo_Status s = new CurrentStationInfo_Status();
        s.primaryInformation.setContent("Apple CarPlay"); s.pi_Type = 72;
        ClusterRows.apply(s, conn);
        return s.primaryInformation + "|" + s.secondaryInformation + "|" + s.tertiaryInformation + "|" + s.pi_Type + "," + s.si_Type + "," + s.ti_Type;
    }
    static void is(String what, String got, String want) { boolean ok = got.equals(want); if (!ok) bad++; System.out.println((ok ? "ok   " : "FAIL ") + what + ": " + got); }
    /** the marker file that switches the cluster text on is a fixed path on the unit */
    static void switchOn() throws Exception {
        java.lang.reflect.Field f = ClusterTextSwitch.class.getDeclaredField("on"); f.setAccessible(true); f.setBoolean(null, true);
        f = ClusterTextSwitch.class.getDeclaredField("lastCheck"); f.setAccessible(true); f.setLong(null, System.currentTimeMillis());
    }
    public static void main(String[] a) throws Exception {
        switchOn();
        String stock = run(3);
        is("nothing playing", run(2), stock);
        CarPlayMetaLog.setWireless("Midnight City", "M83", "Hurry Up");
        String all = run(2); System.out.println("     wireless: " + all);
        if (all.indexOf("Midnight City") < 0 || all.indexOf("M83") < 0 || all.indexOf("Hurry Up") >= 0 || !all.endsWith("72,73,0")) bad++;
        is("no connection type set (0)", run(0), all);
        is("Android Auto keeps its text", run(3), stock);
        is("MirrorLink keeps its text", run(1), stock);
        CarPlayMetaLog.setWireless("", "M83", ""); is("no title", run(2), stock);
        CarPlayMetaLog.clearWireless(); is("cleared", run(2), stock);
        System.out.println(bad == 0 ? "ROWS ALL PASS" : bad + " FAILED"); System.exit(bad);
    }
}
