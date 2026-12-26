import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Behind IN.class OUT.class : first properties.isPopupOpen() of PopupHandler.checkPopupState() -> PopupBehind.covers(isPopupOpen(), target) */
public class Behind implements Opcodes {
    public static void main(String[] a) throws Exception {
        ClassNode c = new ClassNode(); new ClassReader(Files.readAllBytes(Paths.get(a[0]))).accept(c, 0);
        String T = null; int n = 0;
        for (Object o : c.fields) if (((FieldNode) o).name.equals("target")) T = ((FieldNode) o).desc;
        for (Object o : c.methods) { MethodNode m = (MethodNode) o; if (!m.name.equals("checkPopupState")) continue;
            for (AbstractInsnNode i : m.instructions.toArray()) if (i instanceof MethodInsnNode && ((MethodInsnNode) i).name.equals("isPopupOpen")) {
                AbstractInsnNode j = i.getNext(); while (j.getOpcode() < 0) j = j.getNext();
                if (j.getOpcode() != IFNE && j.getOpcode() != IFEQ) throw new IllegalStateException("not the deciding call");
                InsnList l = new InsnList(); l.add(new VarInsnNode(ALOAD, 0)); l.add(new FieldInsnNode(GETFIELD, c.name, "target", T));
                l.add(new MethodInsnNode(INVOKESTATIC, "de/vw/mib/asl/internal/carplay/common/PopupBehind", "covers", "(ZLde/vw/mib/asl/framework/internal/framework/AbstractASLTarget;)Z", false));
                m.instructions.insert(i, l); n++; break; } }
        if (n != 1 || T == null) throw new IllegalStateException("hooks: " + n);
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(w); Files.createDirectories(Paths.get(a[1]).getParent()); Files.write(Paths.get(a[1]), w.toByteArray());
    }
}
