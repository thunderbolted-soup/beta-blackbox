package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.DoubleInventoryAccess;
import blackbox.mod.mixin.SlotAccess;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.inventory.CraftingResultInventory;
import net.minecraft.inventory.DoubleInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.CraftingResultSlot;
import net.minecraft.screen.slot.FurnaceOutputSlot;
import net.minecraft.screen.slot.Slot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What lies where: the player's own cells, the cursor, and whatever container is open.
 *
 * <p>The game and the mods change stacks in place, there is no method that every change passes through. So the cells are
 * remembered and compared after each action that has a name. What is different at the end of a tick had no name: a mod
 * or a command did it.
 */
public final class Inventories {
    private static final int ARMOR = 36, CURSOR = 40, OWN = 41, TELL_ALL_EVERY = 1200;
    private static final String[] ARMOR_NAMES = {"boots", "legs", "chest", "helmet"};

    private static PlayerInventory mine;
    private static ScreenHandler open;
    /** The cells of the open container; the player's own are not among them, nor is the result of a recipe. */
    private static Slot[] there = {};
    /** One number a cell: item, count and damage; 0 is an empty one. Own cells first, then those of the container. */
    private static long[] seen = new long[OWN];
    private static int selected;
    private static long toldAll;

    private Inventories() {
    }

    // ---- cells

    private static long pack(ItemStack s) {
        return s == null || s.count == 0 ? 0 : (long) s.itemId << 32 | (s.count & 0xFFFFL) << 16 | s.getDamage() & 0xFFFFL;
    }

    private static int count(long cell) {
        return (int) (cell >> 16 & 0xFFFF);
    }

    /** The same for stacks that could lie in one cell. */
    private static long kind(long cell) {
        return cell & ~0xFFFF0000L;
    }

    private static String show(long cell) {
        return cell == 0 ? "none" : Who.stack((int) (cell >>> 32), count(cell), (int) (cell & 0xFFFF));
    }

    private static String show(long kind, int count) {
        return Who.stack((int) (kind >>> 32), count, (int) (kind & 0xFFFF));
    }

    private static long now(int cell) {
        return pack(cell < ARMOR ? mine.main[cell] : cell < CURSOR ? mine.armor[cell - ARMOR] : cell == CURSOR ? mine.getCursorStack()
                : there[cell - OWN].getStack());
    }

    private static String name(int cell) {
        return cell < 9 ? "hotbar." + cell : cell < ARMOR ? "pack." + cell : cell < CURSOR ? ARMOR_NAMES[cell - ARMOR] : cell == CURSOR ? "cursor"
                : name(there[cell - OWN]);
    }

    static String name(Slot slot) {
        Inventory in = ((SlotAccess) slot).blackbox$inventory();
        int index = ((SlotAccess) slot).blackbox$index();
        if (in == mine) return name(index);
        if (in instanceof CraftingResultInventory) return "result";
        if (in instanceof DoubleInventory) {
            Inventory left = ((DoubleInventoryAccess) in).blackbox$left();
            if (index < left.size()) in = left;
            else {
                in = ((DoubleInventoryAccess) in).blackbox$right();
                index -= left.size();
            }
        }
        return name(in) + "." + index;
    }

    private static String name(Inventory in) {
        if (in instanceof CraftingInventory) return "craft";
        if (in instanceof BlockEntity) return Who.block((BlockEntity) in);
        if (in instanceof Entity) return Who.entity((Entity) in);
        if (in instanceof DoubleInventory) return name(((DoubleInventoryAccess) in).blackbox$left()) + "+" + name(((DoubleInventoryAccess) in).blackbox$right());
        return in.getClass().getSimpleName();
    }

    private static String container() {
        if (open == Blackbox.game().player.playerScreenHandler) return "inventory";
        for (Slot s : there) if (!(((SlotAccess) s).blackbox$inventory() instanceof CraftingInventory)) return name(((SlotAccess) s).blackbox$inventory());
        return there.length > 0 ? "crafting" : open.getClass().getSimpleName();
    }

