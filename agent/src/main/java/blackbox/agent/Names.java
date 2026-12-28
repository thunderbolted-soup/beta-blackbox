package blackbox.agent;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The game's own names for the ones of biny: LivingEntity.damage(Entity, int) is ls.a(Lsn;I)Z. A name that is not in the
 * table stops the start: a hook that is silently missing would look like "nothing happened".
 */
final class Names {
    /** The columns of mappings.tiny. */
    static final int INTERMEDIARY = 0, OFFICIAL = 1;
    private static final Pattern TYPE = Pattern.compile("L([^;]+);");

    static final class Member {
        /** As the running game has it. */
        final String owner, name, desc;

        Member(String owner, String name, String desc) {
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }

        @Override
        public String toString() {
            return owner + "." + name + desc;
        }
    }

    private static final class Type {
        String name, biny;
        final Map<String, String[]> fields = new HashMap<>();
        final List<String[]> methods = new ArrayList<>();
    }

    private final Map<String, Type> types = new HashMap<>();
    /** By the last part of the name, null when two classes share it. */
    private final Map<String, Type> bySimple = new HashMap<>();
    private final Map<String, String> fromIntermediary = new HashMap<>(), toBiny = new HashMap<>();
    /** a(Lsn;I)Z of the running game in biny: damage. The same everywhere, or nothing when two classes disagree. */
    private final Map<String, String> methodsToBiny = new HashMap<>();
    /** method_1355 is damage wherever it is met. */
    private final Map<String, String> intermediary = new HashMap<>();
    /** The method each line number stands for, see {@link Hooks}. Game threads load classes too. */
    private final List<String> numbers = java.util.Collections.synchronizedList(new ArrayList<>());

    Names(Path table, int column) throws IOException {
        try (BufferedReader in = Files.newBufferedReader(table, StandardCharsets.UTF_8)) {
            String head = in.readLine();
            if (head == null || !head.startsWith("tiny\t2\t0\tintermediary\tclientOfficial\tserverOfficial\tnamed")) {
                throw new IOException("not the table of biny: " + table);
            }
            Type type = null;
            for (String line; (line = in.readLine()) != null; ) {
                String[] c = line.split("\t", -1);
                if (c[0].equals("c")) {
                    type = null;
                    if (c[1 + column].isEmpty()) continue; // only the server has it
                    type = new Type();
                    type.name = c[1 + column];
                    type.biny = c[4];
                    types.put(type.biny, type);
                    String simple = simple(type.biny);
                    bySimple.put(simple, bySimple.containsKey(simple) ? null : type);
                    fromIntermediary.put(c[1], type.name);
                    toBiny.put(type.name.replace('/', '.'), simple);
                } else if (type != null && c.length == 7 && c[0].isEmpty() && !c[3 + column].isEmpty()) {
                    if (c[1].equals("f")) type.fields.put(c[6], new String[]{c[3 + column], c[2]});
                    else if (c[1].equals("m")) {
                        type.methods.add(new String[]{c[6], c[3 + column], c[2]});
                        intermediary.put(c[3], c[6]);
                    }
                }
            }
        }
        numbers.add("?"); // 0 is not a line
        for (Type type : types.values()) for (String[] m : type.methods) {
            String desc = translate(m[2]), known = methodsToBiny.put(m[1] + desc, m[0]);
            methodsToBiny.put(type.name + "." + m[1] + desc, m[0]);
            if (known != null && !known.equals(m[0])) methodsToBiny.put(m[1] + desc, m[1]);
        }
    }

    /** Of the game: a loader of mods has its own. */
    ClassLoader loader = Names.class.getClassLoader();

    /** Where chance is drawn, the same words for every game: LivingEntity.damage. */
    String place(String owner, String method, String desc) {
        return readable(owner.replace('/', '.')) + "." + methodsToBiny.getOrDefault(owner + "." + method + desc, methodsToBiny.getOrDefault(method + desc, method));
    }

