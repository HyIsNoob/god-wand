package net.godwand.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Queued presses, so a rebound wand key can hand its clicks to Attack/Use. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("clickCount") int godwand$getClickCount();
    @Accessor("clickCount") void godwand$setClickCount(int count);
}
