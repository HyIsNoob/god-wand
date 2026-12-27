package net.godwand.mixin;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class HorizonStabilityTest {
    @Test
    void arenaStaysStableAfterAnotherModReadsItsBiomeSettings() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = VanillaRegistries.createLookup();
        var biome = lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_VOID);
        var settings = new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of())
                .withBiomeAndLayers(List.of(new FlatLayerInfo(127, Blocks.AIR), new FlatLayerInfo(1, Blocks.BEDROCK)),
                        Optional.of(HolderSet.direct()), biome);
        settings.adjustGenerationSettings(biome);
        assertNull(settings.getLayers().get(0), "the state other mods leave behind");

        var stem = new LevelStem(lookup.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD),
                new FlatLevelSource(settings));
        var check = HorizonStabilityMixin.class.getDeclaredMethod("godwand$arena", ResourceKey.class, LevelStem.class, CallbackInfoReturnable.class);
        check.setAccessible(true);
        var result = new CallbackInfoReturnable<Lifecycle>("checkStability", true);
        check.invoke(null, ResourceKey.create(Registries.LEVEL_STEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand", "horizon")), stem, result);
        assertEquals(Lifecycle.stable(), result.getReturnValue());
    }
}
