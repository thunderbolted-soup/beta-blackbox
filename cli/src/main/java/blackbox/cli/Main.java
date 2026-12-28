package blackbox.cli;

import blackbox.core.*;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** bbx: asks a recording narrow questions. Text by default, --json for programs. */
public final class Main {
    static PrintStream out;

    static final String HELP = """
            bbx list [DIR]                                   recordings, newest last
            bbx info FILE                                    versions, mods, counts, problems
            bbx events FILE [--level L] [--category C] [--name N] [--who W] [--from T] [--to T]
                                                             damage of mobs is there too; only the player's: --category damage --who player
            bbx state FILE --tick T                          everything known about one tick
            bbx track FILE --fields y,vy,fall [--from T] [--to T]
            bbx story FILE --who zombie#812 [--level L] [--from T] [--to T]
                                                             the life of one entity in words: what it did and what was done to it
            bbx explain FILE [--event ID]                    what led to an event; the last damage by default
            bbx why FILE [--event ID]                        tree of causes, back to where the recording knows nothing more
            bbx effects FILE [--event ID]                    tree of consequences
            bbx sql FILE ["SELECT ..."] [--from T] [--to T]  any question; "-" reads it from stdin, without it: the tables.
                                                             A long demo does not fit into memory: ask for a part of it
            bbx block FILE --at X,Y,Z [--tick N]             what stood there, and all that ever changed it
            bbx check FILE                                   is the file whole
            bbx run SCENARIO [--target vanilla|base|pack] [--as NAME] [--seed N] [--seconds N]
                                                             plays scenarios/SCENARIO.txt in a game and says where the recording is.
                                                             base is Babric with StationAPI and this mod, pack is all the mods
            bbx diff A B [C] [--near N] [--expected FILE]    where two runs of one scenario part: tick, field, both values. A and B are
                                                             folders of runs or recordings; A+A2 is one game twice, so chance is told apart. Three: plain, base, pack.
                                                             --near: only what is within N blocks of the player
                                                             What a mod means to do otherwise is in docs/expected.tsv; --expected none forgets it
            bbx export FILE [--to NEW.bbx]                   one file to give away: moments share what they have in common, and without
                                                             the folder *.chunks beside them most of it is missing

            What hurt the player: bbx explain FILE, then bbx why FILE --event ID for each other hit it names.

            FILE is a .bbx, "last" for the newest moment, a live session folder, or "live" for the newest of them.
            DIR defaults to $BBX_DIR. Everywhere: --json, --limit N (200 lines), --offset N.
            T is a tick, 20 per second. Lengths are in blocks, speeds in blocks per tick, health in half hearts.
            Track fields: %s
            SQL tables with examples: docs/QUERIES.md
            """;

    static final class Usage extends RuntimeException {
        Usage(String message) {
            super(message);
        }
    }

    /** Options of each command besides --json, --limit and --offset. */
    static final Map<String, Set<String>> COMMANDS = Map.ofEntries(
            Map.entry("list", Set.of()), Map.entry("info", Set.of()), Map.entry("check", Set.of()), Map.entry("export", Set.of("to")), Map.entry("diff", Set.of("near", "expected")), Map.entry("run", Set.of("target", "as", "seed", "seconds", "world")), Map.entry("sql", Set.of("from", "to")),
            Map.entry("events", Set.of("level", "category", "name", "who", "from", "to")),
            Map.entry("state", Set.of("tick")), Map.entry("block", Set.of("at", "tick")), Map.entry("same", Set.of("as")),
            Map.entry("track", Set.of("fields", "from", "to")),
            Map.entry("story", Set.of("who", "level", "from", "to")),
            Map.entry("explain", Set.of("event")), Map.entry("why", Set.of("event")), Map.entry("effects", Set.of("event")));

