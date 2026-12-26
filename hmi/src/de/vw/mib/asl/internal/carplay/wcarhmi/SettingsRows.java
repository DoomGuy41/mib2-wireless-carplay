package de.vw.mib.asl.internal.carplay.wcarhmi;

import de.vw.mib.asl.internal.carplay.common.PopupBehind;
import de.vw.mib.datapool.LocalListItemControl;
import de.vw.mib.desktop.DesktopInformationReceiver;
import de.vw.mib.desktop.internal.common.ServiceManager;
import de.vw.mib.hmi.internal.ServiceManagerCommon;
import de.vw.mib.view.internal.CloneData;
import de.vw.mib.widgets.Button;
import de.vw.mib.widgets.ListItem;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.WidgetList;
import de.vw.mib.widgets.controller.WidgetController;
import de.vw.mib.widgets.event.OutEventListener;
import de.vw.mib.widgets.list.ListItemTransfer;
import de.vw.mib.widgets.models.ListItemModel;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Own tick boxes on App-Connect > Settings (view Ssm_5458): wireless CarPlay on/off with its state, start by itself,
 * CarPlay visible behind pop-ups, and what the phone is told about the screen (a tap goes to the next choice).
 *
 * The page's "Activate data transfer for Volkswagen apps" row is a tick-box row in a list whose rows are clones of one master, one per item of
 * its LocalListItemControl. While the page is open this class gives that master a control with 1 + ROWS items: item 0 stays
 * the stock row (hidden when the page had it hidden), items 1.. are ours. The list's data transfer is wrapped, so every
 * clone gets the text, tick and tap of the item it shows. The stock tap event is taken off our items only. Nothing of
 * the page is stored or replaced; a problem leaves the page stock. All widget work runs on the HMI thread.
 */
final class SettingsRows implements DesktopInformationReceiver {
    static final String PAGE_CLASS = ".Ssm_5458";
    static final String MASTER = "containerWidgetListExternalAppsCloneMaster";
    static final int LIST = 11;                      // cd0.widgets[11] = the page's WidgetList
    static final int STOCK_VISIBLE = 3;              // getInternBoolean(3) = the page shows its own row
    static final int STOCK_TAP = 1234002910;
    static final String TAP = "buttonReleased";
    static final int ROWS = 8, WIRELESS = 0, AUTO = 1, POPUPS = 2, BAR = 3, FPS = 4, RES = 5, SIZE = 6, LOOK = 7;
    static final int CHOICES = BAR;                  // rows from here on: a value instead of a tick box
    /** read by wcard_v2 (-z): key=value, one per line; a missing key = the first value here */
    static String DISPLAY_FILE = "/mnt/ota/wcar_display";
    private static final String[] KEYS = {"bar", "fps", "res", "size", "look"};
    private static final int[][] VALUES = {{1, 2, 3, 0}, {30, 60}, {0, 1, 2}, {0, 1, 2}, {0, 1, 2}};
    private static final String[][] EN = {{"left", "right", "bottom", "automatic"}, {"30 per second", "60 per second"},
            {"normal", "lower (less Wi-Fi)", "higher"}, {"normal", "large", "small"}, {"with the car's lights", "light", "dark"}};
    private static final String[][] FR = {{"\u00e0 gauche", "\u00e0 droite", "en bas", "automatique"}, {"30 par seconde", "60 par seconde"},
            {"normale", "r\u00e9duite (moins de Wi-Fi)", "\u00e9lev\u00e9e"}, {"normale", "grande", "petite"},
            {"selon les phares", "clair", "sombre"}};
    private static final String[] TITLE_EN = {"CarPlay bar", "Images", "Resolution", "Icon size", "Look"};
    private static final String[] TITLE_FR = {"Barre CarPlay", "Images", "R\u00e9solution", "Taille des ic\u00f4nes", "Apparence"};
    private static final int[] chosen = new int[5];  // index into VALUES
    static String AUTO_FILE = "/mnt/ota/wcar_auto", POPUP_FILE = "/mnt/ota/wcar_popstock";
    static String REQ = "/dev/shmem/wcar_ui.req", STATE = "/dev/shmem/wcar_ui.txt";
    static final long PENDING_MS = 20000L;           // a tap shows its new state until the starter reports, at most this long

    private static SettingsRows me;
    private static volatile boolean enabled, pageOpen;
    private static volatile int look;                // the desktop's note comes just before the page is current: look a few more times
    static volatile int stage;
    private static String lastNote = "", pending;
    private static long pendingAt;
    private final LocalListItemControl control = new LocalListItemControl(1 + ROWS);
    private final List taps = new ArrayList();
    private CloneData master;
    private boolean stockEnabled, stockShown;
    private boolean french;

