#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Unclip;
uniform vec4 Actor; // relative feet, instinct clock
uniform vec4 Orb;   // relative source, radius
uniform vec4 State; // cast clock, kind, aura, depth available
uniform vec4 Vector; // beam span or dodge direction, signed view mode or motion impulse
uniform vec4 Wake; // lagged displacement, landing impulse
uniform vec4 Lean; // shoulder offset, spin angle
in vec2 at;
out vec4 fragColor;

float sat(float x) {return clamp(x,0.,1.);}
float hash(vec2 p) {
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 f=fract(p), b=floor(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(b),hash(b+vec2(1,0)),f.x),
               mix(hash(b+vec2(0,1)),hash(b+vec2(1)),f.x),f.y);
}
float flow(vec2 uv) {
    mat2 m=mat2(1.66,1.21,-1.21,1.66);
    return .56*noise(uv)+.28*noise(m*uv)+.16*noise(m*m*uv);
}
float glow(float x) { return 1./(1.+x*x); }
vec3 ice=vec3(.19,.65,1.);
vec3 violet=vec3(.31,.12,.93);

// Distance between the two nearest fracture cells on the ground.
vec2 stone(vec2 p) {
    vec2 g=floor(p), f=fract(p);
    float a=9.,b=9.,id=0.;
    for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) {
        vec2 k=vec2(x,y);
        vec2 v=k+vec2(hash(g+k),hash(g+k+12.47))*.86+.07-f;
        float d=dot(v,v);
        if(d<a){b=a;a=d;id=hash(g+k+3.22);} else b=min(b,d);
    }
    return vec2(sqrt(b)-sqrt(a),id);
}


// Tangent coordinates keep the corona round at steep camera angles.
vec2 tangent(vec3 v, vec3 center){
    vec3 axis=normalize(center+vec3(.00001));
    vec3 u=normalize(cross(axis,abs(axis.y)>.99?vec3(0,0,1):vec3(0,1,0)));
    return vec2(dot(v,u),dot(v,cross(u,axis)));
}

vec3 wind(vec3 col, vec2 p, float energy, float time, vec3 hue){
    float r=length(p);
    float a=atan(p.y,p.x+.00001);
    float lane=a*58.;
    float seed=hash(vec2(floor(lane),.73));
    float f=fract(seed+time*.065);
    float width=abs(fract(lane)-.5)*r;
    float line=glow(width*(17.+55.*seed))*smoothstep(.22+.39*f,.64+.24*f,r);
    float edge=energy*smoothstep(.17,.85,r);
    vec2 v=(at-.5)*edge*.085;
    vec3 blur=.36*texture(Scene,at-v*.21).rgb+.36*texture(Scene,at-v*.46).rgb+.28*texture(Scene,at-v).rgb;
    col=mix(col,blur,.44*edge);
    col*=1.-.48*edge-.53*line*energy;
    return col+hue*line*energy*step(.62,seed)*1.27;
}

// Backlit cloud banks wrapped around a clear eye above the cast.
vec3 storm(vec3 col,vec3 ray,vec3 center,float time,float amount,vec3 tint) {
    if(ray.y<.015 || amount<=0.) return col;
    vec2 xz=(ray.xz*(center.y+56.)/ray.y-center.xz)*.011;
    float rad=length(xz);
    float curl=1.6/(.28+rad)+time*.009;
    vec2 p=mat2(cos(curl),sin(curl),-sin(curl),cos(curl))*xz;
    float f=flow(p*3.2+time*.005);
    float billow=flow(p*9.+f*2.-vec2(0,time*.016));
    float density=f+.36*billow-.4*glow(rad*1.4);
    float contour=smoothstep(.47,.7,density);
    vec3 sky=vec3(.009,.016,.054)+tint*.28*glow(1.5*rad);
    sky+=tint*(.23+.77*billow)*glow(13.*(density-.53))*glow(rad*.69);
    sky+=vec3(.035,.036,.092)*contour;
    sky+=tint*.14*glow(9.*(rad-.81+.4*(f-.5)));
    return mix(col,sky,smoothstep(.015,.29,ray.y)*amount);
}

