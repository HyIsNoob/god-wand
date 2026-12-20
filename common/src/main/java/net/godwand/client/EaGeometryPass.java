package net.godwand.client;
import net.minecraft.util.Mth;

import net.godwand.client.enuma.EaFrame;


import net.godwand.client.enuma.EaPaths;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;
import static net.godwand.client.enuma.Timing.turns;

public abstract class EaGeometryPass extends EaPaths {
    protected final Matrix4f view;
    private final EaFrame frame;
    private final boolean lite;
    protected EaGeometryPass(Matrix4f view, EaFrame f, double far, boolean lite) {
        super(f,far,lite);
        this.view=view;
        this.frame=f;
        this.lite=lite;
    }
    private double dip;
    protected final void effects(Matrix4f worldBlade, boolean fallback, boolean sky, float bodyYaw, boolean first, double dip) {
        this.dip=dip;
        // The old isolated insert (raw 103-155) switched these off and then popped them all
        // back at once. Each layer now ramps in on its own curve.
        paths(worldBlade, fallback, sky && fallback);
        if (worldBlade != null) {
            rotors(worldBlade);
            crown(worldBlade);
            if(frame.raw>100 && frame.raw<215) ignition(worldBlade);
            circuit(worldBlade,bodyYaw,first);
            swing(worldBlade);
        }
        pressure(worldBlade);
        if(frame.windup>=0 && frame.release<120+net.godwand.enuma.EaView.HOLD_TICKS) rubble();
        if(worldBlade!=null && frame.windup>=0 && frame.release<4) intake(worldBlade);
        if(worldBlade!=null && frame.cancel<0 && frame.raw>=150 && frame.windup<12) suction(worldBlade);
        if(frame.release>=4 && frame.release<58) tear();
        if(frame.release>=3 && frame.release<40) shockwave();
        if(frame.release>=0 && frame.release<16) airburst();
        if(frame.release>=10 && frame.release<150+net.godwand.enuma.EaView.HOLD_TICKS) gust();
        if(frame.release>=0 && frame.release<104+net.godwand.enuma.EaView.HOLD_TICKS) core();
        if(frame.release>=4 && frame.release<150+net.godwand.enuma.EaView.HOLD_TICKS) ejecta();
    }

    private static Vec3 at(Matrix4f m, double angle, double radius, double h) {
        double x = cos(angle)*radius, z = sin(angle)*radius;
        return new Vec3(m.m30()+x*m.m00()+h*m.m10()+z*m.m20(),
                m.m31()+x*m.m01()+h*m.m11()+z*m.m21(),
                m.m32()+x*m.m02()+h*m.m12()+z*m.m22());
    }

    private void rotors(Matrix4f m) {
        double fade = frame.opacity * (1-ease(62,80,frame.heldAge)) * (1-ease(0,7,frame.cancel));
        if (fade < .01 || frame.heldAge < 18) return;
        for (int j = 0; j < 3; j++) {
            int sign = j==1 ? -1 : 1;
            double t = frame.heldAge-22.25-j*.84;
            double gain = fade*ease(0,9,t);
            if (gain < .01) continue;
            double end = j==0 ? .714 : j==1 ? 1.166 : 1.538;
            double radius = j==0 ? .061 : j==1 ? .058 : .047;
            double phase = -sign*2*PI*turns(j+1,frame.age,frame.release,frame.cancel);
            for (int k=0;k<3;k++) {
                Vec3 last=null;
                for(int i=0;i<=24;i++) {
                    double u = i/24., a = phase+2*PI*k/3 + sign*u*(.7+1.35*gain);
                    double v = end-.013-.016*k + .007*sin(a*3)+u*u*.044;
                    Vec3 q = at(m,a,radius+(.018+.006*k)*u*u,v);
                    if (last!=null) {
                        double e=gain*(1.-u);
                        stroke(last,q,.009*(1-u),0xff062d,e*.58,false);
                        stroke(last,q,.0025*(1-u),0xffe4b3,e,false);
                    }
                    last=q;
                }
            }
            if (j==2 || frame.raw<136) continue;
            double seam=ease(136+j*6,164+j*6,frame.raw);
            for(int k=0;k<(lite?2:4);k++) {
                var rng = new java.util.Random((long)(frame.age*.65)*193 + 73*k + j);
                double a=phase+k*1.57;
                Vec3 last=at(m,a,radius,end-.05);
                for(int i=1;i<=9;i++) {
                    double u=i/9., r=radius+(.012+.038*rng.nextDouble())*sin(PI*u);
                    Vec3 next=at(m,a+.65*u*sign+.23*rng.nextDouble(),r,end-.05+.096*u);
                    stroke(last,next,.005,0xff2141,.55*gain*seam,false);
                    stroke(last,next,.0014,0xffdfbc,gain*seam,false);
                    last=next;
                }
            }
        }
    }

    // Sharp leader, residual plasma, then a weaker return along the same path.
    private static double strike(double phase) {
        double u=phase-floor(phase);
        return .09+.98*exp(-6*u)+(u<.42?0:.58*exp(-9*(u-.42)));
    }

    @Override protected double helixGain(boolean arc) {
        double reveal = ease(196,232,frame.raw);
        return arc ? reveal : .12+.88*reveal;
    }

    // Timed in draw.ogg seconds. The local inlay and its bridge share the same pulse.
    private static final double[] STRIKES = {7.56, 8.91, 9.82, 10.64, 11.19, 11.94, 12.38, 12.98};

    public static double bridgeLight(double raw, int tier) {
        double seconds=raw*18/280;
        for (int i=tier;i<STRIKES.length;i+=3) {
            double elapsed=seconds-STRIKES[i];
            if (elapsed>=0 && elapsed<.17)
                return exp(-elapsed*18)+.53*exp(-pow((elapsed-.066)/.015,2));
        }
        return 0;
    }

    private void bridge(Matrix4f blade, int tier, double gain) {
        double seam=tier==0?.714:tier==1?1.166:1.538;
        // The top discharge stays on the last drum below the cap.
        if (tier==2) seam-=.125;
        int count=lite?7:12;
        double angle=frame.raw*.087+tier*2.4;
        for (int side=0;side<2;side++) {
            double a=angle+side*PI;
            Vec3 last=at(blade,a,.044,seam-.116);
            for (int i=1;i<=count;i++) {
                double u=i/(double)count, bow=sin(PI*u);
                double kink=hash(i*2.71+side*23+tier*7)-.5;
                Vec3 next=at(blade,a+u*.57+.32*bow*kink,
                        .044+bow*(.096+.058*kink),seam-.116+u*.219+.026*kink*bow);
                double hot=gain*(side==0?1:.67);
                stroke(last,next,.016,0xff3017,.40*hot,false);
                stroke(last,next,.0041,0xffedcd,hot,false);
                last=next;
            }
        }
    }

    private void ignition(Matrix4f blade) {
        double t=frame.raw, spin=ease(104,175,t);
        double gain=frame.opacity*ease(99,101,t)*(1-ease(174,211,t));
        if(gain<.01) return;
        int count=lite?5:11;
        for(int j=0;j<count;j++) {
            // Time in seconds on the 360-tick draw. The first two contacts
            // lead the crackle in draw.ogg, then the remaining coils join in.
            double born=j==0?100:j==1?108:121+42.*(j-2)/(count-2);
            if(t<born) break;
            double dt=(t-born)*18./280.;
            double phase=dt*(5.4+.14*j)+.52*dt*dt;
            var rng=new java.util.Random(frame.cast.seed()+j*191+(long)phase*1321);
            double flash=gain*strike(phase);
            loop(blade,rng,flash,.064+.14*spin,.0021+.0027*spin,spin);
        }
        for (int tier=0;tier<3;tier++) {
            double accent=bridgeLight(t,tier)*frame.opacity;
            if (accent>.045) bridge(blade,tier,accent);
        }
        // Sparks peel off tangentially from the three seams with alternating spin.
        for(int i=0;i<(lite?21:73);i++) {
            double u=((t-94)*(.036+.017*hash(i+11))+hash(i*7.21))%1;
            double a=i*2.4+(i%3==1?-1:1)*u*(1.3+spin);
            double r=.064+u*u*(.22+.48*hash(i+2.3));
            double y=(i%3==0?.71:i%3==1?1.16:1.53)+.29*u*(hash(i+4.1)-.36);
            double bright=gain*sin(PI*u)*(.18+.82*spin);
            Vec3 q=at(blade,a,r,y);
            Vec3 tail=at(blade,a-(i%3==1?-.075:.075),r*.93,y-.009);
            stroke(tail,q,.007,0xff4514,bright*.36,true);
            stroke(tail,q,.0025,i%4==0?0xff9685:0xffe49a,bright,true);
        }
    }

    // Swing smear: the arc the tip actually swept over the last ~0.12 s, read from a short
    // history of the blade's tilt. It grows as the blade speeds up, shrinks to nothing as it
    // stops at contact, and so always has a visible cause - no pre-made arc popping in.
    private static final double[] histT=new double[48], histA=new double[48];
    private static int histN;

