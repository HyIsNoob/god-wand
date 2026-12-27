package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.client.DomainEvents;
import net.godwand.client.DomainEvents.*;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(LevelRenderer.class)
abstract class DomainProjectionMixin {
    // On Fabric the vanilla cloud pass can run after the domain composite.
    @Inject(method="addCloudsPass",at=@At("HEAD"),cancellable=true)
    private void domain$clouds(CallbackInfo ci){
        var level=Minecraft.getInstance().level;
        if(level!=null && (level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY || VoidClient.framing()))ci.cancel();
    }

    @Inject(method="renderLevel",at=@At("HEAD"))
    private void domain$frame(com.mojang.blaze3d.resource.GraphicsResourceAllocator allocator,DeltaTracker timer,boolean outline,net.minecraft.client.renderer.state.level.CameraRenderState state,org.joml.Matrix4fc view,com.mojang.blaze3d.buffers.GpuBufferSlice fog,org.joml.Vector4f color,boolean sky,net.minecraft.client.renderer.chunk.ChunkSectionsToRender chunks,CallbackInfo ci){
        VoidClient.beginFrame();
        // DomainEvents.projection is captured in GameRendererMixin after bobView/bobHurt are applied.
    }
}

@Mixin(Camera.class)
abstract class DomainFovMixin {
    @Inject(method="calculateFov",at=@At("RETURN"),cancellable=true)
    private void domain$fov(float dt, CallbackInfoReturnable<Float> cir){
        // Overriding an unchanged value would cancel the zoom hooks other mods run after this one.
        float fov=cir.getReturnValue(),next=(float)CrimsonClient.lens(fov,true);
        if(next!=fov)cir.setReturnValue(next);
    }
}

@Mixin(ItemInHandRenderer.class)
abstract class DomainHandMixin {
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void domain$hand(AbstractClientPlayer player,float delta,float pitch,InteractionHand hand,float swing,ItemStack stack,
                             float equip,PoseStack pose,SubmitNodeCollector buffers,int light,CallbackInfo ci){
        var event=new RenderHandEvent(hand,pose,buffers,light,delta);
        VoidClient.hand(event);
        if(!event.canceled)CrimsonClient.hand(event);
        if(event.canceled)ci.cancel();
    }
}

@Mixin(Gui.class)
abstract class DomainGuiMixin {
    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void domain$gui(net.minecraft.client.gui.GuiGraphicsExtractor graphics,net.minecraft.client.DeltaTracker timer,CallbackInfo ci){
        if(net.godwand.neoforge.client.crimson.KiClient.cutscene()){
            net.godwand.neoforge.client.crimson.KiClient.hud(graphics);
            ci.cancel();
            return;
        }
        var e=new Cancel();
        VoidClient.hud(e);
        CrimsonClient.cinematic(e);
        if(e.canceled)ci.cancel();
    }
}

@Mixin(EntityRenderer.class)
abstract class DomainModelMixin {
    @Inject(method="shouldRender",at=@At("HEAD"),cancellable=true)
    private void domain$model(net.minecraft.world.entity.Entity entity,net.minecraft.client.renderer.culling.Frustum frustum,
                              double x,double y,double z, CallbackInfoReturnable<Boolean> cir){
        if(!(entity instanceof AbstractClientPlayer p))return;
        var event=new RenderPlayerEvent(p,Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
        CrimsonClient.alignModel(event);
        CrimsonClient.waterInsert(event);
        if(event.canceled)cir.setReturnValue(false);
    }
}

@Mixin(MouseHandler.class)
abstract class DomainMouseMixin {
    @Inject(method="onScroll",at=@At("HEAD"),cancellable=true)
    private void domain$scroll(long window,double x,double y,CallbackInfo ci){
        var e=new InputEvent(false,y);
        CrimsonClient.wheel(e);
        if(e.canceled)ci.cancel();
    }
}

@Mixin(KeyboardInput.class)
abstract class DomainInputMixin extends ClientInput {
    @Inject(method="tick",at=@At("TAIL"))
    private void domain$movement(CallbackInfo ci){
        if(VoidClient.heldStill()){
            VoidClient.movement(new MovementInputUpdateEvent(this));
            moveVector=net.minecraft.world.phys.Vec2.ZERO;
        }
    }
}

@Mixin(Minecraft.class)
abstract class DomainKeysMixin {
    @Inject(method="startAttack",at=@At("HEAD"),cancellable=true)
    private void domain$attack(CallbackInfoReturnable<Boolean> cir){
        var e=new InputEvent(true,0);
        CrimsonClient.interact(e);
        if(e.canceled)cir.setReturnValue(false);
    }
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void domain$mine(CallbackInfo ci){
        var p=Minecraft.getInstance().player;
        if(p!=null&&net.godwand.neoforge.crimson.CrimsonServer.equipped(p))ci.cancel();
    }
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void domain$use(CallbackInfo ci){
        var e=new InputEvent(false,0);
        CrimsonClient.interact(e);
        if(e.canceled)ci.cancel();
    }
}

// Capture the destination before the first forced render, when mc.level still points at the source.
@Mixin(net.minecraft.client.multiplayer.ClientPacketListener.class)
abstract class DomainRespawnMixin {
    @Inject(method="handleRespawn",at=@At("HEAD"))
    private void domain$destination(net.minecraft.network.protocol.game.ClientboundRespawnPacket packet,CallbackInfo ci){
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.isSameThread())VoidClient.beginTransfer(packet.commonPlayerSpawnInfo().dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY);
    }
}

// A draw made during GUI extraction is erased when GameRenderer clears the target.
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class DomainTransferRenderMixin {
    @Inject(method="render",at=@At("TAIL"))
    private void domain$finish(CallbackInfo ci){
        VoidClient.drawTransfer();
    }
}

@Mixin(LevelLoadingScreen.class)
abstract class DomainTransitionMixin {
    @Unique private long domain$start;
    @Unique private int domain$direction;

    // Vanilla submits the panorama separately, before the foreground. Leave readiness and tick alone.
    @Inject(method="extractBackground",at=@At("HEAD"),cancellable=true)
    private void domain$background(GuiGraphicsExtractor g,int x,int y,float delta,CallbackInfo ci){
        if(domain$active())ci.cancel();
    }
    @Unique private boolean domain$active(){
        long now=net.minecraft.util.Util.getMillis();
        if(domain$start==0){
            domain$start=now;
            domain$direction=VoidClient.transferDirection();
        }
        return domain$direction!=0&&now-domain$start<5000;
    }
    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void domain$cross(GuiGraphicsExtractor g,int x,int y,float delta,CallbackInfo ci){
        if(!domain$active())return;
        VoidClient.transferFrame(g,domain$direction>0,(net.minecraft.util.Util.getMillis()-domain$start)*.001f);
        ci.cancel();
    }
}
