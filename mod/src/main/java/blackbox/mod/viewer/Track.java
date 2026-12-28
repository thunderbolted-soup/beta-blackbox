package blackbox.mod.viewer;

import blackbox.core.PlayerLook;
import blackbox.core.PlayerTick;
import blackbox.core.Recording;
import net.minecraft.client.input.Input;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where the player was, and how the body moved. The recording has only the place and the look; steps, the turn of the
 * body and the swaying of the view are worked out once for all ticks, by the rules of the game, so that a tick looks the
 * same from wherever one comes to it.
 */
final class Track {
    final List<PlayerTick> rows;
    private final Recording recording;
    /** What others see: the turn of the body, the arm, armour. Not in old recordings. */
    private final List<PlayerLook> looks;
    /** What the puppet has on already. */
    private Puppet me;
    private String hand, armour;
    private final float[] body, step, legs, sway, tilt, walked;

    Track(Recording recording) {
        this.recording = recording;
        rows = recording.players;
        int n = rows.size();
        body = new float[n];
        step = new float[n];
        legs = new float[n];
        sway = new float[n];
        tilt = new float[n];
        walked = new float[n];
        looks = recording.looks;
        for (int i = 0; i < n; i++) {
            PlayerTick p = rows.get(i), before = rows.get(Math.max(0, i - 1));
            int b = Math.max(0, i - 1);
            double dx = p.x - before.x, dz = p.z - before.z, far = Math.sqrt(dx * dx + dz * dz);
            if (far > 4 || p.riding) far = 0; // put somewhere else, or carried, not walked there
            legs[i] = legs[b] + ((float) Math.min(1, far * 4) - legs[b]) * 0.4F;
            step[i] = step[b] + legs[i];
            walked[i] = walked[b] + (float) (far * 0.6);
            double speed = p.ground && p.hp > 0 ? Math.min(0.1, Math.sqrt(p.vx * p.vx + p.vz * p.vz)) : 0;
            sway[i] = sway[b] + ((float) speed - sway[b]) * 0.4F;
            tilt[i] = tilt[b] + ((p.ground ? 0 : (float) Math.atan(-p.vy * 0.2) * 15) - tilt[b]) * 0.8F;
            float to = far > 0.05 ? (float) Math.toDegrees(Math.atan2(dz, dx)) - 90 : i == 0 ? p.yaw : body[b];
            float turned = (i == 0 ? p.yaw : body[b]) + wrap(to - body[b]) * (i == 0 ? 0 : 0.3F);
            float off = Math.max(-75, Math.min(75, wrap(p.yaw - turned)));
            body[i] = p.yaw - off + (off * off > 2500 ? off * 0.2F : 0);
        }
    }

    static float wrap(float degrees) {
        return (float) Math.IEEEremainder(degrees, 360);
    }

    boolean empty() {
        return rows.isEmpty();
    }

    PlayerTick at(long tick) {
        return rows.get(row(tick));
    }

    /** The last one before it when this tick is not there: in a hole everything stays as it was. */
    private int row(long tick) {
        int i = recording.rowAt(tick);
        return Math.max(0, i < rows.size() && rows.get(i).tick == tick ? i : i - 1);
    }

