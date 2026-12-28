package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import paulscode.sound.CommandObject;
import testkit.mixin.SoundEntryAccess;
import testkit.mixin.SoundManagerAccess;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/** sounds: every answer to "why was it not heard". listener: the game with our listener and without it. zombie: a hit and its sound. nomusic: the first song with none to play */
public final class SoundScenarios {
    private static final List<String> ASKED = new ArrayList<>();
    private static Thread listening;

    private SoundScenarios() {
    }

    /** What the game told the sound system to do. The numbers of the sources go round, so they are left out. */
    public static void asked(CommandObject c) {
        if (Thread.currentThread() != listening) return;
        ASKED.add(c.Command + Arrays.toString(c.stringArgs).replaceAll("sound_\\d+", "sound_") + Arrays.toString(c.floatArgs) + Arrays.toString(c.intArgs)
                + Arrays.toString(c.boolArgs) + (c.objectArgs != null && c.objectArgs[0] instanceof paulscode.sound.FilenameURL f ? f.getFilename() : ""));
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "sounds" -> sounds(mc, p, t);
            case "listener" -> listener(mc, p, t);
            case "nomusic" -> { // music on and no music files; with -Dhttp.proxyHost=127.0.0.1 nothing is downloaded
                if (t == 30) {
                    mc.options.musicVolume = 0.001F;
                    ((SoundManagerAccess) mc.soundManager).testkit$nextSong(40);
                    say("music on, the first song is asked for in 40 ticks");
                }
                if (t == 200) {
                    say("alive at tick 200");
                    mc.scheduleStop();
                }
            }
            case "zombie" -> {
                mc.options.difficulty = 2;
                if (t == 7) mc.world.setTime(18000);
                if (t == 40) spawn(mc, new ZombieEntity(mc.world), X + 0.5, Z + 1.4);
                if (t == 120) for (Object e : mc.world.entities.toArray()) if (e instanceof ZombieEntity z) z.markDead();
                if (t == 340) mc.scheduleStop();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void sounds(Minecraft mc, ClientPlayerEntity p, int t) {
        switch (t) {
            case 30 -> {
                spawn(mc, new PigEntity(mc.world), X + 3.5, Z + 0.5);
                mc.world.playSound(p, "mob.pig", 1, 1);
                mc.world.playSound(p.x + 8, p.y, p.z, "mob.pig", 1, 1);
                mc.world.playSound(p.x + 20, p.y, p.z, "mob.pig", 1, 1);
                mc.world.playSound(p.x + 20, p.y, p.z, "mob.pig", 2, 1); // louder than 1 goes further
                mc.world.playSound(p, "mob.pig", 0, 1);
                mc.world.playSound(p, "no.such.sound", 1, 1);
                mc.world.playSound(p, "no.such.sound", 1, 1);
                mc.soundManager.playSound("random.click", 1, 1);
            }
            case 40 -> {
                mc.options.soundVolume = 0;
                mc.world.playSound(p, "mob.pig", 1, 1);
                mc.options.soundVolume = 0.001F;
            }
            case 50 -> { // more than there are channels
                for (int i = 0; i < 40; i++) mc.world.playSound(p, "random.explode", 1, 1);
            }
            case 60 -> {
                try {
                    File broken = new File(Minecraft.getRunDirectory(), "broken.ogg");
                    Files.writeString(broken.toPath(), "this is not music");
                    mc.soundManager.loadSound("broken/thing.ogg", broken);
                } catch (java.io.IOException e) {
                    say("FAILED broken: " + e);
                }
                mc.world.playSound(p, "broken.thing", 1, 1);
            }
            case 70 -> p.updateKey(mc.options.forwardKey.code, true);
            case 90 -> p.updateKey(mc.options.forwardKey.code, false);
            case 100 -> {
                mc.options.musicVolume = 0.001F;
                ((SoundManagerAccess) mc.soundManager).testkit$nextSong(0);
            }
            case 220 -> {
                mc.world.worldEvent(null, 1005, X, Y + 1, Z + 2, Item.RECORD_CAT.id); // a record silences the song
            }
            case 330 -> {
                mc.world.playStreaming(null, X, Y + 1, Z + 2);
                mc.options.musicVolume = 0;
            }
            case 340 -> save("key");
            case 560 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    // ---- with the listener and without it

    private static void listen(boolean on) {
        try {
            Class.forName("blackbox.mod.Sounds").getMethod("listen", boolean.class).invoke(null, on);
        } catch (ReflectiveOperationException e) {
            say("FAILED listen: " + e);
        }
    }

    private static final int ROUNDS = 48, LONG = 12;
    private static final List<String> HEARD = new ArrayList<>(), SEEN = new ArrayList<>();
    private static boolean shoot;

    private static void listener(Minecraft mc, ClientPlayerEntity p, int t) {
        if (t == 20) { // a closed room: no sky, no water, nothing that moves by itself
            for (int x = X - 4; x <= X + 4; x++) for (int z = Z - 4; z <= Z + 4; z++) for (int y = Y; y <= Y + 5; y++) {
                boolean wall = Math.abs(x - X) == 4 || Math.abs(z - Z) == 4 || y == Y || y == Y + 5;
                mc.world.setBlock(x, y, z, wall ? Block.STONE.id : 0);
            }
            mc.world.setBlock(X, Y + 1, Z + 3, Block.GLOWSTONE.id);
            hold(p, null);
            look(p, 0, 10);
            mc.options.hideHud = true;
        }
        int n = (t - 300) / LONG, at = (t - 300) % LONG; // by then the light has settled
        if (t < 300 || n > ROUNDS) return;
        if (n == ROUNDS) {
            tell("sound", HEARD);
            tell("picture", SEEN);
            listen(true);
            mc.scheduleStop();
            return;
        }
        // on off off on; every other pair with a block more in the room, so that the renderer has to be told
        boolean on = n % 4 == 0 || n % 4 == 3, pictures = n >= ROUNDS / 2;
        if (at == 0) {
            listen(on);
            mc.world.setBlock(X + 1, Y + 1, Z + 3, n / 4 % 2 == 0 ? 0 : Block.GOLD_BLOCK.id);
            if (!pictures) HEARD.add((on ? "on  " : "off ") + noises(mc, p));
        }
        if (pictures && n < ROUNDS / 2 + 4) return; // the dust of the sounds settles
        if (at == LONG / 2) mc.world.playStreaming(null, X, Y + 1, Z); // or the next round would have a record to stop first
        if (at == LONG - 1 && (n == ROUNDS / 2 + 4 || n == ROUNDS / 2 + 8)) say(net.minecraft.client.Screenshot.take(Minecraft.getRunDirectory(), mc.displayWidth, mc.displayHeight));
        if (pictures && at == LONG - 2) {
            game = mc;
            shoot = true;
        }
    }

    private static void tell(String what, List<String> all) {
        for (String s : all) say(what + " " + s);
        long same = all.stream().map(s -> s.substring(4)).distinct().count(), on = all.stream().filter(s -> s.startsWith("on  ")).map(s -> s.substring(4)).distinct().count();
        say(what + ": " + all.size() + " rounds, different answers " + same + ", of them with the listener " + on);
    }

    /** The same sounds with the same dice, without the door, which throws its own: what the sound system was told, and where the dice stopped. */
    private static String noises(Minecraft mc, ClientPlayerEntity p) {
        ((SoundEntryAccess) ((SoundManagerAccess) mc.soundManager).testkit$sounds()).testkit$random().setSeed(42);
        mc.world.random.setSeed(7);
        ASKED.clear();
        listening = Thread.currentThread();
        String[] names = {"mob.pig", "random.explode", "step.stone", "note.harp", "no.such.sound"};
        for (int i = 0; i < 25; i++) mc.world.playSound(X + i, Y + 1, Z, names[i % names.length], 0.25F * (i % 7), 1 + i * 0.01F);
        mc.world.playSound(p, "random.hurt", 1, 1);
        for (int event : new int[]{1000, 1001, 1002, 1004, 2001}) mc.world.worldEvent(null, event, X, Y + 1, Z + 1, 1);
        mc.world.playStreaming("chirp", X, Y + 1, Z);
        listening = null;
        CRC32 all = new CRC32();
        for (String s : ASKED) all.update(s.getBytes());
        return "commands=" + ASKED.size() + " crc=" + Long.toHexString(all.getValue()) + " dice=" + mc.world.random.nextInt();
    }

    static void frame() {
        if (!shoot) return;
        shoot = false;
        Minecraft mc = game;
        int w = mc.displayWidth, h = mc.displayHeight - 80; // a hint about the inventory slides in and out at the top
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glReadBuffer(GL11.GL_BACK);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        byte[] all = new byte[w * h * 4];
        pixels.get(all);
        CRC32 crc = new CRC32();
        crc.update(all);
        int n = SEEN.size();
        SEEN.add((n % 4 == 0 || n % 4 == 3 ? "on  " : "off ") + (n / 4 % 2 == 0 ? "empty " : "gold ") + Long.toHexString(crc.getValue()));
    }

    private static Minecraft game;
}
