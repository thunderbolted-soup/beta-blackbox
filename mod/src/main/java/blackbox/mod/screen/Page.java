package blackbox.mod.screen;

import blackbox.mod.Config;
import blackbox.mod.Words;
import net.glasslauncher.mods.gcapi3.impl.screen.ScreenBuilder;
import net.glasslauncher.mods.gcapi3.impl.screen.widget.GlassEntryListWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.Tessellator;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/**
 * A page of the settings. It is a screen of GlassConfigAPI, because ModMenu gets its screens from there, and has its list
 * and its looks. The rows are our own: see docs/adr/0014. What is changed acts at once; the file is
 * written when the page closes, however it closes.
 */
public abstract class Page extends ScreenBuilder {
    private static final int TOP = 32, BOTTOM = 32, ROW = 34, WIDEST = 400, DONE = 0;

    public final List<Row> rows = new ArrayList<>();
    private final Screen back;
    private final String title, about;
    private Rows list;

    protected Page(Screen back, String title, String about) {
        super(back, Config.entry().modContainer(), Config.entry().configCategoryHandler());
        configHandlerBases.clear(); // the library would draw its own rows for them
        this.back = back;
        this.title = title;
        this.about = about;
    }

    protected String about() {
        return Words.get(about);
    }

    /** Buttons beside "Done". */
    protected void more(List<ButtonWidget> buttons) {
    }

    protected void pressed(int button) {
    }

    // ---- the screen

    @Override
    @SuppressWarnings("unchecked")
    public void init() {
        float scrolled = list == null ? 0 : list.getScrollAmount();
        list = new Rows();
        list.setScrollAmount(scrolled);
        buttons.add(new ButtonWidget(DONE, width / 2 - 60, height - 26, 120, 20, Words.get("gui.done")));
        more(buttons);
        for (Row row : rows) row.init(textRenderer);
    }

    @Override
    public void tick() {
        for (Row row : rows) row.tick();
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        for (Row row : rows) row.hide();
        list.render(mouseX, mouseY, delta);
        drawCenteredTextWithShadow(textRenderer, Words.get(title), width / 2, 7, 0xFFFFFF);
        drawCenteredTextWithShadow(textRenderer, about(), width / 2, 19, 0xA0A0A0);
        for (Object button : buttons) ((ButtonWidget) button).render(minecraft, mouseX, mouseY);
    }

    @Override
    public void onMouseEvent() {
        int x = Mouse.getEventX() * width / minecraft.displayWidth, y = height - Mouse.getEventY() * height / minecraft.displayHeight - 1;
        if (Mouse.getEventButtonState()) mouseClicked(x, y, Mouse.getEventButton());
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) list.scroll(-wheel / 120F * ROW);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        boolean inside = y > TOP && y < height - BOTTOM;
        for (Row row : rows) if (row.click(inside ? x : -1, y, button)) click();
        if (inside || button != 0) return;
        for (Object o : buttons.toArray()) {
            ButtonWidget b = (ButtonWidget) o;
            if (!b.isMouseOver(minecraft, x, y)) continue;
            click();
            if (b.id == DONE) leave();
            else pressed(b.id);
            return;
        }
    }

    private void click() {
        minecraft.soundManager.playSound("random.click", 1, 1);
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) leave();
        else for (Row row : rows) row.key(character, key);
    }

    private void leave() {
        minecraft.setScreen(back);
        if (back == null) minecraft.lockMouse();
    }

    /** Scrolls a row into view, for tests. */
    public void scrollTo(Row row) {
        list.setScrollAmount(rows.indexOf(row) * ROW);
    }

    private final class Rows extends GlassEntryListWidget {
        Rows() {
            super(Page.this.minecraft, Page.this.width, Page.this.height, TOP, Page.this.height - BOTTOM, ROW);
            setDrawSelectedBox(false);
        }

        @Override
        protected int getEntryCount() {
            return rows.size();
        }

        @Override
        protected void entryClicked(int index, boolean twice) {
        }

        @Override
        protected boolean isSelectedEntry(int index) {
            return false;
        }

        @Override
        protected void renderBackground() {
        }

        @Override
        protected void renderEntry(int index, int x, int rowWidth, int y, int rowHeight, Tessellator tessellator) {
            int wide = Math.min(rowWidth, WIDEST);
            rows.get(index).draw(Page.this.minecraft, x + (rowWidth - wide) / 2, y, wide, mouse(true), mouse(false));
        }

        /** Under the bars at the top and the bottom nothing lights up. */
        private int mouse(boolean across) {
            int y = Page.this.height - Mouse.getY() * Page.this.height / Page.this.minecraft.displayHeight - 1;
            if (!across) return y;
            return y > TOP && y < Page.this.height - BOTTOM ? Mouse.getX() * Page.this.width / Page.this.minecraft.displayWidth : -1;
        }
    }
}
