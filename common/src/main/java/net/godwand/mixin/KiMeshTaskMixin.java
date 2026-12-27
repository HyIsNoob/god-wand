package net.godwand.mixin;

import net.minecraft.client.renderer.SectionBufferBuilderPack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.concurrent.CompletableFuture;

/** The task class is package private. Crater walls run it on several threads at once. */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$CompileTask")
public interface KiMeshTaskMixin {
    @Invoker("doTask")
    CompletableFuture<?> godwand$run(SectionBufferBuilderPack buffers);
}
