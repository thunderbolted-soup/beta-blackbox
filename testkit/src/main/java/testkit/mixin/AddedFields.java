package testkit.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Fields of another mod that no event tells about. */
@Mixin(LivingEntity.class)
abstract class AddedFields implements testkit.Added {
    @Unique private int testkit$power;
    @Unique private float testkit$timer;
    @Unique private Entity testkit$friend;
    @Unique private String testkit$note;

    @Override
    public void testkit$added(int power, Entity friend, String note) {
        this.testkit$power = power;
        this.testkit$friend = friend;
        this.testkit$note = note;
    }

    @Override
    public void testkit$count() {
        this.testkit$timer += 0.5F;
    }
}
