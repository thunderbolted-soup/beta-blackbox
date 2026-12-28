package blackbox.mod;

import blackbox.core.EntityTick;
import blackbox.mod.mixin.ArrowEntityAccess;
import blackbox.mod.mixin.CreeperAccess;
import blackbox.mod.mixin.DataTrackerAccess;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.data.DataTrackerEntry;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.api.registry.ItemRegistry;
import net.modificationstation.stationapi.api.util.Identifier;

import java.util.TreeMap;

/**
 * What an entity looks like, besides where it is, in words that are enough to draw it again. Asked for every entity in
 * every tick, so the words are only put together when one of the numbers they are made of has changed.
 */
public final class Looks {
    /** Added to DataTracker, where the game keeps what other players would have to be told. */
    public interface Tracked {
        /** Grows with every change. */
        int blackbox$changes();
    }

    private static final byte PLAIN = 1, ITEM = 2, BLOCK = 3, CART = 4, PAINTING = 5, ARROW = 6, PLAYER = 7, BOAT = 8, TNT = 9, CREEPER = 10;

    private Looks() {
    }

    private static byte sort(Entity e) {
        return e instanceof ItemEntity ? ITEM : e instanceof FallingBlockEntity ? BLOCK : e instanceof MinecartEntity ? CART : e instanceof PaintingEntity ? PAINTING
                : e instanceof ArrowEntity ? ARROW : e instanceof PlayerEntity ? PLAYER : e instanceof BoatEntity ? BOAT : e instanceof TntEntity ? TNT
                : e instanceof CreeperEntity ? CREEPER : PLAIN;
    }

    static void fill(EntityTick row, Entity e, Life life) {
        if (life.sort == BLOCK && life.looked) { // hundreds of them fall into new land, and nothing of this ever changes
            row.body = row.swing = 0;
            row.hurt = row.death = row.fuse = 0;
            row.born = 0;
            row.vehicle = -1;
            row.look = life.look;
            return;
        }
        if (life.sort == 0) life.sort = sort(e);
        if (e instanceof LivingEntity) {
            LivingEntity l = (LivingEntity) e;
            row.body = l.bodyYaw;
            row.swing = l.swingAnimationProgress;
            row.hurt = l.hurtTime;
            row.death = l.deathTime;
        } else {
            row.body = row.swing = 0;
            row.hurt = row.death = 0;
        }
        row.fuse = 0;
        row.born = 0;
        row.vehicle = e.vehicle == null ? -1 : e.vehicle.id;
        long key = ((Tracked) e.getDataTracker()).blackbox$changes();
        switch (life.sort) {
            case ITEM -> {
                ItemEntity item = (ItemEntity) e;
                row.born = Blackbox.recorder().tick() - item.itemAge;
                key = mix(key, item.stack);
            }
            case BLOCK -> key = key * 31 + ((FallingBlockEntity) e).blockId;
            case CART -> {
                MinecartEntity cart = (MinecartEntity) e;
                row.hurt = cart.damageWobbleTicks;
                key = key * 31 + cart.type * 2 + (cart.fuel > 0 ? 1 : 0);
                if (cart.type == 1) for (int i = cart.size() - 1; i >= 0; i--) key = mix(key, cart.getStack(i));
            }
            case BOAT -> row.hurt = ((BoatEntity) e).damageWobbleTicks;
            case TNT -> row.fuse = ((TntEntity) e).fuse;
            case CREEPER -> row.fuse = ((CreeperAccess) e).blackbox$fuse();
            case PAINTING -> {
                PaintingEntity p = (PaintingEntity) e;
                key = key * 31 + (p.variant == null ? 0 : p.variant.ordinal() + 1);
                key = key * 31 + p.facing;
            }
            case ARROW -> key = key * 31 + (((ArrowEntityAccess) e).blackbox$inGround() ? 1 : 0);
            case PLAYER -> {
                PlayerEntity p = (PlayerEntity) e;
                key = mix(key, p.inventory.getSelectedItem());
                for (ItemStack armour : p.inventory.armor) key = mix(key, armour);
                if (p.isSleeping()) key++;
            }
            default -> {
            }
        }
        if (key != life.lookKey || !life.looked) {
            life.look = words(e, life.sort);
            life.lookKey = key;
            life.looked = true;
        }
        row.look = life.look;
    }

    static long mix(long key, ItemStack stack) {
        return key * 1_000_003 + (stack == null ? 0 : stack.itemId * 0x9E3779B97F4A7C15L + stack.count * 65_537L + stack.getDamage() + 1);
    }