    public static void main(String[] args) {
        out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), false, StandardCharsets.UTF_8);
        int code = 0;
        try {
            code = run(args);
        } catch (Usage e) {
            System.err.println("bbx: " + e.getMessage());
            code = 2;
        } catch (Exception e) {
            System.err.println("bbx: " + e);
            code = 1;
        }
        out.flush();
        System.exit(code);
    }

    static int run(String[] args) throws Exception {
        List<String> plain = new ArrayList<>();
        Map<String, String> opt = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--json")) opt.put("json", "true");
            else if (args[i].matches("--[a-z]+")) {
                if (i + 1 >= args.length) throw new Usage(args[i] + " needs a value");
                opt.put(args[i].substring(2), args[++i]);
            } else plain.add(args[i]);
        }
        if (plain.isEmpty()) {
            out.printf(HELP, String.join(" ", PlayerTick.FIELDS));
            return 0;
        }
        String command = plain.get(0);
        Set<String> known = COMMANDS.get(command);
        if (known == null) throw new Usage("unknown command '" + command + "', run bbx without arguments for help");
        for (String o : opt.keySet()) {
            if (!known.contains(o) && !Set.of("json", "limit", "offset").contains(o)) {
                throw new Usage(command + " has no option --" + o + "; it has: --" + String.join(" --", new TreeSet<>(known)) + " --json --limit --offset");
            }
        }
        int most = command.equals("diff") ? 4 : command.equals("sql") ? 3 : 2;
        if (plain.size() > most) throw new Usage("unexpected '" + plain.get(most) + "'" + (command.equals("sql") ? ": put the whole query in quotes" : ""));
        boolean json = opt.containsKey("json");
        Page page = new Page(out, number(opt, "offset", 0), number(opt, "limit", Page.LIMIT));
        int code = command.equals("list") ? list(plain.size() > 1 ? Path.of(plain.get(1)) : home(), page, json)
                : command.equals("run") ? Play.run(plain, opt)
                : command.equals("diff") ? Diff.show(plain.subList(1, plain.size()), opt, page, json) : answer(command, plain, opt, page, json);
        out.flush(); // the page's footer goes to another stream
        page.end();
        return code;
    }

    static int answer(String command, List<String> plain, Map<String, String> opt, Page page, boolean json) throws Exception {
        if (plain.size() < 2) throw new Usage(command + " needs a FILE, or \"last\"");
        Path file = switch (plain.get(1)) {
            case "last" -> last();
            case "live" -> live();
            default -> Path.of(plain.get(1));
        };
        if (!Files.exists(file)) throw new Usage("no such recording: " + file + ". Try: bbx list");
        if (command.equals("sql")) {
            String query = plain.size() < 3 ? null : plain.get(2).equals("-") ? new String(System.in.readAllBytes(), StandardCharsets.UTF_8) : plain.get(2);
            return Sql.run(file, query, wanted(command, opt), page, json);
        }
        if (command.equals("export")) return export(file, opt);
        Recording r = read(file, wanted(command, opt));
        return switch (command) {
            case "info" -> info(file, r, page, json);
            case "events" -> events(r, opt, page, json);
            case "state" -> State.show(r, opt, page, json);
            case "block" -> Place.show(r, opt, page, json);
            case "same" -> Place.same(r, opt, page);
            case "track" -> track(r, opt, page, json);
            case "story" -> Story.show(r, opt, page, json);
            case "explain" -> explain(r, opt, page, json);
            case "why" -> tree(r, opt, page, json, true);
            case "effects" -> tree(r, opt, page, json, false);
            default -> check(r, page, json);
        };
    }

    /** No more than the command needs: an hour of flight does not fit into memory as a whole. */
    static Want wanted(String command, Map<String, String> opt) {
        return switch (command) {
            case "check", "events", "story", "track" -> Want.events(false);
            case "explain", "why", "effects" -> Want.events(true);
            case "info" -> Want.count();
            case "state" -> opt.containsKey("tick") ? Want.ticks(number(opt, "tick", 0) - 20, number(opt, "tick", 0)) : Want.events(false);
            case "sql" -> opt.containsKey("from") || opt.containsKey("to") ? Want.ticks(number(opt, "from", Long.MIN_VALUE), number(opt, "to", Long.MAX_VALUE)) : Want.ALL;
            case "block" -> {
                int[] at = Place.place(opt.get("at"));
                yield Want.place(at[0], at[1], at[2]);
            }
            default -> Want.ALL;
        };
    }

    static Recording read(Path file) throws Exception {
        return read(file, Want.ALL);
    }

    /** While the game runs, its oldest segment can vanish between listing the folder and reading it. */
    static Recording read(Path file, Want want) throws Exception {
        Recording r = null;
        for (int tries = 1; r == null; tries++) {
            try {
                r = Recording.open(file, want);
            } catch (NoSuchFileException e) {
                if (tries == 5) throw e;
            } catch (java.util.zip.ZipException e) {
                throw new Usage(file + " is not a .bbx recording: " + e.getMessage());
            }
        }
        if (Files.isDirectory(file) && r.segments == 0) {
            throw new Usage("no recording in " + file + ": a live session folder has files seg-*.bbs. Try: bbx list");
        }
        return r;
    }

    static Path home() {
        String dir = System.getenv("BBX_DIR");
        if (dir == null) throw new Usage("set BBX_DIR to the game's blackbox folder, or name one: bbx list DIR");
        return Path.of(dir);
    }

    static List<Path> moments(Path dir) throws Exception {
        Path moments = Files.isDirectory(dir.resolve("moments")) ? dir.resolve("moments") : dir;
        try (Stream<Path> files = Files.list(moments)) {
            return files.filter(p -> p.toString().endsWith(".bbx")).sorted().toList();
        }
    }

    /** The moment that a scenario saved at its end, in the folder of a run; null when there is none. */
    static Path ending(Path run) throws Exception {
        Path home = Files.isDirectory(run.resolve("blackbox")) ? run.resolve("blackbox") : run;
        if (!Files.isDirectory(home.resolve("moments"))) return null;
        List<Path> ends = moments(home).stream().filter(m -> m.getFileName().toString().matches(".*[_+]end[+.].*")).toList();
        return ends.isEmpty() ? null : ends.get(ends.size() - 1);
    }

    static Path last() throws Exception {
        List<Path> all = moments(home());
        if (all.isEmpty()) throw new Usage("no moments saved yet in " + home());
        return all.get(all.size() - 1);
    }

    /** The black box of the running game, or of the last one if none runs. */
    static Path live() throws Exception {
        Path dir = home().resolve("live");
        if (!Files.isDirectory(dir)) throw new Usage("no live sessions in " + home());
        try (Stream<Path> all = Files.list(dir)) {
            return all.filter(Files::isDirectory).max(Comparator.naturalOrder()).orElseThrow(() -> new Usage("no live sessions in " + dir));
        }
    }

    static Map<String, Object> ordered(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    static int list(Path dir, Page page, boolean json) throws Exception {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!Files.isDirectory(dir)) throw new Usage("no such folder: " + dir);
        for (Path p : page.cut(moments(dir))) {
            Recording r = Recording.open(p, Want.events(false));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("file", p.getFileName().toString());
            row.put("reason", r.manifest == null ? "unknown" : r.manifest.get("reason"));
            row.put("seconds", (r.lastTick() - r.firstTick() + 1) / 20);
            row.put("events", r.events.size());
            row.put("kilobytes", Files.size(p) / 1024);
            row.put("sharedKilobytes", Export.beside(p) / 1024);
            row.put("problems", r.problems.size());
            rows.add(row);
        }
        if (json) out.println(Json.write(rows));
        else if (rows.isEmpty()) out.println("no moments saved yet");
        else for (Map<String, Object> row : rows) out.println(line(row));
        return 0;
    }

    static int export(Path file, Map<String, String> opt) throws Exception {
        if (Files.isDirectory(file)) throw new Usage("the black box of a running game is not a moment yet: save it with its key first");
        Path to = Path.of(opt.getOrDefault("to", file.getFileName().toString().replaceFirst("(\\.bbx)?$", "-whole.bbx"))).toAbsolutePath();
        if (Files.exists(to)) throw new Usage(to + " is there already, name another with --to");
        List<String> missing;
        try {
            missing = Export.whole(file, to);
        } catch (java.util.zip.ZipException e) {
            throw new Usage(file + " is not a .bbx recording: " + e.getMessage());
        }
        out.println(to + "  " + Files.size(to) / 1024 + " KB");
        if (missing.isEmpty()) return 0;
        out.println("not whole: " + missing.size() + " pieces are missing: " + String.join(" ", missing));
        return 1;
    }

    static String line(Map<String, Object> row) {
        StringBuilder s = new StringBuilder();
        row.forEach((k, v) -> s.append(s.isEmpty() ? "" : "  ").append(k).append('=').append(Event.show(v)));
        return s.toString();
    }

    static int info(Path file, Recording r, Page page, boolean json) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", file.getFileName().toString());
        if (r.manifest != null) {
            m.put("reason", r.manifest.get("reason"));
            m.put("reasonMeans", means(String.valueOf(r.manifest.get("reason"))));
        }
        if (r.levels != null) m.put("levels", r.levels);
        m.put("firstTick", r.firstTick());
        m.put("lastTick", r.lastTick());
        m.put("seconds", (r.lastTick() - r.firstTick() + 1) / 20);
        m.put("playerTicks", r.players.size());
        m.put("frames", r.framesInAll);
        m.put("entityTicks", r.entitiesInAll);
        if (!r.world.empty()) m.put("world", ordered("blockChanges", r.blocksInAll, "chunkRows", r.chunks.size(), "chunksWritten", r.world.bodies(), "theirKilobytes", r.world.bodyBytes() / 1024, "seed", r.world.at(r.firstTick()).seed(),
                "lightRows", r.lights.size(), "lightWritten", r.world.lightBodies(), "lightKilobytes", r.world.lightBytes() / 1024));
        Map<String, Object> counts = new TreeMap<>();
        for (Event e : r.events) counts.merge(e.level + " " + e.category + "." + e.name, 1L, (a, b) -> (Long) a + (Long) b);
        m.put("events", counts);
        List<String> small = r.screens.stream().filter(s -> s.startsWith("screens/small/")).sorted().toList();
        m.put("screens", r.screens.stream().filter(s -> !s.startsWith("screens/small/")).toList());
        if (!small.isEmpty()) m.put("smallPictures", small.size() + ", from " + small.get(0) + " to " + small.get(small.size() - 1) + ", the number is the tick");
        m.put("problems", r.problems);
        m.put("passport", r.passport);
        if (json) out.println(Json.write(m));
        else m.forEach((k, v) -> {
            if (v instanceof Map<?, ?> inner) {
                page.row(k + ":");
                inner.forEach((a, b) -> page.row("  " + a + ": " + (b instanceof Map<?, ?> deep && deep.size() > 30
                        ? deep.size() + " values: bbx info --json, or bbx sql on the table meta, keys passport." + a + ".*" : b)));
            } else page.row(k + ": " + v);
        });
        return 0;
    }

    /** Why the moment was saved, in words. Several reasons are joined with a plus. */
    static String means(String reason) {
        List<String> words = new ArrayList<>();
        for (String one : reason.split("\\+")) {
            words.add(switch (one) {
                case "damage" -> "the player was hurt";
                case "death" -> "the player died";
                case "jump" -> "the player's position jumped: moved by something other than walking, too fast or through a floor; not the jump key";
                case "key" -> "the save key was pressed";
                case "end" -> "the scenario of a test came to its end";
                case "crash" -> "the game crashed or was killed";
                case "thread" -> "a thread other than the game's touched the game";
                case "last" -> "the player watched the game that had just been played";
                case "demo" -> "a demo, from one press of its key to the next";
                default -> "'" + one + "' is not known to this bbx";
            });
        }
        return String.join("; ", words);
    }

    static long number(Map<String, String> opt, String key, long otherwise) {
        String v = opt.get(key);
        if (v == null) return otherwise;
        try {
            return Long.parseLong(v.replaceFirst("^e(?=\\d)", ""));
        } catch (NumberFormatException e) {
            throw new Usage("--" + key + " must be a number, got '" + v + "'");
        }
    }

    static Level level(Map<String, String> opt) {
        try {
            return Level.valueOf(opt.getOrDefault("level", "TRACE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new Usage("--level is one of " + Arrays.toString(Level.values()));
        }
    }

    /** An empty answer: was nothing recorded, or did nothing happen? */
    static int nothing(Recording r, Map<String, String> opt, boolean json, String what) {
        long from = Math.max(number(opt, "from", r.firstTick()), Long.MIN_VALUE), to = number(opt, "to", r.lastTick());
        String covers = "the recording covers ticks " + r.firstTick() + ".." + r.lastTick();
        String says;
        if (r.players.isEmpty() && r.events.isEmpty()) says = "no data: the recording is empty";
        else if (from > to) says = "no data: --from is after --to; " + covers;
        else if (to < r.firstTick() || from > r.lastTick()) says = "no data: ticks " + from + ".." + to + " are outside, " + covers;
        else {
            long rows = r.rowAt(to + 1) - r.rowAt(from), asked = Math.min(to, r.lastTick()) - Math.max(from, r.firstTick()) + 1;
            says = what + "; " + covers + " and has " + r.events.size() + " events in all"
                    + (rows < asked ? "; no data for " + (asked - rows) + " of the ticks asked about, see: bbx check" : "");
        }
        (json ? System.err : out).println(says);
        return 0;
    }

    /** "player" is every player#N: the player gets a new number after a death and after coming back to a world. */
    private static boolean is(String asked, String who) {
        return asked == null || who.equals(asked) || who.startsWith(asked + "#");
    }

    static int events(Recording r, Map<String, String> opt, Page page, boolean json) {
        Level max = level(opt);
        long from = number(opt, "from", Long.MIN_VALUE), to = number(opt, "to", Long.MAX_VALUE);
        List<Event> found = r.events.stream().filter(e -> e.level.ordinal() <= max.ordinal() && e.tick >= from && e.tick <= to
                && opt.getOrDefault("category", e.category).equals(e.category) && opt.getOrDefault("name", e.name).equals(e.name)
                && is(opt.get("who"), e.who)).toList();
        if (found.isEmpty()) {
            String what = "no such events", unseen = unseen(r, opt);
            if (unseen != null) return nothing(r, opt, json, unseen);
            for (String key : List.of("category", "name", "who")) {
                String v = opt.get(key);
                Set<String> all = new TreeSet<>();
                for (Event e : r.events) all.add(key.equals("category") ? e.category : key.equals("name") ? e.name : e.who);
                if (v != null && (key.equals("who") ? all.stream().noneMatch(w -> is(v, w)) : !all.contains(v))) {
                    what = "not one event has " + key + " '" + v + "': it never happened or is not recorded. Here: "
                            + all.stream().limit(40).collect(java.util.stream.Collectors.joining(" ")) + (all.size() > 40 ? " ..." : "");
                    break;
                }
            }
            return nothing(r, opt, json, what);
        }
        for (Event e : found) page.row(() -> Mappings.readable(json ? Json.write(map(e)) : e.text()));
        return 0;
    }

    /** The plain game's agent records less than the mod: that it did not look must not read as "it did not happen". Null when it did look. */
    private static String unseen(Recording r, Map<String, String> opt) {
        if (r.passport == null || !(r.passport.get("records") instanceof String records)) return null;
        String category = opt.get("category"), name = opt.get("name");
        if (category == null && name == null) return null;
        for (String one : records.split(" ")) {
            int dot = one.indexOf('.');
            if (dot > 0 && (category == null || category.equals(one.substring(0, dot))) && (name == null || name.equals(one.substring(dot + 1)))) return null;
        }
        return "not known: this recording is of the side '" + r.passport.get("side") + "', where nobody looks for such events. It records: " + records;
    }

    static Map<String, Object> map(Event e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id);
        m.put("tick", e.tick);
        m.put("frame", e.frame);
        m.put("level", e.level.name());
        m.put("category", e.category);
        m.put("name", e.name);
        m.put("who", e.who);
        m.putAll(e.fields);
        if (!e.links.isEmpty()) m.put("links", e.links.stream().map(Link::toString).toList());
        return m;
    }

    static int track(Recording r, Map<String, String> opt, Page page, boolean json) {
        String[] fields = opt.getOrDefault("fields", "x,feetY,z,vy,fall,hp,ground").split(",");
        for (String f : fields) {
            if (new PlayerTick().get(f) == null) throw new Usage("no field '" + f + "'. Fields: " + String.join(" ", PlayerTick.FIELDS));
        }
        long to = number(opt, "to", Long.MAX_VALUE);
        List<PlayerTick> rows = r.players.subList(r.rowAt(number(opt, "from", Long.MIN_VALUE)), r.players.size())
                .stream().takeWhile(p -> p.tick <= to).toList();
        if (rows.isEmpty()) return nothing(r, opt, json, "no data: these ticks were lost");
        for (PlayerTick p : rows) page.row(() -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tick", p.tick);
            for (String f : fields) m.put(f, p.get(f));
            return json ? Json.write(m) : line(m);
        });
        return 0;
    }

    static boolean hurt(Event e) {
        return e.category.equals("damage") && e.name.equals("hit") && e.who.startsWith("player");
    }

    /** Without --event only the last hit is shown, which must not look like the only one. */
    static List<Event> otherHits(Recording r, Map<String, String> opt, Event shown) {
        return opt.containsKey("event") ? List.of() : r.events.stream().filter(e -> hurt(e) && e != shown).toList();
    }

    static void sayOthers(List<Event> others, Page page) {
        if (others.isEmpty()) return;
        page.row("");
        page.row("this is the last hit on the player; " + others.size() + " earlier, see each with --event:");
        for (Event e : others.subList(Math.max(0, others.size() - 20), others.size())) {
            page.row("  e" + e.id + " t=" + e.tick + " cause=" + e.fields.get("cause") + " by=" + e.fields.get("by") + " dealt=" + e.fields.get("dealt"));
        }
        if (others.size() > 20) page.row("  and " + (others.size() - 20) + " before them, see: bbx events FILE --category damage --name hit --who " + others.get(0).who);
    }

    /** The event named by --event, or the last damage of the player. */
    static Event chosen(Recording r, Map<String, String> opt) {
        long id = number(opt, "event", -1);
        Event e = null;
        for (Event c : r.events) {
            if (id >= 0 ? c.id == id : hurt(c)) e = c;
        }
        if (e == null) {
            throw new Usage(id >= 0 ? "no event e" + id + " in this recording" : "the player took no damage here; choose one with --event");
        }
        return e;
    }

    static int tree(Recording r, Map<String, String> opt, Page page, boolean json, boolean causes) {
        Event e = chosen(r, opt);
        Graph graph = new Graph(r);
        List<Event> others = otherHits(r, opt, e);
        if (json) {
            Map<String, Object> m = graph.json(e, causes);
            if (!others.isEmpty()) m.put("otherHits", others.stream().map(o -> o.id).toList());
            out.println(Mappings.readable(Json.write(m)));
            return 0;
        }
        for (String line : graph.tree(e, causes)) page.row(() -> Mappings.readable(line));
        sayOthers(others, page);
        return 0;
    }

    static int explain(Recording r, Map<String, String> opt, Page page, boolean json) {
        Event e = chosen(r, opt);
        int at = r.rowAt(e.tick);
        List<PlayerTick> before = r.players.subList(Math.max(0, at - 40), Math.min(r.players.size(), at + 3));
        List<String> notes = Notes.around(r, e, at);
        if (json) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("why", new Graph(r).json(e, true));
            m.put("otherHits", otherHits(r, opt, e).stream().map(o -> o.id).toList());
            m.put("notes", notes);
            List<Object> rows = new ArrayList<>();
            for (PlayerTick p : before) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("tick", p.tick);
                for (String f : PlayerTick.FIELDS) row.put(f, p.get(f));
                rows.add(row);
            }
            m.put("ticks", rows);
            out.println(Mappings.readable(Json.write(m)));
            return 0;
        }
        Graph graph = new Graph(r);
        graph.tree(e, true).forEach(line -> page.row(() -> Mappings.readable(line)));
        if ("unknown".equals(e.fields.get("cause")) && e.fields.containsKey("stack")) {
            page.row("called from: " + Mappings.readable(e.fields.get("stack").toString()));
        }
        sayOthers(otherHits(r, opt, e), page);
        if (!notes.isEmpty()) page.row("");
        notes.forEach(n -> page.row("- " + n));
        near(r, graph, e, page);
        page.row("");
        page.row("tick     x         feetY     z         vy       fall    hp  state");
        for (PlayerTick p : before) {
            page.row(String.format(Locale.ROOT, "%-8d %-9.3f %-9.3f %-9.3f %-8.3f %-7.2f %-3d %s%s", p.tick, p.x, p.feetY, p.z, p.vy, p.fall, p.hp,
                    Notes.state(p), p.tick == e.tick ? "   <- e" + e.id : ""));
        }
        return 0;
    }

    /** What happened around, without what has nothing to do with it: spawns and sounds far away, sections of the picture built again. */
    static void near(Recording r, Graph graph, Event e, Page page) {
        Set<Long> linked = graph.linked(e);
        List<Event> near = r.events.stream().filter(c -> Math.abs(c.tick - e.tick) <= 40).toList();
        List<Event> kept = near.stream().filter(c -> linked.contains(c.id) || !farSpawn(r, c) && !"far".equals(c.fields.get("why")) && !(c.level == Level.DEBUG && c.category.equals("render"))).toList();
        int at = Math.max(0, kept.indexOf(e)), from = Math.max(0, Math.min(at - 20, kept.size() - 40)), to = Math.min(kept.size(), from + 40);
        page.row("");
        page.row("events within 40 ticks:");
        for (Event c : kept.subList(from, to)) page.row(() -> "  " + Mappings.readable(Graph.brief(c)) + (c == e ? "   <- this one" : ""));
        if (kept.size() > to - from) page.row("  and " + (kept.size() - to + from) + " more, see: bbx events FILE --from " + (e.tick - 40) + " --to " + (e.tick + 40));
        if (near.size() > kept.size()) page.row("  left out: " + (near.size() - kept.size()) + " spawns more than " + FAR + " blocks from the player, sounds too far to be heard and details of the picture, not linked to this event");
    }

    static final int FAR = 16;
    private static final java.util.regex.Pattern PLACE = java.util.regex.Pattern.compile("\\((-?[\\d.]+),(-?[\\d.]+),(-?[\\d.]+)\\)");

    /** True only when both places are known. */
    private static boolean farSpawn(Recording r, Event c) {
        if (!c.name.equals("spawn") || r.players.isEmpty() || !(c.fields.get("at") instanceof String s)) return false;
        var m = PLACE.matcher(s);
        if (!m.matches()) return false;
        PlayerTick p = r.players.get(Math.min(r.rowAt(c.tick), r.players.size() - 1));
        double dx = Double.parseDouble(m.group(1)) - p.x, dy = Double.parseDouble(m.group(2)) - p.feetY, dz = Double.parseDouble(m.group(3)) - p.z;
        return dx * dx + dy * dy + dz * dz > FAR * FAR;
    }

    static String gap(Event e) {
        Map<String, Object> f = e.fields;
        if (!f.containsKey("detail")) return "some ticks before " + e.tick + " were not recorded because the disk was too slow, see e" + e.id;
        List<String> what = new ArrayList<>();
        String[][] all = {{"ticks", "rows of the player"}, {"frames", "frames"}, {"entities", "ticks of the other entities"}, {"blocks", "changes of blocks"}, {"events", "INFO events"}, {"detail", "DEBUG and TRACE events"}};
        for (String[] kind : all) if (f.get(kind[0]) instanceof Number n && n.longValue() > 0) what.add(f.get(kind[0]) + " " + kind[1]);
        return "the disk was too slow at ticks " + f.get("from") + ".." + f.get("to") + ", lost: " + String.join(", ", what)
                + "; errors, warnings and what hurt the player are kept, see e" + e.id;
    }

    static int check(Recording r, Page page, boolean json) {
        List<String> problems = new ArrayList<>(r.problems);
        for (Event e : r.events) if (e.name.equals("gap")) problems.add(gap(e));
        if (json) out.println(Json.write(Map.of("ok", problems.isEmpty(), "ticks", r.players.size(), "problems", problems)));
        else if (problems.isEmpty()) page.row("ok: " + r.players.size() + " ticks, " + r.events.size() + " events, " + r.segments + " segments, nothing missing");
        else {
            page.row("readable, with problems: " + r.players.size() + " ticks, " + r.events.size() + " events");
            problems.forEach(p -> page.row("- " + p));
        }
        return problems.isEmpty() ? 0 : 3;
    }
}
