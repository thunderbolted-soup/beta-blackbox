package blackbox.mod.viewer;

import blackbox.core.BlockContent;
import blackbox.mod.Words;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What is in the block that was clicked, at the tick on the screen. Only to look at. */
final class Inside extends DrawContext {
    private static final int CELL = 18, ACROSS = 9;
    private static final ItemRenderer ITEMS = new ItemRenderer();

    private final Viewer viewer;
    private final int x, y, z;
    private BlockContent shown;
    private String said = "";
    private Map<Integer, ItemStack> slots = Map.of();
    private int cells;
    private List<String> lines = List.of();
    private String title = "";

    Inside(Viewer viewer, int x, int y, int z) {
        this.viewer = viewer;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** False when there is nothing any more. */
    boolean there() {
        return viewer.content(x, y, z) != null;
    }

    /** As the recording writes it, for tests. */
    String words() {
        return shown == null ? "" : shown.holds;
    }

    private void read(BlockContent c) {
        String now = c.tick + " " + c.holds + c.nbt + c.clocks;
        if (now.equals(said)) return;
        said = now;
        shown = c;
        int id = viewer.block(x, y, z);
        title = (id > 0 && Block.BLOCKS[id] != null ? Block.BLOCKS[id].getTranslatedName() : c.type) + "  " + x + " " + y + " " + z;
        slots = new TreeMap<>();
        cells = c.type.equals("Chest") ? 27 : c.type.equals("Trap") ? 9 : c.type.equals("Furnace") ? 3 : 0;
        for (String one : c.holds.split(",")) {
            int colon = one.indexOf(':');
            if (colon < 0) continue;
            int slot = Stacks.number(one.substring(0, colon), 0);
            slots.put(slot, Stacks.read(one.substring(colon + 1), viewer.missing()));
            cells = Math.max(cells, slot + 1);
        }
        lines = new ArrayList<>();
        NbtCompound nbt;
        try {
            nbt = NbtReader.read(c.nbt);
        } catch (IllegalArgumentException e) {
            nbt = new NbtCompound();
        }
        switch (c.type) {
            case "Furnace" -> {
                lines.add(Words.get("blackbox.view.cooked", Contents.clock(c, "CookTime") / 2));
                lines.add(Words.get("blackbox.view.burns", Contents.clock(c, "BurnTime") / 20));
            }
            case "MobSpawner" -> lines.add(Words.get("blackbox.view.spawns", nbt.getString("EntityId"), Math.max(0, Contents.clock(c, "Delay")) / 20));
            case "Sign" -> {
                for (int i = 1; i <= 4; i++) lines.add(nbt.getString("Text" + i));
            }
            case "Music" -> lines.add(Words.get("blackbox.view.note", nbt.getByte("note")));
            case "RecordPlayer" -> {
                int record = nbt.getInt("Record");
                if (record > 0 && record < Item.ITEMS.length && Item.ITEMS[record] != null) slots.put(0, new ItemStack(Item.ITEMS[record]));
                cells = 1;
            }
            case "Chest", "Trap", "Piston" -> {
            }
            default -> { // of a mod: as the game would save it
                for (int i = 0; i < c.nbt.length() && lines.size() < 8; i += 60) lines.add(c.nbt.substring(i, Math.min(c.nbt.length(), i + 60)));
            }
        }
    }

    void draw(Minecraft mc, int width) {
        BlockContent c = viewer.content(x, y, z);
        if (c == null) return;
        read(c);
        int across = Math.min(ACROSS, Math.max(1, cells)), rows = (cells + ACROSS - 1) / ACROSS, wide = Math.max(across * CELL, mc.textRenderer.getWidth(title));
        for (String line : lines) wide = Math.max(wide, mc.textRenderer.getWidth(line));
        int left = width - wide - 18, top = 24, high = 18 + rows * CELL + (rows > 0 ? 4 : 0) + lines.size() * 10;
        fill(left - 6, top - 6, left + wide + 6, top + high, 0xD0101010);
        drawTextWithShadow(mc.textRenderer, title, left, top, 0xFFFFFF);
        int under = top + 14;
        for (int i = 0; i < cells; i++) fill(left + i % ACROSS * CELL, under + i / ACROSS * CELL, left + i % ACROSS * CELL + 17, under + i / ACROSS * CELL + 17, 0xFF484848);
        for (int i = 0; i < lines.size(); i++) drawTextWithShadow(mc.textRenderer, lines.get(i), left, under + rows * CELL + (rows > 0 ? 4 : 0) + i * 10, 0xD0D0D0);
        if (slots.isEmpty()) return;
        GL11.glPushMatrix();
        GL11.glRotatef(120, 1, 0, 0);
        Lighting.turnOn();
        GL11.glPopMatrix();
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glEnable(32826); // the light is not to grow with the size
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        for (Map.Entry<Integer, ItemStack> e : slots.entrySet()) {
            int sx = left + e.getKey() % ACROSS * CELL, sy = under + e.getKey() / ACROSS * CELL;
            ITEMS.renderGuiItem(mc.textRenderer, mc.textureManager, e.getValue(), sx, sy);
            ITEMS.renderGuiItemDecoration(mc.textRenderer, mc.textureManager, e.getValue(), sx, sy);
        }
        GL11.glDisable(32826);
        Lighting.turnOff();
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
    }
}
