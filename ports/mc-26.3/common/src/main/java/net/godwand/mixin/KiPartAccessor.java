package net.godwand.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ModelPart.class)
public interface KiPartAccessor {
    @Accessor("cubes") java.util.List<ModelPart.Cube> godwand$cubes();
    @Accessor("children") Map<String, ModelPart> godwand$children();
}
