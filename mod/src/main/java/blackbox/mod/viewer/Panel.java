package blackbox.mod.viewer;

import blackbox.core.Event;
import blackbox.core.PlayerLook;
import blackbox.core.PlayerTick;
import blackbox.mod.Words;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What {@code bbx state} says of the tick on the screen: numbers of the player, those that have changed in another colour, and the events. */
final class Panel extends DrawContext {
    static final int RIGHT = 216;
    private static final int LINE = 10, WIDE = 208, PLAIN = 0xE0E0E0, NEW = 0xFFE060, DIM = 0xA0A0A0, LINK = 0x80C0FF;

    /** A line that does something when it is clicked. */
    private record Row(String text, int colour, Runnable click) {
    }

    private final Viewer viewer;
    private final Happenings happenings;
    private List<Row> rows = List.of();
    private int top, scrolled, room;
    private Event chosen;

    Panel(Viewer viewer, Happenings happenings) {
        this.viewer = viewer;
        this.happenings = happenings;
    }

    // ---- what it says

    /** Name and value, as text. */
    List<String[]> numbers(long tick) {
        List<String[]> all = new ArrayList<>();
        PlayerTick p = viewer.track.empty() ? null : viewer.track.at(tick);
        if (p == null) return all;
        PlayerTick before = viewer.track.at(Math.max(viewer.first, tick - 1));
        double dx = p.x - before.x, dy = p.y - before.y, dz = p.z - before.z;
        all.add(new String[]{"place", String.format(Locale.ROOT, "%.3f %.3f %.3f", p.x, p.feetY, p.z)});
        all.add(new String[]{"speed", String.format(Locale.ROOT, "%.2f", Math.sqrt(dx * dx + dy * dy + dz * dz) * 20)});
        all.add(new String[]{"look", String.format(Locale.ROOT, "%.1f %.1f", p.yaw, p.pitch)});
        all.add(new String[]{"health", String.valueOf(p.hp)});
        all.add(new String[]{"fall", String.format(Locale.ROOT, "%.2f", p.fall)});
        if (p.air < 300 || before.air < 300) all.add(new String[]{"air", String.valueOf(p.air)});
        if (p.fire > 0 || before.fire > 0) all.add(new String[]{"fire", String.valueOf(Math.max(0, p.fire))});
        StringBuilder is = new StringBuilder();
        boolean[] on = {p.ground, p.wet, p.ladder, p.jump, p.sneak, p.hitWall, p.riding};
        String[] names = {"ground", "wet", "ladder", "jump", "sneak", "wall", "riding"};
        for (int i = 0; i < on.length; i++) if (on[i]) is.append(is.isEmpty() ? "" : ", ").append(Words.get("blackbox.view.is." + names[i]));
        all.add(new String[]{"is", is.isEmpty() ? Words.get("blackbox.view.is.air") : is.toString()});
        PlayerLook look = viewer.track.look(tick);
        String hand = look == null ? null : Stacks.words(look.look).get("hand");
        all.add(new String[]{"hand", hand == null ? "-" : hand.replace("minecraft:", "")});
        return all;
    }

    /** Nothing is chosen any more when one goes to another tick. */
    private void read(TextRenderer font) {
        long tick = viewer.shown();
        if (chosen != null && chosen.tick != tick) chosen = null;
        List<Row> all = new ArrayList<>();
        List<String[]> now = numbers(tick), before = numbers(tick - 1);
        for (String[] n : now) {
            boolean same = before.stream().anyMatch(b -> b[0].equals(n[0]) && b[1].equals(n[1]));
            all.add(new Row(Words.get("blackbox.view.n." + n[0]) + " " + n[1], same ? PLAIN : NEW, null));
        }
        all.add(new Row("", 0, null));
        if (chosen == null) events(all, tick);
        else one(all, font);
        rows = all;
    }

    private void events(List<Row> all, long tick) {
        List<Event> events = happenings.at(tick);
        all.add(new Row(Words.get(events.isEmpty() ? "blackbox.view.events.none" : "blackbox.view.events", events.size()), DIM, null));
        for (Event e : events) all.add(new Row(Happenings.tell(e), PLAIN, () -> choose(e)));
    }

