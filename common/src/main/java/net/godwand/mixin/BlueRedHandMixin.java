package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.item.GodWandItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blue/Red & Fuga in first person: substitutes ItemStack.EMPTY instead of manually drawing a second arm and cancelling,
 * so Vanilla AND hand-animation mods like Punchy! render one single bare hand cleanly with our cast motion.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class BlueRedHandMixin {
    @Shadow
    private void renderPlayerArm(PoseStack pose, MultiBufferSource buffer, int light, float equipped, float swing, HumanoidArm arm) {}

    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true)
    private ItemStack godwand$hideWandForBareHand(ItemStack stack) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.isInvisible() || stack.isEmpty()) return stack;
        if (stack.getItem() instanceof GodWandItem
                && stack == player.getMainHandItem()
                && (net.godwand.client.BlueRedHand.bareHand(player)
                    || net.godwand.neoforge.client.crimson.CrimsonClient.singleHand())) {
            return ItemStack.EMPTY;
        }
        return stack;
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER, ordinal = 0))
    private void godwand$bareHandPose(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack stack,
                                      float equipped, PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
        if (hand == InteractionHand.MAIN_HAND && net.godwand.neoforge.client.crimson.CrimsonClient.singleHand()) {
            net.godwand.neoforge.client.crimson.CrimsonClient.animateHand(pose, partial);
            return;
        }
        if (hand != InteractionHand.MAIN_HAND || player.isInvisible() || !net.godwand.client.BlueRedHand.bareHand(player)) return;
        if (player.getOffhandItem().isEmpty() && net.godwand.client.BlueRedHand.hasOffhandClasp(player, partial)) {
            pose.pushPose();
            net.godwand.client.BlueRedHand.firstPersonOffhand(pose, player, partial);
            this.renderPlayerArm(pose, buffer, light, 0.0f, 0.0f, player.getMainArm().getOpposite());
            pose.popPose();
        }
        net.godwand.client.BlueRedHand.firstPerson(pose, player, partial);
    }
}
