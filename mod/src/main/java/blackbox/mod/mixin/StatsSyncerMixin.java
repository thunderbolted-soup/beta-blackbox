package blackbox.mod.mixin;

import blackbox.mod.Statistics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.stat.StatsSyncer;
import org.spongepowered.asm.mixin.Mixin;

import java.io.File;
import java.util.Map;

/** Runs on threads of its own, except when a screen is opened or closed: then on the game's. */
@Mixin(StatsSyncer.class)
abstract class StatsSyncerMixin {
    @WrapMethod(method = "loadStats(Ljava/io/File;)Ljava/util/Map;")
    private Map blackbox$read(File file, Operation<Map> original) {
        long start = System.nanoTime();
        Map stats = original.call(file);
        Statistics.file(true, file, stats, null, start);
        return stats;
    }

    @WrapMethod(method = "save(Ljava/util/Map;Ljava/io/File;Ljava/io/File;Ljava/io/File;)V")
    private void blackbox$save(Map stats, File file, File temp, File old, Operation<Void> original) {
        long start = System.nanoTime();
        Throwable error = null;
        try {
            original.call(stats, file, temp, old);
        } catch (Throwable t) {
            error = t;
            throw t;
        } finally {
            Statistics.file(false, file, stats, error, start);
        }
    }
}
