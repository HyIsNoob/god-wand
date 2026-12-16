package net.godwand.neoforge.client.crimson;

import net.godwand.config.GodWandConfig;
import static java.lang.Math.*;
import static net.godwand.neoforge.crimson.CrimsonNet.*;
import static net.godwand.neoforge.client.crimson.CrimsonSlash.ease;
import static net.godwand.neoforge.client.crimson.CrimsonClient.Cue;

/** One envelope per rendered frame. All times in game ticks, independent of FPS. */
final class CrimsonMotion {
    static final double CUT=2.04;
    double draw,silver,glow,yaw,pitch,roll,zoom,kick,ink,angle,phase,style;
    private double strength;
    private static double pulse(double t,double width){
        return t<0?0:1-ease(0,width,t);
    }
    private void hit(double t,double power,double direction,int kind,double hold){
        if(t<0||t>15||power<=0)return;
        // A smooth recoil and return along the cut. The impact image has its own clock.
        double x=t;
        double a=toRadians(direction);
        double lead=power*sin(x*1.19)*exp(-x*.53)*1.72;
        double lift=power*sin(x*1.65)*exp(-x*.63);
        yaw+=lead*cos(a)*.91;
        pitch-=lead*(.58+.4*sin(a))+.32*lift;
        roll+=lead*.53*cos(a);
        zoom+=power*.05*sin(x*.81)*exp(-x*.34);
        double weight=power*pulse(t,kind>=3?10:6);
        if(weight<=strength)return;
        strength=weight;
        kick=min(1,weight*.78);
        phase=t;
        style=kind;
        angle=a;
        ink=kind==0?0:min(1,power)*(1-ease(hold,hold+.9,t));
    }
    // Shared by the palm, bloom and camera. Short attack, softer decay.
    static double chargeBeat(double u){
        double x=u<.38?u-.22:u<.64?u-.52:u<.84?u-.755:u-.94;
        return ease(-.038,0,x)*(1-ease(0,.108,x));
    }
    void action(Cue c,float partial){
        var f=c.f;
        double t=c.age(partial);
        glow=switch(f.kind()){
            case CHARGE -> .42+.81*ease(0,f.data(),t);
            case RELEASE -> (1.12-.33*ease(1.4,4.6,t)+.5*ease(6,9,t))*(1-ease(8,16,t));
            case REND,CLEAVE_SHOT -> 1.16*(1-ease(5,13,t));
            default -> 0;
        };
        switch(f.kind()){
            case REND -> {
                int index=f.data()%10;
                boolean end=index==4;
                double axis=f.angle()+(index%2)*180;
                zoom-=.035*pulse(t,1.6);
                hit(t-.55,end?1.1:.78+.13*index,axis,0,0);
                hit(t-3,end?1.85:.27,axis,end?1:0,end?1.2:0);
            }
            case CLEAVE_SHOT -> {
                double release=t-net.godwand.neoforge.crimson.CrimsonNet.CLEAVE_LAUNCH;
                zoom-=.039*ease(0,3.6,t)*pulse(t,7);
                hit(release+.12,1.17,85,0,0);
                glow+=.58*pulse(release,3.2);
            }
            case CHARGE -> {
                double u=t/f.data();
                draw=.57*ease(.05,.93,u);
                silver=1.34*draw;
                zoom-=.065*ease(.6,1,u);
                double beat=chargeBeat(u)*(.38+.62*min(1,u));
                glow+=.84*beat;
                yaw+=.32*beat*sin(2.18*t);
                pitch-=.43*beat*cos(1.84*t);
                roll+=.54*beat*sin(1.49*t);
                zoom+=.018*beat;
                hit(t-f.data(),.42,f.angle(),0,0);
            }
            case RELEASE -> {
                draw=.57*(1-ease(2.8,4.4,t));
                zoom-=.065*(1-ease(1.85,2.71,t))+.062*ease(0,1.61,t)*(1-ease(1.61,2.81,t));
                hit(t-CUT,4.86,f.angle(),0,0);
                hit(t-5.29,4.22,f.angle()+180,3,1.36);
                silver=1-ease(13,22,t);
                hit(t-12,2.12,88,0,.3);
            }
            default -> {}
        }
    }
    void contact(Cue c,float partial){
        double t=c.age(partial);
        if(t>=9)return;
        silver=1-ease(1.5,7,t);
        glow=max(glow,1.22*silver);
        if(c.f.kind()==net.godwand.neoforge.crimson.CrimsonNet.Kind.CONTACT){
            hit(t,1.17,c.f.angle(),0,0);
            hit(t-2.62,.59,c.f.angle()+148,0,0);
        }else{
            hit(t,1.58,26,2,.84);
            hit(t-3.25,.61,116,0,0);
        }
    }
    void shrine(double t,int end,double factor,CrimsonField.Hit hit,double pressure){
        glow=max(glow,factor*(.48+.56*ease(12,40,t))*(1-ease(ACTIVE+4,ACTIVE+18,t)));
        double rise=factor*ease(57,66,t)*(1-ease(88,99,t));
        double shock=factor*ease(99,101,t)*(1-ease(103,117,t));
        double rumble=.46*rise+1.18*shock;
        pitch+=rumble*(.72*sin(t*1.35)+.32*sin(t*2.33));
        yaw+=rumble*(.39*sin(t*1.76)+.28*sin(t*.79));
        roll+=rumble*.49*sin(t*1.12);
        if(t<ACTIVE+10){
            hit(t-104,1.56*factor,121,0,0);
            hit(t-25,.91*factor,5,0,0);
            hit(t-72,.74*factor,125,0,0);
            hit(t-39,.31*factor,90,0,0);
            hit(t-61,.58*factor,90,0,0);
            hit(t-83,.68*factor,90,0,0);
            hit(t-BITE,3.18*factor,84,4,1.37);
            return;
        }
        // A faint continuous tremor between impacts. No FOV breathing or accumulated drift.
        double u=t-ACTIVE;
        // Match the three one-way sky sweeps without pulsing the field of view.
        double beat=(u*.5)%47;
        double strike=beat<13?beat-6:beat<32?beat-18:beat-38;
        strike*=2;
        if(strike>=0 && strike<5){
            double knock=.61*factor*ease(.2,.85,pressure)*exp(-.59*strike)*sin(1.65*strike);
            pitch-=.83*knock;
            roll+=(beat<32?-.38:.38)*knock;
        }
        double bed=factor*(.68+1.93*pressure+1.2*pressure*max(0,pressure-.2))*ease(10,17,u)*(1-ease(end-10,end,t));
        yaw+=bed*(.047*sin(.91*u)+.024*sin(1.67*u+.6));
        pitch+=bed*(.082*sin(1.23*u+.28)+.037*sin(1.91*u));
        roll+=bed*(.056*sin(.84*u-.51)+.026*sin(1.49*u));
        if(hit==null)return;
        double x=t-hit.tick();
        if(x<0||x>=4)return;
        double gain=factor*hit.power()*(1.42+1.12*pressure);
        double recoil=gain*sin(x*1.92)*exp(-x*.69)*pulse(x,4);
        pitch-=.49*recoil;
        roll+=hit.side()*.64*recoil;
        yaw+=hit.side()*.28*recoil;
        // Passive hits use rotation only. Never change the flight lens.
        if(gain>.95)glow+=.42*gain*pulse(x,2.3);
    }
    void clamp(){
        var cfg=GodWandConfig.CLIENT;
        double shake=cfg.cameraShake;
        yaw=shake*3.3*tanh(yaw/3.3);
        pitch=shake*3.6*tanh(pitch/3.6);
        roll=shake*1.3*tanh(roll/1.3);
        zoom=shake*.235*tanh(zoom/.235);
        if(!cfg.impactFrames)ink=0;
        if(!cfg.postEffects){draw=0;ink=0;kick=0;glow=0;}
    }
}
