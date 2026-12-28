package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;

import java.util.List;

import static testkit.Scenario.*;

/** layers: runs against a wall, sinks a hair into the ground, blocks change; then the layers of the viewer show why. */
final class LayerScenarios {
    static final int END = 330;

    /** Where from and at which tick the viewer looks. */
    record Look(String name, long tick, double x, double y, double z, float yaw, float pitch) {
    }

    static final List<Look> LOOKS = List.of(
            new Look("wall", 100, X + 3.5, Y + 3.8, Z + 1, 65, 25),
            new Look("sunk", 164, X + 3.5, Y + 3.4, Z + 0.5, 90, 28),
            new Look("changed", 200, X + 0.5, Y + 6, Z - 6, 0, 30));

    private LayerScenarios() {
    }

    static void tick(int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (t) {
            case 10 -> {
                set("saveOnJump", false);
                set("saveOnDamage", false);
                for (int x = X - 10; x <= X + 10; x++) for (int z = Z - 10; z <= Z + 10; z++) for (int y = Y - 5; y < Y; y++) mc.world.setBlock(x, y, z, Block.STONE.id);
                for (int x = X - 2; x <= X + 2; x++) for (int y = 1; y < 3; y++) mc.world.setBlock(x, Y + y, Z + 4, Block.PLANKS.id);
                p.yaw = p.prevYaw = 0;
            }
            case 60 -> p.updateKey(mc.options.forwardKey.code, true);
            case 120 -> {
                p.updateKey(mc.options.forwardKey.code, false);
                p.setPosition(X + 0.5, Y + 1 + 1.62, Z + 0.5); //
            }
            case 125 -> p.updateKey(mc.options.forwardKey.code, true);
            case 170 -> {
                p.updateKey(mc.options.forwardKey.code, false);
                place(p, Y + 1);
            }
            case 200 -> {
                mc.world.setBlock(X + 2, Y + 1, Z + 2, Block.GOLD_BLOCK.id);
                mc.world.setBlock(X, Y + 1, Z + 4, 0);
                mc.world.setBlock(X + 1, Y + 1, Z + 4, Block.WOOL.id, 14);
            }
            case 240 -> save("key");
            default -> {
            }
        }
    }
}
