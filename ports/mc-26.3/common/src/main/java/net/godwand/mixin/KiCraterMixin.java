package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.SectionPos;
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
    @Shadow private ViewArea viewArea;
    @Shadow @Final private LevelRenderState levelRenderState;
    // Sections sent off, with the mesh they had at that moment.
    @Unique private final Map<SectionRenderDispatcher.RenderSection, SectionMesh> godwand$queued = new IdentityHashMap<>();

    @Inject(method = "compileSections", at = @At("HEAD"))
    private void godwand$count(CameraRenderState camera, CallbackInfo ci) {
        if (!KiClient.wideShot() || KiClient.opening == null) godwand$queued.clear();
        else {
            godwand$queued.entrySet().removeIf(entry -> entry.getKey().getSectionMesh() != entry.getValue());
            for (var update : levelRenderState.sectionUpdateRenderStates) {
                var origin = SectionPos.of(update.sectionNode()).origin();
                var section = KiClient.craterSection(origin) ? viewArea.getRenderSectionAt(origin) : null;
                if (section != null) godwand$queued.put(section, section.getSectionMesh());
            }
        }
        KiClient.unmeshed = godwand$queued.size();
    }
}
