package blackbox.mod.viewer;

import blackbox.mod.mixin.WorldAccess;
import blackbox.mod.viewer.mixin.StorageViewAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SingleplayerInteractionManager;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.stat.Stats;

/** Stands behind the list of recordings when somebody has come to it out of a game: enters the same world again. */
public final class Again extends Screen {
    private final String folder, name;
    private boolean begun;

    private Again(String folder, String name) {
        this.folder = folder;
        this.name = name;
    }

    /** It is a world on this computer, and there is a folder to enter it from again. */
    public static boolean can(Minecraft mc) {
        return mc.world != null && !mc.isWorldRemote() && ((WorldAccess) mc.world).blackbox$storage() instanceof StorageViewAccess;
    }

    /** As the button "Save and quit to title" does it, but on to the recordings. */
    public static void leave(Minecraft mc) {
        Again again = new Again(((StorageViewAccess) ((WorldAccess) mc.world).blackbox$storage()).blackbox$folder().getName(), mc.world.getProperties().getName());
        mc.stats.increment(Stats.LEAVE_GAME, 1);
        mc.setWorld(null);
        mc.setScreen(new RecordingsScreen(again));
    }

    /** Not when the screen is opened: the game is in the middle of that then. */
    @Override
    public void tick() {
        if (begun) return;
        begun = true;
        minecraft.interactionManager = new SingleplayerInteractionManager(minecraft);
        minecraft.startGame(folder, name, 0);
        minecraft.setScreen(null);
    }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        renderBackground();
    }
}
