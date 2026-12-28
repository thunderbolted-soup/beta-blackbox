package blackbox.mod.viewer;

import blackbox.mod.Config;
import blackbox.mod.Words;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The bar under a recording. A drag beside it turns the camera, the keys of walking fly it. */
public final class ViewerScreen extends Screen {
    private static final int BAR = 46, BACK = 1, PLAY = 2, STEP = 3, SLOWER = 4, FASTER = 5, VIEW = 6, LEAVE = 7, NUMBERS = 8, LAYERS = 9, BEFORE = 10, AFTER = 11, LAYER = 20;
    /** Where the buttons under the clock begin, and what is under them. */
    private static final int TOP = 29, UNDER = TOP + 26;
    /** Narrower than this and the buttons of the bar would lie on each other; the list of layers is this wide. */
    private static final int NARROW = 400, LIST = 142;
    private int speedAt;
    /** So many chunks still to come are worth a word. */
    private static final int MANY = 40;

    private final Viewer viewer;
    /** The name of the recording, for whoever is asked about it. */
    private final String file;
    private final Panel panel;
    private final Marks marks;
    /** Kept for the next recording. */
    private static boolean numbers;
    private long copied;
    /** The list of layers is open. */
    private boolean choosing;
    private final List<ButtonWidget> layers = new ArrayList<>();
    private ButtonWidget play, look;
    private boolean turning, seeking, hidden;
    private int grabX, grabY;
    /** Where the mouse was pressed on a mark: the bar follows it only when it goes away from there. */
    private int held = -1;
    private long lastFrame;
    private String named;
    private Inside inside;
    /** How far the mouse went since it was pressed, and when that was: a short one that goes hardly anywhere is a click. */
    private int dragged, pressedX, pressedY;
    private long pressed;

    ViewerScreen(Viewer viewer, Happenings happenings, Marks marks, String file) {
        this.marks = marks;
        this.viewer = viewer;
        this.file = file;
        panel = new Panel(viewer, happenings);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void init() {
        int y = height - 24, x = 6;
        // a window of 640x480 is only 320 points wide: everything stands closer there
        boolean narrow = width < NARROW;
        int leave = narrow ? 40 : 60;
        buttons.add(button(BACK, x, 20, "<"));
        buttons.add(play = button(PLAY, x += 22, narrow ? 42 : 50, ""));
        buttons.add(button(STEP, x += narrow ? 44 : 52, 20, ">"));
        buttons.add(button(SLOWER, x += narrow ? 24 : 28, 20, "-"));
        buttons.add(button(FASTER, x + (narrow ? 54 : 72), 20, "+"));
        speedAt = x + (narrow ? 37 : 46);
        if (width >= 420) {
            buttons.add(button(BEFORE, x + 95, 20, "|<"));
            buttons.add(button(AFTER, x + 117, 20, ">|"));
        }
        int from = narrow ? x + 54 + 24 : width - 6 - leave - 4 - 110;
        buttons.add(look = button(VIEW, from, width - 6 - leave - 4 - from, ""));
        buttons.add(button(LEAVE, width - 6 - leave, leave, Words.get("blackbox.view.leave")));
        String text = Words.get("blackbox.view.numbers");
        buttons.add(new ButtonWidget(NUMBERS, 4, TOP, textRenderer.getWidth(text) + 12, 20, text));
        int x1 = 4 + textRenderer.getWidth(text) + 16;
        text = Words.get("blackbox.view.layers");
        buttons.add(new ButtonWidget(LAYERS, x1, TOP, textRenderer.getWidth(text) + 12, 20, text));
        layers.clear();
        for (Layers.Layer l : Layers.Layer.values()) {
            ButtonWidget b = new ButtonWidget(LAYER + l.ordinal(), width - 142, TOP + l.ordinal() * 20, 136, 20, "");
            buttons.add(b);
            layers.add(b);
        }
        lastFrame = System.nanoTime();
    }

    private ButtonWidget button(int id, int x, int wide, String text) {
        return new ButtonWidget(id, x, height - 24, wide, 20, text);
    }

    // ---- drawing

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        try {
            paint(mouseX, mouseY, delta);
        } catch (RuntimeException | LinkageError e) {
            viewer.tidy();
            viewer.fail(e);
        }
    }

