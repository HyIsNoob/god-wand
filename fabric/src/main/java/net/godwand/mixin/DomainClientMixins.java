package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.client.DomainEvents.*;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.*;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Camera.class)
abstract class DomainCameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setPosition(Vec3 p);
    @Shadow protected abstract void setRotation(float yaw,float pitch);
    @Inject(method="setup",at=@At("TAIL"))
    private void domain$setup(BlockGetter world,Entity entity,boolean third,boolean mirror,float delta,CallbackInfo ci){
        Camera self=(Camera)(Object)this;
        var view=new ViewportEvent(self.getYRot(),self.getXRot(),0);
        var shot=VoidClient.portrait(entity,delta);
        var c=CrimsonClient.camera(entity,delta,self.getPosition(),view.yaw,view.pitch,0);
        if(shot!=null){
            detached=true;
            setPosition(shot.pos());
            view=new ViewportEvent(shot.yaw(),shot.pitch(),shot.roll());
        }else if(c!=null){
            if(c.detached())detached=true;
            setPosition(c.pos());
            view=new ViewportEvent(c.yaw(),c.pitch(),c.roll());
        }
        VoidClient.arrivalShake(view);
        if(view.yaw!=self.getYRot()||view.pitch!=self.getXRot())setRotation(view.yaw,view.pitch);
        if(view.roll!=0)self.rotation().rotateZ((float)Math.toRadians(-view.roll));
    }
}

@Mixin(GameRenderer.class)
abstract class DomainFovMixin {
    @Inject(method="getFov",at=@At("RETURN"),cancellable=true)
    private void domain$fov(Camera camera,float delta,boolean configured,CallbackInfoReturnable<Double> cir){
        // Overriding an unchanged value would cancel the zoom hooks other mods run after this one.
        double fov=cir.getReturnValue(),next=CrimsonClient.lens(fov,configured);
        if(next!=fov)cir.setReturnValue(next);
    }
}

@Mixin(ItemInHandRenderer.class)
abstract class DomainHandMixin {
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void domain$hand(AbstractClientPlayer player,float delta,float pitch,InteractionHand hand,float swing,ItemStack stack,
                             float equip,PoseStack pose,MultiBufferSource buffers,int light,CallbackInfo ci){
        var event=new RenderHandEvent(hand,pose,buffers,light,delta);
        VoidClient.hand(event);
        if(!event.canceled)CrimsonClient.hand(event);
        if(event.canceled)ci.cancel();
    }
}

@Mixin(Gui.class)
abstract class DomainGuiMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void domain$gui(net.minecraft.client.gui.GuiGraphics graphics,net.minecraft.client.DeltaTracker timer,CallbackInfo ci){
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

@Mixin(PlayerRenderer.class)
abstract class DomainModelMixin {
    @Inject(method="render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD"),cancellable=true)
    private void domain$model(AbstractClientPlayer p,float yaw,float dt,PoseStack pose,MultiBufferSource source,int light,CallbackInfo ci){
        var event=new RenderPlayerEvent(p,dt);
        CrimsonClient.alignModel(event);
        CrimsonClient.waterInsert(event);
        if(event.canceled)ci.cancel();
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
abstract class DomainInputMixin {
    @Inject(method="tick",at=@At("TAIL"))
    private void domain$movement(CallbackInfo ci){
        VoidClient.movement(new MovementInputUpdateEvent((Input)(Object)this));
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

@Mixin(ReceivingLevelScreen.class)
abstract class DomainTransitionMixin {
    @Unique private VoidClient.Crossing domain$screen;
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void domain$cross(GuiGraphics g,int x,int y,float delta,CallbackInfo ci){
        if((Object)this instanceof VoidClient.Crossing)return;
        var mc=Minecraft.getInstance();
        if(domain$screen==null&&mc.level!=null&&mc.level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY){
            domain$screen=new VoidClient.Crossing(()->true,ReceivingLevelScreen.Reason.OTHER,true);
            domain$screen.init(mc,g.guiWidth(),g.guiHeight());
        }
        if(domain$screen!=null){domain$screen.render(g,x,y,delta);ci.cancel();}
    }
}
