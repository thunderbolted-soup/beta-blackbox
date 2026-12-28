package blackbox.mod.screen;

import blackbox.core.Recorder;
import blackbox.core.Usage;
import blackbox.mod.Blackbox;
import blackbox.mod.Config;
import blackbox.mod.Cost;
import blackbox.mod.DemoMark;
import blackbox.mod.Keys;
import blackbox.mod.Words;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** How recording goes: only to be read, but for the mark on the last moment. */
public final class StatePage extends Page {
    public StatePage(Screen back) {
        super(back, "blackbox.state", "blackbox.state.about");
        rows.add(new Row.Fact("state.now", () -> Words.get(Blackbox.obstacle() == null ? "blackbox.state.going" : Blackbox.obstacle()))
                .about(() -> Words.get("blackbox.state.now.about", Words.get("blackbox.mode." + Config.MAIN.mode))));
        rows.add(new Row.Fact("state.box", () -> time(recorder().boxMillis() / 1000)).about(() -> Words.get("blackbox.state.box.about", size(usage().boxBytes))));
        rows.add(new Row.Fact("state.disk", () -> Words.get("blackbox.state.of", size(usage().momentBytes), size(recorder().settings().diskBytes)))
                .about(() -> Words.get("blackbox.state.disk.about", usage().moments, usage().kept, size(usage().keptBytes))));
        rows.add(new Row.Choice("state.last", () -> Words.get(usage().newest == null ? "blackbox.state.none" : usage().newestKept ? "blackbox.state.kept" : "blackbox.state.loose"),
                by -> {
                    if (usage().newest != null) recorder().keep(usage().newest, !usage().newestKept);
                }).about(() -> usage().newest == null ? Words.get("blackbox.state.last.none") : told(usage().newest)));
        rows.add(new Row.Fact("state.demo", () -> recorder().demoTicks() < 0 ? Words.get("blackbox.state.none") : DemoMark.time(recorder().demoTicks() / 20))
                .about(() -> Keys.name("demo") == null ? Words.get("blackbox.state.demo.noKey") : Words.get("blackbox.state.demo.about", Keys.name("demo"))));
        rows.add(new Row.Fact("state.lost", () -> recorder().gaps() == 0 ? Words.get("blackbox.state.nothing") : Words.get("blackbox.state.times", recorder().gaps()))
                .about(() -> recorder().gaps() == 0 ? Words.get("blackbox.state.lost.about") : Words.get("blackbox.state.lost.some", recorder().lostInAll())));
        rows.add(new Row.Fact("state.cost", () -> millis(Cost.perTick())));
        rows.add(new Row.Fact("state.most", () -> Cost.perTick() < 0 ? Words.get("blackbox.state.soon") : Words.get("blackbox.category." + Cost.most().id))
                .about(() -> Cost.perTick() < 0 ? Words.get("blackbox.state.most.soon") : Words.get("blackbox.state.most.about", millis(Cost.mostPerTick()))));
    }

    private static Recorder recorder() {
        return Blackbox.recorder();
    }

    private static Usage usage() {
        return recorder().usage();
    }

    private static String millis(double ms) {
        return ms < 0 ? Words.get("blackbox.state.soon") : Words.get("blackbox.millis", String.format(Locale.ROOT, "%.2f", ms));
    }

    private static String time(long seconds) {
        return seconds < 60 ? Words.get("blackbox.seconds", seconds) : Words.get("blackbox.minutesSeconds", seconds / 60, seconds % 60);
    }

    private static String size(long bytes) {
        return bytes >= 1L << 30 ? Words.get("blackbox.gigabytes", String.format(Locale.ROOT, bytes % (1L << 30) == 0 ? "%.0f" : "%.1f", bytes / (double) (1L << 30)))
                : bytes < 1 << 20 ? Words.get("blackbox.kilobytes", (bytes + 1023) / 1024)
                : Words.get("blackbox.megabytes", String.format(Locale.ROOT, "%.1f", bytes / (double) (1 << 20)));
    }

    /** 2026-12-23_01-54-50_damage+jump-2.bbx in words. */
    private static String told(String file) {
        String[] parts = file.replaceFirst("(-\\d+)?\\.bbx$", "").split("_", 3);
        if (parts.length < 3) return file;
        List<String> why = new ArrayList<>();
        for (String reason : parts[2].split("\\+")) {
            String key = "blackbox.reason." + reason, said = Words.get(key);
            why.add(said.equals(key) ? reason : said);
        }
        return Words.get("blackbox.state.last.about", parts[1].replace('-', ':'), String.join(", ", why));
    }
}
