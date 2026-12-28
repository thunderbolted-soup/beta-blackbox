package blackbox.mod.viewer;

import blackbox.core.Event;
import blackbox.core.Reel;
import blackbox.core.Shelf;
import blackbox.mod.Blackbox;
import blackbox.mod.Words;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.Tessellator;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** What has been saved, newest first: when, how long, how it ended, what it takes. From here one watches it, keeps it, gives it away or deletes it. */
public final class RecordingsScreen extends Screen {
    private static final int WATCH = 1, BACK = 2, KEEP = 3, EXPORT = 4, DELETE = 5, FOLDER = 6;
    /** A row, and the picture in it. */
    private static final int ROW = 40, PICTURE = 64, HIGH = 36, TOP = 22, UNDER = 64;
    private static final int WHITE = 0xFFFFFF, GREY = 0xA0A0A0, DIM = 0x808080, BAD = 0xFF7060, GOOD = 0x80E080, NOTE = 0xFFE080;

    private final Screen back;
    private final List<Shelf.Item> all = new ArrayList<>();
    /** The game that has just been played has something that is not saved: the first row offers it. */
    private boolean unsaved;
    private ButtonWidget watch, keep, export, delete, folder;
    private int selected = -1;
    private Path chosen;
    /** Where the file is being read; not on the game thread, a long one takes seconds. */
    private volatile Object read;
    private Thread reader;
    private Reel.Progress opening;
    private String trouble, saving;
    /** What the button of the folder shows. */
    private Path shown;
    /** In points of the screen: how far the list is moved up, and where the mouse holds it. */
    private double scrolled;
    private int grabbed = -1;
    private boolean bar;
    private int clicked = -1;
    private long clickedAt;

    public RecordingsScreen(Screen back) {
        this.back = back;
    }

    void say(String key) {
        trouble = Words.get(key);
    }

