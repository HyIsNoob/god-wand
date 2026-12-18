#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Unclip;
uniform vec4 Origin;
uniform vec4 Step0, Step1, Step2, Step3, Step4, Step5, Step6, Step7, Step8, Step9, Step10, Step11;
uniform vec4 Axis;
uniform vec4 Time;
uniform float TransitClock;
in vec2 at;
out vec4 fragColor;

const vec3 ice=vec3(.43,.76,1.);
const vec3 silver=vec3(.89,.956,1.);
const vec3 deep=vec3(.11,.35,.56);
float hash(vec2 v){
    vec3 p=fract(v.xyx*vec3(.1031,.103,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.x+p.y)*p.z);
}
float noise(vec2 p){
    vec2 i=floor(p),a=fract(p);
    a=a*a*(3.-2.*a);
    return mix(mix(hash(i),hash(i+vec2(1,0)),a.x),mix(hash(i+vec2(0,1)),hash(i+1.),a.x),a.y);
}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}
float gas(vec2 p){
    float n=0.,w=.55;
    for(int i=0;i<5;i++){
        n+=noise(p)*w;
        p=mat2(1.62,-1.25,1.25,1.62)*p+12.;
        w*=.51;
        if(i==2&&Time.y>.5)break;
    }
    return n;
}
float stars(vec2 p,float speed){
    vec2 i=floor(p);
    float f=hash(i);
    vec2 d=fract(p)-(.17+.66*vec2(hash(i+8.),hash(i-15.)));
    float a=.028+.047*f;
    float v=exp(-dot(d,d)/(a*a));
    if(f>.979){
        vec2 r=abs(d);
        v+=.94*exp(-min(r.x,r.y)*66.-max(r.x,r.y)*6.);
    }
    return smoothstep(.68,1.,f)*v*(.74+.25*sin(22.*f+Time.x*speed));
}
// Parallel moving ribbons on coaxial shells. Looking across them during the orbit
// shows lateral motion, while looking down their axis gives the vanishing point.
vec3 rush(vec3 ray,vec3 origin,vec3 axis,float radius,float age,float count){
    vec3 side=vec3(-axis.z,0.,axis.x);
    vec2 ro=vec2(dot(-origin,side),-origin.y+.27);
    vec2 rd=vec2(dot(ray,side),ray.y);
    float aa=max(dot(rd,rd),.00001),b=dot(ro,rd);
    float hit=(sqrt(max(0.,b*b+aa*(radius*radius-dot(ro,ro))))-b)/aa;
    vec2 point=ro+rd*hit;
    float k=atan(point.y,point.x)*.159154943+.5;
    float strand=k*count;
    float line=floor(strand);
    float r=hash(vec2(line,radius));
    float z=dot(ray*hit-origin,axis);
    float speed=3.6+5.3*r;
    float flight=max(0.,age-81.);
    // Accelerate the texture, never the physical front that gates visibility.
    float advance=flight*flight*(.09+.003*flight);
    float push=age*speed+advance+3.8*sin(age*.61+line)+1.9*sin(age*.92+r*17.);
    float phase=fract((z-push)/(31.+53.*r)+r*116.);
    float along=smoothstep(.03,.52,phase)*(1.-smoothstep(.76,.785,phase));
    float tip=exp(-abs(phase-.753)*63.);
    float fiber=noise(vec2(line*41.,(z-push)*.17));
    float dist=abs(fract(strand)-(.25+.5*r+.022*(fiber-.5)));
    float width=(.018+.10*r*r)*clamp(11./max(hit,.01),.36,1.6)*(.68+.65*fiber);
    float fall=clamp(fwidth(strand)*.45,.009,.2);
    float core=1.-smoothstep(max(.0,width-fall),width+fall,dist);
    float glow=exp(-dist/(width+.052)*1.39);
    float hot=hash(vec2(radius+1.,line));
    float color=smoothstep(48.,80.,age);
    vec3 tint=mix(vec3(.044,.36,1.),vec3(.56,.07,1.),min(1.,hot*.67+.52*color));
    tint=mix(tint,vec3(1.,.049,.32),smoothstep(.62,.94,hot)*color);
    float tail=1.-smoothstep(66.,205.,hit);
    // The leading wave leaves a single point on the axis before passing the lens.
    float distanceAlong=length(vec2(radius,z+3.6));
    float travel=max(0.,age-43.-4.*hot);
    float front=travel*(.69+.083*travel);
    float gate=1.-smoothstep(front-1.,front+.42,distanceAlong);
    return ((tint+.57*pow(r,5.))*core*1.86+tint*glow*1.19)*(along+1.53*tip)*tail*gate
        *(.82+.66*smoothstep(.37,.88,fiber));
}
// Advected pigment filaments on the viewing sphere. Project on the same fixed
// world axis as the rays so a side-on camera sees the bristles race past.
vec3 pigment(vec3 ray,vec3 axis,float age){
    vec3 side=vec3(-axis.z,0.,axis.x);
    vec2 transverse=vec2(dot(ray,side),ray.y);
    float a=atan(transverse.y,transverse.x);
    float z=asin(clamp(dot(axis,ray),-1.,1.));
    float time=(age-39.)*.05;
    vec2 p=vec2(z*2.46-time*3.28,a*3.18);
    float wash=gas(p+vec2(.46*sin(a*3.+time),.21*time));
    float tooth=gas(p*vec2(2.8,4.1)+vec2(1.65*wash,3.*wash));
    float bristle=noise(vec2(p.x*5.,p.y*76.+wash*7.));
    float flecks=noise(p*36.+tooth*5.);
    float ink=.72*wash+.28*tooth+.095*(bristle-.5)+.095*(flecks-.5);
    float spread=(age-37.)*.088+.43*wash;
    float growth=1.-smoothstep(spread-.37,spread+.11,z+1.57);
    float dust=smoothstep(.49,.83,ink);
    float snow=smoothstep(.615,.715,ink);
    float ragged=smoothstep(.73,.91,flecks)*smoothstep(.51,.63,wash);
    vec3 dye=mix(vec3(.025,.17,.67),vec3(.88,.035,.43),.5+.5*sin(a*2.7+wash));
    float shaft=pow(max(.0,sin(a*7.+.6*wash)),6.)*smoothstep(.29,.65,tooth);
    float breaks=smoothstep(.012,.24,length(transverse));
    return growth*breaks*(dye*(dust*.86+.24*shaft)+silver*(1.67*snow+.74*ragged+.26*shaft));
}
vec3 gaze(vec3 rel,float age){
    vec2 right=vec2(-Axis.y,Axis.x);
    vec2 face=rot(Time.w)*vec2(dot(rel.xz,Axis.xy),rel.y);
    float depth=face.x;
    vec2 eye=vec2(abs(dot(rel.xz,right))-.12,face.y-.01);
    eye.x+=.12*eye.y;
    float r=length(eye);
    float rise=smoothstep(4.,13.,age)*(1.-smoothstep(18.,33.,age));
    float core=exp(-r*r*3200.);
    float flare=exp(-abs(eye.y)*239.-abs(eye.x)*20.);
    vec3 color=vec3(.045,.58,1.)*(1.24*exp(-r*22.)+.75*flare)+silver*core*2.1;
    return color*rise*smoothstep(.145,.205,depth)*(1.-smoothstep(.33,.41,depth));
}
vec3 portrait(vec3 rel,vec3 ray,vec2 p,vec3 scene,float age){
    vec3 axis=vec3(Axis.x,0.,Axis.y);
    float front=dot(rel,axis);
    float side=dot(rel,vec3(-Axis.y,0.,Axis.x));
    // Axis.z carries the current eye height, also while crouching. Reject the
    // ground around the feet instead of exposing a round piece of the world.
    float above=rel.y+Axis.z;
    float body=(1.-smoothstep(.77,.95,length(rel.xz)))*smoothstep(.014,.068,above)*(1.-smoothstep(.43,.57,rel.y));
    body*=mix(1.-smoothstep(.38,.51,length(rel.xz)),1.,smoothstep(.28,.68,above));
    float arm=smoothstep(.272,.36,front)*(1.-smoothstep(.32,.49,abs(side)));
    float unfold=smoothstep(16.,35.,age);
    float hand=smoothstep(4.,11.,age);
    float visible=mix(arm*hand,1.,unfold);
    vec3 actor=scene*mix(vec3(.85,1.04,1.32),vec3(1.4,1.36,1.41),unfold)+ice*.047;
    actor+=ice*(.12+.16*exp(-abs(rel.y+.15)*12.))*arm*(1.-unfold);
    float rim=exp(-abs(front-.32)*32.)*.06;
    actor=(actor+ice*rim)*visible+gaze(rel,age);
    // Project the expanding stain from behind the player, independent of the orbit.
    vec3 seed=Origin.xyz-axis*2.9-vec3(0.,.26,0.);
    vec3 vein=ray*max(.0,dot(ray,seed))-seed;
    vec2 uv=vec2(dot(vein,vec3(-axis.z,0.,axis.x)),vein.y);
    float grain=gas(uv*1.46+age*vec2(-.025,.008));
    float fibers=gas(uv*vec2(1.8,14.)+grain*3.-age*.017);
    float r=length(vein);
    float wound=smoothstep(25.,55.,age);
    float edge=r-(.06+11.*wound*wound)+.69*(grain-.52)+.32*(fibers-.54);
    float early=smoothstep(24.,33.,age);
    float breach=early*(1.-smoothstep(-.06,.08,edge));
    float lip=exp(-abs(edge)*6.)*early;
    vec3 fog=mix(vec3(.016,.035,.115),vec3(.52,.82,1.),grain*grain);
    vec3 backdrop=fog*unfold*(1.-breach);
    backdrop+=ice*lip*(.5+1.63*fibers)+vec3(.037,.119,.41)*exp(-abs(edge)*1.64)*early;
    float power=smoothstep(41.,59.,age);
    float sprint=smoothstep(81.,107.,age);
    // Bend the original world-space strands near the rim, retaining their phase and dye.
    vec3 lateral=vec3(-axis.z,0.,axis.x);
    vec2 plane=vec2(dot(ray,lateral),ray.y);
    vec2 bent=rot(.19*sprint*sprint/(1.+6.*length(p)))*plane;
    vec3 stream=normalize(axis*(dot(ray,axis)+sprint*.43)+lateral*bent.x+vec3(0.,bent.y,0.));
    vec3 travel=rush(stream,Origin.xyz,axis,7.1,age,89.)+rush(stream,Origin.xyz,axis,10.2,age,76.);
    if(Time.y<.5)travel+=rush(stream,Origin.xyz,axis,15.1,age,114.)*.76;
    float burst=exp(-abs(age-53.)*.52)+.68*exp(-abs(age-61.)*.68)
        +.84*exp(-abs(age-74.)*.58)+exp(-abs(age-85.)*.49);
    float throb=.99+.13*sin(age*1.25)+.09*sin(age*2.7)+burst*.64;
    float flash=exp(-abs(age-53.4)*.66)*Time.z;
    float wake=exp(-abs(age-77.)*.27);
    // Leave a pocket of negative space around the caster, also in profile.
    vec3 head=Origin.xyz-vec3(0.,.14,0.);
    float clearance=length(ray*max(0.,dot(ray,head))-head);
    float paper=smoothstep(.34,1.53,clearance);
    backdrop+=pigment(stream,axis,age)*smoothstep(36.,52.,age)*(.16+.84*paper)*(1.+.48*wake);
    backdrop+=power*(travel*(throb+.74*wake)*(.52+.48*paper)+stars(p*48.,.26)*silver*.76);
    float shockRadius=length(p)-.14-.157*(age-52.);
    backdrop+=ice*Time.z*exp(-abs(shockRadius)*34.)*1.28*smoothstep(51.,53.,age);
    backdrop+=ice*(.06+.51*flash)*exp(-r*1.1)*power;
    actor+=power*(.028+.082*grain)*ice+power*vec3(.15,.045,.18)*abs(side);
    vec3 color=mix(backdrop,actor,body);
    color+=ice*flash*.67+power*vec3(.39,.091,.52)*.31*exp(-abs(p.y)*7.);
    return color;
}
// Evaluate the complete pigment and star layers before blending projections.
// Blending longitudes themselves would squeeze an entire sky into the overlap.
vec3 skyPatch(vec3 u,float t,vec2 sky,vec2 field){
    vec2 bend=field*3.7+vec2(-t*.058,t*.014);
    float haze=gas(bend);
    float filaments=gas(bend*2.2+haze*4.2);
    float belt=u.y-.42*u.x+.12*u.z+.58*(haze-.5);
    float dust=exp(-abs(belt)*5.1)*smoothstep(.25,.91,filaments+.24*haze);
    vec3 nebula=mix(deep,silver,smoothstep(.2,.89,haze));
    vec3 c=vec3(.002,.007,.013)+vec3(.027,.059,.081)*haze*haze;
    c+=nebula*(dust*.49+pow(haze,5.)*.22);
    c+=vec3(.86,.94,1.)*pow(dust,3.)*1.7;
    float starsA=stars(sky*51.+vec2(t*.051,0.),.11);
    if(Time.y<.5)starsA+=stars(sky*111.,.073)*.75;
    c+=mix(ice,vec3(1.,.89,1.),haze)*starsA;
    float ridge=u.y+.23*u.x-.23*u.z+.29*(haze-.52);
    float smoke=exp(-abs(ridge)*7.)*smoothstep(.27,.86,filaments+.18*haze);
    c+=ice*smoke*.52;
    float x=abs(u.x);
    float edge=abs(ridge)-.62*(haze-.51)-.36*(filaments-.5)-.074*noise(field*42.);
    float dabs=smoothstep(.41,.72,x)*(1.-smoothstep(-.04,.08,edge));
    float motes=smoothstep(.6,.73,noise(field*48.+filaments*2.))*exp(-abs(ridge)*7.)*smoothstep(.44,.89,x);
    c+=silver*(dabs*(.63+filaments)+motes*.92+smoke*.78*smoothstep(.42,.85,x));
    return c;
}
vec3 universe(vec3 d,float t,float reveal){
    vec3 f=vec3(Axis.x,0.,Axis.y);
    vec3 side=vec3(-f.z,0.,f.x);
    vec3 u=vec3(dot(d,side),d.y,dot(d,f));
    float cap=smoothstep(.925,.986,abs(u.y));
    vec3 c=vec3(0.);
    if(cap<1.){
        float lon=atan(u.x,u.z);
        float lat=asin(clamp(u.y,-1.,1.));
        // Continue the +pi chart across the anti-axis. Only the overlap
        // needs two samples. Use the same world direction for reflected rays.
        float wrap=1.-smoothstep(-3.08,-2.52,lon);
        vec2 offset=vec2(.13*u.y,.16*u.z);
        if(wrap<1.)c=skyPatch(u,t,vec2(lon,lat),vec2(lon,u.y)+offset);
        if(wrap>0.){
            float nextLon=lon+6.28318530718;
            c=mix(c,skyPatch(u,t,vec2(nextLon,lat),vec2(nextLon,u.y)+offset),wrap);
        }
    }
    // The zenith has no longitude. Keep star sizes finite there.
    if(cap>0.)c=mix(c,skyPatch(u,t,u.xz,u.xz+vec2(0.,u.y)),cap);
    // Cold event horizon, torn ink and drifting white pigment on the celestial sphere.
    vec3 pole=normalize(vec3(.326,.253,1.));
    vec3 right=normalize(cross(vec3(0,1,0),pole));
    vec2 disk=vec2(dot(u,right),dot(u,cross(pole,right)));
    float face=dot(u,pole);
    vec3 background=c;
    if(face>.17){
        vec2 p=disk/(.175*mix(.32,1.,reveal));
        float r=length(p);
        float a=atan(p.y,p.x);
        float angle=a-.24*t-2.8/max(.54,r);
        vec2 flow=vec2(cos(angle),sin(angle));
        float swirl=gas(flow*3.+r*vec2(2.5,6.1));
        float grit=gas(flow*9.+vec2(-r*8.,r*5.)+swirl*2.4);
        float waves=sin(37.*r+5.*grit+2.*sin(a-t));
        float band=exp(-abs(r-1.43)*2.95);
        float rim=abs(r-1.);
        float arc=abs(r-2.19-.035*sin(a*3.+t*.45)-.06*swirl);
        vec3 halo=mix(ice,silver,grit)*(band*(.14+1.6*swirl+.24*waves)+.21*exp(-rim*.74));
        halo+=ice*(.65*exp(-arc*21.)+.3*exp(-arc*6.))*(.15+grit);
        halo+=silver*(1.25*exp(-rim*45.)+.45*exp(-rim*7.));
        vec2 ink=p*2.4+vec2(.09*t,.54*sin(t*.26));
        float splatter=gas(ink+grit*.82);
        float stain=smoothstep(.645,.72,splatter)*smoothstep(1.05,1.28,r)*(1.-smoothstep(1.5,2.1,r));
        c=mix(ice*.42*exp(-rim*9.),(c+halo+silver*stars(p*23.,.15)*band)*(1.-stain),smoothstep(.99,1.012,r));
        c+=silver*.86*exp(-rim*105.);
        // A broken echo travels from the rim into the sky and its reflection.
        // Project both layers on the celestial sphere so they stay put on turns.
        float live=smoothstep(110.,122.,Time.x);
        float wave=fract(max(0.,Time.x-110.)/68.);
        float front=abs(r-1.-3.6*wave-.065*(swirl-.5));
        float wake=exp(-front*23.)+.32*exp(-front*5.);
        float gaps=smoothstep(.24,.69,grit+.14*sin(5.*a-t));
        float fade=live*smoothstep(1.,1.14,r)*(1.-smoothstep(3.6,4.55,r));
        c+=ice*wake*gaps*.66*fade;
        if(Time.y<.5&&fade>0.){
            vec2 drift=rot(.14*t)*p*(1.+.12*sin(t*.95));
            // Inward streaks follow the same axis in the sky and reflection.
            vec2 lane=vec2(a*19.098593,log(max(1.,r))*2.6+t*1.22);
            float id=hash(vec2(floor(lane.x),4.));
            float strand=abs(fract(lane.x)-.5);
            float head=fract(lane.y+id*41.);
            float trail=exp(-strand*28.)*exp(-head*10.)*smoothstep(.0,.024,head);
            c+=silver*fade*trail*smoothstep(.51,.94,id)*1.23;
            float snow=stars(drift*6.5+vec2(.17*t,.29*t),.24);
            float glint=pow(max(0.,cos(3.*a-1.56*t+1.3*swirl)),12.);
            c+=fade*(silver*snow*1.25+ice*glint*band*(.31+.67*grit));
        }
        c=mix(background,c,smoothstep(.17,.36,face));
    }
    return c;
}
// Log radius makes each mote travel out along its own ray, including while ticks stop.
vec3 abyss(vec2 p,float radius){
    float r=max(length(p),.0001);
    vec2 n=p/r;
    float flight=TransitClock*2.864789;
    float depth=log(r)*1.28-flight;
    vec3 field=vec3(.002,.009,.031);
    for(int i=0;i<2;i++){
        float lanes=i==0?243.:119.;
        float lane=(atan(n.y,n.x)*.159154943+.5)*lanes;
        float seed=hash(vec2(floor(lane),lanes));
        float pos=fract(depth+seed*41.)-.5;
        float filament=exp(-abs(fract(lane)-.5)*14.-abs(pos)*mix(9.,47.,seed));
        field+=mix(vec3(.08,.19,.49),silver,seed*seed)*filament*(.18+.8*seed);
    }
    float dust=gas(n*3.+vec2(.75*depth,-.4*depth));
    field+=vec3(.022,.072,.19)*dust*dust*(.35+noise(n*54.));
    return field*smoothstep(radius-.004,radius+.019,r);
}
void main(){
    // Exit is driven by real time while the incoming chunks are still loading.
    if(Time.x < -1.5){
        vec2 p=(at-.5)*vec2(Time.w,1.);
        float r=length(p), t=Time.y;
        float front=r-1.65*t;
        float flare=Time.z*exp(-7.*t);
        vec3 stars=abyss(p,.127*exp(-8.*t));
        vec3 light=vec3(.63,.84,1.)*(flare+(.18+.4*Time.z)*exp(-abs(front)*14.));
        fragColor=vec4(stars+light,1.);
        return;
    }
    if(Time.x<0.){
        fragColor=vec4(abyss((at-.5)*vec2(Time.w,1.),.127),1.);
        return;
    }
    float age=Time.x,t=age*.05;
    vec4 original=texture(Scene,at);
    float z=texture(Depth,at).r;
    vec4 v=Unclip*vec4(at*2.-1.,z*2.-1.,1.);
    vec3 w=v.xyz/max(.000001,v.w);
    // The inverse clip Z column is the perspective eye (including view bob).
    // Subtracting it gives the near-to-far direction, even with reverse Z.
    vec3 cameraOffset=Unclip[2].xyz/Unclip[2].w;
    vec3 ray=normalize(w-cameraOffset);
    vec3 rel=w-Origin.xyz;
    float dist=length(w-cameraOffset);
    float ratio=float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y);
    vec2 p=(at-.5)*vec2(ratio,1.);
    bool intro=Axis.w>.5;
    float veil=Axis.z<-.5 ? Time.w : 0.;
    float arrival=1.-veil;
    // Trace the near surface against the real world depth. Foreground terrain remains visible.
    float radius=32.;
    if(abs(Axis.z)<.5 && length(Origin.xyz-cameraOffset)>radius){
        float shell=radius*smoothstep(38.,112.,age);
        float proj=dot(Origin.xyz-cameraOffset,ray);
        vec3 offset=Origin.xyz-cameraOffset-proj*ray;
        float impact=length(offset);
        float hit=proj-sqrt(max(0.,shell*shell-impact*impact));
        float cover=1.-smoothstep(shell-.07,shell+.07,impact);
        if(hit<=0.||hit>dist||shell<=.02)cover=0.;
        float edge=exp(-abs(shell-impact)*3.9);
        vec3 n=normalize(cameraOffset+hit*ray-Origin.xyz);
        float f=noise(n.xy*12.+n.z*7.+t*.21);
        vec3 wall=vec3(.002,.005,.009)+vec3(.008,.025,.045)*f*f;
        wall+=ice*((.17+.42*f)*edge+.072*exp(-abs(shell-impact)*.55));
        fragColor=vec4(mix(original.rgb,wall,cover*Origin.w),original.a);
        return;
    }
    float reveal=smoothstep(91.,112.,age);
    vec3 col=original.rgb;
    if(intro&&age<4.){
        col*=1.-smoothstep(.0,4.,age);
    }else if(Axis.z>.5&&age<110.){
        col=portrait(rel,ray,p,col,age);
    }else{
        vec3 normal=normalize(cross(dFdx(w),dFdy(w))+1e-7);
        float shell=1.-smoothstep(radius-1.,radius,length(rel));
        float floorMask=(1.-smoothstep(.10,.47,rel.y))*smoothstep(.8,.95,abs(normal.y))
            *smoothstep(.001,.035,-ray.y)*shell;
        if(rel.y<-.4)floorMask*=.82;
        // The pocket dimension has one flat collision plane. Its edge is not the
        // physical barrier: carry the reflection beyond the rim, fading into sky.
        bool arena=Axis.z<-.5 && ray.y<0. && rel.y<.055;
        // Intersect the real floor plane even before its chunk supplies depth.
        vec2 pool=cameraOffset.xz+ray.xz*((Origin.y-cameraOffset.y)/min(-.0001,ray.y))-Origin.xz;
        float shore=length(pool);
        float rings=0.,slope=0.;
        vec2 deflection=vec2(0.);
        float pixel=clamp(length(fwidth(pool))*.6,.008,.13);
        if(arena){
            floorMask=1.;
            rel.xz=pool;
            // A travelling crest and a softer trailing trough refract the same sky as idle water.
            vec4 trail[12]=vec4[12](Step0,Step1,Step2,Step3,Step4,Step5,Step6,Step7,Step8,Step9,Step10,Step11);
            for(int i=0;i<12;i++){
                vec4 stepData=trail[i];
                if(stepData.w<=0.) break;
                vec2 offset=pool-stepData.xy;
                if(dot(offset,offset)>10.) continue;
                float life=stepData.z;
                float r=length(offset);
                // Use the contact position, never the rotating history slot, as the seed.
                float seed=hash(stepData.xy*3.71)-.5;
                float d=r-(.09+life*(5.38-.96*life)*(1.+.08*seed));
                if(d>.44 || d<-.8) continue;
                float current=noise(pool*2.2+vec2(.48,-.29)*t)-.5;
                float glint=noise(pool*5.6-t*.54)-.5;
                d+=smoothstep(.06,.96,r)*(.145*current+.041*glint);
                // The crest runs past the outer bank. The trailing ripples follow it out.
                float bank=1.-smoothstep(2.62,3.02,r+current*.19);
                float spread=.034+life*.023+pixel;
                float crest=exp(-pow(abs(d)/spread,2.));
                float trough=exp(-pow(abs(d+.14+.09*life)/(spread*1.48),2.));
                float amp=stepData.w*smoothstep(0.,.056,life)*bank/(1.+.32*r)
                          *smoothstep(.07,.32,arrival)/(1.+pixel*9.);
                float echo=Time.y>.5 ? 0. : exp(-pow(abs(d+.28+.14*life)/(spread*1.26),2.))
                           *smoothstep(.09,.29,life)*(.16+.22*current);
                amp*=.89+.25*seed+.45*current;
                float h=amp*(crest-.73*trough+echo);
                slope+=h;
                deflection+=h*offset/max(.01,r);
                rings+=amp*(crest+.13*trough+echo)*(.79+.78*glint);
            }
        }
        vec3 dir=ray;
        if(floorMask>.5){
            float attenuation=arena?1.-smoothstep(12.,45.,shore):1.;
            dir.y=abs(dir.y)+attenuation*(.013*sin(rel.z*5.+t*4.)+.016*noise(rel.xz*7.+t))+.068*slope;
            if(arena)dir.xz+=.055*deflection;
            dir=normalize(dir);
        }
        vec3 sky=universe(dir,t,reveal);
        float remote=z>.999985?1.:smoothstep(33.,54.,length(rel))*(1.-.63*shell*smoothstep(.03,.35,-rel.y));
        float lum=dot(col,vec3(.27,.63,.10));
        vec3 world=mix(vec3(lum),col,.37)*vec3(.51,.72,.87)+ice*(.084+.15*lum);
        world=mix(world,sky,remote);
        float waterLine=length(rel.xz)-max(age-91.,0.)*1.5;
        float ring=exp(-abs(waterLine)*4.);
        float grid=abs(fract(length(rel.xz)*.133-.16*t)-.5);
        // Fine concentric interference on the real steps of the submerged floor.
        float ripple=length(rel.xz)+.17*sin(2.4*rel.x+1.3*t)+.12*sin(rel.z*3.-t);
        float rippleEdge=abs(fract(ripple*.23-.28*t)-.5);
        float ribbon=exp(-rippleEdge*48.)*(.42+.34*sin(t*2.+rel.x*.66));
        vec3 mirror=ice*ribbon*.21+sky*.44+col*vec3(.055,.091,.117)+ice*(.46*ring+.086*exp(-grid*83.));
        if(arena){
            vec3 iceFloor=sky*.44+ice*(.21*ribbon+.46*ring+.086*exp(-grid*83.));
            world=mix(iceFloor,sky,smoothstep(33.,54.,shore));
            // The same expanding aperture below uncovers the sky and its reflection.
            world=world*(1.-.38*max(0.,-slope))+mix(ice,silver,.77)*rings;
        }else world=mix(world,mirror,floorMask*(1.-smoothstep(-.22,.24,waterLine)));
        float open=smoothstep(79.,110.,age);
        // Some translucent layers leave coverage in Scene but no main-target depth.
        float coverage=step(.001,original.a)*(1.-step(.999,original.a));
        col=mix(col,world,open*(1.-coverage));
        // Keep the established ice palette on the background, before spell rendering.
        float gray=dot(col,vec3(.24,.64,.12));
        vec3 cold=mix(vec3(.51,.75,.93),vec3(.98,1.,1.),smoothstep(.12,1.,gray))*gray;
        col=mix(col,cold,.52*open);
        col.g=mix(col.g,max(col.g,min(col.r,col.b)),open);
    }
    if(intro&&Axis.z>=-.5&&age>66.&&age<125.){
        // Pull the streaks into a round, lightless core. The outer rim sweeps
        // beyond all four corners before control passes back to the player.
        float u=clamp((age-80.)/31.,0.,1.);
        float u2=u*u;
        // Follow the ray tunnel's vanishing point into frame during the pan.
        vec4 focus=inverse(Unclip)*vec4(Axis.x,0.,Axis.y,0.);
        vec2 offset=.5*vec2(ratio,1.)*focus.xy/max(.001,focus.w);
        vec2 lens=p-offset*(1.-smoothstep(84.,106.,age));
        float r=length(lens);
        float radius=.009+.012*smoothstep(67.,82.,age)+.106*u2;
        float speed=smoothstep(88.,111.,age);
        vec2 n=lens/max(.0001,r);
        float torn=noise(n*11.+speed*2.);
        float front=radius+speed*speed*(ratio*.64+.59)*(.84+.31*torn);
        float edge=smoothstep(front-.003,front+.014+.105*speed,r);
        vec2 tremor=vec2(sin(age*1.93),cos(age*2.37))*.007*speed*(1.-smoothstep(106.,111.,age));
        vec3 night=abyss(lens+tremor,radius);
        col=mix(col,mix(night,col,edge),smoothstep(66.,72.,age)*step(.001,focus.w));
    }
    if(Axis.z<-.5 && veil>0.){
        // Reveal the live nebula itself, anchored to the black hole in world space.
        vec3 f=vec3(Axis.x,0.,Axis.y);
        vec3 pole=normalize(f+vec3(-f.z,0.,f.x)*.326+vec3(0.,.253,0.));
        float angle=length(ray-pole);
        // Hold the core for the first impulse, then carry one luminous front
        // through the nebula and its reflection before the seal snaps shut.
        float u=smoothstep(.055,.66,arrival);
        float pigment=gas(ray.xy*6.+ray.z*3.+u*.52);
        float front=.124+1.38*u+.73*smoothstep(.51,.73,arrival)
                    +.22*u*(pigment-.5);
        float delta=front-angle;
        float exposed=smoothstep(-.076,.085,delta);
        float spray=exp(-abs(delta)*15.)*smoothstep(.02,.15,arrival);
        float wake=exp(-abs(delta-.135)*26.)*smoothstep(.1,.32,arrival);
        float strike=smoothstep(.035,.112,arrival)*(1.-smoothstep(.14,.305,arrival));
        float seal=smoothstep(.49,.575,arrival)*(1.-smoothstep(.60,.84,arrival));
        float power=(strike+.57*seal)*Time.z;
        float rim=exp(-abs(angle-.19)*5.)*smoothstep(.12,.18,angle);
        vec3 light=ice*((.42+.72*pigment)*spray+.29*wake)
                  +silver*power*(.55+.75*rim);
        col=mix(abyss(p,.127),col*(1.+.69*power),exposed)+light;
    }
    fragColor=vec4(mix(original.rgb,col,Origin.w),original.a);
}