    /** The class, or the nearest above it that the game itself has: mods put their own in its place. */
    String known(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) if (toBiny.containsKey(c.getName())) return toBiny.get(c.getName());
        return type.getName();
    }

    boolean knows(String type) {
        return toBiny.containsKey(type.replace('/', '.'));
    }

    /** A line number that means this method. */
    int number(String owner, String name, String desc) {
        synchronized (numbers) {
            if (numbers.size() == 0xFFFF) return 0; // no bigger one fits
            numbers.add(owner + "." + name + desc);
            return numbers.size() - 1;
        }
    }

    private static String simple(String name) {
        return name.substring(name.lastIndexOf('/') + 1);
    }

    private Type find(String name) {
        Type t = name.indexOf('/') >= 0 ? types.get(name) : bySimple.get(name);
        if (t == null) throw new IllegalArgumentException((bySimple.containsKey(name) ? "more than one class " : "no class ") + name + " in the table of names");
        return t;
    }

    /** The class with slashes. */
    String cls(String name) {
        return find(name).name;
    }

    private String translate(String desc) {
        Matcher m = TYPE.matcher(desc);
        StringBuffer s = new StringBuffer();
        while (m.find()) {
            String to = fromIntermediary.get(m.group(1));
            m.appendReplacement(s, Matcher.quoteReplacement("L" + (to == null ? m.group(1) : to) + ";"));
        }
        return m.appendTail(s).toString();
    }

    private String word(String type) {
        switch (type) {
            case "int": return "I";
            case "long": return "J";
            case "float": return "F";
            case "double": return "D";
            case "boolean": return "Z";
            case "byte": return "B";
            case "String": return "Ljava/lang/String;";
            default: return "L" + find(type).name + ";";
        }
    }

    Member method(String owner, String name, String... types) {
        Type t = find(owner);
        StringBuilder args = new StringBuilder("(");
        for (String type : types) args.append(word(type));
        args.append(')');
        for (String[] m : t.methods) {
            String desc = translate(m[2]);
            if (m[0].equals(name) && desc.startsWith(args.toString())) return new Member(t.name, m[1], desc);
        }
        // the table names a method once, where it is first declared; whoever overrides it calls it the same
        Member found = null;
        for (Type other : this.types.values()) for (String[] m : other.methods) {
            String desc = m[0].equals(name) ? translate(m[2]) : "";
            if (!desc.startsWith(args.toString())) continue;
            if (found != null && !(found.name + found.desc).equals(m[1] + desc)) throw new IllegalArgumentException("more than one method " + name + args + ", none of them in " + owner);
            found = new Member(t.name, m[1], desc);
        }
        if (found != null) return found; // that the class really has it is seen when it is loaded
        throw new IllegalArgumentException("no method " + owner + "." + name + "(" + String.join(", ", types) + ") in the table of names");
    }

    /** For reading and writing while the game runs. The class that declares it has to be named. */
    Field field(String owner, String name) {
        Type t = find(owner);
        String[] f = t.fields.get(name);
        if (f == null) throw new IllegalArgumentException("no field " + owner + "." + name + " in the table of names");
        try {
            Field found = Class.forName(t.name.replace('/', '.'), false, loader).getDeclaredField(f[0]);
            found.setAccessible(true);
            return found;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(owner + "." + name + ": " + e, e);
        }
    }

    Method call(String owner, String name, String... types) {
        Member m = method(owner, name, types);
        try {
            Class<?>[] args = java.lang.invoke.MethodType.fromMethodDescriptorString(m.desc, loader).parameterArray();
            Method found = Class.forName(m.owner.replace('/', '.'), false, loader).getDeclaredMethod(m.name, args);
            found.setAccessible(true);
            return found;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(owner + "." + name + ": " + e, e);
        }
    }

    Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(cls(name).replace('/', '.'), false, loader);
    }

    String readable(Class<?> type) {
        return readable(type.getName());
    }

    private String readable(String type) {
        return toBiny.getOrDefault(type, type);
    }

    /** ls.a as LivingEntity.damage. */
    String readable(StackTraceElement f) {
        int line = f.getLineNumber();
        if (toBiny.containsKey(f.getClassName()) && line > 0 && line < numbers.size()) {
            String method = numbers.get(line), own = method.substring(method.indexOf('.') + 1);
            return readable(f.getClassName()) + "." + declared(f.getClassName(), own, f.getMethodName());
        }
        return readable(f.getClassName()) + "." + intermediary.getOrDefault(f.getMethodName(), f.getMethodName());
    }

    /** The table names a method where it is first declared, so the classes above are asked too. */
    private String declared(String type, String method, String otherwise) {
        try {
            for (Class<?> c = Class.forName(type, false, loader); c != null; c = c.getSuperclass()) {
                String known = methodsToBiny.get(c.getName().replace('.', '/') + "." + method);
                if (known != null) return known;
            }
        } catch (ClassNotFoundException | LinkageError e) {
            return methodsToBiny.getOrDefault(method, otherwise);
        }
        return methodsToBiny.getOrDefault(method, otherwise); // an interface has it
    }
}
