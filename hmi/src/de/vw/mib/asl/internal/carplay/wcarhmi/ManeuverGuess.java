package de.vw.mib.asl.internal.carplay.wcarhmi;

/**
 * The turn symbol for navigation apps that send a turn without its kind (type 0 or none): from the exit angle, else from
 * the spoken text (French and English), else from the marked lanes. null = nothing to go by: no symbol rather than a
 * wrong one. Pure, host-tested. Texts are never logged.
 */
final class ManeuverGuess {
    private static final String[] ORDINALS = {"premiere|first", "deuxieme|seconde|second", "troisieme|third", "quatrieme|fourth",
            "cinquieme|fifth", "sixieme|sixth"};
    static String how = "";                         // for the log: what the last symbol came from

    private ManeuverGuess() {
    }

    static int[] of(int junction, int angle, String text, String road, String lanes, boolean leftTraffic) {
        String t = words(text, road);
        boolean angled = angle >= -180 && angle <= 180;
        boolean round = junction == 1 || has(t, "rond point|giratoire|roundabout|rotary|traffic circle");
        if (round) {
            how = angled ? "roundabout, angle" : "roundabout, text";
            int exit = exitNumber(t);
            return exit == 0 && !angled ? new int[]{leftTraffic ? ManeuverMap.ROUNDABOUT_LHT : ManeuverMap.ROUNDABOUT_RHT, ManeuverMap.STRAIGHT}
                    : ManeuverMap.map(exit == 0 ? 6 : 27 + exit, leftTraffic, angle);
        }
        int[] r = fromText(t, leftTraffic);
        if (r != null) {
            how = "text";
            return r;
        }
        if (angled && angle != 0) {
            how = "angle";
            return turn(angle);
        }
        int a = laneAngle(lanes);
        if (a != ManeuverMap.NO_ANGLE) {
            how = "lanes";
            return a == 0 ? ManeuverMap.map(5, leftTraffic, a) : turn(a);
        }
        how = "nothing";
        return null;
    }

    private static int[] turn(int angle) {
        return angle > 157 || angle < -157 ? ManeuverMap.map(4, false, angle) : ManeuverMap.map(9, false, angle);
    }

    private static int[] fromText(String t, boolean leftTraffic) {
        if (has(t, "demi tour|u turn|uturn")) {
            return ManeuverMap.map(4, leftTraffic, ManeuverMap.NO_ANGLE);
        }
        // a bare road name ("Rue de la Rive Gauche") must not become a turn: an instruction has a verb
        if (!has(t, "tournez|tourner|virez|prenez|prendre|serrez|restez|gardez|tenez|dirigez|continuez|allez|suivez|sortez|quittez|empruntez|"
                + "turn|take|keep|stay|bear|exit|merge|continue|head|go|follow|leave|arrivee|arrive|arrivez|vous etes arrive|destination|legerement|slight|sharp")) {
            return null;
        }
        boolean right = has(t, "droite|right"), left = has(t, "gauche|left");
        int side = right == left ? 0 : right ? 1 : -1;
        if (has(t, "arrivee|arrive|arrivez|destination")) {
            return ManeuverMap.map(side > 0 ? 25 : side < 0 ? 24 : 12, leftTraffic, ManeuverMap.NO_ANGLE);
        }
        if (has(t, "sortie|exit|sortez|off ramp")) {
            return ManeuverMap.map(side > 0 ? 23 : side < 0 ? 22 : 8, leftTraffic, ManeuverMap.NO_ANGLE);
        }
        if (side != 0) {
            int type = has(t, "legerement|slight|slightly") ? (side > 0 ? 50 : 49)
                    : has(t, "serrez|restez|gardez|tenez|keep|stay|bear") ? (side > 0 ? 14 : 13)
                    : has(t, "sharp|brusquement|fortement") ? (side > 0 ? 48 : 47) : (side > 0 ? 2 : 1);
            return ManeuverMap.map(type, leftTraffic, ManeuverMap.NO_ANGLE);
        }
        if (right || left) {
            return null;                            // both sides named
        }
        return has(t, "tout droit|straight|continuez|continue|suivez|follow") ? ManeuverMap.map(5, leftTraffic, ManeuverMap.NO_ANGLE) : null;
    }

