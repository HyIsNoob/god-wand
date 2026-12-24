package net.godwand.mixin;

import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(QuadrupedModel.class)
public interface KiQuadrupedAccessor {
    @Accessor("rightHindLeg") ModelPart godwand$rightHindLeg();
    @Accessor("leftHindLeg") ModelPart godwand$leftHindLeg();
    @Accessor("rightFrontLeg") ModelPart godwand$rightFrontLeg();
    @Accessor("leftFrontLeg") ModelPart godwand$leftFrontLeg();
}
