package net.godwand.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface IceParticleAccessor {
    @Accessor("x") double godwand$x();
    @Accessor("y") double godwand$y();
    @Accessor("z") double godwand$z();
    @Accessor("xo") void godwand$setXo(double v);
    @Accessor("yo") void godwand$setYo(double v);
    @Accessor("zo") void godwand$setZo(double v);
}
