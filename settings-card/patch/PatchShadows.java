import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Adds the hooks to the unit's own six classes: PatchShadows <unit classes dir> <out dir>. Fails if a class is not as expected. */
public class PatchShadows implements Opcodes {
    static final String W = "de/vw/mib/asl/internal/carplay/wcarhmi/", M = "de/vw/mib/asl/internal/carplay/metalog/";
    static String in, out;

    static ClassNode load(String n) throws Exception { ClassNode c = new ClassNode(); new ClassReader(Files.readAllBytes(Paths.get(in, n + ".class"))).accept(c, 0); return c; }
    static MethodNode method(ClassNode c, String n, String d) { for (Object o : c.methods) { MethodNode m = (MethodNode) o; if (m.name.equals(n) && (d == null || m.desc.equals(d))) return m; } throw new RuntimeException(c.name + "." + n + " not found"); }
    static MethodInsnNode call(int op, String o, String n, String d) { return new MethodInsnNode(op, o, n, d, op == INVOKEINTERFACE); }
    static void save(ClassNode c) throws Exception {
        c.version = 47;
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(w);
        Path p = Paths.get(out, c.name + ".class"); Files.createDirectories(p.getParent()); Files.write(p, w.toByteArray());
        System.out.println("   patched " + c.name);
    }
    static int returns(MethodNode m, java.util.function.Supplier<InsnList> code) {
        int n = 0; for (AbstractInsnNode i : m.instructions.toArray()) if (i.getOpcode() == RETURN) { m.instructions.insertBefore(i, code.get()); n++; } return n; }
    static InsnList list(AbstractInsnNode... a) { InsnList l = new InsnList(); for (AbstractInsnNode i : a) l.add(i); return l; }
    static void need(boolean b, String s) { if (!b) throw new RuntimeException("unexpected code: " + s); }

