#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Unclip;
uniform vec4 Actor; // relative feet, instinct clock in real ticks
uniform vec4 Orb;   // relative source, radius
uniform vec4 State; // cast clock, kind, aura, depth available, plus .25 if impact frames are on
uniform vec4 Vector; // beam span or dodge direction, signed view mode or motion impulse. Sphere: w, then x after the hit, counts the ticks spent aiming
uniform vec4 Wake; // lagged displacement, landing impulse. In flight: where the flame points, minus how flat he lies
uniform vec4 Lean; // shoulder offset, spin angle. In flight: feet to head
in vec2 at;
out vec4 fragColor;

vec4 wake_,lean_;
float flat_=0.;
float actorMask(vec3 p);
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

// Straight facets with a short hold give the discharge a sharp, stepped silhouette.
float fracture(float x,float seed){
    float i=floor(x);
    return mix(hash(vec2(i,seed)),hash(vec2(i+1.,seed)),fract(x))-.5;
}

// Each lance has a different reach. Its angular width tapers to a sharp tip.
float lances(float angle,float radius,float count,float seed){
    float cell=angle*count/6.283185;
    vec2 key=vec2(mod(floor(cell),count),seed);
    float reach=.82+2.37*hash(key);
    float width=.038+.135*hash(key+7.);
    float offset=abs(fract(cell)-.21-.58*hash(key+4.));
    float edge=offset/width+radius/reach;
    float core=1.-smoothstep(.73,1.08,edge);
    float halo=glow(edge*1.4);
    return (core*.79+halo*.46)*(1.-smoothstep(.52,reach+.16,radius));
}

// The same light is compressed between the palms and released at the wavefront.
// Faceted spokes and electrical forks break up the edge.
vec3 kiLight(vec3 col,vec3 ray,float farZ,vec3 center,float radius,float time,
             float power,float intensity,bool collecting,bool silver){
    float z=dot(center,ray);
    if(z<=0. || z-1.7*radius>farZ || radius<.001) return col;
    vec3 v=(ray*z-center)/radius;
    float r=length(v);
    if(r>10.) return col;
    vec2 uv=tangent(v,center);
    float a=atan(uv.y,uv.x+.00001);
    float vis=smoothstep(-1.7,-.05,(farZ-z)/radius)*intensity;
    if(!collecting) vis*=1.-smoothstep(1.,5.2,r);
    vec3 deep=silver?vec3(.14,.23,.93):vec3(.025,.235,1.);
    vec3 cyan=silver?vec3(.37,.76,1.):vec3(.05,.81,1.);
    vec3 white=vec3(.85,.99,1.);
    float frame=floor(time*.68);
    float burst=exp(-fract(time*.16667)*5.);
    float fan=lances(a,r,19.,frame);
    float spear=lances(a+.23+time*.019,r*.63,12.,floor(time*.24));
    float seam=glow(uv.y*41.)*glow(uv.x*.26);
    float flare=(fan+1.4*spear)*(.74+.43*burst)*(.47+.62*power)*(collecting?.2:.12);
    float arc=0.;
    if(collecting){
        // Crawl along the surface in short broken runs, never past the wrists.
        if(r>.72 && r<1.8){
            float seed=floor(time*.35);
            float phase=fract(time*.35);
            float path=1.14+.29*fracture(uv.x*6.+uv.y*4.,seed)+.12*fracture(uv.y*14.-uv.x*11.,seed+4.);
            float gap=smoothstep(.39,.69,noise(uv*2.8+vec2(seed,phase*.72)));
            arc=gap*sin(phase*3.14159)*(glow((r-path)*59.)+.38*glow((r-path)*17.));
        }
        // Keep the palm gap readable even as the silver highlights stack.
        flare*=silver?.53:.76;
        float edge=r-.032*fan;
        vec3 core=mix(white*1.24,cyan,smoothstep(.42,1.04,edge));
        col=mix(col,core,vis*(1.-smoothstep(.67,1.31,edge)));
        col+=vis*(deep*.23*glow(r*.54)+cyan*(.36*glow(r*.93)+flare*.49)
                 +white*(.86*arc+.29*flare+.21*seam+.48*glow(r*1.28)));
        return col;
    }
    // Add a soft source to the existing column. An opaque disc would cut
    // through the beam and leave a dark annulus around the hands.
    float heat=glow(r*1.37);
    col+=vis*(white*(heat*1.38+.32*flare+.13*seam)+cyan*(.54*glow(r*.89)+.42*flare)
              +deep*.22*glow(r*.53));
    return col;
}

vec3 gatherWave(vec3 col,vec3 ray,float farZ,vec3 world,float time){
    bool first=Vector.w<0., silver=abs(Vector.w)>1.5;
    float p=Orb.w;
    float strength=smoothstep(0.,6.,time);
    // A short contraction before each swell, then a slower sustained pulse at full charge.
    float phase=fract(p*4.);
    float pulse=p<1.?exp(-phase*7.)-.58*smoothstep(.74,1.,phase):.32*sin(time*.48)+.12*sin(time*.87);
    float radius=(first?.084:.158)*(.29+.71*p)*(1.+.075*pulse)*(silver?.96:1.);
    vec3 hue=silver?vec3(.27,.46,1.):vec3(.03,.43,1.);
    float compress=Vector.x;
    radius*=1.-(first?-.35:.12)*compress;
    col*=1.-.04*compress;
    float d=length(world-Orb.xyz);
    float light=glow(d/(.55+1.4*p));
    float u=fract(time*.059);
    float band=glow((d-1.-(1.-u)*4.)*6.)*sin(3.14159*u);
    col+=hue*strength*((silver?1.:.42)*light*(.09+.18*p+.021*pulse)+.21*band*p);
    vec3 delta=ray*dot(ray,Orb.xyz)-Orb.xyz;
    vec2 uv=tangent(delta,Orb.xyz)/radius;
    float r=length(uv);
    if(r<8. && dot(ray,Orb.xyz)<farZ+radius){
        // Offset the intake strokes in time. Their pointed ends all meet at the palms.
        float sector=atan(uv.y,uv.x+.0001)*2.22817+.13*sin(r*.68+time*.124);
        float id=floor(sector);
        float u=fract(time*(.073+.05*hash(vec2(id,1.)))+hash(vec2(id,2.)));
        float tail=sat((r-.74-2.72*(1.-u))/(.62+.52*u));
        float stroke=glow((fract(sector)-.18-.64*hash(vec2(id,13.)))*19./(.16+tail));
        float packet=smoothstep(.12,.81,noise(vec2(id*.84,time*.073)));
        float intake=stroke*sin(tail*3.14159)*sin(u*3.14159)*(.09+.76*packet);
        col+=strength*(.3+.7*p)*(hue+vec3(.44,.64,.73))*intake*.81;
    }
    // A cross of light opens once the charge is full and breathes with the pulse.
    if(p>.62 && dot(ray,Orb.xyz)<farZ+radius){
        float star=smoothstep(.62,1.,p)*strength*(first?.34:.8)*(.82+.5*pulse);
        col+=star*(hue*.5+vec3(.5,.66,.72))*(glow(uv.x*17.)*glow(uv.y*.42)+.7*glow(uv.y*17.)*glow(uv.x*.3));
    }
    return kiLight(col,ray,farZ,Orb.xyz,radius,time,p,strength,true,silver);
}

// Vector.w packs the exit fraction after the signed view / variant code.
float waveExit(){return sat(fract(abs(Vector.w))*2.5);}

// Several overlapping dust lobes, advected independently in world space.
// Near and far shells diverge as the impulse travels across the ground.
vec3 pressureDust(vec3 col,vec3 ray,float farZ,vec3 center,float age,float reach,float strength,vec3 tint){
    if(age<=0. || age>=24. || strength<.001) return col;
    float front=1.-exp(-age*.14);
    float span=reach*(.13+.87*front);
    float z=dot(center,ray);
    if(z < -span || length(ray*max(0.,z)-center)>span*1.74) return col;
    // Find the two densest overlapping lobes before paying for turbulence.
    // Evaluate the material once per visible pixel, independent of lobe count.
    float density=0., second=0.;
    for(int i=0;i<8;i++){
        float j=float(i);
        float seed=hash(vec2(7.,j));
        float a=2.399963*j+.32*seed;
        float t=max(0.,age-2.3*seed);
        float u=1.-exp(-t*(.12+.08*seed));
        float size=reach*(.078+.213*u)*(.69+.61*hash(vec2(j,9.)));
        vec3 hub=center+vec3(cos(a),0.,sin(a))*reach*(.11+(.44+.3*seed)*u);
        hub.y+=size*(.17+(.49+seed)*t*.065);
        float depth=dot(ray,hub);
        if(depth<=.15 || depth>farZ+size) continue;
        vec3 q=(ray*depth-hub)/size;
        q.y*=1.38;
        float mask=sat(1.-.47*dot(q,q))*smoothstep(-1.,.04,(farZ-depth)/size);
        mask*=smoothstep(.25,1.85,depth/size)*smoothstep(0.,2.,t)*(1.-smoothstep(6.+seed*5.,18.+seed*5.,age));
        second=max(second,min(mask,density));
        density=max(density,mask);
    }
    if(density<.012) return col;
    vec3 local=(ray*z-center)/span;
    vec2 uv=vec2(dot(local.xz,normalize(vec2(-center.z,center.x)+.0001)),local.y);
    float dust=flow(uv*5.6+vec2(age*.033,-age*.086));
    float detail=noise(uv*18.+dust*3.+age*.057);
    float edge=density+.23*second+.77*(dust-.55)+.3*(detail-.5);
    float veil=smoothstep(.09,.84,edge)*smoothstep(.012,.42,density);
    float rim=glow((edge-.46)*8.);
    vec3 gas=mix(vec3(.072,.084,.12),vec3(.47,.54,.62),dust*.63+detail*.37);
    gas+=mix(vec3(.68,.79,.91),tint,.44)*(rim*.62+.21*detail);
    return mix(col,gas,strength*veil);
}

// First hit on a cone around the beam: depth along the ray, distance down the axis, normal.
bool tube(vec3 ray,vec3 source,vec3 axis,float base,float slope,out float t,out float s,out vec3 n){
    float along=dot(ray,axis), from=-dot(source,axis), r=base+slope*from;
    vec3 o=-source-axis*from, d=ray-axis*along;
    float a=dot(d,d)-slope*slope*along*along, b=dot(o,d)-slope*along*r, c=dot(o,o)-r*r, k=b*b-a*c;
    t=0.; s=0.; n=axis;
    if(k<0. || abs(a)<1e-7) return false;
    float root=sqrt(k), t0=(-b-root)/a, t1=(-b+root)/a;
    t=min(t0,t1); if(t<0. || r+slope*along*t<0. || from+along*t<0.) t=max(t0,t1);
    s=from+along*t;
    if(t<0. || s<0. || base+slope*s<0.) return false;
    n=normalize(o+d*t+vec3(1e-7));
    return true;
}

// Where the beam is born: a small soft ball of white heat inside a wide ball of blue light with a violet rim. No points.
vec3 bulb(vec3 col,vec3 ray,float farZ,vec3 center,float radius,float time,float power,vec3 light,float person){
    float z=dot(center,ray);
    if(z<=0. || power<.01) return col;
    // A lens pressed against the caster by a wall must still see past the ball.
    radius=min(radius,.2*length(center));
    vec3 v=(ray*z-center)/radius;
    float r=length(v);
    if(r>2.6) return col;
    vec2 uv=tangent(v,center);
    float roll=noise(uv*1.9+vec2(time*.17,-time*.11)), curl=noise(uv*4.3+roll*2.4-vec2(time*.21,time*.33));
    float vis=power*smoothstep(-.55,.05,(farZ-z)/radius), open=1.-.62*person;
    // The rim breathes a little, or it reads as a painted circle.
    float shell=r+.16*(roll-.5);
    col=mix(col,vec3(.17,.13,.92),vis*open*.72*(1.-smoothstep(1.02,1.72,shell))*(1.-.9*smoothstep(.3,.6,col.g-col.r)));
    col+=vis*open*vec3(.05,.07,.42)*glow(shell*1.2)*(1.-smoothstep(1.6,2.6,r));
    vec3 blue=mix(light*vec3(.55,.72,.96),light+vec3(.06,.1,.02),smoothstep(.25,.75,.6*roll+.4*curl));
    col=mix(col,blue,vis*open*.9*(1.-smoothstep(.74,1.2,shell)));
    float heat=r+.13*(curl-.5)+.05*sin(time*2.3);
    col=mix(col,light*.55+vec3(.5,.58,.52),vis*.85*(1.-smoothstep(.30,.72,heat)));
    return mix(col,vec3(1.1,1.14,1.06),vis*(1.-smoothstep(.27,.46,heat)));
}

