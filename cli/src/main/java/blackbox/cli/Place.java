package blackbox.cli;

import blackbox.core.*;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** bbx block: one place in the world. */
final class Place {
    private Place() {
    }

    static int show(Recording r, Map<String, String> opt, Page page, boolean json) {
        int[] at = place(opt.get("at"));
        if (r.world.empty()) throw new Main.Usage("no data: this recording has no blocks in it; it is older than that, or the level of world was below INFO");
        long tick = Main.number(opt, "tick", r.lastTick());
        if (tick < r.firstTick() || tick > r.lastTick()) {
            throw new Main.Usage("no data: tick " + tick + " is outside the recording, which covers " + r.firstTick() + ".." + r.lastTick());
        }
        String block = r.world.at(tick).block(at[0], at[1], at[2]), where = "(" + at[0] + "," + at[1] + "," + at[2] + ")";
        List<BlockChange> changes = r.blocks.stream().filter(b -> b.x == at[0] && b.y == at[1] && b.z == at[2]).toList();
        List<ChunkRow> known = r.chunks.stream().filter(c -> c.x == at[0] >> 4 && c.z == at[2] >> 4).toList();
        Map<Long, Event> events = new HashMap<>();
        for (Event e : r.events) events.put(e.id, e);
        Map<Long, List<Event>> here = new HashMap<>();
        for (Event e : r.events) if (e.name.equals("block") && e.category.equals("world") && e.who.endsWith("@" + where)) here.computeIfAbsent(e.tick, t -> new ArrayList<>()).add(e);
        Map<BlockChange, Event> own = new HashMap<>();
        changes.stream().collect(java.util.stream.Collectors.groupingBy(c -> c.tick)).forEach((t, some) -> { // the row knows what is on the disk, the event of the change itself is in the last minute of a moment
            List<Event> told = here.getOrDefault(t, List.of());
            if (told.size() == some.size()) for (int i = 0; i < some.size(); i++) own.put(some.get(i), told.get(i));
        });
        SkyTick now = r.skyAt(tick);
        BlockContent in = r.world.at(tick).content(at[0], at[1], at[2]);
        if (json) {
            List<Object> rows = new ArrayList<>();
            for (BlockChange c : changes) rows.add(Main.ordered("tick", c.tick, "was", c.was, "now", c.now, "how", c.how, "event", own.containsKey(c) ? (Object) own.get(c).id : c.event));
            Main.out.println(Json.write(Main.ordered("tick", tick, "at", where, "block", block, "inside", in == null ? null : Main.ordered("type", in.type, "holds", in.holds, "nbt", in.nbt, "clocks", in.clocks, "since", in.tick), "changes", rows,
                    "followed", known.stream().map(c -> Main.ordered("tick", c.tick, "what", c.what)).toList())));
            return 0;
        }
        page.row(where + " at the end of tick " + tick + ": " + (block != null ? block : "not known, the recording did not follow this chunk then"));
        if (in != null) page.row(inside(in));
        int lit = r.world.at(tick).light(at[0], at[1], at[2], false), sky = r.world.at(tick).light(at[0], at[1], at[2], true);
        if (lit >= 0) page.row("light: of blocks " + lit + ", of the sky " + sky + (now == null ? "" : ", at this hour " + Math.max(lit, sky - now.darkness)) + "; as it was up to a second before");
        page.row("");
        page.row(changes.isEmpty() ? "it never changed while it was followed" : "all changes, " + changes.size() + ":");
        for (BlockChange c : changes) {
            Event e = own.getOrDefault(c, c.event == null ? null : events.get(c.event));
            page.row(() -> "  t=" + c.tick + " " + (c.was == null ? "?" : c.was) + " -> " + c.now + "  " + c.how + (e != null ? "  <- " + Mappings.readable(Graph.brief(e)) : c.event == null ? ""
                    : c.event < 0 ? "  <- an event whose level was off" : "  <- e" + c.event + ", not in the recording: it is older, or its level was not written")
                    + (c.tick > tick ? "   (later)" : ""));
        }
        List<BlockContent> contents = r.contents.stream().filter(c -> c.x == at[0] && c.y == at[1] && c.z == at[2]).toList();
        if (!contents.isEmpty()) page.row("what was in it, " + contents.size() + ":");
        for (BlockContent c : contents) page.row("  t=" + c.tick + " " + (c.gone ? "gone" : inside(c)) + (c.tick > tick ? "   (later)" : ""));
        page.row("");
        page.row("its chunk (" + (at[0] >> 4) + "," + (at[2] >> 4) + "): " + (known.isEmpty() ? "never followed, it was too far away or not loaded" : ""));
        for (ChunkRow c : known) page.row("  t=" + c.tick + " " + switch (c.what) {
            case "base" -> "known from before the recording";
            case "new" -> "copied, followed from here on";
            case "forgotten" -> "not followed any more";
            case "silent" -> "copied again: it had changed without setBlock, see world.silent";
            default -> "copied again: " + c.what;
        });
        return 0;
    }

