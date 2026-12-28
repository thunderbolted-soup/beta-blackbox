package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.world.LightType;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

import static testkit.CauseScenarios.keepOnlySeconds;
import static testkit.Scenario.*;

/**
 * lamps: forty lamps that blink and a roof that opens and shuts, noon that becomes night, rain, storm, lightning; then light
 * spoiled on purpose in two ways: as Shineko writes it, and in the array behind everybody's back. Needs -Dtestkit.light=N
 * for bbx same. -Dtestkit.keep=SECONDS deletes the beginning.
 */
final class LightScenarios {
    private LightScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("lamps")) return false;
        ClientPlayerEntity p = mc.player;
        int last = Integer.getInteger("testkit.ticks", 2300);
        if (t == 20 && Integer.getInteger("testkit.keep", 0) > 0) keepOnlySeconds(Integer.getInteger("testkit.keep"));
        if (t > 30 && t < 700) {
            if (t % 10 == 0) for (int i = 0; i < 40; i++) mc.world.setBlock(X - 40 + i % 8 * 11, Y + 6, Z - 24 + i / 8 * 12, (t / 10 + i) % 3 == 0 ? Block.GLOWSTONE.id : 0);
            if (t % 70 == 0) for (int x = X - 6; x <= X + 6; x++) for (int z = Z - 6; z <= Z + 6; z++) mc.world.setBlock(x, Y + 4, z, t % 140 == 0 ? Block.STONE.id : 0);
        }
        if (t % 10 == 0 || t > 200 && t < 206 || t > 498 && t < 510) WorldScenarios.people();
        switch (t) {
            case 200 -> mc.world.setTime(mc.world.getTime() / 24000 * 24000 + 37000); // as a night's sleep does it
            case 250 -> mc.world.getProperties().setRaining(true);
            case 300 -> mc.world.getProperties().setThundering(true);
            case 500 -> mc.world.spawnGlobalEntity(new LightningEntity(mc.world, X + 30, Y, Z));
            case 600 -> mc.world.getProperties().setRaining(false);
            case 750 -> {
                for (int i = 0; i < 125; i++) { // the block of wrong light: 13 where it is dark, 2 where it is day
                    mc.world.getChunk(1, 0).setLight(LightType.BLOCK, 5 + i % 5, Y + 20 + i / 25, 5 + i / 5 % 5, 13);
                    ((FlattenedChunk) mc.world.getChunk(-1, 0)).sections[(Y + 4) >> 4].setLight(LightType.SKY, 5 + i % 5, (Y + 4 + i / 25) & 15, 5 + i / 5 % 5, 2);
                }
                say("spoiled at tick " + recorder("tick") + ": of blocks 13 around (23," + (Y + 22) + ",7), of the sky 2 around (-9," + (Y + 6) + ",7)");
            }
            default -> {
            }
        }
        if (t > 800) speed = 4;
        p.velocityX = p.velocityZ = 0;
        if (t == last) save("key");
        if (t == last + 80) mc.scheduleStop();
        return true;
    }
}
