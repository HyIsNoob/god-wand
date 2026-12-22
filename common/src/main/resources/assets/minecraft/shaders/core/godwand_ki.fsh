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
    float flare=(fan+1.4*spear)*(.74+.43*burst)*(.47+.62*power)*(collecting?.34:.56);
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

vec3 wave(vec3 col,vec3 ray,float farZ,vec3 world,float time){
    float scale=Orb.w, len=length(Vector.xyz);
    if(scale<.001) return col;
    bool first=Vector.w<0., silver=abs(Vector.w)>1.5;
    vec3 deep=silver?vec3(.13,.13,.64):vec3(.008,.073,.74);
    vec3 light=silver?vec3(.38,.72,1.):vec3(.028,.74,1.);
    vec3 white=vec3(.87,.98,1.);
    float struck=1.-smoothstep(silver?238.:158.,silver?240.:160.,len);
    float endPhase=waveExit();
    float tailPhase=min(1.,endPhase*3.);
    float gain=sat(scale*1.55)*(1.-smoothstep(.33,1.,endPhase));
    float kick=1.-smoothstep(3.,11.,time);
    float base=first?.083:.29;
    float slope=(first?.074:.17)*(silver?1.055:1.);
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
    float neck=clamp((scale*(first?.72:.62)-base)/slope,0.,len);
    float s=(slope*C-base*B)/max(.000001,base*A-slope*B);
    // Past the shoulder this section is pinned to one point, and anything drawn by distance closes into a glass ball.
    float free=-B/A>neck?1.:1.-smoothstep(0.,.3*neck,s-neck);
    s=clamp(s,0.,neck);
    if (-B/A>neck) s=min(-B/A,len);
    vec3 point=Orb.xyz+axis*s;
    float z=dot(point,ray);
    float radius=min(scale*(first?.72:.62),base+slope*s);
    // Ease the shoulder of the column without animating its silhouette.
    float shoulder=1.-smoothstep(0.,.37,abs(s-neck)/max(.01,neck));
    radius*=1.-.073*shoulder;
    float d=length(ray*z-point)/radius;
    if(first) {
        float train=sin(5.2*log(s+.35)-time*1.25);
        d/=1.+smoothstep(.15,1.4,s)*(.17*train+.1*sin(11.*log(s+.35)-time*2.3));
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
        col+=gain*(1.-tailPhase)*light*strength*breaks*shear*smoothstep(.2,2.6,trail);
    }
    float shadeCaster=1.-.72*(1.-smoothstep(.44,.91,length((world-Actor.xyz).xz)));
    col+=gain*(1.-tailPhase)*shadeCaster*light*(glow(terrain/(1.+.53*scale))*.48+pressure*kick*.69);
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
    if(z>0. && z-radius<farZ && d<3.6){
        float along=s/max(.001,len);
        // Taper from the closest axial section. Using the offset surface instead
        // can fold the silhouette back on itself at oblique viewing angles.
        float flight=1.-smoothstep(4.,6.3,time);
        if(flight>.001 && !first){
            float tipDist=(len-s)/max(.1,radius);
            d/=mix(1.,.62+.38*smoothstep(0.,2.6,tipDist),flight);
        }
        float vis=gain*smoothstep(-radius,0.,farZ-z)*smoothstep(-.08,.0,along-1.09*tailPhase);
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
            if(!first) drift*=1.-smoothstep(silver?5.:12.,silver?19.:42.,airPos);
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
        x+=(first?1.9:1.)*(.3*(fibre-.5)+.13*(fine-.5))*smoothstep(.12,.55,d)*smoothstep(0.,first?.35:1.2,s);
        // The throat stays hot, the far column thins to a spear.
        if(first) width-=.09+.13*smoothstep(1.5,14.,s)-.17*glow((fract(s*.11-time*.16)-.5)*7.);
        // The core drives right into the wall. Without this the far end closes like a glass dome.
        float ram=struck*smoothstep(len-2.6*radius,len-.3*radius,s)*smoothstep(4.,6.,time);
        width+=.47*ram;
        float hot=1.-smoothstep(width-.05,width+.29,x);
        vec3 body=mix(light,white*(silver?1.04:1.15),hot);
        body=mix(body,deep+.21*light,smoothstep(.49,1.15,x));
        col=mix(col,body,vis*(1.-smoothstep(.69,1.19,x)));
        col+=vis*(1.-.7*ram)*(deep*.37+light*.28)*glow((x-.69)*2.4);
        // A short fork rides each pressure pulse instead of tracing the full beam.
        if(s>base && d>.61 && d<1.48){
            float seed=floor(age*.43)+step(0.,tangent(ray*z-point,axis).x)*37.;
            float path=.96+.33*fracture(s*1.6,seed)+.15*fracture(s*5.3,seed+7.);
            float flicker=sin(fract(age*.43)*3.14159)*smoothstep(.46,.72,noise(vec2(.65*slip,seed)));
            col+=vis*free*white*flicker*smoothstep(base,base*5.,s)*(glow((d-path)*51.)+.32*glow((d-path)*13.));
        }
        // Rings on the far part of a wide column stack up around its end.
        float close=free*(first?1.-smoothstep(2.,8.,s):1.-smoothstep(silver?6.:26.,silver?22.:60.,s));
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
    // A bore can already extend beyond its near lip. Shade the visible
    // surface inside the cone, never the sky or an unrelated foreground wall.
    float bore=min(scale*(first?.72:.62),base+slope*trail);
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
    col=kiLight(col,ray,farZ,Orb.xyz,base*(1.06+.43*kick+(first?1.5:.3)*(1.-smoothstep(2.,5.5,time))),time,kick,gain*(1.-smoothstep(0.,.25,tailPhase)),false,silver);
    if(first){
        // A flare in the palms swallows the round butt of the column.
        vec3 off=(ray*oz-Orb.xyz)/base;
        vec2 xy=tangent(off,Orb.xyz);
        float r=length(xy), spikes=lances(atan(xy.y,xy.x+.0001),r*.42,17.,floor(time*.45));
        col+=gain*(1.-tailPhase)*step(0.,oz)*(1.-smoothstep(1.4,3.8,r))*(white*(.5*glow(r*1.2)+.28*spikes)+light*.33*glow(r*.7));
    }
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
    float a=.39*h-t*.036-Lean.w;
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
float actorMask(vec3 p) {
    float vertical=step(.035,p.y)*(1.-smoothstep(1.86,1.97,p.y));
    float upright=1.-smoothstep(.05,.2,length(Lean.xyz));
    float width=1.04-upright*(.22+.18*smoothstep(1.37,1.86,p.y));
    return vertical*(1.-smoothstep(width-.36,width,length(p.xz)));
}

float silhouette(vec2 uv) {
    vec4 q=Unclip*vec4(uv*2.-1.,texture(Depth,uv).r*2.-1.,1.);
    vec3 p=q.xyz/max(q.w,.00001)-Actor.xyz;
    return actorMask(p);
}

// The active state wears a drawn flame: a blue rim, a pale body and a white lick, open behind the caster.
// x and y are in the caster's upright plane, already bent by the lean and the lagging wake.
vec4 mantle(float x,float y,float t,float push) {
    float h=max(0.,y);
    float shape=.84*pow(sat(1.-h/3.1),.7)*(1.-.34*exp(-h*3.2));
    float side=clamp(x*2.6,-1.,1.), climb=t*(.125+.04*push);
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
    vec3 hue=mix(vec3(.24,.56,1.),mix(vec3(.55,.85,1.),vec3(.8,.95,1.02),smoothstep(.2,.55,v)),mid);
    hue=mix(hue,vec3(.96,1.,1.03),lick);
    float cover=max(.5*rim,max(.74*mid,.98*lick))*mix(1.,open_,mid*(1.-.7*lick))*(.85+.35*fine);
    return vec4(hue,sat(cover)*(1.-smoothstep(2.3,3.4,h)));
}

// Cool silver edge on the actual player silhouette, including the gap under the arms.
float edging(float mask,float scale) {
    vec2 du=vec2(1.,0.)*scale/vec2(textureSize(Scene,0));
    vec2 dv=vec2(0.,1.)*scale/vec2(textureSize(Scene,0));
    float neighbors=silhouette(at+du)+silhouette(at-du)+silhouette(at+dv)+silhouette(at-dv);
    return sat(abs(4.*mask-neighbors));
}
vec3 afterglow(vec3 col,vec3 ray,float farZ,float time){
    // The last contact stays in world space as the camera returns to the shoulder.
    {
        bool finished=State.y==5.;
        float age=finished?time:waveExit()*9.-3.;
        vec3 pos=finished?Orb.xyz:Orb.xyz+Vector.xyz;
        float envelope=smoothstep(0.,5.,age)*(1.-smoothstep(9.,18.,age));
        float radius=min(length(pos)*.23,Orb.w*1.62);
        if(radius>.05 && envelope>.001){
            float z=dot(ray,pos);
            vec3 delta=ray*z-pos;
            if(z>0. && length(delta)<radius*2.65 && farZ>z-radius*1.5){
                vec2 uv=tangent(delta,pos)/radius;
                uv.y-=.13+age*.043;
                vec2 q=uv*vec2(1.07,1.68);
                float f=flow(q*2.5+vec2(age*.032,-age*.049));
                float g=flow(q*6.3+f*2.6);
                float r=length(q)-.64*(f-.41)-.26*(g-.5);
                float cover=1.-smoothstep(.37,1.24,r);
                float occlusion=smoothstep(-1.5,-.04,(farZ-z)/radius);
                vec3 haze=mix(vec3(.07,.088,.145),vec3(.47,.59,.73),.68*f+.32*g);
                haze+=ice*(glow((r-.68)*8.)*.24+glow(r*2.5)*.63)*(1.-age/18.);
                col=mix(col,haze,cover*occlusion*envelope*.89);
            }
            col=pressureDust(col,ray,farZ,pos,age,radius*1.43,envelope*.78,ice);
        }
    }
    return col;
}

// Rushing tongues of drawn flame: 0 in the gaps, 1 at the tips. The second octave bites the edge.
float tongue(float h,float q,float seed) {
    // Saw teeth: each lick swells as it climbs and snaps off above its tip.
    float x=h+1.3*noise(vec2(h*.6,seed))+.5*q, id=hash(vec2(floor(x),seed)), u=fract(x);
    float lick=pow(u,1.4)*(1.-smoothstep(.62,1.,u))*(.1+1.35*id*id);
    float curl=noise(vec2(q*1.5+seed,h*1.4));
    return lick+.9*(curl-.5)+.55*(noise(vec2(q*4.2-seed+curl*2.,h*2.6))-.5)+.25*(noise(vec2(q*9.+seed,h*6.))-.5);
}

// Rounded banks of blown dust around the foot of the column, shaded in flat steps like painted smoke.
vec3 surge(vec3 col,vec3 ray,float farZ,float t,float body,float middle){
    float life=t-61.;
    if(life<0. || life>58.) return col;
    float spread=1.-exp(-life*.085), nearest=farZ;
    vec4 hit=vec4(0.);
    for(int i=0;i<26;i++){
        float k=float(i), id=hash(vec2(k,4.7)), tier=step(16.,k);
        float a=k*2.39996+.3*id;
        float size=(1.05+1.25*id)*(.35+.65*smoothstep(0.,9.,life))*(1.-tier*.25)*(1.-smoothstep(26.+16.*id,46.+12.*id,life));
        if(size<.05) continue;
        float dist=(2.3+(3.6+2.9*id)*spread)*(1.-.32*tier);
        vec3 c=Actor.xyz+vec3(cos(a)*dist,size*.34+tier*(.9+1.3*id)*spread+life*.012*id,sin(a)*dist);
        // Keep the near side low so the caster stays readable from every lens.
        size*=1.-.55*smoothstep(.2,.9,-dot(normalize(c.xz-Actor.xz),normalize(Actor.xz+.0001)));
        float z=dot(c,ray);
        vec3 off=ray*z-c;
        float r=length(off);
        // Banks between the lens and the caster would wall off the close shots.
        if(z<2. || r>size*1.4 || (z<middle && middle<9.)) continue;
        // Rolling lumps on the outline, turning upwards.
        vec2 q=tangent(off,c)/size;
        float lump=noise(q*2.4+vec2(k*3.7,-life*.045))+.5*noise(q*5.1+vec2(-life*.03,k))+.27*noise(q*11.+vec2(k,-life*.05));
        float edge=size*(.60+.42*lump);
        if(r>edge) continue;
        float front=z-sqrt(edge*edge-r*r)*.8;
        if(front>nearest) continue;
        vec3 n=normalize(ray*front-c+vec3(0.,(lump-.7)*size*.5,0.));
        vec2 inward=normalize(Actor.xz-c.xz);
        // Lit by the column from inside, sky-dark outside.
        float lit=dot(n,normalize(vec3(inward.x*.9,.75,inward.y*.9)))+.45*(lump-.75);
        float solid=smoothstep(edge,edge-.38*size-.004*z,r)*smoothstep(0.,.7,farZ-front);
        hit=vec4(hit.w<.5?lit:mix(hit.x,lit,solid),max(hit.y,solid),id,1.);
        if(solid>.5) nearest=front;
    }
    if(hit.w<.5) return col;
    float glowing=1.-smoothstep(107.,120.,t);
    vec3 dark=vec3(.11,.17,.46), mid=mix(vec3(.12,.2,.52),vec3(.17,.45,.98),glowing), top=mix(vec3(.3,.42,.75),vec3(.75,.95,1.06),glowing);
    vec3 smoke=mix(dark,mid,smoothstep(-.35,.2,hit.x));
    smoke=mix(smoke,top,smoothstep(.2,.72,hit.x));
    smoke=mix(smoke,vec3(1.06),glowing*smoothstep(.72,1.1,hit.x));
    return mix(col,smoke,hit.y*.94*(1.-body*step(length(Actor.xyz),nearest)));
}

// The awakening stands in a column of light. It is solved as a volume, because the burst
// swallows the lens and the shot then backs out through the wall.
vec3 pillar(vec3 col,vec3 src,vec3 ray,float farZ,float t,float body){
    float open=smoothstep(59.5,64.,t), shut=smoothstep(111.,122.,t);
    float needle=smoothstep(44.,57.,t)*(1.-open);
    float power=max(open*(1.-smoothstep(118.,124.,t)),needle);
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
        float swell=2.05+.42*exp(-max(t-62.,0.)*.21)*cos((t-62.)*.7)+.09*sin(t*.9);
        // One slow bulge of power climbs the column while the far shot holds.
        swell+=.7*glow((h-(t-80.)*1.1)*.2)*smoothstep(80.,84.,t);
        float skirt=1.9*exp(-h*.95)+.8*exp(-h*.24);
        float run=t*.17;
        vec4 lick=vec4(tongue(h*.21-run,q*.31,1.3),tongue(h*.27-run*1.3,q*.42,4.1),tongue(h*.36-run*1.7,q*.6,7.7),tongue(h*.5-run*2.2,q*.9,9.2));
        vec4 size=open*(1.-shut)*(vec4(1.3,1.12,.95,.74)*swell+vec4(1.05,.8,.55,.3)*skirt+lick*vec4(2.1,1.5,.95,.42))
                  +vec4(.16,.1,.06,.03)*needle+vec4(.3,.2,.12,.06)*open*shut;
        // A seen edge spans about one pixel at any distance.
        float soft=.012+.0021*middle;
        vec4 reach=sqrt(max(vec4(0.),size*size-b*b))/across;
        vec4 enter=max(vec4(0.),middle-reach), leave=min(vec4(farZ),middle+reach);
        // Inside a skin only its depth counts, or the lens would sit behind a flat blue card.
        vec4 outside=smoothstep(vec4(0.),vec4(.8),middle-reach);
        vec4 cover=smoothstep(vec4(0.),soft+vec4(.75,.42,.2,.12)*open*(1.-shut),size-b)*(1.-exp(-max(vec4(0.),leave-enter)*mix(vec4(0.,0.,.12,2.3),vec4(9.),max(outside,vec4(max(needle,shut))))))*power;
        // Past a ledge the flame must not hang below the ground it stands on.
        cover*=smoothstep(vec4(-1.1),vec4(-.25),ray.y*enter-Actor.y);
        float away=max(0.,b-size.x), front=smoothstep(-.4,.05,farZ-middle)*step(0.,middle);
        col+=src*vec3(.62,.86,1.25)*open*(1.-shut)*(1.5*exp(-.19*d)+.55*exp(-.045*d))*(1.-body);
        // The release sweeps the land around it. Only the far shot sees the whole ring.
        float ripple=(d-(t-62.)*.86-1.1*noise(vec2(a*3.,t*.1)));
        col+=(mix(ice,white,.4)*glow(ripple*1.25)+ice*.5*step(ripple,0.)*exp(ripple*.45))*open*(1.-smoothstep(80.,108.,t))*(1.-body)*step(farZ,200.);
        col+=mix(violet,ice,.45)*(.6*exp(-.85*away)+.2*exp(-.2*away))*power*front*(1.-body)*(1.-.8*needle);
        float fork=lances(a,d/1.75,19.,floor(t*.5))+.7*lances(a+.4,d/2.6,11.,floor(t*.31)+5.);
        col+=mix(ice,white,.55)*fork*open*(1.-shut)*glow(local.y*1.5)*(1.-body)*smoothstep(1.1,2.2,d);
        col=surge(col,ray,farZ,t,body,middle);
        for(int i=0;i<2;i++){
            // A few heavy darts of light shoot up beside the column, not a curtain of rain.
            float shell=4.1+1.9*float(i), half_=shell*shell-b*b;
            if(half_<=0.) continue;
            for(int j=-1;j<2;j+=2){
                float dist=middle+float(j)*sqrt(half_)/across;
                if(dist<.3 || dist>farZ || (j>0 && b<size.x)) continue;
                vec3 p=ray*dist-Actor.xyz;
                float count=11.+4.*float(i), lane=(atan(p.z,p.x+.00001)*.159155+.5)*count, id=hash(vec2(floor(lane),float(i)+2.7));
                float rise=fract(p.y*.052-t*(.026+.022*id)+id*7.3);
                float shape=smoothstep(.0,.5,rise)*(1.-smoothstep(.5,.56,rise));
                float width=abs(fract(lane)-.5)*6.2832*shell/count;
                float dart=(1.-smoothstep(.5,1.,width/(.19*shape+.0001)))*step(.02,shape)*step(.45,id)*smoothstep(-.1,.5,p.y)
                           *open*(1.-smoothstep(104.,114.,t));
                col=mix(col,mix(vec3(.2,.62,1.05),white,smoothstep(.35,.8,rise*2.*(1.-width/(.19*shape+.0001)))),dart);
            }
        }
        float grain=noise(vec2(q*2.7,h*.23-run*2.1)), vein=pow(1.-abs(2.*noise(vec2(q*4.9+1.7*grain,h*.31-run*2.9))-1.),5.);
        vec3 heart=mix(white,vec3(.66,.91,1.05),smoothstep(.56,.6,noise(vec2(q*3.1+7.,h*.13-run*2.3)))*smoothstep(.1,.75,b/max(size.w,.01)));
        col=mix(col,mix(vec3(.13,.09,.55),vec3(.10,.27,.92),grain),cover.x*(.45+.5*grain)*(1.-body));
        col=mix(col,mix(vec3(.05,.29,.98),vec3(.18,.62,1.06),grain)+vein*vec3(.25,.35,.2),cover.y*(1.-body));
        col=mix(col,mix(vec3(.30,.72,1.05),vec3(.68,.94,1.08),grain)+vein*.25,cover.z*(1.-body));
        col=mix(col,heart,cover.w*(1.-body));
        // Backlit, the caster is only an outline until the column lets go.
        float dark=smoothstep(60.,63.5,t)*(1.-smoothstep(107.,120.,t));
        col=mix(col,vec3(.008,.017,.05)+src*.07,dark*body*.95);
        if(body>0.) col+=mix(ice,white,.4)*dark*edging(body,2.2)*.85;
        for(int i=0;i<7;i++){
            // The last two hang high up as halos for the far shot. Wide bands of wind race around it, each on its own tilt.
            float k=float(i), born=61.+k*2.3;
            vec3 hub=Actor.xyz+vec3(0.,k>4.?9.+5.*(k-5.):.35+1.28*k,0.);
            vec3 n=normalize(vec3(.27*sin(k*2.4),k>4.?3.:1.,.27*cos(k*2.4)));
            float slope=dot(ray,n), dist=dot(hub,n)/(abs(slope)<.0001?.0001:slope);
            if(dist<.3 || dist>farZ || (dist>middle && b<size.y)) continue;
            vec3 p=ray*dist-hub;
            float wide=(k>4.?6.6+2.6*(k-5.):3.7+.8*mod(k*2.,5.))*(.45+.55*smoothstep(born,born+9.,t));
            float turn=fract(atan(p.z,p.x+.00001)*.159155*(mod(k,2.)*2.-1.)-t*(.031+.007*k)+k*.37);
            float arc=smoothstep(born,born+4.,t)*smoothstep(.3,.96,turn)*(1.-smoothstep(.97,.995,turn));
            // Brush stroke: fat at the leading end, drawn out to nothing, blue around a white middle.
            float off=abs(length(p)-wide-.12*sin(turn*19.))*max(abs(slope),.16);
            float fill=open*(1.-smoothstep(107.,121.,t));
            float shred=smoothstep(.1,.55,arc*1.25-.5*noise(vec2(turn*23.+k,off*9.)));
            float thick=(k>4.?.30:.17)*arc+.003*dist;
            col+=ice*.5*fill*shred*exp(-off/(thick*1.9))*smoothstep(.08,.3,abs(slope));
            col=mix(col,vec3(.24,.66,1.06),fill*shred*.9*(1.-smoothstep(thick*.5,thick*1.25,off)));
            col=mix(col,white,fill*shred*(1.-smoothstep(thick*.12,thick*.75,off)));
        }
    }
    // What is left of the column snaps shut on the chest.
    float star=smoothstep(116.,120.,t)*(1.-smoothstep(121.,133.,t));
    vec3 chest=Actor.xyz+vec3(0.,1.18,0.);
    float z=dot(chest,ray);
    if(star>.001 && z>0.){
        vec2 v=tangent(ray*z-chest,chest);
        col+=star*(white*(glow(v.y*39.)*glow(v.x*.95)+glow(v.x*39.)*glow(v.y*1.5))+ice*.75*glow(length(v)*3.6));
    }
    return col;
}

void main(){
    vec3 src=texture(Scene,at).rgb;
    float depth=State.w>.5 ? texture(Depth,at).r : 1.;
    vec4 pos=Unclip*vec4(at*2.-1.,depth*2.-1.,1.);
    vec3 world=pos.xyz/max(pos.w,.00001);
    vec3 ray=normalize(world);
    float farZ=length(world), t=Actor.w, time=State.x;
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
    float move=State.y==0. ? Vector.w : 0.;
    float warp=max(-move,max(fire*(.14+.68*(1.-smoothstep(0.,9.,time))),
                      max(impact*.43*(1.-smoothstep(227.,232.,time)),rise*.32)));
    if(warp>.001) col=wind(col,screen,warp,max(time,t),move<0.?vec3(.78,1.,1.):ice);
    if(move<0.) {
        float r=length(screen);
        float a=atan(screen.y,screen.x+.00001);
        float mask=smoothstep(.18,.57,r);
        float seed=hash(vec2(floor(a*17.),.87));
        float split=glow((fract(a*17.)-.5)*19.)*smoothstep(.24+.28*seed,.81,r);
        float rush=glow((r-.26-(1.+move)*.62-.044*sin(a*9.))*22.);
        col+=vec3(.42,.84,1.)*(-move)*mask*(.36*rush+split+.23*glow(5.*(r-.49)));
    }
    if((State.y==2. ? depth>=.999999 : farZ>90.) && (intro+surge+impact)>.001){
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
    // Once the beam clears, composite the distant smoke behind the caster.
    if(State.y==5.) col=afterglow(col,ray,farZ,time);
    float force=State.z*(1.-.85*max(charge,fire));
    float activity=sat(length(Wake.xyz)*1.22+length(Lean.xyz)*1.8+Wake.w+abs(sin(Lean.w*.5)));
    float activeState=smoothstep(157.,193.,t)*(1.-max(charge,fire));
    float rest=activeState*(1.-activity);
    // A duck keeps more than half of the flame, or the aura blinks off and on through a barrage.
    float height=(1.+.6*Lean.y)*(1.-rest*.065);
    force*=1.-.14*rest;
    float body=actorMask(local);
    // The face catches light from the rising field, with a cooler shadow under the chin.
    if(intro>.0 && body>0.) {
        float side=dot(local.xz,vec2(-toward.y,toward.x));
        float key=smoothstep(-.33,.36,side+.16*(local.y-1.))*(1.+.17*portrait*sin(t*.41));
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
            col=mix(col,nebula*.63,quiet*.28);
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
            float curl=glow((x-radius*sin(turn)+1.5*(f-.5)+.9*(g-.5))*6.)*smoothstep(-.54,.91,cos(turn))*smoothstep(.36,.62,g);
            vec3 gas=mix(vec3(.16,.054,.61),vec3(.06,.43,1.),f);
            gas*=core*(.8+g)+.58*glow((z-1.)*3.);
            gas+=vec3(.66,.91,1.)*(rim+.67*sparks+curl*.84+.93*core*smoothstep(.3,.71,f));
            float weight=.4*release*vis*front*smoothstep(-.09,.15,y);
            col=mix(col,vec3(.021,.018,.103),weight*.78*sat(gas.b));
            gas+=vec3(.45,.49,.64)*core*glow((z-.53)*4.)*smoothstep(.43,.72,g);
            col+=weight*gas/(1.+.31*gas);
            // Secondary pressure front travelling up and away, never pinned to the shoulders.
            float rho=length(vec2(x,h*.57));
            float wave=glow((rho-(t-62.)*.43)*6.)*(1.-smoothstep(3.5,7.,rho));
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
        col+=force*(1.-.18*rest-.74*activeState)*outflow(ground,t,release)*glow(local.y*9.)*(1.-body);
        col+=ice*force*(1.-.5*activeState)*Wake.w*glow((d-.64-(1.-Wake.w)*2.6)*7.)*glow(local.y*12.)*(1.-body);
    }
    if(force>.001 && along>0. && abs(x)<2.9 && y>-1.5 && y<5.3) {
        float speed=sat(length(Wake.xyz));
        vec2 sideAxis=vec2(-toward.y,toward.x);
        float drift=dot(sideAxis,Lean.xz*mix(clamp(y/height,0.,1.42),.45*pow(clamp(y/height,0.,1.7),1.6),activeState)+Wake.xz*smoothstep(.1,2.7,y)*.78);
        float pulse=1.+.035*sin(t*.143)+.018*sin(t*.307);
        float foot=glow(d*1.9)*step(abs(local.y),.022);
        float crop=(1.-smoothstep(1.75,2.87,abs(x)))*smoothstep(-1.46,-.27,y)
                     *(1.-smoothstep(3.48,5.25,y));
        float gain=force*(.68+.32*height)*crop*(1.-activeState*(.2+.5*body));
        float dodge=smoothstep(.04,.33,length(Lean.xyz))*activeState;
        gain*=1.+.38*dodge;
        float extent=(.62+.38*height)*(1.-.09*activeState)*pulse*(1.09+.09*sin(t*.24)+.14*release+.14*Wake.w-.09*speed);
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
                float history=smoothstep(.06,2.68,level);
                p.xz-=Lean.xz*min(1.42,level)+Wake.xz*history*.78;
                p.y-=Wake.y*history*.54;
                p.xz/=extent;
                float taper=smoothstep(.91,3.08,level);
                p.xz*=1.+activeState*taper*.67;
                p.y/=height*pulse*(1.07-.10*speed-.12*Wake.w)*(1.+.16*activeState);
                float front=1.-smoothstep(farZ-.12,farZ+.12,dist);
                float clearFace=1.-body*smoothstep(.45,1.33,p.y);
                float alpha=front*mix(1.,.32*clearFace,body)*smoothstep(.04,.43,dist);
                // Bands of cooler air create gaps between the upward silver currents.
                float lift=noise(p.xz*3.6+vec2(level*.72-t*.054,-level*1.32+t*.086));
                float breakup=smoothstep(.23,.69,lift);
                light+=current(p,t,release)*alpha*mix(1.,.13+.95*breakup*breakup,activeState);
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
                    float tongues=smoothstep(.34+.21*sat(h/3.),.79,field);
                    float steam=mix(smoothstep(.41,.83,field),tongues,activeState)*plume;
                    float thread=glow((field-.62)*53.)*plume;
                    float cap=(1.-smoothstep(1.3,3.91-1.12*activeState,h+.59*r-1.1*(field-.5)))*smoothstep(0.,.27,h);
                    float curl=glow((r-.96-.32*sin(h*2.8-t*.31+grain))*8.);
                    light+=alpha*cap*(1.-.58*rest)*(1.-.42*activeState)*(1.-smoothstep(1.4,1.86,r))*(vec3(.085,.48,1.)*steam*(.83+.74*curl)
                            +vec3(.47,.87,1.)*thread*.45);
                }
            }
        }
        float halo=glow((x-drift)*1.14)*smoothstep(-.16,.18,y)*(1.-smoothstep(1.21,3.,y/height));
        col*=1.-.75*foot*force;
        col=mix(col,mix(vec3(.009,.018,.094),vec3(.5,.77,1.),activeState),gain*vis*sat(light.b*.83)*mix(.94,.62,activeState));
        if(charge+fire>0.){
            // Sample in world space around the spine. Screen-aligned cells used
            // to slide across the skin when the camera swept past the palms.
            vec3 spine=ray*clamp(dot(Actor.xyz+vec3(0.,1.,0.),ray),0.,farZ)-Actor.xyz;
            vec2 field=spine.xz*4.+vec2(spine.y*.85-t*.055,spine.y*1.25-t*.091);
            float flame=noise(field);
            light*=mix(1.,.54+.49*smoothstep(.29,.74,flame),max(charge,fire));
        }
        // Let the moving silver ridges shine through a softer violet base.
        float liftEnergy=dot(light,vec3(.15,.55,.30));
        vec3 pearl=mix(vec3(.3,.6,1.),vec3(.93,.98,1.),smoothstep(.16,1.1,liftEnergy));
        light=mix(light,pearl*liftEnergy,activeState*.73);
        if(activeState>0.) {
            float bend=y/height;
            vec4 fire_=mantle((x-drift)/(1.+.16*dodge),bend,t,activity);
            float show=activeState*State.z*vis*(1.-.26*rest)*fire_.a*(1.-smoothstep(1.4,2.,abs(x-drift)));
            col=mix(col,fire_.rgb,show);
            light*=1.-.45*activeState;
        }
        vec3 auraLight=light*vec3(.56,.47,.47);
        // Compress highlights before they clip to white around the head and hands.
        auraLight=auraLight/(1.+auraLight*vec3(.31,.17,.14));
        col+=gain*(auraLight+vec3(.064,.21,.51)*halo*vis);
        col+=ice*foot*force*(1.-.18*rest-.58*activeState)*.52*smoothstep(.21,.6,d);
        if(abs(local.y)<.024) {
            float vapor=flow(local.xz*vec2(4.,3.)+vec2(.05*t,.024*t));
            col+=force*(1.-.84*activeState)*ice*glow((d-.63)*5.)*(.09+.36*vapor);
        }
        if(State.w>.5 && (body>.0 || vis>.0) && abs(x)<1.5 && y<2.36){
            float edge=edging(body,1.6);
            float rim=edging(body,5.);
            col+=force*(1.-.98*activeState)*(1.-.81*max(charge,fire))*smoothstep(.04,.21,y)*(vec3(.86,.97,1.)*edge*.87+ice*rim*.34);
        }
    }
    if(t>44. && t<133.) col=pillar(col,src,ray,farZ,t,body);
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
        float beat=.56+.44*sin(time*.21+1.17*sin(time*.098));
        // Cold uplight on the casting circle, warm skin highlights beneath the palms.
        float ground=glow(d*.38)*glow(local.y*12.);
        float swirl=noise(local.xz*2.3+time*.062);
        float ripple=glow((d-3.8*fract(1.-time*.052)-swirl*.24)*12.);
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
        if(z>0. && z-radius<farZ && r<5.){
            float visibility=smoothstep(-radius,0.,farZ-z)*smoothstep(0.,radius*.81,z);
            float aim=smoothstep(140.,161.,time)*(1.-smoothstep(164.,181.,time));
            visibility*=1.-aim*.45;
            vec2 xy=tangent(plane,Orb.xyz);
            vec2 polar=xy/max(.001,length(xy));
            float a=atan(xy.y,xy.x+.00001);
            float curl=flow(polar*4.+vec2(r*2.2-time*.064,time*.014));
            float fire=flow(polar*13.+vec2(r*4.-time*.17,curl*3.));
            // Everything alive sends its light in. The lances speed up as they near the surface.
            float draw=smoothstep(16.,44.,time)*(1.-smoothstep(150.,166.,time));
            if(draw>.001 && r>1.){
                float lane=a*46./6.283185;
                vec2 key=vec2(mod(floor(lane),46.),5.1);
                float u=fract(time*(.017+.017*hash(key))+hash(key+3.));
                float tail=(r-1.-3.9*(1.-u*u))/((.3+1.15*u)*(.7+.9*hash(key+12.)));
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
            float pulse=glow((r-1.-1.16*fract(time/48.))*13.)*smoothstep(.47,.81,curl);
            col+=visibility*(1.-.95*person)*(ice*(.36*glow((r-.97)*2.8)+limb*.44)
                    +cyan*(.21*glow(crest*9.)+.12*pulse)
                    +snow*limb*(.25+.36*launch));
            if(r<1. && z-radius*sqrt(1.-r*r)<farZ){
                vec3 n=plane-ray*sqrt(1.-r*r);
                vec3 plasma=sun(n,time,r);
                float cloud=flow(n.xz*4.6+vec2(n.y*2.-time*.018,n.y*3.7+time*.021));
                float lightning=glow((cloud-.53)*72.)*smoothstep(.38,.74,fire);
                // Hot interior with a narrow cool limb. Keep the current below the surface.
                float core=1.-smoothstep(.45,.98,r+.06*(cloud-.5));
                float rim=smoothstep(.84,1.,r);
                vec3 skin=mix(vec3(.14,.86,1.),vec3(.035,.36,.98),rim);
                vec3 back=col;
                col=mix(skin,snow*1.16,core);
                float eddies=flow(n.xy*6.2+vec2(n.z*2.3+time*.041,cloud-time*.06));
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
        col+=impact*ice*(glow((reach-front)*.85)*1.57+.63*glow(reach*.035));
        if(z>0. && r<2.6){
            // Relief on the near hemisphere. The grain rolls outward and up with the gas.
            vec3 n=r<1.?plane-ray*sqrt(1.-r*r):plane/r;
            float roll=hit*.05;
            float a=flow(n.xy*2.3+n.z*vec2(1.4,-1.1)-vec2(0.,roll)+3.);
            float b=flow(n.zy*5.1+n.x*vec2(-2.7,1.9)+a*2.1-vec2(0.,roll*1.7));
            // The fine octave cuts flame edges into the blobs. Without it the ball looked like marbled glass.
            float c=flow(n.xz*10.+b*2.4+vec2(roll*.8,n.y*7.-roll*2.4));
            float lobes=.5*a+.3*b+.2*c;
            float edge=r-.44*(lobes-.42)-.14*(c-.45);
            float solid=1.-smoothstep(.87,.985,edge);
            float cut=smoothstep(9.,30.,hit);
            solid*=smoothstep(cut-.1,cut+.1,lobes*1.25+.06);
            solid*=smoothstep(-.3,.02,(farZ-z)/radius+sqrt(max(0.,1.-r*r)));
            float cool=smoothstep(9.,25.,hit);
            float heat=smoothstep(.3,.74,1.62*exp(-hit*.058)-.66*r+3.1*(lobes-.46));
            vec3 gas=mix(vec3(.01,.07,.42),vec3(.05,.62,1.),smoothstep(.34,.48,lobes));
            // Paler licks on top, or the ball turns into one flat blue once the white heat is gone.
            gas=mix(gas,vec3(.42,.88,1.02),smoothstep(.5,.6,.55*lobes+.45*c));
            gas=mix(gas,vec3(.95,1.,1.),heat);
            // Light from inside keeps the creases blue while the crust turns to ash.
            float lit=.42+.58*smoothstep(-.7,.8,n.y+.5*(lobes-.5));
            vec3 ash=mix(vec3(.13,.13,.15),vec3(.6,.57,.54),smoothstep(.27,.68,lobes+.3*(flow(n.xz*12.+b*2.6+vec2(roll*.8,n.y*9.))-.5)))*lit;
            ash+=ice*glow((lobes-.42)*22.)*.75*exp(-max(0.,hit-14.)*.09);
            gas=mix(gas,ash,cool*(1.-.55*heat));
            gas+=vec3(.42,.85,1.)*glow((edge-.86)*21.)*(1.-cool)*.16;
            dome=solid*(1.-smoothstep(22.,33.,hit));
            col=mix(col,gas,dome);
            // Glare outside the shell, strongest in the first ticks.
            float glare=impact*(1.-smoothstep(9.,24.,hit))*smoothstep(-1.3,0.,(farZ-z)/radius);
            float jet=lances(atan(xy.y,xy.x+.0001),r*.84,17.,17.)*(1.-smoothstep(1.,6.,hit));
            float pillar=glow(xy.x*(8.+7.*b))*smoothstep(-.16,.26,xy.y)*(1.-smoothstep(1.1,2.5,r));
            col+=glare*(1.-.8*solid)*(ice*(.8*glow((r-.9)*3.4)+.3*glow(r*.8))+vec3(.7,.97,1.)*(.6*jet+.55*pillar));
            col+=vec3(1.)*flash*(1.-smoothstep(.5,2.2,r));
            shell=col;
        }
        // Vent smaller plumes over the near lip after the initial outward pressure wave.
        if(hit>2. && hit<46.){
            vec3 flank=normalize(cross(vec3(0.,1.,0.),center)+vec3(.00001,0.,0.));
            float age=hit-2.;
            float spread=7.+Orb.w*.57*(1.-exp(-age*.114));
            float dust=smoothstep(1.,10.,age)*(1.-smoothstep(14.,34.,age))*.65;
            col=pressureDust(col,ray,farZ,Orb.xyz+flank*spread+vec3(0.,-age*.29,0.),age*.26,19.,dust*.81,ice);
            vec3 nearLip=Orb.xyz-normalize(center)*spread*.89;
            col=pressureDust(col,ray,farZ,nearLip+flank*5.,age*.48-1.,16.,dust*.65,ice);
            col=pressureDust(col,ray,farZ,nearLip-flank*10.-vec3(0.,age*.32,0.),age*.42-3.,12.,dust*.73,ice);
            col=pressureDust(col,ray,farZ,Orb.xyz-flank*spread*.85+vec3(0.,age*.18,0.),age*.39,13.,dust*.74,ice);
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
    // Suspended pulverised rock. Dust hangs in the hollow as the excavation
    // progresses, with a lower rolling front and finer grains catching the light.
    if(State.y==2. && time<332.){
        float age=time-226.;
        // Share of the crater still without walls, eased on the client.
        float murk=sat(Vector.w);
        float spread=max(6.,Orb.w)*(1.-exp(-age*.22));
        vec3 center=Orb.xyz+vec3(0.,min(9.,age*.19)-3.,0.);
        float z=dot(center,ray);
        vec3 offset=(ray*z-center)/max(1.,spread);
        float r=length(offset);
        // Nothing of this layer shows under the closed dome.
        bool under=murk>.97 && age>20. && length(ray*dot(Orb.xyz,ray)-Orb.xyz)<.5*Orb.w;
        if(!under && z>0. && r<1.68 && farZ>z-spread*1.38){
            vec2 uv=tangent(offset,center);
            float fine=flow(uv*9.+vec2(.017*age,-.041*age));
            float plume=flow(uv*3.2+vec2(fine,-age*.021));
            float edge=r+.32*(plume-.5)+.17*(fine-.5);
            float envelope=smoothstep(3.,15.,age)*(1.-smoothstep(38.,80.,age));
            float depthMask=smoothstep(-1.1,.24,(farZ-z)/max(1.,spread));
            float density=(1.-smoothstep(.71,1.34,edge))*(.37+.58*plume);
            float scatter=glow((edge-.9)*5.)*fine;
            vec3 ash=mix(vec3(.085,.106,.16),vec3(.49,.51,.52),plume*.7+fine*.3);
            ash+=ice*(scatter*.34+.21*glow(r*2.))*exp(-age*.032);
            // The centre clears before the heavier material along the lip.
            float opening=smoothstep(10.,29.,age)*(1.-smoothstep(.26,.96,edge))*(1.-murk);
            float thick=envelope*density*depthMask*(1.-.87*opening)*.78;
            // Unmeshed sections have no depth. Keep a dense, uneven back wall
            // through the last wave of client chunk rebuilds.
            float back=smoothstep(4.,14.,age)*(1.-smoothstep(65.,81.,age))
                      *(1.-smoothstep(.96,1.32,edge))*smoothstep(1.,1.42,(farZ-z)/max(1.,spread));
            col=mix(col,ash,max(thick,back));
        }
    }
    // The cooled fireball stays as a rolling dome of dust until the walls behind it exist,
    // then breaks open along its thin lobes. Same grain as the fireball, so one turns into the other.
    if(State.y==2. && Vector.w>.002 && time>230.) {
        float age=time-226.;
        float radius=Orb.w*1.1*(1.-exp(-.17*age));
        vec3 center=Orb.xyz+vec3(0.,.16*min(age,46.),0.);
        float z=dot(center,ray);
        vec3 plane=(ray*z-center)/radius;
        // Settling dust loses the ball: the foot spreads over the ground, the crown stays ragged.
        float slump=smoothstep(16.,48.,age), foot=smoothstep(.15,-.75,plane.y);
        plane.xz*=1.-.36*slump*foot;
        plane.y*=1.+.2*slump*smoothstep(0.,.8,plane.y);
        float r=length(plane);
        if(z>0. && r<1.7) {
            // A true sphere squeezes its grain into a ring at the rim. Wrap it on a wider one as it cools.
            float wide=mix(1.,1.72,smoothstep(7.,24.,age));
            float bulge=sqrt(max(0.,1.-r*r/(wide*wide))), roll=age*.05;
            vec3 n=r<wide?plane/wide-ray*bulge:plane/r;
            vec3 g=n*(1.+.62*(wide-1.)/.72);
            float a=flow(g.xy*2.3+g.z*vec2(1.4,-1.1)-vec2(0.,roll)+3.);
            float b=flow(g.zy*5.1+g.x*vec2(-2.7,1.9)+a*(2.1-1.5*slump)-vec2(0.,roll*1.7));
            float c=flow(g.xz*12.+b*(2.6-2.1*slump)+vec2(roll*.8,g.y*9.));
            // The camera hangs close to the dome, where coordinates on the ball stretch into rays towards the edge
            // of the view. Cool dust takes its grain from the plane of the picture.
            float cool=smoothstep(9.,26.,age);
            float reach=length(center);
            vec2 face=tangent(ray,center)*reach/(max(.2,z/reach)*radius*wide);
            a=mix(a,flow(face*3.4+vec2(1.7,-roll)),cool);
            b=mix(b,flow(face*7.6+a*.9+vec2(-roll*.8,3.)),cool);
            c=mix(c,.7*flow(face*15.+b*.8-vec2(0.,roll))+.3*noise(face*40.+b*2.),cool);
            float lobes=.6*a+.4*b, open=1.45*(1.-Vector.w);
            float billow=flow(n.xz*1.7+n.y*vec2(.9,-1.3)+vec2(-.012*age,5.));
            float ragged=(.34+.6*slump)*(lobes-.42)+.95*slump*(billow-.45)+.16*slump*(c-.4)+.1*slump;
            float solid=1.-smoothstep(.87-.2*slump,.985+.12*slump,r-ragged);
            solid*=smoothstep(open-.22,open,lobes*1.25+.1*c+.06);
            solid*=smoothstep(-.3,.02,(farZ-z)/radius+bulge)*smoothstep(4.,14.,age);
            float lit=.36+.64*smoothstep(-.6,.85,n.y+.7*(lobes-.5)+(.3+.3*slump)*(c-.5));
            vec3 dust=mix(mix(vec3(.15,.15,.17),vec3(.33,.32,.31),slump),vec3(.66,.63,.59),smoothstep(.24,.72,lobes+(.25+.3*slump)*(c-.5)))*lit;
            // A few big heads of smoke roll out over each other, sunlit crown and dark belly.
            float crown=.0001;
            vec4 head=vec4(0.);
            for(int i=0;i<12;i++){
                float k=float(i), wild=hash(vec2(k,4.7)), out_=sqrt((k+.5)/12.);
                float size=.27+.17*wild;
                vec2 at_=vec2(cos(k*2.4),sin(k*2.4))*out_*(.68+.0045*age)+vec2(0.,.0032*age*(.5+wild));
                vec2 o=(face-at_)/size+(vec2(a,b)-.45)*.95+(c-.4)*.22;
                float h=1.-dot(o,o);
                float top=size*sqrt(max(0.,h))+.42*(1.-out_)+.14*wild;
                // Weighted by height, so neighbours melt together instead of meeting at a cut edge.
                float weight=smoothstep(0.,.3,h)*exp(top*19.);
                crown+=weight;
                head+=weight*vec4(o,max(0.,h),wild);
            }
            head/=crown;
            float curl=flow(head.xy*2.1+vec2(head.w*9.,-age*.045));
            float sun=smoothstep(-.75,.85,head.y*.82-head.x*.3+.42*sqrt(head.z)+.55*(curl-.45)+.3*(c-.4));
            float shape=mix(.42,(.34+.92*sun)*(.52+.48*smoothstep(0.,.5,head.z)),smoothstep(0.,.12,head.z));
            vec3 rolled=mix(vec3(.4,.385,.38),vec3(.7,.665,.615),.35*lobes+.45*sun+.35*(c-.4))*shape;
            dust=mix(dust,rolled,.86*cool);
            dust+=ice*glow((lobes-.42)*22.)*.5*exp(-max(0.,age-14.)*.07);
            col=mix(col,dust,solid);
        }
    }
    col=mix(col,shell,dome);
    if(fire>0.) col=wave(col,ray,farZ,world,time);
    if(State.y==3. && waveExit()>.333 && length(Vector.xyz)<(abs(Vector.w)>1.5?238.:158.))
        col=afterglow(col,ray,farZ,time);
    fragColor=vec4(col,1.);
}
