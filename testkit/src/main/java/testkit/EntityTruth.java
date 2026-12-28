package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityRegistry;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.api.registry.ItemRegistry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Everybody in the world at the end of a tick, one a line, asked from the game by its own methods and not by those of
 * the recorder: number, kind (empty when the game has no name for it), then name=value. bbx same reads it.
 */
final class EntityTruth {
    private EntityTruth() {
    }

    static void write(Minecraft mc, long tick) throws IOException {
        List<String> lines = new ArrayList<>();
        List<Object> all = new ArrayList<>(mc.world.entities);
        all.addAll(mc.world.globalEntities);
        for (Object o : all) {
            Entity e = (Entity) o;
            if (e.dead || Math.abs(e.x - mc.player.x) > 320 || Math.abs(e.z - mc.player.z) > 320) continue;
            boolean me = e instanceof PlayerEntity;
            String kind = me ? "player" : EntityRegistry.getId(e);
            StringBuilder s = new StringBuilder().append(e.id).append('\t').append(kind == null ? "" : kind.toLowerCase(java.util.Locale.ROOT));
            if (!me) {
                put(s, "x", e.x);
                put(s, "y", e.y);
                put(s, "z", e.z);
                put(s, "vx", (float) e.velocityX);
                put(s, "vy", (float) e.velocityY);
                put(s, "vz", (float) e.velocityZ);
                put(s, "yaw", e.yaw);
                put(s, "pitch", e.pitch);
                put(s, "ground", e.onGround);
                put(s, "fire", e.fireTicks);
                put(s, "hp", e instanceof LivingEntity ? Math.max(0, ((LivingEntity) e).health) : -1);
            }
            if (e instanceof LivingEntity l) {
                put(s, "body", l.bodyYaw);
                put(s, "swing", l.swingAnimationProgress);
                put(s, "hurt", l.hurtTime);
                put(s, "death", l.deathTime);
            }
            if (e instanceof MinecartEntity c) put(s, "hurt", c.damageWobbleTicks);
            if (e instanceof BoatEntity b) put(s, "hurt", b.damageWobbleTicks);
            if (e instanceof TntEntity t) put(s, "fuse", t.fuse);
            if (e instanceof ItemEntity i) put(s, "born", tick - i.itemAge);
            put(s, "vehicle", e.vehicle == null ? -1 : e.vehicle.id);
            for (String word : looks(e)) s.append("\tlook:").append(word);
            lines.add(s.toString());
        }
        Files.write(Path.of("truth", String.format("t%07d.entities", tick)), lines);
    }

    private static void put(StringBuilder s, String name, Object value) {
        s.append('\t').append(name).append('=').append(value);
    }

    private static List<String> looks(Entity e) {
        List<String> all = new ArrayList<>();
        if (e instanceof ItemEntity i) all.add("item=" + stack(i.stack));
        if (e instanceof FallingBlockEntity f) all.add("block=" + BlockRegistry.INSTANCE.getId(Block.BLOCKS[f.blockId]));
        if (e instanceof SlimeEntity s) all.add("size=" + s.getSize());
        if (e instanceof SheepEntity s) {
            all.add("colour=" + s.getColor());
            if (s.isSheared()) all.add("sheared");
        }
        if (e instanceof PigEntity p && p.isSaddled()) all.add("saddled");
        if (e instanceof CreeperEntity c && c.isCharged()) all.add("powered");
        if (e instanceof WolfEntity w) {
            if (w.isInSittingPose()) all.add("sitting");
            if (w.isAngry()) all.add("angry");
            if (w.isTamed()) all.add("tame");
        }
        if (e instanceof PaintingEntity p) {
            all.add("art=" + p.variant.id);
            all.add("facing=" + p.facing);
            all.add("on=" + p.attachmentX + "," + p.attachmentY + "," + p.attachmentZ);
        }
        if (e instanceof MinecartEntity c) {
            all.add("cart=" + new String[]{"empty", "chest", "furnace"}[c.type]);
            if (c.fuel > 0) all.add("lit");
            StringBuilder cargo = new StringBuilder();
            for (int i = 0; c.type == 1 && i < c.size(); i++) if (c.getStack(i) != null) cargo.append(cargo.length() == 0 ? "cargo=" : ",").append(i).append(':').append(stack(c.getStack(i)));
            if (cargo.length() > 0) all.add(cargo.toString());
        }
        if (e instanceof PlayerEntity p) {
            if (p.getHand() != null) all.add("hand=" + stack(p.getHand()));
            String[] places = {"feet", "legs", "chest", "head"};
            for (int i = 0; i < 4; i++) if (p.inventory.armor[i] != null) all.add(places[i] + "=" + stack(p.inventory.armor[i]));
            if (p.isSleeping()) all.add("sleeping");
        }
        return all;
    }

    static String stack(ItemStack s) {
        return ItemRegistry.INSTANCE.getId(Item.ITEMS[s.itemId]) + (s.getDamage() == 0 ? "" : ":" + s.getDamage()) + "*" + s.count;
    }
}
