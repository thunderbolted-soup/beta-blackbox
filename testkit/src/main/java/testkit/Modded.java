package testkit;

import net.mine_diver.unsafeevents.listener.EventListener;
import net.minecraft.achievement.Achievement;
import net.minecraft.achievement.Achievements;
import net.minecraft.block.Block;
import net.minecraft.stat.Stat;
import net.modificationstation.stationapi.api.event.registry.StatRegistryEvent;
import net.modificationstation.stationapi.api.registry.StatRegistry;
import net.modificationstation.stationapi.api.util.Identifier;

/** What another mod adds: an achievement and a counter of its own. */
public final class Modded {
    static Achievement achievement;
    static Stat stat;

    @EventListener
    public void register(StatRegistryEvent event) {
        achievement = event.register(Identifier.of("testkit:first"), new Achievement(StatRegistry.ACHIEVEMENT_AUTO_ID, "testkit", 5, 5, Block.STONE, Achievements.CRAFT_FURNACE)) instanceof Achievement a ? a : null;
        stat = event.register(Identifier.of("testkit:counter"), new Stat(777777, "Test kit = counter"));
    }
}