    @Override
    public void onKeyboardEvent() {
        try {
            super.onKeyboardEvent();
        } catch (RuntimeException | LinkageError e) {
            viewer.fail(e);
        }
    }

    /** Text over the picture of the world, whatever is behind it. */
    private void label(String text, int x, int y, int colour) {
        fill(x - 2, y - 2, x + textRenderer.getWidth(text) + 2, y + 9, 0x90000000);
        drawTextWithShadow(textRenderer, text, x, y, colour);
    }

    private void paint(int mouseX, int mouseY, float delta) {
        move();
        if (hidden) return;
        minecraft.gameRenderer.setupHudRender(); // the game does it with the hotbar, which is not drawn here
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        int top = height - BAR;
        fill(0, top, width, height, 0xB0000000);
        int from = 6, to = width - 6, line = top + 8;
        fill(from, line, to, line + 4, 0xFF555555);
        for (long[] h : viewer.holes()) fill(place(h[0]), line, Math.max(place(h[0]) + 1, place(h[1])), line + 4, 0xFF101010);
        int at = place(viewer.time());
        fill(from, line, at, line + 4, 0xFFFFFFFF);
        for (long[] h : viewer.holes()) if (h[0] < viewer.time()) fill(place(h[0]), line + 1, Math.min(at, place(h[1])), line + 3, 0xFF101010);
        for (Marks.Mark m : marks.all) fill(place(m.tick()) - 1, line - 5, place(m.tick()) + 1, line + 4, m.kind().colour);
        fill(at - 2, line - 3, at + 2, line + 7, 0xFFFFFFFF);
        play.text = Words.get(viewer.playing ? "blackbox.view.pause" : "blackbox.view.play");
        look.text = Words.get("blackbox.view." + viewer.view.name().toLowerCase(Locale.ROOT));
        for (Layers.Layer l : Layers.Layer.values()) {
            ButtonWidget b = layers.get(l.ordinal());
            b.visible = b.active = choosing;
            b.text = (Layers.ON.contains(l) ? "[x] " : "[ ] ") + Words.get("blackbox.view.layer." + l.name().toLowerCase(Locale.ROOT));
        }
        super.render(mouseX, mouseY, delta);
        drawCenteredTextWithShadow(textRenderer, speed(viewer.speed), speedAt, height - 18, 0xFFFFFF);

        String clock = clock(viewer.time() - viewer.first) + " / " + clock(viewer.last - viewer.first);
        label(clock, 6, 5, 0xFFFFFF);
        boolean said = System.nanoTime() - copied < 2_000_000_000L && copied != 0;
        String second = said ? Words.get("blackbox.view.copied", question()) : Words.get("blackbox.view.tick", viewer.shown()) + (viewer.guessed() ? ", " + Words.get("blackbox.view.guessed") : "");
        label(second, 6, 17, onTick(mouseX, mouseY) ? 0xFFFFFF : 0xD0D0D0);
        if (numbers && !covered()) panel.draw(textRenderer, UNDER, top - 4, mouseX, mouseY);
        String hint = Words.get(viewer.view == Viewer.View.FREE ? "blackbox.view.hint.fly" : "blackbox.view.hint.look");
        if (Config.MAIN.viewerHints) {
            // beside the clock and the tick, in two lines when one is not enough
            int whole = textRenderer.getWidth(hint);
            if (width - 6 - whole > 14 + textRenderer.getWidth(clock)) label(hint, width - 6 - whole, 5, 0xD0D0D0);
            else {
                List<String> lines = Panel.wrap(textRenderer, hint, width - 20 - Math.max(textRenderer.getWidth(clock), textRenderer.getWidth(second)));
                if (lines.size() == 2) for (int i = 0; i < 2; i++) label(lines.get(i), width - 6 - textRenderer.getWidth(lines.get(i)), 5 + i * 12, 0xD0D0D0);
            }
        }
        if (over(mouseX, mouseY).isEmpty()) name(mouseX, mouseY);
        if (inside != null && !inside.there()) inside = null;
        if (inside != null && !choosing) inside.draw(minecraft, width);
        if (!covered()) said(mouseX, mouseY, top);
        silent(top);
        long[] hole = viewer.hole();
        String trouble = hole != null ? Words.get("blackbox.view.hole", clock(hole[0] - viewer.first), clock(hole[1] + 1 - viewer.first)) : !viewer.known() ? Words.get("blackbox.view.unknown") : viewer.waiting() > MANY ? Words.get("blackbox.view.loading", viewer.waiting())
                : !viewer.missing().isEmpty() ? Words.get("blackbox.view.missing", String.join(", ", viewer.missing()))
                : viewer.strangers().isEmpty() ? viewer.damage() == 0 ? null : Words.get("blackbox.view.damaged", viewer.damage()) : Words.get("blackbox.view.strangers", String.join(", ", viewer.strangers()));
        if (hint(mouseX, mouseY, top) || trouble == null) return;
        int room = room();
        trouble = Panel.cut(textRenderer, trouble, room);
        label(trouble, width - 6 - room / 2 - textRenderer.getWidth(trouble) / 2, top - 12, 0xFFE080);
    }

