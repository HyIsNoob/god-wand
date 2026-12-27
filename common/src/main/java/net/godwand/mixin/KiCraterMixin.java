package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.locks.LockSupport;

/** Vanilla treats a section without a mesh as a wall. The wide shot starts in sky that has never
 * been built, so the search for visible sections stops at the lens and hides the whole world.
 * Fast flight reaches such sky too. */
@Mixin(LevelRenderer.class)
abstract class KiCraterMixin {
    @Shadow private SectionRenderDispatcher sectionRenderDispatcher;
    @Shadow private ViewArea viewArea;
    @Shadow private ClientLevel level;
    @Unique private final List<SectionRenderDispatcher.RenderSection> godwand$walls = new ArrayList<>();
    // Sections the queue took but has not returned, with the mesh they had at that moment.
    @Unique private final Map<SectionRenderDispatcher.RenderSection, SectionRenderDispatcher.CompiledSection> godwand$queued = new IdentityHashMap<>();
    @Unique private long godwand$lastFrame;
    @Unique private SectionBufferBuilderPack[] godwand$buffers;
    @Unique private ForkJoinPool godwand$workers;

    /** Fast flight outruns the terrain builder, and vanilla hides whoever is inside a section it has not built. */
    @Inject(method = "isSectionCompiled", at = @At("HEAD"), cancellable = true, require = 0)
    private void godwand$keepFlyer(net.minecraft.core.BlockPos pos, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (KiClient.outruns(pos)) cir.setReturnValue(true);
    }

    @Inject(method = "compileSections", at = @At("HEAD"), require = 0)
    private void godwand$openView(CallbackInfo ci) {
        // Sodium or Embeddium: these sections are not on screen, and can lie outside the world height.
        if (net.godwand.neoforge.client.crimson.KiTerrain.REPLACED) return;
        boolean wide = KiClient.wideShot();
        if (!wide && !KiClient.outrunsTerrain() || viewArea == null) {
            godwand$queued.clear();
            KiClient.unmeshed = 0;
            if (godwand$buffers != null) {
                godwand$workers.shutdown();
                for (var buffers : godwand$buffers) buffers.close();
                godwand$buffers = null;
            }
            return;
        }
        var light = level.getLightEngine();
        RenderRegionCache cache = new RenderRegionCache();
        int air = 256, unlit = 0;
        for (var section : viewArea.sections) {
            if (!section.isDirty()) continue;
            SectionPos at = SectionPos.of(section.getOrigin());
            // Beyond the loaded chunks a section never becomes ready, so nothing may wait for it.
            if (!section.hasAllNeighbors()) continue;
            if (!light.lightOnInSection(at)) {
                if (KiClient.craterSection(section.getOrigin())) unlit++;
                continue;
            }
            if (level.getChunk(at.x(), at.z()).isSectionEmpty(at.y())) {
                // Nothing to mesh, only the see-through flag changes.
                if (air-- <= 0) continue;
                sectionRenderDispatcher.rebuildSectionSync(section, cache);
                section.setNotDirty();
            } else if (KiClient.craterSection(section.getOrigin())) godwand$walls.add(section);
        }
        // The queue hands back a few meshes per frame and shares them with the whole forest, which left
        // see-through walls for seconds. Mesh them here within a budget. The fireball covers the first pass.
        KiClient.Opening crater = KiClient.opening;
        long now = System.nanoTime(), stop = now + KiClient.wallBudget(now - godwand$lastFrame);
        godwand$lastFrame = now;
        if (crater == null || !wide) {
            godwand$walls.clear();
            KiClient.unmeshed = 0;
            return;
        }
        godwand$queued.entrySet().removeIf(entry -> entry.getKey().isDirty() || entry.getKey().getCompiled() != entry.getValue());
        godwand$walls.addAll(godwand$queued.keySet());
        godwand$walls.sort(Comparator.comparingDouble(section ->
                // Rock that was buried until now has no faces at all, so the sky shows through it.
                (section.getCompiled().hasNoRenderableLayers() ? 0 : 1e6)
                        + crater.order(section.getBoundingBox().getCenter())));
        if (godwand$buffers == null) {
            godwand$buffers = new SectionBufferBuilderPack[Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 6)];
            for (int i = 0; i < godwand$buffers.length; i++) godwand$buffers[i] = new SectionBufferBuilderPack();
            godwand$workers = new ForkJoinPool(godwand$buffers.length);
        }
        int done = 0;
        while (done < godwand$walls.size() && System.nanoTime() < stop) {
            var batch = godwand$walls.subList(done, Math.min(done + godwand$buffers.length, godwand$walls.size()));
            var meshes = new CompletableFuture<?>[batch.size()];
            for (int i = 0; i < meshes.length; i++) {
                Object task = batch.get(i).createCompileTask(cache);
                var buffers = godwand$buffers[i];
                meshes[i] = CompletableFuture.supplyAsync(() -> ((KiMeshTaskMixin) task).godwand$run(buffers), godwand$workers)
                        .thenCompose(mesh -> mesh);
            }
            // A mesh is complete only after this thread has sent it to the graphics card.
            var all = CompletableFuture.allOf(meshes);
            while (!all.isDone()) {
                sectionRenderDispatcher.uploadAllPendingUploads();
                LockSupport.parkNanos(50_000);
            }
            all.join();
            for (int i = 0; i < meshes.length; i++) {
                godwand$buffers[i].clearAll();
                batch.get(i).setNotDirty();
                godwand$queued.remove(batch.get(i));
            }
            done += meshes.length;
        }
        for (var section : godwand$walls.subList(done, godwand$walls.size())) godwand$queued.put(section, section.getCompiled());
        int waiting = unlit + godwand$walls.size() - done;
        godwand$walls.clear();
        KiClient.unmeshed = waiting;
    }
}
