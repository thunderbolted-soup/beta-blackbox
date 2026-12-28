package blackbox.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Strings seen so far, numbered. Every segment repeats the table, so it can be read without the ones before it. */
public final class Names {
    private final Map<String, Integer> ids = new HashMap<>();
    private final List<String> names = new ArrayList<>();

    public synchronized int id(String name) {
        Integer id = ids.get(name);
        if (id == null) {
            id = names.size();
            names.add(name);
            ids.put(name, id);
        }
        return id;
    }

    private final String[] last = new String[256];
    private final int[] lastId = new int[256];

    /** The same for the game thread alone. Names of events and of their fields are constants, and every event has six of them. */
    int quick(String name) {
        int at = name.hashCode() & 255;
        if (last[at] == name) return lastId[at];
        int id = id(name);
        last[at] = name;
        return lastId[at] = id;
    }

    public synchronized String name(int id) {
        return id >= 0 && id < names.size() ? names.get(id) : "?" + id;
    }

    synchronized int size() {
        return names.size();
    }

    synchronized List<String> since(int first) {
        return new ArrayList<>(names.subList(first, names.size()));
    }
}