    public static void main(String[] a) throws Exception {
        in = a[0]; out = a[1];

        // 1. PopupHandler: start everything at the end of the constructor; the safety message does not cover CarPlay
        ClassNode c = load("de/vw/mib/asl/internal/carplay/common/PopupHandler");
        final String target = "Lde/vw/mib/asl/internal/carplay/target/HsmTarget;", pop = c.name;
        MethodNode m = method(c, "<init>", null);
        need(m.desc.startsWith("(" + target), "PopupHandler constructor");
        final LabelNode s = new LabelNode(), e = new LabelNode(), h = new LabelNode(), done = new LabelNode();
        need(returns(m, () -> list(s, new VarInsnNode(ALOAD, 1), call(INVOKESTATIC, M + "CarPlayMetaLog", "attach", "(" + target + ")V"), e,
                new JumpInsnNode(GOTO, done), h, new InsnNode(POP), done)) == 1, "one return");
        m.tryCatchBlocks.add(new TryCatchBlockNode(s, e, h, "java/lang/Throwable"));
        m = method(c, "popupTimerElapsed", "()V");
        int n = 0;
        for (AbstractInsnNode i : m.instructions.toArray())
            if (i instanceof FieldInsnNode && i.getOpcode() == GETFIELD && ((FieldInsnNode) i).name.equals("lastReportedPopupState")) {
                LabelNode no = new LabelNode(), end = new LabelNode();
                m.instructions.insert(i, list(new JumpInsnNode(IFEQ, no), call(INVOKESTATIC, W + "SafetyNotice", "onlyPopup", "()Z"),
                        new JumpInsnNode(IFNE, no), new InsnNode(ICONST_1), new JumpInsnNode(GOTO, end), no, new InsnNode(ICONST_0), end)); n++;
            }
        need(n == 1, "popupTimerElapsed"); save(c);

        // 2. AccessImpl.getBoolean: the start message can be switched off
        c = load("de/vw/mib/asl/framework/internal/diagnosis/config/AccessImpl");
        m = method(c, "getBoolean", "(I)Z");
        LabelNode go = new LabelNode();
        m.instructions.insert(list(new VarInsnNode(ALOAD, 0), new VarInsnNode(ILOAD, 1), call(INVOKESTATIC, W + "SafetyNotice", "hidden", "(Ljava/lang/Object;I)Z"),
                new JumpInsnNode(IFEQ, go), new InsnNode(ICONST_0), new InsnNode(IRETURN), go)); save(c);

        // 3. DefaultCanvasController: touches of the CarPlay canvas
        c = load("de/vw/mib/widgets/controller/DefaultCanvasController");
        final String ev = "(Lde/vw/mib/event/TouchEvent;)Z";
        for (Object o : c.methods) need(!((MethodNode) o).name.equals("consumeTouchEvent"), "consumeTouchEvent exists");
        m = new MethodNode(ACC_PUBLIC, "consumeTouchEvent", ev, null, null); go = new LabelNode();
        m.instructions.add(list(new VarInsnNode(ALOAD, 0), call(INVOKEVIRTUAL, c.name, "getWidget", "()Lde/vw/mib/widgets/models/WidgetModel;"), new VarInsnNode(ALOAD, 1),
                call(INVOKESTATIC, W + "CanvasHook", "consume", "(Ljava/lang/Object;Lde/vw/mib/event/TouchEvent;)Z"), new JumpInsnNode(IFEQ, go), new InsnNode(ICONST_1), new InsnNode(IRETURN), go,
                new VarInsnNode(ALOAD, 0), new VarInsnNode(ALOAD, 1), call(INVOKESPECIAL, c.superName, "consumeTouchEvent", ev), new InsnNode(IRETURN)));
        c.methods.add(m); save(c);

        // 4. TelephoneBindingFactoryCarPlay: our cluster telephone functions during a wireless session
        c = load("de/vw/mib/bap/mqbab2/telephone/functions/carplay/TelephoneBindingFactoryCarPlay");
        String T = "de/vw/mib/bap/mqbab2/telephone/functions/carplay/WcarTelStages$";
        String[][] own = {{"FSGSetup", T + "Setup"}, {"FSGOperationState", T + "OperationState"}, {"MobileServiceSupport", T + "Support"}, {"DialNumber", T + "Dial"},
                {"HangupCall", T + "Hangup"}, {"AcceptCall", T + "Accept"}, {"MobileBatteryLevel", T + "Battery"}, {"MissedCallIndication", T + "Missed"},
                {"FavoriteList", T + "Favourites"}, {"CombinedNumbers", "de/vw/mib/bap/mqbab2/telephone/functions/CombinedNumbers"}};
        for (String[] x : own) {
            m = method(c, "createNew" + x[0] + "Stage", null); go = new LabelNode();
            m.instructions.insert(list(call(INVOKESTATIC, W + "WcarTel", "active", "()Z"), new JumpInsnNode(IFEQ, go), new TypeInsnNode(NEW, x[1]), new InsnNode(DUP),
                    call(INVOKESPECIAL, x[1], "<init>", "()V"), new InsnNode(ARETURN), go));
        }
        save(c);

        // 5. PreferredList: which radio list the cluster's arrow keys use
        c = load("de/vw/mib/bap/mqbab2/audiosd/functions/PreferredList");
        String st = "de/vw/mib/bap/mqbab2/generated/audiosd/serializer/PreferredList_Status", api = "de/vw/mib/bap/mqbab2/common/api/";
        m = method(c, "setPreferredMode", "(L" + st + ";)V"); final String cn = c.name;
        need(returns(m, () -> list(new VarInsnNode(ALOAD, 1),
                new VarInsnNode(ALOAD, 0), call(INVOKEVIRTUAL, cn, "getSoundService", "()L" + api + "sound/SoundService;"), call(INVOKEINTERFACE, api + "sound/SoundService", "getCurrentAudioComponent", "()I"),
                new VarInsnNode(ALOAD, 0), call(INVOKEVIRTUAL, cn, "getRadioService", "()L" + api + "radio/RadioService;"), call(INVOKEINTERFACE, api + "radio/RadioService", "getScopeOfArrowKeyMode", "()I"),
                call(INVOKESTATIC, W + "RadioKeys", "list", "(II)I"), new FieldInsnNode(PUTFIELD, st, "list", "I"))) == 1, "setPreferredMode"); save(c);

        // 6. CurrentStationInfo: title, artist, album instead of "Apple CarPlay"
        c = load("de/vw/mib/bap/mqbab2/audiosd/functions/CurrentStationInfo");
        final String cs = c.name, cst = "de/vw/mib/bap/mqbab2/generated/audiosd/serializer/CurrentStationInfo_Status", smi = api + "smartphoneintegration/SmartphoneIntegrationService";
        m = method(c, "setStationInfoForMirrorLink", "(L" + cst + ";)V");
        need(returns(m, () -> list(new VarInsnNode(ALOAD, 1), new VarInsnNode(ALOAD, 0), call(INVOKEVIRTUAL, cs, "getSmartphoneIntegrationService", "()L" + smi + ";"),
                call(INVOKEINTERFACE, smi, "getSmarphoneIntegrationActiveConnectionType", "()I"), call(INVOKESTATIC, M + "ClusterRows", "apply", "(L" + cst + ";I)V"))) == 1, "setStationInfoForMirrorLink"); save(c);
    }
}
