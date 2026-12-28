package blackbox.mod.mixin;

import blackbox.mod.Sounds;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import paulscode.sound.Channel;
import paulscode.sound.Library;
import paulscode.sound.Source;

import java.util.HashMap;

/** Runs on the threads of the sound system. */
@Mixin(value = Library.class, remap = false)
abstract class LibraryMixin {
    @Shadow protected HashMap sourceMap;
    @Shadow protected String[] streamingChannelSourceNames, normalChannelSourceNames;

    /** 28 sounds and 4 songs at once is all there is. The next one takes the place of another, and the game never learns of it. */
    @WrapMethod(method = "getNextChannel")
    private Channel blackbox$channel(Source source, Operation<Channel> original) {
        String[] names = source == null ? null : source.toStream ? this.streamingChannelSourceNames : this.normalChannelSourceNames;
        String[] before = names == null ? null : names.clone();
        Channel channel = original.call(source);
        if (before == null) return channel;
        if (channel == null) Sounds.displaced(null, source.sourcename);
        else for (int i = 0; i < before.length; i++) {
            if (before[i] == null || before[i].equals(names[i])) continue;
            Source old = (Source) this.sourceMap.get(before[i]);
            if (old != null && old != source && old.playing()) Sounds.displaced(before[i], source.sourcename);
        }
        return channel;
    }
}
