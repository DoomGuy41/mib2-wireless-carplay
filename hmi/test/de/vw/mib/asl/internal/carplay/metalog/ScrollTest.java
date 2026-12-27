package de.vw.mib.asl.internal.carplay.metalog;

/** WS3: unit test for the cluster marquee window (CarPlayMetaLog.marquee), pure string math. */
public class ScrollTest {
    static int fails;
    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String strip(String s) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) != ' ') b.append(s.charAt(i));
        return b.toString();
    }

    public static void main(String[] a) {
        // fits -> returned whole at every offset
        check(CarPlayMetaLog.marquee("Short", 15, 0).equals("Short"), "fits: whole at off 0");
        check(CarPlayMetaLog.marquee("Short", 15, 7).equals("Short"), "fits: whole at any off");
        check(CarPlayMetaLog.marquee("", 15, 3).equals(""), "empty stays empty");
        check(CarPlayMetaLog.marquee(null, 15, 3).equals(""), "null -> empty");
        check(CarPlayMetaLog.marquee("illicit illicit illi", 15, 9).equals("illicit illicit illi"), "20 narrow letters fit: whole");
        check(!CarPlayMetaLog.fits("WWWWWWWWWWWWWWW", 15), "15 wide letters do not fit");

        // D-125: pages. Each fits one line, stands still, and together they are the text with its words whole
        String[] rows = {"A Very Long Song Title That Scrolls", "WWW MMM iiiiiiiiiiii llllllll WWWWWWWWWWWW", "Mmmmmmmmmmmmmmmmmmmmmmmm iiiiiiiiiiiiiiiiii",
                "  Two  spaces and a trailing one ", "Bohemian Rhapsody - Remastered 2011", "\u6771\u4eac\u6771\u4eac\u6771\u4eac\u6771\u4eac\u6771\u4eac\u6771\u4eac"};
        for (int w = 1; w < 25; w++) {
            boolean fit = true, still = true, all = true, ends = true;
            for (int r = 0; r < rows.length; r++) {
                if (CarPlayMetaLog.fits(rows[r], w)) {
                    continue;
                }
                String seen = "", first = CarPlayMetaLog.marquee(rows[r], w, 0);
                String want = strip(rows[r]);
                for (int off = 0; off < 7 * 60 && !seen.equals(want); off += 7) {
                    String x = CarPlayMetaLog.marquee(rows[r], w, off);
                    fit &= CarPlayMetaLog.fits(x, w) || x.length() == 1;
                    ends &= x.length() > 0 && x.trim().equals(x);
                    for (int k = 1; k < 7; k++) {
                        still &= CarPlayMetaLog.marquee(rows[r], w, off + k).equals(x);
                    }
                    seen += strip(x);
                }
                all &= seen.equals(want);
            }
            check(fit && still && all && ends, "width " + w + ": pages fit one line, stand still, and hold the whole text");
        }
        String s = "Bohemian Rhapsody - Remastered 2011";
        check(CarPlayMetaLog.marquee(s, 12, 0).equals("Bohemian") && CarPlayMetaLog.marquee(s, 12, 7).equals("Rhapsody -"), "cut between words");
        check(CarPlayMetaLog.marquee(s, 12, 7 * 4).equals(CarPlayMetaLog.marquee(s, 12, 0)), "starts again after the last page");
        check(CarPlayMetaLog.marquee("                              ", 5, 3).equals(""), "blanks only");

        // two lines for the title: what fits stands still, a longer one changes page and nothing is lost
        String two = "Right Here Right Now", many = "Bohemian Rhapsody - Remastered 2011 (Live at Wembley Stadium)", got = "", last = "";
        boolean calm = true, fits2 = true;
        for (int off = 0; off < 200; off++) {
            calm &= CarPlayMetaLog.rows(two, 13, 2, off).equals(two);
        }
        check(calm, "title of two lines never moves");
        for (int off = 0; off < 14 * 3; off++) {
            String x = CarPlayMetaLog.rows(many, 13, 2, off);
            fits2 &= CarPlayMetaLog.rows(x, 13, 2, 0).equals(x);
            if (!x.equals(last)) {
                got += strip(x);
                last = x;
            }
        }
        check(fits2 && got.startsWith(strip(many)), "long title: pages of two lines, whole text");
        check(CarPlayMetaLog.rows(null, 13, 2, 3).equals("") && CarPlayMetaLog.rows("", 13, 2, 3).equals(""), "no title");

        // D-086: CarPlayMetaLog.startCanvasInput's reflective call must be allowed from this package (metalog). Trial 37:
        // CanvasInput was package-private, invoke threw IllegalAccessException and AudioFocus never got the CarPlay
        // target. Same call shape; a non-HsmTarget argument hands nothing over and starts no observer.
        String why = "invoked";
        try {
            Class.forName("de.vw.mib.asl.internal.carplay.wcarhmi.CanvasInput")
                 .getMethod("maybeStart", new Class[]{Object.class}).invoke(null, new Object[]{"not a target"});
        } catch (Throwable e) {
            why = e.toString();
        }
        check("invoked".equals(why), "D-086: metalog may invoke wcarhmi.CanvasInput.maybeStart reflectively (" + why + ")");
        System.out.println((fails == 0 ? "ALL PASS" : fails + " FAILED") + " (pages)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
