package blackbox.agent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the agent looks into the game. A method that is watched is renamed, and a new one under its name calls {@link Spy}
 * before and after it, also when it throws.
 */
final class Hooks implements ClassFileTransformer {
    static final String INNER = "blackbox$";

    enum At {
        TICK, CLOSED, FRAME, DAMAGE, HEAL, MOVE, BLOCK, DECORATE,
        /** While this runs, damage has this reason; the game itself passes none. */
        FALL, LAVA, FIRE, BURNING, BREATH, CACTUS, VOID, LIGHTNING, EXPLOSION, ARROW, FIREBALL, SNOWBALL, EGG, HOOK
    }

    private final Names names;
    private final Map<String, Map<String, At>> wanted = new HashMap<>();
    private int count;

    Hooks(Names n) {
        names = n;
        add(At.TICK, n.method("Minecraft", "tick"));
        add(At.CLOSED, n.method("GlAllocationUtils", "clear")); // in Minecraft.stop, once the world is saved
        add(At.FRAME, n.method("GameRenderer", "onFrameUpdate", "float"));
        for (String type : new String[]{"LivingEntity", "PlayerEntity", "MonsterEntity", "PigZombieEntity", "SheepEntity", "WolfEntity"}) {
            add(At.DAMAGE, n.method(type, "damage", "Entity", "int"));
        }
        add(At.HEAL, n.method("LivingEntity", "heal", "int"));
        add(At.MOVE, n.method("Entity", "move", "double", "double", "double"));
        add(At.BLOCK, n.method("Chunk", "setBlock", "int", "int", "int", "int", "int"));
        add(At.BLOCK, n.method("Chunk", "setBlock", "int", "int", "int", "int"));
        add(At.BLOCK, n.method("Chunk", "setBlockMeta", "int", "int", "int", "int"));
        add(At.DECORATE, n.method("ChunkCache", "decorate", "ChunkSource", "int", "int"));
        add(At.FALL, n.method("LivingEntity", "onLanding", "float"));
        add(At.LAVA, n.method("Entity", "setOnFire"));
        add(At.FIRE, n.method("Entity", "damage", "int"));
        add(At.BURNING, n.method("Entity", "baseTick"));
        add(At.BREATH, n.method("LivingEntity", "baseTick"));
        add(At.VOID, n.method("LivingEntity", "tickInVoid"));
        add(At.CACTUS, n.method("CactusBlock", "onEntityCollision", "World", "int", "int", "int", "Entity"));
        add(At.LIGHTNING, n.method("Entity", "onStruckByLightning", "LightningEntity"));
        add(At.EXPLOSION, n.method("Explosion", "explode"));
        Names.Member tick = n.method("Entity", "tick"); // by its own name the table has several
        String[] flying = {"ArrowEntity", "FireballEntity", "SnowballEntity", "EggEntity", "FishingBobberEntity"};
        At[] by = {At.ARROW, At.FIREBALL, At.SNOWBALL, At.EGG, At.HOOK};
        for (int i = 0; i < by.length; i++) add(by[i], new Names.Member(n.cls(flying[i]), tick.name, tick.desc));
    }

    private void add(At at, Names.Member m) {
        if (wanted.computeIfAbsent(m.owner, k -> new HashMap<>()).put(m.name + m.desc, at) != null) throw new IllegalStateException("two hooks in " + m);
        count++;
    }

    int count() {
        return count;
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> old, ProtectionDomain domain, byte[] bytes) {
        if (name == null || !names.knows(name)) return null;
        Map<String, At> here = wanted.getOrDefault(name, Collections.emptyMap());
        try {
            List<String> done = new ArrayList<>();
            ClassReader r = new ClassReader(bytes);
            ClassWriter w = new ClassWriter(r, ClassWriter.COMPUTE_MAXS); // the game is older than stack maps
            r.accept(new ClassVisitor(Opcodes.ASM9, w) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] errors) {
                    At at = here.get(method + desc);
                    int number = names.number(name, method, desc);
                    if (at == null) return numbered(super.visitMethod(access, method, desc, signature, errors), number);
                    done.add(method + desc);
                    boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
                    wrap(super.visitMethod(access, method, desc, signature, errors), access, name, method, desc, at);
                    int inner = Opcodes.ACC_PRIVATE | (isStatic ? Opcodes.ACC_STATIC : 0);
                    return numbered(super.visitMethod(inner, INNER + method, desc, signature, errors), number);
                }
            }, ClassReader.SKIP_DEBUG);
            if (done.size() != here.size()) throw new IllegalStateException("of " + here.keySet() + " only found " + done);
            return w.toByteArray();
        } catch (Throwable t) {
            Agent.say("FAILED hooks in " + name + ": " + t);
            t.printStackTrace();
            Runtime.getRuntime().halt(3);
            return null;
        }
    }

    /**
     * The game calls dozens of methods "a" and has no line numbers, so a stack would not say which one it was. Here each
     * method gets one line number, its own: {@link Names#readable(StackTraceElement)}.
     */
    private static MethodVisitor numbered(MethodVisitor to, int number) {
        return new MethodVisitor(Opcodes.ASM9, to) {
            @Override
            public void visitCode() {
                super.visitCode();
                Label start = new Label();
                super.visitLabel(start);
                super.visitLineNumber(number, start);
            }
        };
    }

    private static final Type SPY = Type.getObjectType("blackbox/agent/Spy");
    private static final Method ENTER = Method.getMethod("void enter(int, Object, Object[])"), LEAVE = Method.getMethod("void leave(int, Object, Object[], Object)");

    private static void wrap(MethodVisitor to, int access, String owner, String name, String desc, At at) {
        GeneratorAdapter g = new GeneratorAdapter(to, access, name, desc);
        boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
        Type result = Type.getReturnType(desc);
        g.visitCode();
        g.loadArgArray();
        int args = g.newLocal(Type.getType(Object[].class));
        g.storeLocal(args);
        g.push(at.ordinal());
        self(g, isStatic);
        g.loadLocal(args);
        g.invokeStatic(SPY, ENTER);
        Label from = g.mark();
        if (!isStatic) g.loadThis();
        g.loadArgs();
        to.visitMethodInsn(isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL, owner, INNER + name, desc, false);
        Label end = g.mark();
        int value = -1;
        if (result.getSort() != Type.VOID) g.storeLocal(value = g.newLocal(result));
        leave(g, at, isStatic, args, value, result);
        if (value >= 0) g.loadLocal(value);
        g.returnValue();
        g.catchException(from, end, Type.getType(Throwable.class));
        int thrown = g.newLocal(Type.getType(Throwable.class));
        g.storeLocal(thrown);
        leave(g, at, isStatic, args, -1, result);
        g.loadLocal(thrown);
        g.throwException();
        g.endMethod();
    }

    private static void leave(GeneratorAdapter g, At at, boolean isStatic, int args, int value, Type result) {
        g.push(at.ordinal());
        self(g, isStatic);
        g.loadLocal(args);
        if (value < 0) g.visitInsn(Opcodes.ACONST_NULL);
        else {
            g.loadLocal(value);
            g.box(result);
        }
        g.invokeStatic(SPY, LEAVE);
    }

    private static void self(GeneratorAdapter g, boolean isStatic) {
        if (isStatic) g.visitInsn(Opcodes.ACONST_NULL);
        else g.loadThis();
    }
}
