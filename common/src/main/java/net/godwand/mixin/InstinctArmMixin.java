package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/** Bend only the skin and sleeve during the power-up and beam draw. The vanilla parts, held items
 * and shared player renderer are left intact for subsequent draws. */
@Mixin(PlayerModel.class)
abstract class InstinctArmMixin {
    @Shadow @Final private boolean slim;
    @Unique private float godwand$bend;
    @Unique private int godwand$only;
    @Unique private boolean godwand$shifted;
    @Unique private float godwand$headZ, godwand$bodyZ;
    @Unique private ModelPart[] godwand$arms;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void godwand$prepare(LivingEntity player, float walk, float stride, float age, float yaw,
                                 float pitch, CallbackInfo ci) {
        // PlayerModel is reused. Vanilla resets the arm offsets each frame but
        // leaves head.z and body.z alone, including after an interrupted cast.
        var model = (PlayerModel<?>)(Object)this;
        if (godwand$shifted) {
            model.head.z = godwand$headZ;
            model.body.z = godwand$bodyZ;
        }
        float pt = age - player.tickCount;
        godwand$shifted = KiClient.poweringUp(player, pt);
        if (godwand$shifted) {
            godwand$headZ = model.head.z;
            godwand$bodyZ = model.body.z;
        }
        godwand$bend = KiClient.elbow(player, pt);
        godwand$only = KiClient.bentArm(player, pt);
    }

    @Inject(method = "bodyParts", at = @At("RETURN"), cancellable = true)
    private void godwand$flex(CallbackInfoReturnable<Iterable<ModelPart>> ci) {
        if (godwand$bend < .001f) return;
        var player = (PlayerModel<?>)(Object)this;
        if (godwand$arms == null) {
            godwand$arms = new ModelPart[] {
                godwand$arm(40, 16, false), godwand$arm(32, 48, true),
                godwand$arm(40, 32, false), godwand$arm(48, 48, true)
            };
        }
        var parts = new ArrayList<ModelPart>(11);
        for (ModelPart part : ci.getReturnValue()) {
            int i = part == player.rightArm ? 0 : part == player.leftArm ? 1
                    : part == player.rightSleeve ? 2 : part == player.leftSleeve ? 3 : -1;
            if (i < 0 || !part.visible || part.skipDraw || godwand$only != 0 && (i & 1) != godwand$only - 1) {
                parts.add(part);
                continue;
            }
            ModelPart arm = godwand$arms[i];
            arm.copyFrom(part);
            arm.xRot += .58f * godwand$bend;
            arm.getChild("forearm").xRot = -godwand$bend;
            arm.getChild("joint").xRot = -.5f * godwand$bend;
            parts.add(arm);
        }
        ci.setReturnValue(parts);
    }

    @Unique private ModelPart godwand$arm(int u, int v, boolean left) {
        int width = slim ? 3 : 4;
        float x = left ? -1 : 1 - width;
        float layer = (u == 48 || v == 32) ? .25f : 0;
        var faces = EnumSet.allOf(Direction.class);
        var upper = new ModelPart.Cube(u, v, x, -2, -2, width, 6, 4, layer, layer, layer, false, 64, 64, faces);
        var lower = new ModelPart.Cube(u, v + 6, x, 0, -2, width, 6, 4, layer, layer, layer, false, 64, 64, faces);
        var forearm = new ModelPart(List.of(lower), Map.of());
        forearm.y = 4;
        // Two middle rows of skin bridge the outside of the bent elbow.
        var joint = new ModelPart(List.of(new ModelPart.Cube(u, v + 5, x, -1, -2, width, 2, 4,
                layer-.012f, layer+.14f, layer-.012f, false, 64, 64, faces)), Map.of());
        joint.y = 4;
        return new ModelPart(List.of(upper), Map.of("forearm", forearm, "joint", joint));
    }
}