    /** The puppet as it was at the end of a tick, coming from the tick before. */
    void pose(Puppet me, long tick, Set<String> missing) {
        int i = row(tick), b = rows.get(i).tick < tick ? i : Math.max(0, i - 1);
        PlayerTick now = rows.get(i), was = rows.get(b);
        if (Math.abs(now.x - was.x) + Math.abs(now.y - was.y) + Math.abs(now.z - was.z) > 8) was = now;
        me.prevX = me.lastTickX = was.x;
        me.prevY = me.lastTickY = was.y;
        me.prevZ = me.lastTickZ = was.z;
        me.stand(now.x, now.y, now.z, now.feetY);
        me.yaw = now.yaw;
        me.prevYaw = now.yaw - wrap(now.yaw - was.yaw);
        me.pitch = now.pitch;
        me.prevPitch = was.pitch;
        me.bodyYaw = body[i];
        me.lastBodyYaw = body[i] - wrap(body[i] - body[b]);
        me.walkAnimationSpeed = legs[i];
        me.lastWalkAnimationSpeed = legs[b];
        me.walkAnimationProgress = step[i];
        me.stepBobbingAmount = sway[i];
        me.prevStepBobbingAmount = sway[b];
        me.tilt = tilt[i];
        me.prevTilt = tilt[b];
        me.horizontalSpeed = walked[i];
        me.prevHorizontalSpeed = walked[b];
        me.velocityX = now.vx;
        me.velocityY = now.vy;
        me.velocityZ = now.vz;
        me.onGround = now.ground;
        me.health = Math.max(1, now.hp); // the game would show the screen of death
        me.fireTicks = now.fire;
        me.input = new Input();
        me.input.sneaking = now.sneak;
        PlayerLook look = lookAt(tick);
        if (look != null) seen(me, look, lookAt(tick - 1), now, missing);
        else held(me, now);
    }

    /** Null before the first one. */
    private PlayerLook lookAt(long tick) {
        int low = 0, high = looks.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (looks.get(mid).tick <= tick) low = mid + 1;
            else high = mid;
        }
        return low == 0 ? null : looks.get(low - 1);
    }

    /** Null when it is not known. */
    PlayerLook look(long tick) {
        return lookAt(tick);
    }

    /** "player#0" */
    String who(long tick) {
        PlayerLook look = lookAt(tick);
        return look == null ? "player" : look.who;
    }

    private void seen(Puppet me, PlayerLook look, PlayerLook before, PlayerTick now, Set<String> missing) {
        if (before == null) before = look;
        me.id = Stacks.number(look.who.substring(look.who.indexOf('#') + 1), me.id); // it is not to be mistaken for another one
        me.bodyYaw = look.body;
        me.lastBodyYaw = look.body - wrap(look.body - before.body);
        me.swingAnimationProgress = look.swing;
        me.lastSwingAnimationProgress = before.swing;
        me.hurtTime = look.hurt;
        me.damagedTime = 10;
        me.deathTime = look.death;
        Map<String, String> words = Stacks.words(look.look);
        me.lie(words.containsKey("sleeping"));
        Cast.flag(me, 2, now.riding);
        String hand = now.slot + " " + words.get("hand"), armour = words.get("feet") + " " + words.get("legs") + " " + words.get("chest") + " " + words.get("head");
        me.inventory.selectedSlot = now.slot >= 0 && now.slot < 9 ? now.slot : 0;
        if (!hand.equals(this.hand) || this.me != me) { // the same thing stays the same thing: a new one would be lifted anew
            java.util.Arrays.fill(me.inventory.main, null);
            me.inventory.main[me.inventory.selectedSlot] = Stacks.read(words.get("hand"), missing);
        }
        if (!armour.equals(this.armour) || this.me != me) {
            String[] places = {"feet", "legs", "chest", "head"};
            for (int i = 0; i < 4; i++) me.inventory.armor[i] = Stacks.read(words.get(places[i]), missing);
        }
        this.hand = hand;
        this.armour = armour;
        this.me = me;
    }

    /** All that an old recording knows of the hand. */
    private void held(Puppet me, PlayerTick now) {
        int slot = now.slot >= 0 && now.slot < 9 ? now.slot : 0;
        me.inventory.selectedSlot = slot;
        ItemStack held = me.inventory.main[slot];
        if ((held == null ? 0 : held.itemId) != now.item) {
            java.util.Arrays.fill(me.inventory.main, null);
            if (now.item > 0 && now.item < Item.ITEMS.length && Item.ITEMS[now.item] != null) me.inventory.main[slot] = new ItemStack(now.item, 1, 0);
        }
    }
}
