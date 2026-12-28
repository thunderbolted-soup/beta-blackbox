package testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.Block;
import net.minecraft.client.InteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SingleplayerInteractionManager;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.util.Timer;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import testkit.InteractScenarios;
import testkit.Scenario;

/** Opens a throwaway world and lets {@link Scenario} play in it. Never shipped to the user. */
@Mixin(value = Minecraft.class, priority = 1500) // after the recorder, so that what a scenario does is inside a recorded tick
public abstract class MinecraftMixin {
    @Shadow private Timer timer;
    @Shadow public World world;
    @Shadow public Screen currentScreen;
    @Shadow public InteractionManager interactionManager;
    @Shadow public ClientPlayerEntity player;

    @Shadow public abstract void startGame(String worldName, String name, long seed);

    @Shadow public abstract void setScreen(Screen screen);

    @Unique private boolean testkit$started;

    @Inject(method = "tick", at = @At("HEAD"))
    private void testkit$tick(CallbackInfo ci) {
        if (Boolean.getBoolean("testkit.led")) return; // the agent leads the game
        if (this.world == null && !this.testkit$started && this.currentScreen instanceof TitleScreen) {
            this.testkit$started = true;
            this.testkit$open();
        } else if (this.world == null && this.testkit$started) {
            testkit.FaultScenarios.menu((Minecraft) (Object) this);
            testkit.PlayScenarios.menu((Minecraft) (Object) this, this::testkit$open);
        } else if (this.testkit$started && this.world != null && this.player != null) {
            Scenario.tick((Minecraft) (Object) this);
            this.timer.tpsScale = Scenario.speed;
        }
    }

    @Unique
    private void testkit$open() {
        this.interactionManager = new SingleplayerInteractionManager((Minecraft) (Object) this);
        this.startGame("bbx-test", "bbx-test", Long.getLong("testkit.seed", 12345L));
        this.setScreen(null);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void testkit$ticked(CallbackInfo ci) {
        testkit.WorldScenarios.ticked((Minecraft) (Object) this);
    }

    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
    private void testkit$noPause(CallbackInfo ci) {
        if (!testkit.InputScenarios.escape) ci.cancel(); // the window may not have focus
    }

    /** A window without focus sleeps 10 ms in every frame, and what is measured would drown in it. */
    @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;isActive()Z", remap = false))
    private boolean testkit$awake(Operation<Boolean> original) {
        return Scenario.AWAKE || original.call();
    }

    /** A held button, without a hand on the mouse. */
    @ModifyArg(method = "tick", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;handleMouseDown(IZ)V"))
    private boolean testkit$dig(boolean held) {
        return held || InteractScenarios.digging;
    }

    @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V"))
    private void testkit$timed(Minecraft self, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(self);
        Scenario.ticked(System.nanoTime() - start);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;onFrameUpdate(F)V"))
    private void testkit$frame(CallbackInfo ci) {
        Scenario.frame();
    }
}
