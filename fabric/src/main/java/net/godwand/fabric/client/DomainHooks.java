package net.godwand.fabric.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.godwand.client.DomainEvents.*;
import net.godwand.client.DomainEvents.RenderLevelStageEvent.Stage;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.godwand.neoforge.client.DomainMusic;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

final class DomainHooks {
    private static ShaderInstance horizon;

    static void reload(ResourceManager manager){
        CrimsonClient.reload();
        VoidClient.reload();
        if(horizon!=null){horizon.close();horizon=null;}
        VoidClient.register(new RegisterShadersEvent(manager,(s,install)->{
            horizon=s;
            install.accept(s);
        }));
    }

    static void init(){
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            CrimsonClient.tick();
            VoidClient.tick();
            DomainMusic.update();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{
            // Fabric may notify us on Netty. GPU cleanup requires the client context.
            mc.execute(() -> {
                VoidClient.disconnect();
                DomainMusic.logout();
            });
        });
        ItemTooltipCallback.EVENT.register((stack,context,flag,lines)->VoidClient.hint(new ItemTooltipEvent(stack,lines)));
        WorldRenderEvents.START.register(ctx->VoidClient.beginFrame());
        WorldRenderEvents.BEFORE_ENTITIES.register(ctx->render(ctx,Stage.AFTER_CUTOUT_BLOCKS));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx->render(ctx,Stage.AFTER_TRANSLUCENT_BLOCKS));
        WorldRenderEvents.LAST.register(ctx->render(ctx,Stage.AFTER_LEVEL));
        HudRenderCallback.EVENT.register((g,dt)->{
            CrimsonClient.hud(g);
            VoidClient.counter(g);
        });
    }
    private static void render(WorldRenderContext ctx,Stage stage){
        var frame=new RenderLevelStageEvent(stage,ctx.camera(),new Matrix4f(ctx.positionMatrix()),
            new Matrix4f(ctx.projectionMatrix()),ctx.tickCounter().getGameTimeDeltaPartialTick(false));
        VoidClient.draw(frame);
        CrimsonClient.render(frame);
        if(stage==Stage.AFTER_LEVEL)CrimsonClient.signal(frame);
    }
}
