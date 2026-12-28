package testkit;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.JukeboxBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.block.entity.NoteBlockBlockEntity;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.inventory.Inventory;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.chunk.Chunk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** What is in every block near the player that can have something in it, by the fields of the game. bbx same reads it. */
final class InsideTruth {
    private InsideTruth() {
    }

    static void write(Minecraft mc, long tick) throws IOException {
        List<String> lines = new ArrayList<>();
        int centerX = (int) Math.floor(mc.player.x) >> 4, centerZ = (int) Math.floor(mc.player.z) >> 4;
        for (int cx = centerX - 20; cx <= centerX + 20; cx++) for (int cz = centerZ - 20; cz <= centerZ + 20; cz++) {
            if (!mc.world.getChunkSource().isChunkLoaded(cx, cz)) continue;
            Chunk chunk = mc.world.getChunk(cx, cz);
            for (Object o : chunk.blockEntities.values()) if (!((BlockEntity) o).isRemoved()) lines.add(line((BlockEntity) o));
        }
        Files.write(Path.of("truth", String.format("t%07d.inside", tick)), lines);
    }

    private static String line(BlockEntity e) {
        NbtCompound nbt = new NbtCompound();
        e.writeNbt(nbt);
        StringBuilder s = new StringBuilder().append(e.x).append(',').append(e.y).append(',').append(e.z).append('\t').append(nbt.getString("id")).append('\t');
        if (e instanceof Inventory in) {
            boolean first = true;
            for (int i = 0; i < in.size(); i++) {
                if (in.getStack(i) == null) continue;
                s.append(first ? "" : ",").append(i).append(':').append(EntityTruth.stack(in.getStack(i)));
                first = false;
            }
        }
        if (e instanceof FurnaceBlockEntity f) s.append("\tBurnTime=").append(f.burnTime).append("\tCookTime=").append(f.cookTime).append("\tfuelTime=").append(f.fuelTime);
        if (e instanceof MobSpawnerBlockEntity m) s.append("\tDelay=").append(m.spawnDelay).append("\tEntityId=\"").append(m.getSpawnedEntityId()).append('"');
        if (e instanceof JukeboxBlockEntity j && j.recordId > 0) s.append("\tRecord=").append(j.recordId);
        if (e instanceof NoteBlockBlockEntity n) s.append("\tnote=").append(n.note).append('b');
        if (e instanceof PistonBlockEntity p) s.append("\tprogress*2=").append((int) (p.getProgress(0) * 2)).append("\tlastProgress*2=").append((int) (p.getProgress(1) * 2))
                .append("\tblockState={Name:\"").append(net.modificationstation.stationapi.api.registry.BlockRegistry.INSTANCE.getId(net.minecraft.block.Block.BLOCKS[p.getPushedBlockId()])).append('"').append("\tblockData=").append(p.getPushedBlockData());
        if (nbt.contains("Text1")) for (int i = 1; i <= 4; i++) s.append("\tText").append(i).append("=\"").append(nbt.getString("Text" + i).replace("Tester", "player")).append('"');
        return s.toString();
    }
}
