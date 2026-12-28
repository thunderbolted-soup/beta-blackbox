package blackbox.cli;

import blackbox.core.*;

import java.util.*;

/** bbx state: everything the recording has about one tick. */
final class State {
    /** A fast machine draws sixty almost equal frames in one tick. */
    private static final int SHOWN = 5;

    private State() {
    }

    private static Map<String, Object> map(EntityTick e) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (var f : EntityTick.class.getFields()) if (!f.getName().equals("gone")) m.put(f.getName(), Tables.value(e, f));
        return m;
    }

    /** The sun rises at six. */
    static String hour(SkyTick s) {
        long minutes = (s.time % 24000 + 24000) % 24000 * 60 / 1000 + 6 * 60;
        return String.format("%02d:%02d", minutes / 60 % 24, minutes % 60);
    }

    private static String told(SkyTick s) {
        return "day " + s.time / 24000 + ", " + hour(s) + (s.rain == 0 ? ", clear" : ", rain " + Event.show(s.rain) + (s.thunder > 0 ? ", storm " + Event.show(s.thunder) : "")) + (s.darkness > 0 ? ", the light of the sky less by " + s.darkness : "")
                + (s.flash > 0 ? ", lightning" : "") + ", difficulty " + s.difficulty;
    }

    static int show(Recording r, Map<String, String> opt, Page page, boolean json) {
        if (!opt.containsKey("tick")) throw new Main.Usage("state needs --tick; the recording covers " + r.firstTick() + ".." + r.lastTick());
        long tick = Main.number(opt, "tick", 0);
        if (tick < r.firstTick() || tick > r.lastTick()) {
            throw new Main.Usage("no data: tick " + tick + " is outside the recording, which covers " + r.firstTick() + ".." + r.lastTick());
        }
        int at = r.rowAt(tick);
        PlayerTick now = Seek.toAsk(r).at(tick).player();
        PlayerTick before = now != null && at > 0 && r.players.get(at - 1).tick == tick - 1 ? r.players.get(at - 1) : null;
        List<Event> events = r.events.stream().filter(e -> e.tick == tick).toList();
        // whatever else is recorded by tick, now or in later versions
        Map<String, List<Map<String, Object>>> others = new LinkedHashMap<>();
        for (Tables t : Tables.of(r)) {
            if (t.type() == PlayerTick.class || t.type() == EntityTick.class || t.type() == PlayerLook.class || t.type() == SkyTick.class) continue;
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object row : t.rows()) if (Objects.equals(t.tick(r, row), tick)) rows.add(t.map(r, row));
            others.put(t.name(), rows);
        }
        Seek all = Seek.toAsk(r).at(tick);
        List<EntityTick> there = new ArrayList<>();
        for (Actor a : all.entities().there()) there.add(a.now);
        there.sort(Comparator.comparingInt(e -> e.id));
        List<EntityTick> near = new ArrayList<>(there);
        if (now != null) near.sort(Comparator.comparingDouble(e -> Math.pow(e.x - now.x, 2) + Math.pow(e.y - now.y, 2) + Math.pow(e.z - now.z, 2)));
        PlayerLook look = all.look();
        SkyTick sky = all.sky();
        double seconds = (tick - r.firstTick()) / 20.0;
        if (json) {
            Map<String, Object> m = Main.ordered("tick", tick, "secondsFromStart", seconds, "player", null);
            if (now != null) {
                Map<String, Object> p = new LinkedHashMap<>();
                for (String f : PlayerTick.FIELDS) p.put(f, now.get(f));
                m.put("player", p);
            }
            m.put("look", look == null ? null : look.look);
            m.put("sky", sky == null ? null : Main.ordered("time", sky.time, "hour", hour(sky), "rain", sky.rain, "thunder", sky.thunder, "darkness", sky.darkness, "flash", sky.flash, "difficulty", sky.difficulty));
            m.put("entities", near.stream().map(State::map).toList());
            others.forEach(m::put);
            m.put("events", events.stream().map(Main::map).toList());
            Main.out.println(Mappings.readable(Json.write(m)));
            return 0;
        }
        page.row("tick " + tick + ", " + seconds + " s from the start of the recording");
        page.row("");
        if (now == null) page.row("player: no data, this tick was lost");
        else {
            page.row("player, after the tick" + (before == null ? "" : ", and what changed since tick " + (tick - 1)));
            for (String f : PlayerTick.FIELDS) {
                Object v = now.get(f), was = before == null ? v : before.get(f);
                page.row(String.format("  %-10s %s", f, v) + (v.equals(was) ? "" : "   was " + was));
            }
        }
        if (look != null) page.row("  " + (look.look == null ? "nothing in the hand, no armour" : look.look));
        if (sky != null) page.row("  " + told(sky));
        page.row("");
        page.row("entities: " + (there.isEmpty() ? "nobody" : there.size() + ", nearest first; t is when the last change was"));
        for (EntityTick e : near.subList(0, Math.min(near.size(), 2 * SHOWN))) {
            page.row("  " + e.who + " at (" + Event.show(e.x) + "," + Event.show(e.y) + "," + Event.show(e.z) + ")" + (e.hp < 0 ? "" : " hp=" + e.hp)
                    + (e.look == null ? "" : " " + e.look) + (e.vehicle < 0 ? "" : " rides #" + e.vehicle) + " t=" + e.tick);
        }
        if (near.size() > 2 * SHOWN) page.row("  and " + (near.size() - 2 * SHOWN) + " more: --json has them all");
        page.row("");
        page.row("events: " + (events.isEmpty() ? "nothing happened on this tick" : events.size()));
        for (Event e : events) page.row(() -> "  " + Mappings.readable(e.text()));
        others.forEach((name, rows) -> {
            page.row("");
            page.row(name + ": " + (rows.isEmpty() ? "none on this tick" : rows.size()));
            for (Map<String, Object> row : rows.subList(0, Math.min(rows.size(), SHOWN))) page.row("  " + Main.line(row));
            if (rows.size() > SHOWN) page.row("  and " + (rows.size() - SHOWN) + " more, see: bbx sql FILE \"SELECT * FROM " + name + " WHERE tick = " + tick + "\"");
        });
        return 0;
    }
}
