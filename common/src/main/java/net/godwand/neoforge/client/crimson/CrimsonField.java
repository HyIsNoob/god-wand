package net.godwand.neoforge.client.crimson;

import java.util.ArrayList;
import java.util.Random;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** One simulation tick creates complete, stationary cuts. Render, sound and recoil
 * use the same finite segments, regardless of how many frames are drawn per tick. */
final class CrimsonField {
    enum Layer { SKY, THREAD, FLOOR, FLANK, SPLINTER, GRAZE }
    record Cut(Vec3 a,Vec3 b,int born,int ticks,double width,int ink,Layer layer){
        Vec3 closest(Vec3 point){
            Vec3 line=b.subtract(a);
            double along=point.subtract(a).dot(line)/max(1.e-10,line.lengthSqr());
            return a.add(line.scale(clamp(along,0.,1.)));
        }
        double age(double time){return (time-born)/ticks;}
    }
    record BreakSite(Vec3 at, int seed, double born) {}
    final java.util.ArrayDeque<BreakSite> breaks=new java.util.ArrayDeque<>();
    void fracture(Fx f,double t){
        if(breaks.size()>=36)breaks.removeFirst();
        breaks.addLast(new BreakSite(f.pos(),f.data(),t));
    }
    record Hit(int tick, Vec3 at, double power, double side) {}
    final ArrayList<Cut> cuts=new ArrayList<>(192);
    final ArrayList<Cut> smoke=new ArrayList<>(8);
    record Scar(double angle,double offset,int born){}
    final Scar[] scars=new Scar[5];
    private int nextScar=CrimsonNet.ACTIVE+3,slot;
    Hit hit;
    double pressure;
    // Shot noise with overlapping tails, sampled in simulation ticks. No looping score.
    static double volley(int t,long seed){
        int u=t-CrimsonNet.ACTIVE;
        if(u<0)return 0;
        double value=.085;
        for(int age=0;age<=13;age++){
            long z=seed+(u-age)*0x9e3779b97f4a7c15L;
            z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;
            z=(z^(z>>>27))*0x94d049bb133111ebL;
            z^=z>>>31;
            if((z&255)>=58)continue;
            double peak=.16+.79*((z>>>8)&255)/255.;
            double tail=1.56+((z>>>16)&7)*.62;
            value+=peak*exp(-age/tail);
        }
        return min(1.,value);
    }
    private int nextFlank=CrimsonNet.ACTIVE;
    private final long seed;
    CrimsonField(int start){seed=start*137492051L;}
    private static final int[] LEADS={3,7,4,0,15,9,8,14};
    static double proximity(double d){
        double k=clamp((5.5-d)/3.5,0.,1.);
        return k*k*(3-2*k);
    }
    private void put(Vec3 p,Vec3 axis,double half,int t,int life,double w,int ink,Layer layer){
        Vec3 reach=axis.scale(half);
        Cut cut=new Cut(p.subtract(reach),p.add(reach),t,life,w,ink,layer);
        cuts.add(cut);
        if(layer==Layer.FLANK||layer==Layer.FLOOR||layer==Layer.GRAZE)smoke.add(cut);
    }
    void tick(Fx f,int t,boolean lite,Vec3 listener,Vec3 look,boolean inside){
        tick(f,t,lite,listener,look,inside,java.util.List.of());
    }
    void tick(Fx f,int t,boolean lite,Vec3 listener,Vec3 look,boolean inside,
              java.util.List<? extends net.minecraft.world.entity.player.Player> players){
        cuts.removeIf(c->t>=c.born+c.ticks);
        smoke.removeIf(c->t>=c.born+(c.layer==Layer.FLOOR?30:10));
        int first=cuts.size();
        // Regenerate at birth only. A skipped frame cannot change the next random draw.
        Random rng=new Random(seed+(long)f.source()*41183L+t*341873128712L);
        pressure=volley(t,seed+f.source());
        int batch=12+rng.nextInt(7)+(int)(pressure*23);
        for(int i=0;i<batch;i++){
            double phi=rng.nextDouble()*2*PI;
            double r=f.width()*.91*sqrt(rng.nextDouble());
            Vec3 p=f.pos().add(cos(phi)*r,.25+pow(rng.nextDouble(),1.55)*23,sin(phi)*r);
            double tilt=(rng.nextBoolean()?1:-1)*(.09+rng.nextDouble()*1.24);
            double heading=phi+.5+rng.nextDouble()*2.1;
            Vec3 axis=new Vec3(cos(heading)*cos(tilt),sin(tilt),sin(heading)*cos(tilt));
            double span=21+rng.nextDouble()*(25+10*pressure);
            int life=2+rng.nextInt(3),ink=rng.nextInt(16);
            double width=(.023+pow(rng.nextDouble(),1.7)*(.067+.048*pressure))*(ink==9||ink==7?1.72:1.);
            // Only one large accent per group. Keep the middle distance readable.
            if(i==0&&pressure>.56){
                ink=rng.nextBoolean()?5:11;
                width=.16+.146*rng.nextDouble();
                span+=9;
            }
            // World-seeded families. Lite skips drawing only, never random draws.
            int shape=rng.nextInt(10);
            if(i!=0&&shape<2){
                span*=.62;
                width*=.56;
                life=2;
            }else if(shape>=8){
                double edge=f.width()*(.72+.24*rng.nextDouble());
                p=f.pos().add(cos(phi)*edge,3+rng.nextDouble()*24,sin(phi)*edge);
                axis=new Vec3(-sin(phi),tilt*.32,cos(phi)).normalize();
                span*=1.56;
                width=Math.max(width,.082+.053*pressure);
            }
            if(!lite||i%3==0){
                put(p,axis,span,t,life,width,ink,Layer.SKY);
                if(shape==5&&i%4==0)put(p.add(0,.47,0),axis,span*.84,t,2,width*.36,(ink+7)%16,Layer.SKY);
            }
        }
        // Long, shallow cuts bridge the open volume, independent of the local flank hits.
        if(rng.nextDouble()<.49){
            double a=rng.nextDouble()*2*PI,tilt=(rng.nextDouble()-.5)*.54;
            Vec3 axis=new Vec3(cos(a),tilt,sin(a)).normalize();
            Vec3 across=new Vec3(-sin(a),0,cos(a));
            Vec3 p=f.pos().add(across.scale((rng.nextBoolean()?1:-1)*(9+19*rng.nextDouble())))
                    .add(0,2+12*rng.nextDouble(),0);
            int ink=switch(rng.nextInt(6)){case 0->5;case 1->7;case 2->9;case 3->11;case 4->4;default->8;};
            put(p,axis,min(f.width()*.84,49+29*rng.nextDouble()),t,3,.068+.032*rng.nextDouble(),ink,Layer.SKY);
        }
        // Equal-area cells cover all azimuths. Height is independent of the observer.
        double altitude=clamp(f.width()/100.,.2,1.);
        int lanes=14+(int)(pressure*18);
        for(int i=0;i<lanes;i++){
            double phi=(i+rng.nextDouble())*2*PI/lanes,r=sqrt(rng.nextDouble())*f.width()*.94;
            Vec3 p=f.pos().add(cos(phi)*r,rng.nextDouble()*(i%2==0?22:86*altitude),sin(phi)*r);
            Vec3 axis=new Vec3(rng.nextDouble()-.5,rng.nextDouble()-.5,rng.nextDouble()-.5).normalize();
            // Reuse the far threads as large diagonal cuts instead of adding
            // another swarm. Keep a few short, bright secondary edges.
            boolean far=i%3!=2;
            double reach=far?min(f.width()*.63,25+31*rng.nextDouble()):16+16*rng.nextDouble();
            if(!lite||i%3==0)put(p,axis,reach,t,2+rng.nextInt(3),far?.077+altitude*.083+(.09+pressure*.11)*rng.nextDouble():.055+altitude*.034,
                    far?LEADS[(t+i)%LEADS.length]:i,far?Layer.SKY:Layer.THREAD);
        }
        // The water shader follows these exact strikes. Each slot outlives the flash.
        int capacity=lite?2:scars.length;
        if(t>=nextScar){
            int index=slot++%capacity;
            double a=rng.nextDouble()*2*PI,offset=(rng.nextDouble()-.5)*18;
            scars[index]=new Scar(a,offset,t);
            Vec3 u=new Vec3(cos(a),0,sin(a)),v=new Vec3(-u.z,0,u.x);
            put(f.pos().add(v.scale(offset)).add(0,.085,0),u,24,t,4,.069,rng.nextInt(16),Layer.FLOOR);
            nextScar=t+3+rng.nextInt(pressure>.58?5:11);
        }
        // Seed a crossing in world space at each tracked player. Once born the blade stays still,
        // including when the listener turns or a second player watches from the side.
        if(t>=CrimsonNet.ACTIVE+12)for(var player:players){
            if(!player.isAlive()||player.isSpectator()||!CrimsonNet.inside(player.position(),f.pos(),f.width()))continue;
            int slot=t/18;
            var pulse=new Random(player.getUUID().getLeastSignificantBits()^f.source()*98171L^slot*7121783L);
            int offset=t%18-pulse.nextInt(11);
            boolean echo=pulse.nextDouble()<.42;
            if(offset!=0&&!(offset==3&&echo))continue;
            var aim=player.getLookAngle();
            double tilt=(pulse.nextBoolean()?1:-1)*(11+56*pulse.nextDouble())*(offset==0?1:-1);
            Vec3 blade=CrimsonNet.axis(aim,tilt);
            Vec3 normal=blade.cross(aim);
            double sign=pulse.nextBoolean()?1:-1;
            Vec3 pivot=player.getEyePosition().add(aim.scale(2.2+pulse.nextDouble()*1.15))
                .add(normal.scale(sign*(.39+.58*pulse.nextDouble())));
            put(pivot,blade,8+pulse.nextDouble()*6,t,offset==0?3:2,offset==0?.071:.039,
                offset==0?(pulse.nextBoolean()?7:9):3,Layer.GRAZE);
        }
        if(!inside||t<CrimsonNet.ACTIVE)return;
        Vec3 side=CrimsonNet.axis(look,0);
        // The same crossing pairs exist for every observer, even behind the caster.
        if(t>=nextFlank){
            Random local=new Random(seed+f.source()*81791L+t*178738913L);
            nextFlank=t+1+local.nextInt(pressure>.52?2:4);
            for(int i=0;i<(lite?3:9);i++){
                double a=2*PI*(i+local.nextDouble())/(lite?3:9);
                double r=f.width()*(.08+.83*local.nextDouble());
                Vec3 anchor=f.pos().add(r*cos(a),1+local.nextDouble()*9,r*sin(a));
                Vec3 along=new Vec3(-sin(a),0,cos(a));
                double tilt=local.nextDouble()*1.6-.8;
                double span=min(f.width()*.45,14+local.nextDouble()*23);
                put(anchor,along.scale(cos(tilt)).add(0,sin(tilt),0),span,t,3,.083+pressure*.072,
                    LEADS[local.nextInt(LEADS.length)],Layer.FLANK);
                put(anchor,along.scale(-sin(tilt)).add(0,cos(tilt),0),span*.72,t,2,.056,8,Layer.SPLINTER);
            }
        }
        // A distant line cannot kick the camera. Sample at contact, never on later walk-through.
        double best=hit!=null&&t-hit.tick<4?hit.power+.38:.04;
        for(int i=first;i<cuts.size();i++){
            Cut c=cuts.get(i);
            if(c.layer==Layer.THREAD||c.layer==Layer.SPLINTER)continue;
            Vec3 p=c.closest(listener);
            double power=proximity(p.distanceTo(listener))*switch(c.layer){
                case GRAZE -> 1.25;case FLANK -> .8+.46*pressure;case FLOOR -> .72;default -> .41;
            };
            if(power<=best)continue;
            best=power;
            hit=new Hit(t,p,power,copySign(1,p.subtract(listener).dot(side)));
        }
    }
}
