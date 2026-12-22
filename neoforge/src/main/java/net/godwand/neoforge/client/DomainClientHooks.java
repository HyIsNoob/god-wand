package net.godwand.neoforge.client;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.crimson.KiClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid="godwand",value=Dist.CLIENT)
public final class DomainClientHooks {
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        CrimsonClient.tick();
        VoidClient.tick();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void music(ClientTickEvent.Post e){DomainMusic.update();}
    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut e){VoidClient.disconnect();DomainMusic.logout();}
    // The client predicts arrow hits too, and would bounce a dodged arrow off the body until the server corrects it.
    @SubscribeEvent public static void passing(net.neoforged.neoforge.event.entity.ProjectileImpactEvent e){
        if(e.getEntity().level().isClientSide&&e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit
                &&KiClient.evading(hit.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Pre e){VoidClient.beginFrame();}
    @SubscribeEvent public static void movement(MovementInputUpdateEvent e){
        VoidClient.movement(new DomainEvents.MovementInputUpdateEvent(e.getInput()));
    }
    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles e){
        var view=new DomainEvents.ViewportEvent(e.getYaw(),e.getPitch(),e.getRoll());
        VoidClient.arrivalShake(view);
        e.setYaw(view.yaw);e.setPitch(view.pitch);e.setRoll(view.roll);
    }
    @SubscribeEvent public static void fov(ViewportEvent.ComputeFov e){e.setFOV(CrimsonClient.lens(e.getFOV(),e.usedConfiguredFov()));}
    @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e){
        if(!e.isAttack()&&!e.isUseItem())return;
        var input=new DomainEvents.InputEvent(e.isAttack(),0);
        CrimsonClient.interact(input);
        if(input.canceled){e.setSwingHand(false);e.setCanceled(true);}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void wheel(InputEvent.MouseScrollingEvent e){
        var input=new DomainEvents.InputEvent(false,e.getScrollDeltaY());
        CrimsonClient.wheel(input);
        if(input.canceled)e.setCanceled(true);
    }
    @SubscribeEvent public static void model(RenderPlayerEvent.Pre e){
        var player=new DomainEvents.RenderPlayerEvent(e.getEntity(),e.getPartialTick());
        CrimsonClient.alignModel(player);
        CrimsonClient.waterInsert(player);
        if(player.canceled)e.setCanceled(true);
    }
    private static DomainEvents.RenderLevelStageEvent frame(RenderLevelStageEvent e){
        var s=e.getStage();
        var stage=s==RenderLevelStageEvent.Stage.AFTER_LEVEL?DomainEvents.RenderLevelStageEvent.Stage.AFTER_LEVEL:
                s==RenderLevelStageEvent.Stage.AFTER_PARTICLES?DomainEvents.RenderLevelStageEvent.Stage.AFTER_PARTICLES:
                s==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS?DomainEvents.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS:
                s==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS?DomainEvents.RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS:null;
        return stage==null?null:new DomainEvents.RenderLevelStageEvent(stage,e.getCamera(),e.getModelViewMatrix(),e.getProjectionMatrix(),e.getPartialTick().getGameTimeDeltaPartialTick(false));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void sky(RenderLevelStageEvent e){
        var f=frame(e);if(f!=null)VoidClient.draw(f);
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void shrine(RenderLevelStageEvent e){
        var f=frame(e);if(f!=null)CrimsonClient.render(f);
    }
    @SubscribeEvent(priority=EventPriority.LOW) public static void signal(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL)CrimsonClient.signal(frame(e));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Pre e){
        if(KiClient.cutscene()){
            KiClient.hud(e.getGuiGraphics());
            e.setCanceled(true);
            return;
        }
        var guard=new DomainEvents.Cancel();VoidClient.hud(guard);CrimsonClient.cinematic(guard);
        if(guard.canceled)e.setCanceled(true);
    }
    @SubscribeEvent public static void overlay(RenderGuiLayerEvent.Post e){
        if(e.getName().equals(VanillaGuiLayers.CAMERA_OVERLAYS))CrimsonClient.hud(e.getGuiGraphics());
    }
    @SubscribeEvent public static void counter(RenderGuiEvent.Post e){VoidClient.counter(e.getGuiGraphics());}
    @SubscribeEvent public static void hint(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent e){
        VoidClient.hint(new DomainEvents.ItemTooltipEvent(e.getItemStack(),e.getToolTip()));
    }
    @SubscribeEvent public static void hand(RenderHandEvent e){
        var hand=new DomainEvents.RenderHandEvent(e.getHand(),e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),e.getPartialTick());
        VoidClient.hand(hand);
        if(!hand.canceled)CrimsonClient.hand(hand);
        if(hand.canceled)e.setCanceled(true);
    }
}
