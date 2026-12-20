package net.godwand.mixin;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

/** Refresh only the exposed rim after the bulk of the carving packets have arrived. */
@Mixin(LevelRenderer.class)
abstract class KiCraterMixin {
    @Shadow @Final private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;
    @Shadow private SectionRenderDispatcher sectionRenderDispatcher;
    @Unique private final Set<BlockPos> godwand$refreshed = new HashSet<>();

    @Inject(method = "compileSections", at = @At("HEAD"), require = 0)
    private void godwand$refreshRim(CallbackInfo ci) {
        if (!KiClient.openingCrater()) {
            godwand$refreshed.clear();
            return;
        }
        int budget = 3;
        RenderRegionCache cache = new RenderRegionCache();
        for (var section : visibleSections) {
            BlockPos origin = section.getOrigin();
            if (!KiClient.craterSection(origin) || !godwand$refreshed.add(origin.immutable())) continue;
            sectionRenderDispatcher.rebuildSectionSync(section, cache);
            section.setNotDirty();
            if (--budget == 0) break;
        }
    }
}
