package blackbox.agent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Map;

/**
 * Makes a game repeatable: chance, the clock, one tick for each frame, no real mouse and keyboard. The same for the plain
 * game and for the modded one, where it sees the classes after the mixins. Only lines without branches are put in, so the
 * stack maps of newer classes stay true.
 */
final class Pace implements ClassFileTransformer {
    private enum What {
        /** Calls Drive at the beginning, or before it returns. */
        TICK, END, BEGUN, WORLD, ADVANCE,
        /** The body is thrown away. */
        NOTHING, YES
    }

    private static final String DRIVE = "blackbox/agent/Drive", DICE = "blackbox/agent/Dice", RANDOM = "java/util/Random";
    private static final String MOUSE = "org/lwjgl/input/Mouse", KEYBOARD = "org/lwjgl/input/Keyboard", DISPLAY = "org/lwjgl/opengl/Display";

    private final Names names;
    private final boolean loose;
    private final Map<String, Map<String, What>> wanted = new HashMap<>();
    private final String entity, tick;

    /**
     * @param byMod the mod records: a step belongs into the tick that it has begun
     * @param loose chance and the clock stay as they are: to see that a comparison finds something
     */
    Pace(Names n, boolean byMod, boolean loose) {
        names = n;
        this.loose = loose;
        entity = n.cls("Entity");
        Names.Member t = n.method("Minecraft", "tick");
        tick = t.owner + "." + t.name + t.desc;
        add(byMod ? What.END : What.TICK, t);
        if (byMod) add(What.BEGUN, new Names.Member("blackbox/mod/Blackbox", "beginTick", "(L" + n.cls("Minecraft") + ";)V"));
        add(What.WORLD, n.method("World", "tick"));
        if (!loose) add(What.ADVANCE, n.method("Timer", "advance"));
        add(What.NOTHING, n.method("Minecraft", "pauseGame")); // the window may not have focus
        add(What.NOTHING, new Names.Member(n.cls("ResourceDownloadThread"), "run", "()V")); // both go to the network
        add(What.NOTHING, new Names.Member(n.cls("net/minecraft/client/Minecraft$SessionCheckThread"), "run", "()V"));
        // the hands of whoever sits there stay out of the game, and the game does not catch their mouse
        add(What.NOTHING, new Names.Member(MOUSE, "poll", "()V"));
        add(What.NOTHING, new Names.Member(MOUSE, "setGrabbed", "(Z)V"));
        add(What.NOTHING, new Names.Member(MOUSE, "setCursorPosition", "(II)V"));
        add(What.NOTHING, new Names.Member(KEYBOARD, "poll", "()V"));
        add(What.YES, new Names.Member(DISPLAY, "isActive", "()Z"));
    }

