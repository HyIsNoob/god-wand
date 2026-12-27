package net.godwand.fabric.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.godwand.client.DomainEvents;
import net.godwand.client.DomainEvents.RenderLevelStageEvent.Stage;
import net.godwand.neoforge.client.DomainMusic;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

final class DomainHooks {
    static void install() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener(){
            private ShaderInstance horizon;
            public ResourceLocation getFabricId(){return new ResourceLocation("godwand","domain_shaders");}
            public void onResourceManagerReload(ResourceManager resources){
                CrimsonClient.reload();
                VoidClient.reload();
                if(horizon!=null)horizon.close();
                horizon=null;
                VoidClient.register(new DomainEvents.RegisterShadersEvent(resources,(shader,target)->{
                    horizon=shader;
                    target.accept(shader);
                }));
            }
        });
        ItemTooltipCallback.EVENT.register((stack,context,lines)->VoidClient.hint(new DomainEvents.ItemTooltipEvent(stack,lines)));
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            VoidClient.tick();
            CrimsonClient.tick();
            DomainMusic.update();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{
            // Fabric may notify us on Netty. GPU cleanup requires the client context.
            client.execute(() -> {
                VoidClient.disconnect();
                DomainMusic.logout();
            });
        });
        WorldRenderEvents.BEFORE_ENTITIES.register(context->draw(context,Stage.AFTER_CUTOUT_BLOCKS));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context->{
            draw(context,Stage.AFTER_TRANSLUCENT_BLOCKS);
            draw(context,Stage.AFTER_PARTICLES);
        });
        WorldRenderEvents.LAST.register(context->draw(context,Stage.AFTER_LEVEL));
        HudRenderCallback.EVENT.register((graphics,partial)->{
            VoidClient.counter(graphics);
            CrimsonClient.hud(graphics);
        });
    }
    private static void draw(WorldRenderContext c,Stage stage) {
        var frame=new DomainEvents.RenderLevelStageEvent(stage,c.camera(),new Matrix4f(c.matrixStack().last().pose()),
                new Matrix4f(c.projectionMatrix()),c.tickDelta());
        VoidClient.draw(frame);
        CrimsonClient.render(frame);
        CrimsonClient.signal(frame);
    }
}