    private static String words(Entity e, byte sort) {
        StringBuilder s = new StringBuilder();
        switch (sort) {
            case ITEM -> add(s, "item", stack(((ItemEntity) e).stack));
            case BLOCK -> add(s, "block", block(((FallingBlockEntity) e).blockId));
            case CART -> {
                MinecartEntity cart = (MinecartEntity) e;
                add(s, "cart", cart.type == 0 ? "empty" : cart.type == 1 ? "chest" : "furnace");
                if (cart.fuel > 0) add(s, "lit", null);
                String cargo = cart.type == 1 ? slots(cart) : "";
                if (!cargo.isEmpty()) add(s, "cargo", cargo);
            }
            case PAINTING -> {
                PaintingEntity p = (PaintingEntity) e;
                add(s, "art", p.variant == null ? "none" : p.variant.id);
                add(s, "facing", p.facing);
                add(s, "on", p.attachmentX + "," + p.attachmentY + "," + p.attachmentZ);
            }
            case ARROW -> {
                if (((ArrowEntityAccess) e).blackbox$inGround()) add(s, "stuck", null);
            }
            case PLAYER -> {
                PlayerEntity p = (PlayerEntity) e;
                if (p.inventory.getSelectedItem() != null) add(s, "hand", stack(p.inventory.getSelectedItem()));
                String[] places = {"feet", "legs", "chest", "head"};
                for (int i = 0; i < 4; i++) if (p.inventory.armor[i] != null) add(s, places[i], stack(p.inventory.armor[i]));
                if (p.isSleeping()) add(s, "sleeping", null);
            }
            default -> {
            }
        }
        Entity owner = Spawns.owner(e);
        if (owner != null) add(s, "by", Who.entity(owner));
        for (Object o : new TreeMap<Object, Object>(((DataTrackerAccess) e.getDataTracker()).blackbox$entries()).values()) tracked(s, e, ((DataTrackerEntry) o).getId(), ((DataTrackerEntry) o).get());
        return s.length() == 0 ? null : s.toString();
    }

    private static void tracked(StringBuilder s, Entity e, int id, Object value) {
        int n = value instanceof Number ? ((Number) value).intValue() : 0;
        if (id == 0) {
            if ((n & 2) != 0 && !(e instanceof PlayerEntity)) add(s, "sneaking", null);
        } else if (e instanceof SheepEntity && id == 16) {
            add(s, "colour", n & 15);
            if ((n & 16) != 0) add(s, "sheared", null);
        } else if (e instanceof SlimeEntity && id == 16) add(s, "size", n);
        else if (e instanceof PigEntity && id == 16) {
            if ((n & 1) != 0) add(s, "saddled", null);
        } else if (e instanceof GhastEntity && id == 16) {
            if (n == 1) add(s, "charging", null);
        } else if (e instanceof CreeperEntity && id == 17) {
            if (n == 1) add(s, "powered", null);
        } else if (e instanceof WolfEntity && id == 16) {
            if ((n & 1) != 0) add(s, "sitting", null);
            if ((n & 2) != 0) add(s, "angry", null);
            if ((n & 4) != 0) add(s, "tame", null);
        } else if (e instanceof WolfEntity && id == 17) {
            if (!"".equals(value)) add(s, "owner", Personal.clean(value.toString()).replace(' ', '_'));
        } else if (!(e instanceof CreeperEntity && id == 16 || e instanceof WolfEntity && id == 18 || e instanceof PlayerEntity && id == 16)) { // these are in the numbers
            add(s, "data" + id, value instanceof String ? Personal.clean(value.toString()).replace(' ', '_') : value); // of a mod
        }
    }

    private static void add(StringBuilder s, String name, Object value) {
        s.append(s.length() == 0 ? "" : " ").append(name);
        if (value != null) s.append('=').append(value);
    }

    // ---- items and blocks by the names the game knows them by: they are to be found again

    static String block(int id) {
        Block block = id < 0 || id >= Block.BLOCKS.length ? null : Block.BLOCKS[id];
        Identifier name = block == null ? null : BlockRegistry.INSTANCE.getId(block);
        return name == null ? "?" + id : name.toString();
    }

    /** "minecraft:wool:14*3": the damage only when there is some. */
    static String stack(ItemStack stack) {
        if (stack == null) return "none";
        Item item = stack.itemId < 0 || stack.itemId >= Item.ITEMS.length ? null : Item.ITEMS[stack.itemId];
        Identifier name = item == null ? null : ItemRegistry.INSTANCE.getId(item);
        return (name == null ? "?" + stack.itemId : name.toString()) + (stack.getDamage() == 0 ? "" : ":" + stack.getDamage()) + "*" + stack.count;
    }

    /** "0:minecraft:stone*3,5:minecraft:coal*1". Empty when nothing is in it. */
    static String slots(Inventory of) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < of.size(); i++) if (of.getStack(i) != null) s.append(s.length() == 0 ? "" : ",").append(i).append(':').append(stack(of.getStack(i)));
        return s.toString();
    }
}
