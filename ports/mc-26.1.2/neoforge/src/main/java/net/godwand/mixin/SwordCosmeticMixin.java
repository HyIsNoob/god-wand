package net.godwand.mixin;

import net.minecraft.client.renderer.item.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.godwand.client.render.GodWandItemModel;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemModelResolver.class)
abstract class SwordCosmeticMixin {
    @Unique private static GodWandItemModel godwand$display;
    @Inject(method="appendItemLayers", at=@At("HEAD"), cancellable=true)
    private void godwand$cosmetic(ItemStackRenderState state, ItemStack stack, ItemDisplayContext mode,
                                  Level level, ItemOwner owner, int seed, CallbackInfo ci) {
        if (net.godwand.item.CosmeticSwords.skin(stack) == null) return;
        if (godwand$display == null) godwand$display = new GodWandItemModel(new org.joml.Matrix4f());
        godwand$display.update(state,stack,(ItemModelResolver)(Object)this,mode,
                level instanceof ClientLevel cl ? cl : null,owner,seed);
        ci.cancel();
    }
}
