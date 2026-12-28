package blackbox.mod;

import blackbox.mod.screen.MainPage;
import net.mine_diver.unsafeevents.listener.EventListener;
import net.minecraft.client.option.KeyBinding;
import net.modificationstation.stationapi.api.client.event.keyboard.KeyStateChangedEvent;
import net.modificationstation.stationapi.api.client.event.option.KeyBindingRegisterEvent;
import org.lwjgl.input.Keyboard;

/** The usual keys are those that neither the game nor any mod of the pack takes. */
public class Keys {
    private static final KeyBinding SAVE = new KeyBinding("key.blackbox.save", Keyboard.KEY_F9);
    private static final KeyBinding DEMO = new KeyBinding("key.blackbox.demo", Keyboard.KEY_F10);
    private static final KeyBinding MODE = new KeyBinding("key.blackbox.mode", Keyboard.KEY_F4);
    private static final KeyBinding SETTINGS = new KeyBinding("key.blackbox.settings", Keyboard.KEY_F12);

    @EventListener
    public void register(KeyBindingRegisterEvent event) {
        event.register(SAVE);
        event.register(DEMO);
        event.register(MODE);
        event.register(SETTINGS);
    }

    @EventListener
    public void pressed(KeyStateChangedEvent event) {
        if (event.environment != KeyStateChangedEvent.Environment.IN_GAME || !Keyboard.getEventKeyState()) return;
        int key = Keyboard.getEventKey();
        if (key == Keyboard.KEY_NONE) return;
        if (key == SETTINGS.code) {
            Blackbox.game().setScreen(new MainPage(null));
        } else if (key == MODE.code) {
            Config.set("mode", Config.nextMode(), "key");
            Config.save();
            Blackbox.show("blackbox.hud.mode." + Config.MAIN.mode);
        } else if (key == SAVE.code || key == DEMO.code) {
            String obstacle = Blackbox.obstacle();
            if (obstacle != null) Blackbox.show(obstacle);
            else if (key == SAVE.code) Blackbox.save("key");
            else Blackbox.toggleDemo();
        }
    }

    /** "F9", or null when the user has taken the key away. */
    public static String name(String of) {
        KeyBinding binding = switch (of) {
            case "save" -> SAVE;
            case "demo" -> DEMO;
            case "mode" -> MODE;
            default -> SETTINGS;
        };
        return binding.code == Keyboard.KEY_NONE ? null : Keyboard.getKeyName(binding.code);
    }
}
