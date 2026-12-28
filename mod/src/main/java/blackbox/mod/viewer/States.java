package blackbox.mod.viewer;

import blackbox.mod.Chunks;
import net.minecraft.block.Block;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.api.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** The states of the recording as the game that shows it knows them. A block of a mod that is not here becomes sponge. */
final class States {
    private final List<String> names;
    private final List<BlockState> known = new ArrayList<>();
    final Set<String> missing = new TreeSet<>();

    States(List<String> names) {
        this.names = names;
    }

    /** @param state 0 is air, others are the number of the name plus one */
    BlockState get(int state) {
        if (state == 0) return net.modificationstation.stationapi.api.block.States.AIR.get();
        while (known.size() < state) known.add(null);
        BlockState s = known.get(state - 1);
        if (s == null) known.set(state - 1, s = named(state - 1));
        return s;
    }

    /** A damaged recording can speak of a name that it has lost, and a mod can call its block whatever it likes. */
    private BlockState named(int number) {
        String name = number < names.size() ? names.get(number) : "?" + number;
        try {
            return find(name);
        } catch (RuntimeException e) {
            missing.add(name);
            return Block.SPONGE.getDefaultState();
        }
    }

    private BlockState find(String name) {
        int id = name.indexOf('['), space = name.indexOf(' ');
        String key = name.substring(0, id >= 0 ? id : space >= 0 ? space : name.length());
        Block block = BlockRegistry.INSTANCE.get(Identifier.of(key));
        if (block == null || !key.equals(String.valueOf(BlockRegistry.INSTANCE.getId(block)))) {
            missing.add(key);
            return Block.SPONGE.getDefaultState();
        }
        String properties = id < 0 ? "" : name.substring(id, name.lastIndexOf(']') + 1);
        for (BlockState s : block.getStateManager().getStates()) {
            String other = Chunks.name(s);
            int from = other.indexOf('[');
            if (properties.equals(from < 0 ? "" : other.substring(from, other.lastIndexOf(']') + 1))) return s;
        }
        return block.getDefaultState();
    }
}
