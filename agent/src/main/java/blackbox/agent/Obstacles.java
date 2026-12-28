package blackbox.agent;

import blackbox.core.Event;
import blackbox.core.InTheWay;
import blackbox.core.Level;
import blackbox.core.Recorder;

import java.util.Arrays;
import java.util.List;

/**
 * move.step and move.boxes of the player in the plain game, written as the mod writes them: blackbox.mod.Collisions. The boxes are
 * asked for just before the game asks for them itself, with the whole of the move. What sneaking or a cobweb cuts off it afterwards
 * is not seen here, so there is no "cut".
 */
final class Obstacles {
    private static final int BOX = InTheWay.BOX;

    private final Access of;
    private final Recorder recorder;
    private final Vanilla game;
    private Object world;
    private boolean moving;
    private final double[] asked = new double[3], from = new double[BOX];
    private double[] boxes = new double[16 * BOX];
    private Object[] owners = new Object[16];
    private int count;

    // the last ones told about: standing still would repeat them every tick
    private double[] toldBoxes, toldMove;
    private String toldBy;

    Obstacles(Access of, Recorder recorder, Vanilla game) {
        this.of = of;
        this.recorder = recorder;
        this.game = game;
    }

    void meet() {
        moving = false;
        toldBoxes = toldMove = null;
        toldBy = null;
    }

    void begin(Object world, Object me, double x, double y, double z) throws Exception {
        this.world = world;
        asked[0] = x;
        asked[1] = y;
        asked[2] = z;
        Object box = of.box.get(me);
        copy(box, from, 0);
        List<?> found = (List<?>) of.getEntityCollisions.invoke(world, me, of.stretch.invoke(box, x, y, z));
        count = found.size();
        if (boxes.length < count * BOX) {
            boxes = new double[count * BOX * 2];
            owners = new Object[count * 2];
        }
        for (int i = 0; i < count; i++) copy(owners[i] = found.get(i), boxes, i * BOX);
        moving = true;
    }

    void end(Object me, String who) throws Exception {
        if (!moving) return;
        moving = false;
        double[] to = new double[BOX];
        copy(of.box.get(me), to, 0);
        if (toldBoxes == null || !Arrays.equals(toldBoxes, Arrays.copyOf(boxes, count * BOX))) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < count; i++) all.append(i == 0 ? "" : " ").append(name(i)).append(InTheWay.shape(boxes, i));
            recorder.event(new Event(Level.DEBUG, "move", "boxes", who).with("count", count).with("boxes", count == 0 ? "none" : all.toString()));
            toldBoxes = Arrays.copyOf(boxes, count * BOX);
        }
        String by = InTheWay.told(InTheWay.blockers(from, asked, boxes, count), i -> {
            try {
                return name(i);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        double[] move = {asked[0], asked[1], asked[2], to[0] - from[0], to[1] - from[1], to[2] - from[2]};
        if (by.equals(toldBy) && Arrays.equals(move, toldMove)) return;
        toldBy = by;
        toldMove = move;
        Event step = new Event(Level.DEBUG, "move", "step", who).with("askX", move[0]).with("askY", move[1]).with("askZ", move[2])
                .with("gotX", move[3]).with("gotY", move[4]).with("gotZ", move[5]).with("by", by);
        if (move[4] > Math.max(asked[1], 0) + 1e-6) step.with("up", "stepped");
        recorder.event(step);
    }

    private String name(int box) throws Exception {
        int at = box * BOX, x = (int) Math.floor(boxes[at]), y = (int) Math.floor(boxes[at + 1]), z = (int) Math.floor(boxes[at + 2]);
        String place = "@(" + x + "," + y + "," + z + ")";
        if ((Boolean) of.isPosLoaded.invoke(world, x, y, z)) {
            int id = (Integer) of.blockAt.invoke(world, x, y, z);
            Object block = id == 0 ? null : ((Object[]) of.allBlocks.get(null))[id];
            if (block != null) return named(block) + place;
        }
        for (Object e : ((List<?>) of.entities.get(world)).toArray()) if (of.box.get(e) == owners[box]) return game.who(e);
        return "unknown" + place;
    }

    private String named(Object block) throws ReflectiveOperationException {
        String key = (String) of.translationKey.invoke(block);
        return key == null ? "block" : key.substring(Math.max(key.indexOf('.'), key.indexOf(':')) + 1).replaceAll("\\s", "_");
    }

    private void copy(Object box, double[] to, int at) throws IllegalAccessException {
        for (int i = 0; i < BOX; i++) to[at + i] = of.corners[i].getDouble(box);
    }
}
