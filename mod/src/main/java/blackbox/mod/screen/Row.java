package blackbox.mod.screen;

import blackbox.mod.Words;
import net.minecraft.client.Minecraft;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** One line of a page: what it is, a comment under it, and at the right the thing to press or to read. */
public abstract class Row extends DrawContext {
    static final int CONTROL = 130, HIGH = 20;

    public final String id;
    private Supplier<String> comment;
    protected TextRenderer text;
    /** Where the control was drawn last, and whether it was at all. */
    public int x, y;
    public boolean shown;

    protected Row(String id) {
        this.id = id;
        this.comment = () -> Words.get("blackbox." + id + ".about");
    }

    /** A comment that depends on something. */
    Row about(Supplier<String> comment) {
        this.comment = comment;
        return this;
    }

    public String label() {
        return Words.get("blackbox." + id);
    }

    public String comment() {
        return comment.get();
    }

    /** What stands at the right. */
    public abstract String value();

    protected abstract void control(Minecraft mc, int mouseX, int mouseY);

    protected void init(TextRenderer text) {
        this.text = text;
    }

    void hide() {
        shown = false;
    }

    void draw(Minecraft mc, int left, int top, int width, int mouseX, int mouseY) {
        x = left + width - CONTROL;
        y = top + 5;
        shown = true;
        drawTextWithShadow(text, label(), left, top + 2, 0xFFFFFF);
        List<String> lines = wrap(comment(), width - CONTROL - 8);
        for (int i = 0; i < Math.min(2, lines.size()); i++) drawTextWithShadow(text, lines.get(i), left, top + 13 + i * 9, 0x909090);
        control(mc, mouseX, mouseY);
    }

    private List<String> wrap(String s, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : s.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (text.getWidth(longer) > width && !line.isEmpty()) {
                lines.add(line);
                line = word;
            } else line = longer;
        }
        lines.add(line);
        return lines;
    }

    protected boolean over(int left, int wide, int mouseX, int mouseY) {
        return shown && mouseX >= left && mouseX < left + wide && mouseY >= y && mouseY < y + HIGH;
    }

    protected void button(Minecraft mc, int left, int wide, String label, boolean active, int mouseX, int mouseY) {
        ButtonWidget b = new ButtonWidget(0, left, y, wide, HIGH, label);
        b.active = active;
        b.render(mc, mouseX, mouseY);
    }

    /** True when the click was for this row. Outside of the list x is -1. */
    boolean click(int mouseX, int mouseY, int button) {
        return false;
    }

    void key(char character, int key) {
    }

    void tick() {
    }

    /** A button that goes through a few words. The right button of the mouse goes back. */
    static final class Choice extends Row {
        private final Supplier<String> value;
        private final IntConsumer turn;

        Choice(String id, Supplier<String> value, IntConsumer turn) {
            super(id);
            this.value = value;
            this.turn = turn;
        }

        @Override
        public String value() {
            return value.get();
        }

        @Override
        protected void control(Minecraft mc, int mouseX, int mouseY) {
            button(mc, x, CONTROL, value(), true, mouseX, mouseY);
        }

        @Override
        boolean click(int mouseX, int mouseY, int button) {
            if (button > 1 || !over(x, CONTROL, mouseX, mouseY)) return false;
            turn.accept(button == 0 ? 1 : -1);
            return true;
        }
    }

    /** Less and more, over round numbers. A number between them, from the file, stays until a button is pressed. */
    static final class Steps extends Row {
        private final double[] steps;
        private final DoubleSupplier get;
        private final DoubleConsumer set;
        private final DoubleFunction<String> show;

        Steps(String id, double[] steps, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> show) {
            super(id);
            this.steps = steps;
            this.get = get;
            this.set = set;
            this.show = show;
        }

        @Override
        public String value() {
            return show.apply(get.getAsDouble());
        }

        /** The next number up or down, or the same at the end. */
        private double next(boolean up) {
            double now = get.getAsDouble();
            if (up) return Arrays.stream(steps).filter(s -> s > now).min().orElse(now);
            return Arrays.stream(steps).filter(s -> s < now).max().orElse(now);
        }

        @Override
        protected void control(Minecraft mc, int mouseX, int mouseY) {
            double now = get.getAsDouble();
            button(mc, x, HIGH, "-", next(false) != now, mouseX, mouseY);
            button(mc, x + CONTROL - HIGH, HIGH, "+", next(true) != now, mouseX, mouseY);
            drawCenteredTextWithShadow(text, value(), x + CONTROL / 2, y + 6, 0xFFFFFF);
        }

        @Override
        boolean click(int mouseX, int mouseY, int button) {
            boolean less = over(x, HIGH, mouseX, mouseY), more = over(x + CONTROL - HIGH, HIGH, mouseX, mouseY);
            if (button != 0 || !less && !more || next(more) == get.getAsDouble()) return false;
            set.accept(next(more));
            return true;
        }
    }

    /** A whole number typed by hand. Nothing typed is -1. */
    static final class Number extends Row {
        private final IntSupplier get;
        private final IntConsumer set;
        private boolean typing;
        private int blink;

        Number(String id, IntSupplier get, IntConsumer set) {
            super(id);
            this.get = get;
            this.set = set;
        }

        @Override
        public String value() {
            return get.getAsInt() < 0 ? "" : String.valueOf(get.getAsInt());
        }

        @Override
        protected void control(Minecraft mc, int mouseX, int mouseY) {
            fill(x, y, x + CONTROL, y + HIGH, typing ? 0xFFFFFFFF : 0xFFA0A0A0);
            fill(x + 1, y + 1, x + CONTROL - 1, y + HIGH - 1, 0xFF000000);
            boolean empty = value().isEmpty();
            String shown = empty && !typing ? Words.get("blackbox.nobody") : value() + (typing && blink / 6 % 2 == 0 ? "_" : "");
            drawTextWithShadow(text, shown, x + 5, y + 6, empty && !typing ? 0x707070 : 0xE0E0E0);
        }

        @Override
        void tick() {
            blink++;
        }

        @Override
        boolean click(int mouseX, int mouseY, int button) {
            typing = over(x, CONTROL, mouseX, mouseY);
            blink = 0;
            return typing;
        }

        @Override
        void key(char character, int key) {
            if (!typing) return;
            String now = value();
            if (key == Keyboard.KEY_BACK && !now.isEmpty()) now = now.substring(0, now.length() - 1);
            else if (key == Keyboard.KEY_RETURN) typing = false;
            else if (character >= '0' && character <= '9' && now.length() < 9) now += character;
            else return;
            set.accept(now.isEmpty() ? -1 : Integer.parseInt(now));
        }
    }

    /** Only to be read. */
    static final class Fact extends Row {
        private final Supplier<String> value;

        Fact(String id, Supplier<String> value) {
            super(id);
            this.value = value;
        }

        @Override
        public String value() {
            return value.get();
        }

        @Override
        protected void control(Minecraft mc, int mouseX, int mouseY) {
            drawTextWithShadow(text, value(), x + CONTROL - text.getWidth(value()), y + 6, 0xFFFFA0);
        }
    }
}