    private void add(What what, Names.Member m) {
        wanted.computeIfAbsent(m.owner, k -> new HashMap<>()).put(m.name + m.desc, what);
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> old, ProtectionDomain domain, byte[] bytes) {
        if (name == null) return null;
        Map<String, What> here = wanted.get(name);
        if (here == null && !names.knows(name)) return null;
        try {
            int[] done = new int[2];
            ClassReader r = new ClassReader(bytes);
            ClassWriter w = new ClassWriter(r, 0);
            r.accept(new ClassVisitor(Opcodes.ASM9, w) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] errors) {
                    MethodVisitor to = super.visitMethod(access, method, desc, signature, errors);
                    What what = here == null ? null : here.get(method + desc);
                    if (what != null) done[0]++;
                    if (what == What.NOTHING || what == What.YES) return instead(to, what, desc, (access & Opcodes.ACC_STATIC) != 0);
                    return new Lines(to, name, method, desc, what, done);
                }
            }, 0);
            if (here != null && done[0] != here.size()) throw new IllegalStateException("of " + here.keySet() + " only " + done[0] + " found");
            return here == null && done[1] == 0 ? null : w.toByteArray();
        } catch (Throwable t) {
            Agent.say("FAILED pace in " + name + ": " + t);
            t.printStackTrace();
            Runtime.getRuntime().halt(3);
            return null;
        }
    }

    private static MethodVisitor instead(MethodVisitor to, What what, String desc, boolean isStatic) {
        to.visitCode();
        if (what == What.YES) {
            to.visitInsn(Opcodes.ICONST_1);
            to.visitInsn(Opcodes.IRETURN);
        } else to.visitInsn(Opcodes.RETURN);
        to.visitMaxs(1, org.objectweb.asm.Type.getArgumentsAndReturnSizes(desc) >> 2);
        to.visitEnd();
        return null; // nobody reads the old body
    }

    private final class Lines extends MethodVisitor {
        private final String owner, method, desc;
        private final What what;
        private final int[] done;
        private int made;

        Lines(MethodVisitor to, String owner, String method, String desc, What what, int[] done) {
            super(Opcodes.ASM9, to);
            this.owner = owner;
            this.method = method;
            this.desc = desc;
            this.what = what;
            this.done = done;
        }

        private void drive(String call) {
            super.visitVarInsn(Opcodes.ALOAD, 0);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, DRIVE, call, "(Ljava/lang/Object;)V", false);
        }

        @Override
        public void visitCode() {
            super.visitCode();
            if (what == What.TICK) drive("begin");
            if (what == What.WORLD) drive("world");
        }

        @Override
        public void visitInsn(int op) {
            if (op == Opcodes.RETURN && (what == What.TICK || what == What.END)) drive("end");
            if (op == Opcodes.RETURN && what == What.BEGUN) drive("begin");
            if (op == Opcodes.RETURN && what == What.ADVANCE) drive("advanced");
            super.visitInsn(op);
        }

        @Override
        public void visitTypeInsn(int op, String type) {
            if (op == Opcodes.NEW && type.equals(RANDOM)) made++;
            super.visitTypeInsn(op, type);
        }

        @Override
        public void visitMethodInsn(int op, String to, String name, String d, boolean isInterface) {
            if (loose) {
                super.visitMethodInsn(op, to, name, d, isInterface);
            } else if (op == Opcodes.INVOKESTATIC && to.equals("java/lang/Math") && name.equals("random")) {
                done[1]++;
                super.visitLdcInsn(names.place(owner, method, desc));
                super.visitMethodInsn(op, DICE, "next", "(Ljava/lang/String;)D", false);
            } else if (op == Opcodes.INVOKESTATIC && name.equals("currentTimeMillis") && (owner + "." + method + desc).equals(tick)) {
                super.visitMethodInsn(op, DICE, "clock", "()J", false);
            } else {
                super.visitMethodInsn(op, to, name, d, isInterface);
                if (op == Opcodes.INVOKESPECIAL && to.equals("blackbox/mod/WatchedRandom") && name.equals("<init>")) { // our mod puts it in the place of World.random
                    done[1]++;
                    super.visitLdcInsn("World.<init>");
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, DICE, "instead", "(Ljava/util/Random;Ljava/lang/String;)Ljava/util/Random;", false);
                    return;
                }
                if (op != Opcodes.INVOKESPECIAL || !to.equals(RANDOM) || !name.equals("<init>") || made == 0) return;
                made--;
                if (!d.equals("()V")) return; // it was given a seed
                done[1]++;
                if (owner.equals(entity) && method.equals("<init>")) {
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, DICE, "seed", "(Ljava/util/Random;Ljava/lang/Object;)Ljava/util/Random;", false);
                } else {
                    super.visitLdcInsn(names.place(owner, method, desc));
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, DICE, "seed", "(Ljava/util/Random;Ljava/lang/String;)Ljava/util/Random;", false);
                }
            }
        }

        @Override
        public void visitMaxs(int stack, int locals) {
            super.visitMaxs(stack + 3, locals);
        }
    }
}