// Hoops of pressure slide off the source and widen along the beam, one behind the other.
vec3 collars(vec3 col,vec3 ray,float farZ,vec3 source,vec3 axis,float base,float slope,float time,float power,vec3 light){
    float proj=dot(ray,axis);
    if(power<.01 || abs(proj)<.02) return col;
    float o=dot(source,ray), near=max(0.,(o*proj-dot(source,axis))/max(.0001,1.-proj*proj)), middle=dot(source+axis*near,ray);
    float miss=length(ray*middle-source-axis*near);
    for(int i=0;i<4;i++){
        float k=float(i), run=(time-2.)*.085-k*.25, u=fract(run);
        if(run<0.) continue;
        float s=.3+5.2*u*(.45+.55*u);
        vec3 hub=source+axis*s;
        float dist=dot(hub,axis)/proj, thick=.03+.05*u;
        if(dist<.9 || dist>farZ || (dist>middle && miss<(base+slope*near)*1.05)) continue;
        vec3 p=ray*dist-hub;
        float turn=fract(atan(dot(p,cross(axis,vec3(0.,1.,0.))),p.y+.0001)*.159155*(mod(k,2.)*2.-1.)-time*.05+k*.37+floor(run)*.21);
        float arc=.25+.75*smoothstep(.1,.85,turn)*(1.-smoothstep(.93,1.,turn));
        float off=abs(length(p)-1.18*(base+slope*s)-.28-.55*u)*max(abs(proj),.2);
        float fill=power*smoothstep(0.,.1,u)*(1.-smoothstep(.5,1.,u))*arc;
        thick=thick*arc+.0018*dist;
        col+=light*.4*fill*exp(-off/(thick*2.4));
        col=mix(col,light*.8+.12,fill*(1.-smoothstep(thick*.5,thick*1.3,off)));
        col=mix(col,vec3(.94,1.05,1.1),fill*(1.-smoothstep(thick*.12,thick*.7,off)));
    }
    return col;
}

// What is left of the dying column at distance s. Noise wears it through, so the pieces differ in length, thickness and moment,
// and end in points. They stretch with distance, or the far end turns into a dotted line. The part near the hands goes first.
float scrap(float s,float e){
    float w=log(1.+.09*s)*6.4-e*2.4;
    float left=.62*noise(vec2(w,3.))+.38*noise(vec2(w*2.7,9.));
    float worn=mix(.02,.70,smoothstep(.34,1.,e))+.16*(1.-smoothstep(0.,16.,s))*smoothstep(.4,.8,e);
    return mix(1.,smoothstep(0.,.32,left-worn),smoothstep(.3,.46,e));
}

