package net.godwand.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuData;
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
        var uniforms=mock(DynamicGpuData.class,RETURNS_DEEP_STUBS);
        when(device.createCommandEncoder()).thenReturn(encoder);
        when(encoder.createRenderPass(any(),any(),any(),any(),any())).thenReturn(pass);
        try(var clients=mockStatic(Minecraft.class);var render=mockStatic(RenderSystem.class)) {
            clients.when(Minecraft::getInstance).thenReturn(client);
            render.when(RenderSystem::getDevice).thenReturn(device);
            render.when(RenderSystem::getDynamicUniforms).thenReturn(uniforms);
            render.when(() -> RenderSystem.getSequentialBuffer(any())).thenReturn(sequential);
            GodWandGeometry.enableBlend();GodWandGeometry.additiveBlend();
            GodWandGeometry.disableCull();GodWandGeometry.depthMask(false);GodWandGeometry.colored();
            var vertices=GodWandGeometry.begin(PrimitiveTopology.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for(int i=0;i<4;i++) vertices.addVertex(i%2,i/2,-2).setColor(255,255,255,255);
            GodWandGeometry.draw(vertices.buildOrThrow());
            render.when(RenderSystem::getModelViewMatrixCopy).thenReturn(new Matrix4f());
            GodWandGeometry.deferFlush();
            verify(device,never()).createCommandEncoder();
            GodWandGeometry.flushDeferred();
            GodWandGeometry.flushDeferred();
            // RenderPearl: index count, instance count, first index, vertex offset, first instance.
            verify(pass).drawIndexed(6,1,0,0,0);
            verify(pass).close();
            // The game submits once a frame. One more here stalls on the GPU.
            verify(encoder,never()).submit();
            render.verify(() -> RenderSystem.queueFencedTask(any()));
        } finally {
            GodWandGeometry.reset();GodWandGeometry.depthMask(true);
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
            render.when(RenderSystem::getModelViewMatrixCopy).thenReturn(view);
            GodWandGeometry.deferFlush();
            view.identity();
            org.junit.jupiter.api.Assertions.assertEquals(expected,snapshot.get(null));
            GodWandGeometry.reset();
            org.junit.jupiter.api.Assertions.assertNull(snapshot.get(null));
            GodWandGeometry.flushDeferred();
            render.verify(RenderSystem::getDevice,never());
        } finally { GodWandGeometry.reset(); }
    }

    @Test void resolvesTexturesBeforeOpeningRenderPass() throws Exception {
        var client=mock(Minecraft.class,RETURNS_DEEP_STUBS);
        var renderer=Minecraft.class.getDeclaredField("gameRenderer");
        renderer.setAccessible(true);
        renderer.set(client,mock(net.minecraft.client.renderer.GameRenderer.class,RETURNS_DEEP_STUBS));
        var textureManager=mock(net.minecraft.client.renderer.texture.TextureManager.class,RETURNS_DEEP_STUBS);
        when(client.getTextureManager()).thenReturn(textureManager);
        var device=mock(GpuDevice.class,RETURNS_DEEP_STUBS);
        var encoder=mock(CommandEncoder.class);
        var pass=mock(RenderPass.class);
        var sequential=mock(RenderSystem.AutoStorageIndexBuffer.class,RETURNS_DEEP_STUBS);
        var uniforms=mock(DynamicGpuData.class,RETURNS_DEEP_STUBS);
        when(device.createCommandEncoder()).thenReturn(encoder);
        when(encoder.createRenderPass(any(),any(),any(),any(),any())).thenReturn(pass);
        var texId=net.minecraft.resources.Identifier.fromNamespaceAndPath("godwand","textures/misc/sword_rain.png");
        try(var clients=mockStatic(Minecraft.class);var render=mockStatic(RenderSystem.class)) {
            clients.when(Minecraft::getInstance).thenReturn(client);
            render.when(RenderSystem::getDevice).thenReturn(device);
            render.when(RenderSystem::getDynamicUniforms).thenReturn(uniforms);
            render.when(() -> RenderSystem.getSequentialBuffer(any())).thenReturn(sequential);
            GodWandGeometry.enableBlend();GodWandGeometry.defaultBlendFunc();
            GodWandGeometry.disableCull();GodWandGeometry.depthMask(false);GodWandGeometry.textured();
            GodWandGeometry.setShaderTexture(0,texId);
            var vertices=GodWandGeometry.begin(PrimitiveTopology.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(int i=0;i<4;i++) vertices.addVertex(i%2,i/2,-2).setUv(i%2,i/2).setColor(255,255,255,255);
            GodWandGeometry.draw(vertices.buildOrThrow());
            GodWandGeometry.flush(new Matrix4f());
            var order=inOrder(textureManager,device,encoder,pass);
            order.verify(textureManager).getTexture(texId);
            order.verify(device).createCommandEncoder();
            order.verify(encoder).createRenderPass(any(),any(),any(),any(),any());
            order.verify(pass).drawIndexed(6,1,0,0,0);
            order.verify(pass).close();
            verify(encoder,never()).submit();
        } finally {
            GodWandGeometry.reset();GodWandGeometry.colored();GodWandGeometry.depthMask(true);
            GodWandGeometry.enableCull();GodWandGeometry.defaultBlendFunc();GodWandGeometry.disableBlend();
        }
    }

    @Test void registeredPipelinesUseIsolatedGodWandShaders() {
        var pipelines=new java.util.ArrayList<com.mojang.renderpearl.api.pipeline.RenderPipeline>();
        GodWandGeometry.initialize(pipelines::add);
        org.junit.jupiter.api.Assertions.assertFalse(pipelines.isEmpty());
        var cl=GodWandGeometry.class.getClassLoader();
        for(var p:pipelines) {
            var shaders=p.getShaders();
            String vs=shaders.get(com.mojang.renderpearl.api.pipeline.ShaderType.VERTEX).getPath();
            String fs=shaders.get(com.mojang.renderpearl.api.pipeline.ShaderType.FRAGMENT).getPath();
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