    /** Of a tick on the bar. */
    private int place(double tick) {
        return 6 + (int) ((width - 12) * (tick - viewer.first) / Math.max(1, viewer.last - viewer.first));
    }

    /** The marks under the mouse, the most important first. */
    private List<Marks.Mark> over(int x, int y) {
        List<Marks.Mark> there = new ArrayList<>();
        if (y < height - BAR || y >= height - 26) return there;
        for (Marks.Mark m : marks.all) if (Math.abs(place(m.tick()) - x) <= 2) there.add(m);
        there.sort(java.util.Comparator.comparing(Marks.Mark::kind).thenComparing(m -> Math.abs(place(m.tick()) - x)));
        return there;
    }

    /** What a mark or a button stands for. */
    private boolean hint(int x, int y, int top) {
        List<String> lines = new ArrayList<>();
        List<Marks.Mark> there = over(x, y);
        for (Marks.Mark m : there) if (lines.size() < 4) lines.add(clock(m.tick() - viewer.first) + "  " + m.words());
        if (there.size() > lines.size()) lines.add(Words.get("blackbox.view.marks.more", there.size() - lines.size()));
        for (Object o : buttons) if (o instanceof ButtonWidget b && (b.id == BEFORE || b.id == AFTER) && b.isMouseOver(minecraft, x, y)) lines.add(Words.get(b.id == BEFORE ? "blackbox.view.marks.before" : "blackbox.view.marks.after"));
        for (int i = 0; i < lines.size(); i++) {
            String line = Panel.cut(textRenderer, lines.get(i), width - 16);
            int wide = textRenderer.getWidth(line);
            label(line, Math.max(6, Math.min(width - 8 - wide, x - wide / 2)), top - 12 - (lines.size() - 1 - i) * 11, there.isEmpty() ? 0xFFFFFF : i < there.size() ? there.get(i).kind().colour & 0xFFFFFF : 0xFFFFFF);
        }
        return !lines.isEmpty();
    }

    private void toMark(boolean forward) {
        Marks.Mark m = marks.next(viewer.shown(), forward);
        if (m != null) toMark(m);
    }

    private void toMark(Marks.Mark m) {
        viewer.play(false);
        viewer.go(m.tick());
    }

    /** In a narrow window what has been opened on the right lies over the numbers: they wait until it is closed. */
    private boolean covered() {
        return width - LIST < Panel.RIGHT && (choosing || inside != null);
    }

    /** What the panel on the left leaves to the lines over the bar. */
    private int room() {
        return width - 12 - (numbers ? Panel.RIGHT : 0);
    }

    private void said(int mouseX, int mouseY, int top) {
        if (Layers.ON.isEmpty()) return;
        List<String> said = new ArrayList<>();
        for (String s : viewer.said(mouseX * 2.0 / width - 1, 1 - mouseY * 2.0 / height)) said.addAll(Panel.wrap(textRenderer, s, room()));
        for (int i = 0; i < said.size(); i++) label(said.get(i), 6 + (numbers ? Panel.RIGHT : 0), top - 24 - (said.size() - 1 - i) * 11, 0x80E0FF);
    }