// Twisted photosphere with luminous ridges carried by a slower curl field.
vec3 sun(vec3 n,float time,float r) {
    vec2 p=n.xy+n.z*vec2(.59,-.73);
    float rot=1.1*(1.-r)+time*.011;
    p=mat2(cos(rot),sin(rot),-sin(rot),cos(rot))*p;
    vec2 vel=vec2(.012,-.009)*time;
    vec2 curl=vec2(flow(p*3.+vel),flow(p*3.-vel+3.7))-.5;
    vec2 q=p+curl*.79;
    float a=flow(q*6.+vel), b=flow(q*12.-vel+a);
    float h=.42*a+.58*b;
    float ridge=glow(33.*(h-.51));
    float lace=glow(51.*(b-.47))*glow(5.*(a-.5));
    float hot=sat(1.06-r*r+(h-.5)*1.98);
    vec3 col=mix(vec3(.012,.056,.37),vec3(.016,.92,.93),hot);
    col+=vec3(.96,.67,.49)*pow(hot,4.);
    col+=vec3(.26,.83,.95)*(ridge*.74+lace*.53)*(.35+.65*r);
    col+=vec3(.08,.65,1.)*glow((r-.964)*34.)+vec3(.78,1.,1.)*glow((r-.992)*115.);
    return col;
}

vec3 wave(vec3 col,vec3 ray,float farZ,vec3 world,float time){
    float scale=Orb.w;
    if(scale<.001) return col;
    bool first=Vector.w<0.;
    bool boost=abs(Vector.w)>1.5;
    vec3 edge=boost ? vec3(.12,.21,.97) : vec3(.016,.22,1.);
    vec3 light=boost ? vec3(.54,.85,1.) : vec3(.02,.84,1.);
    float len=length(Vector.xyz);
    if(len<.002) return col;
    vec3 axis=Vector.xyz/len;
    // Intersect each camera ray with the closest cross section of the stream.
    float proj=dot(ray,axis);
    float s=clamp((dot(Orb.xyz,ray)*proj-dot(Orb.xyz,axis))/max(.000001,1.-proj*proj),0.,len);
    vec3 point=Orb.xyz+axis*s;
    float z=dot(point,ray);
    // Let the core flare out at the hands, then collimate. At grazing angles a
    // constant cone would cover the entire vanishing point with a white cap.
    float spread=(first?.125:.41)+(first?.112:.225)*s/(1.+s*.047);
    float radius=min(scale,spread);
    float d=length(ray*z-point)/radius;
    float gain=sat(scale*1.15);
    float terrain=length(world-Orb.xyz-axis*clamp(dot(world-Orb.xyz,axis),0.,len));
    col+=light*glow(terrain*.52)*gain*.74;
    if(z<0. || z-radius>farZ || d>4.) return col;
    vec2 xy=tangent(ray*z-point,axis)/radius;
    float phase=atan(xy.y,xy.x+.00001);
    float pulse=s-time*1.58;
    vec2 uv=vec2(phase*3.+s*.29-time*.29,pulse*.19);
    float f=flow(uv);
    float g=flow(uv*vec2(3.,2.)+f);
    float wall=d+.24*(f-.5)+.13*(g-.5)+.047*sin(pulse*1.54);
    float bands=glow(12.*sin(phase*3.+s*.59-time*.44+f*1.8));
    float flash=1.-smoothstep(1.,8.,time);
    float inner=1.-smoothstep(.17,.58,wall);
    float skin=glow((wall-.86)*7.);
    float wisps=glow((wall-1.12)*5.)*(bands+.6*glow((g-.54)*24.));
    float silk=glow(13.*(g-.5))*glow(3.*(wall-.63));
    vec3 body=mix(edge*.46,light,inner)+inner*vec3(.68,.78,.95);
    body+=light*(.7*silk+.35*bands)+vec3(.87,.98,1.)*glow((wall-.57)*48.);
    body+=light*skin*(.32+.42*g)+vec3(.76,.92,1.)*glow((wall-.91)*47.);
    float v=gain*smoothstep(-radius,0.,farZ-z);
    if(!first && length((world-Actor.xyz).xz)<.68 && world.y>Actor.y) v*=.1;
    col=mix(col,body,(1.-smoothstep(.89,1.14,wall))*v);
    col+=v*(edge*.36*glow((d-1.)*1.6)+vec3(.74,.92,1.)*wisps*1.5+light*.18*flash);
    return col;
}


