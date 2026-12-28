package blackbox.mod.viewer;

import net.minecraft.client.InteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** What the game asks to touch the world. In a recording nothing can be touched. */
final class Hands extends InteractionManager {
    Hands(Minecraft mc) {
        super(mc);
        noTick = true;
    }

    @Override
    public PlayerEntity createPlayer(World world) {
        return new Puppet(minecraft, world);
    }

    @Override
    public void attackBlock(int x, int y, int z, int side) {
    }

    @Override
    public boolean breakBlock(int x, int y, int z, int side) {
        return false;
    }

    @Override
    public boolean interactItem(PlayerEntity player, World world, ItemStack item) {
        return false;
    }

    @Override
    public boolean interactBlock(PlayerEntity player, World world, ItemStack item, int x, int y, int z, int side) {
        return false;
    }

    @Override
    public void interactEntity(PlayerEntity player, Entity entity) {
    }

    @Override
    public void attackEntity(PlayerEntity player, Entity target) {
    }

    @Override
    public boolean canBeRendered() {
        return false;
    }
}