    private static String contents(int from, int to) {
        StringBuilder s = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (seen[i] == 0) continue;
            String name = name(i);
            s.append(s.length() == 0 ? "" : " ").append(from == OWN ? name.substring(name.lastIndexOf('.') + 1) : name).append('=').append(show(seen[i]));
        }
        return s.length() == 0 ? "empty" : s.toString();
    }

    private static void attach(ScreenHandler handler) {
        open = handler;
        List<Slot> cells = new ArrayList<>();
        if (handler != null) for (Object o : handler.slots) {
            Inventory in = ((SlotAccess) o).blackbox$inventory();
            if (in != mine && in != null && !(in instanceof CraftingResultInventory)) cells.add((Slot) o);
        }
        there = cells.toArray(new Slot[0]);
        seen = Arrays.copyOf(seen, OWN + there.length);
        for (int i = OWN; i < seen.length; i++) seen[i] = now(i);
    }

    // ---- ticks

    static void beginTick(ClientPlayerEntity me) {
        if (me.inventory != mine) {
            mine = me.inventory;
            attach(me.currentScreenHandler);
            for (int i = 0; i < OWN; i++) seen[i] = now(i);
            selected = mine.selectedSlot;
            tellAll();
        } else if (Blackbox.recorder().tick() - toldAll >= TELL_ALL_EVERY) tellAll(); // the start of the recording is thrown away in time
    }

    private static void tellAll() {
        toldAll = Blackbox.recorder().tick();
        Causes.record(event("inventory").with("selected", mine.selectedSlot).with("items", contents(0, OWN)));
    }

    static void endTick() {
        if (mine == null) return;
        check(null);
        if (mine.selectedSlot != selected) {
            Causes.record(event("select").with("slot", mine.selectedSlot).with("was", selected).with("item", Who.stack(mine.getSelectedItem())));
            selected = mine.selectedSlot;
        }
    }

    private static Event event(String name) {
        return new Event(Level.INFO, "interact", name, Who.entity(Blackbox.game().player));
    }

    /** Writes down what has changed since the last look. Without a name nobody has said that they are changing anything. */
    static void check(String how) {
        if (mine == null || Blackbox.game().player == null || mine != Blackbox.game().player.inventory) return;
        int changed = 0;
        for (int i = 0; i < seen.length; i++) if (now(i) != seen[i]) changed++;
        if (changed == 0) return;
        int[] cells = new int[changed];
        for (int i = 0, n = 0; i < seen.length && n < changed; i++) if (now(i) != seen[i]) cells[n++] = i;
        moves(cells, how);
        for (int cell : cells) {
            long now = now(cell);
            String why = how != null ? how : cell >= OWN && ((SlotAccess) there[cell - OWN]).blackbox$inventory() instanceof FurnaceBlockEntity ? "furnace" : "unnamed";
            long id = Causes.record(event("slot").with("slot", name(cell)).with("was", show(seen[cell])).with("now", show(now)).with("how", why));
            if (cell >= OWN && !why.equals("furnace") && ((SlotAccess) there[cell - OWN]).blackbox$inventory() instanceof FurnaceBlockEntity f) Mechanics.filled(f, id);
            seen[cell] = now;
        }
    }

    /** The same thing left one cell and came into another within one action. */
    private static void moves(int[] cells, String how) {
        if (cells.length < 2 || how == null) return;
        int[] left = new int[cells.length], came = new int[cells.length];
        for (int i = 0; i < cells.length; i++) {
            long was = seen[cells[i]], now = now(cells[i]);
            boolean same = was != 0 && now != 0 && kind(was) == kind(now);
            left[i] = same ? Math.max(0, count(was) - count(now)) : count(was);
            came[i] = same ? Math.max(0, count(now) - count(was)) : count(now);
        }
        for (int from = 0; from < cells.length; from++) {
            for (int to = 0; to < cells.length && left[from] > 0; to++) {
                if (from == to || came[to] == 0 || kind(seen[cells[from]]) != kind(now(cells[to]))) continue;
                int n = Math.min(left[from], came[to]);
                left[from] -= n;
                came[to] -= n;
                Causes.record(event("move").with("item", show(kind(seen[cells[from]]), n)).with("from", name(cells[from])).with("to", name(cells[to])).with("how", how));
            }
        }
    }

    // ---- actions

    /** What changes until {@link #end} belongs to this action. Returns null when nobody looks. */
    static Causes.Open begin(Event action) {
        check(null);
        return Causes.open(action);
    }

    static long end(Causes.Open action, String how) {
        check(how);
        return Causes.close(action);
    }

    /** A click on a cell, by the hand of the player or by a mod on their behalf. */
    public static Object click(ScreenHandler handler, int slot, int button, boolean shift) {
        Causes.Open[] action = {null};
        Blackbox.observe(() -> {
            if (handler != open) attach(handler);
            Slot cell = slot >= 0 && slot < handler.slots.size() ? handler.getSlot(slot) : null;
            Event e = event("click").with("slot", cell == null ? "outside" : name(cell)).with("button", button).with("shift", shift);
            by(e);
            if (cell instanceof CraftingResultSlot || cell instanceof FurnaceOutputSlot) e.with("takes", Who.stack(cell.getStack()));
            clicking++;
            action[0] = begin(e);
        });
        return action[0];
    }

    public static void clicked(Object begun) {
        if (begun == null) return;
        clicking = 0;
        Blackbox.observe(() -> end((Causes.Open) begun, ((Causes.Open) begun).event.fields.containsKey("takes") ? "take_result" : "click"));
    }

    private static final Pattern OWNER = Pattern.compile("^[A-Za-z]+\\$[a-z0-9]{6}\\$([a-z0-9_-]+)\\$");
    private static int clicking;

    /** Names the mod between the screen and the game, and its own method: one press can become many clicks. */
    private static void by(Event e) {
        String step = null;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            String method = f.getMethodName();
            if (f.getClassName().startsWith("blackbox.") || method.contains("$blackbox$") || method.contains("mixinextras$")) continue;
            if (f.getClassName().equals("net.minecraft.client.Minecraft")) break;
            Matcher owner = OWNER.matcher(method);
            if (owner.find()) {
                e.with("via", owner.group(1));
                if (step != null) e.with("step", step);
                return;
            }
            // a method of a mod keeps its own name when it is put into a class of the game
            if (step == null && !method.startsWith("method_") && f.getClassName().startsWith("net.minecraft.")) step = method.substring(method.indexOf('_') + 1);
        }
    }

    private static Event direct;
    private static int screenDepth;

    /** Input of an open screen: what it changes without a click on a cell was written straight into the stacks. */
    public static void screenInput(boolean begins) {
        if (begins) {
            if (screenDepth++ == 0) Blackbox.observe(() -> {
                direct = null;
                check(null);
            });
        } else if (--screenDepth <= 0) {
            screenDepth = 0;
            Blackbox.observe(() -> {
                if (direct == null) {
                    check("screen");
                    return;
                }
                Event e = direct;
                direct = null;
                Causes.Open action = Causes.open(e);
                end(action, "direct");
            });
        }
    }

    /** A stack was put into a cell or on the cursor. Outside of a click this is a mod at work, and only here it can be named. */
    public static void put() {
        if (screenDepth == 0 || clicking > 0 || direct != null) return;
        Blackbox.observe(() -> {
            Event e = event("direct");
            by(e);
            if (e.fields.containsKey("via")) direct = e;
        });
    }

    public static void screen(ScreenHandler handler) {
        if (handler == open) return;
        Blackbox.observe(() -> {
            check(null);
            attach(handler);
            Event e = event("open").with("what", container());
            if (handler != Blackbox.game().player.playerScreenHandler) e.with("items", contents(OWN, seen.length));
            Causes.record(e);
        });
    }

    public static Object closing(PlayerEntity who) {
        Causes.Open[] action = {null};
        if (Movement.isMe(who)) Blackbox.observe(() -> {
            check(null);
            Event e = event("close").with("what", container());
            if (open != who.playerScreenHandler) e.with("items", contents(OWN, seen.length));
            action[0] = Causes.open(e);
        });
        return action[0];
    }

    public static void closed(Object begun, PlayerEntity who) {
        if (begun != null) Blackbox.observe(() -> {
            end((Causes.Open) begun, "screen_closed"); // what was on the cursor or in the grid falls out
            attach(who.currentScreenHandler);
        });
    }

    /** For actions that are one call of the game: death, a hit on the armour, a throw. */
    public static void before(PlayerEntity who) {
        if (Movement.isMe(who)) Blackbox.observe(() -> check(null));
    }

    public static void after(PlayerEntity who, String how) {
        if (Movement.isMe(who)) Blackbox.observe(() -> check(how));
    }

    public static Object drop(PlayerEntity who, ItemStack stack, boolean scatter) {
        if (stack == null || !Movement.isMe(who)) return null;
        Causes.Open[] action = {null};
        Blackbox.observe(() -> action[0] = Causes.open(event("drop").with("item", Who.stack(stack)).with("how", scatter ? "scattered" : "thrown")));
        return action[0];
    }

    public static void dropped(Object begun) {
        if (begun != null) Blackbox.observe(() -> Causes.close((Causes.Open) begun));
    }

    // ---- picking up

    /** The player touches something that lies there. It may still stay where it is: the pockets are full. */
    public static Object touching(Entity item, PlayerEntity who) {
        Causes.Open[] action = {null};
        if (Movement.isMe(who)) Blackbox.observe(() -> action[0] = begin(event("pickup").because(Link.Kind.LATER, ((Born) item).blackbox$born())));
        return action[0];
    }

    public static void touched(Object begun, Entity item, ItemStack what, int count, int left) {
        if (begun != null) Blackbox.observe(() -> {
            Causes.Open action = (Causes.Open) begun;
            if (count <= 0) {
                Causes.drop(action);
                return;
            }
            action.event.with("item", Who.stack(what.itemId, count, what.getDamage())).with("left", left).with("entity", Who.entity(item));
            end(action, "pickup");
        });
    }

    static void forget() {
        mine = null;
        open = null;
        there = new Slot[0];
        seen = new long[OWN];
        clicking = screenDepth = 0;
        direct = null;
    }
}