    /** Over the one under the mouse, and when there is nobody, over the one the camera looks at. */
    private void name(int mouseX, int mouseY) {
        Viewer.Pointed p = turning || mouseY >= height - BAR ? null : viewer.pointed(mouseX * 2.0 / width - 1, 1 - mouseY * 2.0 / height);
        if (p == null) p = viewer.pointed(0, 0);
        named = p == null ? null : p.who();
        if (p == null) return;
        int wide = textRenderer.getWidth(p.who()) / 2 + 2;
        int x = (int) Math.max(wide, Math.min(width - wide, (p.x() + 1) / 2 * width)), y = (int) Math.max(UNDER, Math.min(height - BAR - 12, (1 - p.y()) / 2 * height - 10));
        fill(x - wide, y - 2, x + wide, y + 9, 0x80000000);
        drawCenteredTextWithShadow(textRenderer, p.who(), x, y, 0xFFFFFF);
    }

    /** As many of the same kind are shown where they are; more of them would hide the picture and are only counted. */
    private static final int APART = 3;

    /** Sounds that the game could not play, where they should have come from. */
    private void silent(int top) {
        List<Echo.Heard> all = viewer.echo.silent(viewer.shown());
        int line = 0, soundless = viewer.echo.soundless();
        if (soundless > 0) aside(Words.get("blackbox.view.silent.all", soundless), line++);
        java.util.Map<Object, Integer> count = new java.util.TreeMap<>(java.util.Comparator.comparing(String::valueOf));
        for (Echo.Heard h : all) count.merge(h.event().fields.get("why"), 1, Integer::sum);
        if (soundless > 0) count.remove("no_file");
        for (var c : count.entrySet()) if (c.getValue() > APART) aside(Words.get("blackbox.view.silent." + c.getKey()) + ": " + c.getValue(), line++);
        for (Echo.Heard h : all) {
            if (count.getOrDefault(h.event().fields.get("why"), APART + 1) > APART) continue;
            String text = "(x) " + h.name() + ": " + Words.get("blackbox.view.silent." + h.event().fields.get("why"));
            int wide = textRenderer.getWidth(text);
            double[] at = h.at() == null ? null : viewer.project(h.at());
            boolean there = at != null && Math.abs(at[0]) < 1 && Math.abs(at[1]) < 1;
            int x = there ? (int) ((at[0] + 1) / 2 * width) - wide / 2 : width - 8 - wide, y = there ? (int) ((1 - at[1]) / 2 * height) : UNDER + 12 * line++;
            label(text, Math.max(6, Math.min(width - 8 - wide, x)), Math.max(UNDER, Math.min(top - 24, y)), 0xFF9060);
        }
    }

    private void aside(String text, int line) {
        String said = Panel.cut(textRenderer, "(x) " + text, width - 16);
        label(said, width - 8 - textRenderer.getWidth(said), UNDER + 12 * line, 0xFF9060);
    }

    static String speed(float speed) {
        return (speed >= 1 ? String.valueOf((int) speed) : String.valueOf(speed)) + "x";
    }

    static String clock(double ticks) {
        long tenths = Math.round(ticks / 2);
        return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }

    /** Every frame, so that the camera is smooth: ticks are too seldom. */
    private void move() {
        long now = System.nanoTime();
        double passed = Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (seeking && held >= 0 && Math.abs(Mouse.getX() - held) > 4 * minecraft.displayWidth / width) held = -1;
        viewer.dragged = seeking;
        if (seeking && held < 0) seek(Mouse.getX());
        if (turning) {
            float s = minecraft.options.mouseSensitivity * 0.6F + 0.2F, by = s * s * s * 8 * 0.15F;
            int dx = Mouse.getDX(), dy = Mouse.getDY();
            dragged += Math.abs(dx) + Math.abs(dy);
            if (dx != 0 || dy != 0) viewer.turn(dx * by, -dy * by * (minecraft.options.invertYMouse ? -1 : 1));
        }
        double far = passed * Config.MAIN.cameraSpeed * (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) ? 4 : 1);
        double right = held(minecraft.options.rightKey.code) - held(minecraft.options.leftKey.code);
        double up = held(minecraft.options.jumpKey.code) - held(minecraft.options.sneakKey.code);
        double ahead = held(minecraft.options.forwardKey.code) - held(minecraft.options.backKey.code);
        if (right != 0 || up != 0 || ahead != 0) viewer.fly(right * far, up * far, ahead * far);
    }

    private static int held(int key) {
        return key > 0 && Keyboard.isKeyDown(key) ? 1 : 0;
    }

    private void seek(int mouseX) {
        double x = (double) mouseX * width / minecraft.displayWidth;
        viewer.go(Math.rint(viewer.first + (x - 6) / (width - 12) * (viewer.last - viewer.first)));
    }

    // ---- keys and buttons

    @Override
    protected void buttonClicked(ButtonWidget button) {
        switch (button.id) {
            case BACK -> viewer.step(-1);
            case PLAY -> viewer.play(!viewer.playing);
            case STEP -> viewer.step(1);
            case SLOWER -> viewer.faster(-1);
            case FASTER -> viewer.faster(1);
            case VIEW -> viewer.look(Viewer.View.values()[(viewer.view.ordinal() + 1) % 3]);
            case LEAVE -> leave();
            case BEFORE -> toMark(false);
            case AFTER -> toMark(true);
            case NUMBERS -> numbers = !numbers;
            case LAYERS -> {
                choosing = !choosing;
                for (ButtonWidget b : layers) b.visible = b.active = choosing; // they can be clicked before the next frame
            }
            default -> {
                if (button.id < LAYER || !choosing) return;
                Layers.Layer l = Layers.Layer.values()[button.id - LAYER];
                if (!Layers.ON.remove(l)) Layers.ON.add(l);
            }
        }
    }

    private void leave() {
        release();
        viewer.close();
    }

    @Override
    protected void keyPressed(char character, int key) {
        switch (key) {
            case Keyboard.KEY_ESCAPE -> {
                if (inside == null) leave();
                inside = null;
            }
            case Keyboard.KEY_P, Keyboard.KEY_RETURN -> viewer.play(!viewer.playing);
            case Keyboard.KEY_LEFT -> viewer.step(-1);
            case Keyboard.KEY_RIGHT -> viewer.step(1);
            case Keyboard.KEY_UP -> viewer.faster(1);
            case Keyboard.KEY_DOWN -> viewer.faster(-1);
            case Keyboard.KEY_PRIOR -> toMark(false);
            case Keyboard.KEY_NEXT -> toMark(true);
            case Keyboard.KEY_I -> numbers = !numbers;
            case Keyboard.KEY_F1 -> hide(!hidden);
            case Keyboard.KEY_F5 -> viewer.look(Viewer.View.values()[(viewer.view.ordinal() + 1) % 3]);
            default -> {
            }
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (!hidden && onTick(x, y)) {
            Panel.copy(question());
            copied = System.nanoTime();
            return;
        }
        for (Object b : buttons) if (!hidden && ((ButtonWidget) b).visible && y < height - BAR && ((ButtonWidget) b).isMouseOver(minecraft, x, y)) {
            super.mouseClicked(x, y, button);
            return;
        }
        if (!hidden && numbers && !covered() && panel.clicked(x, y)) return;
        if (hidden || y < height - BAR) {
            turning = true;
            dragged = 0;
            pressed = System.nanoTime();
            pressedX = x; // while the mouse is held by the game, it says where it is no more
            pressedY = y;
            grabX = Mouse.getX();
            grabY = Mouse.getY();
            if (Display.isActive()) Mouse.setGrabbed(true); // or it would be taken from another program
            Mouse.getDX(); // what came before does not count
            Mouse.getDY();
        } else if (y < height - 26) {
            List<Marks.Mark> there = over(x, y);
            seeking = true;
            held = there.isEmpty() ? -1 : Mouse.getX();
            if (!there.isEmpty()) toMark(there.get(0)); // not a tick beside it, unless the mouse goes on
        } else {
            super.mouseClicked(x, y, button);
        }
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        if (button < 0) return; // only moved
        if (turning && (dragged < 3 || dragged < 30 && System.nanoTime() - pressed < 250_000_000)) inside = viewer.inside(pressedX * 2.0 / width - 1, 1 - pressedY * 2.0 / height);
        super.mouseReleased(x, y, button);
        release();
    }

    private boolean onTick(int x, int y) {
        return y >= 15 && y < 27 && x < 10 + textRenderer.getWidth(Words.get("blackbox.view.tick", viewer.shown()));
    }

    /** What an agent needs to look at the same tick: "2026-12-23_11-02-05_key.bbx --tick 1234". */
    private String question() {
        return file + " --tick " + viewer.shown();
    }

    @Override
    public void onMouseEvent() {
        try {
            int wheel = Mouse.getEventDWheel();
            if (wheel != 0 && numbers) panel.scroll(wheel > 0 ? -3 : 3);
            super.onMouseEvent();
        } catch (RuntimeException | LinkageError e) {
            viewer.fail(e);
        }
    }

    private void release() {
        seeking = false;
        if (!turning) return;
        turning = false;
        if (!Mouse.isGrabbed()) return;
        Mouse.setGrabbed(false);
        Mouse.setCursorPosition(grabX, grabY);
    }

    @Override
    public void removed() {
        release();
    }

    // ---- for tests

    /** What a scenario may ask for without a mouse: view, x, y, z, yaw, pitch; or a tick; or how many chunks are still to come. */
    public void put(double x, double y, double z, float yaw, float pitch) {
        viewer.put(x, y, z, yaw, pitch);
    }

    public void go(long tick) {
        viewer.play(false);
        viewer.go(tick);
    }

    public String numbers() {
        numbers = true;
        StringBuilder s = new StringBuilder();
        for (String[] n : panel.numbers(viewer.shown())) s.append(n[0]).append('=').append(n[1]).append(';');
        return s.toString();
    }

    /** From the last damage of the player back to where it began, cause by cause: "118 player#0: ... < 117 ...". */
    public String chain(long tick) {
        go(panel.damaged(tick));
        viewer.now();
        blackbox.core.Event e = panel.events().stream().filter(x -> x.who.startsWith("player") && x.category.equals("damage") && x.name.equals("hit")).findFirst().orElse(null);
        StringBuilder s = new StringBuilder();
        for (int i = 0; e != null && i < 20; i++) {
            panel.choose(e);
            s.append(i == 0 ? "" : " < ").append(viewer.shown()).append(' ').append(Happenings.tell(e));
            e = panel.causes().stream().map(Happenings.Cause::event).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
        return s.toString();
    }

    public String said() {
        return String.join(" | ", viewer.said(0, 0));
    }

    public String pace() {
        return Pace.worst();
    }

    /** Clicks there, from the middle of the screen -1 to 1, and says what the block holds. */
    public String open(double right, double up) {
        inside = viewer.inside(right, up);
        return inside == null ? null : "opened";
    }

    public String inside() {
        return inside == null ? null : inside.words();
    }

    /** Who is there on the screen, from its middle -1 to 1. */
    public String at(double right, double up) {
        Viewer.Pointed p = viewer.pointed(right, up);
        return p == null ? null : p.who();
    }

    /** Numbers of the sounds that have been played since the last time, those that never began with a !. */
    public String told() {
        return viewer.echo.told();
    }

    public int sounding() {
        return viewer.echo.sounding();
    }

    /** eyes, behind or free. */
    public void look(String view) {
        viewer.look(Viewer.View.valueOf(view.toUpperCase(Locale.ROOT)));
    }

    /** Between two ticks. */
    public void go(double time) {
        viewer.play(false);
        viewer.go(time);
    }

    public int waiting() {
        return viewer.waiting();
    }

    /** Whose name is on the screen. */
    public String named() {
        return named;
    }

    public long shown() {
        return viewer.shown();
    }

    public int waitingNear() {
        return viewer.waitingNear();
    }

    /** What the bar has, by time: tick, kind and words. */
    public String marks() {
        StringBuilder s = new StringBuilder();
        for (Marks.Mark m : marks.all) s.append(m.tick()).append(' ').append(m.kind()).append(' ').append(m.words()).append(" | ");
        return s.toString();
    }

    /** Where a tick is on the bar, in the coordinates of the screen. */
    public int place(long tick) {
        return place((double) tick);
    }

    public long first() {
        return viewer.first;
    }

    public long last() {
        return viewer.last;
    }

    public void close() {
        leave();
    }

    public void hide(boolean on) {
        hidden = minecraft.options.hideHud = on; // the hand goes too, as in the game
    }
}
