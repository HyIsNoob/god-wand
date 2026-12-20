#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Unclip;
uniform vec4 Actor; // relative feet, instinct clock
uniform vec4 Orb;   // relative source, radius
uniform vec4 State; // cast clock, kind, aura, depth available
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

void main(){
    vec3 src=texture(Scene,at).rgb;
    float depth=State.w>.5 ? texture(Depth,at).r : 1.;
    vec4 pos=Unclip*vec4(at*2.-1.,depth*2.-1.,1.);
    vec3 world=pos.xyz/max(pos.w,.00001);
    vec3 ray=normalize(world);
    float farZ=length(world), t=Actor.w, time=State.x;
    float intro=smoothstep(-.5,8.,t)*(1.-smoothstep(198.,223.,t));
    float rise=smoothstep(32.,80.,t)*(1.-smoothstep(115.,137.,t));
    float nearEye=smoothstep(129.,155.,t)*(1.-smoothstep(192.,205.,t));
    float surge=State.y==1. ? smoothstep(0.,140.,time) : 0.;
    float impact=State.y==2. ? 1.-smoothstep(228.,260.,time) : 0.;
    float fire=State.y==3. ? sat(Orb.w) : 0.;
    float charge=State.y==4. ? sat(Orb.w) : 0.;
    vec3 local=world-Actor.xyz;
    float d=length(local.xz);
    float person=(1.-smoothstep(.35,.68,d))*step(.02,local.y)*step(local.y,2.12);
    float shade=max(max(intro*.78,surge*.77),max(impact*.8,fire*.48+charge*.24));
    float vignette=dot(at-.5,at-.5);
    float luma=dot(src,vec3(.25,.65,.1));
    vec3 night=mix(src,vec3(luma),.66)*vec3(.21,.28,.56)+vec3(.014,.012,.053);
    vec3 col=mix(src,night,sat(shade*(1.14+vignette*.7))*(1.-person*.69));
    col*=1.-vignette*shade;
    if(intro>0. && abs(local.y)<.16 && d<6.5) {
        vec2 g=local.xz;
        float edge=flow(g*1.7);
        vec2 cell=stone(g*(1.4+.17*d)+.09*noise(g*9.));
        float area=(1.-smoothstep(2.7,5.6,d+edge*1.6))*intro;
        float split=1.-smoothstep(.018,.066,cell.x);
        float rim=glow(58.*(cell.x-.07));
        vec3 rock=vec3(.14,.16,.24)*(.62+cell.y*.68+edge*.4)*(.45+src.g);
        rock*=.55+.45*smoothstep(.5,2.,d);
        rock+=vec3(.26,.32,.44)*rim*.32;
        rock=mix(rock,vec3(.008,.012,.029),split);
        rock+=mix(violet,ice,edge)*split*(.14+rise*1.9)*sat(1.4-d*.28);
        col=mix(col,rock,area);
    }
    float along=dot(Actor.xyz+vec3(0,1,0),ray);
    vec3 delta=ray*along-Actor.xyz;
    float x=length(delta.xz);
    float y=delta.y;
    float visibility=smoothstep(-.48,.12,farZ-along)*step(.1,along);
    if(intro>0.){
        float r=length(delta-vec3(0,.67,0));
        float shell=(1.-smoothstep(42.,65.,t))*visibility;
        float sp=.93+.065*sin(t*.28);
        col+=shell*(ice*glow(6.*(r-sp))*.5+vec3(.8,.93,1.)*glow((r-sp)*85.));
        col+=glow(r*1.7)*vec3(.7,.79,1.)*.55*shell;
        if(nearEye>.0){
            float f=flow(at*vec2(23.,5.)-vec2(0,t*.067));
            col=mix(col,col*vec3(.44,.5,.86)+ice*f*.15,nearEye*(1.-person));
            col+=ice*nearEye*.34*pow(sat(f+.18),5.)*(1.-person);
        }
    }
    float aura=max(State.z,rise);
    if(aura>.001 && along>0. && x<5. && y>-.8 && y<12.){
        float h=2.46+rise*6.;
        float u=sat(y/h);
        float a=dot(delta.xz,normalize(vec2(ray.z,-ray.x)+.00001));
        vec2 uv=vec2(a*6./(1.+rise*1.8),y*1.57-t*.112);
        float field=flow(uv+vec2(.57*noise(uv*.7),0));
        float flame=flow(uv*1.97+vec2(.4,t*.05));
        float width=(.52+.23*sin(u*3.14)+rise*1.43)*(.36+field*1.13);
        float cap=smoothstep(-.16,.18,y)*(1.-smoothstep(.54+field*.3,1.15,u))*step(y,h*1.15);
        float border=x-width*(1.-.61*pow(u,3.));
        float v=cap*aura*visibility*(1.-smoothstep(.69+rise*1.5,1.18+rise*3.,x))*(.75+.25*rise);
        vec3 hue=mix(violet,ice,sat(flame*1.65-rise*.52));
        col+=v*hue*(glow(border*4.)*.78+glow((border+.14)*9.)*.5);
        col+=v*vec3(.82,.95,1.)*(glow((border+.085)*29.)+.7*glow((border+.27+flame*.13)*42.));
        col+=v*vec3(.38,.65,1.)*pow(sat(field*flame*2.1),3.)*glow(x*.94);
        col+=aura*ice*glow(d*1.7)*.42*step(abs(local.y),.22);
    }
    if(State.y==1.){
        float radius=max(.1,Orb.w), z=dot(Orb.xyz,ray);
        vec3 plane=(ray*z-Orb.xyz)/radius;
        float r=length(plane);
        if(z>0. && z-radius<farZ){
            float visible=smoothstep(-radius,.0,farZ-z);
            col+=ice*(.43*glow(4.*(r-1.))+.25*glow(1.4*(r-1.)))*visible;
            if(r<1. && z-radius*sqrt(1.-r*r)<farZ){
                vec3 n=plane-ray*sqrt(1.-r*r);
                vec2 uv=n.xy+vec2(.32,-.45)*n.z;
                float w=flow(uv*4.+vec2(time*.026,-time*.013));
                float v=flow(uv*8.+w*2.-vec2(time*.032,time*.024));
                float veins=glow((v-.46)*51.)+.54*glow((w-.55)*47.);
                float core=sat(1.13-r*r*1.14+(v-.52)*.47);
                vec3 plasma=mix(vec3(.015,.061,.42),vec3(.028,.60,1.),core);
                plasma+=vec3(.82,.41,.18)*pow(core,3.8);
                plasma+=vec3(.34,.65,.89)*veins*(.32+.62*w);
                plasma+=ice*glow((r-.95)*66.)*.6+vec3(.94,1.,1.)*glow((r-.993)*130.);
                col=plasma;
            }
        }
        col+=ice*glow(length(world-Orb.xyz)/radius*1.15)*1.13;
    }
    if(impact>0.){
        float tHit=time-226.;
        float rHit=1.+23.*smoothstep(0.,17.,tHit);
        float z=dot(Orb.xyz,ray);
        vec3 v=(ray*z-Orb.xyz)/rHit;
        float turbulence=flow(v.xy*4.-vec2(0.,tHit*.045));
        float ball=length(v)-.26*(turbulence-.5);
        if(z>0. && farZ>z-rHit && ball<1.7){
            float front=glow((ball-1.)*18.);
            float fold=flow(v.xy*10.+turbulence*4.-tHit*.07);
            vec3 gas=mix(vec3(.07,.16,.7),vec3(.28,.84,1.),fold);
            gas+=vec3(.65,.76,1.)*glow(23.*(fold-.48));
            gas=mix(gas,vec3(.92,1.,1.),1.-smoothstep(.1,.95,ball));
            col=mix(col,gas,(1.-smoothstep(.94,1.07,ball))*impact);
            col+=vec3(.12,.61,1.)*front*impact;
        }
        float wave=abs(length(world-Orb.xyz)-tHit*1.6);
        col+=ice*impact*(glow(wave*.48)+.52*glow(length(world-Orb.xyz)*.04));
    }
    if(fire+charge>0.){
        vec3 dir=normalize(Orb.xyz-Actor.xyz-vec3(0,1.17,0));
        float v=max(0.,dot(world-Orb.xyz,dir));
        float dist=length(world-Orb.xyz-dir*v);
        col+=ice*(fire*glow(dist*.34)*.8+charge*glow(length(world-Orb.xyz)*.74)*.7);
    }
    fragColor=vec4(col,1.);
}
