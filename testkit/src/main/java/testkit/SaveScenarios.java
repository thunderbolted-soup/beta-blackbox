package testkit;

import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import static testkit.Scenario.*;

/**
 * Saving again and again, in any scenario. -Dtestkit.saves=FROM,EVERY,COUNT saves moments one by one; take
 * -Dblackbox.afterSeconds=0 with it, or they become one. -Dtestkit.demo=FROM,TO records a demo between these ticks.
 * -Dtestkit.spoil=TICK treats what the moments share as other programs do: one piece is held, one is cut, one is gone.
 */
final class SaveScenarios {
    private static final int[] SAVES = numbers("testkit.saves"), DEMO = numbers("testkit.demo");
    private static final int SPOIL = Integer.getInteger("testkit.spoil", -1);
    private static final List<FileChannel> HELD = new ArrayList<>();

    private SaveScenarios() {
    }

    private static int[] numbers(String property) {
        String all = System.getProperty(property, "");
        return all.isEmpty() ? null : java.util.Arrays.stream(all.split(",")).mapToInt(Integer::parseInt).toArray();
    }

    static void also(int t) {
        if (SAVES != null && t >= SAVES[0] && (t - SAVES[0]) % SAVES[1] == 0 && (t - SAVES[0]) / SAVES[1] < SAVES[2]) save("key");
        if (DEMO != null && t == DEMO[0]) say("demo began: " + recorder("startDemo"));
        if (DEMO != null && t == DEMO[1]) {
            recorder("stopDemo");
            say("demo ended");
        }
        if (t == SPOIL) spoil();
    }

    private static void spoil() {
        try {
            List<Path> pieces = new ArrayList<>();
            try (DirectoryStream<Path> folders = Files.newDirectoryStream(Path.of("blackbox", "moments"), "*.chunks")) {
                for (Path folder : folders) try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
                    files.forEach(pieces::add);
                }
            }
            pieces.sort(null);
            // held as an archiver holds it: nobody else may read, write or delete it
            HELD.add(FileChannel.open(pieces.get(0), StandardOpenOption.READ, com.sun.nio.file.ExtendedOpenOption.NOSHARE_READ, com.sun.nio.file.ExtendedOpenOption.NOSHARE_WRITE, com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE));
            byte[] half = java.util.Arrays.copyOf(Files.readAllBytes(pieces.get(1)), (int) Files.size(pieces.get(1)) / 2);
            Files.write(pieces.get(1), half);
            Files.delete(pieces.get(2));
            say("held " + pieces.get(0).getFileName() + ", cut " + pieces.get(1).getFileName() + ", deleted " + pieces.get(2).getFileName() + " of " + pieces.size());
        } catch (Exception e) {
            say("FAILED spoil: " + e);
        }
    }
}
