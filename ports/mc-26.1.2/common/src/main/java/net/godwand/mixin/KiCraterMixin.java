package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.IdentityHashMap;
import java.util.Map;

/** This version meshes on several threads by itself. The smoke only has to know how many crater walls are still on their way. */
@Mixin(LevelRenderer.class)
abstract class KiCraterMixin {
    @Shadow @Final private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;
    // Sections sent off, with the mesh they had at that moment.
    @Unique private final Map<SectionRenderDispatcher.RenderSection, SectionMesh> godwand$queued = new IdentityHashMap<>();

    @Inject(method = "compileSections", at = @At("HEAD"))
    private void godwand$count(Camera camera, CallbackInfo ci) {
        if (!KiClient.wideShot() || KiClient.opening == null) godwand$queued.clear();
        else {
            godwand$queued.entrySet().removeIf(entry -> entry.getKey().getSectionMesh() != entry.getValue());
            for (var section : visibleSections) if (section.isDirty() && section.hasAllNeighbors() && KiClient.craterSection(section.getRenderOrigin()))
                godwand$queued.put(section, section.getSectionMesh());
        }
        KiClient.unmeshed = godwand$queued.size();
    }
}