    private static double tiltAt(double when) {
        for (int k=histN-1;k>0;k--) {
            int i=k%48, p=(k-1)%48;
            if (histT[p]<=when) {
                double s=(when-histT[p])/max(1e-6,histT[i]-histT[p]);
                return histA[p]+(histA[i]-histA[p])*Mth.clamp(s,0.,1.);
            }
        }
        return histN>0 ? histA[(histN-1)%48] : 0;
    }

    private void swing(Matrix4f m) {
        double c0=net.godwand.client.enuma.EaMotion.CONTACT, c1=net.godwand.client.enuma.EaMotion.RESUME, w=frame.windup;
        // Hit-stop aware clock: the smear freezes with everything else at contact.
        double we=w<c0 ? w : w<c1 ? c0 : w-(c1-c0);
        // Let the trail evaporate while the point is locked on target.
        double power=frame.opacity*(1-ease(c0-.5,c1+.35,w));
        if (power<.001 || frame.o.lengthSqr()>64*64) { histN=0; return; }
        Vec3 tip=at(m,0,0,1.64);
        Vec3 pivot=frame.o;
        Vec3 axis=tip.subtract(pivot).normalize();
        Vec3 up=new Vec3(0,1,0);
        double theta=acos(Mth.clamp(axis.y,-1.,1.));
        if (histN>0 && we<histT[(histN-1)%48]) histN=0;
        if (histN==0 || we>histT[(histN-1)%48]+1e-4) { histT[histN%48]=we; histA[histN%48]=theta; histN++; }
        double from=tiltAt(we-1.95);
        double sweep=theta-from;
        if (sweep<.03) return;
        Vec3 across=axis.subtract(up.scale(axis.y));
        across=across.lengthSqr()>.00001?across.normalize():frame.x;
        double len=tip.distanceTo(pivot);
        double heat=Mth.clamp(sweep/.9,0.,1.);
        for(int j=0;j<(lite?3:7);j++) {
            Vec3 prev=tip;
            double lift=(j-3)*.035;
            for(int i=1;i<=22;i++) {
                double u=i/22., a=theta-sweep*u;
                double r=len*(1-.05*j)+lift*sin(PI*u)+.04*sin(6*u+j)*u;
                Vec3 q=pivot.add(up.scale(cos(a)*r)).add(across.scale(sin(a)*r));
                // Bright at the leading edge (the blade), thinning toward where it came from.
                double alpha=power*heat*pow(1.-u,1.6)*(1-.1*j);
                stroke(prev,q,.11-.008*j,0xe50021,.35*alpha,false);
                stroke(prev,q,.024, j<2?0xffe3a2:0xff6344,alpha,false);
                prev=q;
            }
        }
    }

    private static int tint(int rgb,double alpha) {
        return rgb | (int)Mth.clamp(255*alpha,0.,255.)<<24;
    }

    // Neighbouring quads share both endpoints of a cross section. A twisted
    // ribbon can turn edge-on without exposing triangular cracks at its bends.
    private void strip(Vec3 a, Vec3 b, Vec3 wa, Vec3 wb, double aa, double ab,
                       double lo, double hi, int low, int high, double opacityLow, double opacityHigh) {
        vertex(a.add(wa.scale(lo)),tint(low,aa*opacityLow));
        vertex(a.add(wa.scale(hi)),tint(high,aa*opacityHigh));
        vertex(b.add(wb.scale(hi)),tint(high,ab*opacityHigh));
        vertex(b.add(wb.scale(lo)),tint(low,ab*opacityLow));
    }