    /** "la 2e sortie", "2eme sortie", "the second exit"; 0 = not said */
    static int exitNumber(String t) {
        String[] w = split(t);
        for (int i = 0; i < w.length; i++) {
            boolean near = i + 1 < w.length && (w[i + 1].equals("sortie") || w[i + 1].equals("exit"));
            if (!near) {
                continue;
            }
            for (int k = 0; k < ORDINALS.length; k++) {
                if (("|" + ORDINALS[k] + "|").indexOf("|" + w[i] + "|") >= 0) {
                    return k + 1;
                }
            }
            int n = 0, p = 0;
            while (p < w[i].length() && w[i].charAt(p) >= '0' && w[i].charAt(p) <= '9' && p < 3) {
                n = n * 10 + w[i].charAt(p++) - '0';
            }
            String rest = w[i].substring(p);
            if (p > 0 && n >= 1 && n <= 19 && "|e|er|re|ere|eme|ieme|nd|nde|st|rd|th|".indexOf("|" + rest + "|") >= 0) {
                return n;
            }
        }
        return 0;
    }

    /** the one direction all marked lanes share, else NO_ANGLE */
    static int laneAngle(String lanes) {
        int found = ManeuverMap.NO_ANGLE;
        int from = 0;
        while (lanes != null && from < lanes.length()) {
            int to = lanes.indexOf(';', from);
            if (to < 0) {
                to = lanes.length();
            }
            try {
                String s = lanes.substring(from, to);
                int a = s.indexOf(','), b = s.indexOf(',', a + 1), c = s.indexOf(',', b + 1);
                int status = Integer.parseInt(s.substring(a + 1, b));
                int hl = Integer.parseInt(s.substring(b + 1, c));
                if (status >= 1 && hl >= -180 && hl <= 180) {
                    if (found != ManeuverMap.NO_ANGLE && found != hl) {
                        return ManeuverMap.NO_ANGLE;
                    }
                    found = hl;
                }
            } catch (RuntimeException e) {
                return ManeuverMap.NO_ANGLE;
            }
            from = to + 1;
        }
        return found;
    }

    /** lower case, no accents, single blanks around every word, without the road's own name */
    static String words(String text, String road) {
        String t = plain(text), r = plain(road);
        if (r.trim().length() > 0) {
            for (int i = t.indexOf(r); i >= 0; i = t.indexOf(r)) {
                t = t.substring(0, i) + " " + t.substring(i + r.length());
            }
        }
        return t;
    }

    private static String plain(String s) {
        StringBuffer b = new StringBuffer(" ");
        for (int i = 0; s != null && i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            int k = "\u00e0\u00e2\u00e4\u00e9\u00e8\u00ea\u00eb\u00ee\u00ef\u00f4\u00f6\u00f9\u00fb\u00fc\u00e7".indexOf(c);
            if (k >= 0) {
                c = "aaaeeeeiioouuuc".charAt(k);
            }
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                b.append(c);
            } else if (b.charAt(b.length() - 1) != ' ') {
                b.append(' ');
            }
        }
        if (b.charAt(b.length() - 1) != ' ') {
            b.append(' ');
        }
        return b.toString();
    }

    /** any of the "|" separated words or word groups stands in t */
    private static boolean has(String t, String any) {
        int from = 0;
        while (from <= any.length()) {
            int to = any.indexOf('|', from);
            if (to < 0) {
                to = any.length();
            }
            if (t.indexOf(" " + any.substring(from, to) + " ") >= 0) {
                return true;
            }
            from = to + 1;
        }
        return false;
    }

    private static String[] split(String t) {
        java.util.StringTokenizer k = new java.util.StringTokenizer(t);
        String[] w = new String[k.countTokens()];
        for (int i = 0; i < w.length; i++) {
            w[i] = k.nextToken();
        }
        return w;
    }
}
