package blackbox.agent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Tells the mod of the steps of the scenario: the mod lives with the game, behind another loader, so by reflection. */
final class Modded implements Drive.Teller {
    private final Names names;
    private Constructor<?> event;
    private Object info, position;
    private Method with, record, enter, leave, wrote, recorder, requestSave;
    private Field vital;
    private int mark;

    Modded(Names names) {
        this.names = names;
    }

    private static Method open(Class<?> type, String name, Class<?>... args) throws NoSuchMethodException {
        Method m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    private Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, true, names.loader);
    }

    void find() throws ReflectiveOperationException {
        Class<?> e = type("blackbox.core.Event"), level = type("blackbox.core.Level"), causes = type("blackbox.mod.Causes"), field = type("blackbox.mod.Causes$Field");
        event = e.getConstructor(level, String.class, String.class, String.class);
        info = level.getField("INFO").get(null);
        with = e.getMethod("with", String.class, Object.class);
        vital = e.getField("vital");
        record = open(causes, "record", e);
        enter = open(causes, "event", long.class);
        leave = open(causes, "leave", int.class);
        wrote = open(causes, "wrote", field, long.class);
        for (Object one : field.getEnumConstants()) if (one.toString().equals("POSITION")) position = one;
        recorder = open(type("blackbox.mod.Blackbox"), "recorder");
        requestSave = type("blackbox.core.Recorder").getMethod("requestSave", String.class);
    }

    private long tell(String name, Object... fields) throws ReflectiveOperationException {
        Object e = event.newInstance(info, "system", name, "scenario");
        for (int i = 0; i < fields.length; i += 2) with.invoke(e, fields[i], fields[i + 1]);
        vital.setBoolean(e, true);
        return (Long) record.invoke(null, e);
    }

    @Override
    public void scenario(Steps steps, boolean inStep) throws Exception {
        tell("scenario", "name", steps.name, "seed", steps.seed, "world", steps.world, "print", steps.print, "inStep", inStep);
    }

    @Override
    public long step(String what, long at) throws Exception {
        long id = tell("step", "what", what, "at", at);
        mark = (Integer) enter.invoke(null, id);
        return id;
    }

    @Override
    public void stepEnds() throws Exception {
        leave.invoke(null, mark);
    }

    @Override
    public void placed(long step) throws Exception {
        wrote.invoke(null, position, step);
    }

    @Override
    public void truth(int chunks) {
        // only the agent's own recording is checked with it
    }

    @Override
    public void save(String why) throws Exception {
        requestSave.invoke(recorder.invoke(null), why);
    }
}
