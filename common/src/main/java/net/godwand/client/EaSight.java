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
        Track open=plan(p,f,forward,side,close,false);
        var cfg=net.godwand.config.GodWandConfig.SERVER;
        // Under a roof the height map is the roof, so a camera above it sees nothing.
        if(open==null && cfg.terrain(cfg.enumaTerrain) && cfg.enumaTerrainBudget>0
                && !p.level().dimensionType().hasCeiling()) open=plan(p,f,forward,side,close,true);
        return open!=null ? open : room(p,f,forward,side,close);
    }

    /** Under a roof, or firing into ground that stays whole: frame the stretch of beam that is still in the open. */
    private static Track room(LocalPlayer p,EaFrame f,Vec3 forward,Vec3 side,boolean close) {
        Vec3 origin=f.cast.origin(), eye=p.getEyePosition();
        var hit=p.level().clip(new ClipContext(origin,origin.add(f.z.scale(min(48,f.cast.length()))),
                ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,p));
        double reach=max(1,origin.distanceTo(hit.getLocation())-.6);
        Vec3 subject=origin.add(f.z.scale(close ? reach : reach*.5));
        for(double r : close ? new double[]{15,12,9.5,7.5} : new double[]{32,26,20,15,11})
            for(int az : close ? new int[]{62,85,110,40} : new int[]{100,75,125,55,150})
                for(int el : close ? new int[]{14,28,6} : new int[]{22,12,38})
                    for(int sign : new int[]{-1,1}) {
                        double flat=r*cos(toRadians(el));
                        Vec3 mid=subject.add(forward.scale(flat*cos(toRadians(az))))
                                .add(side.scale(sign*flat*sin(toRadians(az)))).add(0,r*sin(toRadians(el)),0);
                        Vec3 travel=forward.scale(.3*r), start=mid.subtract(travel.scale(.5)), end=start.add(travel);
                        if(outside(f,start) && outside(f,end) && open(p,start) && open(p,end) && clear(p,start,end)
                                && clear(p,mid,eye) && clear(p,start,subject) && clear(p,end,subject))
                            return new Track(start,travel,subject);
                    }
        return null;
    }

    private static boolean outside(EaFrame f,Vec3 at) {
        Vec3 q=at.subtract(f.cast.origin());
        double s=max(0,min(f.cast.length(),q.dot(f.cast.direction())));
        return q.subtract(f.cast.direction().scale(s)).length()>f.radius(s)+2.5;
    }

    // Blocks inside the beam are about to be blown away, so they do not count as cover.
    private static boolean sees(LocalPlayer p,EaFrame f,Vec3 from,Vec3 subject,boolean blast) {
        var hit=p.level().clip(new ClipContext(from,subject,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,p));
        if(hit.getType()==HitResult.Type.MISS) return true;
        if(!blast) return false;
        Vec3 q=hit.getLocation().subtract(f.cast.origin());
        double s=q.dot(f.cast.direction());
        return s>0 && s<f.cast.length() && q.subtract(f.cast.direction().scale(s)).length()<.9*f.radius(s);
    }

    /** Closed in on every side: a short dolly round the caster, frozen when it starts. */
    static Track beside(LocalPlayer p,Vec3 eye,Vec3 aim,Vec3 forward,Vec3 side,boolean face) {
        double from=toRadians(face ? 128 : 18), to=toRadians(face ? 92 : 78);
        for(double r : new double[]{4.6,3.5,2.6,1.9}) for(int sign : new int[]{face?1:-1,face?-1:1}) {
            Vec3 a=eye.add(forward.scale(-r*cos(from))).add(side.scale(sign*r*sin(from))).add(0,.1*r,0);
            Vec3 b=eye.add(forward.scale(-r*cos(to))).add(side.scale(sign*r*sin(to))).add(0,(face ? .02 : .32)*r,0);
            if(open(p,a) && open(p,b) && clear(p,a,b) && clear(p,eye,a) && clear(p,eye,b) && clear(p,eye,a.lerp(b,.5)))
                return new Track(a,b.subtract(a),eye.add(aim.scale(face ? .6 : 3)));
        }
        return null;
    }

    private static Track plan(LocalPlayer p,EaFrame f,Vec3 forward,Vec3 side,boolean close,boolean blast) {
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
                    if(!sees(p,f,start,subject,blast)||!sees(p,f,end,subject,blast)||!sees(p,f,start.lerp(end,.5),subject,blast))continue;
                    result=new Track(start,travel,subject);
                    best=score;
                    break;
                }
            }
        }
        return result;
    }
}