// Integrate a rising column around the body. Each sample uses the same world-space
// current so the front wisps and the crown flow into one another as the camera moves.
vec3 current(vec3 p,float t,float wake) {
    float h=p.y;
    if(h<-.05 || h>3.4) return vec3(0.);
    float u=sat(h/2.7);
    float rise=h*1.34-t*.109;
    vec2 drift=vec2(sin(3.7*h-t*.18),cos(3.2*h-t*.15));
    p.xz-=drift*(.018+.098*u*u);
    float a=.39*h-t*.036-Lean.w;
    vec2 q=mat2(cos(a),sin(a),-sin(a),cos(a))*p.xz;
    float r=length(q);
    if(r>1.22) return vec3(0.);
    float eddy=noise(q*3.+vec2(rise,-rise*.46));
    float f=flow(q*6.1+vec2(eddy*1.7,rise));
    float grain=noise(q*15.+vec2(rise,eddy*4.));
    float radius=.53+.09*(1.-smoothstep(.0,.81,h))-.22*smoothstep(1.27,2.83,h);
    float d=r-radius-.38*(f-.5)-.2*(eddy-.5);
    float cap=(1.-smoothstep(1.79,2.81,h+.28*r-1.13*(f-.43)))*smoothstep(.0,.24,h)*(1.-smoothstep(1.,1.22,r));
    // Break the surface into narrow upcurrents with independent, intermittent crests.
    float strand=noise(q*10.+vec2(.48*rise,eddy*.86));
    float gap=.21+.79*smoothstep(.28,.63,strand);
    float filament=glow((strand-.63)*32.)*glow(d*7.)*smoothstep(.11,.58,h);
    float heat=glow(d*9.)*(.11+.89*smoothstep(.33,.72,f));
    float veil=(1.-smoothstep(-.29,.14,d))*(.15+.38*eddy);
    float edge=glow((d+.036)*37.)*smoothstep(.28,.59,grain);
    float thread=glow((f-.55)*44.)*glow(d*5.);
    vec3 base=mix(vec3(.115,.06,.62),vec3(.02,.51,1.),smoothstep(.22,.76,eddy));
    vec3 silver=vec3(.76,.94,1.);
    return cap*(gap*(base*(veil+.74*heat)+silver*(.45*heat+.72*edge+.39*thread))
                +vec3(.17,.53,1.)*filament*.58)*(1.+.19*wake);
}

// Wind leaving the base travels outward before it curls up. This samples world
// space, so an advancing ripple can spill over a step instead of following the lens.
vec3 outflow(vec3 p,float t,float wake) {
    float r=length(p.xz);
    if(r<.23 || r>4.8) return vec3(0.);
    float a=atan(p.z,p.x+.0001);
    float front=r-.091*t;
    vec2 dir=p.xz/r;
    float fold=flow(dir*4.3+vec2(front*.8,front*.47));
    float gust=flow(vec2(7.*a+.73*r+fold,front*1.46+fold));
    float ripple=glow(sin(front*2.43+fold*3.4)*6.7);
    float radial=glow((gust-.55)*26.);
    float boundary=(1.-smoothstep(1.25,3.55+wake,r+1.18*(fold-.47)))*(1.-smoothstep(4.3,4.8,r));
    float strength=boundary*smoothstep(.23,.62,r)*(.65+.35*fold);
    vec3 gas=mix(vec3(.12,.15,.63),vec3(.045,.56,1.),gust);
    return strength*(gas*(.28+.58*gust+radial*.42)+vec3(.48,.86,1.)*ripple*(.19+.58*gust));
}

