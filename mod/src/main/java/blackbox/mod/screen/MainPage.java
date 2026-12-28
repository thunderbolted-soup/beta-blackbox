package blackbox.mod.screen;

import blackbox.mod.Config;
import blackbox.mod.Keys;
import blackbox.mod.Words;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/** All that is needed in everyday play. */
public final class MainPage extends Page {
    private static final List<String> MODES = Arrays.asList("normal", "detailed", "custom");
    private static final double[] MINUTES = {1, 2, 3, 5, 10, 15, 20, 30, 45, 60}, SECONDS = {0, 5, 10, 15, 20, 30, 45, 60},
            GIGABYTES = {0.5, 1, 2, 3, 5, 10, 20, 30, 50},
            SPEEDS = {2, 4, 8, 12, 16, 24, 32, 48, 64};
    private static final int DETAILS = 1, STATE = 2;

    public MainPage(Screen back) {
        super(back, "blackbox.title", null);
        onOff("recording", () -> Config.MAIN.recording);
        rows.add(new Row.Choice("mode", () -> Words.get("blackbox.mode." + Config.MAIN.mode),
                by -> set("mode", MODES.get(Math.floorMod(MODES.indexOf(Config.MAIN.mode) + by, MODES.size()))))
                .about(() -> Words.get("blackbox.mode." + Config.MAIN.mode + ".about")));
        whole("keepMinutes", MINUTES, () -> Config.MAIN.keepMinutes, "blackbox.minutes");
        whole("afterSeconds", SECONDS, () -> Config.MAIN.afterSeconds, "blackbox.seconds");
        rows.add(new Row.Steps("diskGb", GIGABYTES, () -> Config.MAIN.diskGb, v -> set("diskGb", v), v -> Words.get("blackbox.gigabytes", number(v))));
        onOff("saveOnDamage", () -> Config.MAIN.saveOnDamage);
        onOff("saveOnDeath", () -> Config.MAIN.saveOnDeath);
        onOff("saveOnCrash", () -> Config.MAIN.saveOnCrash);
        onOff("saveOnJump", () -> Config.MAIN.saveOnJump);
        onOff("saveOnThreads", () -> Config.MAIN.saveOnThreads);
        onOff("screenshots", () -> Config.MAIN.screenshots);
        onOff("messages", () -> Config.MAIN.messages);
        whole("cameraSpeed", SPEEDS, () -> Config.MAIN.cameraSpeed, "blackbox.blocksASecond");
        onOff("viewerHints", () -> Config.MAIN.viewerHints);
    }

    private static void set(String name, Object value) {
        Config.set(name, value, "screen");
    }

    private void onOff(String name, BooleanSupplier now) {
        rows.add(new Row.Choice(name, () -> Words.get(now.getAsBoolean() ? "blackbox.on" : "blackbox.off"), by -> set(name, !now.getAsBoolean())));
    }

    private void whole(String name, double[] steps, DoubleSupplier now, String unit) {
        rows.add(new Row.Steps(name, steps, now, v -> set(name, (int) v), v -> Words.get(unit, number(v))));
    }

    static String number(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** The keys as they are set now: nobody remembers them. */
    @Override
    protected String about() {
        StringBuilder s = new StringBuilder();
        for (String key : new String[]{"save", "demo", "mode"}) {
            String name = Keys.name(key);
            if (name != null) s.append(s.length() == 0 ? "" : "   ").append(name).append(": ").append(Words.get("blackbox.key." + key));
        }
        return s.toString();
    }

    @Override
    protected void more(List<ButtonWidget> buttons) {
        int side = Math.min(120, width / 2 - 68);
        buttons.add(new ButtonWidget(DETAILS, width / 2 - 64 - side, height - 26, side, 20, Words.get("blackbox.details") + "..."));
        buttons.add(new ButtonWidget(STATE, width / 2 + 64, height - 26, side, 20, Words.get("blackbox.state") + "..."));
    }

    @Override
    protected void pressed(int button) {
        minecraft.setScreen(button == DETAILS ? new DetailsPage(this) : new StatePage(this));
    }
}