    private static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("blackbox/moments");
    }

    @Override
    @SuppressWarnings("unchecked")
    public void init() {
        list();
        int y = height - 46, x = width / 2 - 154;
        buttons.add(watch = new ButtonWidget(WATCH, x, y, 100, 20, Words.get("blackbox.recordings.watch")));
        buttons.add(keep = new ButtonWidget(KEEP, x + 104, y, 100, 20, ""));
        buttons.add(delete = new ButtonWidget(DELETE, x + 208, y, 100, 20, Words.get("blackbox.recordings.delete")));
        y += 22;
        buttons.add(export = new ButtonWidget(EXPORT, x, y, 100, 20, Words.get("blackbox.recordings.export")));
        buttons.add(folder = new ButtonWidget(FOLDER, x + 104, y, 100, 20, Words.get("blackbox.recordings.folder")));
        buttons.add(new ButtonWidget(BACK, x + 208, y, 100, 20, Words.get(back instanceof Again ? "blackbox.recordings.again" : "blackbox.recordings.back")));
        if (selected >= 0) show(selected);
        ready();
    }

    private void list() {
        all.clear();
        try {
            all.addAll(Shelf.all(folder()));
        } catch (IOException e) {
            Viewer.LOG.warn("The recordings cannot be listed", e);
        }
        unsaved = Blackbox.unsaved();
        selected = rows() == 0 ? -1 : 0;
        if (!unsaved) while (selected >= 0 && selected < all.size() - 1 && all.get(selected).broken != null) selected++;
        for (int i = 0; i < all.size(); i++) if (all.get(i).file.equals(chosen)) selected = i + (unsaved ? 1 : 0); // the window has changed its size, or somebody comes back from it
    }

    private int rows() {
        return all.size() + (unsaved ? 1 : 0);
    }

    /** Null for the game that is not saved, and when there is nothing. */
    private Shelf.Item item(int row) {
        int i = row - (unsaved ? 1 : 0);
        return i >= 0 && i < all.size() ? all.get(i) : null;
    }

    private void ready() {
        Shelf.Item i = item(selected);
        boolean free = reader == null && saving == null;
        watch.active = free && selected >= 0 && (i == null || i.broken == null);
        keep.active = free && i != null && i.broken == null;
        keep.text = Words.get(i != null && i.kept() ? "blackbox.recordings.unkeep" : "blackbox.recordings.keep");
        export.active = keep.active;
        delete.active = free && i != null;
        folder.active = Files.isDirectory(folder());
    }

    // ---- what the buttons do

    private void open(Path file) {
        if (reader != null) return;
        trouble = null;
        chosen = file;
        Reel.Progress progress = opening = new Reel.Progress();
        reader = new Thread(() -> {
            try {
                Reel r = Reel.open(file, progress);
                Object[] all = {r, new Happenings(r.recording), new Marks(r.recording), file.getFileName().toString()};
                if (progress.stop) r.close();
                else read = all;
            } catch (Throwable e) {
                if (!progress.stop) read = e;
            }
        }, "Blackbox opens a recording");
        reader.setDaemon(true);
        reader.start();
    }

    private void watch() {
        if (!watch.active) return;
        Shelf.Item i = item(selected);
        if (i != null) open(i.file);
        else if (Blackbox.saveNow("last")) {
            trouble = null;
            saving = ""; // and it is opened as soon as it is there
            patience = 1200;
        } else trouble = Words.get("blackbox.recordings.notSaved");
    }

    private int patience;

    private void give() {
        Shelf.Item i = item(selected);
        if (reader != null || i == null) return;
        trouble = null;
        opening = new Reel.Progress();
        reader = new Thread(() -> {
            try {
                read = Shelf.export(i);
            } catch (Throwable e) {
                Viewer.LOG.error("{} cannot be made one file", i.name(), e);
                read = Words.get("blackbox.recordings.notExported");
            }
        }, "Blackbox makes one file");
        reader.setDaemon(true);
        reader.start();
    }

    private void ask() {
        Shelf.Item i = item(selected);
        if (i == null) return;
        long frees = 0;
        try {
            frees = Shelf.frees(i);
        } catch (IOException e) { // it says so when it is not deleted
        }
        minecraft.setScreen(new ConfirmScreen(this, Words.get("blackbox.recordings.delete.ask", i.broken != null ? i.name() : when(i.when) + ", " + length(i)),
                Words.get(i.kept() ? "blackbox.recordings.delete.kept" : "blackbox.recordings.delete.frees", size(frees)), Words.get("blackbox.recordings.delete"), Words.get("blackbox.recordings.cancel"), DELETE));
    }

    @Override
    public void confirmed(boolean yes, int id) {
        Shelf.Item i = item(selected);
        if (yes && i != null) try {
            chosen = item(selected + 1) != null ? item(selected + 1).file : item(selected - 1) != null ? item(selected - 1).file : null;
            Shelf.delete(i);
            trouble = Words.get("blackbox.recordings.deleted");
        } catch (IOException e) {
            Viewer.LOG.warn("{} cannot be deleted", i.name(), e);
            chosen = i.file;
            trouble = Words.get("blackbox.recordings.notDeleted");
        }
        minecraft.setScreen(this);
    }

    private void keepIt() {
        Shelf.Item i = item(selected);
        if (i == null) return;
        try {
            Shelf.keep(i, !i.kept());
        } catch (IOException e) {
            Viewer.LOG.warn("{} cannot be marked", i.name(), e);
        }
        ready();
    }

    /** In the window of the system, with the file marked in it. */
    private void look() {
        Shelf.Item i = item(selected);
        Path file = shown != null ? shown : i != null ? i.file : null;
        try {
            if (file != null && System.getProperty("os.name").startsWith("Windows")) new ProcessBuilder("explorer.exe", "/select,", file.toAbsolutePath().normalize().toString()).start();
            else java.awt.Desktop.getDesktop().open((file == null ? folder() : file.getParent()).toFile());
        } catch (IOException | RuntimeException e) {
            trouble = folder().toAbsolutePath().normalize().toString();
        }
    }

    @Override
    public void tick() {
        if (saving == null && reader == null && read == null && unsaved != Blackbox.unsaved()) { // the recorder learns a little later that the world is gone
            list();
            ready();
        }
        if (saving != null) {
            Path made = Blackbox.newest();
            if (made != null || --patience < 0) {
                saving = null;
                list();
                if (made != null) open(made);
                else trouble = Words.get("blackbox.recordings.notSaved");
            }
        }
        Object done = read;
        if (done == null) return;
        read = null;
        reader = null;
        if (done instanceof Path p) {
            shown = p;
            trouble = Words.get("blackbox.recordings.exported", p.getParent().getFileName() + "/" + p.getFileName());
        } else if (done instanceof String s) trouble = s;
        else show(done);
        ready();
    }

    private void show(Object done) {
        try {
            if (done instanceof Throwable t) throw t;
            Object[] all = (Object[]) done;
            Reel reel = (Reel) all[0];
            if (reel.world()) {
                Viewer.open(minecraft, this, reel, (Happenings) all[1], (Marks) all[2], (String) all[3]);
                return;
            }
            String folder = reel.recording.lostFolder;
            trouble = folder != null ? Words.get("blackbox.recordings.noFolder", folder) : Words.get("blackbox.recordings.noWorld");
            reel.close();
        } catch (Throwable t) {
            Viewer.LOG.error("The recording cannot be shown", t);
            trouble = Words.get("blackbox.recordings.broken");
        }
    }

    @Override
    public void removed() {
        if (reader != null) opening.stop = true; // what it reads is not wanted any more
        reader = null;
        read = null;
        saving = null;
        Covers.letGo(minecraft.textureManager);
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active) return;
        switch (button.id) {
            case WATCH -> watch();
            case KEEP -> keepIt();
            case EXPORT -> give();
            case DELETE -> ask();
            case FOLDER -> look();
            default -> minecraft.setScreen(back);
        }
    }

    @Override
    protected void keyPressed(char character, int key) {
        switch (key) {
            case Keyboard.KEY_ESCAPE -> minecraft.setScreen(back);
            case Keyboard.KEY_RETURN -> watch();
            case Keyboard.KEY_DELETE -> {
                if (delete.active) ask();
            }
            case Keyboard.KEY_UP -> choose(selected - 1);
            case Keyboard.KEY_DOWN -> choose(selected + 1);
            default -> {
            }
        }
    }

    // ---- the list

    private int left() {
        return (width - wide()) / 2;
    }

    private int wide() {
        return Math.min(width - 28, 360);
    }

    private int bottom() {
        return height - UNDER;
    }

    private void choose(int row) {
        if (row < 0 || row >= rows() || reader != null || saving != null) return;
        selected = row;
        chosen = item(row) == null ? null : item(row).file;
        shown = null;
        trouble = null;
        show(row);
        ready();
    }

    /** Moves the list so that this row is on the screen. */
    private void show(int row) {
        scrolled = Math.max(Math.min(scrolled, row * ROW), (row + 1) * ROW - (bottom() - TOP - 4));
        within();
    }

    private int most() {
        return Math.max(0, rows() * ROW - (bottom() - TOP - 4));
    }

    private void within() {
        scrolled = Math.max(0, Math.min(most(), scrolled));
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (button != 0 || y < TOP || y >= bottom()) return;
        grabbed = y;
        bar = x > left() + wide() + 2;
        if (x < left() || x >= left() + wide()) return;
        int row = (int) (y - TOP - 2 + scrolled) / ROW;
        if (row >= rows()) return;
        boolean twice = row == clicked && System.currentTimeMillis() - clickedAt < 250;
        choose(row);
        clicked = row;
        clickedAt = System.currentTimeMillis();
        if (twice) watch();
    }

    @Override
    public void onMouseEvent() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrolled -= Integer.signum(wheel) * ROW;
        within();
        super.onMouseEvent();
    }

    // ---- words

    private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm", Locale.ROOT), DAY = new SimpleDateFormat("dd.MM.yyyy", Locale.ROOT);

    private static String when(long millis) {
        long days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate(), LocalDate.now());
        String day = days == 0 ? Words.get("blackbox.recordings.today") : days == 1 ? Words.get("blackbox.recordings.yesterday") : DAY.format(new Date(millis));
        return day + " " + CLOCK.format(new Date(millis));
    }

    private static String length(Shelf.Item i) {
        long seconds = Math.round((i.lastTick - i.firstTick + 1) / 20.0);
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    static String size(long bytes) {
        return bytes < 1 << 20 ? Words.get("blackbox.recordings.kb", Math.max(1, bytes >> 10)) : String.format(Locale.ROOT, bytes < 100L << 20 ? "%.1f " : "%.0f ", bytes / 1048576.0) + Words.get("blackbox.recordings.mb");
    }

    /** How it ended for the player, and the colour of that. Null when nothing befell them. */
    private static String ending(Shelf.Item i, Shelf.Story story) {
        String crash = i.reason.contains("crash") ? Words.get("blackbox.recordings.crashed") : null;
        Event e = story == null ? null : story.end;
        if (e == null) return crash;
        String cause = String.valueOf(e.fields.getOrDefault("cause", "?")), by = String.valueOf(e.fields.getOrDefault("by", "none"));
        if (by.contains("#")) by = by.substring(0, by.indexOf('#'));
        String what = cause + (by.equals("none") || by.equals(cause) ? "" : ", " + by);
        String said = e.name.equals("death") ? Words.get("blackbox.recordings.died", what) : e.name.equals("unexplained") ? Words.get("blackbox.recordings.unexplained")
                : story.hits > 1 ? Words.get("blackbox.recordings.hurts", story.hits, what) : Words.get("blackbox.recordings.hurt", what);
        return crash == null ? said : crash + ". " + said;
    }

    // ---- drawing

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        if (grabbed >= 0) {
            if (!Mouse.isButtonDown(0)) grabbed = -1;
            else {
                scrolled += bar ? (mouseY - grabbed) * (double) (rows() * ROW) / (bottom() - TOP) : grabbed - mouseY;
                grabbed = mouseY;
                within();
            }
        }
        renderBackground();
        fill(0, TOP, width, bottom(), 0x90000000);
        for (int row = Math.max(0, (int) scrolled / ROW); row < rows(); row++) {
            int y = TOP + 2 + row * ROW - (int) scrolled;
            if (y >= bottom()) break;
            row(row, left(), y, mouseX, mouseY);
        }
        ground(0, TOP);
        ground(bottom(), height);
        if (most() > 0) {
            int room = bottom() - TOP, high = Math.max(12, room * room / (rows() * ROW)), y = TOP + (int) ((room - high) * scrolled / most());
            fill(left() + wide() + 4, TOP, left() + wide() + 8, bottom(), 0xFF000000);
            fill(left() + wide() + 4, y, left() + wide() + 8, y + high, 0xFFA0A0A0);
        }
        drawCenteredTextWithShadow(textRenderer, Words.get("blackbox.recordings"), width / 2, 7, WHITE);
        if (rows() == 0) {
            drawCenteredTextWithShadow(textRenderer, Words.get("blackbox.recordings.none"), width / 2, height / 2 - 14, GREY);
            drawCenteredTextWithShadow(textRenderer, Words.get("blackbox.recordings.how"), width / 2, height / 2, GREY);
        }
        String say = saving != null ? Words.get("blackbox.recordings.saving") : reader == null ? trouble : Words.get("blackbox.recordings.opening") + (opening.done > 0 ? " " + (int) (opening.done * 100) + "%" : "");
        if (say != null) drawCenteredTextWithShadow(textRenderer, Panel.cut(textRenderer, say, width - 12), width / 2, bottom() + 5, NOTE);
        super.render(mouseX, mouseY, delta);
    }

    /** The earth of the menus, over the rows that stick out of the list. */
    private void ground(int from, int to) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, minecraft.textureManager.getTextureId("/gui/background.png"));
        GL11.glColor4f(1, 1, 1, 1);
        Tessellator t = Tessellator.INSTANCE;
        t.startQuads();
        t.color(0x404040);
        t.vertex(0, to, 0, 0, to / 32.0);
        t.vertex(width, to, 0, width / 32.0, to / 32.0);
        t.vertex(width, from, 0, width / 32.0, from / 32.0);
        t.vertex(0, from, 0, 0, from / 32.0);
        t.draw();
    }

    private void row(int row, int x, int y, int mouseX, int mouseY) {
        Shelf.Item i = item(row);
        int wide = wide(), text = x + PICTURE + 8, right = x + wide - 4;
        boolean over = mouseX >= x && mouseX < x + wide && mouseY >= Math.max(TOP, y) && mouseY < Math.min(bottom(), y + ROW);
        if (row == selected) {
            fill(x - 2, y, x + wide, y + ROW, 0xFF808080);
            fill(x - 1, y + 1, x + wide - 1, y + ROW - 1, 0xFF000000);
        } else if (over) fill(x - 2, y, x + wide, y + ROW, 0x30FFFFFF);
        Covers.Cover c = i == null || y + ROW <= TOP ? null : Covers.of(i);
        picture(c, x, y + 2);
        if (i == null) {
            drawTextWithShadow(textRenderer, Words.get("blackbox.recordings.last"), text, y + 4, WHITE);
            drawTextWithShadow(textRenderer, Panel.cut(textRenderer, Words.get("blackbox.recordings.last.about"), right - text), text, y + 15, GREY);
            return;
        }
        if (i.broken != null) {
            drawTextWithShadow(textRenderer, Panel.cut(textRenderer, i.name(), right - text), text, y + 4, WHITE);
            drawTextWithShadow(textRenderer, Panel.cut(textRenderer, Words.get("blackbox.recordings.unreadable"), right - text), text, y + 15, BAD);
            drawTextWithShadow(textRenderer, when(i.when) + "  " + size(i.bytes()), text, y + 26, DIM);
            return;
        }
        String length = length(i);
        drawTextWithShadow(textRenderer, when(i.when), text, y + 4, WHITE);
        drawTextWithShadow(textRenderer, length, right - textRenderer.getWidth(length), y + 4, WHITE);
        String ending = ending(i, c == null ? null : c.story);
        if (ending == null) ending = c != null && !c.ready() ? "..." : Words.get("blackbox.recordings.safe");
        boolean bad = c != null && c.story != null && c.story.end != null && c.story.end.name.equals("death") || i.reason.contains("crash");
        drawTextWithShadow(textRenderer, Panel.cut(textRenderer, ending, right - text), text, y + 15, bad ? BAD : 0xD0D0D0);
        String size = size(i.bytes()), kept = i.kept() ? Words.get("blackbox.recordings.kept") : "";
        String why = i.lost > 0 ? Words.get("blackbox.recordings.lost", i.lost) : Words.get("blackbox.recordings.saved", Marks.reasons(i.reason));
        int at = right - textRenderer.getWidth(size);
        drawTextWithShadow(textRenderer, size, at, y + 26, DIM);
        if (!kept.isEmpty()) drawTextWithShadow(textRenderer, kept, at -= textRenderer.getWidth(kept) + 8, y + 26, GOOD);
        drawTextWithShadow(textRenderer, Panel.cut(textRenderer, why, at - 6 - text), text, y + 26, i.lost > 0 ? BAD : DIM);
    }

    private void picture(Covers.Cover c, int x, int y) {
        int texture = c == null ? -1 : Covers.texture(c, minecraft.textureManager);
        if (texture < 0) {
            fill(x, y, x + PICTURE, y + HIGH, 0xFF202020);
            return;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glColor4f(1, 1, 1, 1);
        double u = Covers.WIDE / (double) Covers.SIZE, v = Covers.HIGH / (double) Covers.SIZE;
        Tessellator t = Tessellator.INSTANCE;
        t.startQuads();
        t.vertex(x, y + HIGH, 0, 0, v);
        t.vertex(x + PICTURE, y + HIGH, 0, u, v);
        t.vertex(x + PICTURE, y, 0, u, 0);
        t.vertex(x, y, 0, 0, 0);
        t.draw();
    }

    // ---- for tests

    /** Row by row, as it is on the screen. */
    public String told() {
        StringBuilder s = new StringBuilder();
        for (int row = 0; row < rows(); row++) {
            Shelf.Item i = item(row);
            Covers.Cover c = i == null ? null : Covers.of(i);
            s.append(i == null ? "last game" : i.broken != null ? i.name() + " broken: " + i.broken : i.name() + " " + when(i.when) + " " + length(i) + " " + ending(i, c.story) + " " + size(i.bytes()) + (i.kept() ? " kept" : "") + (i.lost > 0 ? " lost " + i.lost : "")).append(" | ");
        }
        return s.toString();
    }

    public boolean covered() {
        boolean all = true;
        for (Shelf.Item i : this.all) if (i.broken == null) all &= Covers.of(i).ready();
        return all;
    }

    public void pick(int row) {
        choose(row);
    }

    public String trouble() {
        return trouble;
    }
}
