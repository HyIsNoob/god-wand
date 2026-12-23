package net.godwand.client;

import net.godwand.client.enuma.EaFrame;
import net.godwand.client.enuma.EaMotion;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;



/** Render camera only. No changes to F5, player pitch/yaw, movement, sensitivity or FOV settings. */
final class EaDirector {
    static double lens = 1, playerLens;
    // Bloom kick on each cut of the post-activation edit (read by the storm pass).
    static double cutFlash = 0;
    private static Vec3 socket;

    // Fifth-order ease keeps acceleration continuous at both ends.
    private static double glide(double a,double b,double t) {
        double u=Mth.clamp((t-a)/(b-a),0.,1.);
        return u*u*u*(10+u*(6*u-15));
    }
    private static long serial;
    private static double sample;

    // The hand transform includes skin width and the active pose. Retain it in
    // body space so the next camera setup can follow a turning player.
    static void observe(LocalPlayer player, Vec3 hand, Vec3 camera, EaFrame f, float partial) {
        if (f.age < 20 || f.age > 65 || f.cancel >= 0 || f.release >= 0) return;
        float yaw = (float)toRadians(Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot));
        Vec3 local = camera.add(hand).subtract(player.getEyePosition(partial)).yRot(yaw);
        if (local.lengthSqr() > 2.56) return;
        socket = local;
        serial = f.cast.seed();
        sample = f.age;
    }
    // Accelerates from rest and leaves at 1.5x the average speed, so a shot is
    // still travelling when it is cut (owner rule: never ease to a stop before a cut).
    private static double launch(double a,double b,double t) {
        double u=Mth.clamp((t-a)/(b-a),0.,1.);
        return u*u*(3-u)/2;
    }
    private static double linear(double a,double b,double t) {
        return Mth.clamp((t-a)/(b-a),0.,1.);
    }
    private static double sq(double v) {
        return v*v;
    }
    // Smooth pseudo-noise in [-1,1]: three incommensurate sines.
    private static double wobble(double t,double seed) {
        return .5*sin(6.283*t+seed)+.3*sin(10.68*t+2.3*seed)+.2*sin(18.2*t+4.1*seed);
    }
    private static double lerp(double a,double b,double u) { return a+(b-a)*u; }
    // The end of the draw overlaps the beginning of the orbit.
    static final double SOLO_START=94, SOLO_END=212;
    // Fade through black between the draw's impact and the solo shot (matches storm.frag).
    static double dip(EaFrame f) {
        if (!f.mine || f.windup>=0 || f.cancel>=0 || !GodWandConfig.CLIENT.enumaCamera) return 0;
        return 0;
    }
    // The solo blade shot paints the world out; EaCinema then draws the blade over the body.
    private static double powerOff=1, powerSide=0;
    private static long wideSeed, closeSeed, gateSeed;
    private static float gateAngle;
    private static long shoulderSeed;
    private static int shoulderCut;
    private static Vec3 shoulderOffset;
    private static EaSight.Track wideTrack, closeTrack, sideTrack, faceTrack;
    static boolean solo(EaFrame f) {
        return f.mine && f.windup<0 && f.cancel<0 && f.raw>=SOLO_START && f.raw<SOLO_END && GodWandConfig.CLIENT.enumaCamera;
    }
    private static double frac(double v) { return v-floor(v); }
    // Cubic ease: peak speed 1.5x average (quintic glide peaks at 1.9x and reads as a yank).
    private static double smooth(double a,double b,double t) { double u=linear(a,b,t); return u*u*(3-2*u); }
    private static Vec3 lerp(Vec3 a,Vec3 b,double u) {
        return a.add(b.subtract(a).scale(u));
    }

    // Reuse the same heading at release, including early release and a long hold.
    private static final double HOLD_RADIUS=6.85, HOLD_RISE=4.32, HOLD_LENS=1.065;
    private static double orbit(double a) {
        // Cruise instead of stacking two angular accelerations in mid-orbit.
        // The integrated velocity has equal 14-unit ramps at both ends.
        double v=Mth.clamp(a-94,0.,132.);
        double travel=v<14 ? v*v/28 : v>118 ? 118-sq(132-v)/28 : v-7;
        return toRadians(398-325*travel/118-106*smooth(180,333,a));
    }

    private static long aimSeed=Long.MIN_VALUE;
    private static Vec3 readyLook;
    private static double aimStart;
    private static double aimBlend(double a) {
        return max(glide(314,335,a),glide(aimStart,aimStart+12,a));
    }

    static net.godwand.neoforge.client.crimson.CrimsonClient.View frame(LocalPlayer p, EaFrame f, float partial, Vec3 vanilla, float yaw, float pitch, float roll) {
        double t = f.age, r = f.release, a = f.raw;
        cutFlash=0;
        if (a < 8 || f.cancel >= 0 || r >= 119+net.godwand.enuma.EaView.HOLD_TICKS) return null;
        if (f.windup < 0 && a >= 336) return null;
        Vec3 eye = p.getEyePosition(partial);
        Vec3 look = p.getViewVector(partial);
        if(aimSeed!=f.cast.seed() || readyLook==null) {
            aimSeed=f.cast.seed();
            readyLook=look;
            aimStart=336;
        }
        if(f.windup<0) {
            if(a<279) readyLook=look;
            else if(readyLook.dot(look)<.99985 && aimStart==336 && a<314) aimStart=a;
            if(a>=280 && aimBlend(a)>=1) return null;
        }
        int side = EaPortable.side(p);
        double facing = toRadians(Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot));
        Vec3 front = new Vec3(-sin(facing), 0, cos(facing));
        Vec3 out = new Vec3(-side * cos(facing), 0, -side * sin(facing));
        Vec3 pos, target;
        double glass, home, tilt=0, trauma=0, hz=8;
        boolean onTrack=false;
        double jolt0=-1; // seconds since the beam fired, for the one big activation jolt
        if (f.windup >= 0) {
            Vec3 origin=f.cast.origin();
            double w=f.windup;
            if (w>=EaMotion.RESUME) jolt0=(w-EaMotion.RESUME)/20;
            Vec3 flat=new Vec3(f.z.x,0,f.z.z).normalize();
            Vec3 beside=new Vec3(-side*flat.z,0,side*flat.x);
            if (flat.lengthSqr()<.5) flat=front;
            beside=new Vec3(-side*flat.z,0,side*flat.x);
            // Cut on a beam surge: each cut lands on a bloom kick, so it reads as a hit.
            for (double c : new double[]{76}) { double d=w-c; if (d>=-.6 && d<5) cutFlash=max(cutFlash,exp(-max(0,d)/1.3)); }
            if (w < 18) {
                // Where the eye sits relative to the cast before the recoil moves him.
                Vec3 rel=eye.subtract(new Vec3(origin.x,eye.y,origin.z));
                powerOff=-rel.dot(flat);
                powerSide=rel.dot(beside);
            }
            if (w < 24) {
                // Track the last lit junction into the tip, then cut on the
                // first forward wrist motion. Never swing through the head.
                double c0=EaMotion.CONTACT,c1=EaMotion.RESUME;
                if(w<12.15) {
                    // Arrive before the last junction drains. Continue tracking across
                    // the guard rather than parking the lens on the tip.
                    double zoom=smooth(0,9.85,w), edge=aimBlend(a);
                    double drift=smooth(6.8,13.2,w);
                    double az=orbit(a+.85*w);
                    Vec3 radial=out.scale(sin(az)).subtract(front.scale(cos(az)));
                    Vec3 start=eye.add(radial.scale(HOLD_RADIUS)).add(out.scale(.16)).add(0,-1.46,0);
                    Vec3 sight=radial.scale(-HOLD_RADIUS).add(0,HOLD_RISE,0).normalize();
                    Vec3 tip=eye.add(out.scale(.48)).add(0,2.1,0);
                    if(EaPortable.bladeHilt!=null && abs(EaPortable.bladeRaw-a)<4 && edge<.9)
                        tip=EaPortable.bladeHilt.add(EaPortable.bladeAxis.scale(1.542));
                    Vec3 close=tip.add(out.scale(1.06+.27*drift)).subtract(front.scale(1.52-.42*drift)).add(0,-.76+.21*drift,0);
                    // Interpolate the viewing angle and log distance separately. A straight
                    // chord past the blade squeezed most of the pan into the last 0.15 s.
                    Vec3 focus=tip.add(0,.18-.32*drift,0);
                    Vec3 offset=close.subtract(focus);
                    double endAz=atan2(offset.dot(out),-offset.dot(front));
                    double arc=az+atan2(sin(endAz-az),cos(endAz-az))*zoom;
                    double radius=exp(lerp(log(HOLD_RADIUS),log(offset.horizontalDistance()),zoom));
                    double pitchUp=lerp(atan2(HOLD_RISE,HOLD_RADIUS),
                            atan2(-offset.y,offset.horizontalDistance()),zoom);
                    Vec3 arm=out.scale(sin(arc)).subtract(front.scale(cos(arc)))
                            .add(0,-tan(pitchUp),0).scale(radius);
                    Vec3 pivot=lerp(start.add(sight.scale(hypot(HOLD_RADIUS,HOLD_RISE))),focus,zoom);
                    // Cut on the pressure ring from the viewmodel to a matching
                    // world-space tip. Keep the lens outside the player's head.
                    if(edge>.96 && zoom<.12) return null;
                    Vec3 entry=tip.add(out.scale(.57)).subtract(front.scale(2.38)).add(0,-1.05,0);
                    Vec3 insert=lerp(entry,close,zoom);
                    Vec3 aim=focus.add(out.scale(-.46*(1-zoom))).add(0,-.48*(1-zoom),0);
                    pos=lerp(pivot.add(arm),insert,edge);
                    target=pos.add(lerp(arm.normalize().scale(-1),aim.subtract(insert).normalize(),edge));
                    glass=lerp(lerp(HOLD_LENS,.94,edge),.79-.068*drift,zoom);
                } else {
                    // Three-quarter view from the sword side. Keep face, grip
                    // and point separated in projection through the compression.
                    double push=smooth(11.7,19.7,w);
                    double knock=1-exp(-max(0,w-c1)/2.3);
                    Vec3 sideRail=beside.scale(3.48-.64*push+1.15*knock);
                    pos=eye.add(sideRail).add(flat.scale(2.39+.40*push+.32*knock))
                            .add(0,-.52+.23*push+.24*knock,0);
                    target=eye.add(f.z.scale(.79+.39*push)).add(beside.scale(.16))
                            .add(0,.69-.84*smooth(12,17.6,w),0);
                    glass=.95-.137*push+.21*knock;
                    tilt=side*(1.9-1.4*push);
                }
                // A fine tremor builds while the blow is held, then the full hit.
                trauma=w<c0 ? .12*linear(0,10,w) : w<c1 ? .2+.25*linear(c0,c1,w) : 1-.35*linear(c1,24,w);
                hz=12;
            } else {
                // Power shot: close behind the caster, low, a silhouette braced against the
                // beam. One straight move only: the blast shoves the lens back and out along a
                // single diagonal, then it keeps drifting the same way, slowing but never
                // stopping (no rise, no fall, no change of direction).
                // Anchored to the cast, not the eye: the recoil shoves the caster back inside
                // a camera that keeps its own line (it followed his jittery recoil before).
                Vec3 anchor=new Vec3(origin.x,eye.y,origin.z).subtract(flat.scale(powerOff)).add(beside.scale(powerSide));
                // Starts close but to one side, so the beam runs off at an angle instead of a
                // red disc behind him; the line back-and-out is kept, and in the last 0.4 s it
                // accelerates to ~6 b/s so the cut to the wide carries the motion.
                Vec3 close=anchor.subtract(flat.scale(1.5)).subtract(beside.scale(1.35)).add(0,-.6,0);
                Vec3 back=flat.scale(-.7).subtract(beside.scale(.71)).normalize();
                double dt0=w-24, late=max(0,w-68);
                double travel=1.12*(1-exp(-dt0/5))+.055*dt0+.15*late*late/8;
                pos=close.add(back.scale(travel));
                target=anchor.add(f.z.scale(5)).add(0,.15,0);
                glass=1.22-.08*linear(24,76,w);
                tilt=-4+2.5*linear(24,76,w);
                // A single pressure wave catches the shoulder camera after the cut.
                // The recoil rings down instead of repeatedly kicking the horizon.
                double impactAge=max(0,dt0-1.8);
                double shock=impactAge*impactAge*exp(2-2*impactAge);
                double shake=GodWandConfig.CLIENT.cameraShake;
                double ring=shake*(shock-.48*sq(impactAge/3.2)*exp(2-2*impactAge/3.2));
                target=target.add(beside.scale(.21*ring)).add(0,.32*ring,0);
                tilt+=side*1.85*ring;
                glass+=.056*shock*shake;
                trauma=.94-.48*smooth(26,41,w);
                hz=5;
                if (w >= 76 && r<177) {
                    if (wideSeed!=f.cast.seed()) {
                        wideSeed=f.cast.seed();
                        wideTrack=EaSight.plan(p,f,flat,beside,false);
                        sideTrack=wideTrack!=null ? null : EaSight.beside(p,eye,f.z,flat,beside,false);
                    }
                    if (w>=128 && closeSeed!=f.cast.seed()) {
                        closeSeed=f.cast.seed();
                        closeTrack=EaSight.plan(p,f,flat,beside,true);
                        faceTrack=wideTrack!=null || closeTrack!=null ? null : EaSight.beside(p,eye,f.z,flat,beside,true);
                    }
                    // Keep a single pass through the aftermath instead of cutting
                    // back to the beginning of the wide rail after the close shot.
                    double closeEnd=wideTrack!=null ? 180 : 197;
                    boolean closeShot=w>=128 && w<closeEnd && closeTrack!=null;
                    EaSight.Track rail=closeShot ? closeTrack : wideTrack;
                    if (rail!=null) {
                        double dt=w-76;
                        double u=closeShot ? linear(128,closeEnd,w) : linear(76,197,w);
                        pos=rail.at(1.32*u-.32*u*u);
                        target=rail.subject();
                        onTrack=true;
                        double wave=dt<10 ? 0 : exp(-(dt-10)/6);
                        double after=glide(180,197,w);
                        glass=closeShot ? 1.15 : 1.01+.06*wave+.09*after;
                        tilt=closeShot ? -4+3*u : 0;
                        trauma=closeShot ? .85 : min(1,.42+.58*wave)*(1-after);
                        hz=closeShot ? 7 : 9;
                    } else {
                        // Enclosed spaces: keep moving, first past his shoulder, then along his face.
                        boolean face=w>=128 && faceTrack!=null;
                        EaSight.Track dolly=face ? faceTrack : sideTrack;
                        double u=face ? linear(128,197,w) : linear(76,197,w);
                        if (dolly!=null) {
                            pos=dolly.at(u);
                            target=dolly.subject();
                            onTrack=true;
                        } else {
                            // No room at all: back away along one line, as far as the wall allows.
                            pos=eye.add(flat.scale(-3).subtract(beside.scale(1.4)).add(0,.8,0).scale(.55+.75*u));
                            target=eye.add(f.z.scale(8));
                        }
                        glass=1.04;
                        tilt=0;
                        trauma=.22;
                    }
                }
            }
            home=0;
            // Let the last ejecta land. Cut back behind the caster, wait for
            // the descent, then move along the real sight line to the eye.
            if(r>=177) {
                double settle=glide(177,189,r);
                home=glide(187,199,r);
                pos=eye.subtract(look.scale(4.7-.42*settle)).add(out.scale(1.65)).add(0,1.8-.6*settle,0);
                target=eye.add(look.scale(8)).add(0,-.58*(1-settle),0);
                glass=.97;
                tilt=0;
                trauma=.06*(1-settle);
            }
        } else if(a<84) {
            // Gate, then the draw: one continuous move instead of a cut.
            Vec3 gate=f.cast.pedestal();
            double u=glide(10,80,min(a,80));
            Vec3 posA=gate.add(front.scale(1.19+1.81*u)).add(out.scale(.37+.57*u)).add(0,1.47,0);
            Vec3 tgtA=gate.add(0,.13+.83*u,0);
            double v=launch(60,112,a);
            Vec3 posB=gate.add(out.scale(2.27+.35*v)).add(front.scale(.88)).add(0,.81,0);
            Vec3 tgtB=gate.subtract(front.scale(.18)).add(0,.91+.61*v+.22*glide(84,98,a),0);
            double w=glide(48,84,a);
            pos=lerp(posA,posB,w);
            target=lerp(tgtA,tgtB,w);
            glass=.86;
            trauma=0;
            hz=12;
            home=0;
        } else {
            // One winding around the guard, continuing into a single widening arc.
            // Measure azimuth against the body, independent of wrist tilt and handedness.
            Vec3 hilt=EaPortable.bladeHilt, axis=EaPortable.bladeAxis;
            if(hilt==null || abs(EaPortable.bladeRaw-a)>6) {
                hilt=eye.add(front.scale(.45)).add(0,-.35,0);
                axis=new Vec3(0,1,0);
            }
            double join=glide(84,106,a);
            double initial=atan2(2.27+.35*launch(60,112,a),-1.06);
            double az=lerp(initial,orbit(a)-2*PI,smooth(84,114,a));
            Vec3 radial=out.scale(sin(az)).subtract(front.scale(cos(az)));
            // Guard detail, full silhouette, then the rotating seams. Keep the
            // lens steady and move the camera along one continuous winding.
            double climb=smooth(94,151,a), reveal=smooth(155,211,a);
            double rise=smooth(186,237,a), wide=smooth(222,280,a);
            double elevation=toRadians(-29+71*climb-85*reveal);
            double pull=smooth(110,144,a), approach=smooth(144,175,a);
            double depart=smooth(178,216,a);
            double dist=.99+1.17*pull-1.18*approach+1.34*depart;
            double radius=lerp(dist*cos(elevation),HOLD_RADIUS,wide);
            double drop=lerp(-dist*sin(elevation),3.42,wide);
            double aim=.48+.27*pull+.34*approach+.01*depart+.35*rise;
            Vec3 focus=hilt.add(axis.scale(aim));
            if(a<108) {
                // Continue from the actual draw rail. Track the centre of the
                // turning blade without inheriting a frame of hand latency.
                Vec3 gate=f.cast.pedestal();
                double u=launch(60,112,a);
                Vec3 start=gate.subtract(front.scale(.18)).add(0,.91+.61*u+.22*glide(84,98,a),0);
                double turn=PI*(1-smooth(89,104,a));
                Vec3 path=gate.add(front.scale(.58*sin(turn))).add(0,1.44+.67*smooth(88,102,a),0);
                focus=lerp(lerp(start,path,smooth(84,94,a)),focus,glide(95,108,a));
                radius=lerp(hypot(2.27+.35*u,1.06),radius,join);
                drop=lerp(start.y-gate.y-.81,drop,join);
            }
            target=lerp(focus,eye.add(out.scale(.16)).add(0,1.96,0),wide);
            pos=target.add(radial.scale(radius)).add(0,-drop,0);
            target=target.add(0,(HOLD_RISE-3.42)*wide,0);
            double lock=1.38*EaPortable.lock(a)*GodWandConfig.CLIENT.cameraShake;
            glass=lerp(.89+.07*climb,HOLD_LENS,wide)-.028*lock;
            target=target.add(0,-.012*lock,0);
            tilt=side*(4.5*(1-reveal)+.63*lock);
            glass=lerp(.86,glass,join);
            tilt*=join;
            trauma=.08*join;
            home=aimBlend(a);
        }
        if (f.windup<0 && a<106) {
            var gate=f.cast.pedestal();
            if (gateSeed!=f.cast.seed()) {
                gateSeed=f.cast.seed();
                gateAngle=EaSight.gateAngle(p,gate,front,out);
            }
            pos=gate.add(pos.subtract(gate).yRot((float)(gateAngle*(1-glide(84,106,a)))));
        }
        playerLens = max(home, f.windup>=0 ? 1-smooth(1,7,f.windup) : 1-smooth(8,19,a));
        // Resolve collision before computing the angle, including on return.
        // The solo shot replaces the world background and has no terrain horizon.
        if (!onTrack && !solo(f)) {
            Vec3 anchor=eye;
            if (f.windup<0 && a<84) anchor=f.cast.pedestal().add(0,.85,0);
            Vec3 clipped=EaSight.near(p,anchor,pos);
            if (f.windup>=24) {
                // Cache the side, not a world position. Equally clear shoulders can
                // differ by a few ulps each frame, especially during recoil.
                int cut=r>=177 ? 2 : f.windup>=76 ? 1 : 0;
                if (shoulderSeed!=f.cast.seed() || shoulderCut!=cut) {
                    shoulderSeed=f.cast.seed();
                    shoulderCut=cut;
                    shoulderOffset=null;
                }
                if (shoulderOffset==null && clipped.distanceToSqr(anchor)<3.24) {
                    double best=clipped.distanceToSqr(anchor);
                    int preferred=pos.subtract(anchor).dot(out)<0 ? -1 : 1;
                    for(int sign : new int[]{preferred,-preferred}) {
                        Vec3 offset=out.scale(2.1*sign).add(0,1.25,0);
                        double distance=EaSight.near(p,eye,eye.add(offset)).distanceToSqr(eye);
                        if (distance>best+.04) {
                            shoulderOffset=offset;
                            best=distance;
                        }
                    }
                }
                if (shoulderOffset!=null) clipped=EaSight.near(p,eye,eye.add(shoulderOffset));
            }
            if (clipped.distanceToSqr(anchor)<.64) {
                Vec3 raised=EaSight.near(p,anchor,pos.add(0,2.4,0));
                if (raised.distanceToSqr(anchor)>clipped.distanceToSqr(anchor)) clipped=raised;
            }
            pos=clipped;
            if (pos.distanceToSqr(eye)<.36 && home==0) return null;
        }
        Vec3 dir=target.subtract(pos).normalize();
        if (home > 0) {
            pos=lerp(pos,eye,home);
            dir=lerp(dir,look,home).normalize();
            glass+=(1-glass)*home;
        }
        float y=(float)(yaw+Mth.wrapDegrees(toDegrees(atan2(-dir.x,dir.z))-yaw));
        float x=(float)toDegrees(atan2(-dir.y,hypot(dir.x,dir.z)));
        // Rotation-only trauma shake (trauma squared), scaled by the shake setting.
        // Shake = slow handheld drift (<= 7 Hz, about 0.6 deg) plus discrete jolts every
        // 0.3-0.5 s that decay in about 0.15 s. Trauma above .3 scales the jolts.
        double cfg=GodWandConfig.CLIENT.cameraShake, amp=sq(trauma)*cfg, sec=t/20, time=sec*min(hz,7);
        y+=(float)(1.1*amp*wobble(time,0));
        x+=(float)(.9*amp*wobble(time,1.7));
        roll+=(float)(tilt+1.3*amp*wobble(time,3.1));
        double jolt=cfg*max(0,(trauma-.3)/.7);
        // Keep the authored launch impulse clear of random follow-up kicks.
        if (r>=0) jolt*=.32*smooth(12,32,r);
        if (jolt>0) {
            for (int k=(int)floor(sec/.4), j=k-1; j<=k; j++) {
                double h=frac(sin(j*12.9898+f.cast.seed()%997)*43758.5453), at=j*.4+.1*h, dt=sec-at;
                if (dt<0 || dt>.5) continue;
                double kick=(2.5+1.5*h)*jolt*(dt/.03)*exp(1-dt/.03), ang=h*13.7;
                y+=(float)(kick*cos(ang));
                x+=(float)(.8*kick*sin(ang));
                roll+=(float)(.5*kick*sin(ang*1.7));
            }
        }
        if (jolt0>=0) {
            // One big jolt as the beam fires: about 5 deg, rising in 50 ms, gone in about 0.5 s.
            double k=8*GodWandConfig.CLIENT.cameraShake*(jolt0/.05)*exp(1-jolt0/.05);
            y+=(float)k;
            x-=(float)(.6*k);
            roll+=(float)(.4*k);
        }
        lens=glass;
        return new net.godwand.neoforge.client.crimson.CrimsonClient.View(pos,y,x,roll,onTrack || solo(f) || eye.distanceToSqr(pos)>.45*.45);
    }
}
