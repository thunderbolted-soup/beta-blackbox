package blackbox.mod.viewer;

import blackbox.core.Shelf;
import net.minecraft.client.texture.TextureManager;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.LinkedBlockingDeque;
import javax.imageio.ImageIO;

/** The last picture of every recording in the list, and how it ended for the player. Found out on a thread of its own, for the rows on the screen first. */
final class Covers {
    /** A texture of the game has to be a power of two high and wide. */
    static final int WIDE = 128, HIGH = 72, SIZE = 128;

    static final class Cover {
        Shelf.Story story;
        private BufferedImage picture;
        private int texture = -1;
        private volatile boolean ready;

        boolean ready() {
            return ready;
        }
    }

    private record Asked(Path file, long bytes) {
    }

    /** Kept while the game runs: a cover does not change. */
    private static final Map<Asked, Cover> ALL = new java.util.concurrent.ConcurrentHashMap<>();
    private static final LinkedBlockingDeque<Asked> WANTED = new LinkedBlockingDeque<>();
    private static Thread worker;

    private Covers() {
    }

    /** On the game thread. What is not known yet is asked for. */
    static Cover of(Shelf.Item item) {
        if (item.broken != null) return null;
        Asked a = new Asked(item.file, item.bytes());
        Cover c = ALL.get(a);
        if (c == null) {
            ALL.put(a, c = new Cover());
            WANTED.addFirst(a); // what one looks at now comes before what one has scrolled past
            if (worker == null || !worker.isAlive()) {
                worker = new Thread(Covers::work, "Blackbox looks into recordings");
                worker.setDaemon(true);
                worker.setPriority(Thread.MIN_PRIORITY);
                worker.start();
            }
        }
        return c;
    }

    private static void work() {
        try {
            while (true) {
                Asked a = WANTED.poll(30, java.util.concurrent.TimeUnit.SECONDS);
                if (a == null) return;
                Cover c = ALL.get(a);
                if (c == null) continue;
                try {
                    Shelf.Story s = Shelf.story(a.file);
                    if (s.picture != null) c.picture = small(ImageIO.read(new ByteArrayInputStream(s.picture)));
                    s.picture = null;
                    c.story = s;
                } catch (java.io.IOException | RuntimeException e) { // the row says less, that is all
                    Viewer.LOG.info("{} has no cover: {}", a.file.getFileName(), e.toString());
                }
                c.ready = true;
            }
        } catch (InterruptedException e) {
            // the game ends
        }
    }

    /** The middle of it, as wide as a cover is. */
    private static BufferedImage small(BufferedImage from) {
        if (from == null) return null;
        int wide = Math.min(from.getWidth(), from.getHeight() * WIDE / HIGH), high = Math.min(from.getHeight(), from.getWidth() * HIGH / WIDE);
        int x = (from.getWidth() - wide) / 2, y = (from.getHeight() - high) / 2;
        // half and half again: at once only one point in fifteen would be looked at
        BufferedImage now = from.getSubimage(x, y, wide, high);
        while (now.getWidth() >= WIDE * 2 && now.getHeight() >= HIGH * 2) now = scaled(now, now.getWidth() / 2, now.getHeight() / 2, now.getWidth() / 2, now.getHeight() / 2);
        return scaled(now, WIDE, HIGH, SIZE, SIZE);
    }

    private static BufferedImage scaled(BufferedImage from, int wide, int high, int roomWide, int roomHigh) {
        BufferedImage to = new BufferedImage(roomWide, roomHigh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = to.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(from, 0, 0, wide, high, null);
        g.dispose();
        return to;
    }

    /** The texture, or -1 when there is no picture. On the game thread. */
    static int texture(Cover c, TextureManager textures) {
        if (c.texture < 0 && c.ready && c.picture != null) c.texture = textures.load(c.picture);
        return c.texture;
    }

    /** The list is closed: the pictures stay, the video card gets its memory back. */
    static void letGo(TextureManager textures) {
        for (Cover c : ALL.values()) if (c.texture >= 0) {
            textures.delete(c.texture);
            c.texture = -1;
        }
        WANTED.clear();
        ALL.values().removeIf(c -> !c.ready);
    }
}
