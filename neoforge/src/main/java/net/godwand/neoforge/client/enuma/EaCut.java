package net.godwand.neoforge.client.enuma;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.godwand.enuma.EaClient;
import net.godwand.enuma.EaSword;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static java.lang.Math.*;

@EventBusSubscriber(modid="godwand",value=Dist.CLIENT)
public final class EaCut {
    private static final RenderType TYPE=RenderType.entityTranslucentEmissive(EaHand.ATLAS);
    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var src=mc.renderBuffers().bufferSource();
        var camera=event.getCamera().getPosition();
        boolean drawn=false;
        for(var p:mc.level.players()) {
            if(!p.swinging || p.swingingArm!=InteractionHand.MAIN_HAND || !(p.getMainHandItem().getItem() instanceof EaSword)
                    || p.isSpectator() || p.isInvisible() || p.position().distanceToSqr(camera)>48*48)continue;
            if(EaClient.casts().stream().anyMatch(f->f.ownerId()==p.getId()))continue;
            double phase=p.getAttackAnim(partial);
            if(phase<.08 || phase>=.96)continue;
            var forward=p.getViewVector(partial);
            double yaw=toRadians(p.getViewYRot(partial));
            Vec3 side=new Vec3(-cos(yaw),0,-sin(yaw));
            Vec3 up=side.cross(forward);
            int sign=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
            Vec3 origin=p.getEyePosition(partial).subtract(camera).add(up.scale(-.26));
            Vec3 across=side.scale(sign*.92).add(up.scale(.39));
            var out=src.getBuffer(TYPE);
            var pose=event.getPoseStack().last();
            double head=EaHand.smooth(.045,.55,phase);
            double tail=EaHand.smooth(.22,.96,phase);
            double fade=1-EaHand.smooth(.52,.93,phase);
            for(int layer=0;layer<3;layer++) {
                Vec3 previous=null,edge=null;
                double last=0;
                for(int i=0;i<=28;i++) {
                    double u=i/28.,theta=(.5-(tail+(head-tail)*u))*2.46;
                    Vec3 dir=forward.scale(cos(theta)).add(across.scale(sin(theta)));
                    double radius=1.79+layer*.095+.12*sin(theta*2);
                    double swell=sin(PI*u);
                    double w=(layer==0?.38:layer==1?.105:.034)*swell;
                    // Give the cutting edge thickness even seen straight down the swing plane.
                    Vec3 rise=up.scale(w*.57);
                    var a=origin.add(dir.scale(radius-w)).subtract(rise);
                    var b=origin.add(dir.scale(radius));
                    double alpha=swell*fade*(layer==0?.84:layer==1?.99:.95);
                    if(i>0){
                        int rgb=layer==0?0x9b001b:layer==1?0xff3035:0xffce65;
                        point(out,pose,previous,rgb,0);point(out,pose,edge,rgb,last);
                        point(out,pose,b,rgb,alpha);point(out,pose,a,rgb,0);
                    }
                    previous=a;edge=b;last=alpha;
                }
            }
            // Short glints break away along the tangent as the tip passes.
            for(int j=0;j<9;j++) {
                double seed=(j*.61803398875)%1;
                double t=(phase-.20-.25*seed)/.45;
                if(t<=0 || t>=1)continue;
                double angle=1.03-2.07*seed-.36*t;
                Vec3 dir=forward.scale(cos(angle)).add(across.scale(sin(angle)));
                Vec3 tangent=forward.scale(sin(angle)).subtract(across.scale(cos(angle)));
                Vec3 a=origin.add(dir.scale(1.92+.47*t)).add(up.scale((j%2==0?1:-1)*(.04+.27*t)));
                Vec3 b=a.add(tangent.scale(.13+.24*seed));
                Vec3 mid=a.lerp(b,.69);
                double intensity=sin(PI*t);
                var w=up.scale(.016*intensity);
                int tint=j%3==0?0xffcd73:0xff3031;
                point(out,pose,a,tint,0);point(out,pose,mid.add(w),tint,intensity);
                point(out,pose,b,tint,intensity);point(out,pose,mid.subtract(w),tint,intensity);
            }
            drawn=true;
        }
        if(drawn)src.endBatch(TYPE);
    }
    private static void point(VertexConsumer out,PoseStack.Pose pose,Vec3 v,int rgb,double opacity) {
        out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(rgb|((int)(255*opacity)<<24))
                .setUv(.98f,.98f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose,0,1,0);
    }
}
