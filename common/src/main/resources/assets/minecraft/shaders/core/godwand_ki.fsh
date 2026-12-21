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
    float radius=(first?.084:.184)*(.29+.71*p)*(1.+.075*pulse)*(silver?.96:1.);
    vec3 hue=silver?vec3(.27,.46,1.):vec3(.03,.43,1.);
    float compress=Vector.x;
    radius*=1.-.44*compress;
    col*=1.-.32*compress;
    float d=length(world-Orb.xyz);
    float light=glow(d/(.55+1.4*p));
    float u=fract(time*.059);
    float band=glow((d-1.-(1.-u)*4.)*6.)*sin(3.14159*u);
    col+=hue*strength*(light*(.09+.18*p+.021*pulse)+.21*band*p);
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
    float endPhase=waveExit();
    float tailPhase=min(1.,endPhase*3.);
    float gain=sat(scale*1.55)*(1.-smoothstep(.33,1.,endPhase));
    float kick=1.-smoothstep(3.,11.,time);
    float base=first?.083:.29;
    float slope=(first?.093:.17)*(silver?1.055:1.);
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
    float s=clamp((slope*C-base*B)/max(.000001,base*A-slope*B),0.,neck);
    if (-B/A>neck) s=min(-B/A,len);
    vec3 point=Orb.xyz+axis*s;
    float z=dot(point,ray);
    float radius=min(scale*(first?.72:.62),base+slope*s);
    // Ease the shoulder of the column without animating its silhouette.
    float shoulder=1.-smoothstep(0.,.37,abs(s-neck)/max(.01,neck));
    radius*=1.-.073*shoulder;
    float d=length(ray*z-point)/radius;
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
        float hot=1.-smoothstep(width-.05,width+.29,x);
        vec3 body=mix(light,white*(silver?1.04:1.15),hot);
        body=mix(body,deep+.21*light,smoothstep(.49,1.15,x));
        col=mix(col,body,vis*(1.-smoothstep(.69,1.19,x)));
        col+=vis*(deep*.37+light*.28)*glow((x-.69)*2.4);
        // A short fork rides each pressure pulse instead of tracing the full beam.
        if(s>base && d>.61 && d<1.48){
            float seed=floor(age*.43)+step(0.,tangent(ray*z-point,axis).x)*37.;
            float path=.96+.33*fracture(s*1.6,seed)+.15*fracture(s*5.3,seed+7.);
            float flicker=sin(fract(age*.43)*3.14159)*smoothstep(.46,.72,noise(vec2(.65*slip,seed)));
            col+=vis*white*flicker*smoothstep(base,base*5.,s)*(glow((d-path)*51.)+.32*glow((d-path)*13.));
        }
        float crest=1.+1.84*max(0.,v);
        float taper=smoothstep(-.02,.018,v)*(1.-smoothstep(.06,.32,v));
        float slash=glow((d-crest)*24.)*taper;
        float echo=glow((d-crest+.2)*48.)*head;
        float shock=glow((d-crest)*6.)*head;
        col+=vis*(white*(slash+echo*.76)+light*shock)*smoothstep(0.,.08,track);
    }
    // A bore can already extend beyond its near lip. Shade the visible
    // surface inside the cone, never the sky or an unrelated foreground wall.
    float bore=min(scale*(first?.72:.62),base+slope*trail);
    if(trail>.55 && terrain<1.75*bore && farZ<z+radius && State.w>.5){
        float radial=terrain/max(.01,bore);
        float grain=noise((world.xz+world.y*.63)*1.4-time*.071);
        float heat=1.-smoothstep(.22,.91,radial+.17*(grain-.5));
        float splash=glow((radial-.82+.45*(grain-.5))*3.);
        float lit=gain*(1.-tailPhase)*smoothstep(.55,1.46,trail);
        col=mix(col,white,heat*lit);
        col+=lit*(light*.72*splash+deep*.61*glow(radial*.84));
    }
    vec3 foreground=col;
    vec3 tip=Orb.xyz+Vector.xyz;
    float hit=1.-smoothstep(silver?238.:158.,silver?240.:160.,len);
    float cap=min(scale*(silver?.81:1.21),len*(first?.102:.158));
    if(len>1.){
        float pulse=.84+.12*exp(-fract(time*.2)*6.)+.44*smoothstep(.29,.77,endPhase);
        // Let the contact flare spill over the struck surface, including sloped terrain.
        float depth=dot(tip,ray);
        // Allow light on the actual receiving surface while blocking nearer silhouettes.
        float dist=length(world-tip)/max(.1,cap);
        float occlusion=max(1.-smoothstep(.38,1.21,dist),smoothstep(-.21*cap,-.01*cap,farZ-depth));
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
        // A short, hard outward impulse followed by a low billowing contact cloud.
        float punch=max(0.,time-4.4);
        if(contact>.01 && punch<12.){
            float shockRadius=.27+2.92*(1.-exp(-punch*.27));
            float grain=noise((world-tip).xy*1.3+(world-tip).z*.82);
            float edge=glow((dist-shockRadius+.13*(grain-.5))*17.)*smoothstep(.13,.62,grain);
            col+=contact*mix(white,light,.4)*edge*(1.-smoothstep(2.,12.,punch));
        }
        // The leading edge has a hot point. Reserve broad illumination for contact.
        if(contact>.01){
            col=kiLight(col,ray,farZ,tip,cap*pulse,time,hit,(silver?.16:.39)*contact,false,silver);
        }
        float zHit=dot(tip,ray);
        if(!first && time<6.3 && zHit>0. && zHit-cap<farZ){
            float r=length(ray*zHit-tip)/max(.01,cap);
            float flash=(1.-smoothstep(4.,6.3,time))*occlusion*(silver?.65:1.);
            col+=flash*(white*glow(r*2.4)*1.44+light*glow(r*1.49)*.83);
        }
        if(contact>.0 && zHit>0. && zHit-2.*cap<farZ && cap>.01){
            vec3 plane=(ray*zHit-tip)/cap;
            float r=length(plane);
            if(r<3.2){
                vec2 xy=tangent(plane,tip);
                float a=atan(xy.y,xy.x+.00001);
                float spikes=lances(a,r,21.,floor(time*.4));
                float rays=lances(a+.8,r*.75,11.,floor(time*.26));
                float vis=smoothstep(-1.7,.0,(farZ-zHit)/cap)*contact;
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
    col=kiLight(col,ray,farZ,Orb.xyz,base*(1.06+.43*kick),time,kick,gain*(1.-smoothstep(0.,.25,tailPhase)),false,silver);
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
    float impact=State.y==2. ? 1.-smoothstep(246.,291.,time) : 0.;
    float fire=State.y==3. ? sat(Orb.w)*(1.-smoothstep(.05,1.,waveExit())) : 0.;
    float charge=State.y==4. ? sat(Orb.w) : 0.;
    vec3 local=world-Actor.xyz;
    float d=length(local.xz);
    float person=actorMask(local);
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
    float height=(1.+Lean.y)*(1.-rest*.065);
    force*=1.-.14*rest;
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
            float curl=glow((x-radius*sin(turn))*9.)*smoothstep(-.54,.91,cos(turn));
            vec3 gas=mix(vec3(.16,.054,.61),vec3(.06,.43,1.),f);
            gas*=core*(.8+g)+.58*glow((z-1.)*3.);
            gas+=vec3(.66,.91,1.)*(rim+.67*sparks+curl*.84+.93*core*smoothstep(.3,.71,f));
            float weight=release*vis*front*smoothstep(-.09,.15,y);
            col=mix(col,vec3(.021,.018,.103),weight*.78*sat(gas.b));
            gas+=vec3(.45,.49,.64)*core*glow((z-.53)*4.)*smoothstep(.43,.72,g);
            col+=weight*gas/(1.+.31*gas);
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
        col+=force*(1.-.18*rest-.74*activeState)*outflow(ground,t,release)*glow(local.y*9.)*(1.-body);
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
        float gain=force*(.68+.32*height)*crop*(1.-activeState*(.36+.42*body));
        float dodge=smoothstep(.04,.33,length(Lean.xyz))*activeState;
        gain*=1.+.38*dodge;
        float extent=(.62+.38*height)*(1.-.09*activeState)*pulse*(1.09+.09*sin(t*.24)+.14*release+.14*Wake.w-.09*speed);
        extent*=1.+.14*activeState+.08*rest;
        // Allow air to open up between the silhouette and the moving plumes.
        gain*=1.-.24*activeState;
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
                p.y/=height*pulse*(1.07-.10*speed-.12*Wake.w);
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
        col=mix(col,vec3(.009,.018,.094),gain*vis*sat(light.b*.83)*.94);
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
        vec3 pearl=mix(vec3(.47,.39,1.),vec3(.89,.94,1.),smoothstep(.21,1.38,liftEnergy));
        light=mix(light,pearl*liftEnergy,activeState*.73);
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
    if((charge+fire)>0. && Vector.w>0.){
        // Preserve the skin texels under the blue bounce from the palms.
        float fill=person*(charge*.65+fire)*glow(length(world-Orb.xyz)*1.31);
        col+=fill*(src*vec3(.59,.83,1.)+vec3(.05,.11,.14));
    }
    if(State.y==4.) col=gatherWave(col,ray,farZ,world,time);
    if(State.y==1.){
        float radius=max(.1,Orb.w);
        float lift=smoothstep(6.,27.,time);
        float launch=smoothstep(188.,192.,time)*(1.-smoothstep(192.,199.,time));
        float compression=smoothstep(177.,188.,time)*(1.-smoothstep(188.,193.,time));
        radius*=1.-.087*compression;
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
                 +person*(src*.21+vec3(.04,.08,.14))*smoothstep(.24,2.,local.y));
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
            visibility*=1.-aim*.97;
            vec2 xy=tangent(plane,Orb.xyz);
            vec2 polar=xy/max(.001,length(xy));
            float a=atan(xy.y,xy.x+.00001);
            float curl=flow(polar*4.+vec2(r*2.2-time*.064,time*.014));
            float fire=flow(polar*13.+vec2(r*4.-time*.17,curl*3.));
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
                col=mix(skin,snow*1.16,core);
                float eddies=flow(n.xy*6.2+vec2(n.z*2.3+time*.041,cloud-time*.06));
                float caustic=glow((eddies-.49)*26.)*smoothstep(.38,.78,r);
                col+=(plasma*.18+ice*lightning*.28)*(.4+.6*rim);
                col+=vec3(.35,.5,.61)*caustic*(.41+.45*beat);
                col+=snow*(.09*beat+.49*glow((r-.966)*44.)+launch*.17);
            }
        }
        col+=launch*(1.-person)*vec3(.025,.069,.11)*(.42+.58*glow(length(at-.5)*4.));
    }
    if(State.y==2. && time<272.){
        float hit=max(0.,time-226.);
        float shock=1.-exp(-hit*.19);
        float radius=14.+(max(23.,Orb.w*1.13)-14.)*shock;
        vec3 center=Orb.xyz+vec3(0.,2.+.24*hit,0.);
        float z=dot(center,ray);
        vec3 plane=(ray*z-center)/radius;
        vec2 xy=tangent(plane,center);
        float r=length(plane);
        float flash=exp(-.81*hit);
        float reach=length(world-Orb.xyz);
        float front=11.+hit*2.42;
        col+=impact*ice*(glow((reach-front)*.85)*1.57+.63*glow(reach*.035));
        if(z>0. && r<3.8){
            float visible=smoothstep(-radius*.38,0.,farZ-z+radius*sqrt(max(0.,1.-r*r)));
            float strength=impact*visible*(1.-smoothstep(14.,30.,hit));
            float a=atan(xy.y,xy.x+.0001);
            float f=flow(xy*3.6-vec2(0.,hit*.077));
            float g=flow(xy*10.+2.*f-hit*.058);
            float contour=r+.38*(f-.5)+.17*(g-.5);
            float breakUp=smoothstep(1.2,13.,hit);
            contour+=breakUp*(.16*sin(a*7.+f*4.)+.21*(g-.38));
            float heat=1.-smoothstep(.16,.92,contour);
            float crack=glow((g-.52)*33.);
            vec3 gas=mix(vec3(.022,.071,.29),vec3(.02,.63,1.),smoothstep(.29,.73,g));
            gas+=vec3(.35,.93,1.)*crack;
            gas=mix(gas,vec3(1.,1.,.96),heat);
            col=mix(col,gas,(1.-smoothstep(.92,1.09,contour))*strength*(1.-breakUp*.95));
            float jet=lances(a,r*.84,17.,17.)*(1.-smoothstep(1.,6.,hit));
            float pillar=glow(xy.x*(10.+12.*g))*smoothstep(-.16,.26,xy.y)*(1.-smoothstep(1.1,3.,r));
            float blast=.69*glow((contour-.97)*9.)+.36*glow((r-1.47+.09*g)*22.)*smoothstep(.35,.67,f);
            strength*=1.-.86*breakUp;
            col+=strength*(ice*(blast+.63*glow(xy.x*3.6)*glow(r*.69))
                      +vec3(.7,.97,1.)*(jet*.74+pillar*.79+glow((contour-.96)*42.)+.48*glow(xy.y*38.)*glow(xy.x*.81)));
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
    if(State.y==2. && time<307.){
        float age=time-226.;
        float spread=max(6.,Orb.w)*(1.-exp(-age*.22));
        vec3 center=Orb.xyz+vec3(0.,min(9.,age*.19)-3.,0.);
        float z=dot(center,ray);
        vec3 offset=(ray*z-center)/max(1.,spread);
        float r=length(offset);
        if(z>0. && r<1.68 && farZ>z-spread*1.38){
            vec2 uv=tangent(offset,center);
            float fine=flow(uv*9.+vec2(.017*age,-.041*age));
            float plume=flow(uv*3.2+vec2(fine,-age*.021));
            float edge=r+.32*(plume-.5)+.17*(fine-.5);
            float envelope=smoothstep(3.,15.,age)*(1.-smoothstep(28.,62.,age));
            float depthMask=smoothstep(-1.1,.24,(farZ-z)/max(1.,spread));
            float density=(1.-smoothstep(.71,1.34,edge))*(.37+.58*plume);
            float scatter=glow((edge-.9)*5.)*fine;
            vec3 ash=mix(vec3(.085,.106,.16),vec3(.49,.51,.52),plume*.7+fine*.3);
            ash+=ice*(scatter*.34+.21*glow(r*2.))*exp(-age*.032);
            // The centre clears before the heavier material along the lip.
            float opening=smoothstep(10.,29.,age)*(1.-smoothstep(.26,.96,edge));
            float thick=envelope*density*depthMask*(1.-.87*opening)*.78;
            // Unmeshed sections have no depth. Keep a dense, uneven back wall
            // through the last wave of client chunk rebuilds.
            float back=smoothstep(4.,14.,age)*(1.-smoothstep(65.,81.,age))
                      *(1.-smoothstep(.96,1.32,edge))*smoothstep(1.,1.42,(farZ-z)/max(1.,spread));
            col=mix(col,ash,max(thick,back));
        }
    }
    if(fire>0.) col=wave(col,ray,farZ,world,time);
    if(State.y==3. && waveExit()>.333 && length(Vector.xyz)<(abs(Vector.w)>1.5?238.:158.))
        col=afterglow(col,ray,farZ,time);
    fragColor=vec4(col,1.);
}
