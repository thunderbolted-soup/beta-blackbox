package blackbox.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** What an event is about, see docs/EVENTS.md. The order is part of the file format: add new ones at the end. */
public enum Category {
    INPUT, MOVE, CAUSE, DAMAGE, ENTITY, AI, INTERACT, WORLD, RENDER, SOUND, UI, STAT, FIELD, SYSTEM;

    public final String id = name().toLowerCase(Locale.ROOT);

    private static final Map<String, Category> BY_ID = new HashMap<>();

    static {
        for (Category c : values()) BY_ID.put(c.id, c);
    }

    /** Null when there is none with this name. */
    public static Category of(String id) {
        return BY_ID.get(id);
    }
}
