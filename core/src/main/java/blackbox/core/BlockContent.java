package blackbox.core;

/** What is in a block that can have something in it, from this tick on. */
public final class BlockContent {
    public long tick;
    public int x, y, z;
    /** As the game calls it in its files: Chest, Furnace, Trap, Sign, MobSpawner, RecordPlayer, Music, Piston. */
    public String type;
    /** Slot by slot: "0:minecraft:stone*3,5:minecraft:coal:1*2". Empty when nothing is in it or it has no slots. */
    public String holds;
    /** Everything the game itself would save, but for the place and the numbers in clocks. */
    public String nbt;
    /** "BurnTime=1599-1 CookTime=3+1": the number at this tick and what is added in every tick from here on. */
    public String clocks;
    /** It is not there any more; the rest is how it was. */
    public boolean gone;

    BlockContent(Tile t, long tick, boolean gone, java.util.List<String> names) {
        this.tick = tick;
        this.gone = gone;
        x = t.x;
        y = t.y;
        z = t.z;
        type = t.type < names.size() ? names.get(t.type) : "?" + t.type;
        holds = t.holds;
        nbt = t.nbt;
        clocks = t.clocks(names);
    }
}