vec3 wave(vec3 col,vec3 ray,float farZ,vec3 world,float time){
    float scale=Orb.w, len=length(Vector.xyz);
    if(scale<.001) return col;
    bool first=Vector.w<0., silver=abs(Vector.w)>1.5;
    vec3 deep=silver?vec3(.13,.13,.64):vec3(.008,.073,.74);
    vec3 light=silver?vec3(.38,.72,1.):vec3(.028,.74,1.);
    vec3 white=vec3(.87,.98,1.);
    float struck=1.-smoothstep(silver?238.:158.,silver?240.:160.,len);
    float endPhase=waveExit();
    // The end: the column thins to a wire, blinks, then falls into pieces. What it lit goes dark while it thins.
    float tailPhase=smoothstep(.05,.5,endPhase);
    float gain=sat(scale*1.55)*(1.-smoothstep(.2,.62,endPhase));
    float thin=mix(1.,first?.2:.15,smoothstep(0.,.46,endPhase));
    float beat=floor(time*.85);
    // It gutters like a lamp losing power: hard dark beats between bright ones, further apart towards the end.
    float blink=endPhase<.2?1.:mix(.16,1.35,step(.3+.25*endPhase,hash(vec2(beat,5.)))*.75+.25*step(.5,fract(time*1.7)));
    float kick=1.-smoothstep(3.,11.,time);
    float base=first?.23:.4;
    float slope=first?(silver?.06:.042):silver?.17:.075;
    float broad=scale*(first?.5:silver?.62:.45);
    vec3 axis=Vector.xyz/max(.0001,len);
    float proj=dot(ray,axis);
    float blast=exp(-max(0.,time-2.)*.38);
    // Keep the pressure low and out to the flanks. Leave the caster silhouette clear.
    float footDepth=dot(ray,Actor.xyz);
    float gap=length(ray*footDepth-Actor.xyz);
    float footMask=first?smoothstep(.02,.38,-ray.y):smoothstep(.39,1.58,gap);
    float flank=dot(cross(axis,vec3(0.,1.,0.)),ray);
    float lag=smoothstep(-.23,.22,flank);
    float residue=.18*(1.-smoothstep(10.+lag*3.,18.+lag*2.,time));
    float dustWeight=footMask*(first?.19*(1.-smoothstep(6.,13.,time)):
            .29*(1.-smoothstep(6.,13.,time))+residue);
    col=pressureDust(col,ray,farZ,Actor.xyz,time-2.,5.4,dustWeight*gain,light);
    col*=1.-.27*blast;
    float oz=dot(Orb.xyz,ray);
    // Minimise squared ray distance divided by the squared local stream radius.
    // The throat opens as a cone, then meets a constant-radius column.
    float A=max(.000001,1.-proj*proj);
    float B=dot(Orb.xyz,axis)-oz*proj;
    float C=max(0.,dot(Orb.xyz,Orb.xyz)-oz*oz);
    float neck=clamp((broad-base)/slope,0.,len);
    float s=(slope*C-base*B)/max(.000001,base*A-slope*B);
    // Past the shoulder this section is pinned to one point, and anything drawn by distance closes into a glass ball.
    float free=-B/A>neck?1.:1.-smoothstep(0.,.3*neck,s-neck);
    s=clamp(s,0.,neck);
    if (-B/A>neck) s=min(-B/A,len);
    vec3 point=Orb.xyz+axis*s;
    float z=dot(point,ray);
    float radius=min(broad,base+slope*s);
    // Ease the shoulder of the column without animating its silhouette.
    float shoulder=1.-smoothstep(0.,.37,abs(s-neck)/max(.01,neck));
    radius*=1.-.073*shoulder;
    // A lens looking back at the caster stands inside the stream. Thin it there, or the screen is half white.
    if(!first){
        float beside=-dot(Orb.xyz,axis);
        radius=min(radius,max(.1,.62*length(Orb.xyz+axis*beside))+.3*abs(s-beside));
    }
    float d=length(ray*z-point)/radius;
    float piece=1.;
    if(endPhase>0.){
        float rest=scrap(s,endPhase);
        piece=smoothstep(0.,.3,rest);
        d/=max(.012,thin*(.2+.8*rest));
    }
    float terrain=length(world-Orb.xyz-axis*clamp(dot(world-Orb.xyz,axis),0.,len));
    float radialDistance=length(world-Orb.xyz);
    float pressure=glow((radialDistance-max(0.,time-2.)*1.37)*3.6);
    if(kick>.01 && radialDistance<11.){
        float wind=noise((world.xz-Actor.xz)*1.72);
        pressure*=.25+.96*smoothstep(.19,.73,wind);
    }
    float trail=clamp(dot(world-Orb.xyz,axis),0.,len);
    if(terrain<scale*2.9 && trail>.2 && trail<len && abs(world.y-Actor.y)<.6){
        float side=dot(world-Orb.xyz,cross(axis,vec3(0.,1.,0.)));
        vec2 channel=vec2(trail*.76-time*.57,side*1.37-time*.11);
        float grit=noise(channel);
        float breaks=smoothstep(.42,.84,noise(channel*.47+grit*.58));
        float shear=glow((terrain-scale*.81-1.23*grit)*4.6);
        float strength=(first?.34:.77)*(1.-.63*smoothstep(5.,12.,time));
        col+=gain*(1.-tailPhase)*(silver?1.:.4)*light*strength*breaks*shear*smoothstep(.2,2.6,trail);
    }
    float shadeCaster=1.-.72*(1.-smoothstep(.44,.91,length((world-Actor.xyz).xz)));
    col+=gain*(1.-tailPhase)*shadeCaster*light*(glow(terrain/(1.+.53*scale))*(silver?.48:.3)+pressure*kick*.69);
    // The beam lights the crest that hides it. A hard depth cut turned the ridge into a wall of glass.
    if(!first){
        // Fixed lamps along the axis. The nearest spot to a ray jumps past the vanishing point and drew an arc on the sand.
        vec3 spill=vec3(0.);
        for(int i=0;i<10;i++){
            float at=min(len,4.*pow(1.38,float(i)));
            vec3 spot=Orb.xyz+axis*at;
            float zSpot=dot(spot,ray), over=zSpot-farZ;
            if(zSpot>0. && over>0.){
                float halo=length(ray*zSpot-spot)/(scale*.62);
                float power=1.7/(1.+.03*over)*(1.-smoothstep(40.,90.,over))*smoothstep(0.,2.,over)*(1.-smoothstep(.6,3.,halo));
                spill+=(silver?.13:.42)*power*(light*.6*glow(halo*.6)+white*(.55+.9*glow(over*.55))*glow(halo*1.7));
            }
            if(at>=len) break;
        }
        col+=min(spill,vec3(1.45))*gain*(1.-tailPhase)*smoothstep(.5,1.1,length((world-Actor.xyz).xz));
    }
    float shown=sat(scale*1.55)*blink*piece*(1.-smoothstep(.9,1.,endPhase));
    if(!first && z>0. && z-radius<farZ && d<3.6){
        // Taper from the closest axial section. Using the offset surface instead
        // can fold the silhouette back on itself at oblique viewing angles.
        float flight=1.-smoothstep(4.,6.3,time);
        if(flight>.001){
            float tipDist=(len-s)/max(.1,radius);
            d/=mix(1.,.62+.38*smoothstep(0.,2.6,tipDist),flight);
        }
        float vis=shown*smoothstep(-radius,0.,farZ-z);
        float torn=noise(vec2(d*3.1+time*.23,dot(ray*z-point,vec3(1.7,2.9,1.3))/radius-time*.4));
        vis*=1.-struck*smoothstep(4.,6.,time)*smoothstep(-1.5*radius,0.,s-len+radius*(.2+.9*torn*d));
        // Entrained air streams outwards and trails behind the driven core.
        if(d>.83){
            vec2 radial=tangent(ray*z-point,axis);
            float side=smoothstep(-.92,.92,radial.y);
            float airPos=clamp(-B/A,0.,len);
            float slip=airPos-.91*time;
            vec2 q=vec2(.33*slip,2.32*d-time*.097+side*3.);
            float gust=flow(q);
            float torn=flow(q*2.4+gust*1.6);
            float h=d-1.09-(gust-.38)*1.32-(torn-.5)*.42;
            float veil=glow(h*3.9)*smoothstep(.32,.72,torn);
            float edge=glow((h-.11)*22.)*smoothstep(.38,.7,gust);
            float drift=smoothstep(.82,1.11,d)*(1.-smoothstep(1.47,2.06,d));
            drift*=smoothstep(0.,1.45,airPos)*smoothstep(0.,3.4,len-airPos);
            // No air wraps around the end cap. It drew a glass bubble at the strike.
            drift*=free*smoothstep(0.,2.4*radius,len-s);
            // The wide column nearly swallows the lens, and distant air then closes into a ring around its end.
            // Without the aura the beam stays clean. The burning air belongs to the awakened one.
            drift*=silver?1.15*(1.-smoothstep(9.,34.,airPos)):.07;
            vec3 mist=light*veil*.68+white*(edge*.56+veil*.37);
            // Scatter incident light on the near side of the plume, independently of the background.
            float opacity=vis*drift*min(.98,.32+veil*.92+edge*.51);
            col=mix(col,vec3(.048,.102,.23),opacity);
            col+=vis*drift*mist;
        }
        // Pulses move down a continuous hot column.
        float age=max(0.,time-2.);
        float progress=fract(age/7.+.053*sin(age*.54));
        float track=s/min(32.,max(.01,len));
        float v=1.42*progress-track;
        float head=smoothstep(-.03,.018,v)*(1.-smoothstep(.018,.28,v));
        float launch=1.-smoothstep(3.,7.,time);
        float slip=s-time*1.27;
        float ripple=noise(vec2(slip*.49,time*.13))-.5;
        float width=.35+.089*head+(silver?.03:.106)*launch+.048*ripple;
        float x=d/(1.+.104*ripple);
        // Fibres racing down the column. They tear the hot core into moving strands.
        vec2 around=normalize(tangent(ray*z-point,axis)+vec2(.00001));
        float fibre=noise(vec2(around.x*2.7+around.y*1.9+7.,s*.31-time*1.45));
        float fine=noise(vec2(around.y*6.1-around.x*4.3,s*.93-time*2.6));
        x+=(silver?1.:.45)*(.3*(fibre-.5)+.13*(fine-.5))*smoothstep(.12,.55,d)*smoothstep(0.,1.2,s);
        // The core drives right into the wall. Without this the far end closes like a glass dome.
        float ram=struck*smoothstep(len-2.6*radius,len-.3*radius,s)*smoothstep(4.,6.,time);
        width+=.47*ram;
        float hot=1.-smoothstep(width-.05,width+.29,x);
        // White heat only gathers some way out, with a torn front. Up to there the beam is clear blue light.
        float gather=first?1.:smoothstep(.9,3.4,s+2.6*(fibre-.5)+1.2*(fine-.5)+.6*sin(time*.9));
        hot*=gather;
        float dash=smoothstep(.63,.76,noise(vec2(around.y*d*8.+5.,s*.23-time*1.1)))*hot*smoothstep(3.,6.,s);
        vec3 body=mix(mix(light,light*vec3(.6,.86,1.),smoothstep(.1,.6,fibre)*(1.-gather)),white*(silver?1.04:1.15),hot*(1.-.4*dash));
        body=mix(body,deep+.21*light,smoothstep(.49,1.15,x));
        col=mix(col,body,vis*(1.-smoothstep(.69,1.19,x)));
        col+=vis*(1.-.7*ram)*(deep*.37+light*.28)*glow((x-.69)*2.4);
        // A short fork rides each pressure pulse instead of tracing the full beam.
        if(s>base && d>.61 && d<1.48){
            float seed=floor(age*.43)+step(0.,tangent(ray*z-point,axis).x)*37.;
            float path=.96+.33*fracture(s*1.6,seed)+.15*fracture(s*5.3,seed+7.);
            float flicker=sin(fract(age*.43)*3.14159)*smoothstep(.46,.72,noise(vec2(.65*slip,seed)));
            col+=vis*free*(silver?1.:.3)*white*flicker*smoothstep(base,base*5.,s)*(glow((d-path)*51.)+.32*glow((d-path)*13.));
        }
        // Rings on the far part of a wide column stack up around its end.
        float close=free*(silver?1.-smoothstep(6.,22.,s):.35*(1.-smoothstep(26.,60.,s)));
        // Torn, or each pulse draws a perfect hoop around the column.
        float shred=noise(around*1.9+vec2(floor(age/7.+.053*sin(age*.54))*3.7,time*.05));
        close*=smoothstep(.36,.62,shred);
        float crest=1.+1.84*max(0.,v)+.5*(shred-.5);
        float taper=smoothstep(-.02,.018,v)*(1.-smoothstep(.06,.32,v));
        float slash=glow((d-crest)*24.)*taper;
        float echo=glow((d-crest+.2)*48.)*head;
        float shock=glow((d-crest)*6.)*head;
        col+=vis*close*(1.-ram)*(white*(slash+echo*.76)+light*shock)*smoothstep(0.,.08,track);
    }
    if(first){
        // Two nested walls with their own currents. Parallax between them is what makes the beam a solid.
        float t, along; vec3 n;
        col=bulb(col,ray,farZ,Orb.xyz,base*(1.3+.3*kick)*(.25+.75*thin),time,sat(scale*1.55)*(1.-smoothstep(.5,1.,tailPhase)),light,0.);
        float aura=0.;
        if(z>0. && z-radius<farZ) aura=shown*thin*smoothstep(0.,.5,s)*glow(max(0.,d-.8)*1.9)*(1.-smoothstep(2.2,4.2,d));
        col+=aura*(deep*.55+light*.22);
        for(int i=0;i<2;i++){
            float size=i==0?1.:.6;
            float swell=thin*size*(i==0?1.:1.+.05*sin(time*1.7));
            if(!tube(ray,Orb.xyz,axis,base*swell,slope*swell,t,along,n) || along>len || t>farZ) continue;
            float facing=sat(-dot(n,ray)/max(.02,sqrt(max(0.,1.-proj*proj))));
            vec2 around=tangent(n,axis);
            float turn=atan(around.y,around.x+.00001);
            // Bands stay a readable size all the way to the vanishing point.
            float far=log(along+.5);
            float ropes=noise(around*2.6+vec2(far*3.4-time*.5,7.*size));
            float coil=.5+.5*sin(turn*2.+far*8.5-time*1.05+3.*size+1.6*ropes);
            float grain=noise(vec2(turn*3.8+far*2.,far*6.-time*.9))*(1.-smoothstep(2.6,3.14,abs(turn)));
            float ring=glow((fract(far*.55-time*.085)-.5)*9.);
            float cell=1.;
            cell=smoothstep(0.,.3,scrap(along,endPhase));
            float vis=sat(scale*1.55)*blink*cell*(1.-smoothstep(.9,1.,endPhase))*(1.-smoothstep(len*.94,len,along)*struck*.4);
            float rim=1.-facing;
            if(i==0){
                float skin=.3+.5*rim*rim+.3*coil*(.4+.6*ropes)+.35*ring;
                vec3 tone=mix(light,deep,sat(.2+1.05*rim-.6*coil*ropes));
                col=mix(col,tone,vis*sat(skin+.12*grain));
                col+=vis*(light*(.3*ring+.36*coil*ropes)+white*.5*pow(rim,5.));
            }else{
                vec3 tone=mix(white*1.12,light*1.05,sat(.15+.95*rim*rim-.3*coil+.35*(.5-ropes)));
                col=mix(col,tone,vis*(1.-.35*smoothstep(.75,1.,rim)));
                col+=vis*white*(.35*ring+.2*coil*ropes)*facing;
            }
        }
        // The mouth is an open disc of heat, brightest off the rim.
        float gate=dot(Orb.xyz,axis)/max(.05,proj);
        float mouth=length(ray*gate-Orb.xyz)/(base*thin);
        if(gate>0. && gate<farZ && mouth<1.)
            col=mix(col,mix(white*1.14,light,smoothstep(.62,1.,mouth)),shown*(1.-smoothstep(.36,.5,endPhase))*(.55+.4*glow(mouth*1.3)));
        // The outer wall was drawn first, so lay its lit edge over the core again.
        if(tube(ray,Orb.xyz,axis,base*thin,slope*thin,t,along,n) && along<len && t<farZ){
            vec2 around=tangent(n,axis);
            float far=log(along+.5), turn=atan(around.y,around.x+.00001);
            float ropes=noise(around*2.6+vec2(far*3.4-time*.5,7.));
            float coil=pow(.5+.5*sin(turn*2.+far*8.5-time*1.05+3.+1.6*ropes),4.);
            float ring=glow((fract(far*.55-time*.085)-.5)*13.);
            col=mix(col,light,shown*(1.-smoothstep(.44,.5,endPhase))*sat(.42*coil*ropes+.3*ring));
        }
    }
    // A bore can already extend beyond its near lip. Shade the visible
    // surface inside the cone, never the sky or an unrelated foreground wall.
    float bore=min(broad,base+slope*trail);
    if(trail>.55 && terrain<1.75*bore && farZ<z+radius && State.w>.5){
        float radial=terrain/max(.01,bore);
        float grain=noise((world.xz+world.y*.63)*1.4-time*.071);
        float heat=1.-smoothstep(.22,.91,radial+.17*(grain-.5));
        float splash=glow((radial-.82+.45*(grain-.5))*3.);
        float lit=gain*(1.-tailPhase)*smoothstep(.55,1.46,trail)*(1.-smoothstep(.75,1.75,radial+.35*(grain-.5)));
        col=mix(col,white,heat*lit);
        col+=lit*(light*.72*splash+deep*.61*glow(radial*.84));
    }
    vec3 foreground=col;
    vec3 tip=Orb.xyz+Vector.xyz;
    float hit=struck;
    float cap=min(scale*(silver?.81:1.21),len*(first?.102:.158));
    // From the eye a far strike is a few pixels behind the beam. Hold it at a size that can be seen.
    if(first) cap=max(cap,min(len*.055,9.));
    if(len>1.){
        float pulse=.84+.12*exp(-fract(time*.2)*6.)+.44*smoothstep(.29,.77,endPhase);
        // Let the contact flare spill over the struck surface, including sloped terrain.
        float depth=dot(tip,ray);
        // Allow light on the actual receiving surface while blocking nearer silhouettes.
        float dist=length(world-tip)/max(.1,cap);
        float occlusion=max(1.-smoothstep(.0,3.2,dist),smoothstep(-.21*cap,-.01*cap,farZ-depth));
        float contact=hit*gain*smoothstep(4.,7.,time)*(silver?.58:.95)*occlusion;
        if(contact>.01){
            float age=mod(time-4.,21.);
            // Backscatter toward the source so a wall doesn't bisect the plume.
            vec3 vent=tip-axis*min(len*.14,cap*1.33)*smoothstep(0.,6.,age);
            col=pressureDust(col,ray,farZ,vent,age,cap*2.12,.77*contact,light);
        }
        if(contact>.0 && dist<4.){
            float u=endPhase>.33?(endPhase-.33)/.67:fract((time-4.)*.092);
            float w=dist;
            float wash=glow(w*1.14);
            float scuff=noise((world-tip).xz*.92+time*.032);
            float front=glow((w-.69-u*2.67-.1*scuff)*29.)*(1.-u)*smoothstep(.14,.65,scuff);
            col+=contact*(deep*(wash+front)+light*(.56*wash+.55*front)+white*(.54*front+glow(w*1.85)));
        }
        // Light scattered by the dust clears the ridge even when the strike itself is behind it.
        float tipZ=dot(tip,ray);
        if(hit>.0 && tipZ>0. && !first){
            vec3 off=ray*tipZ-tip;
            float body=length(off*vec3(1.,.72,1.))/max(.4,cap*2.3);
            float plume=flow(vec2(dot(off.xz,normalize(vec2(-tip.z,tip.x)+.0001)),off.y-time*.11)/max(.4,cap)*1.3);
            float shine=hit*gain*smoothstep(4.,8.,time)*smoothstep(-6.*cap,0.,farZ-tipZ+3.*cap)*(1.-smoothstep(.9,2.6,body));
            col+=shine*(light*.95*glow(body*2.1)*(.35+1.2*plume)+white*.55*glow(body*4.4));
        }
        // A short, hard outward impulse followed by a low billowing contact cloud.
        float punch=max(0.,time-4.4);
        if(contact>.01 && punch<12.){
            float shockRadius=.27+2.92*(1.-exp(-punch*.27));
            float grain=noise((world-tip).xy*1.3+(world-tip).z*.82);
            float edge=glow((dist-shockRadius+.13*(grain-.5))*17.)*smoothstep(.13,.62,grain);
            col+=(first?.3:1.)*contact*mix(white,light,.4)*edge*(1.-smoothstep(2.,12.,punch));
        }
        // The leading edge has a hot point. Reserve broad illumination for contact.
        if(contact>.01){
            // No orb here: its rim closed the end of the beam like a marble.
            float r=length(ray*dot(tip,ray)-tip)/max(.01,cap*pulse);
            col+=contact*(white*.7*glow(r*3.1)+light*.3*glow(r*1.6))*(1.-smoothstep(1.4,3.,r));
        }
        float zHit=dot(tip,ray);
        if(!first && time<6.3 && zHit>0. && zHit-cap<farZ){
            float r=length(ray*zHit-tip)/max(.01,cap);
            float flash=(1.-smoothstep(4.,6.3,time))*occlusion*(silver?.65:1.);
            col+=flash*(white*glow(r*2.4)*1.44+light*glow(r*1.49)*.83);
        }
        // The burst faces the caster, so it stays readable over a ridge just in front of the strike.
        float near=first?contact:hit*gain*smoothstep(4.,7.,time)*(silver?.6:1.);
        if(near>.0 && zHit>0. && zHit-(first?2.:6.)*cap<farZ && cap>.01){
            vec3 plane=(ray*zHit-tip)/cap;
            float r=length(plane);
            if(r<3.2){
                vec2 xy=tangent(plane,tip);
                float a=atan(xy.y,xy.x+.00001);
                float spikes=lances(a,r,21.,floor(time*.4));
                float rays=lances(a+.8,r*.75,11.,floor(time*.26));
                float vis=(first?smoothstep(-1.7,.0,(farZ-zHit)/cap):smoothstep(-6.,-2.5,(farZ-zHit)/cap))*near;
                float decay=(1.-smoothstep(.9,3.2,r))*(silver?.59:.83);
                col+=vis*decay*(white*(.49*spikes+.22*rays+.6*glow(r*1.65))+light*(.51*glow(r*1.27)+.23*rays));
            }
        }
    }
    // Roll off overlapping glows while preserving the white axis and the skin.
    if(silver && len>1. && cap>.01){
        float zHit=dot(tip,ray);
        float r=length(ray*zHit-tip)/cap;
        float core=1.-smoothstep(.03,.38,d);
        float region=(1.-.84*core)*smoothstep(.09,.67,r)*(1.-smoothstep(1.25,2.61,r));
        region*=smoothstep(-cap,0.,farZ-zHit)*smoothstep(0.,cap,zHit);
        vec3 excess=max(col-vec3(.59,.72,.94),vec3(0.));
        vec3 silverLight=col-excess+excess/(1.+excess*vec3(4.4,3.9,.52));
        col=mix(col,silverLight,region*gain);
    }
    // Keep the distant impact behind the visible beam, including the first-person throat.
    float cover=(1.-smoothstep(.53,1.16,d))*smoothstep(.0,.18,1.-s/max(.001,len));
    cover*=smoothstep(-radius,0.,farZ-z)*smoothstep(0.,.05,z)*gain;
    col=mix(col,foreground,cover*(1.-smoothstep(.0,.25,tailPhase)));
    float lit=1.-smoothstep(.5,1.,tailPhase);
    col=kiLight(col,ray,farZ,Orb.xyz,(first?.045:.3)*(1.06+.43*kick+(first?1.5:.3)*(1.-smoothstep(2.,5.5,time))),time,kick,gain*lit*(first?.55:1.),false,silver);
    if(!first) col=bulb(col,ray,farZ,Orb.xyz+axis*.18,(silver?1.02:.88)*(1.+.22*kick)*(.25+.75*thin)*(1.+.03*sin(time*1.7)),time,sat(scale*1.55)*lit,light,actorMask(world-Actor.xyz));
    if(!first) col=collars(col,ray,farZ,Orb.xyz,axis,min(base,broad)*thin,slope*thin,time,sat(scale*1.55)*lit,light);
    // Limit summed radiance only around the silver discharge. Preserve a slender hot spine.
    if(silver && gain>.001){
        float toCore=length(ray*oz-Orb.xyz)/base;
        float halo=1.-smoothstep(1.,3.4,min(d,toCore));
        float spine=1.-smoothstep(.09,.33,d);
        float weight=gain*halo*(.42+.52*kick)*(1.-.8*spine);
        vec3 excess=max(col-vec3(.48,.63,.86),vec3(0.));
        col+=weight*(excess/(1.+excess*vec3(3.1,3.4,5.))-excess);
        // Carry a narrow highlight through the last section of the column.
        float bridge=smoothstep(.67,.92,s/max(.01,len))*smoothstep(-radius,0.,farZ-z);
        bridge*=gain*(1.-smoothstep(.71,1.,tailPhase))*smoothstep(0.,.3,z);
        col+=white*bridge*glow(d*5.2)*.37;
    }
    return col;
}

