#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform sampler2D Mirror;
uniform mat4 Unclip;
uniform mat4 Clip;
uniform vec4 Center; // camera-relative cast point and radius
uniform vec4 Base;   // shrine and visibility
uniform vec4 Beat;   // clock, throat, closing, impact
uniform vec4 Style;  // reflection, Fuga, ice, caster
uniform vec4 Sun;
uniform vec4 Front; // camera-relative mouth and expanding pressure radius
uniform vec4 Scar0,Scar1,Scar2,Scar3,Scar4;
uniform vec4 Step0,Step1,Step2,Step3;
in vec2 at;
out vec4 fragColor;
float hash(vec2 p){
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p){
    vec2 b=floor(p),t=fract(p);
    t=t*t*(3.-2.*t);
    return mix(mix(hash(b),hash(b+vec2(1,0)),t.x),mix(hash(b+vec2(0,1)),hash(b+1.),t.x),t.y);
}
float cloud(vec2 p){
    return noise(p)*.52+noise(p*2.08)*.28+noise(p*4.31)*.14+noise(p*8.9)*.06;
}
float sat(float v){return clamp(v,0.,1.);}
// A reflected scene ray supplements the planar shrine pass with nearby geometry.
// Only accept samples above the waterline with matching depth, including entities.
vec3 surface(vec3 w,vec3 ray,vec2 slope,vec3 sky){
    vec3 dir=reflect(ray,normalize(vec3(slope.x*.055,1.,slope.y*.068)));
    float distanceAlong=.18;
    for(int i=0;i<9;i++){
        vec3 q=w+dir*distanceAlong;
        vec4 h=Clip*vec4(q,1.);
        if(h.w<=0.)break;
        vec2 uv=h.xy/h.w*.5+.5;
        if(any(lessThan(uv,vec2(.002)))||any(greaterThan(uv,vec2(.998))))break;
        float z=texture(Depth,uv).r;
        vec4 pos=Unclip*vec4(uv*2.-1.,z*2.-1.,1.);
        vec3 hit=pos.xyz/max(.00001,pos.w);
        float residual=length(q)-length(hit);
        if(hit.y>w.y+.08&&residual>0.&&residual<.16+.34*distanceAlong){
            float border=min(min(uv.x,uv.y),min(1.-uv.x,1.-uv.y));
            vec3 bounce=texture(Scene,uv).rgb*vec3(.75,.36,.46);
            return mix(sky,bounce,smoothstep(0.,.10,border));
        }
        distanceAlong=distanceAlong*1.63+.19;
    }
    return sky;
}
// Four overlapping packets of capillary waves anchored to actual footfalls.
vec3 wakeAt(vec2 p,vec4 stamp){
    vec2 q=p-stamp.xy;
    float k=stamp.z;
    if(k<=0.||k>=1.||dot(q,q)>18.)return vec3(0.);
    float r=length(q);
    float phase=r-3.1*k;
    float crest=exp(-abs(phase)*5.)*smoothstep(0.,.08,k)*(1.-smoothstep(.36,1.,k));
    return vec3(q/max(r,.06)*sin(phase*15.)*crest,crest);
}
vec3 lake(vec3 w,vec3 ray,vec2 p,vec3 red,float t){
    float dist=length(w-Unclip[2].xyz/Unclip[2].w);
    float r=length(p);
    float ring=mod(max(t-2.6,0.)*15.,34.);
    float pulse=exp(-abs(r-ring)*1.18)*smoothstep(1.,6.,ring);
    float ripple=sin((r-ring)*6.)*pulse;
    vec2 flow=vec2(.11,.42)*t;
    float chop=noise(p*vec2(.72,4.1)+flow);
    float wake=noise(p*vec2(1.35,9.4)-flow*1.7);
    float fine=noise(p*vec2(3.,24.)+flow*3.1);
    vec2 slope=vec2(chop+fine*.25-.625,wake+chop*.52+fine*.22-.87);
    slope+=ripple*p/max(r,1.)*.38;
    vec3 steps=wakeAt(p,Step0)+wakeAt(p,Step1)+wakeAt(p,Step2)+wakeAt(p,Step3);
    slope+=steps.xy*.95;
    // The same clock and basis as the incisions at water level.
    float reflected=0.,rimHeat=0.,splitFloor=0.;
    if(Beat.x>=100.&&Beat.z<0.&&Style.y<.5&&r<28.){
        vec4 scars[5]=vec4[5](Scar0,Scar1,Scar2,Scar3,Scar4);
        for(int j=0;j<5;j++){
            if(Style.x<.5&&j>1)break;
            float age=scars[j].w;
            float life=age/30.;
            if(life<=0.||life>=1.)continue;
            vec2 axis=scars[j].xy,side=vec2(-axis.y,axis.x);
            float lateral=dot(p,side)-scars[j].z;
            float a=axis.x*16.+axis.y;
            if(abs(lateral)>3.95)continue;
            float f=1.-smoothstep(23.4,24.,abs(dot(p,axis)));
            float along=dot(p,axis);
            float chips=noise(vec2(along*2.,a));
            float cut=abs(lateral+.21*(chips-.5))-(.19+.34*chips)*(1.-life);
            float hold=f*(1.-smoothstep(.38,1.,life));
            splitFloor=max(splitFloor,hold*(1.-smoothstep(-.075,.075,cut)));
            rimHeat=max(rimHeat,hold*(.74+.26*chips)*exp(-abs(cut)*9.));
            life=min(1.,age/14.);
            float edge=abs(lateral)-life*(2.-life)*2.53;
            float wakePower=f*(1.-smoothstep(.09,1.,life))*exp(-abs(edge)*3.8);
            slope+=side*sign(lateral)*wakePower*.81;
            reflected+=wakePower*(.45+.55*chop);
        }
    }
    float facing=clamp(-ray.y,0.,1.);
    float fresnel=pow(1.-facing,3.);
    vec2 delta=slope*vec2(.009,.023)*(.45+.65*fresnel);
    vec2 uv=clamp(at+delta,.002,.998);
    // The mirrored mesh is valid only at cast height. Lower terraces
    // use local depth reflections rather than a floating copy of the shrine.
    vec4 reflection=texture(Mirror,uv)*step(.75,Style.x)*(1.-smoothstep(.12,.65,abs(w.y-Center.y)));
    float lobe=pow(max(0.,dot(normalize(ray.xz+vec2(.0001)),normalize(Sun.xz))),18.);
    float sheen=smoothstep(.42,.89,.32*chop+.54*wake+.14*fine);
    vec3 sky=vec3(.057,.012,.038)+red*(.026+.112*fresnel+.084*chop);
    sky+=red*lobe*sheen*(.38+.55*fresnel);
    float blaze=smoothstep(4.95,5.24,t)*exp(-max(0.,t-5.24)*.75);
    sky+=vec3(1.,.115,.035)*(.045+.31*blaze)*fresnel*(.44+chop+sheen);
    // Skip screen tracing where the existing planar mirror dominates and
    // at grazing distance. Fade to the ripple lobe before the distance cutoff.
    float trace=step(.25,Style.x)*(1.-smoothstep(15.,29.,dist))*(1.-smoothstep(.62,.99,reflection.a));
    vec3 bounce=sky;
    if(trace>.01)bounce=mix(sky,surface(w,ray,slope,sky),trace);
    vec3 water=mix(bounce,reflection.rgb*vec3(.87,.57,.61),reflection.a*.92);
    water=mix(vec3(.037,.006,.024),water,.60+.34*fresnel);
    water+=red*(.04*sheen+(.14+.26*sheen)*pulse)+vec3(.11,.025,.04)*pow(sheen,4.);
    water+=red*.025*sin(r*2.3-4.*t+chop);
    water+=vec3(1.,.28,.24)*steps.z*(.09+.41*sheen);
    water+=vec3(.78,.031,.062)*reflected*(.34+sheen)+vec3(.97,.63,.48)*pow(min(1.,reflected),4.)*.17;
    water=mix(water,vec3(.006,.001,.005),splitFloor);
    water+=vec3(1.6,.089,.027)*rimHeat+vec3(.8,.55,.37)*pow(rimHeat,4.);
    return water;
}
// A gravity-driven bead. Trace in stretched local space, thin the upper
// meniscus, and compress it into its own reflection on contact.
vec3 bead(vec3 col, vec3 ray, vec3 axis, float age, float mirror){
    float k=sat((age-29.)/15.);
    float squash=smoothstep(43.65,45.,age);
    float form=smoothstep(29.,32.,age)*(1.-smoothstep(44.2,45.25,age));
    float h=.079*(1.-squash)+1.96*(1.-k*k);
    vec3 center=Center.xyz+axis*1.2+vec3(0.,h*mirror,0.);
    vec3 stretch=vec3(1.,mix(.94-.28*k,3.6,squash),1.);
    vec3 dir=normalize(ray*stretch);
    vec3 p=center*stretch;
    float along=dot(p,dir);
    if(along<0.)return col;
    float radius=.083*(1.+.97*squash);
    vec3 off=dir*along-p;
    float up=off.y*mirror/radius;
    float neck=smoothstep(.0,1.55,up);
    off.xz*=1.+neck*.87*k;
    off.y*=1.-.37*k*neck;
    float d=length(off)/radius;
    if(d>2.4)return col;
    float gain=form*(mirror<0.?.34:1.);
    col+=vec3(.28,.04,.071)*exp(-4.*abs(d-1.))*gain;
    if(d>=1.01)return col;
    vec3 n=normalize((off-dir*radius*sqrt(max(0.,1.-d*d)))*stretch);
    vec3 side=cross(axis,vec3(0.,1.,0.));
    float glint=pow(sat(dot(n,normalize(-ray+side*.45+vec3(0.,.61*mirror,0.)))),80.);
    float lip=pow(sat(dot(n,normalize(-ray*.24-side*.24-vec3(0.,mirror,0.)))),8.);
    float rim=pow(1.-sat(dot(n,-ray)),2.8);
    vec3 refl=reflect(ray,n);
    float stripe=exp(-abs(refl.y*mirror+.48)*14.)*smoothstep(-.65,.58,dot(refl,side));
    vec3 glass=vec3(.022,.019,.047)+vec3(.39,.013,.051)*(.29+.32*stripe);
    glass+=vec3(.68,.76,.93)*(.21*smoothstep(.28,.97,refl.y*mirror)+.71*rim);
    glass+=vec3(1.,.88,.85)*(1.8*glint+.9*lip+.09*stripe);
    return mix(col,glass,gain*(1.-smoothstep(.97,1.01,d)));
}
// Two pairs behind the hands. Mirror the contour only, not the moving light inside it.
vec3 ward(vec2 screen,float age,float row){
    float beat=smoothstep(14.8+row*2.1,19.1+row*1.95,age);
    if(beat<=0.)return vec3(0.);
    vec2 p=vec2(abs(screen.x),screen.y);
    float surge=smoothstep(19.,26.,age);
    p-=vec2(.392+.018*row+.032*surge,.155-row*.296+.018*surge);
    vec2 dir=vec2(.889,.458);
    vec2 q=vec2(dot(p,dir),dot(p,vec2(-dir.y,dir.x)))/(.286+.024*surge-.015*row);
    if(abs(q.x)>1.84||abs(q.y)>1.52)return vec3(0.);
    // The upper lid hooks up at the temple. The tear duct curls down.
    float x=clamp(q.x,-1.,1.);
    float end=x*x*x*x*x;
    float center=.126*end+.054*(1.-x*x)-.038*row;
    float gust=noise(vec2(screen.x*23.+row*4.,q.y*3.8-age*.56));
    float tongues=noise(vec2(screen.x*61.+gust*2.,q.y*4.6-age*.84+row*9.));
    float burn=smoothstep(.32,.94,.45*gust+.68*tongues);
    float y=q.y-center-(.036+.12*max(q.x,0.))*(gust-.46);
    float openEye=.055+.945*beat;
    float wide=max(0.,1.-x*x);
    float lid=wide*(.235+.011*row)*openEye;
    float heat=beat*(.6+.4*wide)*burn;
    float outline=max(abs(y)-lid-.077*heat*smoothstep(.02,.34,y),abs(q.x)-1.);
    float plume=(1.-smoothstep(.01,.045,max(y-lid-.49*heat,abs(q.x)-1.)))*smoothstep(.04,.39,y);
    float glow=exp(-3.6*abs(outline)-1.21*x*x);
    float rim=1.-smoothstep(.008,.042,abs(outline));
    float ink=1.-smoothstep(-.015,.012,outline);
    float flame=noise(vec2(q.x*7.+screen.x*4.,y*14.-age*.43));
    float core=length(vec2(x*1.26,y*5.8/openEye))+.13*(flame-.5);
    vec3 c=vec3(.74,.005,.021)*glow+vec3(1.32,.069,.089)*rim;
    c+=ink*(vec3(.38,.008,.031)+vec3(.73,.08,.14)*flame);
    c+=ink*vec3(1.,.66,.67)*(1.-smoothstep(.46,1.06,core));
    c+=ink*vec3(.45,.29,.3)*exp(-core*core*3.1);
    c+=vec3(1.35,.07,.012)*plume*heat;
    c+=vec3(.9,.28,.063)*heat*ink;
    return c*beat*(1.-smoothstep(1.14,1.52,max(abs(q.x),abs(q.y))));
}
vec3 opening(vec3 col,vec3 w,vec3 ray,float age,vec3 axis,float upward){
    vec2 screen=(at-.5)*vec2(float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y),1.);
    float d=length(screen);
    vec3 rel=w-Center.xyz;
    float front=dot(rel,axis);
    vec3 voidCol=vec3(.002,.001,.006)+vec3(.026,.002,.006)*exp(-d*6.);
    if(age<29.){
        float body=1.-smoothstep(.7,1.15,length(rel.xz));
        float reveal=smoothstep(12.,20.,age);
        float palms=smoothstep(.13,.63,front)*(1.-smoothstep(.85,1.1,front))
                    *smoothstep(.24,.35,front)*body;
        float key=mix(palms,body,reveal)*smoothstep(.04,.24,rel.y);
        vec3 lit=col*vec3(1.2,.82,.84)*(.55+.45*palms);
        lit+=vec3(.16,.007,.018)*palms*smoothstep(4.,11.,age);
        vec3 image=mix(voidCol,lit,key*smoothstep(4.,8.,age));
        image=mix(col,image,smoothstep(.0,3.6,age));
        float eyes=smoothstep(4.,8.,age)*(1.-smoothstep(12.,19.,age));
        if(eyes>0.){
            vec3 head=Center.xyz+axis*.26+vec3(0.,1.663-.044*smoothstep(6.,14.,age),0.);
            vec3 across=vec3(-axis.z,0.,axis.x);
            for(int i=0;i<2;i++){
                vec3 point=head+across*(i==0?-.122:.122);
                vec3 gap=ray*dot(point,ray)-point;
                float rad=length(gap);
                float streak=exp(-abs(gap.y)*201.-rad*18.);
                float gain=eyes*(.92+.08*sin(age*1.6+float(i)));
                image+=gain*(vec3(1.,.021,.01)*(1.8*exp(-rad*25.)+.72*streak)
                       +vec3(1.8,1.31,.9)*exp(-rad*rad*2600.));
            }
        }
        if(age>14.8){
            vec2 frame=screen*max(1.,1.36*float(textureSize(Scene,0).y)/float(textureSize(Scene,0).x));
            float aura=smoothstep(14.8,21.,age);
            float mist=cloud(screen*vec2(5.6,3.7)+vec2(.12,-.17)*age);
            float back=(1.-key)*aura;
            image+=back*vec3(.51,.008,.032)*smoothstep(.18,.86,mist)*exp(-d*d*4.);
            image+=(ward(frame,age,0.)+ward(frame,age,1.))*back;
            image+=key*vec3(.22,.006,.017)*aura*smoothstep(.04,.43,abs(screen.x)+.28*mist);
        }
        // One expanding pressure front wipes the portrait into black.
        if(age>=24.){
            float k=sat((age-24.)/4.9);
            float delta=d-1.27*k*k;
            float edge=exp(-abs(delta)*62.);
            float hot=Beat.w>1.5?1.:.29;
            image+=vec3(1.,.18,.16)*edge*(.43+.94*hot);
            image+=vec3(.52,.012,.026)*exp(-abs(delta)*14.);
            image=mix(voidCol,image,smoothstep(-.11,-.008,delta)*(1.-smoothstep(28.,29.,age)));
        }
        return image;
    }
    float clear=smoothstep(48.,55.,age);
    float ground=(smoothstep(-50.,-46.,rel.y)*(1.-smoothstep(6.,12.,rel.y)))*smoothstep(43.85,47.,age)*smoothstep(.72,.95,upward);
    vec3 stage=mix(voidCol,col,max(clear,ground));
    if(age<45.3){
        float tPlane=-Center.y/max(.0001,-ray.y);
        if(ray.y<0.&&tPlane>0.){
            vec3 hit=ray*tPlane-Center.xyz-axis*1.2;
            float r=length(hit.xz);
            stage+=vec3(.14,.018,.047)*exp(-r*3.)*smoothstep(35.,43.,age);
            stage=bead(stage,ray,axis,age,-1.);
        }
        stage=bead(stage,ray,axis,age,1.);
    }
    return stage;
}
// Sweep a curved blade through the sky once, then let the trailing edge
// burn away before the next strike changes direction. x = core, y = wake.
vec2 skyCut(vec3 ray,vec3 side,float tick,float grain){
    // Let the lower barrage carry the fast beat. Wind above it takes two beats.
    tick*=.5;
    float cycle=floor(tick/47.);
    float slot=tick-cycle*47.;
    float start=slot<13.?0.:(slot<32.?13.:32.);
    float seed=cycle*3.+(start==0.?0.:(start==13.?1.:2.));
    float angle=seed*2.39996+.34;
    vec3 along=vec3(-side.z,0.,side.x);
    vec3 lateral=side*cos(angle)+along*sin(angle);
    // Project the sightline onto a shared dome over the shrine. The crest
    // travels from its crown towards the horizon, with the wake inside it.
    float dome=max(96.,Center.w+48.);
    vec3 domeCenter=Front.xyz-Unclip[2].xyz/Unclip[2].w;
    float alongRay=dot(domeCenter,ray);
    vec3 offset=ray*alongRay-domeCenter;
    vec3 cap=(offset+ray*sqrt(max(0.,dome*dome-dot(offset,offset))))/dome;
    float spread=length(cap-vec3(0.,1.,0.))*(1.+.18*dot(cap,lateral));
    float u=(slot-start)/(start==13.?9.6:13.8);
    if(u>=1.)return vec2(0.);
    float progress=u*(1.37-.37*u);
    float front=2.24*progress;
    float d=front-spread+.012*(grain-.5);
    float taper=.5+.5*dot(cap,vec3(-lateral.z,0.,lateral.x));
    float width=(.04+.17*taper)*(start==13.?.69:1.);
    // Broken, feathered streamers travel together, leaving gaps of clear sky.
    float gust=smoothstep(.26,.68,grain*.61+.48*taper);
    d+=.07*(grain-.5);
    float body=smoothstep(-.009,.004,d)*(1.-smoothstep(.74*width,width,d));
    float trail=exp(-abs(d-width*1.22)*94.)*.45+exp(-abs(d-width*1.57)*51.)*.17;
    float edge=exp(-abs(d)*62.)+.28*exp(-abs(d)*11.);
    return vec2(body*(.39+.32*grain)+trail*.63,edge*.69)*gust*smoothstep(0.,.09,u)*(1.-smoothstep(.78,1.,u));
}
float surge(float t){
    float strike=max(0.,t-5.);
    return smoothstep(4.91,5.12,t)*(.68*exp(-strike*.55)+.32*exp(-abs(strike-1.48)*4.));
}
vec3 furnaceSky(vec3 ray,float t,vec3 red,float surgeLight){
    float horizon=exp(-abs(ray.y-.045)*5.6);
    vec2 p=ray.xz/(.48+abs(ray.y));
    float twist=.065*t+.51*dot(p,p);
    p=mat2(cos(twist),-sin(twist),sin(twist),cos(twist))*p;
    float veil=cloud(p*vec2(1.5,3.3)+vec2(.11*t,-.14*t));
    float grain=cloud(p*vec2(3.2,6.)+veil*1.8+vec2(.3*t,-.19*t));
    vec3 axis=normalize(Sun.xyz+vec3(0.,.31,0.));
    vec3 side=normalize(cross(axis,vec3(0.,1.,0.)));
    float time=t-5.;
    float wave=.5+.5*sin(time*1.52+.58*sin(time*.93));
    vec2 blade=skyCut(ray,side,max(0.,Beat.x-100.),grain);
    float cut=blade.x;
    // A moving scalloped cloud bank occludes the hot face of the cut.
    // Its leading lip catches a thin line of light before passing into shadow.
    float phase=.39*time+.31*sin(.56*time);
    vec3 sweep=normalize(vec3(.66*cos(phase),1.,.66*sin(phase)));
    float edge=dot(ray,sweep)-(.37+.15*sin(.57*time))+.028*(grain-.5);
    float taper=smoothstep(-.08,.72,dot(ray,vec3(-sin(phase),0.,cos(phase))));
    float sharp=exp(-abs(edge)*75.)*taper;
    float ink=smoothstep(.0,.009,edge)*(1.-smoothstep(.016,.13,edge))*taper;
    float high=dot(ray,normalize(vec3(.0,1.,.0)+side*.46));
    float ribbon=abs(high-.48-.09*sin(.89*time)-.038*veil);
    cut+=exp(-ribbon*74.)*(.09+.41*surgeLight)*smoothstep(.34,.71,grain);
    float banks=smoothstep(.28,.83,.46*grain+.72*veil);
    float glow=.35+.28*wave+.78*surgeLight;
    vec3 sky=vec3(.022,.002,.009)+red*(.12+.29*horizon+.29*banks)*glow;
    sky+=vec3(1.,.075,.024)*horizon*(.06+.33*surgeLight)*(.6+grain);
    sky+=vec3(1.,.185,.078)*cut*(.68+.36*grain)*(.62+glow);
    sky*=1.-.72*smoothstep(.62,.82,grain*.7+veil*.36);
    sky*=1.-.89*ink;
    sky+=vec3(1.32,.57,.25)*blade.y;
    sky+=vec3(1.,.42,.19)*sharp*(.61+.55*surgeLight);
    return sky;
}
void main(){
    float t=Beat.x*.05;
    float depth=texture(Depth,at).r;
    vec4 h=Unclip*vec4(at*2.-1.,depth*2.-1.,1.);
    vec3 w=h.xyz/max(.00001,h.w);
    // The inverse clip Z column is the perspective eye (including view bob).
    // Subtracting it gives the near-to-far direction, even with reverse Z.
    vec3 cameraOffset=Unclip[2].xyz/Unclip[2].w;
    vec3 ray=normalize(w-cameraOffset);
    vec3 rel=w-Center.xyz;
    vec3 obj=w-Base.xyz;
    vec4 original=texture(Scene,at);
    vec3 col=original.rgb;
    float coverage=step(.001,original.a)*(1.-step(.999,original.a));
    float r=length(rel.xz),radius=Center.w;
    float inside=1.-smoothstep(radius*.84,radius+5.,r);
    float power=Base.w;
    float night=power*Sun.w;
    vec3 red=mix(vec3(1.,.012,.055),vec3(1.,.26,.014),Style.y);
    red=mix(red,vec3(.78,.39,.48),Style.z*.42);
    vec3 dx=dFdx(w),dy=dFdy(w);
    float upward=abs(normalize(cross(dx,dy)+vec3(.000001)).y);
    float fire=smoothstep(4.83,5.22,t)*(1.-smoothstep(0.,35.,Beat.z));
    float shock=surge(t)*fire;
    if(depth>=.99999){
        vec3 sky=vec3(.006,.002,.009);
        if(fire>0.)sky=mix(sky,furnaceSky(ray,t,red,shock),fire);
        col=mix(col,sky,night*(1.-coverage));
    }else{
        float lum=dot(col,vec3(.299,.587,.114));
        col=mix(col,col*vec3(.75,.38,.52)+vec3(.06,.035,.068)*lum,night*.82);
        // Stronger light on upward planes and distant silhouettes, keeping mobs legible.
        float distanceMask=smoothstep(8.,52.,length(w-cameraOffset));
        col+=night*fire*red*(.04+.22*shock)*(.19+lum)*(.52*upward+distanceMask);
        float dist=length(obj-vec3(0.,14.,0.));
        float mask=1.-smoothstep(18.,32.,dist);
        col+=red*inside*power*(.12*lum+.023);
        col+=red*mask*(.05+.19*Beat.y)*power*(lum+.05);
        float throat=exp(-length(obj-(normalize(Center.xyz-Base.xyz)*10.+vec3(0.,15.,0.)))*.17);
        col+=red*throat*(.22+Beat.y)*power;
        // Keep walls, creatures and props intact. The optical surface does not change blocks.
        float terrace=smoothstep(-50.,-46.,rel.y)*(1.-smoothstep(6.,12.,rel.y));
        float ground=(1.-coverage)*terrace*inside*smoothstep(.72,.95,upward)*smoothstep(.001,.035,-ray.y);
        if(rel.y<-.3)ground*=.82;
        if(ground>.001){
            float clock=Beat.x;
            float pool=ground*power;
            if(clock<80.){
                vec2 center=normalize(Center.xz-Base.xz)*1.2;
                vec2 delta=rel.xz-center;
                float radial=length(delta);
                float elapsed=max(0.,clock-44.);
                float wave=elapsed*(.21+.093*elapsed+.0026*elapsed*elapsed);
                float jitter=noise(delta*3.)-.5;
                float crest=abs(radial-wave+.038*jitter);
                float width=.017+.064*wave;
                float fade=smoothstep(44.,44.55,clock)*(1.-smoothstep(54.,68.,clock));
                float echo=abs(radial-.64*wave+.011*jitter);
                float trailing=exp(-abs(radial-.34*wave)/(.33*width));
                float ripples=exp(-crest/width)+.64*exp(-echo/(width*.57))+.28*trailing;
                col=mix(col,vec3(.007,.002,.012),ground*smoothstep(0.,10.,clock));
                pool*=smoothstep(44.,45.,clock)*(1.-smoothstep(wave-width,wave+width,radial));
                col+=vec3(1.,.53,.54)*ripples*fade*ground*(1.+pool);
                col+=vec3(.54,.025,.044)*exp(-abs(radial-wave)*5.)*fade*ground;
            }
            if(Beat.z>=0.){
                // A receding shoreline sweeps out from the shrine, revealing real terrain.
                float front=smoothstep(3.,52.,Beat.z)*(radius+47.);
                float bank=length(obj.xz)+2.7*(noise(rel.xz*.23+Beat.z*.018)-.5)-front;
                float crest=exp(-abs(bank)*.64)*smoothstep(0.,8.,Beat.z);
                pool=ground*smoothstep(-3.,4.,bank)*(1.-smoothstep(44.,54.,Beat.z));
                col+=vec3(.61,.13,.14)*crest*power*ground;
            }
            if(pool>.001)col=mix(col,lake(w,ray,rel.xz,red,t),pool);
            if(Front.w>15.){
                vec2 delta=w.xz-Front.xz;
                float spray=noise(delta/max(1.,length(delta))*5.3+Front.w*.015);
                float wave=length(delta)-sqrt(Front.w*Front.w-225.)*(.83+.17*spray);
                float rim=exp(-abs(wave)*1.9)+.32*exp(-abs(wave+1.7+spray)*2.6);
                float fade=(1.-smoothstep(40.,69.,Front.w))*smoothstep(15.,18.,Front.w);
                col+=(vec3(1.,.58,.41)*rim+red*.39*exp(-abs(wave)*.55))*ground*fade*smoothstep(.3,.76,spray);
            }
        }
    }
    // A smoke front behind the caster blooms outwards, then retreats to the roof.
    if(t<4.95&&Sun.w>0.){
        vec3 target=Center.xyz-cameraOffset+vec3(0.,1.05,0.);
        vec3 direction=normalize(Base.xyz-Center.xyz);
        float denom=dot(ray,direction);
        float travel=(dot(target,direction)+.86)/max(denom,.001);
        if(denom>.01&&travel>0.&&travel<length(w-cameraOffset)){
            vec3 relSmoke=travel*ray-target;
            vec2 uv=vec2(dot(relSmoke,vec3(-direction.z,0.,direction.x)),relSmoke.y);
            vec2 wind=vec2(.18,-.83)*t;
            float swirl=cloud(uv*.79+wind);
            float plumes=cloud(uv*1.47+vec2(swirl*2.8,swirl*1.75)+wind*1.28);
            float edge=length(uv*vec2(.72,.87))+(plumes-.5)*1.82;
            float extent=.18+4.65*smoothstep(0.,1.18,t)+10.*smoothstep(1.6,3.5,t);
            float smoke=(1.-smoothstep(extent-.86,extent+.18,edge))*Sun.w;
            smoke*=smoothstep(.03,.64,t)*(1.-smoothstep(2.06,3.51,t));
            vec3 dark=vec3(.004,.002,.009)+vec3(.065,.013,.031)*pow(plumes,3.);
            dark+=red*.13*exp(-abs(edge-extent+.32)*4.)*swirl;
            col=mix(col,dark,smoke);
        }
    }
    // Project the tangent of a sphere rooted at the jaws. Once it passes
    // the camera there is no back-facing ring to shrink into the frame.
    if(Front.w>0. && night>.01){
        float along=dot(Front.xyz-cameraOffset,ray);
        float range=length(Front.xyz-cameraOffset);
        vec3 gap=cameraOffset+ray*along-Front.xyz;
        float r=length(gap);
        float edge=r-Front.w;
        float fade=smoothstep(0.,3.,Front.w)*(1.-smoothstep(.66,.94,Front.w/max(.1,range)));
        fade*=1.-smoothstep(37.,59.,Front.w);
        float depth=along-sqrt(max(0.,Front.w*Front.w-r*r));
        if(along>0. && fade>0. && abs(edge)<11. && depth<length(w-cameraOffset)+.2){
            vec3 unit=gap/max(.01,r);
            vec2 drift=vec2(unit.x+unit.z*.63,unit.y-unit.z*.4);
            // Wide transparent gusts with narrow, intermittent pressure filaments.
            // Keep the noise tied to launch direction so it cannot swim backwards.
            float gust=cloud(drift*4.1+1.9);
            float torn=edge+(.73-gust)*min(6.,Front.w*.21);
            float veil=noise(drift*13.+torn*.092);
            float arc=smoothstep(.33,.68,gust+.17*(veil-.5));
            float strand=exp(-abs(torn)*2.4)*smoothstep(.44,.78,veil)
                        +.42*exp(-abs(torn+1.1+1.6*veil)*3.);
            float mist=smoothstep(-10.,-2.,torn)*(1.-smoothstep(-1.,1.6,torn));
            float air=night*fade*arc;
            col+=air*(vec3(1.,.31,.19)*exp(-abs(torn)*.53)*.32+vec3(1.,.77,.59)*strand);
            col=mix(col,vec3(.77,.31,.21),air*mist*(.18+.54*veil));
        }
    }
    // Low, rolling black banks at the far shore instead of a bright, empty horizon.
    if(night>.01){
        float horizon=1.-smoothstep(.015,.3,abs(ray.y));
        float mist=horizon*smoothstep(25.,87.,length(w-cameraOffset))*night;
        if(mist>.001){
            vec2 p=vec2(ray.x*3.+ray.z*2.,ray.y*6.);
            float f=cloud(p+vec2(.081*t,-.18*t));
            float fog=cloud(p*2.2+vec2(f*2.6,-.3*t));
            vec3 haze=vec3(.019,.002,.014)+red*(pow(fog,4.)*.21+fire*(.12+.39*shock)*fog);
            col=mix(col,haze,mist*(.25+.67*f));
        }
    }
    if(Beat.w>.5&&Beat.x<55.&&Beat.z<0.)
        col=opening(col,w,ray,Beat.x,normalize(Center.xyz-Base.xyz),upward);
    if(Style.w>.5){
        float vignette=smoothstep(.18,.73,length(at-.5));
        col*=1.-power*vignette*.48;
    }
    fragColor=vec4(col,1.);
}
