package net.godwand.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniforms;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class GodWandGeometryTest {
    @Test void submitsVisibleGeometryWithTheNativeDrawArgumentOrder() throws Exception {
        var client=mock(Minecraft.class,RETURNS_DEEP_STUBS);
        var renderer=Minecraft.class.getDeclaredField("gameRenderer");
        renderer.setAccessible(true);
        renderer.set(client,mock(net.minecraft.client.renderer.GameRenderer.class,RETURNS_DEEP_STUBS));
        var device=mock(GpuDevice.class,RETURNS_DEEP_STUBS);
        var encoder=mock(CommandEncoder.class);
        var pass=mock(RenderPass.class);
        var sequential=mock(RenderSystem.AutoStorageIndexBuffer.class,RETURNS_DEEP_STUBS);
        var uniforms=mock(DynamicUniforms.class,RETURNS_DEEP_STUBS);
        when(device.createCommandEncoder()).thenReturn(encoder);
        when(encoder.createRenderPass(any(),any(),any(),any(),any())).thenReturn(pass);
        try(var clients=mockStatic(Minecraft.class);var render=mockStatic(RenderSystem.class)) {
            clients.when(Minecraft::getInstance).thenReturn(client);
            render.when(RenderSystem::getDevice).thenReturn(device);
            render.when(RenderSystem::getDynamicUniforms).thenReturn(uniforms);
            render.when(() -> RenderSystem.getSequentialBuffer(any())).thenReturn(sequential);
            GodWandGeometry.enableBlend();GodWandGeometry.additiveBlend();
            GodWandGeometry.disableCull();GodWandGeometry.depthMask(false);GodWandGeometry.colored();
            var vertices=GodWandGeometry.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for(int i=0;i<4;i++) vertices.addVertex(i%2,i/2,-2).setColor(255,255,255,255);
            GodWandGeometry.draw(vertices.buildOrThrow());
            GodWandGeometry.textured();
            GodWandGeometry.setShaderTexture(0,net.minecraft.resources.Identifier.fromNamespaceAndPath("godwand","textures/effect/atomic_dome.png"));
            var textured=GodWandGeometry.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(int i=0;i<4;i++) textured.addVertex(i%2,i/2,-2).setUv(i%2,i/2).setColor(255,255,255,255);
            GodWandGeometry.draw(textured.buildOrThrow());
            render.when(RenderSystem::getModelViewMatrix).thenReturn(new Matrix4f());
            GodWandGeometry.deferFlush();
            verify(device,never()).createCommandEncoder();
            GodWandGeometry.flushDeferred();
            GodWandGeometry.flushDeferred();
            // Blaze3D: base vertex, first index, index count, instance count; batched in one render pass.
            verify(pass,times(2)).drawIndexed(0,0,6,1);
            verify(pass).close();
            render.verify(() -> RenderSystem.queueFencedTask(any()),times(2));
        } finally {
            GodWandGeometry.reset();GodWandGeometry.colored();GodWandGeometry.depthMask(true);
            GodWandGeometry.enableCull();GodWandGeometry.defaultBlendFunc();GodWandGeometry.disableBlend();
        }
    }

    @Test void deferredCameraSnapshotIsIndependentAndResetCancelsIt() throws Exception {
        GodWandGeometry.reset();
        var snapshot=GodWandGeometry.class.getDeclaredField("deferredView");
        snapshot.setAccessible(true);
        try(var render=mockStatic(RenderSystem.class)) {
            var view=new Matrix4f().rotateY(.42f);
            var expected=new Matrix4f(view);
            render.when(RenderSystem::getModelViewMatrix).thenReturn(view);
            GodWandGeometry.deferFlush();
            view.identity();
            org.junit.jupiter.api.Assertions.assertEquals(expected,snapshot.get(null));
            GodWandGeometry.reset();
            org.junit.jupiter.api.Assertions.assertNull(snapshot.get(null));
            GodWandGeometry.flushDeferred();
            render.verify(RenderSystem::getDevice,never());
        } finally { GodWandGeometry.reset(); }
    }

    @Test void registeredPipelinesUseIsolatedGodWandShaders() {
        var pipelines=new java.util.ArrayList<com.mojang.blaze3d.pipeline.RenderPipeline>();
        GodWandGeometry.initialize(pipelines::add);
        org.junit.jupiter.api.Assertions.assertFalse(pipelines.isEmpty());
        var cl=GodWandGeometry.class.getClassLoader();
        for(var p:pipelines) {
            String vs=p.getVertexShader().getPath();
            String fs=p.getFragmentShader().getPath();
            org.junit.jupiter.api.Assertions.assertTrue(vs.startsWith("core/godwand_")||vs.startsWith("core/domain_"),
                    () -> "Pipeline "+p.getLocation()+" must not borrow vanilla vertex shader "+vs);
            org.junit.jupiter.api.Assertions.assertTrue(fs.startsWith("core/godwand_")||fs.startsWith("core/domain_"),
                    () -> "Pipeline "+p.getLocation()+" must not borrow vanilla fragment shader "+fs);
            org.junit.jupiter.api.Assertions.assertNotNull(cl.getResource("assets/minecraft/shaders/"+vs+".vsh"),
                    () -> "Missing vertex shader resource for "+vs);
            org.junit.jupiter.api.Assertions.assertNotNull(cl.getResource("assets/minecraft/shaders/"+fs+".fsh"),
                    () -> "Missing fragment shader resource for "+fs);
        }
    }
}