    private SettingsRows() {
    }

    /** Poller, once a second */
    static void tick(boolean on) {
        enabled = on;
        if (me == null) {
            if (!on || ServiceManager.bundleContext == null || ServiceManagerCommon.hmiThreadInvoker == null) {
                return;
            }
            PopupBehind.stock = exists(POPUP_FILE);
            choices(WcarHmiBridge.readSmall(DISPLAY_FILE));
            me = new SettingsRows();
            ServiceManager.bundleContext.registerService("de.vw.mib.desktop.DesktopInformationReceiver", me, null);
            note("settings rows: ready (auto " + exists(AUTO_FILE) + ", pop-ups stock " + PopupBehind.stock + ")");
        }
        if (on && (pageOpen || look > 0)) {
            look--;
            me.later();
        }
    }

    /** the desktop tells which pages are open: look once, tick() repeats while it is ours */
    public void receiveViewNameList(List names) {
        if (enabled) {
            look = 5;
            this.later();
        }
    }

    private void later() {
        ServiceManagerCommon.hmiThreadInvoker.invoke(new Runnable() {
            public void run() {
                SettingsRows.this.apply();
            }
        });
    }

    private static Field field(Class c, String name) throws NoSuchFieldException {
        for (;;) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
                if (c == null) {
                    throw e;
                }
            }
        }
    }

    private void apply() {
        try {
            Object page = ServiceManager.desktopManager.getCurrentViewHandler();
            boolean ours = page != null && page.getClass().getName().endsWith(PAGE_CLASS);
            pageOpen = ours;
            if (!ours) {
                return;
            }
            CloneData m = (CloneData) field(page.getClass(), MASTER).get(page);
            CloneData root = (CloneData) field(page.getClass(), "cd0").get(page);
            if (m == null || root == null) {
                return;
            }
            ListItem item = (ListItem) m.widgets[0];
            if (item.getListItemControl() != this.control || m != this.master) {
                this.attach(m, item, (WidgetList) root.widgets[LIST]);
            }
            // the page's own condition for its row (it hides the whole master, ours included, when it is false)
            Object own = page.getClass().getMethod("getInternBoolean", new Class[]{Integer.TYPE, CloneData.class})
                    .invoke(page, new Object[]{new Integer(STOCK_VISIBLE), m});
            boolean stockRow = !Boolean.FALSE.equals(own);
            if (stockRow != this.stockShown) {
                this.stockShown = stockRow;
                item.set_existenceFlags(flags(stockRow));
            }
            if (!item.is_visible()) {
                item.set_visible(true);
            }
            for (CloneData c = m; c != null; c = c.next) {
                this.bind(c, ((ListItem) c.widgets[0]).get_dynamicIndex());
            }
        } catch (Throwable t) {
            note("settings rows: " + t);
        }
    }

    private void attach(CloneData m, ListItem item, WidgetList list) {
        this.master = m;
        this.taps.clear();
        this.stockEnabled = item.is_enabled();
        String s = ServiceManagerCommon.i18nDatapool.getString(5470);       // "Available devices"
        this.french = s != null && s.indexOf("ppareil") >= 0;
        final ListItemTransfer stock = list.getListItemTransfer() instanceof Transfer
                ? ((Transfer) list.getListItemTransfer()).stock : list.getListItemTransfer();
        list.setListItemTransfer(new Transfer(stock));
        item.setListItemControl(this.control);
        this.stockShown = true;
        item.set_existenceFlags(flags(true));
        item.set_visible(true);
        note("settings rows: shown");
    }

    private static boolean[] flags(boolean stockRow) {
        boolean[] f = new boolean[1 + ROWS];
        for (int i = 0; i < f.length; i++) {
            f[i] = i > 0 || stockRow;
        }
        return f;
    }

    private final class Transfer implements ListItemTransfer {
        final ListItemTransfer stock;

        Transfer(ListItemTransfer stock) {
            this.stock = stock;
        }

        public boolean transferData(ListItemModel item, int a, int index) {
            boolean ok = this.stock == null || this.stock.transferData(item, a, index);
            try {
                Object c = item.getCloneData();
                if (c instanceof CloneData && ((CloneData) c).master == SettingsRows.this.master) {
                    SettingsRows.this.bind((CloneData) c, index);
                    return true;
                }
            } catch (Throwable t) {
                note("settings rows: " + t);
            }
            return ok;
        }
    }

    static final int[] TICK = {5};                   // the row's parts that draw the tick box

    private static void showTick(CloneData c, boolean show) {
        for (int i = 0; i < TICK.length; i++) {
            if (TICK[i] < c.widgets.length && c.widgets[TICK[i]].is_visible() != show) {
                c.widgets[TICK[i]].set_visible(show);
            }
        }
    }

    /** HMI thread: this clone shows item index now */
    private void bind(CloneData c, int index) {
        ListItem item = (ListItem) c.widgets[0];
        Button box = (Button) c.widgets[1];
        WidgetController k = item.getController();
        if (index < 1 || index > ROWS) {
            if (index == 0) {
                if (item.is_enabled() != this.stockEnabled) {
                    item.set_enabled(this.stockEnabled);
                    box.set_enabled(this.stockEnabled);
                }
                showTick(c, true);
                k.setOutEventMapping(TAP, STOCK_TAP);
            }
            return;
        }
        int row = index - 1;
        TextArea text = (TextArea) c.widgets[3];
        String s = this.text(row);
        if (!s.equals(text.get_text())) {
            text.set_text(s);
        }
        if (!item.is_enabled()) {
            item.set_enabled(true);
        }
        if (!box.is_enabled()) {
            box.set_enabled(true);
        }
        boolean choice = row >= CHOICES;
        showTick(c, !choice);
        boolean tick = !choice && ticked(row);
        if (box.is_activated() != tick) {
            box.set_activated(tick);
        }
        k.setOutEventMapping(TAP, -1);
        for (int i = 0; i < this.taps.size(); i++) {
            if (((Tap) this.taps.get(i)).clone == c) {
                return;
            }
        }
        Tap t = new Tap(c);
        this.taps.add(t);
        k.addOutEventListener(t);
    }

    // ------------------------------------------------------------------ state

    static boolean exists(String f) {
        try {
            return new File(f).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean set(String file, boolean there) {
        try {
            if (there) {
                new FileOutputStream(file).close();
            } else {
                new File(file).delete();
            }
        } catch (Throwable t) {
            WcarHmiBridge.log("settings rows: choice not stored: " + t);
        }
        return exists(file);
    }

    /** the starter's word: off, starting, on, stopping, error..., none (no starter on this unit) */
    static String state(String text) {
        String s = text == null ? "" : text.trim();
        int nl = s.indexOf('\n');
        if (nl >= 0) {
            s = s.substring(0, nl).trim();
        }
        return s.length() == 0 ? "none" : s;
    }

    private static String now() {
        String s = state(WcarHmiBridge.readSmall(STATE));
        if (pending != null) {
            long age = System.currentTimeMillis() - pendingAt;
            if (age < 0L || age > PENDING_MS || s.equals(pending) || (pending.equals("starting") && s.equals("on"))
                    || (pending.equals("stopping") && s.equals("off"))) {
                pending = null;
            } else {
                return pending;
            }
        }
        return s;
    }

    static boolean ticked(int row) {
        switch (row) {
            case WIRELESS: {
                String s = now();
                return s.equals("on") || s.equals("starting");
            }
            case AUTO:
                return exists(AUTO_FILE);
            default:
                return !PopupBehind.stock;
        }
    }

    private String text(int row) {
        switch (row) {
            case WIRELESS:
                return wireless(now(), stage, BtDsi.firstState(), BtDsi.firstTry(), this.french);
            case BAR: case FPS: case RES: case SIZE: case LOOK:
                return choiceText(row - CHOICES, chosen[row - CHOICES], this.french);
            case AUTO:
                return this.french ? "D\u00e9marrer CarPlay sans fil automatiquement" : "Start wireless CarPlay automatically";
            default:
                return this.french ? "CarPlay visible derri\u00e8re les messages" : "Keep CarPlay visible behind pop-ups";
        }
    }

    static String choiceText(int k, int v, boolean fr) {
        return (fr ? TITLE_FR[k] + "\u00a0: " + FR[k][v] : TITLE_EN[k] + ": " + EN[k][v]);
    }

    /** the stored choices; anything unknown = the first value */
    static void choices(String text) {
        for (int k = 0; k < KEYS.length; k++) {
            chosen[k] = 0;
            String t = "\n" + (text == null ? "" : text) + "\n";
            for (int v = 0; v < VALUES[k].length; v++) {
                if (t.indexOf("\n" + KEYS[k] + "=" + VALUES[k][v] + "\n") >= 0) {
                    chosen[k] = v;
                }
            }
        }
    }

    static String choicesFile() {
        StringBuffer b = new StringBuffer();
        for (int k = 0; k < KEYS.length; k++) {
            b.append(KEYS[k]).append('=').append(VALUES[k][chosen[k]]).append('\n');
        }
        return b.toString();
    }

    /** the next value of choice row k, stored */
    static boolean next(int k) {
        int was = chosen[k];
        chosen[k] = (was + 1) % VALUES[k].length;
        if (AslFeedbackSink.writeAtomically(DISPLAY_FILE, choicesFile())) {
            return true;
        }
        chosen[k] = was;
        return false;
    }

    /** first = -1 not known, 0 no phone on Bluetooth, 1 phone connected; tries = how often it was asked (pure) */
    static String wireless(String s, int stage, int first, int tries, boolean fr) {
        String a = fr ? "CarPlay sans fil" : "Wireless CarPlay";
        String b;
        if (s.equals("off")) {
            return a;
        } else if (s.equals("starting")) {
            b = fr ? "d\u00e9marrage" : "starting";
        } else if (s.equals("stopping")) {
            b = fr ? "arr\u00eat" : "stopping";
        } else if (s.equals("on")) {
            if (stage >= StatusV2.CONNECTED) {
                b = fr ? "connect\u00e9" : "connected";
            } else if (stage >= StatusV2.JOINED) {
                b = fr ? "ouverture de CarPlay" : "opening CarPlay";
            } else if (stage >= StatusV2.WIFI_SENT) {
                b = fr ? "l'iPhone rejoint le Wi-Fi" : "iPhone joining Wi-Fi";
            } else if (stage >= StatusV2.BT_LINK) {
                b = fr ? "l'iPhone a r\u00e9pondu" : "iPhone answered";
            } else if (first == 0) {
                b = fr ? "connectez l'iPhone en Bluetooth" : "connect the iPhone by Bluetooth";
            } else if (first == 1 && tries >= BtDsi.FIRST_TRIES) {
                b = fr ? "pas de r\u00e9ponse de l'iPhone" : "no answer from the iPhone";
            } else if (first == 1 && tries > 0) {
                b = (fr ? "demande \u00e0 l'iPhone " : "asking the iPhone ") + tries + "/" + BtDsi.FIRST_TRIES;
            } else {
                b = fr ? "attente de l'iPhone" : "waiting for the iPhone";
            }
        } else if (s.equals("error hotspot")) {
            b = fr ? "activez le point d'acc\u00e8s Wi-Fi de la voiture" : "switch on the car's Wi-Fi hotspot";
        } else if (s.startsWith("error")) {
            b = (fr ? "\u00e9chec " : "failed ") + s.substring(5).trim();
        } else {
            b = fr ? "non install\u00e9" : "not installed";
        }
        return a + ": " + b;
    }

    private void tapped(CloneData c) {
        int row = ((ListItem) c.widgets[0]).get_dynamicIndex() - 1;
        if (!pageOpen || row < 0 || row >= ROWS) {
            return;
        }
        if (row == WIRELESS) {
            String s = now();
            if (s.equals("none") || s.equals("stopping")) {
                return;
            }
            boolean start = !(s.equals("on") || s.equals("starting"));
            if (AslFeedbackSink.writeAtomically(REQ, start ? "start\n" : "stop\n")) {
                pending = start ? "starting" : "stopping";
                pendingAt = System.currentTimeMillis();
            }
            WcarHmiBridge.log("settings rows: wireless CarPlay " + (start ? "start" : "stop") + " asked");
        } else if (row == AUTO) {
            WcarHmiBridge.log("settings rows: automatic start " + set(AUTO_FILE, !exists(AUTO_FILE)));
        } else if (row >= CHOICES) {
            WcarHmiBridge.log("settings rows: " + KEYS[row - CHOICES] + (next(row - CHOICES) ? "=" + VALUES[row - CHOICES][chosen[row - CHOICES]] : " not stored"));
        } else {
            PopupBehind.stock = set(POPUP_FILE, !PopupBehind.stock);
            WcarHmiBridge.log("settings rows: CarPlay behind pop-ups " + !PopupBehind.stock);
        }
        this.later();
    }

    private final class Tap implements OutEventListener {
        final CloneData clone;

        Tap(CloneData clone) {
            this.clone = clone;
        }

        private void event(String e) {
            if (TAP.equals(e)) {
                SettingsRows.this.tapped(this.clone);
            }
        }

        public void outHMIEventFired(String event) {
            this.event(event);
        }

        public void outListItemEventFired(String event, int a, int b, int c, int d, String s, long l) {
            this.event(event);
        }

        public void outIntegerEventFired(String event, int v) {
            this.event(event);
        }

        public void outBooleanEventFired(String event, boolean v) {
        }

        public void outStringEventFired(String event, String v) {
        }

        public void outPointEventFired(String event, int a, int b, int c, int d) {
        }

        public void outSpellerEventFired(String event, String s, int a, int b, int c) {
        }
    }

    private static void note(String s) {
        if (!s.equals(lastNote)) {
            lastNote = s;
            WcarHmiBridge.log(s);
        }
    }
}
