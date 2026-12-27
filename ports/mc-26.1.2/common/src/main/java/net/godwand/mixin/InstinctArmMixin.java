package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/** Bend only the skin and sleeve during the power-up and beam draw. The bent arm hangs under the vanilla
 * part, whose own box is hidden meanwhile, so held items and later poses still follow the vanilla arm. */
@Mixin(value = PlayerModel.class, priority = 2200)
abstract class InstinctArmMixin {
    @Shadow @Final private boolean slim;
    @Shadow @Final public ModelPart leftSleeve;
    @Shadow @Final public ModelPart rightSleeve;
    @Unique private ModelPart[] godwand$vanilla, godwand$arms;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void godwand$build(ModelPart root, boolean slim, CallbackInfo ci) {
        var model = (PlayerModel) (Object) this;
        godwand$vanilla = new ModelPart[] {model.rightArm, model.leftArm, rightSleeve, leftSleeve};
        godwand$arms = new ModelPart[] {
            godwand$arm(40, 16, false), godwand$arm(32, 48, true),
            godwand$arm(40, 32, false), godwand$arm(48, 48, true)
        };
        for (int i = 0; i < 4; i++)
            ((KiPartAccessor) (Object) godwand$vanilla[i]).godwand$children().put("godwand_bent", godwand$arms[i]);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void godwand$flex(AvatarRenderState state, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), bend = 0;
        int only = 0;
        if (mc.level != null && mc.level.getEntity(state.id) instanceof LivingEntity player) {
            bend = KiClient.elbow(player, pt);
            only = KiClient.bentArm(player, pt);
        }
        for (int i = 0; i < 4; i++) {
            boolean bent = bend >= .001f && (only == 0 || (i & 1) == only - 1);
            ModelPart arm = godwand$arms[i];
            // Leave the flag alone when it is not ours: other mods hide parts too.
            if (bent != arm.visible) godwand$vanilla[i].skipDraw = bent;
            arm.visible = bent;
            if (!bent) continue;
            arm.xRot = .58f * bend;
            arm.getChild("forearm").xRot = -bend;
            arm.getChild("joint").xRot = -.5f * bend;
        }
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
        var arm = new ModelPart(List.of(upper), Map.of("forearm", forearm, "joint", joint));
        arm.visible = false;
        return arm;
    }
}