    private static String inside(BlockContent c) {
        return c.type + (c.holds.isEmpty() ? "" : " holds " + c.holds) + (c.clocks.isEmpty() ? "" : " " + c.clocks) + (c.nbt.equals("{}") || !c.holds.isEmpty() ? "" : " " + c.nbt);
    }

    static int[] place(String at) {
        String[] parts = at == null ? new String[0] : at.replaceAll("[()\\s]", "").split(",");
        try {
            if (parts.length == 3) return Arrays.stream(parts).mapToInt(p -> (int) Math.floor(Double.parseDouble(p))).toArray();
        } catch (NumberFormatException e) {
            // told below
        }
        throw new Main.Usage("block needs --at X,Y,Z, the block itself, for example --at 8,64,-3");
    }

    /**
     * For tests: compares the world with the one that testkit has written down from the game itself at the same tick. A
     * folder means all of its files.
     */
    static int same(Recording r, Map<String, String> opt, Page page) throws Exception {
        if (!opt.containsKey("as")) throw new Main.Usage("same needs --as FILE or a folder of them, written by the testkit");
        Path as = Path.of(opt.get("as"));
        List<Path> files = new ArrayList<>(List.of(as));
        if (Files.isDirectory(as)) try (var all = Files.list(as)) {
            files = all.filter(p -> p.toString().endsWith(".truth")).sorted().toList();
        }
        long wrongInAll = 0;
        int compared = 0;
        for (Path file : files) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)), 1 << 16))) {
                long tick = in.readLong();
                if (tick < r.firstTick() || tick > r.lastTick()) {
                    page.row("t=" + tick + " is outside the recording");
                    continue;
                }
                String[] states = new String[in.readInt()];
                for (int i = 0; i < states.length; i++) states[i] = in.readUTF();
                int chunks = in.readInt(), height = in.readInt(), unknown = 0, extra = r.world.at(tick).chunks().size();
                WorldLog.At at = r.world.at(tick);
                long wrong = 0, solid = 0;
                List<String> examples = new ArrayList<>();
                byte[] cells = new byte[height * 256 * 3];
                for (int n = 0; n < chunks; n++) {
                    int cx = in.readInt(), cz = in.readInt();
                    in.readFully(cells);
                    if (at.block(cx << 4, 0, cz << 4) == null) {
                        unknown++;
                        continue;
                    }
                    extra--;
                    for (int i = 0; i < height * 256; i++) {
                        int x = cx << 4 | i & 15, y = i >> 8, z = cz << 4 | i >> 4 & 15;
                        String state = states[(cells[i * 3] & 255) << 8 | cells[i * 3 + 1] & 255];
                        int meta = cells[i * 3 + 2];
                        if (!state.isEmpty()) solid++;
                        if (state.equals(at.state(x, y, z)) && meta == at.meta(x, y, z)) continue;
                        wrong++;
                        if (examples.size() < 5) examples.add("(" + x + "," + y + "," + z + ") is " + state + ":" + meta + ", recorded " + at.state(x, y, z) + ":" + at.meta(x, y, z));
                    }
                    at.close(cx, cz);
                }
                page.row("t=" + tick + ": " + (chunks - unknown) + " chunks, " + (long) (chunks - unknown) * height * 256 + " blocks, not air " + solid + ", different " + wrong
                        + "; loaded but not followed " + unknown + ", followed but not near any more " + extra);
                examples.forEach(e -> page.row("  " + e));
                wrongInAll += wrong;
                compared++;
            }
        }
        Boolean people = People.same(r, as, page), inside = Inside.same(r, as, page);
        if (inside != null) people = inside && people != Boolean.FALSE;
        Boolean lit = Lit.same(r, as, page);
        if (lit != null) people = lit && people != Boolean.FALSE;
        if (compared == 0 && people != null) return people ? 0 : 3;
        page.row((compared == 0 ? "nothing compared" : wrongInAll == 0 ? "the same" : "NOT the same: " + wrongInAll + " blocks") + ", " + compared + " ticks");
        return compared > 0 && wrongInAll == 0 && people != Boolean.FALSE ? 0 : 3;
    }
}
