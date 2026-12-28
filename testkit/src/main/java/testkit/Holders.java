package testkit;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

/** Whether the recorder holds an object: walks from the static fields of its classes, not through the game itself, which has ways of its own. */
final class Holders {
    private Holders() {
    }

    static void tell(Object wanted) {
        Map<Object, Object[]> from = new IdentityHashMap<>(); // object -> {its holder, how}
        ArrayDeque<Object> todo = new ArrayDeque<>();
        for (Class<?> c : loaded()) {
            Field[] fields;
            try {
                fields = c.getDeclaredFields();
            } catch (Throwable t) {
                continue;
            }
            for (Field f : fields) if (Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive()) step(null, c.getName() + "." + f.getName(), value(f, null), from, todo);
        }
        for (Object o; (o = todo.poll()) != null; ) {
            if (o == wanted) {
                StringBuilder s = new StringBuilder();
                for (Object at = o; at != null; at = from.get(at)[0]) s.append("\n    ").append(from.get(at)[1]).append(" : ").append(at.getClass().getName());
                Scenario.say("held by" + s);
                return;
            }
            if (o instanceof java.lang.ref.Reference || o instanceof net.minecraft.client.Minecraft) continue;
            if (o instanceof Collection<?> c) for (Object in : c.toArray()) step(o, "[]", in, from, todo); // Java does not open its own fields
            if (o instanceof Map<?, ?> m) {
                for (Object in : m.keySet().toArray()) step(o, "key", in, from, todo);
                for (Object in : m.values().toArray()) step(o, "value", in, from, todo);
            }
            if (o.getClass().isArray()) {
                if (!o.getClass().getComponentType().isPrimitive()) for (int i = 0; i < Array.getLength(o); i++) step(o, "[" + i + "]", Array.get(o, i), from, todo);
                continue;
            }
            for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive()) step(o, f.getName(), value(f, o), from, todo);
            }
        }
        Scenario.say("not held by the recorder, " + from.size() + " objects");
    }

    private static void step(Object holder, String how, Object o, Map<Object, Object[]> from, ArrayDeque<Object> todo) {
        if (o == null || o instanceof String || o instanceof Class || from.containsKey(o)) return;
        from.put(o, new Object[]{holder, how});
        todo.add(o);
    }

    private static Object value(Field f, Object of) {
        try {
            f.setAccessible(true);
            return f.get(of);
        } catch (Throwable t) { // of Java itself, closed
            return null;
        }
    }

    private static List<Class<?>> loaded() {
        try {
            List<Class<?>> all = new ArrayList<>();
            var mod = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("blackbox").orElse(null);
            if (mod == null) return all;
            for (var root : mod.getRootPaths()) try (var files = java.nio.file.Files.walk(root)) {
                for (var file : files.toList()) {
                    String name = root.relativize(file).toString().replace('\\', '/');
                    if (name.startsWith("blackbox/") && name.endsWith(".class") && !name.contains("/mixin/")) all.add(Class.forName(name.substring(0, name.length() - 6).replace('/', '.')));
                }
            }
            return all;
        } catch (Throwable t) {
            Scenario.say("FAILED classes: " + t);
            return List.of();
        }
    }
}
