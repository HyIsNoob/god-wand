package net.godwand.forge.client;

import net.godwand.client.DomainEvents;
import net.godwand.client.DomainRoll;
import net.godwand.neoforge.client.DomainMusic;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

public final class DomainHooks {
    static void shaders(RegisterShadersEvent event) {
        CrimsonClient.reload();
        VoidClient.reload();
        VoidClient.register(new DomainEvents.RegisterShadersEvent(event.getResourceProvider(),event::registerShader));
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event) {
        if(event.phase==TickEvent.Phase.START){
            DomainRoll.degrees=0;
            VoidClient.beginFrame();
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        VoidClient.tick();
        CrimsonClient.tick();
        DomainMusic.update();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        VoidClient.disconnect();
        DomainMusic.logout();
    }
    @SubscribeEvent public static void move(MovementInputUpdateEvent event) {
        VoidClient.movement(new DomainEvents.MovementInputUpdateEvent(event.getInput()));
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        VoidClient.hint(new DomainEvents.ItemTooltipEvent(event.getItemStack(),event.getToolTip()));
    }
    @SubscribeEvent public static void player(RenderPlayerEvent.Pre event) {
        var player=new DomainEvents.RenderPlayerEvent(event.getEntity(),event.getPartialTick());
        CrimsonClient.alignModel(player);
        CrimsonClient.waterInsert(player);
        if(player.canceled)event.setCanceled(true);
    }
    @SubscribeEvent public static void hand(RenderHandEvent event) {
        var hand=new DomainEvents.RenderHandEvent(event.getHand(),event.getPoseStack(),event.getMultiBufferSource(),
            event.getPackedLight(),event.getPartialTick());
        VoidClient.hand(hand);
        if(!hand.canceled)CrimsonClient.hand(hand);
        if(hand.canceled)event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        var input=new DomainEvents.InputEvent(false,event.getScrollDelta());
        CrimsonClient.wheel(input);
        if(input.canceled)event.setCanceled(true);
    }
    @SubscribeEvent public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        if(!event.isAttack()&&!event.isUseItem())return;
        var input=new DomainEvents.InputEvent(event.isAttack(),0);
        CrimsonClient.interact(input);
        if(input.canceled){
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var view=new DomainEvents.ViewportEvent(event.getYaw(),event.getPitch(),event.getRoll()+DomainRoll.degrees);
        VoidClient.arrivalShake(view);
        event.setYaw(view.yaw);
        event.setPitch(view.pitch);
        event.setRoll(view.roll);
    }
    @SubscribeEvent public static void lens(ViewportEvent.ComputeFov event) {
        event.setFOV(CrimsonClient.lens(event.getFOV(),event.usedConfiguredFov()));
    }
    // The client predicts arrow hits too, and would bounce a dodged arrow off the body until the server corrects it.
    @SubscribeEvent public static void passing(net.minecraftforge.event.entity.ProjectileImpactEvent event) {
        if(event.getProjectile().level().isClientSide&&event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit
                &&net.godwand.neoforge.client.crimson.KiClient.evading(hit.getEntity()))
            event.setImpactResult(net.minecraftforge.event.entity.ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Pre event) {
        if(net.godwand.neoforge.client.crimson.KiClient.cutscene()){
            net.godwand.neoforge.client.crimson.KiClient.hud(event.getGuiGraphics());
            event.setCanceled(true);
            return;
        }
        if(net.godwand.neoforge.client.crimson.DisintegrationClient.cutscene()){
            net.godwand.neoforge.client.crimson.DisintegrationClient.hud(event.getGuiGraphics());
            event.setCanceled(true);
            return;
        }
        var cancel=new DomainEvents.Cancel();
        VoidClient.hud(cancel);
        CrimsonClient.cinematic(cancel);
        if(cancel.canceled){
            event.setCanceled(true);
            if(net.godwand.client.EaPortable.hideHud())net.godwand.client.EaPortable.renderHud(event.getGuiGraphics());
        }
    }
    @SubscribeEvent public static void overlay(RenderGuiEvent.Post event) {
        VoidClient.counter(event.getGuiGraphics());
        CrimsonClient.hud(event.getGuiGraphics());
    }
    // Forge 47 dispatches AFTER_LEVEL from GameRenderer with its projection pose
    // stack. Preserve the world view from LevelRenderer for the final composite.
    private static Matrix4f worldView;
    @SubscribeEvent(priority=EventPriority.HIGH) public static void draw(RenderLevelStageEvent event) {
        var s=event.getStage();
        var stage=s==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS?DomainEvents.RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS:
            s==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS?DomainEvents.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS:
            s==RenderLevelStageEvent.Stage.AFTER_PARTICLES?DomainEvents.RenderLevelStageEvent.Stage.AFTER_PARTICLES:
            s==RenderLevelStageEvent.Stage.AFTER_LEVEL?DomainEvents.RenderLevelStageEvent.Stage.AFTER_LEVEL:null;
        if(stage==null)return;
        Matrix4f view=new Matrix4f(event.getPoseStack().last().pose());
        if(s==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || s==RenderLevelStageEvent.Stage.AFTER_PARTICLES)
            worldView=new Matrix4f(view);
        if(s==RenderLevelStageEvent.Stage.AFTER_LEVEL && worldView!=null){
            view=worldView;
            worldView=null;
        }
        var frame=new DomainEvents.RenderLevelStageEvent(stage,event.getCamera(),view,
                new Matrix4f(event.getProjectionMatrix()),event.getPartialTick());
        VoidClient.draw(frame);
        CrimsonClient.render(frame);
        CrimsonClient.signal(frame);
    }
}