// The crown is open above the skin. Low ceilings and leaves are not
// part of the caster even if the camera sees them immediately above the head.
float actorMask(vec3 p) {
    float vertical=step(.035,p.y)*(1.-smoothstep(1.86,1.97,p.y));
    float width=1.04-.36*smoothstep(1.37,1.86,p.y)*(1.-smoothstep(.05,.2,length(Lean.xyz)));
    return vertical*(1.-smoothstep(width-.36,width,length(p.xz)));
}

float silhouette(vec2 uv) {
    vec4 q=Unclip*vec4(uv*2.-1.,texture(Depth,uv).r*2.-1.,1.);
    vec3 p=q.xyz/max(q.w,.00001)-Actor.xyz;
    return actorMask(p);
}

// Cool silver edge on the actual player silhouette, including the gap under the arms.
float edging(float mask,float scale) {
    vec2 du=vec2(1.,0.)*scale/vec2(textureSize(Scene,0));
    vec2 dv=vec2(0.,1.)*scale/vec2(textureSize(Scene,0));
    float neighbors=silhouette(at+du)+silhouette(at-du)+silhouette(at+dv)+silhouette(at-dv);
    return sat(abs(4.*mask-neighbors));
}
void main(){
    vec3 src=texture(Scene,at).rgb;
    float depth=State.w>.5 ? texture(Depth,at).r : 1.;
    vec4 pos=Unclip*vec4(at*2.-1.,depth*2.-1.,1.);
    vec3 world=pos.xyz/max(pos.w,.00001);
    vec3 ray=normalize(world);
    float farZ=length(world), t=Actor.w, time=State.x;
    float intro=smoothstep(-.5,8.,t)*(1.-smoothstep(198.,223.,t));
    float rise=smoothstep(59.,66.,t)*(1.-smoothstep(90.,118.,t));
    float portrait=smoothstep(109.,127.,t)*(1.-smoothstep(164.,200.,t));
    float surge=State.y==1. ? smoothstep(0.,140.,time) : 0.;
    float impact=State.y==2. ? 1.-smoothstep(238.,260.,time) : 0.;
    float fire=State.y==3. ? sat(Orb.w) : 0.;
    float charge=State.y==4. ? sat(Orb.w) : 0.;
    vec3 local=world-Actor.xyz;
    float d=length(local.xz);
    float person=actorMask(local);
    float shade=max(max(intro*.78,surge*.77),max(impact*.8,fire*.48+charge*.24));
    float vignette=dot(at-.5,at-.5);
    float luma=dot(src,vec3(.25,.65,.1));
    vec3 night=mix(src,vec3(luma),.66)*vec3(.21,.28,.56)+vec3(.014,.012,.053);
    vec3 col=mix(src,night,sat(shade*(1.14+vignette*.7))*(1.-person*.69));
    col*=1.-vignette*shade;
    if(intro>0. && abs(local.y)<.022 && d<6.5) {
        vec2 g=local.xz;
        float edge=flow(g*1.7);
        vec2 cell=stone(g*(1.15+.15*d)+.21*noise(g*6.)+.06*noise(g*21.));
        float area=(1.-smoothstep(2.7,5.6,d+edge*1.6))*intro*smoothstep(1.+d*3.,15.+d*3.,t);
        float split=1.-smoothstep(.009,.048,cell.x);
        float rim=glow(58.*(cell.x-.07));
        vec3 rock=vec3(.14,.16,.24)*(.62+cell.y*.68+edge*.4)*(.45+src.g);
        rock*=.55+.45*smoothstep(.5,2.,d);
        rock+=vec3(.26,.32,.44)*rim*.32;
        rock=mix(rock,vec3(.008,.012,.029),split);
        rock+=mix(violet,ice,edge)*split*(.10+rise*1.1)*sat(1.4-d*.28);
        col=mix(col,rock,area);
    }
    vec2 screen=(at-.5)*vec2(float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y),1.);
    float move=State.y==0. ? Vector.w : 0.;
    float warp=max(-move,max(fire*(.36+.62*(1.-smoothstep(0.,9.,time))),
                      max(impact*(1.-smoothstep(228.,241.,time)),rise*.32)));
    if(warp>.001) col=wind(col,screen,warp,max(time,t),move<0.?vec3(.78,1.,1.):ice);
    if(move<0.) {
        float r=length(screen);
        float line=glow((r-.12-(1.+move)*.69)*53.);
        col+=vec3(.48,.94,1.)*(-move)*(line+.48*glow(4.*(r-.49)));
    }
    // Reproject neighboring depth samples to leave a silver impression of the dodging body.
    if(move>0. && State.w>.5 && person<=.8 && length(Wake.xyz-Lean.xyz)>.06){
        for(int i=1;i<=3;i++){
            vec2 right=normalize(vec2(-Actor.z,Actor.x)+.00001);
            vec2 past=vec2(dot(Wake.xz-Lean.xz,right),Wake.y-Lean.y);
            vec2 uv=at-past*float(i)*vec2(.022,.044)*move;
            if(any(lessThan(uv,vec2(0.))) || any(greaterThan(uv,vec2(1.)))) continue;
            vec4 wp=Unclip*vec4(uv*2.-1.,texture(Depth,uv).r*2.-1.,1.);
            vec3 lp=wp.xyz/max(wp.w,.00001)-Actor.xyz;
            if(actorMask(lp)>.66){
                col+=vec3(.54,.81,1.)*move*(.42-.09*float(i))*(.7+texture(Scene,uv).b);
            }
        }
    }
    if(farZ>90. && (intro+surge+impact)>.001){
        col=storm(col,ray,Actor.xyz,max(time,t),max(intro,max(surge,impact)),
                    mix(vec3(.46,.32,1.),vec3(.03,.78,1.),max(surge,impact)));
    }

    // Work on a vertical plane through the caster so a low camera cannot shear off the tips.
    vec2 toward=normalize(Actor.xz+vec2(.00001));
    float along=length(Actor.xz)/max(.0001,dot(toward,ray.xz));
    vec3 delta=ray*along-Actor.xyz;
    float x=dot(delta.xz,vec2(-toward.y,toward.x));
    float y=delta.y;
    float visible=smoothstep(-.41,.05,farZ-along);
    float release=smoothstep(61.,65.,t)*(1.-smoothstep(84.,126.,t));
    float force=State.z;
    float height=1.+Lean.y;
    float body=actorMask(local);
    // The face catches light from the rising field, with a cooler shadow under the chin.
    if(intro>.0 && body>0.) {
        float side=dot(local.xz,vec2(-toward.y,toward.x));
        float key=smoothstep(-.33,.36,side+.16*(local.y-1.));
        float fill=(.36+.64*key)*(.33+.67*smoothstep(.54,1.43,local.y));
        vec3 skin=src*(1.06+fill*.56)+vec3(.075,.148,.255)*fill;
        col=mix(col,skin,body*intro*(.58+.36*portrait));
    }
    float vis=visible*(1.-body);
    if(intro>.001) {
        float burst=smoothstep(59.,63.,t)*(1.-smoothstep(64.,77.,t));
        float collapse=smoothstep(107.,124.,t)*(1.-smoothstep(143.,165.,t));
        // In the quiet beat the cloud field dissolves to specks suspended behind the skin.
        float quiet=portrait*(1.-body)*smoothstep(.0,.28,farZ-along);
        if(quiet>.001) {
            vec2 p=screen*vec2(1.,.62);
            float cloud=flow(p*4.5+vec2(.1,-t*.009));
            float mist=flow(p*10.+cloud*1.85-vec2(0,t*.013));
            vec2 grid=screen*52.+vec2(.025,-.052)*t;
            float id=hash(floor(grid));
            float dust=glow(length(fract(grid)-.5)*26.)*smoothstep(.915,1.,id);
            vec3 nebula=mix(vec3(.004,.009,.04),vec3(.16,.32,.69),cloud*mist);
            nebula+=vec3(.19,.38,.89)*glow((mist-.52)*9.)*cloud*cloud;
            nebula+=ice*dust*1.46;
            col=mix(col,nebula*.63,quiet*.96);
        }
        if(y>-.2 && y<25. && abs(x)<12. && release>0.) {
            // A single rotating updraft with a jagged moving front, driven from the ground.
            float h=max(0.,y);
            float lift=(t-61.)*.84;
            float front=1.-smoothstep(lift-2.,lift+1.,h);
            float turn=t*.16-h*.63;
            float radius=1.43+.51*sin(h*.66-t*.17)+.18*h;
            float lateral=x+.21*sin(turn);
            float f=flow(vec2(lateral*1.63+.18*sin(turn),h*.42-t*.154));
            float g=flow(vec2(lateral*4.7+f*2.1,h*.72-t*.23));
            float z=abs(lateral)/radius+.53*(f-.5)+.18*(g-.5);
            float core=1.-smoothstep(.27,1.17,z);
            float rim=glow((z-.91)*24.);
            float sparks=glow((g-.55)*36.)*glow((z-.81)*3.6);
            float curl=glow((x-radius*sin(turn))*9.)*smoothstep(-.54,.91,cos(turn));
            vec3 gas=mix(vec3(.11,.028,.72),vec3(.025,.52,1.),f);
            gas*=core*(.8+g)+.58*glow((z-1.)*3.);
            gas+=vec3(.66,.91,1.)*(rim+.67*sparks+curl*.84+.93*core*smoothstep(.3,.71,f));
            float weight=release*vis*front*smoothstep(-.09,.15,y);
            col=mix(col,vec3(.021,.018,.103),weight*.78*sat(gas.b));
            col+=weight*gas;
            // Secondary pressure front travelling up and away, never pinned to the shoulders.
            float rho=length(vec2(x,h*.57));
            float wave=glow((rho-(t-62.)*.43)*6.);
            col+=wave*ice*release*vis*(.33+.7*g);
        }
        if(abs(local.y)<.022) {
            float radial=length(local.xz);
            float a=atan(local.z,local.x+.00001);
            float spokes=flow(vec2(a*26.,radial*.49-t*.08));
            float crack=glow((spokes-.62)*40.)*smoothstep(.34,.71,spokes);
            float ring=glow((radial-.8-max(t-62.,0.)*.84)*4.)*burst;
            float suction=smoothstep(13.,36.,t)*(1.-smoothstep(56.,62.,t));
            float lane=flow(vec2(a*9.,radial*.48+t*.118));
            float ripples=glow(8.*sin(radial*3.3+t*.52+lane));
            col+=vec3(.17,.49,1.)*suction*glow(radial*.48)*(ripples*.58+lane*.44);
            col+=ice*(ring*.98+release*glow(radial*.28)*(.38+crack));
        }
        col+=vec3(.4,.71,1.)*burst*.64*(1.-body)*glow(length(screen)*3.);
        col*=1.-.046*collapse*body;
    }
    if(force>.001 && abs(local.y)<.35 && d<4.8) {
        vec3 ground=local;
        ground.xz-=Wake.xz*smoothstep(.24,2.58,d)*.78;
        ground.xz/=1.+.19*Wake.w;
        col+=force*outflow(ground,t,release)*glow(local.y*9.)*(1.-body);
        col+=ice*force*Wake.w*glow((d-.64-(1.-Wake.w)*2.6)*7.)*glow(local.y*12.)*(1.-body);
    }
    if(force>.001 && along>0. && abs(x)<2.9 && y>-1.5 && y<5.3) {
        float speed=sat(length(Wake.xyz));
        vec2 sideAxis=vec2(-toward.y,toward.x);
        float drift=dot(sideAxis,Lean.xz*clamp(y/height,0.,1.42)+Wake.xz*smoothstep(.1,2.7,y)*.78);
        float pulse=1.+.035*sin(t*.143)+.018*sin(t*.307);
        float foot=glow(d*1.9)*step(abs(local.y),.022);
        float crop=(1.-smoothstep(1.75,2.87,abs(x)))*smoothstep(-1.46,-.27,y)
                     *(1.-smoothstep(3.48,5.25,y));
        float gain=force*(.68+.32*height)*crop;
        float extent=(.62+.38*height)*pulse*(1.09+.09*sin(t*.24)+.14*release+.14*Wake.w-.09*speed);
        float center=dot(Actor.xyz+vec3(0,1,0),ray);
        vec3 light=vec3(0.);
        if(gain>.0001 && center>0.) {
            // Keep the region in front of the face transparent, including the portrait.
            for(int i=0;i<8;i++){
                float dist=center+(float(i)-3.5)*.286;
                if(dist<.04 || dist>farZ+.12) continue;
                vec3 p=ray*dist-Actor.xyz;
                float level=max(0.,p.y)/height;
                // Attach the lower edge to the stance. The turbulent tips lag behind
                // horizontally and stretch or compress with vertical motion.
                float history=smoothstep(.06,2.68,level);
                p.xz-=Lean.xz*min(1.42,level)+Wake.xz*history*.78;
                p.y-=Wake.y*history*.54;
                p.xz/=extent;
                p.y/=height*pulse*(1.07-.10*speed-.12*Wake.w);
                float front=1.-smoothstep(farZ-.12,farZ+.12,dist);
                float clearFace=1.-body*smoothstep(.45,1.33,p.y);
                float alpha=front*mix(1.,.32*clearFace,body)*smoothstep(.04,.43,dist);
                light+=current(p,t,release)*alpha;
                // Detached wisps ride a wider, slower helix and fade as they rise.
                float r=length(p.xz);
                if(p.y>.0 && p.y<3.92 && r<1.86) {
                    float h=p.y;
                    float sweep=h*.54-t*.058-Lean.w;
                    vec2 twist=mat2(cos(sweep),sin(sweep),-sin(sweep),cos(sweep))*p.xz;
                    float grain=noise(twist*4.+vec2(h*.86-t*.077,h*.67));
                    float crest=noise(twist*9.+vec2(grain*1.76,h*1.91-t*.156));
                    float field=.69*grain+.31*crest;
                    float plume=glow((r-.87-(field-.5)*.76)*4.8);
                    float steam=smoothstep(.41,.83,field)*plume;
                    float thread=glow((field-.62)*53.)*plume;
                    float cap=(1.-smoothstep(1.3,3.91,h+.59*r-1.1*(field-.5)))*smoothstep(0.,.27,h);
                    float curl=glow((r-.96-.32*sin(h*2.8-t*.31+grain))*8.);
                    light+=alpha*cap*(1.-smoothstep(1.4,1.86,r))*(vec3(.085,.48,1.)*steam*(.83+.74*curl)
                            +vec3(.47,.87,1.)*thread*.45);
                }
            }
        }
        float halo=glow((x-drift)*1.14)*smoothstep(-.16,.18,y)*(1.-smoothstep(1.21,3.,y/height));
        col*=1.-.75*foot*force;
        col=mix(col,vec3(.009,.018,.094),gain*vis*sat(light.b*.83)*.94);
        vec3 auraLight=light*vec3(.56,.47,.47);
        // Compress highlights before they clip to white around the head and hands.
        auraLight=auraLight/(1.+auraLight*vec3(.31,.17,.14));
        col+=gain*(auraLight+vec3(.064,.21,.51)*halo*vis);
        col+=ice*foot*force*.52*smoothstep(.21,.6,d);
        if(abs(local.y)<.024) {
            float vapor=flow(local.xz*vec2(4.,3.)+vec2(.05*t,.024*t));
            col+=force*ice*glow((d-.63)*5.)*(.09+.36*vapor);
        }
        if(State.w>.5 && (body>.0 || vis>.0) && abs(x)<1.5 && y<2.36){
            float edge=edging(body,1.6);
            float rim=edging(body,5.);
            col+=force*smoothstep(.04,.21,y)*(vec3(.86,.97,1.)*edge*.87+ice*rim*.34);
        }
    }
    if(State.y==1. || State.y==4.){
        bool small=State.y==4.;
        float radius=small?(Vector.w<0.?.069:.188)*(1.+Orb.w):max(.1,Orb.w);
        float z=dot(Orb.xyz,ray);
        vec3 plane=(ray*z-Orb.xyz)/radius;
        float r=length(plane);
        if(z>0. && z-radius<farZ && r<6.){
            float visible=smoothstep(-radius,0.,farZ-z);
            vec2 xy=tangent(plane,Orb.xyz);
            float a=atan(xy.y,xy.x+.00001);
            float flare=flow(vec2(a*12.+r*.83,r*.74-time*.048));
            float rays=pow(sat(1.37*flare),6.);
            vec3 hue=small?vec3(.09,.43,1.):vec3(.035,.85,.91);
            float edge=glow((r-.99)*4.);
            float light=glow((r-.97)*1.26);
            col+=hue*(.65*edge+.34*light+rays*light*.64)*visible;
            if(r<1. && z-radius*sqrt(1.-r*r)<farZ){
                vec3 n=plane-ray*sqrt(1.-r*r);
                vec3 plasma=sun(n,time,r);
                if(small) plasma=mix(vec3(.025,.23,1.),vec3(1.),sat(1.2-r*r+.75*(flare-.5)));
                col=plasma;
            }
            if(small) {
                float crossLight=glow(xy.y*22.)*glow(xy.x*.52)+glow(xy.x*29.)*glow(xy.y*.53);
                col+=vec3(.62,.93,1.)*visible*crossLight*(.63+Orb.w*.59);
            }
        }
        float spill=glow(length(world-Orb.xyz)/radius*(small?.25:1.15));
        col+=ice*spill*(small?.73:1.13);
    }
    if(impact>0.){
        float hit=max(0.,time-226.);
        float radius=1.+27.*(1.-exp(-hit*.17));
        vec3 center=Orb.xyz+vec3(0.,.14*hit,0.);
        float z=dot(center,ray);
        vec3 plane=(ray*z-center)/radius;
        vec2 xy=tangent(plane,center);
        float r=length(plane);
        if(z>0. && r<2.7){
            float visible=smoothstep(-radius*.5,0.,farZ-z+radius*sqrt(max(0.,1.-r*r)));
            float strength=impact*visible;
            float f=flow(xy*4.-vec2(0.,hit*.067));
            float g=flow(xy*13.+3.*f-hit*.064);
            float front=r+.34*(f-.5)+.14*(g-.5);
            float shock=glow((r-1.5)*21.);
            vec3 gas=mix(vec3(.035,.048,.36),vec3(.04,.88,1.),smoothstep(.28,.73,g));
            gas+=vec3(.42,.93,1.)*glow(18.*(g-.52));
            gas=mix(gas,vec3(1.,1.,.95),1.-smoothstep(.38,1.,front));
            float turbulence=flow(xy*6.+f+vec2(0.,-hit*.061));
            float crown=glow((front-.79)*4.);
            gas=mix(gas,vec3(.035,.065,.21),smoothstep(.38,.73,turbulence)*crown);
            gas+=vec3(.11,.62,1.)*glow((turbulence-.56)*31.)*crown;
            col=mix(col,gas,(1.-smoothstep(.95,1.01,front))*strength);
            col+=vec3(.08,.8,1.)*(glow((front-1.)*7.)+shock*.76)*strength;
            col+=vec3(.74,.96,1.)*strength*(glow((front-.98)*57.)+glow(xy.x*10.)+glow(xy.y*23.)*glow(xy.x*.73));
        }
        float waveDist=abs(length(world-Orb.xyz)-hit*1.6);
        col+=ice*impact*(glow(waveDist*.48)+.52*glow(length(world-Orb.xyz)*.04));
    }
    if(fire>0.) col=wave(col,ray,farZ,world,time);
    fragColor=vec4(col,1.);
}
