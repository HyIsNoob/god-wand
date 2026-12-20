package net.godwand.client;
import net.minecraft.util.Mth;

import net.godwand.client.enuma.EaFrame;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Freeze a terrain-aware track on each cut. Excavation must not pull the lens down. */
final class EaSight {
    private EaSight() {}

    record Track(Vec3 start, Vec3 travel, Vec3 subject) {
        Vec3 at(double u) { return start.add(travel.scale(u)); }
    }

    private static boolean clear(LocalPlayer p, Vec3 a, Vec3 b) {
        return p.level().clip(new ClipContext(a,b,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,p))
                .getType()==HitResult.Type.MISS;
    }

    private static boolean open(LocalPlayer p, Vec3 at) {
        var pos=BlockPos.containing(at);
        return p.level().hasChunkAt(pos) && p.level().getFluidState(pos).isEmpty()
                && p.level().noCollision(new AABB(at,at).inflate(.19));
    }

    // Select one continuous azimuth offset for the whole draw. A clear ray
    // to the grip is insufficient when a ledge hides the gate at the feet.
    static float gateAngle(LocalPlayer p,Vec3 gate,Vec3 front,Vec3 side) {
        float choice=0;
        double best=-1;
        for(int degrees : new int[]{0,35,-35,70,-70,105,-105,140,-140,180}) {
            float angle=(float)toRadians(degrees);
            double score=0;
            for(int k=0;k<5;k++) {
                double t=k*.25;
                Vec3 delta=front.scale(1.2+.85*t).add(side.scale(.37+2.2*t));
                Vec3 q=gate.add(delta.yRot(angle)).add(0,1.47-.6*t,0);
                if (!open(p,q)) continue;
                if (clear(p,q,gate.add(0,.18,0))) score+=2;
                if (clear(p,q,gate.add(0,1,0))) score++;
            }
            if (score>best) { best=score; choice=angle; }
            if (best==15) break;
        }
        return choice;
    }

    // Move the lens toward the subject, not the subject toward the lens.
    static Vec3 near(LocalPlayer p, Vec3 anchor, Vec3 desired) {
        var delta=desired.subtract(anchor);
        double length=delta.length();
        if (length<.01) return anchor;
        double limit=length;
        for(int i=0;i<9;i++) {
            Vec3 offset=i==8 ? Vec3.ZERO : new Vec3((i&1)==0?-.14:.14,(i&2)==0?-.14:.14,(i&4)==0?-.14:.14);
            Vec3 start=anchor.add(offset);
            var hit=p.level().clip(new ClipContext(start,desired.add(offset),ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,p));
            if(hit.getType()!=HitResult.Type.MISS) limit=min(limit,start.distanceTo(hit.getLocation())-.2);
        }
        Vec3 result=anchor.add(delta.scale(max(0,limit)/length));
        return open(p,result)?result:anchor;
    }

    // Sample both sides and the middle of each path, including leaf blocks.
    private static double floor(LocalPlayer p, Vec3 base, Vec3 travel, Vec3 side) {
        int steps=(int)ceil(travel.length());
        double high=base.y;
        for(int i=0;i<=steps;i++) {
            Vec3 at=base.add(travel.scale(i/(double)steps));
            for(int j=-1;j<=1;j++) {
                var b=BlockPos.containing(at.add(side.scale(.6*j)));
                if(!p.level().hasChunkAt(b))return Double.NaN;
                high=max(high,p.level().getHeight(Heightmap.Types.MOTION_BLOCKING,b.getX(),b.getZ())+2.5);
            }
        }
        return high;
    }

    static Track plan(LocalPlayer p,EaFrame f,Vec3 forward,Vec3 side,boolean close) {
        Vec3 origin=f.cast.origin();
        double length=min(240,f.cast.length());
        double best=Double.POSITIVE_INFINITY;
        Track result=null;
        for(double fraction : close ? new double[]{.18,.12,.26,.075} : new double[]{.42,.30,.20,.12}) {
            double s=length*fraction;
            Vec3 axis=origin.add(f.z.scale(s));
            double radius=f.radius(s);
            // A downward shot can disappear beneath the hillside. Frame the mouth
            // of the trench instead of aiming the camera through the remaining rock.
            if(!p.level().hasChunkAt(BlockPos.containing(axis))) continue;
            Vec3 focus=axis.add(0,min(5,radius*.3),0);
            for(int sign : new int[]{-1,1}) {
                Vec3 flank=side.scale(sign);
                double offset=close ? radius+6 : max(43,min(78,s*.85));
                Vec3 base=axis.add(flank.scale(offset)).subtract(forward.scale(close?4:s*.52));
                Vec3 travel=forward.scale(close?10:14);
                double y=floor(p,base,travel,side);
                if(!Double.isFinite(y))continue;
                y=max(y,origin.y+(close?-2:16));
                if(!close) y=max(y,axis.y+radius+12);
                Vec3 subject=close ? focus.add(f.z.scale(min(14,length-s))).add(flank.scale(.56*radius)) : focus;
                for(int lift : new int[]{0,6,15,28,48}) {
                    double score=abs(fraction-(close?.18:.42))*60+(sign>0?4:0)+lift+.36*abs(y-axis.y);
                    if(score>=best) break;
                    Vec3 start=new Vec3(base.x,y+lift,base.z);
                    Vec3 end=start.add(travel);
                    if(!open(p,start)||!open(p,end)||!clear(p,start,end))continue;
                    if(!clear(p,start,subject)||!clear(p,end,subject)||!clear(p,start.lerp(end,.5),subject))continue;
                    result=new Track(start,travel,subject);
                    best=score;
                    break;
                }
            }
        }
        return result;
    }
}
