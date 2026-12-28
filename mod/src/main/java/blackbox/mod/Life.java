package blackbox.mod;

import blackbox.core.EntityTick;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;

/** What we remember about one entity. Lies on the entity itself, as {@link Born} does, and dies with it. */
public final class Life extends EntityTick.Track {
    /** Added to every entity. */
    public interface Owner {
        Life blackbox$life();
    }

    /** Its spawn is recorded; and so is its end. */
    boolean known, gone;
    /** It came by itself, as gravel of new land does: told only at TRACE. */
    boolean idle;
    /** The tick it was first seen at. Entity.age stands still for falling blocks and TNT. */
    long since;
    /** The number of its kind's name, or -1. */
    int kind = -1;
    /** What {@link Looks} said last, and of which numbers. */
    String look;
    long lookKey;
    boolean looked;
    byte sort;

    // the last writers, and the values as last seen
    Entity target;
    long targetBy;
    /** The target was dead when it was taken: the game takes a dead player and lets go of them in turn, every tick. */
    boolean corpse;
    Path path;
    /** The last path it had to its target: a mob now and then wanders off for a while, and that did not bring it there. */
    long pathBy, chaseBy, fuseBy;
    int chased = -1;

    // the last path told about: the same one found again is not told again
    int pathNumber, passed, repeats;
    long pathTick;
    String pathName, pathWhy;
    int pathTarget = -1; // none, or it is just a place
    PathNode[] nodes;

    /** 0: never looked. 1: saw. 2: did not see. */
    byte sees;
    int seenId;

    // its picture, {@link Renders}
    long drawnIn = -1, hiddenSince;
    String hiddenBy;

    /** TNT: who lit it, when somebody did. */
    String litBy;

    // projectiles
    String hit, block;
    long hitBy;
    boolean stuck;

    static Life of(Entity e) {
        return ((Owner) e).blackbox$life();
    }
}