    private void one(List<Row> all, TextRenderer font) {
        all.add(new Row("< " + Words.get("blackbox.view.events.all"), LINK, () -> choose(null)));
        for (String line : wrap(font, Happenings.tell(chosen), WIDE - 8)) all.add(new Row(line, PLAIN, null));
        List<Happenings.Cause> causes = happenings.causes(chosen);
        all.add(new Row(Words.get(causes.isEmpty() ? chosen.category.equals("input") ? "blackbox.view.cause.pressed" : "blackbox.view.cause.none" : "blackbox.view.cause"), DIM, null));
        for (Happenings.Cause c : causes) {
            if (c.event() == null) all.add(new Row(c.unknown(), DIM, null));
            else all.add(new Row(c.event().tick + "  " + Happenings.tell(c.event()), LINK, () -> choose(c.event())));
        }
        all.add(new Row("", 0, null));
        for (String d : Happenings.details(chosen)) all.add(new Row(d, DIM, null));
    }

    static String cut(TextRenderer font, String text, int wide) {
        if (font.getWidth(text) <= wide) return text;
        while (text.length() > 1 && font.getWidth(text + "...") > wide) text = text.substring(0, text.length() - 1);
        return text + "...";
    }

    static List<String> wrap(TextRenderer font, String text, int wide) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && font.getWidth(line + " " + word) > wide) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        lines.add(line.toString());
        return lines;
    }

    /** Goes to its tick. Null shows all of them again. */
    void choose(Event e) {
        if (e != null && e.tick != viewer.shown()) {
            viewer.play(false);
            viewer.go(e.tick);
            viewer.now(); // or the one that is chosen would belong to another tick
        }
        chosen = e;
        scrolled = 0;
    }

    Event chosen() {
        return chosen;
    }

    List<Happenings.Cause> causes() {
        return chosen == null ? List.of() : happenings.causes(chosen);
    }

    /** For tests: the first tick from there on at which the player was hurt. */
    long damaged(long from) {
        for (long t = from; t <= viewer.last; t++) for (Event e : happenings.at(t)) if (e.who.startsWith("player") && e.name.equals("hit")) return t;
        return from;
    }

    List<Event> events() {
        return happenings.at(viewer.shown());
    }

    // ---- on the screen

    void draw(TextRenderer font, int top, int bottom, int mouseX, int mouseY) {
        read(font);
        this.top = top;
        int numbers = 0;
        while (numbers < rows.size() && !rows.get(numbers).text().isEmpty()) numbers++;
        room = Math.max(4, (bottom - top) / LINE);
        int fixed = numbers + 2, under = rows.size() - fixed; // the numbers and the heading stay, the rest scrolls
        scrolled = Math.max(0, Math.min(scrolled, under - (room - fixed)));
        int shown = Math.min(rows.size(), room);
        fill(4, top - 3, 8 + WIDE, top + shown * LINE + 1, 0xA0000000);
        for (int i = 0; i < shown; i++) {
            Row row = row(i, fixed);
            if (row == null) continue;
            String text = cut(font, row.text(), WIDE - 6);
            boolean over = row.click() != null && at(mouseX, mouseY) == i;
            drawTextWithShadow(font, text, 8, top + i * LINE, over ? 0xFFFFFF : row.colour());
        }
    }

    private Row row(int i, int fixed) {
        int n = i < fixed ? i : i + scrolled;
        return n < rows.size() ? rows.get(n) : null;
    }

    private int at(int x, int y) {
        return x < 4 || x > 8 + WIDE || y < top || y >= top + Math.min(rows.size(), room) * LINE ? -1 : (y - top) / LINE;
    }

    private int fixed() {
        int numbers = 0;
        while (numbers < rows.size() && !rows.get(numbers).text().isEmpty()) numbers++;
        return numbers + 2;
    }

    /** False when it is not on the panel. */
    boolean clicked(int x, int y) {
        int i = at(x, y);
        if (i < 0) return false;
        Row row = row(i, fixed());
        if (row != null && row.click() != null) row.click().run();
        return true;
    }

    boolean over(int x, int y) {
        return at(x, y) >= 0;
    }

    void scroll(int lines) {
        scrolled += lines;
    }

    static void copy(String text) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        } catch (IllegalStateException | java.awt.HeadlessException e) { // another program holds it
            Viewer.LOG.info("The clipboard is busy: {}", text);
        }
    }
}