// Integrate a rising column around the body. Each sample uses the same world-space
// current so the front wisps and the crown flow into one another as the camera moves.
vec3 current(vec3 p,float t,float wake) {
    float h=p.y;
    if(h<-.05 || h>3.4) return vec3(0.);
    float u=sat(h/2.7);
    float play=smoothstep(157.,193.,t);
    float rise=h*1.34-t*(.109+.031*play);
    vec2 drift=vec2(sin(3.7*h-t*.18),cos(3.2*h-t*.15));
    p.xz-=drift*(.018+.098*u*u);
    float a=.39*h-t*.036-lean_.w;
    vec2 q=mat2(cos(a),sin(a),-sin(a),cos(a))*p.xz;
    float r=length(q);
    if(r>1.22) return vec3(0.);
    float eddy=noise(q*3.+vec2(rise,-rise*.46));
    float f=flow(q*6.1+vec2(eddy*1.7,rise));
    float grain=noise(q*15.+vec2(rise,eddy*4.));
    float radius=.53+.09*(1.-smoothstep(.0,.81,h))-.22*smoothstep(1.27,2.83,h);
    radius+=play*(.15+.16*sin(h*3.-t*.14+eddy*3.));
    float d=r-radius-.38*(f-.5)-.2*(eddy-.5);
    float cap=(1.-smoothstep(1.79,2.81,h+.28*r-1.13*(f-.43)))*smoothstep(.0,.24,h)*(1.-smoothstep(1.,1.22,r));
    // Break the surface into narrow upcurrents with independent, intermittent crests.
    float strand=noise(q*10.+vec2(.48*rise,eddy*.86));
    // Narrow, independently rising tips. The taper eats into the sides
    // above the shoulders rather than clipping every strand at the same height.
    float plume=noise(q*7.+drift*.27+vec2(.28*rise,.62*rise));
    float crest=1.17+1.96*plume+.61*eddy-.87*r;
    float point=smoothstep(.0,.45,crest-h);
    float tip=smoothstep(.21,.65,plume-.19*u)*point;
    cap*=mix(1.,.29+1.32*tip,play);
    float gap=.21+.79*smoothstep(.28,.63,strand);
    gap*=mix(1.,.29+.93*smoothstep(.3,.72,eddy),play);
    float filament=glow((strand-.63)*32.)*glow(d*7.)*smoothstep(.11,.58,h);
    float heat=glow(d*9.)*(.11+.89*smoothstep(.33,.72,f));
    float veil=(1.-smoothstep(-.29,.14,d))*(.15+.38*eddy);
    float edge=glow((d+.036)*37.)*smoothstep(.28,.59,grain);
    float thread=glow((f-.55)*44.)*glow(d*5.);
    vec3 base=mix(vec3(.115,.06,.62),vec3(.02,.51,1.),smoothstep(.22,.76,eddy));
    vec3 silver=vec3(.76,.94,1.);
    return cap*(gap*(base*(veil+.74*heat)+silver*(.45*heat+.72*edge+.39*thread)*(1.-.42*play))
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
// Lean is how far the head has moved from where it stands upright. The body in between leans in proportion.
float hang(float y){ return clamp(y/max(.45,1.64+lean_.y),0.,1.1); }
float lagging(float y){ return .4*smoothstep(1.5,3.6,y); }
float actorMask(vec3 p) {
    if(flat_>.02){
        float rise=dot(p-vec3(0.,.95,0.),Lean.xyz);
        // Long enough for the leading fist and the trailing foot, but never the ground he skims.
        return smoothstep(0.,.1,p.y-.4+1.1*abs(Lean.y))*smoothstep(-1.75,-1.6,rise)*(1.-smoothstep(1.45,1.6,rise))*(1.-smoothstep(.7,.98,length(p-vec3(0.,.95,0.)-Lean.xyz*rise)));
    }
    p.xz-=lean_.xz*clamp(dot(p.xz,lean_.xz)/max(.0001,dot(lean_.xz,lean_.xz)),0.,hang(p.y));
    float vertical=step(.035,p.y)*(1.-smoothstep(1.86,1.97,p.y));
    float upright=1.-smoothstep(.05,.2,length(lean_.xyz));
    float width=1.04-upright*(.22+.18*smoothstep(1.37,1.86,p.y));
    return vertical*(1.-smoothstep(width-.36,width,length(p.xz)));
}

float silhouette(vec2 uv) {
    vec4 q=Unclip*vec4(uv*2.-1.,texture(Depth,uv).r*2.-1.,1.);
    vec3 p=q.xyz/max(q.w,.00001)-Actor.xyz;
    return actorMask(p);
}

// Colours of the aura from the ground up: violet at the feet, pale round the body, azure, then deep blue tips.
vec3 dusk(float h,float heat){
    vec3 edge=mix(mix(vec3(.47,.33,.98),vec3(.15,.46,1.),smoothstep(.10,.42,h)),vec3(.03,.24,.80),smoothstep(.52,.95,h));
    vec3 core=mix(mix(vec3(.80,.66,1.),vec3(.80,.92,1.03),smoothstep(.10,.34,h)),vec3(.20,.60,1.04),smoothstep(.42,.88,h));
    return mix(edge,core,heat);
}

// The active state wears a drawn flame: a deep rim, a pale body and a white lick, open behind the caster.
// x and y are in the caster's upright plane, already bent by the lean and the lagging wake.
vec4 mantle(float x,float y,float t) {
    float h=max(0.,y);
    float shape=.84*pow(sat(1.-h/3.1),.7)*(1.-.34*exp(-h*3.2));
    // One steady speed. A speed that follows the player, times a running clock, throws the flame up and down.
    float side=clamp(x*2.6,-1.,1.), climb=t*.145;
    // Tall narrow cells, sheared by a slower gust, so the tips part and point upwards.
    float gust=noise(vec2(x*.9+side*3.,h*.8-climb*.7))-.5;
    float a=noise(vec2(x*2.6+side*4.+gust*1.6,h*.95-climb*1.2)), b=noise(vec2(x*6.1-side*2.+gust*2.2,h*1.9-climb*2.2)), c=noise(vec2(x*13.+gust*3.,h*3.7-climb*3.6));
    float reach=.22+1.05*sat(h*.48);
    float v=shape-abs(x)+reach*(.78*(a-.47)+.40*(b-.5)+.17*(c-.5));
    v=min(v,.6*(y+.14));
    float fine=.6*b+.4*c;
    float rim=smoothstep(0.,.05+.17*a,v), mid=smoothstep(.06,.20,v+.10*(fine-.5));
    float lick=smoothstep(.13,.25,v+.22*(fine-.5))*(1.-smoothstep(.26,.50,v+.25*(a-.5)));
    // Filled with pale light. Hollow tongues read as gel against a bright sky.
    float open_=1.-.38*smoothstep(.3,.8,v);
    float tall=h/2.6;
    vec3 hue=mix(dusk(tall,0.),dusk(tall,.35+.65*smoothstep(.2,.55,v)),mid);
    hue=mix(hue,mix(vec3(.97,.96,1.04),dusk(tall,1.),smoothstep(.45,.95,tall)),lick);
    float cover=max(.5*rim,max(.74*mid,.98*lick))*mix(1.,open_,mid*(1.-.7*lick))*(.85+.35*fine);
    return vec4(hue,sat(cover)*(1.-smoothstep(2.3,3.4,h)));
}

// The light around a flyer: rooted ahead of the fist, drawn out past the feet in long streaks that bend with the turn.
// x: how dense it is here, y: distance behind the hips, z: how close to the bright middle, w: the streaks.
vec4 blaze(vec3 p,vec3 back,vec3 side,vec3 high,vec3 sway,float t){
    float run=dot(p,back), late=max(0.,run-.8);
    p-=sway*.5*late*late/(late+1.);
    run=dot(p,back);
    vec2 q=vec2(dot(p,side),dot(p,high));
    float r=length(q);
    if(run<-1.8 || run>7.6 || r>1.7) return vec4(0.,run,0.,0.);
    // One steady speed, as in mantle(). Two sheets, one across and one up, so nothing slides round the body.
    float climb=run*.30-t*.15, tail=sat((run+.6)*.24);
    float a=noise(vec2(q.x*2.6,climb))+noise(vec2(q.y*2.6+9.,climb+5.3))-1.;
    float b=noise(vec2(q.x*7.+a,climb*1.7))+noise(vec2(q.y*7.+17.,climb*1.7+3.1))-1.;
    // Billows riding back along him. Each layer out from the middle lags the one inside it, which curls their backs over.
    float lag=run*.62-t*.19-r*.75, puff=noise(vec2(q.x*1.5+.6*a,lag*1.5))+noise(vec2(q.y*1.5+5.,lag*1.5+7.7))-1.;
    float curl=noise(vec2(q.x*3.2-puff*1.4,lag*3.1+2.))+noise(vec2(q.y*3.2+13.,lag*3.1+puff*1.4))-1.;
    // The hollows stay shallow, or the stream falls apart into separate puffs.
    float roll=max(-.3,.85*puff+.55*curl)*sat((run+1.5)*.6)*(1.+.4*tail);
    float nose=sat((run+1.75)/1.9), taper=sat(1.-(run+.5)/(6.4+3.4*a));
    float wide=.98*sqrt(nose*(2.-nose))*mix(pow(taper,.8),.62*pow(taper,.9),tail)*(1.+tail*(.5*a+.25*b)+.8*roll);
    // No surface anywhere. A drawn edge made it a lump of jelly.
    float v=sat(1.-r/max(wide,.02));
    float thick=v*v*(3.-2.*v)*(1.+tail*(1.*b+.4*a)+1.1*roll);
    return vec4(max(0.,thick)*smoothstep(0.,.3,taper),run,v,b+1.1*roll);
}

vec3 comet(vec3 col,vec3 ray,float farZ,vec3 hub,float t,float power){
    vec3 back=-Lean.xyz, sway=Wake.xyz-back, side=normalize(cross(back,vec3(.13,1.,.07))), high=cross(side,back);
    vec3 core=hub+back*2.9+sway*.8;
    float mid=dot(core,ray), off=length(ray*mid-core);
    if(off>5.4) return col;
    float half_=sqrt(29.2-off*off), from=max(.3,mid-half_), to=min(farZ,mid+half_);
    // Only the stretch of the ray that runs near the axis, or the steps are too long to stay smooth.
    vec3 lost=ray-back*dot(ray,back), start=-hub+back*dot(hub,back);
    float steep=dot(lost,lost), girth=1.7+2.2*length(sway);
    if(steep>1e-4){
        float near=-dot(lost,start)/steep, miss=dot(start,start)-near*near*steep;
        if(miss>girth*girth) return col;
        float span=sqrt((girth*girth-miss)/steep);
        from=max(from,near-span); to=min(to,near+span);
    }
    if(to<=from) return col;
    float pace=(to-from)/42., clear=1., heat=0.;
    vec3 sum=vec3(0.);
    for(int i=0;i<42;i++){
        float dist=from+(float(i)+.5)*pace;
        vec4 f=blaze(ray*dist-hub,back,side,high,sway,t);
        if(f.x<=.002) continue;
        // Violet belongs at the feet, as on the standing aura, so the colours run the other way along him.
        float tall=sat((f.y+1.3)/6.6), hue=.8*(1.-smoothstep(-.6,3.1,f.y));
        // The lens rides behind him. Whatever reaches it opens up.
        float veil=1.-exp(-f.x*pace*(6.5+3.*tall)*smoothstep(.8,3.4,dist));
        sum+=clear*veil*mix(dusk(hue,0.),dusk(hue,.7),smoothstep(.2,.65,f.z+.5*f.w));
        // A thin white middle, counted apart: seen through the whole blue shell it would be gone.
        heat+=pace*f.x*smoothstep(.55,.9,f.z+.3*f.w)*(1.-.75*tall)*smoothstep(.8,3.4,dist)*smoothstep(-1.4,.4,f.y);
        clear*=1.-veil;
    }
    float cover=1.-clear;
    if(cover<.003) return col;
    col=mix(col,sum/cover,power*.94*cover);
    return mix(col,vec3(.96,1.,1.05),power*.9*(1.-exp(-2.6*heat)));
}

// Cool silver edge on the actual player silhouette, including the gap under the arms.
float edging(float mask,float scale) {
    vec2 du=vec2(1.,0.)*scale/vec2(textureSize(Scene,0));
    vec2 dv=vec2(0.,1.)*scale/vec2(textureSize(Scene,0));
    float neighbors=silhouette(at+du)+silhouette(at-du)+silhouette(at+dv)+silhouette(at-dv);
    return sat(abs(4.*mask-neighbors));
}
// What the strike leaves behind is light that gutters out. A cloud here looked like a stray puff of smoke.
vec3 afterglow(vec3 col,vec3 ray,float farZ,float time){
    bool finished=State.y==5.;
    float age=finished?time:waveExit()*9.-3.;
    vec3 pos=finished?Orb.xyz:Orb.xyz+Vector.xyz;
    float z=dot(ray,pos), radius=min(length(pos)*.16,Orb.w*.9)*(1.-.5*smoothstep(0.,12.,age));
    if(age<=0. || age>=12. || z<=0. || radius<.05) return col;
    float beat=mix(.25,1.,step(.4,hash(vec2(floor(time*.9),3.))));
    float light=beat*smoothstep(0.,2.,age)*(1.-smoothstep(4.,12.,age))*smoothstep(-1.5,.2,(farZ-z)/radius);
    float r=length(ray*z-pos)/radius;
    return col+light*(1.-smoothstep(1.6,3.4,r))*(ice*.5*glow(r*2.)+vec3(.9,1.,1.)*.8*glow(r*6.));
}

// Drawn impact frames. First the world as black ink on white, then the light alone on black, then back. age in ticks.
vec3 slam(vec3 col,float age,vec3 source,float person){
    vec4 spot=inverse(Unclip)*vec4(source,1.);
    float wide=float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y);
    vec2 hub=spot.w>.01?clamp(spot.xy/spot.w*.5+.5,vec2(.1),vec2(.9)):vec2(.5), out_=(at-hub)*vec2(wide,1.);
    vec2 px=1.5/vec2(textureSize(Scene,0));
    vec3 k=vec3(.3,.59,.11);
    float gx=dot(texture(Scene,at+vec2(px.x,0.)).rgb-texture(Scene,at-vec2(px.x,0.)).rgb,k), gy=dot(texture(Scene,at+vec2(0.,px.y)).rgb-texture(Scene,at-vec2(0.,px.y)).rgb,k);
    float ink=smoothstep(.10,.22,length(vec2(gx,gy))), rim=edging(person,2.5);
    float far=length(out_), lane=(atan(out_.y,out_.x)/6.283185+.5)*90., cut=hash(vec2(floor(lane),floor(age)+3.));
    // Speed lines close in from the border and leave the centre free.
    float line=step(.45,cut)*smoothstep(.0,.06,(far-.28-.5*fract(cut*7.3))*.5-abs(fract(lane)-.5)*.42+.04);
    float light=dot(col,k);
    vec3 paper=vec3(.95,1.,1.05), dark=vec3(.012,.008,.05);
    if(age<1.){
        float white=max(smoothstep(.34,.40,light),smoothstep(.3,.1,far))*(1.-ink)*(1.-line);
        return mix(dark,paper,max(white*(1.-person),rim));
    }
    float glow_=smoothstep(.62,.72,light)*(1.-person);
    // Close to the column everything is light. Keep a burst round the body there, or the frame is blank.
    if(State.y<1. && length(source)<14.) glow_*=smoothstep(.03,-.03,far-.2-.13*cut*(1.-abs(fract(lane)-.5)*2.));
    vec3 night=mix(dark,vec3(.10,.55,1.),max(ink*.75,rim));
    night=mix(night,paper,max(glow_,line*.9*step(age,1.8)));
    return mix(night,col,smoothstep(1.7,2.4,age));
}

// Rushing tongues of drawn flame: 0 in the gaps, 1 at the tips. The second octave bites the edge.
float tongue(float h,float q,float seed) {
    // Saw teeth: each lick swells as it climbs and snaps off above its tip.
    float x=h+1.3*noise(vec2(h*.6,seed))+.5*q, id=hash(vec2(floor(x),seed)), u=fract(x);
    float lick=pow(u,1.4)*(1.-smoothstep(.62,1.,u))*(.1+1.35*id*id);
    float curl=noise(vec2(q*1.5+seed,h*1.4));
    return lick+.9*(curl-.5)+.55*(noise(vec2(q*4.2-seed+curl*2.,h*2.6))-.5)+.25*(noise(vec2(q*9.+seed,h*6.))-.5);
}

// The awakening stands in a column of light. It is solved as a volume, because the burst
// swallows the lens and the shot then backs out through the wall.
vec3 pillar(vec3 col,vec3 src,vec3 ray,float farZ,float t,float now,float body){
    // The column never grows or shrinks. It climbs out of the ground, runs, and its foot leaves the ground at the end.
    float open=step(59.5,t)*smoothstep(59.5,61.,t), power=open*(1.-smoothstep(121.,129.,t));
    float crest=(t-59.5)*9., tail=max(0.,t-109.)*(.45+.2*max(0.,t-109.));
    float across=max(length(ray.xz),.0001);
    float middle=dot(Actor.xz,ray.xz)/(across*across);
    vec3 local=ray*farZ-Actor.xyz;
    float d=length(local.xz), a=atan(local.z,local.x+.00001);
    vec3 white=vec3(.94,1.,1.07);
    if(power>.001){
        float q=(ray.x*Actor.z-ray.z*Actor.x)/across, b=abs(q);
        float y=ray.y*max(middle,0.)-Actor.y, h=max(y,0.);
        // Four solid skins, white heart to indigo rim. Every skin has its own rushing tongues, so the
        // outline is drawn by flame and stays dense to its edge.
        float punch=smoothstep(110.5,114.,now)*(1.-.55*smoothstep(116.,160.,now));
        const float swell=4.1;
        float skirt=1.25*exp(-h*.9);
        float run=now*.17;
        vec4 lick=vec4(tongue(h*.21-run,q*.31,1.3),tongue(h*.27-run*1.3,q*.42,4.1),tongue(h*.36-run*1.7,q*.6,7.7),tongue(h*.5-run*2.2,q*.9,9.2));
        vec4 size=vec4(1.3,1.12,.95,.74)*swell+vec4(1.05,.8,.55,.3)*skirt+lick*vec4(.34,.24,.16,.08);
        // Ragged ends: every lane of the column arrives and leaves at its own moment.
        float lane=5.*noise(vec2(q*1.7,3.1))+2.5*noise(vec2(q*5.3,8.7));
        float span=smoothstep(0.,3.5,crest-h+lane)*smoothstep(-1.,4.,h+lane-tail);
        // A seen edge spans about one pixel at any distance.
        float soft=.012+.0021*middle;
        vec4 reach=sqrt(max(vec4(0.),size*size-b*b))/across;
        vec4 enter=max(vec4(0.),middle-reach), leave=min(vec4(farZ),middle+reach);
        // Inside a skin only its depth counts, or the lens would sit behind a flat blue card.
        vec4 outside=smoothstep(vec4(0.),vec4(.8),middle-reach);
        vec4 cover=smoothstep(vec4(0.),soft+vec4(.75,.42,.2,.12),size-b)*(1.-exp(-max(vec4(0.),leave-enter)*mix(vec4(0.,0.,.12,2.3),vec4(9.),outside)))*power*span;
        // Past a ledge the flame must not hang below the ground it stands on.
        cover*=smoothstep(vec4(-1.1),vec4(-.25),ray.y*enter-Actor.y);
        float away=max(0.,b-size.x), front=smoothstep(-.4,.05,farZ-middle)*step(0.,middle);
        col+=src*vec3(.62,.86,1.25)*open*(1.-smoothstep(109.,121.,t))*(1.5*exp(-.15*d)+(.6+.35*punch)*exp(-.036*d))*(1.-body);
        // The release sweeps the land around it. Only the far shot sees the whole ring.
        for(int i=0;i<2;i++){
            float age=now-(i==0?62.:112.), ripple=d-age*.98-1.1*noise(vec2(a*3.,now*.1));
            col+=(mix(ice,white,.4)*glow(ripple*1.1)+ice*.5*step(ripple,0.)*exp(min(ripple*.45,0.)))*open*step(0.,age)*(1.-smoothstep(20.,48.,age))*(1.-body)*step(farZ,200.);
        }
        col+=mix(violet,ice,.45)*(.62*exp(-.62*away)+.24*exp(-.15*away))*power*span*front*(1.-body);
        float grain=noise(vec2(q*2.7,h*.23-run*2.1)), vein=pow(1.-abs(2.*noise(vec2(q*4.9+1.7*grain,h*.31-run*2.9))-1.),5.);
        vec3 heart=mix(white,vec3(.66,.91,1.05),smoothstep(.56,.6,noise(vec2(q*3.1+7.,h*.13-run*2.3)))*smoothstep(.1,.75,b/max(size.w,.01)));
        col=mix(col,mix(vec3(.13,.09,.55),vec3(.10,.27,.92),grain),cover.x*(.45+.5*grain)*(1.-body));
        col=mix(col,mix(vec3(.05,.29,.98),vec3(.18,.62,1.06),grain)+vein*vec3(.25,.35,.2),cover.y*(1.-body));
        col=mix(col,mix(vec3(.30,.72,1.05),vec3(.68,.94,1.08),grain)+vein*.25,cover.z*(1.-body));
        col=mix(col,heart,cover.w*(1.-body));
        // Bars of brighter light shoot up inside it.
        float bar=fract(h*.085-now*.12);
        col+=vec3(.25,.5,.6)*bar*bar*(1.-smoothstep(.55,1.,bar))*cover.y*(1.-body)*open;
        // Backlit, the caster is only an outline until the column lets go.
        float dark=smoothstep(60.,63.5,t)*(1.-smoothstep(107.,120.,t));
        col=mix(col,vec3(.008,.017,.05)+src*.07,dark*body*.95);
        if(body>0.) col+=mix(ice,white,.4)*dark*edging(body,2.2)*.85;
        for(int i=0;i<6;i++){
            // Hoops of wind leave the ground one after another and climb the column while they turn.
            float k=float(i), u=fract((now-60.)/32.+k/6.);
            float fill=step(60.,now-u*32.)*smoothstep(0.,.1,u)*(1.-smoothstep(.72,1.,u))*(1.-smoothstep(108.,120.,t));
            if(fill<.004) continue;
            vec3 hub=Actor.xyz+vec3(0.,.15+34.*u*(.4+.6*u),0.);
            vec3 n=normalize(vec3(.05*sin(k*2.4),1.,.05*cos(k*2.4)));
            float slope=dot(ray,n), dist=dot(hub,n)/(abs(slope)<.0001?.0001:slope);
            if(dist<.3 || dist>farZ) continue;
            // Hidden by what still stands of the column, no more: a hard cut outlived it as a square gap.
            if(dist>middle) fill*=1.-cover.y;
            vec3 p=ray*dist-hub;
            float turn=fract(atan(p.z,p.x+.00001)*.159155*(mod(k,2.)*2.-1.)-now*.045+k*.37);
            float arc=.3+.7*smoothstep(.15,.9,turn)*(1.-smoothstep(.95,1.,turn));
            float off=abs(length(p)-5.9-4.4*u-1.9*punch)*max(abs(slope),.16), thick=(.13+.18*u)*arc+.002*dist;
            col+=ice*.5*fill*arc*exp(-off/(thick*1.9))*smoothstep(.04,.2,abs(slope));
            col=mix(col,vec3(.24,.66,1.06),fill*arc*(1.-smoothstep(thick*.5,thick*1.25,off)));
            col=mix(col,white,fill*arc*(1.-smoothstep(thick*.12,thick*.75,off)));
        }
    }
    // What is left of the column snaps shut into his eyes.
    float star=smoothstep(121.,125.,t)*(1.-smoothstep(126.,138.,t));
    vec3 brow=Actor.xyz+vec3(0.,1.44,0.);
    float z=dot(brow,ray);
    if(star>.001 && z>0.){
        vec2 v=tangent(ray*z-brow,brow);
        col+=star*(white*(glow(v.y*39.)*glow(v.x*.95)+glow(v.x*39.)*glow(v.y*1.5))+ice*.75*glow(length(v)*3.6));
    }
    return col;
}

float lattice(vec3 p){
    vec3 i=floor(p), f=fract(p); f=f*f*(3.-2.*f);
    vec2 a=i.xz+i.y*vec2(37.,17.), b=a+vec2(37.,17.);
    vec4 low=vec4(hash(a),hash(a+vec2(1.,0.)),hash(a+vec2(0.,1.)),hash(a+vec2(1.)));
    vec4 top=vec4(hash(b),hash(b+vec2(1.,0.)),hash(b+vec2(0.,1.)),hash(b+vec2(1.)));
    vec4 v=mix(low,top,f.y); vec2 w=mix(v.xz,v.yw,f.x); return mix(w.x,w.y,f.z);
}

// Blue vapour pours out without a pause: one body of gas, not puffs. Two copies of it keep swelling from
// the middle and hand over to each other, so it streams outwards for ever without a seam.
vec3 vapour(vec3 col,vec3 ray,float farZ,vec3 center,float size,float clock,float climb,float amount){
    vec3 fit=1./(size*vec3(1.55,.45+.5*climb,1.55)), d=ray*fit, o=-center*fit;
    float dd=dot(d,d), b=-dot(o,d)/dd, gap=b*b-(dot(o,o)-1.)/dd;
    if(amount<.002 || gap<=0.) return col;
    float near=max(0.,b-sqrt(gap)), pace=(min(farZ,b+sqrt(gap))-near)/11.;
    if(pace<=0.) return col;
    float grain=fract(52.983*fract(dot(gl_FragCoord.xy,vec2(.06711,.00584)))), clear=1.;
    vec3 light=vec3(0.);
    for(int i=0;i<11;i++){
        float z=near+(float(i)+grain)*pace;
        vec3 p=ray*z-center, e=p*fit;
        float r=length(e), out_=length(e.xz);
        float room=(1.-smoothstep(.35,1.,r))*smoothstep(.05,.24,out_)*smoothstep(-.12,.02,e.y)*(1.-.4*smoothstep(0.,.8,e.y))*smoothstep(.2,1.1,z/size);
        if(room<.01) continue;
        vec2 v=vec2(0.);
        for(int k=0;k<2;k++){
            float lap=clock*.6+.5*float(k), u=fract(lap), seed=floor(lap)*7.3+float(k)*31.;
            // Flat layers, sheared by their own height, read as streams rather than balls.
            vec3 q=p/size*vec3(3.1,6.4,3.1)/(.45+1.15*u)-vec3(0.,climb*1.3*u,0.)+seed;
            float a=lattice(q);
            v+=(1.-abs(2.*u-1.))*vec2(a,lattice(q*2.7+vec3(2.6*a,-1.4*u,1.9*a)));
        }
        float body=smoothstep(.34,.80,.62*v.x+.38*v.y+.16*room), ridge=1.-abs(2.*v.y-1.);
        float alpha=1.-exp(-body*room*pace/size*7.*amount);
        light+=clear*alpha*mix(vec3(.03,.20,.95),vec3(.30,.78,1.08),smoothstep(.45,.95,ridge)*body+.35*room*body);
        clear*=1.-alpha;
        if(clear<.04) break;
    }
    // One factor for all channels: holding back each on its own turned the gas green against a blue sky.
    return col*mix(1.,clear,.8)+light*(1.-.35*max(col.r,max(col.g,col.b)));
}

// What the blast leaves in the hollow: raw power, not dust. It covers the hole until the walls behind it
// have been drawn, then comes apart from the outside in and streams upwards.
vec3 dissolve(vec3 col,vec3 ray,float farZ,vec3 center,float radius,float age,float open){
    float reach=1.3*radius, b=dot(center,ray), gap=reach*reach-dot(center,center)+b*b;
    if(gap<=0. || b+sqrt(gap)<0.) return col;
    float near=max(0.,b-sqrt(gap)), pace=(min(farZ,b+sqrt(gap))-near)/24., clear=1., veil=1.;
    if(pace<=0.) return col;
    vec3 light=vec3(0.);
    float grain=hash(gl_FragCoord.xy*.37);
    for(int i=0;i<24;i++){
        float z=near+(float(i)+grain)*pace;
        vec3 p=ray*z-center;
        float r=length(p)/radius;
        vec3 q=p*vec3(.06,.034,.06)/(1.+.012*age)-vec3(0.,.11*age,0.);
        float a=lattice(q), c=lattice(q*2.4+a*1.7-vec3(0.,.11*age,0.)), fold=1.-abs(2.*c-1.);
        float body=1.-r+.75*(a-.5)+.35*(c-.5)-1.3*open;
        float alpha=(1.-exp(-smoothstep(0.,.45,body)*pace/radius*5.5*smoothstep(4.,14.,z)))*(1.-smoothstep(.7,1.,open));
        vec3 tone=mix(vec3(.02,.19,.90),vec3(.20,.74,1.1),smoothstep(.3,.85,fold));
        tone=mix(tone,vec3(.88,1.,1.07),max(smoothstep(.82,.97,fold)*.85,(1.-smoothstep(.1,.75,r))*exp(-.022*age)));
        light+=clear*alpha*tone;
        clear*=1.-alpha;
        // It leaves as light. Cover that lingered hung in the sky as dark curtains.
        veil*=1.-alpha*(1.-.8*open);
        if(clear<.01) break;
    }
    return col*veil+light*(1.-.45*open);
}

// Waves of force leave the hollow one after another and roll over the land as a low torn wall of light.
vec3 surges(vec3 col,vec3 ray,float farZ,vec3 center,float radius,float hit,float hidden){
    float land=length(ray*farZ-center), across=dot(ray.xz,ray.xz), mid=dot(center.xz,ray.xz)/max(across,1e-5);
    float side=dot(center.xz,center.xz)-mid*mid*across;
    for(int i=0;i<8;i++){
        float age=hit-3.-11.*float(i);
        if(age<=0. || age>=30.) continue;
        float u=age/30., wide=radius*(.5+1.9*u*(1.5-.5*u)), fade=(1.-u)*(1.-u)*smoothstep(0.,.12,u);
        // Ground inside the ball is still being torn out. Light on it would show the holes.
        fade*=1.-hidden*(1.-smoothstep(1.,1.15,wide/radius));
        col+=fade*step(farZ,400.)*(1.-hidden*(1.-smoothstep(1.,1.15,land/radius)))*(vec3(.3,.62,1.)*glow((land-wide)*.2)+vec3(.06,.32,.85)*step(land,wide)*exp(min(0.,(land-wide)*.09)))*.8*max(vec3(0.),1.-.75*col);
        float half_=wide*wide-side;
        if(half_<=0.) continue;
        half_=sqrt(half_/across);
        for(int j=-1;j<2;j+=2){
            float z=mid+float(j)*half_;
            if(z<2. || z>farZ) continue;
            if(j>0) fade*=1.-hidden;
            float meet=smoothstep(0.,4.,farZ-z);
            vec3 p=ray*z-center;
            float a=atan(p.z,p.x+.00001), rag=noise(vec2(cos(a),sin(a))*9.+vec2(float(i)*7.,-age*.12)), fine=noise(vec2(a*60.,p.y*.35-age*.8));
            float top=radius*(.10+.34*rag)*(1.-.5*u), h=p.y/top;
            float wall=smoothstep(-.6,0.,h)*(1.-smoothstep(.1,1.,h+.5*(fine-.5)))*(.45+.55*fine);
            col+=fade*wall*meet*mix(vec3(.10,.46,1.),vec3(.8,.98,1.05),exp(-max(h,0.)*4.))*(1.-.5*sat(col.b))*smoothstep(2.,12.,z);
        }
    }
    return col;
}

void main(){
    flat_=max(0.,-Wake.w);
    wake_=flat_>0.?vec4(0.):Wake;
    lean_=flat_>0.?vec4(0.):Lean;
    vec3 src=texture(Scene,at).rgb;
    float depth=State.w>.5 ? texture(Depth,at).r : 1.;
    vec4 pos=Unclip*vec4(at*2.-1.,depth*2.-1.,1.);
    vec3 world=pos.xyz/max(pos.w,.00001);
    vec3 ray=normalize(world);
    float farZ=length(world), now=Actor.w, time=State.x;
    // Staging lingers at the height of the awakening, as KiClient.stage does. Everything that moves by itself runs on now.
    float t=now-60.*smoothstep(76.,170.,now);
    float again=smoothstep(110.,112.5,now)*(1.-smoothstep(114.,134.,now));
    // The cast clock waits while the caster aims. Surfaces and clouds run on this one.
    float live=time+(State.y==1. ? Vector.w : State.y==2. ? Vector.x : 0.);
    float intro=smoothstep(-.5,12.,t)*(1.-smoothstep(198.,223.,t));
    float rise=smoothstep(59.,66.,t)*(1.-smoothstep(90.,118.,t));
    float portrait=smoothstep(109.,127.,t)*(1.-smoothstep(164.,200.,t));
    float surge=State.y==1. ? smoothstep(0.,140.,time) : 0.;
    float impact=State.y==2. ? 1.-smoothstep(246.,291.,time) : 0.;
    float fire=State.y==3. ? sat(Orb.w)*(1.-smoothstep(.05,1.,waveExit())) : 0.;
    float charge=State.y==4. ? sat(Orb.w) : 0.;
    vec3 local=world-Actor.xyz;
    float d=length(local.xz);
    float person=actorMask(local);
    // The throw folds the caster forward with both arms out, past the upright column.
    if(State.y==1. && farZ<30.) person=max(person,step(.035,local.y)*(1.-smoothstep(2.6,2.9,local.y))*(1.-smoothstep(1.5,1.9,d)));
    float shade=max(max(intro*.78,surge*.77),max(impact*.8,fire*.63+charge*.57));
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
    if(intro>0. && depth<.999999 && local.y>.022)
        col+=(src*1.3+.03)*ice*intro*(.2+.8*smoothstep(60.,64.,t)*(1.-smoothstep(95.,135.,t)))*exp(-d*.3)*(1.-person);
    vec2 screen=(at-.5)*vec2(float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y),1.);
    float warp=max(fire*(.14+.68*(1.-smoothstep(0.,9.,time))),
                      max(impact*.43*(1.-smoothstep(227.,232.,time)),rise*.12+again*.17));
    if(warp>.001) col=wind(col,screen,warp,max(time,now),ice);
    if((State.y==2. ? depth>=.999999 : farZ>90.) && (intro+surge+impact)>.001){
        col=storm(col,ray,Actor.xyz,max(live,now),max(intro,max(surge,impact)),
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
    // Once the beam clears, composite the distant smoke behind the caster.
    if(State.y==5.) col=afterglow(col,ray,farZ,time);
    float force=State.z*(1.-.85*max(charge,fire))*(1.-smoothstep(.05,.7,flat_));
    float activity=sat(length(wake_.xyz)*1.22+length(lean_.xyz)*1.8+wake_.w+abs(sin(lean_.w*.5)));
    float activeState=smoothstep(157.,193.,t)*(1.-max(charge,fire));
    float rest=activeState*(1.-activity);
    // The same drawn flame, half as tall again and much faster, burns through the whole awakening.
    float flare=(1.-max(charge,fire))*(smoothstep(14.,40.,t)*(1.-smoothstep(59.,62.,t))+smoothstep(104.,116.,t))*(1.-smoothstep(172.,200.,t));
    // A duck keeps more than half of the flame, or the aura blinks off and on through a barrage.
    float height=max(.62,1.+.6*lean_.y)*(1.-rest*.065);
    force*=1.-.14*rest;
    float body=actorMask(local);
    // The face catches light from the rising field, with a cooler shadow under the chin.
    if(intro>.0 && body>0.) {
        float side=dot(local.xz,vec2(-toward.y,toward.x));
        float key=smoothstep(-.33,.36,side+.16*(local.y-1.))*(1.+.17*portrait*sin(now*.41));
        float fill=(.36+.64*key)*(.33+.67*smoothstep(.54,1.43,local.y));
        vec3 skin=src*(1.06+fill*.56)+vec3(.075,.148,.255)*fill;
        col=mix(col,skin,body*intro*(.58+.36*portrait));
    }
    float vis=visible*(1.-body);
    // Behind the aura and the column, so neither is dulled by it.
    if(t>8. && t<200.) col=vapour(col,ray,farZ,Actor.xyz,5.5+11.*smoothstep(58.,66.,t)+3.*smoothstep(110.,124.,now),now*.042,1.2,
            (.4*smoothstep(8.,24.,t)+.6*smoothstep(58.,64.,t))*(1.-.45*smoothstep(118.,140.,t))*(1.-smoothstep(150.,196.,t))*(1.-body));
    if(intro>.001) {
        float burst=smoothstep(59.,63.,t)*(1.-smoothstep(64.,77.,t));
        float collapse=smoothstep(107.,124.,t)*(1.-smoothstep(143.,165.,t));
        // The close shots sink into deep blue, so the rising power stands out behind the caster.
        float quiet=max(portrait,.7*smoothstep(26.,54.,t)*(1.-smoothstep(59.,62.,t)))*(1.-body)*smoothstep(.0,.28,farZ-along);
        if(quiet>.001) {
            col=mix(col,vec3(.03,.09,.32),quiet*.3);
        }
        if(abs(local.y)<.022) {
            float radial=length(local.xz);
            float a=atan(local.z,local.x+.00001);
            float spokes=flow(vec2(a*26.,radial*.49-now*.08));
            float crack=glow((spokes-.62)*40.)*smoothstep(.34,.71,spokes);
            float ring=glow((radial-.8-max(t-62.,0.)*.84)*4.)*burst;
            float suction=smoothstep(13.,36.,t)*(1.-smoothstep(56.,62.,t));
            float lane=flow(vec2(a*9.,radial*.48+now*.118));
            float ripples=glow(8.*sin(radial*3.3+now*.52+lane));
            col+=vec3(.17,.49,1.)*suction*glow(radial*.48)*(ripples*.58+lane*.44);
            col+=ice*(ring*.98+release*glow(radial*.28)*(.38+crack));
        }
        col+=vec3(.4,.71,1.)*max(burst,.95*again)*.64*(1.-body)*glow(length(screen)*3.);
        col*=1.-.046*collapse*body;
    }
    if(force>.001 && abs(local.y)<.35 && d<4.8) {
        vec3 ground=local;
        ground.xz-=wake_.xz*smoothstep(.24,2.58,d)*.78;
        ground.xz/=1.+.19*wake_.w;
        col+=force*(1.-activeState)*outflow(ground,now,release)*glow(local.y*9.)*(1.-body);
        col+=ice*force*(1.-activeState)*wake_.w*glow((d-.64-(1.-wake_.w)*2.6)*7.)*glow(local.y*12.)*(1.-body);
    }
    if(force>.001 && along>0. && abs(x)<2.9 && y>-1.5 && y<5.3) {
        float speed=sat(length(wake_.xyz));
        vec2 sideAxis=vec2(-toward.y,toward.x);
        // Root and body of the flame stay on the caster, however he bends. Only the tips above the head trail.
        float drift=dot(sideAxis,lean_.xz*hang(y)+wake_.xz*lagging(y));
        float pulse=1.+.035*sin(now*.143)+.018*sin(now*.307);
        float foot=glow(d*1.9)*step(abs(local.y),.022);
        float crop=(1.-smoothstep(1.75,2.87,abs(x)))*smoothstep(-1.46,-.27,y)
                     *(1.-smoothstep(3.48,5.25,y));
        float gain=force*(.68+.32*height)*crop*(1.-activeState*(.2+.5*body));
        float dodge=smoothstep(.04,.33,length(lean_.xyz))*activeState;
        gain*=1.+.38*dodge;
        float extent=(.62+.38*height)*(1.-.09*activeState)*pulse*(1.09+.09*sin(now*.24)+.14*release+.14*wake_.w-.09*speed);
        extent*=1.+.1*activeState+.05*rest;
        // Allow air to open up between the silhouette and the moving plumes.
        gain*=1.-.24*activeState;
        // Daylit sand is already bright. Full strength here burned the ground and the legs to white.
        gain*=1.-.5*activeState*(1.-smoothstep(.1,.95,y));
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
                p.xz-=lean_.xz*hang(p.y)+wake_.xz*lagging(p.y);
                p.y-=wake_.y*lagging(p.y)*.7;
                p.xz/=extent;
                float taper=smoothstep(.91,3.08,level);
                p.xz*=1.+activeState*taper*.67;
                p.y/=height*pulse*(1.07-.10*speed-.12*wake_.w)*(1.+.16*activeState);
                float front=1.-smoothstep(farZ-.12,farZ+.12,dist);
                float clearFace=1.-body*smoothstep(.45,1.33,p.y);
                float alpha=front*mix(1.,.32*clearFace,body)*smoothstep(.04,.43,dist);
                // Bands of cooler air create gaps between the upward silver currents.
                float lift=noise(p.xz*3.6+vec2(level*.72-now*.054,-level*1.32+now*.086));
                float breakup=smoothstep(.23,.69,lift);
                light+=current(p,now,release)*alpha*mix(1.,.13+.95*breakup*breakup,activeState);
                // Detached wisps ride a wider, slower helix and fade as they rise.
                float r=length(p.xz);
                if(p.y>.0 && p.y<3.92 && r<1.86) {
                    float h=p.y;
                    float sweep=h*.54-now*.058-lean_.w;
                    vec2 twist=mat2(cos(sweep),sin(sweep),-sin(sweep),cos(sweep))*p.xz;
                    float grain=noise(twist*4.+vec2(h*.86-now*.077,h*.67));
                    float crest=noise(twist*9.+vec2(grain*1.76,h*1.91-now*.156));
                    float field=.69*grain+.31*crest;
                    float plume=glow((r-.87-(field-.5)*.76)*4.8);
                    float tongues=smoothstep(.34+.21*sat(h/3.),.79,field);
                    float steam=mix(smoothstep(.41,.83,field),tongues,activeState)*plume;
                    float thread=glow((field-.62)*53.)*plume;
                    float cap=(1.-smoothstep(1.3,3.91-1.12*activeState,h+.59*r-1.1*(field-.5)))*smoothstep(0.,.27,h);
                    float curl=glow((r-.96-.32*sin(h*2.8-now*.31+grain))*8.);
                    light+=alpha*cap*(1.-.58*rest)*(1.-.42*activeState)*(1.-smoothstep(1.4,1.86,r))*(vec3(.085,.48,1.)*steam*(.83+.74*curl)
                            +vec3(.47,.87,1.)*thread*.45);
                }
            }
        }
        float halo=glow((x-drift)*1.14)*smoothstep(-.16,.18,y)*(1.-smoothstep(1.21,3.,y/height));
        col*=1.-.75*foot*force*(1.-activeState);
        col=mix(col,mix(vec3(.009,.018,.094),dusk(y/height/2.6,.6),max(activeState,flare)),gain*vis*sat(light.b*.83)*mix(.94,.62,activeState));
        if(charge+fire>0.){
            // Sample in world space around the spine. Screen-aligned cells used
            // to slide across the skin when the camera swept past the palms.
            vec3 spine=ray*clamp(dot(Actor.xyz+vec3(0.,1.,0.),ray),0.,farZ)-Actor.xyz;
            vec2 field=spine.xz*4.+vec2(spine.y*.85-now*.055,spine.y*1.25-now*.091);
            float flame=noise(field);
            light*=mix(1.,.54+.49*smoothstep(.29,.74,flame),max(charge,fire));
        }
        // Let the moving silver ridges shine through a softer violet base.
        float liftEnergy=dot(light,vec3(.15,.55,.30));
        vec3 pearl=dusk(y/height/2.6,smoothstep(.16,1.1,liftEnergy));
        light=mix(light,pearl*liftEnergy,max(activeState*.73,.65*flare));
        float burning=max(activeState,flare);
        if(burning>0.) {
            float grow=1.+.5*flare, bend=y/height/(1.+.35*flare);
            vec4 fire_=mantle((x-drift)/((1.+.16*dodge)*grow),bend,now+1.3*min(now,260.));
            float show=burning*State.z*(1.-smoothstep(.05,.7,flat_))*vis*(1.-.26*rest*(1.-flare))*fire_.a*(1.-flare*smoothstep(1.7,2.5,bend))*(1.-smoothstep(1.4*grow,2.*grow,abs(x-drift)));
            col=mix(col,fire_.rgb,show);
            light*=1.-.45*burning;
        }
        vec3 auraLight=light*vec3(.56,.47,.47);
        // Compress highlights before they clip to white around the head and hands.
        auraLight=auraLight/(1.+auraLight*vec3(.31,.17,.14));
        col+=gain*(auraLight+mix(vec3(.064,.21,.51),.5*dusk(y/height/2.6,0.),max(activeState,.8*flare))*halo*vis);
        col+=ice*foot*force*(1.-activeState)*.52*smoothstep(.21,.6,d);
        if(abs(local.y)<.024) {
            float vapor=flow(local.xz*vec2(4.,3.)+vec2(.05*now,.024*now));
            col+=force*(1.-activeState)*ice*glow((d-.63)*5.)*(.09+.36*vapor);
        }
        if(State.w>.5 && (body>.0 || vis>.0) && abs(x)<1.5 && y<2.36){
            float edge=edging(body,1.6);
            float rim=edging(body,5.);
            col+=force*(1.-.98*activeState)*(1.-.81*max(charge,fire))*smoothstep(.04,.21,y)*(vec3(.86,.97,1.)*edge*.87+ice*rim*.34);
        }
    }
    if(flat_>.02 && State.z>.001){
        vec3 hub=Actor.xyz+vec3(0.,.95,0.);
        float seen=State.z*smoothstep(.35,.85,flat_)*(1.-max(charge,fire)*.6)*(1.-body);
        if(seen>.002) col=comet(col,ray,farZ,hub,now,seen);
        // The glow it throws on the air around it, along the whole body.
        float reach=clamp(dot(ray*dot(hub,ray)-hub,-Lean.xyz),-1.2,3.6);
        vec3 node=hub-Lean.xyz*reach;
        col+=seen*vec3(.05,.17,.42)*glow(length(ray*dot(node,ray)-node)*1.5)*step(0.,dot(node,ray))*smoothstep(-1.5,0.,farZ-dot(node,ray))*(1.-.7*col.b);
        if(State.w>.5 && length(ray*dot(hub,ray)-hub)<1.9){
            float lit=State.z*flat_;
            col+=lit*(vec3(.9,1.,1.)*edging(body,1.6)+ice*.5*edging(body,5.));
        }
    }
    if(t>44. && t<133.) col=pillar(col,src,ray,farZ,t,now,body);
    if((charge+fire)>0. && Vector.w>0.){
        // Preserve the skin texels under the blue bounce from the palms.
        float fill=person*(charge*.2+fire*.7)*glow(length(world-Orb.xyz)*1.6);
        col+=fill*(src*vec3(.59,.83,1.)+vec3(.05,.11,.14));
    }
    if(State.y==4.) col=gatherWave(col,ray,farZ,world,time);
    if(State.y==1.){
        float radius=max(.1,Orb.w);
        float lift=smoothstep(6.,27.,time);
        float launch=smoothstep(188.,192.,time)*(1.-smoothstep(192.,199.,time));
        float compression=smoothstep(177.,188.,time)*(1.-smoothstep(188.,193.,time));
        radius*=1.-.15*compression;
        float z=dot(Orb.xyz,ray);
        vec3 plane=(ray*z-Orb.xyz)/radius;
        float r=length(plane);
        vec3 cyan=vec3(.065,.81,1.);
        vec3 snow=vec3(.81,.99,1.);
        float beat=.56+.44*sin(live*.21+1.17*sin(live*.098));
        // Cold uplight on the casting circle, warm skin highlights beneath the palms.
        float ground=glow(d*.38)*glow(local.y*12.);
        float swirl=noise(local.xz*2.3+live*.062);
        float ripple=glow((d-3.8*fract(1.-live*.052)-swirl*.24)*12.);
        col+=lift*(1.-smoothstep(190.,210.,time))*(ground*(ice*.38+cyan*ripple*1.2)
                 +person*(src*.62+vec3(.04,.12,.2))*smoothstep(.1,2.,local.y));
        float spill=glow(length(world-Orb.xyz)/(radius*1.54));
        col+=ice*spill*(.41+.19*beat+.39*launch)*(1.-.93*person);
        // The incoming pressure front races across the terrain before the core lands.
        float fall=smoothstep(211.,226.,time);
        if(fall>0.){
            float groundRange=length((world-Orb.xyz).xz);
            float rim=glow((groundRange-radius*(.34+fall))*.96);
            col+=fall*vec3(.23,.72,1.)*(.69*rim+.47*glow(groundRange/radius));
        }
        float gone=time-190.;
        if(gone>0.){
            // The release kicks a ring of light over the land under the caster.
            float kick=gone*3.1, ebb=exp(-.13*gone);
            col+=ebb*(1.-person)*step(farZ,300.)*(vec3(.2,.68,1.)*glow((d-kick)*.34)+vec3(.05,.3,.8)*step(d,kick)*exp(min(0.,(d-kick)*.12)))*max(.15,1.-.8*col.b);
            // Torn light streams off the ball along the way it came, wide and soft, never as threads.
            vec3 way=Vector.xyz;
            float bend_=dot(ray,way), side=1.-bend_*bend_, span=radius*4.6*smoothstep(0.,12.,gone);
            if(side>.0004 && span>.1){
                float back=clamp((dot(ray,Orb.xyz)*bend_-dot(way,Orb.xyz))/side,-span,0.);
                vec3 node=Orb.xyz+way*back;
                float dist=dot(node,ray), u=-back/span;
                vec3 miss=ray*dist-node;
                float off=length(miss)/(radius*(1.02-.62*u));
                float turn=atan(dot(miss,cross(way,ray)),dot(miss,way)+.0001);
                float tear=noise(vec2(off*3.2+turn*.4,u*3.4-gone*.21)), fine=noise(vec2(off*8.,u*9.-gone*.52+tear*2.));
                float gas=(1.-smoothstep(.25,1.05,off+.55*(tear-.4)+.3*(fine-.5)))*(1.-u)*(1.-u)*smoothstep(0.,.1,u)*smoothstep(-radius,0.,farZ-dist)*smoothstep(0.,radius*.8,dist);
                vec3 hue=mix(vec3(.02,.24,.95),vec3(.55,.94,1.06),smoothstep(.35,.9,gas*(.55+.9*fine)));
                col=mix(col,hue,.85*gas*(1.-person));
                col+=hue*.35*gas*(1.-person);
            }
        }
        if(z>0. && z-radius<farZ && r<5.){
            float visibility=smoothstep(-radius,0.,farZ-z)*smoothstep(0.,radius*.81,z);
            float aim=smoothstep(140.,161.,time)*(1.-smoothstep(164.,181.,time));
            visibility*=1.-aim*.45;
            vec2 xy=tangent(plane,Orb.xyz);
            vec2 polar=xy/max(.001,length(xy));
            float a=atan(xy.y,xy.x+.00001);
            float curl=flow(polar*4.+vec2(r*2.2-live*.064,live*.014));
            float fire=flow(polar*13.+vec2(r*4.-live*.17,curl*3.));
            // Everything alive sends its light in. Short drops, never long threads, that speed up near the surface.
            float draw=smoothstep(16.,44.,time)*(1.-smoothstep(150.,166.,time));
            if(draw>.001 && r>1.){
                float lane=a*46./6.283185;
                vec2 key=vec2(mod(floor(lane),46.),5.1);
                float u=fract(time*(.017+.017*hash(key))+hash(key+3.));
                float tail=(r-1.-3.9*(1.-u*u))/((.09+.2*u)*(.7+.9*hash(key+12.)));
                float heft=hash(key+12.);
                heft*=heft;
                float line=glow((fract(lane)-.3-.4*hash(key+6.))*r*mix(30.,9.,heft)/(.35+sat(tail)));
                float shaft=step(0.,tail)*(1.-smoothstep(.15,1.,tail))*smoothstep(0.,.16,u)*step(.34,hash(key+9.));
                col+=visibility*(1.-person)*draw*line*shaft*(.5+.6*heft+.9*u*u)*(ice*.8+snow*.75*(1.-sat(tail*1.6)));
            }
            // A cool luminous limb gathers into a bow wave on release.
            float crest=r-1.-.035*(curl-.5);
            float nose=smoothstep(.07,.84,dot(plane,Vector.xyz))*smoothstep(190.,215.,time);
            float limb=glow(crest*19.)*(.56+.28*curl+.48*nose);
            float pulse=glow((r-1.-1.16*fract(live/48.))*13.)*smoothstep(.47,.81,curl);
            col+=visibility*(1.-.95*person)*(ice*(.36*glow((r-.97)*2.8)+limb*.44)
                    +cyan*(.21*glow(crest*9.)+.12*pulse)
                    +snow*limb*(.25+.36*launch));
            if(r<1. && z-radius*sqrt(1.-r*r)<farZ){
                vec3 n=plane-ray*sqrt(1.-r*r);
                vec3 plasma=sun(n,live,r);
                float cloud=flow(n.xz*4.6+vec2(n.y*2.-live*.018,n.y*3.7+live*.021));
                float lightning=glow((cloud-.53)*72.)*smoothstep(.38,.74,fire);
                // Hot interior with a narrow cool limb. Keep the current below the surface.
                float core=1.-smoothstep(.45,.98,r+.06*(cloud-.5));
                float rim=smoothstep(.84,1.,r);
                vec3 skin=mix(vec3(.14,.86,1.),vec3(.035,.36,.98),rim);
                vec3 back=col;
                col=mix(skin,snow*1.16,core);
                float eddies=flow(n.xy*6.2+vec2(n.z*2.3+live*.041,cloud-live*.06));
                float caustic=glow((eddies-.49)*26.)*smoothstep(.38,.78,r);
                col+=(plasma*.18+ice*lightning*.28)*(.4+.6*rim);
                col+=vec3(.35,.5,.61)*caustic*(.41+.45*beat);
                col+=snow*(.09*beat+.36*glow((r-.966)*30.)+launch*.17);
                col=mix(back+ice*.3,col,1.-smoothstep(.93,1.,r));
                // At full size the rim dips below the raised hands. Keep the caster readable.
                col=mix(col,back,person);
            }
        }
        col+=launch*(1.-person)*vec3(.025,.069,.11)*(.42+.58*glow(length(at-.5)*4.));
    }
    // How much of this pixel the fireball hides. Later ground light and dust stay behind it.
    float dome=0.;
    vec3 shell=vec3(0.);
    // Sky below the horizon inside the blast is a wall whose mesh is still on its way. Stand-in stone
    // on the crater sphere, where that wall will appear, keeps the hollow closed.
    if(State.y==2. && time>232. && depth>=.999999 && ray.y<-.01){
        float z=dot(Orb.xyz,ray);
        float off=Orb.w*Orb.w-dot(Orb.xyz,Orb.xyz)+z*z;
        if(off>0. && z+sqrt(off)>0.){
            vec3 p=ray*(z+sqrt(off))-Orb.xyz;
            vec3 cell=floor(p);
            float grain=hash(cell.xz+cell.y*vec2(.37,.71));
            float strata=noise(p.xz*.07+p.y*.11);
            float lit=.62+.38*smoothstep(-1.,.3,-p.y/Orb.w);
            vec3 stone=mix(vec3(.2,.2,.21),vec3(.37,.36,.35),.65*strata+.35*grain)*lit;
            // Above the impact point the far side may be open air behind a ridge.
            col=mix(col,stone*(1.-.45*impact),smoothstep(0.,40.,off)*(1.-smoothstep(-24.,-10.,p.y)));
        }
    }
    if(State.y==2. && time<272.){
        float hit=max(0.,time-226.);
        float radius=9.+(Orb.w*1.02-9.)*(1.-exp(-.17*hit));
        vec3 center=Orb.xyz+vec3(0.,.16*hit,0.);
        float z=dot(center,ray);
        vec3 plane=(ray*z-center)/radius;
        vec2 xy=tangent(plane,center);
        float r=length(plane);
        float flash=exp(-.62*hit);
        float reach=length(world-Orb.xyz);
        float front=11.+hit*2.42;
        float wake=smoothstep(front-26.,front,reach)*step(reach,front);
        col+=impact*ice*(glow((reach-front)*.28)*.85+(1.4*glow((reach-front)*.8)+.34*wake*wake)*(1.-smoothstep(18.,34.,hit))+.63*glow(reach*.035));
        if(z>0. && r<2.6){
            // Relief on the near hemisphere. The grain rolls outward and up with the gas.
            vec3 n=r<1.?plane-ray*sqrt(1.-r*r):plane/r;
            float roll=hit*.05;
            float a=flow(n.xy*2.3+n.z*vec2(1.4,-1.1)-vec2(0.,roll)+3.);
            float b=flow(n.zy*5.1+n.x*vec2(-2.7,1.9)+a*1.1-vec2(0.,roll*1.7));
            // The fine octave cuts flame edges into the blobs. Without it the ball looked like marbled glass.
            float c=flow(n.xz*10.+b*1.2+vec2(roll*.8,n.y*7.-roll*2.4));
            float lobes=.5*a+.3*b+.2*c;
            // Tongues of fire break the outline while it is hot, or it closes into a glass marble.
            float tongue=smoothstep(.52,.78,flow(xy/max(r,.01)*2.7+vec2(7.,roll*2.)))*(1.-smoothstep(10.,24.,hit));
            float edge=r-(.44+.3*smoothstep(2.,12.,hit))*(lobes-.42)-.14*(c-.45)-.34*tongue;
            // Its skin comes apart as it cools. A crisp rim made it a glass marble.
            float thaw=smoothstep(2.,12.,hit);
            float solid=1.-smoothstep(.87-.42*thaw,.985,edge);
            float cut=smoothstep(9.,30.,hit);
            solid*=smoothstep(cut-.1,cut+.1,lobes*1.25+.06);
            solid*=smoothstep(-.3,.02,(farZ-z)/radius+sqrt(max(0.,1.-r*r)));
            float heat=smoothstep(.3,.74,1.62*exp(-hit*.058)-.66*r+3.1*(lobes-.46));
            vec3 gas=mix(vec3(.01,.07,.42),vec3(.05,.62,1.),smoothstep(.34,.48,lobes));
            // Paler licks on top, or the ball turns into one flat blue once the white heat is gone.
            gas=mix(gas,vec3(.42,.88,1.02),smoothstep(.5,.6,.55*lobes+.45*c));
            gas=mix(gas,vec3(.95,1.,1.),heat);
            gas+=vec3(.42,.85,1.)*glow((edge-.86)*21.)*.16*(1.-thaw);
            dome=solid*(1.-smoothstep(22.,33.,hit));
            col=mix(col,gas,dome);
            // Glare outside the shell, strongest in the first ticks.
            // Gone before the edge of the drawn disc, or the glow ends in a hard circle.
            float glare=impact*(1.-smoothstep(1.4,2.5,r))*(1.-smoothstep(9.,24.,hit))*smoothstep(-1.3,0.,(farZ-z)/radius);
            float jet=lances(atan(xy.y,xy.x+.0001),r*.84,17.,17.)*(1.-smoothstep(1.,6.,hit));
            float pillar=glow(xy.x*(8.+7.*b))*smoothstep(-.16,.26,xy.y)*(1.-smoothstep(1.1,2.5,r));
            col+=glare*(1.-.8*solid)*(ice*(.8*glow((r-.9)*3.4)+.3*glow(r*.8))+vec3(.7,.97,1.)*(.6*jet+.55*pillar));
            col+=vec3(1.)*flash*(1.-smoothstep(.5,2.2,r));
            shell=col;
        }
        // Heat recedes across the newly exposed crater wall.
        float heatAge=hit-1.1-reach*.19;
        float residual=smoothstep(0.,2.,heatAge)*(1.-smoothstep(3.,17.,heatAge));
        if(residual>.001 && reach<Orb.w*1.08) {
            float veins=flow((world.xz+world.y*.46)*.31+vec2(hit*.034,0.));
            col+=vec3(.14,.52,1.)*residual*(1.-smoothstep(Orb.w*.66,Orb.w*1.08,reach))
                *(.29+glow((veins-.48)*27.)*.57);
        }
        col+=flash*vec3(.18,.36,.51)*glow(length(at-.5)*1.84);
    }
    col=mix(col,shell,dome);
    if(State.y==2. && time>228.){
        float hit=time-226.;
        float ball=Orb.w*1.04*(1.-exp(-.16*(hit-3.))), seen=farZ;
        col=surges(col,ray,farZ,Orb.xyz,Orb.w,hit,sat(Vector.w*2.));
        if(Vector.w>.002){
            // Look past whatever still stands inside the ball: walls without a mesh cut square windows into it.
            float mid=dot(Orb.xyz,ray), half_=ball*ball-dot(Orb.xyz,Orb.xyz)+mid*mid;
            if(half_>0.) seen=mix(farZ,max(farZ,mid+sqrt(half_)),sat(Vector.w*1.5)*smoothstep(0.,.3*ball,farZ-max(0.,mid-sqrt(half_))));
            // The fireball hides the first ticks. Before that the hollow is a small blue marble inside it.
            col=mix(col,dissolve(col,ray,seen,Orb.xyz,ball,hit,1.-Vector.w),smoothstep(6.,14.,hit));
        }
        col=vapour(col,ray,seen,Orb.xyz+vec3(0.,2.,0.),Orb.w*1.5,hit*.026,.55,.45*smoothstep(14.,30.,hit)*(1.-smoothstep(60.,92.,hit))
                *smoothstep(.65,1.15,length(Orb.xyz)/(Orb.w*1.5)));
    }
    if(fire>0.) col=wave(col,ray,farZ,world,time);
    if(State.y==3. && waveExit()>.333 && length(Vector.xyz)<(abs(Vector.w)>1.5?238.:158.))
        col=afterglow(col,ray,farZ,time);
    if(fract(State.w)>.1){
        float hit=State.y==2.?time-226.:State.y==1.?time-191.:State.y==3.?time-2.6:max(now-62.,0.)<3.?now-62.:now-111.;
        vec3 from=State.y>0. && State.y<4.?Orb.xyz:Actor.xyz+vec3(0.,1.1,0.);
        // The throw gets a single frame, the later burst only the dark one: the first blow of each scene is the loudest.
        if(State.y==0. && now>100.) hit+=hit>=0.?1.:0.;
        if(hit>=0. && hit<(State.y==1.?1.:2.8) && (State.y>0.?State.y<4.:intro>.5)) col=slam(col,hit,from,person);
    }
    fragColor=vec4(col,1.);
}
