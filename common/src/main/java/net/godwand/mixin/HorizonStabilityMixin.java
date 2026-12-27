package net.godwand.mixin;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/** Only the shipped pocket arena qualifies. Vanilla still evaluates every other stem and registry. */
@Mixin(WorldDimensions.class)
abstract class HorizonStabilityMixin {
    @Inject(method = "checkStability", at = @At("HEAD"), cancellable = true)
    private static void godwand$arena(ResourceKey<LevelStem> key, LevelStem stem,
                                     CallbackInfoReturnable<Lifecycle> result) {
        if (!key.location().toString().equals("godwand:horizon") || !stem.type().is(BuiltinDimensionTypes.OVERWORLD)
                || !(stem.generator() instanceof FlatLevelSource flat)) return;
        var settings = flat.settings();
        if (!settings.getBiome().is(Biomes.THE_VOID) || settings.structureOverrides().isEmpty()
                || settings.structureOverrides().get().size() != 0) return;
        var layers = settings.getLayers();
        if (layers.size() != 128) return;
        var floor = layers.get(127);
        if (floor == null || !floor.is(Blocks.BEDROCK)) return;
        for (int i = 0; i < 127; i++) {
            var layer = layers.get(i);
            if (layer == null || !layer.is(Blocks.AIR)) return;
        }
        result.setReturnValue(Lifecycle.stable());
    }

    // Older versions also mark the whole registry experimental purely by counting dimensions.
    @Redirect(method = "bake", at = @At(value = "INVOKE",
            target = "Lcom/mojang/serialization/Lifecycle;experimental()Lcom/mojang/serialization/Lifecycle;", remap = false),
            require = 0)
    private Lifecycle godwand$dimensionCount(Registry<LevelStem> loaded) {
        Set<String> keys = new HashSet<>();
        loaded.keySet().forEach(id -> keys.add(id.toString()));
        ((WorldDimensions)(Object)this).levels().forEach(key -> keys.add(key.location().toString()));
        return keys.equals(Set.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end", "godwand:horizon"))
                ? Lifecycle.stable() : Lifecycle.experimental();
    }
}
