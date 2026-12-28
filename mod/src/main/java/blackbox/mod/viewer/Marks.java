package blackbox.mod.viewer;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Recording;
import blackbox.mod.Words;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What on the bar of time is worth going to: when the player was hurt, died, was put elsewhere, when threads met, when somebody saved. */
final class Marks {
    /** The most important first: it is on top of the others, and the recording opens at it. */
    enum Kind {
        DEATH(0xFFFF2020), DAMAGE(0xFFFF7060), JUMP(0xFFC070FF), RACE(0xFFFFD040), SAVE(0xFF50D0FF);

        final int colour;

        Kind(int colour) {
            this.colour = colour;
        }
    }

    /** @param event null when an old recording only says that there was a save, and why */
    record Mark(long tick, Kind kind, Event event, String reason) {
        String words() {
            return kind == Kind.SAVE ? Words.get("blackbox.view.saved", reasons(reason)) : Happenings.tell(event);
        }
    }

    /** One second and a half apart the same damage is one thing for whoever goes from mark to mark: burning hurts again and again. */
    private static final int APART = 30;
    private static final Pattern SCREEN = Pattern.compile("t(\\d+)_([a-z+]+)\\.png");

    /** By time, and at the same tick the most important last. */
    final List<Mark> all = new ArrayList<>();
    private final String reason;

    Marks(Recording recording) {
        for (Event e : recording.events) {
            Kind kind = kind(e);
            if (kind != null) all.add(new Mark(e.tick, kind, e, String.valueOf(e.fields.get("reason"))));
        }
        if (all.stream().noneMatch(m -> m.kind == Kind.SAVE)) for (String s : recording.screens) { // of an older version: it only has the pictures
            Matcher m = SCREEN.matcher(s.substring(s.lastIndexOf('/') + 1));
            if (m.matches()) all.add(new Mark(Long.parseLong(m.group(1)), Kind.SAVE, null, m.group(2)));
        }
        long first = recording.firstTick(), last = recording.lastTick();
        all.removeIf(m -> m.tick < first || m.tick > last); // a cause can be older than the recording
        java.util.Set<Long> others = new java.util.HashSet<>();
        for (Mark m : all) if (m.kind != Kind.SAVE) others.add(m.tick);
        all.removeIf(m -> m.kind == Kind.SAVE && others.contains(m.tick) && !m.reason.contains("key")); // saved because of what has its own mark there
        all.sort(Comparator.comparingLong(Mark::tick).thenComparing(Comparator.comparing(Mark::kind).reversed()));
        reason = recording.manifest == null ? "" : String.valueOf(recording.manifest.get("reason"));
    }

    private static Kind kind(Event e) {
        boolean player = e.who != null && e.who.startsWith("player");
        return switch (e.category) {
            case "damage" -> !player ? null : e.name.equals("death") ? Kind.DEATH : e.name.equals("hit") || e.name.equals("unexplained") ? Kind.DAMAGE : null;
            case "move" -> player && e.level.ordinal() <= Level.WARN.ordinal() ? Kind.JUMP : null;
            case "system" -> e.name.equals("thread_violation") ? Kind.RACE : e.name.equals("save") ? Kind.SAVE : null;
            default -> null;
        };
    }

    static String reasons(String reason) {
        List<String> why = new ArrayList<>();
        for (String r : reason.split("\\+")) {
            String said = Words.get("blackbox.reason." + r);
            why.add(said.startsWith("blackbox.") ? r : said);
        }
        return String.join(", ", why);
    }

    /** What the recording was saved for: the last of the most important things it is named after. Null when that is not known. */
    Mark why() {
        List<String> named = List.of(reason.split("\\+"));
        for (Kind kind : Kind.values()) {
            String word = switch (kind) {
                case DEATH -> "death";
                case DAMAGE -> "damage";
                case JUMP -> "jump";
                case RACE -> "thread";
                case SAVE -> "key";
            };
            if (named.contains(word)) for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).kind == kind) return all.get(i);
        }
        return null;
    }

    /** The next one on that side, or null. The same damage again and again counts as one. */
    Mark next(long tick, boolean forward) {
        if (forward) {
            for (int i = 0; i < all.size(); i++) if (all.get(i).tick > tick && begins(i)) return top(i);
            return null;
        }
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).tick < tick && begins(i)) return top(i);
        return null;
    }

    private boolean begins(int i) {
        Mark m = all.get(i);
        if (m.kind != Kind.DAMAGE) return true;
        Object cause = m.event.fields.get("cause");
        for (int j = i - 1; j >= 0 && all.get(j).tick >= m.tick - APART; j--) if (all.get(j).kind == m.kind && java.util.Objects.equals(all.get(j).event.fields.get("cause"), cause)) return false;
        return true;
    }

    private Mark top(int i) {
        while (i + 1 < all.size() && all.get(i + 1).tick == all.get(i).tick) i++;
        return all.get(i);
    }
}
