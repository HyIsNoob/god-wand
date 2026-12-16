package net.godwand.neoforge.client.voidsky;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Twin curling wakes and suspended droplets on the arena surface. */
final class VoidRipples {
    static void draw(RenderLevelStageEvent e,Vec3 center,float t,float dt,float weight,boolean lite){
        var level=Minecraft.getInstance().level;
        var camera=e.getCamera().getPosition();
        int budget=lite?24:64, steps=lite?14:26;
        BufferBuilder b=null;
        for(var mob:level.getEntitiesOfClass(Mob.class,new AABB(center,center).inflate(32))){
            if(!mob.isAlive()||mob.isInvisible())continue;
            if(b==null)b=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            Vec3 pos=mob.getPosition(dt).subtract(camera);
            double y=center.y-camera.y+.034,phase=t*.046+mob.getId()*2.4;
            double radius=clamp(mob.getBbWidth()*.72,.45,2.3);
            for(int side=0;side<2;side++){
                double start=phase+PI*side;
                for(int i=0;i<steps;i++){
                    double u=(double)i/steps,v=(i+1.)/steps;
                    double a=start+2.55*u,d=start+2.55*v;
                    double r=radius+.22*u+.065*sin(4*a-phase),s=radius+.22*v+.065*sin(4*d-phase);
                    double w=sin(PI*u),z=sin(PI*v);
                    int c=((int)(245*w*weight)<<24)|0xa5faff,k=((int)(245*z*weight)<<24)|0xa5faff;
                    for(int sign=-1;sign<=1;sign+=2){
                        double l=r+sign*w*.15,m=s+sign*z*.15;
                        point(b,pos,y,a,r,c);point(b,pos,y,d,s,k);point(b,pos,y,a,l,0x3499ff);
                        point(b,pos,y,d,s,k);point(b,pos,y,d,m,0x3499ff);point(b,pos,y,a,l,0x3499ff);
                    }
                }
                for(int i=0;i<4;i++){
                    double u=(t*.029+i*.31+side*.52+mob.getId()*.14)%1;
                    double a=start+i*.63-u*.45,r=radius+.1+u*.25;
                    double h=y+u*(1-u)*(.95+.72*sin(i*4+side));
                    int color=((int)(weight*240*sin(PI*u))<<24)|0xdbffff;
                    double da=.023/r;
                    for(double dy=-.045;dy<.08;dy+=.118){
                        point(b,pos,h,a-da,r,color);point(b,pos,h,a+da,r,color);point(b,pos,h+dy,a,r,0x579aff);
                    }
                }
            }
            if(--budget==0)break;
        }
        if(b!=null)VoidGlass.submit(e,b,false);
    }
    private static void point(BufferBuilder b,Vec3 p,double y,double a,double r,int color){
        b.addVertex((float)(p.x+cos(a)*r),(float)y,(float)(p.z+sin(a)*r)).setColor(color);
    }
}