    // Anchor the pressure funnel to the animated tip, even during a camera handoff.
    private void crown(Matrix4f blade) {
        double time = flowTime(frame) / 11;
        // After the cut to the upright guard (raw 110) the crown restarts low and climbs with the close-up.
        double intensity = frame.opacity * ease(45, 75, frame.heldAge) * (frame.raw<EaDirector.SOLO_START ? 1 : .2+.8*ease(150,200,frame.raw))
                * (1 - ease(1, 4, frame.release));
        if (intensity < .005) return;
        var tipPoint = blade.transformPosition(new org.joml.Vector3f(0, 1.63956f, 0));
        var tip = new Vec3(tipPoint.x, tipPoint.y, tipPoint.z);
        if (tip.lengthSqr() > 64*64) return;
        var up = new Vec3(blade.m10(), blade.m11(), blade.m12()).normalize();
        var right = new Vec3(blade.m00(), blade.m01(), blade.m02()).normalize();
        var front = right.cross(up).normalize();
        double seal = ease(228,265,frame.raw);
        double scale = (1-.81*seal)*(.15 + .85 * ease(1.6, 4.4, tip.length())) * (1 - .58*ease(0,2,frame.release));
        double strength = intensity * (.91 + .09*sin(time*15.3));
        intensity *= 1-.86*seal;
        int steps = lite ? 30 : 60;
        for (int j = 0; j < (lite ? 3 : 7); j++) {
            Vec3 prev = null, width0 = Vec3.ZERO;
            double alpha0=0;
            double direction = j % 3 == 1 ? -1 : 1;
            double phase = (frame.cast.seed() & 255) * .013 + j*2.39 + direction*time*(2.36 + .18*j);
            for (int i = 0; i <= steps; i++) {
                double u = (double)i/steps;
                double angle = phase + direction*(4.2*u + 1.75*u*u+.26*sin(u*14+time*5+j));
                double ripple = sin(angle*2. + j - time*1.3);
                double radius = scale*(.14 + u*(1.64+.22*j) + (4.5+.91*j)*u*u)*(1 + .19*ripple);
                double height = scale*(u*(-1.16+.49*j) + (j%3==1?5.8:1.8)*u*u
                        + .45*ripple*u + .17*sin(15*u+time*2.+j));
                Vec3 q = tip.add(right.scale(radius*cos(angle))).add(front.scale(radius*sin(angle))).add(up.scale(height));
                double width=scale*(.31+.144*(j%4))*sin(PI*u)*(.68+.31*sin(9*u+j+time*4)+.19*sin(27*u+phase)+.12*sin(35*u+time*11));
                double roll=1.39*sin(5*u+j+time*.88)+.35*sin(u*31+phase);
                Vec3 w=up.scale(cos(roll)*width)
                        .add(right.scale(width*sin(roll)*cos(angle)))
                        .add(front.scale(width*sin(roll)*sin(angle)));
                double alpha=intensity*(1.-u*u)*min(1.,6*u)*ease(.5,.95,q.length());
                if (prev!=null && (alpha>.005 || alpha0>.005)) {
                    boolean dark = j%3==1;
                    int centre = dark ? 0x190312 : 0xe10621;
                    int edge = dark ? 0x580013 : 0xff2632;
                    strip(prev,q,width0,w,alpha0,alpha,-1.65,-.74,0xf90a21,edge,0,.62);
                    strip(prev,q,width0,w,alpha0,alpha,-.74,.59,centre,edge,1.,.94);
                    strip(prev,q,width0,w,alpha0,alpha,.59,.72,edge,dark?0xaa142c:0xffb06d,.91,.94);
                    strip(prev,q,width0,w,alpha0,alpha,.72,1.45,0xff0b13,0xff3021,.51,0.);
                }
                prev = q;
                width0=w;
                alpha0=alpha;
            }
        }
        // Loose embers lift from below the hilt into the revolving funnel.
        var motes = new java.util.Random(frame.cast.seed());
        for (int i=0; i<(lite ? 42 : 144); i++) {
            double speed = .47 + .46*motes.nextDouble();
            double u = (time*speed + motes.nextDouble()) % 1.;
            double angle = motes.nextDouble()*2*PI + time*(i%3==0 ? -2.9 : 3.8);
            double radius = scale*(.16 + (.35 + 2.5*motes.nextDouble())*pow(1.-u,.73));
            double height = scale*(-3.5 + 4.*u);
            double size = scale*(.005 + .015*motes.nextDouble());
            Vec3 q = tip.add(right.scale(radius*cos(angle))).add(front.scale(radius*sin(angle))).add(up.scale(height));
            Vec3 tail = q.add(up.scale(-size*4)).add(right.scale(size*6*sin(angle))).subtract(front.scale(size*6*cos(angle)));
            if (q.lengthSqr() > 1.) stroke(tail,q,size,i%4==0 ? 0xff8449 : 0xffde9c,strength*(1-seal)*sin(PI*u),true);
        }
        // A stepped, seeded channel remains fixed while the light runs along it.
        for (int j = 0; j < (lite ? 3 : 8); j++) {
            double life = time*8.7+j*.389;
            var rand = new java.util.Random(frame.cast.seed() ^ (long)floor(life)*63247 ^ j*73453);
            double gain = intensity*min(1.,scale*1.45)*strike(life);
            loop(blade, rand, gain, .14+.1*(j%3), .009*max(scale,.4));
        }
        // Bright centre and a soft falloff outside the metal tip.
        Vec3 n = tip.normalize();
        Vec3 x = n.cross(abs(n.y) < .94 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
        Vec3 y = n.cross(x);
        for (int i=13; i>=0; i--) {
            double u = (i+1)/14.;
            double r = scale*(.044 + .16*strength + u*u*.92);
            int color=tint(seal>.6 ? (i<4?0xfffee2:0xffab16) : i<3 ? 0xfff8e8 : i<6 ? 0xffbf85 : 0xfe0920,
                    strength*(i<3?.84:.105)*(1-.78*u));
            Vec3 centre = tip.subtract(n.scale(.052));
            for (int k=0; k<16; k++) {
                double a = k*PI/8, b = (k+1)*PI/8;
                vertex(centre,color);
                vertex(centre.add(x.scale(r*cos(a))).add(y.scale(r*sin(a))),color);
                vertex(centre.add(x.scale(r*cos(b))).add(y.scale(r*sin(b))),color);
                vertex(centre,color);
            }
        }
    }

    private void pressure(Matrix4f blade) {
        double t=frame.raw, r=frame.release;
        if (frame.opacity<.01 || frame.o.lengthSqr()>90*90) return;
        var rng=new java.util.Random(frame.cast.seed());
        if(t>=85 && t<100 && blade!=null) {
            // Hot metal: staggered ignition, drag and gravity. Sample the tail
            // from the same flight curve so even falling embers point forward.
            Vec3 grip=at(blade,0,0,0);
            for(int i=0;i<(lite?48:146);i++) {
                double a=i*2.39996, speed=.23+1.17*hash(i+31.);
                double u=(t-85-4*hash(i+8.))/(6+5*hash(i+12.));
                if(u<=0 || u>=1) continue;
                Vec3 vel=new Vec3(cos(a),1.36*hash(i*7.)-.31,sin(a)).scale(speed);
                double prev=max(0,u-.026-.054*hash(i*5.));
                Vec3 q=grip.add(vel.scale(1-pow(1-u,2))).add(0,-.39*u*u,0);
                Vec3 tail=grip.add(vel.scale(1-pow(1-prev,2))).add(0,-.39*prev*prev,0);
                double hot=frame.opacity*(1-u*u)*ease(0,.08,u);
                stroke(tail,q,.009,0xff4907,hot*.34,false);
                stroke(tail,q,.0029,0xffba43,hot,false);
                stroke(tail.lerp(q,.72),q,.0035,0xfff4c8,hot,true);
            }
        }
        if(t>83 && t<97) {
            // Short discharges crawl across the floor from the socket.
            for(int i=0;i<(lite?5:10);i++) {
                double u=(t-83-i%5)/8;
                if(u<=0 || u>=1) continue;
                double a=i*2.4, radius=(1.12+1.16*hash(i+3.))*ease(0,.41,u);
                Vec3 dir=new Vec3(cos(a),0,sin(a)), lateral=new Vec3(-sin(a),0,cos(a));
                Vec3 prev=frame.gate.add(0,.054,0);
                for(int j=1;j<=15;j++) {
                    double v=j/15., id=i*107.+j+floor(t*.58)*331.;
                    Vec3 q=frame.gate.add(dir.scale(radius*v)).add(lateral.scale(radius*.16*(hash(id)-.5)))
                            .add(0,.044+.17*pow(hash(id+14),4),0);
                    double hot=frame.opacity*sin(PI*u)*(1-.68*v)*(1-ease(88,93,t));
                    stroke(prev,q,.028,0xc0001b,hot*.65,false);
                    stroke(prev,q,.008,0xff0823,hot,false);
                    stroke(prev,q,.0035,0xffc8af,hot,false);
                    prev=q;
                }
            }
        }
        if(t<92) {
            double fade=ease(14,42,t)*(1-ease(71,92,t))*frame.opacity;
            if(fade<.01) return;
            Vec3 base=frame.gate;
            for(int i=0;i<(lite?42:135);i++){
                double u=(rng.nextDouble()+t*(.011+.014*rng.nextDouble()))%1;
                double a=i*2.4+t*.033+u, rad=(.25+.57*rng.nextDouble())*fade;
                Vec3 q=base.add(rad*cos(a),u*u*1.63,rad*sin(a));
                stroke(q.add(.03*sin(a),-.014-.09*u*u,-.03*cos(a)),q,.003+.007*rng.nextDouble(),
                        i%3==0?0xfffead:0xffae25,fade*sin(PI*u),true);
            }
            if(t>=76) {
                double u=ease(76,92,t);
                for(int i=0;i<12;i++) {
                    double a=i*2.4;
                    Vec3 q=base.add(cos(a)*u*2,.02,sin(a)*u*2);
                    fork(base,q,new java.util.Random(671*i+(long)t/2),fade,.006,4);
                }
            }
            return;
        }
        if(r>=4) {
            exhaust(r-4,rng);
            return;
        }
        double seal=ease(226,265,t);
        double gain=frame.opacity*ease(148,176,t)*(1-.94*seal);
        if(gain<.001) return;
        Vec3 tip=blade==null?frame.o.add(0,2,0):at(blade,0,0,1.64);
        double height=1.55+5*ease(148,247,t);
        Vec3 base=frame.o.add(0,-height,0);
        // No free ends in the macro. The wider arcs take over as the camera pulls away.
        if(blade!=null && t>169) {
            for(int i=0;i<(lite?2:5);i++) {
                double phase=t*(.51+.023*i)+i*.327;
                var arc=new java.util.Random((long)phase*1777+i*7351+frame.cast.seed());
                double flash=gain*ease(169,206,t)*strike(phase);
                loop(blade,arc,flash,.23+.16*arc.nextDouble(),.006);
            }
        }
        for(int i=0;i<(lite?30:98);i++) {
            double u=(rng.nextDouble()+t*.015)%1, a=i*2.399+t*.039+u*u*2.5;
            double radius=(1.3+6*rng.nextDouble())*(1-.33*seal);
            double h=(.36+2*rng.nextDouble()+.34*height)*sin(PI*u)*gain;
            Vec3 q=base.add(radius*cos(a),h,radius*sin(a)).lerp(tip,.36*seal);
            double size=(.017+.094*pow(rng.nextDouble(),2))*gain*sin(PI*u);
            shard(q,size,a*3+u*5);
            stroke(q,q.add(.1*sin(a),-.15,-.1*cos(a)),.012,0xff9331,gain*.77,true);
        }
        double feed=gain*ease(132,173,t)*(1-.82*seal);
        if(feed<.01) return;
        for(int j=0;j<(lite?5:13);j++) {
            boolean high=j%2==0;
            Vec3 prev=tip;
            for(int i=1;i<=56;i++) {
                double u=i/56., phase=j*2.4+t*(.098+.008*(j%5))+u*(high?5.5:4.3)+.16*sin(17*u+t*.37+j);
                double rad=(1-seal)*(u*(8+j*.56)+.59*sin(phase*3)*u);
                double y=high?u*u*32:-u*(tip.y-base.y);
                Vec3 q=tip.add(rad*cos(phase),y*(1-seal),rad*sin(phase));
                double pulse=pow(.5+.5*sin(u*18+t*.93+j+.71*sin(11*u+t*.73)),2);
                double w=(.006+.093*pulse)*sin(PI*u)*(high?1.7:1);
                double alpha=feed*(.20+.56*pulse)*ease(.4,1.3,q.length());
                stroke(prev,q,w*3.6,0xf6091c,alpha*.21,false);
                stroke(prev,q,w,0xb31827,alpha,false);
                stroke(prev,q,w*.21,0xffab72,alpha*pulse,false);
                prev=q;
            }
        }
    }

    private void shard(Vec3 q,double size,double a) {
        shard(q,size,a,0xa06349);
    }

    private void shard(Vec3 q,double size,double a,int rgb) {
        // q is camera-relative. A shard grazing the lens becomes a screen-sized flat
        // quad that reads as a render glitch (review r2, 21.1-21.4 s).
        double reach=2.5+8*size;
        if(q.lengthSqr()<reach*reach) return;
        Vec3 x=new Vec3(cos(a)*size,sin(a)*size,0), y=new Vec3(-x.y,x.x,0);
        Vec3 z=new Vec3(0,0,size*.84);
        // Map colours (leaf green, grass) read as confetti over the crimson wave:
        // keep 35% of the saturation and lean the rest into the storm's red light.
        double luma=.3*(rgb>>16&255)+.59*(rgb>>8&255)+.11*(rgb&255);
        rgb=((int)min(255,(.35*(rgb>>16&255)+.65*luma)*1.05)<<16)|((int)((.35*(rgb>>8&255)+.65*luma)*.78)<<8)
                |(int)((.35*(rgb&255)+.65*luma)*.72);
        for(int j=0;j<3;j++){
            double light=j==0?.71:j==1?.44:1.;
            int color=0xff000000|((int)((rgb>>16&255)*light)<<16)
                    |((int)((rgb>>8&255)*light)<<8)|(int)((rgb&255)*light);
            for(int sign=-1;sign<=1;sign+=2) {
                Vec3 p=q.add(z.scale(sign));
                vertex(p.add(x).add(y),color);
                vertex(p.add(x).subtract(y),color);
                vertex(p.subtract(x).subtract(y),color);
                vertex(p.subtract(x).add(y),color);
            }
            Vec3 tmp=x; x=y; y=z; z=tmp;
        }
    }

    private void intake(Matrix4f m) {
        // A pressure ripple at the tip shares the timing of the returning traces.
        Vec3 tip=at(m,0,0,1.64), hilt=at(m,0,0,0);
        Vec3 axis=tip.subtract(hilt).normalize();
        Vec3 e1=new Vec3(m.m00(),m.m01(),m.m02()).normalize();
        Vec3 e2=axis.cross(e1);
        double w=frame.windup;
        double ringR=.25+2.35*ease(0,9,w), ringA=.29*ease(0,3,w)*(1-ease(3,9,w));
        Vec3 last=null;
        for(int k=0;k<=48;k++){
            double a=k*2*PI/48;
            Vec3 q=tip.add(e1.scale(cos(a)*ringR)).add(e2.scale(sin(a)*ringR));
            if(last!=null) stroke(last,q,.014+.012*ringR,0xff5030,ringA*.66,false);
            last=q;
        }
    }

    // Sample a continuous emissive profile. Shared edge vertices keep moving
    // highlights and the collapse free of the old rectangular packet seams.
    private void core() {
        double r=frame.release, collapse=80+net.godwand.enuma.EaView.HOLD_TICKS;
        double reach=frame.front, gain=ease(0,2,r)*frame.opacity*(1-dip);
        if (reach<1 || gain<.01) return;
        Vec3 normal=frame.z.cross(frame.o).normalize();
        if (normal.lengthSqr()<.5) return;
        int n=(int)ceil(reach/(lite?4.:2.));
        Vec3 prevAxis=null, prevWidth=null;
        double lastGlow=0, lastHeat=0;
        for (int i=0;i<=n;i++) {
            double s=reach*i/n;
            Vec3 axis=frame.o.add(frame.z.scale(s));
            double travel=s-frame.age*3.65;
            double flow=.5+.5*sin(.159*travel+.86*sin(.072*travel)+.45*sin(.053*s-frame.age*.12));
            double heat=flow*flow*(.72+.28*sin(.30*travel+.5));
            double life=1-ease(collapse+7+4*sin(.26*s)+3*sin(.67*s),collapse+22,r);
            double side=1-ease(.78,.97,abs(axis.normalize().dot(frame.z)));
            double envelope=gain*life*side*ease(2,5,axis.length())*ease(0,4,s)*ease(0,9,reach-s);
            double glow=envelope*(.4+.6*ease(27,51,r));
            double hot=glow*(.53+.47*heat);
            double k=(.45+1.6*min(1,s/90))*(.9+.08*sin(.19*travel)+.12*heat);
            Vec3 w=normal.scale(k);
            if (prevAxis!=null && max(lastGlow,glow)>.005) {
                strip(prevAxis,axis,prevWidth,w,lastGlow,glow,-7,0,0xd00019,0xff2510,0,.32);
                strip(prevAxis,axis,prevWidth,w,lastGlow,glow,0,7,0xff2510,0xd00019,.32,0);
                strip(prevAxis,axis,prevWidth,w,lastHeat,hot,-2.55,0,0xff240d,0xff9941,0,.83);
                strip(prevAxis,axis,prevWidth,w,lastHeat,hot,0,2.55,0xff9941,0xff240d,.83,0);
            }
            prevAxis=axis;
            prevWidth=w;
            lastGlow=glow;
            lastHeat=hot;
        }

        // Three slower strands winding round the core, tight at the blade and
        // opening downstream: the beam visibly turns like the rotors that made it.
        double spinA=frame.age*.245;
        for (int j=0;j<3;j++) {
            Vec3 prev=null;
            int m=(int)Math.ceil(min(reach,90)/2.2);
            for (int i=0;i<=m;i++) {
                double s=min(reach,90)*i/m;
                double life=1-ease(collapse+hash(floor(s/6)*1.7+.3)*16,collapse+hash(floor(s/6)*1.7+.3)*16+8,r);
                double rad=.35+1.6*min(1,s/60);
                double ang=spinA+j*2.0944-s*.144;
                Vec3 q=frame.o.add(frame.z.scale(s)).add(frame.x.scale(cos(ang)*rad)).add(frame.y.scale(sin(ang)*rad));
                if (prev!=null && q.lengthSqr()>4 && prev.lengthSqr()>4) {
                    double fade=gain*life*(1-ease(60,90,s))*ease(0,3,s);
                    if (fade>.01) {
                        double w2=.14+.6*min(1,s/60);
                        stroke(prev,q,w2*3.5,0xff4a24,.22*fade,false);
                        stroke(prev,q,w2,0xffa060,.45*fade,false);
                    }
                }
                prev=q;
            }
        }
    }

    // Sustained ejecta while the beam holds: chunks of ground torn off the trench lip and
    // thrown up and out, falling back under gravity (dark rock with a hot edge). At the
    // collapse the beam itself crumbles: glowing shards drop off each segment as it dies.
    private void ejecta() {
        double r=frame.release, collapse=80+net.godwand.enuma.EaView.HOLD_TICKS;
        double reach=min(frame.front,110);
        if (reach<8) return;
        Vec3 up=new Vec3(0,1,0);
        double hold=frame.opacity*ease(4,14,r)*(1-ease(collapse-6,collapse+4,r));
        int count=lite?40:160;
        for (int i=0;i<hold*count;i++) {
            double life=26+10*hash(i*.31);
            double cyc=r/life+hash(i*1.13), tt=(cyc%1)*life/20, n=floor(cyc);
            double s=6+(reach-6)*hash(i*2.71+n*.17);
            double side=hash(i*.57+n*.91)<.5?-1:1;
            double rad=frame.radius(s);
            Vec3 lip=frame.o.add(frame.z.scale(s)).add(frame.x.scale(side*rad*.95)).add(0,-.4*rad,0);
            double sp=hash(i*4.1)>.75 ? 24+8*hash(i*3.3+n*.7) : 7+9*hash(i*3.3+n*.7);
            Vec3 v0=frame.x.scale(side*sp*.55).add(up.scale(sp*.9)).add(frame.z.scale(sp*.35*(hash(i*.9+n)-.2)));
            Vec3 head=lip.add(v0.scale(tt)).add(0,-11*tt*tt,0);
            double pt=max(0,tt-.05);
            Vec3 tail=lip.add(v0.scale(pt)).add(0,-11*pt*pt,0);
            // A dark chunk near the lens reads as a black blot: keep them 6+ blocks off.
            if (head.lengthSqr()<36 || tail.lengthSqr()<36) continue;
            double size=.18+.35*hash(i*7.7+n);
            double a=hold*ease(0,.06,tt)*(1-ease(.75,1,(cyc%1)));
            stroke(tail,head,size,0x1a0806,.9*a,false);
            stroke(tail,head,size*.4,0xff5a1e,.55*a*exp(-tt*1.8),false);
        }
        if (r<collapse-2) return;
        // The break runs from the caster outward at ~120 b/s; each 6-block section sheds
        // tapering cinders follow the falling arc and cool before they hit the ground.
        int segs=(int)Math.ceil(reach/6);
        for (int i=0;i<segs;i++) {
            double die=collapse+i+hash(i*1.7+.3)*3;
            double tt=(r-die)/20;
            if (tt<0 || tt>1.29) continue;
            for (int k=0;k<(lite?6:22);k++) {
                double h=hash(i*13.1+k*2.3), g=hash(i*5.9+k*7.1);
                double s=6*i+6*h, rad=frame.radius(s)*(.3+.65*g);
                double ang=k*2.399+i;
                Vec3 out=frame.x.scale(cos(ang)).add(frame.y.scale(sin(ang)));
                Vec3 p0=frame.o.add(frame.z.scale(s)).add(out.scale(rad));
                Vec3 v0=out.scale(1.5+2.5*g).add(0,1.5*h,0);
                Vec3 c=p0.add(v0.scale(tt)).add(0,-9*tt*tt,0);
                if (c.lengthSqr()<9) continue;
                double life=.64+.65*hash(i*17+k*.19);
                double fade=frame.opacity*ease(0,.07,tt)*(1-ease(life*.42,life,tt))*ease(4,9,c.length());
                if(fade<.01) continue;
                double past=max(0,tt-.065-.085*g);
                Vec3 tail=p0.add(v0.scale(past)).add(0,-9*past*past,0);
                double gauge=(.033+.115*h)*(.45+.55*fade);
                stroke(tail,c,gauge*2.6,0xff3212,.32*fade,true);
                stroke(tail,c,gauge,g>.74?0xffc270:0xff6627,.9*fade,true);
            }
            // Each section flares as it snaps: a short hot burst across the beam.
            double fl=frame.opacity*(1-ease(0,.25,tt));
            if (fl>.01) {
                double s=6*i+3, rad=frame.radius(s);
                Vec3 m=frame.o.add(frame.z.scale(s));
                if (m.lengthSqr()>9) {
                    // Thin crossed sparks, not a slab (a wide stroke read as a glowing square).
                    stroke(m.subtract(frame.x.scale(rad*1.4)),m.add(frame.x.scale(rad*1.4)),rad*.22,0xff6a30,.45*fl,false);
                    stroke(m.subtract(frame.y.scale(rad*1.1)),m.add(frame.y.scale(rad*1.1)),rad*.12,0xffd8a0,.55*fl,false);
                }
            }
        }
    }

    // Position of an infalling mote at life u: r = R(1-u^2) (constant pull from rest),
    // azimuth winding up as r shrinks (angular momentum), slight sag toward the tip's level.
    private static Vec3 infall(Vec3 tip,double R,double cz,double phi0,double u){
        double r=R*(1-u*u)+.12;
        double phi=phi0+.14*(R/(r+.6)-R/(R+.6));
        double ring=sqrt(max(0,1-cz*cz));
        return tip.add(new Vec3(ring*cos(phi)*r,(cz*.75+.15)*r,ring*sin(phi)*r));
    }

    // Integral of a speed that ramps 0 -> 1 over d: x^2/2d, then x - d/2.
    private static double rampOf(double x,double d) { return x<0 ? 0 : x<d ? x*x/(2*d) : x-d/2; }

    // Before READY the held clock advances .39 * 280/360 per game tick.
    // Integrate the speed ramp instead of changing frequency at READY.
    static double flowTime(EaFrame f) {
        if(f.raw<280) return f.age;
        double elapsed=f.raw-280+max(0,f.windup)*.85;
        double rate=.39*280/net.godwand.enuma.EaView.READY_TICKS;
        return 100+rate*elapsed+(1-rate)*rampOf(elapsed,38);
    }

    private static double hash(double v) {
        double h=sin(v*12.9898)*43758.5453;
        return h-floor(h);
    }

    // The held breath: wind, dust and red light being sucked into the tip from a
    // 12-20 block sphere, accelerating as they arrive, plus six helical light lines
    // closing onto the tip. Ends as the swing starts.
    private void suction(Matrix4f m) {
        Vec3 tip=at(m,0,0,1.64);
        // Reuse the live particles throughout release. The slope is one
        // at the join, so neither their phase nor their velocity resets.
        double w=max(0,frame.windup);
        double clock=flowTime(frame)+.18*rampOf(w,11);
        // Particle clock and spiral angle are integrals of their speed: a ramp in speed
        // never makes them leap forward (the old spin*(1+3e) whipped the spiral).
        double flow=.45*clock+.55*rampOf(clock-52,30);
        double gain=ease(150,215,frame.raw)*(1-ease(.5,12,w));
        if(gain<.01) return;
        // Infall toward the tip: each mote is born at rest 10-18 blocks out and falls in
        // with constant pull (r = R(1-u^2)), angular momentum winding its path into a
        // spiral. Each streak is the path it covered over the last instant, so its length
        // follows its speed. Births ramp in; nothing pops into view mid-flight.
        int count=lite?150:520;
        double life=45;
        for(int i=0;i<count;i++){
            double cyc=flow/life+hash(i*1.31), u=cyc%1;
            double n=floor(cyc), born=flow-u*life;
            if(hash(i*5.1+n*.37)>ease(21.7,38.3,born)) continue;
            double R=10+8*hash(i*2.17+n*.11);
            double cz=1-2*hash(i*.73+n*.29), phi0=i*2.39996+n*1.3;
            Vec3 head=infall(tip,R,cz,phi0,u), tail=infall(tip,R,cz,phi0,max(0,u-.035));
            if(head.lengthSqr()<1) continue;
            int rgb=u<.55?0x6a0c12:u<.85?0xc0161e:0xff4a30;
            double a=gain*.72*ease(0,.22,u)*(1-ease(.82,1,u))*ease(1,3.6,head.length());
            stroke(tail,head,.012+.014*u,rgb,a,true);
        }
        double spin=.05*clock+.15*rampOf(clock-48,30);
        Vec3 hilt=at(m,0,0,0), axis=tip.subtract(hilt).normalize();
        Vec3 e1=new Vec3(m.m00(),m.m01(),m.m02()).normalize();
        Vec3 e2=axis.cross(e1);
        for(int k=0;k<3;k++){
            Vec3 last=null;
            for(int j=0;j<=30;j++){
                double v=j/30.;
                double rad=.75*(1-v)+.12, a=5*PI*v+k*2.09+hash(k)*3+spin;
                Vec3 q=hilt.add(axis.scale(-.6+2.4*v)).add(e1.scale(rad*cos(a))).add(e2.scale(rad*sin(a)));
                if(last!=null) stroke(last,q,.045,0xe0141e,gain*.55*v*min(1,4*(1-v)),false);
                last=q;
            }
        }
    }

    // Space tears along the beam axis: a jagged black fissure with red rims,
    // six blocks above the trench. Opens after the flash, heals from both ends.
    // Ground shock at the feet when the beam leaves: a dust wall and a crimson
    // ring racing outward, plus two echoes. Gives the release a physical hit.
    private void shockwave() {
        double t=frame.release;
        Vec3 feet=frame.o.add(0,-1.55,0);
        for(int e=0;e<3;e++){
            double u=(t-e*4)/26;
            if(u<=0 || u>=1) continue;
            double rad=1.2+(24-6*e)*sqrt(u), fade=(1-u)*(1-u)*(e==0?1:.5);
            Vec3 last=null;
            for(int i=0;i<=72;i++){
                double a=i*PI/36, wob=1+.06*sin(9*a+e*2.1)+.04*sin(23*a);
                Vec3 q=feet.add(rad*wob*cos(a),.15+.5*u*(1+sin(5*a+e)),rad*wob*sin(a));
                // Never sweep a band across the lens.
                if(last!=null && q.lengthSqr()>16 && last.lengthSqr()>16){
                    stroke(last,q,.9+1.6*u,0x8a5048,.34*fade,false);
                    stroke(last,q,.14,0xff2a1c,.8*fade,false);
                }
                last=q;
            }
        }
    }

    // The instant the beam leaves the tip: rings of compressed air punched along the axis
    // (a sonic boom), and speed lines streaming forward out of them.
    private void airburst() {
        double t=frame.release;
        for(int e=0;e<3;e++){
            double u=(t-e*2.5)/12;
            if(u<=0 || u>=1) continue;
            double z=1.2+(5+4*e)*sqrt(u), rad=.8+(7+3*e)*sqrt(u), fade=(1-u)*(1-u)*(e==0?1:.6);
            Vec3 c=frame.o.add(frame.z.scale(z)), last=null;
            for(int i=0;i<=64;i++){
                double a=i*PI/32, wob=1+.05*sin(7*a+e*1.3);
                Vec3 q=c.add(frame.x.scale(rad*wob*cos(a))).add(frame.y.scale(rad*wob*sin(a)));
                if(last!=null && q.lengthSqr()>9 && last.lengthSqr()>9){
                    stroke(last,q,.3+.9*u,0xff7a3a,.5*fade,false);
                    stroke(last,q,.1,0xffd8b0,.75*fade,false);
                }
                last=q;
            }
        }
        double gone=1-ease(5,15,t);
        for(int i=0;i<48;i++){
            double h=hash(i*3.7), a=i*2.39996, r=1+5*h;
            double z0=1.5+t*(3+3*hash(i*1.3))+6*h;
            Vec3 side=frame.x.scale(r*cos(a)).add(frame.y.scale(r*sin(a)));
            Vec3 tail=frame.o.add(frame.z.scale(z0)).add(side), head=frame.o.add(frame.z.scale(z0+4+5*h)).add(side.scale(1.15));
            if(tail.lengthSqr()<9 || head.lengthSqr()<9) continue;
            stroke(tail,head,.05+.06*h,0xffc090,.6*gone,true);
        }
    }

    // Far from the beam the blast arrives as wind: dust and embers driven past the lens,
    // away from the axis. Only when the camera sits well off the beam (the wides).
    private void gust() {
        Vec3 c=frame.o.subtract(frame.z.scale(frame.o.dot(frame.z)));
        double dist=c.length();
        double k=ease(28,42,dist)*ease(10,22,frame.release)*frame.opacity;
        if(k<.01) return;
        Vec3 away=new Vec3(-c.x,0,-c.z).normalize(), across=new Vec3(-away.z,0,away.x);
        int n=lite?30:110;
        for(int i=0;i<n;i++){
            double life=10+6*hash(i*.77), cyc=frame.age/life+hash(i*1.91), u=cyc%1, m=floor(cyc);
            double sp=1.6+1.2*hash(i*2.3+m);
            Vec3 start=away.scale(-14+8*hash(i*5.1+m)).add(across.scale(-14+28*hash(i*7.3+m))).add(0,-3+9*hash(i*3.9+m),0);
            Vec3 head=start.add(away.scale(u*life*sp)).add(0,-.6*u,0), tail=head.subtract(away.scale(.9+1.4*sp));
            if(head.lengthSqr()<4 || tail.lengthSqr()<4) continue;
            double a=k*sin(PI*u);
            boolean ember=hash(i*9.7)>.7;
            stroke(tail,head,ember?.06:.11,ember?0xff6a30:0x6a4038,(ember?.8:.45)*a,false);
        }
    }

    private void tear() {
        double t=frame.release/20;
        double open=ease(.18,.36,t)*(1-ease(2.3,2.9,t));
        if(open<.01) return;
        double heal=.5*ease(2.3,2.9,t);
        double length=min(220,frame.cast.length()*.45);
        // Unzip the scar behind the moving crest, including between ticks.
        double leading=Mth.clamp((frame.front-16)/length,0.,1.);
        Vec3 last=null;
        for(int j=0;j<=44;j++){
            double v=j/44.;
            if(v<heal || v>1-heal){ last=null; continue; }
            double z=16+length*v;
            Vec3 q=frame.o.add(frame.z.scale(z)).add(new Vec3(0,10+4*hash(j*3.1)+.02*z,0))
                    .add(frame.x.scale(3*sin(v*3.1+1.3)+.35*(hash(j*7.7)-.5)));
            if(v>leading && last!=null) q=last.lerp(q,Mth.clamp(1+(leading-v)*44,0.,1.));
            // Seen end-on near the lens the black fissure reads as a blot: keep it 8+ blocks off.
            if(last!=null && q.lengthSqr()>64 && last.lengthSqr()>64){
                double w=(.12+1.1*pow(hash(j*5.3),3))*open*sin(PI*v)+.03;
                stroke(last,q,w+.2,0xff2030,.85,false);
                stroke(last,q,w,0x000000,.97,false);
                if(v<=leading && hash(j*9.1)>.88){
                    Vec3 twig=q.add(frame.x.scale((hash(j*4.3)-.5)*6)).add(0,(hash(j*6.7)-.3)*5,0);
                    stroke(q,twig,.08*open,0xff3040,.8,false);
                }
            }
            if(v>=leading) break;
            last=q;
        }
    }

    // Sample intact surfaces ahead of the wave in small batches. Cache only
    // positions, colors and times, never hold a reference to the world or an entity.
    private record Contact(Vec3 point,double arrival,int side,double radius,int rgb,boolean leaf) {}
    private static final java.util.Map<Long,Contact[]> contacts=new java.util.LinkedHashMap<>();
    private void drift(Contact hit,Vec3 origin,double t,int index,boolean settling) {
        for(int j=0;j<(lite?1:3);j++) {
            double seed=index*43.61+j*7.3;
            double age=t-.15*j;
            if(age<=0) continue;
            boolean leaf=hit.leaf();
            double drag=1-exp(-age*(settling?1.9:1.24));
            double forward=(settling?3:17)*(1+hash(seed))*drag;
            double side=hit.side()*(settling?2:6)*drag+sin(seed+age*6)*drag;
            double lift=leaf?3.2:5.8;
            double height=age*(lift+hash(seed+8)*5-age*(leaf?3.6:7.8));
            if(height<-.4) continue;
            Vec3 q=origin.add(frame.z.scale(forward)).add(frame.x.scale(side)).add(0,height,0);
            double gain=frame.opacity*ease(3,6,q.length())*ease(0,.09,age)
                    *(1-ease(settling?1.06:1.36,settling?1.8:2.15,t))*ease(-.4,.15,height);
            if(gain<.01) continue;
            if(settling && j==0) {
                Vec3 tail=q.subtract(frame.z.scale(.09)).add(0,.032*(15.6*age-lift-5*hash(seed+8)),0);
                stroke(tail,q,.025,0xff6731,gain*.8,true);
            } else if(leaf) {
                Vec3 edge=frame.x.scale(.12*cos(age*9+seed)).add(0,.095*sin(age*9+seed),0);
                stroke(q.subtract(edge),q.add(edge),.067,hit.rgb(),gain*.78,false);
            } else {
                shard(q,gain*(.035+.075*hash(seed+4)),seed+age*8,hit.rgb());
            }
        }
    }

    private void rubble() {
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.level==null || mc.player==null) return;
        Contact[] bank=contacts.computeIfAbsent(frame.cast.seed(),key->new Contact[120]);
        if(contacts.size()>8) contacts.remove(contacts.keySet().iterator().next());
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        int count=lite?36:120;
        int traces=0;
        for(int i=0;i<count;i++){
            int sign=(i&1)==0?-1:1;
            double u=(i*.61803398875+.03)%1;
            double s=frame.cast.length()*pow(u,1.46);
            double radius=min(.45+.49*s,3+(.5*frame.cast.width()-3)*s/frame.cast.length());
            if(bank[i]==null && traces<6) {
                traces++;
                Vec3 centre=frame.cast.origin().add(frame.z.scale(s))
                        .add(frame.x.scale(sign*radius*(.35+.49*abs(sin(1.61*i)))));
                Vec3 from=centre.add(0,min(7,radius),0);
                var hit=mc.level.clip(new net.minecraft.world.level.ClipContext(from,centre.add(0,-radius-.3,0),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
                boolean ok=hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK &&
                        hit.getLocation().distanceTo(centre)<radius+.25;
                int tint=ok?mc.level.getBlockState(hit.getBlockPos()).getMapColor(mc.level,hit.getBlockPos()).col:0;
                bank[i]=new Contact(hit.getLocation(),ok?3+net.godwand.enuma.EaGeometry.TRAVEL*s/frame.cast.length():999,sign,radius,tint==0?0x835953:tint,
                        ok && mc.level.getBlockState(hit.getBlockPos()).is(net.minecraft.tags.BlockTags.LEAVES));
            }
            var hit=bank[i];
            if(hit==null) continue;
            double time=(frame.release-hit.arrival())*.05;
            if(time<0) continue;
            Vec3 origin=hit.point().subtract(camera);
            // A short gust along the banks, then a separate shower as the beam collapses.
            double fall=(frame.release-80-net.godwand.enuma.EaView.HOLD_TICKS)*.05-.36*hash(i+12);
            if(time<2.2) drift(hit,origin,time,i,false);
            if(fall>0 && fall<1.85) drift(hit,origin,fall,i,true);
            if(time>2.68) continue;
            double power=min(2.5,.72+hit.radius()*.068);
            for(int j=0;j<(lite?2:6);j++) {
                double seed=i*37.77+j*13.7;
                double v=time-.024*j;
                if(v<0) continue;
                double height=v*(6.2+5.3*sin(seed))*power-9.4*v*v;
                if(height<-.75) continue;
                Vec3 velocity=frame.x.scale(hit.side()*power*(5.2+3.8*cos(seed*3)))
                        .add(frame.z.scale(9.6+6.2*cos(seed)));
                Vec3 q=origin.add(velocity.scale(v)).add(0,height,0);
                if(q.lengthSqr()<.56) continue;
                double fade=frame.opacity*(1-ease(1.65,2.61,v))*ease(.73,2.1,q.length());
                shard(q,fade*power*(j==0?.26:.061+.19*pow(cos(seed*7),6)),seed+v*6,hit.rgb());
                stroke(q.subtract(velocity.scale(.10)).add(0,-.33+.77*v,0),q,
                        .041,0xffbf68,fade*(1-ease(.04,.65,v)),true);
            }
        }
    }

    private void exhaust(double t, java.util.Random rng) {
        if(t>82) return;
        // Sustained axial motion after the first front has left the shot.
        for(int i=0;i<(lite?32:140);i++) {
            double a=i*2.39996+.044*t;
            double u=(i*.618+t*(.034+.018*pow(sin(7*i),2)))%1;
            double z=2+u*(frame.cast.length()-2);
            if(z>frame.front) continue;
            double gain=frame.opacity*ease(0,4,t)*sin(PI*u)*(1-ease(67,84,t-14*u));
            Vec3 normal=frame.x.scale(cos(a)).add(frame.y.scale(sin(a)));
            double radius=min(.45+.49*z,3+(.5*frame.cast.width()-3)*u)*(1.04+.52*abs(cos(i))+.2*u);
            Vec3 head=frame.o.add(frame.z.scale(z)).add(normal.scale(radius));
            Vec3 tail=head.subtract(frame.z.scale(min(z,2.8+.47*radius))).subtract(normal.scale(.9));
            stroke(tail,head,.018+.003*radius,i%4==0?0xffdfac:0xff261e,gain*.82,true);
        }
        // Nested shock filaments are shed at the leading edge, then
        // slow relative to the travelling wave and break up into sparks.
        for(int i=0;i<(lite?48:164);i++) {
            double u=(i*.618+t*.094)%1.;
            double z=frame.front-u*(6+.18*frame.front);
            if(z<1 || t>14) continue;
            double a=2.4*i+.21*t+.6*u;
            double width=(3+(.5*frame.cast.width()-3)*z/frame.cast.length());
            double rad=min(.45+.49*z,width)*(.83+.64*u+.15*sin(a*6));
            Vec3 dir=frame.x.scale(cos(a)).add(frame.y.scale(sin(a)));
            Vec3 point=frame.o.add(frame.z.scale(z)).add(dir.scale(rad));
            Vec3 tail=point.subtract(frame.z.scale(1.5+.47*rad)).add(dir.scale(1.1*u));
            double gain=frame.opacity*sin(PI*u)*(1-ease(12,14,t));
            stroke(tail,point,.024+.008*rad,i%3==0?0xffeac0:0xff3523,gain,true);
        }
        for(int j=0;j<(lite?2:4);j++) {
            double u=(t-j*2.7)/10;
            if(u<=0 || u>=1) continue;
            Vec3 last=null;
            for(int i=0;i<=80;i++) {
                double a=i*PI/40, radius=.51+13*sqrt(u)+sin(8*a+u*11)*.1+.06*sin(17*a+u*9);
                Vec3 q=frame.o.add(frame.z.scale(1.9+u*18))
                        .add(frame.x.scale(radius*cos(a))).add(frame.y.scale(radius*sin(a)));
                if(last!=null) {
                    // Thin crimson pressure rings: a white wavy core read as a cartoon cog.
                    // Thin additive ring only, never near the lens (it read as a dark wall).
                    if(q.lengthSqr()>36) stroke(last,q,.06,0xff2a1c,.5*(1-u)*(1-u),true);
                }
                last=q;
            }
        }
        for(int i=0;i<(lite?106:384);i++) {
            double delay=rng.nextDouble()*(i%3==0?5:57);
            double u=(t-delay)/(7+11*rng.nextDouble());
            if(u<=0 || u>=1) continue;
            double a=i*2.399, rad=.77+u*(4+14*sin(32*i)*sin(32*i));
            double dist=1.15+u*(29+44*cos(i)*cos(i));
            Vec3 radial=frame.x.scale(cos(a)).add(frame.y.scale(sin(a)));
            Vec3 q=frame.o.add(frame.z.scale(dist)).add(radial.scale(rad));
            Vec3 tail=q.subtract(frame.z.scale(1.3+u*5)).subtract(radial.scale(.12*rad));
            double alpha=frame.opacity*(1-u)*ease(0,.09,u);
            stroke(tail,q,.074,i%2==0?0xffedcd:0xff3733,.56*alpha,true);
            if(i%5==0) shard(q.add(0,-6*u*u,0),alpha*.17,a+t*.19);
        }
    }

    // An arc that leaves the blade and lands back on it, bowing out around the axis.
    private void loop(Matrix4f blade, java.util.Random r, double gain, double reach, double width) {
        loop(blade,r,gain,reach,width,1);
    }

    private void loop(Matrix4f blade, java.util.Random r, double gain, double reach, double width,double growth) {
        if (gain < .03) return;
        // Contacts sit just inside the metal. Displace only the interior
        // samples and keep a channel coherent for its entire lifetime.
        int tier=r.nextInt(3);
        double y0=tier==0?.31:tier==1?.708:1.153;
        double y1=tier==0?.708:tier==1?1.153:1.528;
        // Draw short surface crawls, narrow bridges, and occasional longer strikes.
        // Choose once per channel, keeping both contacts fixed for the return stroke.
        double roll=r.nextDouble();
        boolean crawl=roll<.48, bridge=!crawl && roll<.87;
        double span=crawl?.14+.24*r.nextDouble():bridge?.42+.31*r.nextDouble():.84+.16*r.nextDouble();
        double length=(y1-y0)*span*(.66+.34*growth);
        y0+=(y1-y0-length)*r.nextDouble();
        double a0=r.nextDouble()*2*PI+frame.age*.066;
        double turn=(tier==1?-1:1)*(.25+r.nextDouble()*(crawl?.49:1.05));
        double surface=tier==0?.061:tier==1?.058:.047;
        double bow=reach*(crawl?.11:bridge?.33:.84)*(.68+.32*r.nextDouble());
        double core=width*(crawl?.54:bridge?.75:1.);
        int count=crawl?(lite?4:6):bridge?(lite?6:10):(lite?9:15);
        Vec3 prev=at(blade,a0,surface-.012,y0);
        for(int i=1;i<=count;i++) {
            double u=i/(double)count, envelope=sin(PI*u);
            double noise=(r.nextDouble()-.5+.11*sin(frame.raw*4.6+i*7.3+a0))*envelope;
            double radius=surface-.012+(.017+bow)*envelope+min(.05,bow*.65)*noise;
            Vec3 q=at(blade,a0+turn*u+.4*noise,radius,
                    y0+length*(u+.10*envelope*(r.nextDouble()-.5)));
            double w=core*(.62+.44*envelope);
            stroke(prev,q,4.2*w,0xf41127,.24*gain,false);
            stroke(prev,q,1.85*w,0xff6441,.76*gain,false);
            stroke(prev,q,w,0xfffadd,1.16*gain,false);
            prev=q;
        }
    }

    // One sheet through the shaft. Keep the winding independent of rotor spin.
    private void circuit(Matrix4f blade,float bodyYaw,boolean first) {
        double t=218+(frame.raw-218)*1.7,w=frame.windup;
        double surge=ease(0,1.35,w)*(1-ease(1.35,4.7,w));
        double drain=ease(2,9,w)*(1-ease(9,13,w));
        double gain=frame.opacity*(1+.58*surge)*ease(218,232,t)*(1-ease(0,9,frame.cancel));
        if(gain<.01 || w>=13) return;
        Vec3 hilt=at(blade,0,0,0);
        Vec3 shaft=at(blade,0,0,1).subtract(hilt);
        Vec3 up=shaft.normalize();
        double len=shaft.length()*1.63956;
        double yaw=toRadians(bodyYaw);
        // The viewmodel moves with mouse aim even if the torso is still turning.
        Vec3 lateral=first ? new Vec3(view.m00(),view.m10(),view.m20()) : new Vec3(cos(yaw),0,sin(yaw));
        Vec3 right=lateral.subtract(up.scale(lateral.dot(up))).normalize();
        double compact=first ? 1 : ease(314,335,frame.raw);
        double size=1.65*len*(1-.82*compact);
        double width=len*(1-.72*compact)*(1.26+.42*surge);
        double beat=flowTime(frame)*.068;
        double take=ease(3.75,11.72,w);
        // A warm spine runs up first, then the corners light from the inside out.
        double fire=ease(220,268,t)*(1-take);
        for(int i=-3;i<=3;i++){
            Vec3 foot=hilt.add(shaft.scale(1.52-.29*abs(i))).add(right.scale(size*.043*i*(1-take)));
            Vec3 top=foot.add(up.scale(size*fire*(7.03-.88*abs(i))));
            double hot=gain*(.66+.19*sin(8*beat+3*i)+.38*drain);
            stroke(foot,top,width*.024,0xff071e,hot*.45,false);
            stroke(foot,top,width*.008,abs(i)<=1?0xffdf94:0xff1838,hot,false);
        }
        // Early inner forks bridge the spine and the lower fan.
        for(int j=0;j<(lite?6:13);j++) {
            double seed=(frame.cast.seed()&65535)*.027+j*11.9;
            double f=ease(220+j*2,253+j*2,t)*(1-take);
            if(f<.001) continue;
            double reach=size*(1-take), base=(.075+.192*j+.139*(hash(seed+41)-.5))*reach;
            for(int sign=-1;sign<=1;sign+=2) {
                double k=hash(seed+sign*4.31);
                Vec3 p=hilt.add(shaft.scale(.58+.88*j/12.)).add(up.scale(base*f));
                Vec3 q=p.add(right.scale(sign*(.16+.33*k)*reach)).add(up.scale((.06+.34*k)*reach));
                Vec3 knee=p.lerp(q,min(1,f*3));
                double g=width*(.34+.25*k);
                trace(p,knee,g,0xff0d29,gain*.94);
                if(f>1./3) trace(q,q.add(up.scale((f*1.5-.5)*(.54+2.43*hash(seed+sign))*reach)),g*.75,0xff1437,gain*.71);
            }
        }
        int layers=lite?12:23;
        for(int i=0;i<layers;i++) {
            double k=i/(layers-1.);
            double close=ease(1.65+1.68*(1-k),11.54-2.32*k,w);
            double scale=size;
            if(close>=1) continue;
            for(int sign=-1;sign<=1;sign+=2) {
                // A repeatable palette per cast, independent of frame rate.
                double seed=(frame.cast.seed()&65535)*.013+i*8.31+sign*3.74;
                double pick=hash(seed), shift=hash(seed+2.7);
                double born=t-217-43*k-8*shift;
                if(born<0) continue;
                double progress=ease(0,30+9*hash(seed+9),born)*(1-close);
                if(progress<.001) continue;
                double hot=gain*(1.12-.26*k)*(.58+.42*pick)*(.9+.1*sin(beat*5+i)+.38*drain);
                double gauge=width*(.43+.51*shift);
                int color=k<.068?(pick<.5?0xff8744:0xff4c24)
                        :pick<.08?0xff2989:pick<.32?0xff2141:pick<.74?0xff031e:0xff1231;
                Vec3 across=right.scale(sign);
                double span=(.25+1.21*k+.15*shift)*scale;
                // Contact heights are model coordinates, independent of fan size.
                // The lower, middle and upper drums end at .714, 1.166 and 1.538.
                double contact=.53+.98*min(1,k*1.43)+.055*(shift-.5);
                Vec3 toe=hilt.add(shaft.scale(contact));
                double inset=(.075+.49*k*k+.115*hash(seed+6))*scale;
                double rise=(.012+.79*k*k+.093*k*shift)*scale;
                Vec3 root=toe.add(across.scale(inset)).add(up.scale(rise));
                Vec3 corner=toe.add(across.scale(span)).add(up.scale(rise+(.16+.51*k+.059*pick)*scale));
                double height=scale*(3.98+4.28*hash(seed+12));
                Vec3 stem=root.add(up.scale(scale*(.47+1.31*k+.54*shift)));
                // Let the first highlight leave the top before starting its next pass.
                double travel=max(0,born-30-9*hash(seed+9));
                double pulse=w>=0 || travel<=0?progress:(travel*(.009+.004*pick))%1;
                // Travel along the conductor in reverse, with a final leg
                // from its junction down to the sword. Geometry stays fixed.
                double connect=min(1,progress/.062);
                Vec3 lead=toe.lerp(root,connect);
                trace(toe,lead,gauge*.63,color,hot*.72);
                if(connect<1) {
                    stroke(lead,lead.add(up.scale(gauge*.055)),gauge*.017,0xffdfa2,hot,false);
                    continue;
                }
                double run=min(1,(progress-.062)/.088);
                Vec3 knee=root.lerp(corner,run);
                trace(root,knee,gauge,color,hot);
                if(run<1) {
                    stroke(root.lerp(corner,max(0,run-.38)),knee,gauge*.012,0xffdfbb,hot,false);
                    continue;
                }
                double climb=(progress-.15)/.85;
                // A continuous stepped conductor. Locate both the growing tip and
                // travelling highlight by height on the same polyline.
                double head=Mth.clamp((pulse-.15)/.85,0.,climb);
                Vec3 peak=corner,point=corner;
                int bends=3+(int)(4*hash(seed+58));
                double last=0,offset=0;
                for(int j=0;j<=2*bends && last<climb;j++) {
                    int step=j/2;
                    double salt=seed+71*step;
                    double elbow=(.027+.043*hash(salt+37))+.64*step/bends;
                    boolean diagonal=(j&1)==1;
                    double stop=j==2*bends?1:elbow+(diagonal?.018+.018*hash(salt+28):0);
                    if(diagonal) {
                        double delta=.085+.26*hash(salt+52);
                        offset+=((offset>.22 || (span/scale+offset>.49 && hash(salt+44)<.47))?-1:1)*delta;
                        offset=max(.094-span/scale,offset);
                    }
                    Vec3 next=corner.add(up.scale(height*stop)).add(across.scale(scale*offset));
                    double f=min(1,(climb-last)/(stop-last));
                    Vec3 part=peak.lerp(next,f);
                    trace(peak,part,gauge*(diagonal?.97:.79),color,hot);
                    if(w<0 && progress>=.999 && diagonal && abs(head-stop)<.043) {
                        double glint=hot*(1-ease(0,.043,abs(head-stop)));
                        Vec3 ray=across.scale(gauge*.086);
                        stroke(next.subtract(ray),next.add(ray),gauge*.019,0xffb586,glint,true);
                        stroke(next.subtract(up.scale(gauge*.043)),next.add(up.scale(gauge*.043)),
                                gauge*.012,0xffefe2,glint,false);
                    }
                    if(diagonal && f>=1 && hash(salt+18)<.58) {
                        double extent=min(1,(climb-stop)*8);
                        Vec3 twig=part.add(up.scale(scale*(.38+.85*pick)*extent));
                        trace(part,twig,gauge*.57,color,hot*.83);
                    }
                    if(head>last && head<=stop) {
                        point=peak.lerp(next,(head-last)/(stop-last));
                        if(w>=0) {
                            Vec3 after=peak.lerp(next,min(1,(head-last+.037)/(stop-last)));
                            stroke(after,point,gauge*.032,0xff411e,hot*.58,false);
                            stroke(after,point,gauge*.011,0xffedd6,hot,false);
                        } else {
                            stroke(peak.lerp(next,max(0,(head-last-.065)/(stop-last))),point,gauge*.01,0xffbcc2,hot,true);
                        }
                    }
                    peak=part;
                    last=stop;
                }
                Vec3 inner=root.lerp(stem,min(1,climb*1.53));

                trace(root,inner,gauge*.64,color,hot*.74);
                // A finer bus rises partway along each diagonal and splits
                // again higher up. All nodes remain on the shoulder plane.
                if(hash(seed+77)<.95) {
                    Vec3 node=root.lerp(corner,.32+.37*pick);
                    Vec3 junction=node.add(up.scale(scale*(.13+.39*shift)));
                    Vec3 spur=junction.add(across.scale((.12+.26*pick)*scale)).add(up.scale((.1+.21*shift)*scale));
                    trace(node,node.lerp(junction,min(1,climb*5)),gauge*.68,color,hot*.75);
                    if(climb>.2) trace(junction,junction.lerp(spur,min(1,climb*5-1)),gauge*.61,color,hot*.84);
                    if(climb>.4) trace(spur,spur.add(up.scale((climb*5-2)*scale*(.43+.76*pick))),gauge*.54,color,hot*.66);
                }
                int low=tint(color,.032*hot);
                vertex(root,low); vertex(corner,low); vertex(peak,color); vertex(inner,color);
                if(head>.001 && head<.995) {
                    hot*=ease(0,.055,head)*(1-ease(.92,1,head));
                    Vec3 dx=right.scale(.085*gauge),dy=up.scale(.024*gauge);
                    stroke(point.subtract(dx),point.add(dx),gauge*.007,color,hot,true);
                    stroke(point.subtract(dy),point.add(dy),gauge*.007,0xffefd4,hot,true);
                }
            }
        }
    }

    private void trace(Vec3 a,Vec3 b,double gauge,int rgb,double alpha) {
        stroke(a,b,gauge*.048,rgb,alpha*.31,false);
        stroke(a,b,gauge*.014,rgb,alpha*.96,false);
        stroke(a,b,gauge*.0033,0xffb7bc,alpha*.49,false);
    }

    private void fork(Vec3 a, Vec3 b, java.util.Random rand, double gain, double width, int depth) {
        if (gain < .03) return;
        if (depth > 0) {
            double d = a.distanceTo(b)*(depth>4?.15:.24);
            Vec3 mid = a.lerp(b,.5).add((rand.nextDouble()-.5)*d,(rand.nextDouble()-.5)*d,(rand.nextDouble()-.5)*d);
            fork(a,mid,rand,gain,width,depth-1);
            fork(mid,b,rand,gain*.94,width*.92,depth-1);
            if (depth==3 && rand.nextDouble()<.44) {
                Vec3 branch = mid.add(b.subtract(a).scale(.39)).add(
                        (rand.nextDouble()-.5)*d*2,(rand.nextDouble()-.5)*d*2,(rand.nextDouble()-.5)*d*2);
                fork(mid,branch,rand,gain*.78,width*.66,depth-1);
            }
            return;
        }
        if (a.lengthSqr()<.25 || b.lengthSqr()<.25) return;
        stroke(a,b,width*6.,0xff1a3a,.3*gain,false);
        stroke(a,b,width*2.4,0xff5a66,.6*gain,false);
        stroke(a,b,width*1.1,0xfff9de,gain,false);
    }

    protected abstract void vertex(Vec3 v, int color);

    @Override protected void stroke(Vec3 a, Vec3 b, double width, int rgb, double alpha, boolean spark) {
        if (width <= 0) return;
        // Strokes grazing the lens swell into screen-sized blobs: fade them out up close.
        double nearest = Math.sqrt(Math.min(a.lengthSqr(), b.lengthSqr()));
        alpha *= ease(.2, .8, nearest);
        // Off-caster shots (wides, the blast close-up): debris passing the lens fades in 2-4 blocks.
        if (frame.o.lengthSqr() > 64) alpha *= ease(2, 4, nearest);
        alpha *= 1-dip;
        if (alpha < .006) return;
        Vec3 tangent = b.subtract(a);
        Vec3 n = tangent.cross(a).normalize().scale(width);
        int color = rgb | (int)(255 * min(1, alpha)) << 24;
        if (spark) {
            Vec3 c = a.lerp(b, .77);
            vertex(a, rgb);
            vertex(c.add(n), color);
            vertex(b, color);
            vertex(c.subtract(n), color);
        } else {
            // Soft profile: full at the centre line, fading to nothing at both edges, so
            // stacked glow and core strokes blend instead of reading as cut-out layers.
            Vec3 wide=n.scale(1.5);
            int edge=rgb & 0xffffff;
            vertex(a.subtract(wide), edge);
            vertex(a, color);
            vertex(b, color);
            vertex(b.subtract(wide), edge);
            vertex(a, color);
            vertex(a.add(wide), edge);
            vertex(b.add(wide), edge);
            vertex(b, color);
        }
    }

}
