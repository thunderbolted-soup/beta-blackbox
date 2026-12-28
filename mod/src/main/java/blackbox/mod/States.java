package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;

/** A mob became something else: tame, shorn, charged, or another mob altogether. */
public final class States {
    private States() {
    }

    /** Only of those who are in the world: while one is being made or read from the disk, its fields change too. */
    public static void became(Entity who, String name, Object... fields) {
        if (Blackbox.live() && Life.of(who).known) Blackbox.observe(() -> {
            Event e = new Event(Level.INFO, "entity", name, Who.entity(who));
            for (int i = 0; i < fields.length; i += 2) e.with((String) fields[i], fields[i + 1] instanceof Entity ? Who.entity((Entity) fields[i + 1]) : fields[i + 1]);
            Causes.record(e);
        });
    }

    /** Around something that makes other entities out of this one. Give the answer to {@link #made}. */
    public static Object makes(LivingEntity who, String name) {
        Causes.Open[] open = {null};
        if (Blackbox.live() && Life.of(who).known) Blackbox.observe(() -> {
            open[0] = Causes.open(new Event(Level.INFO, "entity", name, Who.entity(who)));
            Spawns.converting(name.equals("converted") ? who : null);
            open[0].event.with("into", Spawns.count());
        });
        return open[0];
    }

    /** For a slime how many came of it: with less than zero health it leaves none. For a pig who came of it. */
    public static void made(Object open) {
        if (open != null) Blackbox.observe(() -> {
            Event e = ((Causes.Open) open).event;
            long made = Spawns.count() - (Long) e.fields.get("into");
            e.with("into", e.name.equals("converted") ? made == 0 ? "none" : Spawns.last() : made);
            Spawns.converting(null);
            Causes.close((Causes.Open) open);
        });
    }
}
