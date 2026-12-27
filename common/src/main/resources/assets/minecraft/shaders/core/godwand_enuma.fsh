#version 150
in vec2 uv;
out vec4 fragColor;
uniform sampler2D Scene, Depth;
uniform mat4 InvVP, VP;
uniform mat3 ToWorld;
uniform float Clock, Charge, Sky, Flashes, Reach, Slope, Fade, Axial, Far, Bloom, Seed;
uniform vec3 Origin, Hilt, Blade, SpindleSide;
uniform float Draw, Inspect;
uniform float Transit, T, Lite, Age, Wind, Local, WaveFront, CutFlash;
uniform float Aim;
uniform vec3 Gate;
uniform vec2 Size;

float sat(float x) { return clamp(x,0.,1.); }
vec3 aimMark(vec3 c) {
    if(Aim<.5) return c;
    vec2 p=abs((uv-.5)*Size);
    float r=length(p);
    float mark=(1.-smoothstep(.5,1.6,abs(r-10.)))*(1.-smoothstep(3.,5.,min(p.x,p.y)));
    return mix(c,vec3(1.,.64,.23),.94*mark);
}
float sq(float x) { return x*x; }
float line(float d, float w) { return w*w/(w*w+d*d); }
// The jet leaves the blade as a point and flares into the full cone within two blocks.
float bore(float z) { return min(.05+.40*(1.-exp(-1.6*max(z,0.)))+.49*z,3.+Slope*z); }
float hash(vec2 x) {
    vec3 p=fract(x.xyx*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.x+p.y)*p.z);
}
float fog(vec2 x) {
    vec2 i=floor(x), f=fract(x);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),
               mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
// Two stationary shells around the pedestal. Sample in world space so
// the nearer embers cross the frame faster than the distant cloud banks.
vec3 orbitAir(vec3 eye, vec3 ray, float radius, float nearLayer) {
    float b=dot(eye,ray);
    vec3 p=(eye+ray*(sqrt(max(.001,b*b+radius*radius-dot(eye,eye)))-b))/radius;
    vec2 x=vec2(p.x+.51*p.z,p.y-.31*p.z)*vec2(2.7,5.4)+vec2(Seed,4.8*nearLayer);
    float cloud=.57*fog(x)+.29*fog(2.6*x+p.z*2.)+.14*fog(6.8*x);
    float band=p.y+.28*p.x-.21*p.z+.49*(cloud-.5);
    float veil=line(band,.19)*smoothstep(.25,.77,cloud);
    vec3 haze=vec3(.14,.023,.041)*smoothstep(.32,.78,cloud)
             +vec3(.43,.079,.028)*veil+vec3(.35,.061,.026)*line(band+.21,.021)*cloud;
    // Staggered sparks on the sphere, with no longitude seam.
    vec3 grid=p*mix(26.,11.,nearLayer)+vec3(Seed,0.,0.);
    vec3 cell=floor(grid);
    vec2 id=cell.xy+cell.z*vec2(37.,13.);
    float luck=hash(id);
    vec3 center=.24+.52*vec3(hash(id+3.),hash(id+7.),hash(id+17.));
    vec3 gap=(fract(grid)-center)*vec3(1.,.57,1.);
    float fall=1.-smoothstep(.1,.24,length(gap));
    float mote=smoothstep(.49,.99,luck)*fall*line(length(gap),.051+.029*nearLayer);
    return haze*(1.-.84*nearLayer)+vec3(1.35,.53,.19)*mote;
}
void main() {
    vec3 scene=texture(Scene,uv).rgb;
    vec3 surface=scene;
    fragColor=vec4(scene,1.);


    vec2 nd=2.*uv-1.;
    float raw=texture(Depth,uv).r;
    vec4 h=InvVP*vec4(nd,2.*raw-1.,1.);
    vec3 d=normalize(h.xyz);
    bool open=raw>=.999999; // nothing but sky behind this pixel
    float wall=open?Far:length(h.xyz)/max(.00001,h.w);
    vec3 worldDir=ToWorld*d;
    vec3 face=cross(dFdx(d*wall),dFdy(d*wall));
    face*=inversesqrt(max(dot(face,face),1.e-16));
    vec3 o=-Origin;
    float front=WaveFront;
    // Axial travel and ground contact follow simulation time throughout the hold.
    float flight=(Wind-20.)*.05;
    float clutch=smoothstep(.0,.082,T)*(1.-smoothstep(.126,.196,T));
    float flash=.74*Flashes*smoothstep(.166,.191,T)*(1.-smoothstep(.2,.229,T));

    float split=max(T-4.30,0.);
    float blow=1.-exp2(-15.*split);
    float pulse=Flashes*step(4.30,T)*exp2(-9.*split);
    float feed=1.-smoothstep(4.31,5.5,T); // the shaft crumbles over ~1.2 s
    float tail=1.-smoothstep(4.78,5.97,T);
    // The source runs dry first. A travelling fracture consumes the
    // currents from the hilt to the horizon, without scaling the volume.
    float rupture=(T-3.53)/.81;

    // Twisted star field, atmospheric falloff and illumination from the passing crest.
    float seal=smoothstep(228.,265.,Age)*(1.-smoothstep(.0,.22,T));
    float load=Charge*Sky*(1.-smoothstep(4.72,5.7,T));
    float awaken=smoothstep(2.27,3.89,Clock)*(1.-smoothstep(.04,.22,T));
    float tension=smoothstep(3.35,4.18,Clock)*(1.-smoothstep(4.19,4.61,Clock));
    vec3 point=o+d*wall;
    // World-space azimuthal projection. No longitude seam, polar pinch or
    // camera-relative rotation. Do not paint stars onto a wall or a low ceiling.
    float sky=step(.999999,raw)*smoothstep(-.49,-.02,worldDir.y);
    if(sky*load>.0001){
        vec3 toward=normalize(vec3(0.,52.,0.)-ToWorld*o+vec3(.0001));
        vec2 v=worldDir.xz/max(.56,1.+worldDir.y) - toward.xz/max(.7,1.+toward.y);
        float h=length(v);
        // A distorted spiral of hot gas cut by colder counter-rotating dust.
        float turbulence=fog(v*5.3+Seed+Clock*.11)-.5;
        float a=1.42*Clock+seal*4.2+4.62*h-.83*Charge+.27*turbulence+.08*sin(10.*h+Clock);
        vec2 p=mat2(cos(a),sin(a),-sin(a),cos(a))*v;
        vec2 cloud=p*vec2(2.65,6.1)+Seed;
        float folds=fog(cloud*1.8-Clock*.17);
        cloud+=vec2(.20*folds,.37*turbulence);
        float f=fog(cloud*1.31+Clock*.155)*.49+folds*.23+fog(cloud*6.7)*.16+fog(cloud*15.)*.085;
        if(Lite<.5) f+=fog(cloud*32.)*.035;
        vec2 star=v*109.+.44*p+Seed;
        float density=hash(floor(star));
        float dust=pow(density,18.)*line(length(fract(star)-.5),.052+.057*density);
        float arm=line(p.y+.037*sin(21.*h+Clock)+.09*turbulence,.042+.16*h);
        float soot=smoothstep(.16,.63,f+.21*turbulence);
        vec3 neb=vec3(.036,.007,.023)+vec3(.49,.036,.02)*soot*soot
                +vec3(.47,.071,.041)*arm*(.17+f*f)
                +vec3(.76,.32,.11)*smoothstep(.59,.88,f+.09*arm)*(.4+.6*awaken);
        float shear=sin(8.2*h+3.6*p.x+Clock*.69+6.*turbulence);
        neb*=.46+.54*smoothstep(-.81,.25,shear+f);
        neb+=vec3(1.,.92,.75)*dust*(.74+1.02*awaken);
        float sunset=(1.-smoothstep(-.14,.31,worldDir.y))*(.48+.32*soot);
        neb=mix(neb,vec3(.39,.145,.164)+.095*f+awaken*vec3(.52,.21,.07)*(.28+f),sunset);
        // A jagged seam follows the locked heading across the sky. The opening
        // travels with the front, then its two edges close from the horizon in.
        float along=d.z;
        float across=d.x;
        float noise=fog(vec2(along*12.+Seed,3.))-.5;
        float cracks=.086*noise+.047*(fog(vec2(along*41.,Seed))-.5)
                    +.026*(fog(vec2(along*140.,Seed))-.5)
                    +.008*(fog(vec2(along*490.,Seed))-.5);
        float advance=smoothstep(.17,.32,flight)*smoothstep(-.23,.12,along)
                    *(1.-smoothstep(.05+1.06*front/Reach,.20+1.06*front/Reach,along));
        float scar=advance*(1.-smoothstep(4.35,5.71,T+.38*along));
        float opening=(.016+.043*along+.044*noise)*scar;
        float cut=abs(across+cracks)-opening;
        float veins=sin(along*64.+noise*9.-T*7.);
        neb=mix(neb,vec3(.018,.002,.016),scar*(1.-smoothstep(-.004,.002,cut)));
        neb+=scar*(vec3(.94,.035,.054)*line(cut,.020)
                 +vec3(1.,.66,.47)*line(cut,.0026)*(.81+.24*veins)
                 +vec3(.37,.024,.007)*line(cut,.11));
        // Forks are anchored in the sky. Keep their jagged silhouettes between pulses.
        if (advance>.001 && Lite<.5 && cut>-.009) {
            float side=sign(across+cracks);
            float v=abs(across+cracks)-opening;
            float route=along*8.+v*side*3.7+Seed;
            float branch=fog(vec2(v*7.,side+Seed))-.5;
            route+=branch*1.45+.57*(fog(vec2(v*28.,Seed))-.5)
                   +.24*(fog(vec2(v*96.,side))-.5);
            float id=floor(route+.5);
            float spark=hash(vec2(id,side*7.+Seed));
            float activeFork=(1.-smoothstep(.0,.07+.43*spark,v))*smoothstep(.21,.89,spark)
                      *(.57+.43*sin(13.*T+id*7.+3.*v));
            float stroke=line(route-id,.023)+.31*line(route-id,.096);
            neb+=scar*activeFork*stroke*vec3(1.36,.49,.36);
        }
        // Light at the eye of the cloud remains above the caster until the swing.
        float iris=(1.-smoothstep(.0,.37,T))*smoothstep(.42,1.,Charge);
        float spiral=h-.22-.021*sin(17.*p.y+Clock*3.+5.*p.x);
        neb+=iris*(vec3(.92,.15,.046)*line(h,.124)
              +vec3(.84,.58,.37)*line(h,.052)
              +vec3(.32,.034,.017)*line(spiral,.019)*(1.-f));
        // An expanding hot eye; a second spiral shears across it instead of
        // painting a concentric outline around the sun.
        float eye=h+.12*turbulence+.047*sin(18.*p.y+.8*Clock);
        float glow=iris*(1.-.88*clutch);
        neb+=glow*(vec3(.83,.35,.125)*line(eye,.21)
            +vec3(.56,.15,.055)*line(eye-.37,.07)*(.34+f)
            +vec3(.58,.18,.043)*tension*(.22+f)*line(eye,.56));
        float spoke=atan(v.y,v.x+.00001)+h*1.22;
        float branchPhase=3.*spoke+1.18*fog(vec2(h*14.,Seed))
                          +.54*fog(vec2(h*51.,Seed))+.19*fog(vec2(h*141.,Seed));
        float fulgur=line(sin(branchPhase+floor(Clock*2.4)),.021);
        float arcLife=pow(sin(3.14159*fract(Clock*2.4)),4.);
        neb+=glow*arcLife*fulgur*vec3(1.38,.77,.54)*smoothstep(.14,.34,h)*(1.-smoothstep(.66,1.,h));
        // Cold counterflow persists around the compressed core.
        float inflow=fog(vec2(6.*h+Clock*3.,spoke*4.+Clock*2.));
        float vein=line(sin(3.*spoke+9.*h+Clock*5.+2.*inflow),.11);
        neb+=vec3(.56,.064,.019)*vein*inflow*iris;
        neb*=1.-seal*.72;
        scene=mix(scene,neb,sky*load);
    }
    scene*=mix(vec3(1.),vec3(.64,.46,.54),load*(1.-sky));
    // Colour script for the caster: the gate's darkness never fully lifts, the world sinks
    // steadily into crimson-black through the draw, stays dim behind the release so the beam
    // is the brightest value, then clears over the aftermath instead of snapping to daylight.
    float dusk=Local*Sky*smoothstep(10.,75.,Age)*(T<0.?1.:1.-smoothstep(4.88,5.65,T));
    scene*=mix(vec3(1.),vec3(.34,.13,.17),dusk*(.7+.25*sky));
    // The gate lies on a horizontal plane. Keep the reveal independent
    // of the blade socket while the player is still outside the frustum.
    if(Age<98.) {
        float dark=Local*smoothstep(0.,9.,Age)*(1.-.68*smoothstep(45.,72.,Age)-.32*smoothstep(80.,98.,Age));
        // Reveal the approaching sleeve before lifting the ambient darkness.
        float sleeve=line(length(ToWorld*point-(Gate-ToWorld*Origin+vec3(0.,.86,0.))),.51);
        scene*=1.-dark*.994*(1.-.94*sleeve*smoothstep(50.,64.,Age));
        scene+=dark*sleeve*surface*vec3(.39,.19,.03)*smoothstep(47.,62.,Age);
        float run=smoothstep(11.,33.,Age)*(1.-smoothstep(82.,97.,Age));
        float travel=Gate.y/min(-.0001,worldDir.y);
        if(run>.001 && worldDir.y<0. && travel>0. && travel<wall+.12) {
            vec2 q=(worldDir*travel-Gate).xz;
            float r=length(q)/(.01+.95*run);
            float a=atan(q.y,q.x+.00001);
            float u=Age*.067-.046*clamp(Age-67.,0.,13.)+.074*max(0.,Age-82.);
            float grain=fog(q*7.+u)+.36*fog(q*19.-u*2.);
            float twist=3.*a+9.*r-5.4*u+grain*2.;
            float ripple=r+.041*sin(twist)+.096*(grain-.65);
            float gold=0.;
            for(int i=0;i<4;i++) {
                float j=float(i);
                float life=fract(.59*u+.25*j);
                float wave=ripple-life*1.42+.031*sin(7.*a+j+u*4.);
                gold+=(line(wave,.014)+.36*line(wave,.062))*(1.-life)
                        *(.58+.42*sin(3.*a+u*6.+life*12.));
            }
            gold+=.41*line(ripple-.81,.038)*smoothstep(.23,.8,grain)
                  +.37*line(sin(twist),.24)*line(r-.61,.38);
            // Nested recessed rims rotate at different depths. Break the reflection into flecks.
            float inset=length(q+.052*worldDir.xz)/(.01+.76*run);
            float second=line(inset-.60+.055*sin(a*6.-u*4.),.022);
            float flecks=pow(fog(q*45.+vec2(u,-3.*u)),5.);
            gold+=.91*second+.37*line(ripple-.38,.048)+flecks*line(ripple-.66,.32)*4.;
            float well=(1.-smoothstep(.65,1.,r));
            float eddy=sin(4.*a+13.*r+4.*u+grain*3.);
            scene*=1.-well*run*.72;
            scene+=run*Bloom*(vec3(1.69,1.19,.42)*gold+vec3(1.,.58,.061)*
                (.49*line(ripple-1.,.134)+well*(.23+.14*eddy+grain*.23)+line(r,.27))
                +vec3(1.1,.87,.45)*line(r,.13));
        }
        vec3 gate=transpose(ToWorld)*Gate;
        float z=dot(gate,d);
        if(z>0. && z<wall+.2) {
            vec4 originClip=VP*vec4(gate,1.);
            vec2 lens=(nd-originClip.xy/max(.001,originClip.w))*vec2(Size.x/Size.y,1.);
            float wake=smoothstep(10.,19.,Age)*(1.-smoothstep(46.,76.,Age));
            float pulseGold=.58+.32*sin(Age*.41)+.42*line(Age-20.,3.);
            float sun=line(length(d*z-gate),.114);
            float mist=fog(lens*9.-Age*.09);
            scene+=wake*Bloom*(vec3(2.2,1.68,.66)*sun*pulseGold+
                 vec3(1.45,1.12,.45)*line(lens.y,.006)*line(lens.x,.73)*pulseGold+
                 vec3(.93,.58,.13)*line(lens.x,.18)*line(lens.y,.42)*mist);
        }
        vec3 relGate=worldDir*wall-Gate;
        float bounce=line(length(relGate.xz),1.68)*line(relGate.y,1.51);
        scene+=(surface+.045)*vec3(1.64,.74,.094)*bounce*run*(.77+.18*sin(Age*.31));

    }
    if(Age>73. && Age<113.) {
        vec3 rel=ToWorld*(d*wall)-Gate;
        float radius=length(rel.xz);
        float a=atan(rel.z,rel.x+.0001);
        float path=a*1.91+.27*fog(rel.xz*5.)+.094*fog(rel.xz*16.);
        float fork=line(fract(path)-.5,.008/(.22+radius));
        float run=smoothstep(76.,86.,Age-radius*2.)*(1.-smoothstep(89.,103.,Age));
        float shock=line(radius-.39*(Age-88.),.15)*(1.-smoothstep(89.,106.,Age));
        scene+=vec3(1.43,.28,.055)*line(rel.y,.29)*(run*fork+shock*.72);
    }
    scene*=1.-.22*seal;
    // Waiting for the shot. Every 3 s a pulse leaves the caster, shows the ground and the targets it
    // crosses in their own colours, then lets the storm close over them again.
    float wait=Local*smoothstep(280.,290.,Age)*(1.-smoothstep(0.,5.,Wind));
    if(wait>.001) {
        scene=mix(scene,surface,.16*wait);
        if(wall<.999*Far) {
            float away=length(point);
            float since=mod(Age-282.+max(0.,Wind),60.)-44.*pow(max(0.,away-3.)/(1.15*Reach),.6);
            float lit=wait*step(0.,since)*exp(-max(0.,since)/27.);
            float rim=wait*step(0.,since)*exp(-max(0.,since)/1.7);
            // Folds in inverse depth: zero on any flat face, so only outlines and block edges draw.
            vec2 px=1.5/Size;
            float fold=abs(texture(Depth,uv+vec2(px.x,0.)).r+texture(Depth,uv-vec2(px.x,0.)).r-2.*raw)
                      +abs(texture(Depth,uv+vec2(0.,px.y)).r+texture(Depth,uv-vec2(0.,px.y)).r-2.*raw);
            fold=smoothstep(.012,.09,fold*abs(InvVP[2][3]/h.w));
            scene=mix(scene,surface*vec3(1.16,1.03,.97)+vec3(.022,.014,.012),.74*lit);
            scene+=lit*fold*vec3(.62,.25,.09)*.55+rim*(vec3(.95,.36,.12)*.34+surface*.5);
        }
    }
    if(Wind>=0. && Wind<5.) {
        float snap=.16*smoothstep(0.,2.,Wind)*(1.-smoothstep(2.,5.,Wind));
        scene+=vec3(.93,.54,.093)*Flashes*Local*snap*line(length(nd),.68);
    }
    if(Age>259. && Age<277. && Wind<0.) {
        float bloom=.17*exp(-.37*abs(Age-274.))*Local*Flashes;
        scene+=vec3(.81,.51,.18)*bloom;
    }
    // Light is evaluated in the same basis as the real blade and the depth buffer.
    // Never expose a core through the player, a wall or the ceiling.
    if (Draw>.001 && T<.55) {
        float lengthB=max(.001,length(Blade));
        vec3 axis=Blade/lengthB;
        float top=clamp(-.46+2.2*Draw,.01,1.63956);
        vec3 tip=Hilt+Blade*top;
        float ca=dot(d,axis);
        float along=clamp((dot(Hilt,d)*ca-dot(Hilt,axis))/max(1.-ca*ca,.0001),0.,top*lengthB);
        vec3 lit=Hilt+axis*along;
        float rayT=dot(lit,d);
        float gap=length(d*rayT-lit);
        float seen=smoothstep(.02,.13,rayT)*(1.-smoothstep(wall-.03,wall+.12,rayT));
        // The part still under the gate gives no light, even when no ground hides it.
        float raised=Age<94. ? smoothstep(-.03,.04,(ToWorld*lit).y-Gate.y) : 1.;
        seen*=raised;
        float y=along/lengthB;
        float contact=length(Hilt+Blade*clamp(dot(d*wall-Hilt,axis)/lengthB,0.,top)-d*wall);
        float filigree=sin(3.14159*Draw);
        float engrave=smoothstep(1.02,1.7,Clock)*smoothstep(.32,.54,y);
        float ramp=1.-smoothstep(.21,.54,T);
        float spark=line(y-.712,.052)+line(y-1.17,.046);
        float facet=line(gap,.095)+.36*line(gap,.22);
        float close=raised*Inspect*(1.-smoothstep(.38,.85,length(lit)));
        float shroud=smoothstep(.18,1.31,wall)*close;
        // Rack focus: bright etched channels stand out from the warm, defocused world.
        if (shroud>.002 && Lite<.5) {
            vec2 blur=vec2(3.2,3.2)/Size;
            vec3 soft=texture(Scene,uv+blur).rgb+texture(Scene,uv-blur).rgb
                      +texture(Scene,uv+vec2(blur.x,-blur.y)).rgb+texture(Scene,uv-vec2(blur.x,-blur.y)).rgb;
            scene=mix(scene,.25*soft*vec3(.53,.26,.21),.73*shroud);
        }
        scene*=1.-.35*shroud;
        float heat=smoothstep(.38,.92,Clock)*Draw*ramp;
        // Bounce preserves the player's skin, especially dark hair and sleeves.
        // Retain a small emissive contribution on the side facing the hilt.
        vec3 reflectance=vec3(.075)+.925*surface;
        float litSide=line(contact,.82)*heat*(1.-sky);
        scene+=litSide*reflectance*vec3(.87,.32,.092)*(.54+.58*filigree+.36*awaken);
        scene+=heat*Bloom*seen*facet*mix(vec3(.62,.27,.044)*(.32+filigree),
                      vec3(.66,.034,.021)*(.64+spark*.45),engrave);
        float lattice=smoothstep(224.,252.,Age)*(1.-smoothstep(.0,12.,Wind));
        scene+=Bloom*lattice*seen*vec3(1.,.46,.075)*line(gap,.16);
        float zTip=dot(tip,d);
        float dist=length(d*zTip-tip);
        float visible=smoothstep(.04,.19,zTip)*(1.-smoothstep(wall-.04,wall+.18,zTip));
        if(Age<94.) visible*=smoothstep(-.03,.04,(ToWorld*tip).y-Gate.y);
        float farSide=smoothstep(1.8,5.6,length(tip));
        float radius=mix(.044,.29,farSide)*(.6+.53*awaken+.45*tension)*(1.-.72*clutch);
        float hot=smoothstep(2.29,3.79,Clock)*(.89+.105*sin(18.*Clock)+.49*tension);
        radius=mix(radius,.059+.006*sin(Clock*14.)+.005*sin(Clock*29.),seal);
        float overload=.59*smoothstep(16.2,20.,Wind)*(1.-smoothstep(.045,.19,T));
        // Charge returned by the retracting branches at the wrist turn.
        float returnPulse=smoothstep(3.,10.8,Wind)*(1.-smoothstep(13.,17.,Wind));
        radius+=.16*overload+.135*returnPulse;
        float core=visible*Bloom*ramp*hot*(1.+1.84*overload);
        vec3 corona=vec3(1.32,.80,.47)*line(dist,radius)+vec3(1.64,1.56,1.38)*line(dist,.54*radius)
                   +vec3(.69,.054,.016)*line(dist,radius*3.1)+vec3(.24,.037,.011)*line(dist,radius*7.);
        // A soft cross flare stays on the projected tip as the wrist turns.
        vec4 tipClip=VP*vec4(tip,1.);
        vec2 lens=(nd-tipClip.xy/max(.01,tipClip.w))*vec2(Size.x/Size.y,1.);
        float streak=line(lens.y+.064*lens.x,.0045)*line(lens.x,.24);
        float pin=line(lens.x-.064*lens.y,.008)*line(lens.y,.09);
        corona=mix(corona,vec3(2.,1.56,.58)*line(dist,radius)+vec3(1.,.43,.025)*line(dist,3.1*radius),seal);
        if(seal>.01 && visible>.01){
            float a=atan(lens.y,lens.x+.00001);
            float surge=pow(max(0.,sin(Clock*7.8+.32*sin(Clock*21.))),6.);
            float band=dist/(radius+.0001);
            float curl=3.*a+band*1.7+Clock*12.+sin(5.*a-Clock*9.);
            float coil=line(sin(curl),.084)*line(band-2.7,1.43);
            float arc=line(band-2.63-.48*sin(4.*a+Clock*13.)-.27*sin(11.*a-Clock*17.),.09);
            corona+=seal*(vec3(.47,.061,.025)*coil+vec3(.64,.36,.19)*arc*(.13+.54*surge));
            corona+=seal*surge*line(band,2.7)*vec3(.7,.26,.04);
        }
        float ridge=line(length(lens)-.32*(1.-smoothstep(5.,12.,Wind)),.009);
        corona+=returnPulse*Flashes*(vec3(1.4,.26,.025)*ridge+
            vec3(1.75,.88,.38)*(line(dist,.23)+1.5*streak+.87*pin));
        scene+=core*(corona+vec3(1.,.63,.17)*(streak+.38*pin)*(farSide+seal*.76));
        scene+=vec3(1.,.48,.12)*visible*filigree*line(dist,.15)*Bloom;
        scene+=reflectance*vec3(.64,.225,.085)*awaken*ramp*line(length(d*wall-tip),4.3)*(.37+.64*tension);
    }
    scene*=1.-clutch*vec3(.61,.73,.76);
    // The gold at the gate gives way to the rotating atmosphere.
    // Keep the original silhouette visible throughout the wrist turn.
    float pre=Local*(T<0.?1.:0.);
    float isolate=pre*smoothstep(87.,101.,Age)*(1.-smoothstep(186.,212.,Age));
    if(isolate>.001 && Draw>.01) {
        vec3 shaft=normalize(Blade+vec3(.00001));
        vec3 b1=normalize(cross(shaft,SpindleSide));
        vec3 b2=cross(shaft,b1);
        float spin=smoothstep(94.,168.,Age);
        float k=dot(shaft,d);
        float sAx=clamp((dot(Hilt,d)*k-dot(Hilt,shaft))/max(.001,1.-k*k),-.5,2.2);
        float tc=dot(Hilt+sAx*shaft,d);
        // A real volume: march the ray through a whirl of dark air around the axis.
        // Inner air turns faster than outer (differential rotation), arms twist up the blade.
        // In the isolated orbit the entire world is replaced. Its depth must
        // dissolve with it, or the hidden caster cuts a box out of the vortex.
        float t0=max(.05,tc-2.8), t1=mix(min(wall,tc+2.8),tc+2.8,isolate);
        float stepL=max(.001,(t1-t0)/14.);
        vec3 glowV=vec3(0.);
        float trans=1.;
        for(int i=0;i<14;i++){
            float tt=t0+(float(i)+.5)*stepL;
            vec3 rel=d*tt-Hilt;
            float hh=dot(rel,shaft);
            vec3 w=rel-shaft*hh;
            float rr=length(w);
            float ang=atan(dot(w,b2),dot(w,b1));
            float omega=(.48+2.45*spin*spin)/(rr+.55);
            float a2=ang-omega*Clock*.55+1.9*hh;
            // Counter-rotating bands shear the air only, preserving the blade silhouette.
            float shear=spin*smoothstep(.06,.29,hh)*(1.-smoothstep(1.52,1.8,hh))
                       *(1.-smoothstep(.21,.92,rr));
            a2+=.37*shear*sin(ang*2.+rr*13.-Clock*10.)*cos((hh-.42)*7.);
            vec2 cs=vec2(cos(a2),sin(a2));
            float n=fog(cs*(1.3+rr*1.1)+vec2(hh*1.4-Clock*.2,rr*1.7));
            float arms=pow(.5+.5*sin(3.*a2+rr*3.5+2.5*n),4.);
            float env=(1.-smoothstep(.8,2.7,rr))*smoothstep(.1,.34,rr)*smoothstep(-.7,.15,hh)*(1.-smoothstep(1.5,2.7,hh));
            float dens=env*(.25+.75*arms)*(1.-.62*smoothstep(.39,1.45,rr))*smoothstep(.3,.75,n)*(.35+.65*spin);
            vec3 c=mix(vec3(.26,.012,.02),vec3(1.,.3,.12),exp(-rr*1.6)*(.4+.6*arms));
            glowV+=trans*c*dens*stepL*1.6;
            trans*=exp(-dens*stepL*1.1);
        }
        vec3 qv=Hilt+clamp(sAx,0.,1.58)*shaft;
        float dist=length(d*dot(qv,d)-qv);
        vec3 shade=vec3(.004,.001,.005)*trans+glowV
            +vec3(.22,.006,.012)*line(dist,.2+.1*spin)*(.25+spin)*trans;
        vec3 eye=-Gate-vec3(0.,1.85,0.);
        vec3 backdrop=orbitAir(eye,worldDir,16.,0.);
        if(Lite<.5) backdrop+=orbitAir(eye,worldDir,5.6,1.);
        shade+=backdrop*trans*(.22+.78*smoothstep(.10,.48,dist));
        // Halo follows each spindle seam. Keep the gaps between the bands dark.
        float heat=smoothstep(94.,142.,Age);
        float ring=line(sAx-.71,.085)+line(sAx-1.16,.082)+line(sAx-1.53,.058);
        float latch=Flashes*smoothstep(104.,105.25,Age)*(1.-smoothstep(105.25,108.,Age));
        shade+=Bloom*vec3(.84,.24,.055)*latch*ring*line(dist,.23);
        float bandLight=heat*(.37+.63*spin)*(.82+.18*sin(31.*Clock-14.*sAx));
        shade+=Bloom*bandLight*(vec3(.67,.057,.018)*line(dist,.31)
              +ring*vec3(.86,.31,.073)*line(dist,.19)+vec3(.16,.024,.052)*line(dist,.65));
        float wake=Flashes*.5*smoothstep(150.,170.,Age)*(1.-smoothstep(170.,195.,Age))*line(dist,.54);
        // Three rotor seams light in sequence. The cap picks up the last pulse.
        float seam=line(sAx-.69,.024)+line(sAx-1.13,.024)+line(sAx-1.53,.021);
        float charge=heat*(.42+.58*line(sAx-1.85*fract((Age-100.)*.032),.32));
        shade+=vec3(1.,.19,.035)*line(dist-.075,.068)*charge*(.3+seam);
        vec3 cap=Hilt+1.56*shaft;
        float dc=length(d*max(0.,dot(cap,d))-cap);
        shade+=vec3(1.,.54,.13)*smoothstep(136.,179.,Age)*(.66*line(dc,.17)+.4*line(dc,.36));
        scene=mix(scene,shade,isolate)+vec3(.68,.086,.024)*wake*isolate;
    }
    // Horizontal layers of dust illuminated from within, above the plaza.
    // Rays descending from the overhead camera cross the same vortex as rays from below.
    if(Age>200. && Age<350. && Sky>.0 && abs(worldDir.y)>.012) {
        float gather=smoothstep(200.,232.,Age);
        // Stays over the aim shot (fades by 350, after the hand-back) so the sky never dies.
        float amount=gather*(1.-.2*smoothstep(240.,270.,Age))*(1.-smoothstep(322.,350.,Age))*Sky;
        // Seven thin sheets instead of three thick ones, so the funnel reads as a volume
        // of cloud rather than stacked flat cut-outs.
        for(int layer=0;layer<7;layer++){
            float j=float(layer)*.34;
            float level=12.+2.6*float(layer);
            float travel=(Gate.y+level)/worldDir.y;
            if(travel<=.1 || travel>=wall) continue;
            vec2 p=(worldDir*travel-Gate).xz;
            float radius=length(p);
            float r=radius/(28.+6.*j);
            float angle=Clock*(.32+.16*j)+r*(3.2+.66*j)+gather*2.1+.34*j+.32*sin(8.*r-Clock*2.7);
            vec2 u=mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*p;
            u*=.064+.036*gather;
            float f=fog(u+Seed+j)+.5*fog(u*2.37-Clock*.25)+.22*fog(u*5.7+Clock*.55);
            float arm=sin(3.*atan(u.y,u.x+.0001)+r*3.4+1.81*f);
            float grit=Lite>.5?0.:fog(u*11.+Clock*.71)*.19+fog(u*21.-Clock*.47)*.09;
            float vapor=smoothstep(.53,1.42,f+.29*arm+grit);
            float eye=smoothstep(.09,.29,r+.06*arm);
            float edge=1.-smoothstep(.76,1.45,r);
            float density=amount*eye*edge*smoothstep(.0,4.,travel)*(.17+.73*vapor);
            vec3 cloud=mix(vec3(.048,.026,.044),vec3(.389,.093,.073),vapor);
            cloud+=vec3(.98,.31,.135)*(line(r-.22+.041*arm,.075)+.24*line(f+.29*arm-1.17,.057));
            float stormTime=Age*.077+j*.59;
            float surge=pow(max(0.,sin(6.28318*fract(stormTime))),9.);
            float arc=sin(4.*atan(u.y,u.x+.001)+r*5.1+f*2.6+floor(stormTime)*5.);
            float charge=Flashes*surge*line(r-.43,.24);
            cloud*=vec3(.64,.74,.86)+.23*j;
            cloud+=vec3(.21,.16,.12)*grit+vec3(1.,.42,.30)*charge*(.31+1.47*line(arc,.046));
            cloud+=vec3(.095,.045,.042)*smoothstep(.68,1.33,f)*j;
            // Aim shot: the funnel is lit from within, a sheet flash every ~0.65 s.
            float aim=smoothstep(206.,222.,Age)*(1.-smoothstep(318.,345.,Age));
            cloud*=1.+.55*aim;
            cloud+=vec3(.55,.2,.14)*aim*surge*(.4+.6*vapor);
            float contrast=smoothstep(219.,235.,Age)*(1.-smoothstep(0.,12.,Wind));
            cloud=mix(cloud,cloud*vec3(.21,.23,.35)+vec3(.018,.008,.036),contrast);
            scene=mix(scene,cloud,density*(.42+.16*aim));
        }
    }
    if(Age>222. && Wind<13. && Draw>.01) {
        vec3 axis=normalize(Blade+vec3(.000001));
        float parallel=dot(d,axis);
        float along=clamp((dot(Hilt,d)*parallel-dot(Hilt,axis))/max(.001,1.-parallel*parallel),
                          .35,length(Blade)*1.64+smoothstep(222.,297.,Age)*2.6);
        vec3 emitter=Hilt+axis*along;
        float ray=dot(emitter,d), gap=length(d*ray-emitter);
        float hot=smoothstep(222.,247.,Age)*(1.-smoothstep(6.,13.,Wind));
        hot*=Bloom*smoothstep(.02,.14,ray)*(1.-smoothstep(wall-.08,wall+.12,ray));
        float drain=smoothstep(2.,8.,Wind)*(1.-smoothstep(9.,12.,Wind));
        float crest=1.55+(1.-smoothstep(1.,11.,Wind))*2.6;
        float wave=line(along-crest,.32)*drain;
        float flow=.72+.28*sin(9.*along-Clock*16.);
        scene+=hot*((1.4+wave)*vec3(.88,.39,.045)*line(gap,.115)
                 +flow*vec3(.53,.055,.025)*line(gap,.54));
        vec4 joint=VP*vec4(Hilt+axis*crest,1.);
        vec2 uvJ=(nd-joint.xy/max(.01,joint.w))*vec2(Size.x/Size.y,1.);
        // One pressure front leaves the tip before the conductors reverse.
        vec3 apex=Hilt+Blade*1.63956;
        vec4 tipClip=VP*vec4(apex,1.);
        if(Wind>0. && Wind<4.6 && tipClip.w>.08) {
            float u=Wind/4.6;
            vec2 offset=(nd-tipClip.xy/tipClip.w)*vec2(Size.x/Size.y,1.);
            float ring=length(offset)-1.92*u*(2.-u);
            float kick=smoothstep(0.,.17,u)*(1.-smoothstep(.21,1.,u));
            float rim=line(ring,.022+.054*u);
            float air=line(ring+.105,.14);
            scene*=1.-.39*air*kick;
            scene+=kick*Bloom*(vec3(1.,.38,.12)*rim+vec3(.53,.042,.01)*line(ring,.16));
        }
        float ignite=Flashes*smoothstep(0.,1.35,Wind)*(1.-smoothstep(1.35,4.6,Wind));
        scene+=step(.01,joint.w)*Bloom*vec3(1.,.26,.075)*line(uvJ.y,.007)*line(uvJ.x,.63)
              *(.15*hot+ignite+.68*drain);
    }
    if(Age>148. && T<0. && Sky>.0){
        vec3 ground=worldDir*wall-Gate;
        float spark=pow(max(0.,cos(.48*Age+.29*length(ground.xz))),12.);
        float spill=line(length(ground.xz),5.5)*line(ground.y,3.4);
        scene+=(surface+.08)*spill*vec3(1.,.16,.065)*smoothstep(148.,186.,Age)
              *(.29+.77*Flashes*spark)*(1.-.7*seal);
    }
    // Warm reflection at the hilt, red spill on nearby facades and the ground.
    if(Age>188. && T<.45 && sky<.5 && Draw>.01) {
        vec3 delta=Hilt+.85*Blade-d*wall;
        float radius=length(delta);
        float facing=max(0.,dot(face,delta)/max(.01,radius));
        float energy=smoothstep(188.,216.,Age)*(1.-smoothstep(.0,.45,T))
                    *(.75+.13*sin(Clock*4.)+.48*smoothstep(0.,15.,Wind));
        scene+=(surface+.06)*energy*(.21+.79*facing)*line(radius,4.8)
              *mix(vec3(1.,.48,.12),vec3(.9,.086,.032),smoothstep(.4,4.,radius))
              *(1.-smoothstep(9.,16.,radius));
    }
    float source=length(cross(d,-o/max(.001,length(o))));
    float awake=Charge*(1.-smoothstep(.23,.68,T));
    float sourceSize=mix(.053,.012,smoothstep(0.,18.,length(o)));
    float hot=awake*(.74+.21*sin(19.*Clock))+flash*step(.2,T)*1.5+feed*.5*step(.2,T);
    if(dot(d,-o)>0. && length(o)>4. && length(o)<wall+.32 && T>=.18)
        scene+=hot*Bloom*vec3(1.,.19,.09)*(line(source,sourceSize)+.15*line(source,sourceSize*5.));
    float reach=max(.1,front);
    float pool=length(point.xy)/max(2.,3.+Slope*clamp(point.z,0.,Reach));
    float field=(1.-smoothstep(.9,2.04,pool))*(1.-smoothstep(reach,reach+16.,point.z))*smoothstep(-6.,.5,point.z);
    float skin=smoothstep(1.25,4.,length(point));
    // A lens parked beside the beam keeps its foreground dark, so the glow reads against it.
    float aside=smoothstep(12.,20.,length(o)), clear=mix(1.,smoothstep(6.,22.,wall),aside);
    field*=clear;
    // Once the beam dies the glow belongs to the blocks: world position plus height, the way
    // each face points and its own texture. Bars along the axis read as a sheet over the pit.
    float burnt=smoothstep(3.9,4.15,T), scald=0., grit=0.;
    vec3 w=ToWorld*point;
    if(burnt>0. && !open) {
        vec2 q=w.xz*.21+w.y*vec2(.43,-.31)+Seed;
        float a=.62*fog(q)+.38*fog(q*2.9), cool=smoothstep(4.5,6.4,T);
        grit=.22+2.2*dot(surface,vec3(.35,.45,.2));
        scald=(.10+.95*smoothstep(.46+.16*cool,.70+.10*cool,a)+.75*line(a-.47,.024))
             *mix(1.45,.85,abs((ToWorld*face).y))*grit;
    }
    scene+=mix(.16,1.,skin)*vec3(.38,.030,.015)*field*feed*step(.2,T)
          *(mix(.5+.5*sin(.2*point.z+T*10.)+line(front-point.z,4.)*1.3,scald,burnt)+pulse);
    float rim=max(0.,length(point.xy)-(3.+Slope*clamp(point.z,0.,Reach)));
    float bounce=(1.-smoothstep(0.,30.,rim))*smoothstep(-6.,.5,point.z)*(1.-smoothstep(reach,reach+16.,point.z))*(1.-sky);
    scene+=scene*vec3(1.3,.2,.08)*bounce*clear*feed*step(.2,T)*mix(.7+.3*sin(.2*point.z+T*10.),.45+.8*scald,burnt);
    scene+=vec3(.175,.048,.025)*Charge*line(length(point),6.)*mix(.25+surface,vec3(1.),smoothstep(.0,.3,T));
    scene*=1.-.24*load*smoothstep(.27,.78,length(uv-.5));
    // Compression, high contrast silhouette, then the shock crossing the lens.
    if(Wind>16. && Wind<26.) {
        float pinch=smoothstep(16.8,19.55,Wind)*(1.-smoothstep(21.,22.,Wind));
        float aperture=length(nd*vec2(Size.x/Size.y,1.));
        scene*=1.-pinch*vec3(.46,.62,.72)*smoothstep(.03,.77,aperture);
        float cut=smoothstep(18.5,19.4,Wind)*(1.-smoothstep(20.2,20.82,Wind));
        float luma=dot(scene,vec3(.48,.39,.13));
        vec3 ink=vec3(.012,.001,.006)+vec3(.94,.075,.021)*smoothstep(.28,.39,luma)+vec3(.7,.62,.47)*smoothstep(.95,1.8,luma);
        // Ink silhouette and a travelling white fracture anchored at the releasing tip.
        vec4 pivot=VP*vec4(Hilt+Blade*1.64,1.);
        vec2 q=(nd-clamp(pivot.xy/max(.01,pivot.w),vec2(-1.),vec2(1.)))*vec2(Size.x/Size.y,1.);
        float a=atan(q.y,q.x+.0001);
        float rays=sin(7.*a+.42*fog(q*27.)+.17*fog(q*65.)+1.3*length(q));
        float crack=line(rays,.031)*line(length(q),.72);
        float reveal=step(0.,pivot.w)*step(.01,Draw)*line(Wind-21.4,.62);
        scene+=Flashes*reveal*crack*vec3(1.4,.42,.18);
        scene=mix(scene,ink,Flashes*.32*cut);
    }
    float launch=max(0.,T-.2);
    float blast=step(.2,T)*exp(-launch*10.8);
    if(blast>.002) {
        vec3 flashOrigin=Draw>.01 ? Hilt+Blade*1.63956 : Origin+vec3(0.,0.,2.3);
        vec4 originClip=VP*vec4(flashOrigin,1.);
        vec2 centre=clamp(originClip.xy/max(.02,originClip.w),vec2(-1.),vec2(1.));
        vec2 q=nd-centre;
        float radius=length(q);
        float ray=atan(q.y,q.x+.00001);
        float streak=pow(fog(vec2(123.*ray+Seed,2.*radius-12.*launch)),5.);
        float shock=line(radius-4.9*launch,.084);
        float hot=blast*(.78*shock+2.1*streak*radius+.63*line(radius,.47));
        scene+=vec3(1.28,.57,.21)*hot*Flashes;
        if(Local>.5 && Lite<.5) {
            vec3 blur=vec3(0.);
            for(int i=1;i<=5;i++) blur+=texture(Scene,clamp(uv-q*float(i)*.017*blast,.002,.998)).rgb;
            scene=mix(scene,.2*blur+vec3(.54,.12,.03),.34*blast*Flashes);
        }
    }
    scene+=vec3(1.,.86,.71)*flash;
    // Two rolling sheets of vapor trail the pressure front. Sample toward
    // the camera, so the nearer sheet occludes the far one.
    if(T>.2 && T<3.1) {
        float age=flight-.15;
        for(int i=0;i<8;i++){
            float depth=(float(8-i)*.125)*min(wall,min(front+7.,35.));
            vec3 q=o+d*depth;
            float life=age-q.z*Transit/Reach;
            if(q.z<0. || life<0.) continue;
            float width=1.35+.21*q.z+9.1*(1.-exp(-life*3.2));
            vec2 flow=vec2(q.z*.21-life*3.+.27*q.x,q.y*.48-life*1.55+sin(q.x*.85)*.33)+Seed+sign(q.x)*9.;
            float swirl=fog(flow)+.51*fog(flow*2.9)+.23*fog(flow*7.8)+.13*fog(flow*19.3);
            float cloud=length(vec2(abs(q.x)-width,q.y+1.2-life*1.5));
            float density=smoothstep(.36,1.27,swirl)*line(cloud,1.45+life*1.76)
                         *smoothstep(.0,.14,life)*(1.-smoothstep(.85,2.71,life))*smoothstep(0.,2.,abs(q.x));
            scene=mix(scene,vec3(.31,.18,.17)+vec3(.94,.54,.29)*swirl*exp(-life*2.),density*.6);
        }
    }
    if(T>4.29 && T<8.2) {
        // Depth-limited dust in the lee of the broken banks. Skip steep shots.
        float settle=smoothstep(4.29,4.95,T)*(1.-smoothstep(5.27,6.,T));
        if(settle>0. && Lite<.5 && abs((ToWorld*vec3(0.,0.,1.)).y)<.28) {
            float stride=min(wall,54.)/8.;
            float dust=0.;
            for(int j=0;j<8;j++) {
                float along=(float(j)+.5)*stride;
                vec3 p=o+d*along;
                float bank=abs(p.x)-.82*(3.+Slope*max(0.,p.z));
                float plume=line(bank,3.)*line(p.y+4.6-(T-4.29)*1.7,2.8)
                           *smoothstep(1.,9.,p.z)*(1.-smoothstep(Reach-6.,Reach,p.z));
                dust+=plume*smoothstep(3.,9.,along)*fog(p.xz*.24+vec2(p.y*.18,-T*.75))*stride;
            }
            scene=mix(scene,vec3(.36,.19,.13),settle*min(.26,.039*dust));
        }
        // Falling ash on the actual depth surface, bounded to the loaded scar.
        float width=3.+Slope*clamp(point.z,0.,Reach);
        float lane=abs(point.x)/width;
        float wake=smoothstep(4.29,5.68,T)*(1.-smoothstep(5.76,8.18,T))
                  *smoothstep(1.,9.,point.z)*(1.-smoothstep(Reach,Reach+8.,point.z))
                  *line(point.y,width+6.)*(1.-sky);
        float grain=fog(point.xz*.39+vec2(T*.34,-T*.89));
        float veil=line(lane-.61-.24*grain,.45);
        float ember=line(lane-.91-.26*(grain-.5),.016);
        scene=mix(scene,vec3(.24,.15,.12),wake*veil*grain*.4); // dark ash: no milky lift
        scene+=wake*vec3(1.,.16,.027)*(ember+.17*veil)*scald;
    }
    if(T>.16 && T<.80) {
        float delta=T-.16;
        float edge=length(point)-2.-delta*52.;
        float wave=line(edge,.68)+.26*line(edge+1.64,.28);
        scene+=vec3(.91,.48,.21)*wave*(1.-smoothstep(.06,.64,delta));
        float halo=length(cross(d,normalize(Origin+vec3(.0001))));
        scene+=vec3(.83,.26,.09)*line(halo,.21)*step(.0,dot(d,Origin))*
                (1.-smoothstep(.0,.41,delta))*smoothstep(1.,3.,length(Origin));
    }
    if(T>4.3 && T<5.55) {
        float rr=length(point.xy);
        float wave=95.*(T-4.3), diff=rr-wave-1.8*fog(point.xz*.3);
        // On the ground the ring washes over the blocks instead of ruling a line along the pit.
        if(!open) diff+=6.*(fog(w.xz*.13+w.y*.2)-.5)+3.*(fog(w.xz*.47)-.5);
        float stripe=(line(diff,1.2)+.33*line(diff-2.6,.44))*(!open?min(1.,.25+grit):1.);
        scene+=vec3(1.,.49,.36)*stripe*(1.-smoothstep(.0,1.25,T-4.3))
              *smoothstep(-4.,4.,point.z)*(1.-smoothstep(Reach-2.,Reach+7.,point.z));
    }
    scene+=vec3(.55,.2,.1)*pulse*field; // the collapse flash lights the trench, not the whole frame
    // Deliberate impact frame before the white flash: the world goes to ink and
    // everything within a few blocks of the lens (caster and Ea) to flat crimson.
    // Two-tone poster frames before the white flash: F1-F2 ink world, crimson caster
    // and a white line down the beam axis to the vanishing point; F3-F4 inverted.
    float blackF=Flashes*Local*step(.05,T)*(1.-step(.11,T));
    float invF=Flashes*Local*step(.11,T)*(1.-step(.166,T));
    if(blackF+invF>0.){
        float near=1.-smoothstep(6.,8.,wall);
        // The combat ray starts at eye height. The first visible jet starts
        // at the moving tip and converges onto that ray in the distance.
        vec3 tip=Draw>.01 ? Hilt+Blade*1.63956 : Origin;
        vec3 vp=Origin+vec3(0.,0.,Reach);
        vec3 jet=normalize(vp-tip);
        float b=dot(d,jet), den=max(1e-6,1.-b*b);
        float sc=(dot(d,tip)-b*dot(tip,jet))/den;
        float uc=b*sc-dot(tip,jet);
        float miss=length(d*sc-tip-jet*uc);
        float axis=line(miss/max(sc,.1),mix(.006,.0013,sat(uc/90.)))*step(0.,sc)*step(0.,uc);
        axis+=line(length(cross(d,normalize(vp))),.006)*2.*step(0.,dot(d,vp));
        float pin=line(length(cross(d,normalize(tip))),.026)*step(.01,dot(d,tip));
        axis+=pin*1.6;
        vec3 poster=mix(vec3(.008,0.,.004),vec3(.82,.04,.06),near)+vec3(1.,.36,.12)*axis*1.6;
        vec3 negative=mix(vec3(.96,.93,.9),vec3(.01,0.,.004),max(near,sat(axis*1.6)));
        scene=mix(scene,poster,blackF);
        scene=mix(scene,negative,invF);
    }
    // The storm haze stays below the release: far pixels dim through the late charge.
    scene*=1.-.2*Local*(T<0.?1.:0.)*smoothstep(214.,250.,Age)*smoothstep(8.,20.,wall);
    // Backblast: smoke thrown out behind the caster when the beam fires. It leaves fast and
    // slows (inertia), billows wider as it goes, and thins out over about 3 s.
    if(T>0. && T<4.2 && Lite<.5) {
        float reachB=2.5+17.*(1.-exp(-T/.55));
        float dz=abs(d.z)<1e-4?1e-4:d.z;
        float ta=(-reachB-o.z)/dz, tb=(1.5-o.z)/dz;
        float t0=max(.05,min(ta,tb)), t1=min(min(wall,60.),max(ta,tb));
        if(t1>t0){
            float stepB=(t1-t0)/10.;
            float transB=1.;
            vec3 smoke=vec3(0.);
            for(int i=0;i<10;i++){
                vec3 p=o+d*(t0+(float(i)+.5)*stepB);
                float back=max(0.,-p.z);
                float rb=.9+.42*back+1.2*T;
                vec2 lat=p.xy-vec2(0.,.35*back*back/(reachB+1.));
                float n=fog(vec2(length(lat)*.55-T*.6,p.z*.32+T*2.4))*.65+.35*fog(lat*.7+vec2(p.z*.25,T*.8));
                float env=(1.-smoothstep(.35*rb,rb,length(lat)))*smoothstep(-reachB,-reachB+4.,p.z)*(1.-smoothstep(-.5,1.2,p.z));
                float dens=env*smoothstep(.28,.7,n)*(1.-smoothstep(1.6,4.1,T))*1.4;
                dens*=smoothstep(.4,2.5,t0+(float(i)+.5)*stepB); // never a wall of smoke on the lens
                vec3 c=mix(vec3(.10,.06,.055),vec3(1.,.36,.13),exp(-back/2.5)*exp(-T*1.3));
                smoke+=transB*c*dens*stepB*.55;
                transB*=exp(-dens*stepB*.5);
            }
            scene=scene*transB+smoke;
        }
    }
    fragColor=vec4(aimMark(mix(texture(Scene,uv).rgb,scene,Fade)),1.);
    if(T<.2 || T>=6.) return;
    // Limit the volume by the head plane, occluders and the broadest pressure wake.
    float rz=1./(abs(d.z)<1e-5?1e-5:d.z);
    vec2 zrange=vec2(-o.z,front-o.z)*rz;
    float nearT=max(.05,min(zrange.x,zrange.y));
    // Space the samples without the scene depth: a stride tied to each pixel's ground
    // distance slid the samples row by row and combed the beam below the horizon.
    float farT=min(Far,max(zrange.x,zrange.y));
    float perp=max(.000001,dot(d.xy,d.xy));
    float foot=-dot(o.xy,d.xy)/perp;
    float span=(3.+Slope*clamp(o.z+d.z*foot,0.,front))*2.3*inversesqrt(perp);
    bool axial=(Axial>.5 || (abs(o.z)<5. && dot(o.xy,o.xy)<12.)) && d.z>.30
            // From beside the jet the switch at d.z=.30 would draw a straight cut through it.
            && (o.z+.32*length(o.xy)<0. || length(o.xy)<1.3*bore(o.z));
    if(!axial) {
        // Bound the whole visible frustum by its widest cross-section.
        // The nearest point on the infinite axis may be behind the lens.
        float maxZ=clamp(o.z+d.z*(d.z>0.?farT:nearT),0.,front);
        float bound=(3.+Slope*maxZ)*2.31*inversesqrt(perp);
        nearT=max(nearT,foot-bound);
        farT=min(farT,foot+bound);
    }
    if(min(wall,farT)<=nearT) return;
    float ignition=Local*smoothstep(.15,.29,T)*(1.-smoothstep(.84,1.35,T));
    float steps=Lite>.5?19.:52.;
    float ratio=exp2(log2(max(1.0001,farT/nearT))/steps);
    float delta=(farT-nearT)/steps;
    float dist=nearT;
    vec4 ink=vec4(0.);
    vec2 bend=vec2(0.);
    float heat=0., obscurity=0.;
    float peak=0.;
    vec3 tangent=vec3(0.);
    for(int i=0;i<52;i++) {
        if(float(i)>=steps || ink.a>.992 || dist>=wall) break;
        float dt=min(axial?dist*(ratio-1.):delta,wall-dist);
        float ray=dist+dt*.5;
        dist+=dt;
        vec3 p=o+d*ray;
        float z=p.z;
        float r=bore(z);
        vec2 q=p.xy/r;
        if(dot(q,q)>5.2) continue;
        float s=log2(1.+z*.071);
        float head=smoothstep(0.,.48*r,front-z);
        float shock=line(front-z,.50*r)*(1.-smoothstep(Transit+.15,Transit+.30,flight));
        // Travel in world units so crests do not stretch with the widening cone.
        float streamPhase=.137*z-24.*flight;
        float train=streamPhase+.61*sin(.061*z-9.*flight)+.24*sin(.13*z-21.*flight);
        float crest=line(sin(train*.5),.34);
        float surge=.5+.5*sin(streamPhase+sin(.17*z-13.*T));
        float weight=min(1.35,dt/r);
        float phase=2.70*s+.043*z-5.2*T+Seed+.18*surge;
        vec2 rotor=vec2(cos(phase),sin(phase));
        vec2 a=q-.023*rotor;
        float len=length(a);
        float a0=atan(a.y,a.x+.00001);
        float volume=head*feed*(1.-smoothstep(.0,.59,split))+
                     shock*.64*feed;
        // Keep a steady cross-section behind the leading shock. Advect
        // ridges along the inside of the jet without pumping its whole radius.
        float skin=sin(3.*a0+.058*z-2.7*T+Seed)+.48*sin(5.*a0-.087*z+3.1*T);
        float radial=len/(1.036+.024*skin+.17*shock);
        float splitLine=z/Reach-rupture+.049*sin(6.*a0+z*.28+9.*T)+.034*surge;
        float crack=line(splitLine,.022);
        float fragments=smoothstep(-.18,.035,splitLine);
        volume*=fragments;
        float turn=a0-phase+2.88*radial+.67*(1.-fragments)*sin(z*.53)+.37*sin(2.*a0+phase*.39-1.5*T);
        // Noise-eroded rim: the shell edge tears and smokes instead of one clean outline.
        float edge=radial-.81-.068*sin(2.*turn)-.039*sin(3.*turn+phase)
                  +.105*(fog(vec2(z*.21-T*2.3,a0*1.6+T*.7))-.5);
        float mask=smoothstep(-.75,.72,sin(turn+phase*.91-.56*radial+1.56*T)+.57*sin(3.*turn+2.61*phase+.8*T));
        float warp=sin(turn*3.+.28*sin(turn*4.-phase)+phase*.35);
        float spiral=radial-.57+.29*warp;
        float glass=line(edge,.28)*volume*(1.-smoothstep(1.04,1.48,radial));
        float nearAim=1.-smoothstep(.76*Far,.98*Far,ray);
        if(axial){
            // A pair of ragged, longitudinal gaps protects the aim line. Tie their
            // azimuth to the viewing ray, not each slice of the rotating wall.
            vec2 fromEye=d.xy+o.xy/max(24.,min(front,100.));
            float angle=atan(fromEye.y,fromEye.x+.00001);
            float stream=sin(2.*angle+1.4*T+.39*s+.42*sin(angle*3.+Seed));
            float openSide=smoothstep(-.58,.58,stream);
            nearAim*=mix(.78,smoothstep(.036,.182,length(fromEye)),smoothstep(.45,1.27,T))*smoothstep(.028,.18,length(q))
                  *(.24+.76*openSide)*mix(.52,1.,smoothstep(1.,17.,z));
        }
        // The shoulder camera crosses the axial cutoff during the pullback.
        // Keep a torn sightline into the receding landscape through both views.
        float window=1.-smoothstep(.06,.51,radial);
        float channel=smoothstep(1.47,3.64,T)*(1.-smoothstep(4.25,4.6,T));
        nearAim*=1.-channel*window*.83;
        float vis=min(1.,volume)*nearAim*smoothstep(.0,.42,z)*(Lite>.5?1.:.81)
                 *mix(1.,smoothstep(1.,3.,ray)*(.45+.55*smoothstep(8.,16.,ray)),smoothstep(12.,20.,length(o)));
        float opacity=0.;
        vec3 col=vec3(0.);

        if(vis>.001 && radial<1.48) {
            float grain=sin(turn*9.+.47*sin(phase*3.+radial*41.)+radial*19.+s);
            float taper=smoothstep(-.80,.73,sin(turn*2.+phase*.5)+.55*grain);
            float core=1.-smoothstep(.16,.46+.09*warp,radial);
            float flank=1.-smoothstep(.024,.118+.042*taper,abs(spiral));
            float blade=1.-smoothstep(.018,.115+.035*grain,abs(edge));
            float seams=line(edge+.062,.014)*(.28+.78*taper)
                       +line(spiral-.062,.021)*(.27+.73*taper);
            float arc=edge-.22+.047*grain+.018*sin(37.*turn+phase*5.);
            float bolt=line(arc,.009)*smoothstep(.32,.90,sin(turn-phase*.39+T*6.));
            float spark=seams*(.28+.86*taper)+bolt*2.5;
            float red=flank*.45+blade*(.33+.62*taper)+.22*glass+
                      .24*line(spiral+.20,.019)+line(edge-.14,.013)*.54;
            float black=max(core,max(flank,blade))*(.88+.12*grain);
            black=max(black,(1.-mask)*(1.-smoothstep(.68,1.16,radial)));
            float shine=(.09+.91*mask*mask)*Bloom;
            opacity=vis*sat(weight*(black*1.5+.1*glass)+.2*red);
            col=vec3(.034,.008,.033)*opacity
              +shine*vis*(.26+.60*weight)*(
                   vec3(.52,.008,.042)*red
                  +vec3(1.37,.26,.152)*spark
                  +vec3(.64,.88,.82)*max(.0,spark-.63)
                  +vec3(.66,.05,.02)*shock*line(edge,.09)
                  +vec3(1.,.50,.27)*(flash+pulse)*line(edge,.16));
        }

        // White-hot core carried by successive pulses. A curved bow wave,
        // brightest at the moving head, separates the red flow from the ground.
        float bow=line((front-z)/r-.51*radial*radial,.16)*shock;
        float jet=line(radial,.29+.032*surge)*volume;
        float streaks=pow(.5+.5*sin(7.*a0+.46*streamPhase+1.1*warp),4.);
        float fire=jet*(.67+surge*.87)+bow*(1.1+streaks)+
                   .53*line(radial-.53,.23)*streaks*volume;
        float heatGate=1.-smoothstep(.44,1.43,T);
        float plume=smoothstep(-.62,.87,sin(3.*turn+streamPhase*.31)+.49*warp);
        float exposure=mix(.17+.26*plume,.64,heatGate)+.89*shock;
        float glow=weight*nearAim*fire*feed*exposure*(1.-smoothstep(1.,1.42,radial));
        col+=glow*vec3(1.97,.64+.49*shock,.21+.33*shock);
        col+=vec3(1.32,.095,.021)*weight*nearAim*volume*line(edge,.19)*(.24+.39*surge)*exposure;
        float fracture=sin(3.*turn+.72*train+.45*warp);
        float fault=volume*nearAim*weight*line(radial-.87,.33);
        col*=1.-.86*sat(fault*2.4*line(fracture,.22));
        col+=vec3(2.24,.38,.12)*fault*line(abs(fracture)-.24,.067)*(.28+.9*crest);
        // Hot centre as a soft orange glow, not a pale line pinned to the axis.
        col+=vec3(1.55,.42,.13)*volume*weight*nearAim*line(radial,.34)*(.27+.73*crest);
        float tear=line(radial-.74+.27*sin(turn*3.+phase*.42),.128)*volume*nearAim;
        col=mix(col,vec3(.049,.003,.016),sat(tear*weight*1.75*plume));
        opacity=sat(opacity+.65*weight*tear);
        opacity=sat(opacity+.65*glow);
        // Preserve dark channels between successive incandescent crests.
        float shadow=smoothstep(.25,.84,sin(turn*2.+.27*streamPhase+.76*warp));
        shadow*=nearAim*volume*line(radial-.66,.32)*(1.-heatGate*.76);
        opacity=sat(opacity+weight*shadow*1.8);
        col*=1.-.73*sat(shadow);
        // Compressed leading lip and dark trailing wake, staggered along each flank.
        float ridge=line(radial-.945-.052*warp-.026*sin(turn*7.+train),.094);
        float shear=line(sin(.5*train+.36*warp-.46*radial),.14);
        float spray=nearAim*volume*weight*ridge;
        col*=1.-.43*line(sin(.5*train+.52),.43)*sat(volume)*line(radial-.62,.34);
        col+=spray*(vec3(2.54,.35,.13)*crest+vec3(2.32,1.17,.63)*shear*(.42+streaks));
        opacity=sat(opacity+spray*.75*crest);
        float shatter=crack*nearAim*feed*weight*line(radial-.58,.38);
        col+=vec3(2.7,1.49,.63)*shatter*(.51+streaks*1.41);
        opacity=sat(opacity+shatter);
        // The first jet carries a dense, ragged crimson mantle right from the guard.
        float mantle=ignition*nearAim*volume*weight*line(radial-.65-.09*warp,.42)
                    *smoothstep(.35,2.8,z)*(.62+.58*plume+.34*crest);
        col+=vec3(.93,.036,.022)*mantle;
        opacity=1.-(1.-opacity)*exp(-1.02*mantle);
        // Pale torn skirts rise from both sides of the contact line.
        if(z>5. && abs(p.y)<r*1.2) {
            float age=max(0.,flight-.15-Transit*z/Reach);
            float lift=(1.-exp2(-age*3.))*.49+.39*blow-.53*smoothstep(4.36,5.93,T);
            vec2 rim=vec2(abs(q.x)-.87-lift,q.y+.38-.53*lift);
            vec2 flow=vec2(.34*z-1.85*T+sign(q.x)*8.,rim.y*5.-T*1.8);
            float grain=fog(flow)+.52*fog(2.7*flow+q.x*2.);
            float billow=.096*sin(.72*z+4.*age)+.039*sin(1.75*z-3.*age+rim.y*12.);
            float smoke=length(rim*vec2(.82,1.))-.22-.27*lift+.48*(grain-.73)+billow;
            float dust=(1.-smoothstep(-.19,.29,smoke))*smoothstep(5.,18.,z)*
                       smoothstep(.0,.24,age+.07)*tail*weight*2.53;
            dust=sat(dust*(.66+shock+.44*blow))*(1.-smoothstep(.76*Far,.98*Far,ray))*(1.-smoothstep(4.25,4.55,T));
            vec3 chalk=mix(vec3(.42,.30,.36),vec3(1.,.94,.88),
                           sat(.61+smoke*2.+grain*.19+.32*pulse));
            chalk*=vec3(1.,.80,.72)+vec3(.0,.11,.12)*smoothstep(.0,1.4,age);
            col=mix(col,chalk,dust);
            opacity=mix(opacity,1.,dust);
        }
        // Soft outer envelope: the wall fades out over its last third instead of ending
        // on a hard cone edge (read as a flat cut-out wedge at the strike).
        float env=1.-smoothstep(.89,1.31+.045*skin,radial);
        col*=env;
        opacity*=env;
        ink+=(1.-ink.a)*vec4(col,opacity*(axial?.80:1.));
        float w=glass*weight*nearAim;
        tangent+=vec3(vec2(-q.y,q.x)*(.8+.52*warp)+rotor*.31,0.)*w;
        heat+=w; obscurity+=weight*volume*(1.-smoothstep(.38,1.7,radial))*nearAim;
        peak=max(peak,vis*line(edge,.32));
    }

    if(Lite<.5 && heat>.001) {
        vec2 v=(VP*vec4(tangent,0.)).xy;
        bend=v*(.043/(1.+heat))*(1.+pulse);
        vec2 gap=min(uv,1.-uv);
        bend*=smoothstep(.0,.09,min(gap.x,gap.y));
        vec2 sampleUV=clamp(uv+bend,1./Size,1.-1./Size);
        float other=texture(Depth,sampleUV).r;
        vec4 hit=InvVP*vec4(2.*sampleUV-1.,2.*other-1.,1.);
        float behind=smoothstep(nearT-.10,nearT+.20,length(hit.xyz)/max(.00001,hit.w));
        vec3 shiftRGB=texture(Scene,sampleUV).rgb-texture(Scene,uv).rgb;
        float clearOfSky=(1.-sky)*(1.-smoothstep(.76*Far,Far,length(hit.xyz)/max(.00001,hit.w)));
        scene=max(vec3(0.),scene+shiftRGB*vec3(.57,.39,.46)*behind*clearOfSky*smoothstep(.0,.19,heat));
    }
    scene*=1.-.68*sat(obscurity*.62);
    vec3 outCol=scene*(1.-ink.a)+ink.rgb;
    outCol+=Flashes*(vec3(.58,.39,.23)*flash+.19*blast*vec3(1.,.32,.056));
    if(axial)outCol+=vec3(.9,.39,.26)*pulse;
    outCol+=vec3(.045,.003,.012)*sat(heat*.53);
    outCol+=peak*vec3(.65,.44,.35)*(pulse+flash);
    // Separate pressure fronts closed over three depth slices, with filament tips.
    if(feed>.001) for(int k=0;k<3;k++) {
        float j=float(k);
        float t=axial?(min(front*.87,4.+j*j*13.)-o.z)*rz:foot+(j-1.1)*span*.22;
        if(t<.05||t>wall) continue;
        vec3 p=o+t*d;
        if(p.z<0.||p.z>front) continue;
        float r=bore(p.z);
        vec2 q=p.xy/r;
        float radius=length(q);
        if(radius>2.3) continue;
        float rot=log2(1.+p.z*.071)*2.70+.023*p.z-3.6*T+Seed;
        float a=atan(q.y,q.x+.00001);
        float u=a-rot*.68+j*2.1;
        float b=u*2.+.84*sin(3.*a+.33*rot+j*2.);
        float shape=radius-1.08-.094*sin(b)-.065*sin(u-.82*rot)+.032*sin(5.*u+.9*rot);
        float keep=smoothstep(-.5,.86,sin(u*2.+rot*.32)+.55*sin(3.*u-.5*rot));
        float noise=fog(q*15.+p.z*.38+T*7.)-.5;
        float width=.095*keep;
        float widthPx=max(.005,t/(Size.y*r));
        float slash=(1.-smoothstep(.0,widthPx+width,abs(shape)))*keep;
        float slit=line(shape+width*.55,widthPx+.011)*keep;
        float arc=shape-.17+.07*sin(b*5.)+.15*noise+.033*(fog(q*67.+p.z)-.5);
        float bolt=line(arc,widthPx+.003)*smoothstep(.43,.94,keep+noise*.32);
        float fade=feed*smoothstep(-.17,.0,p.z/Reach-rupture)*(1.-smoothstep(.76*Far,.98*Far,t))*smoothstep(.0,.44*r,min(p.z,front-p.z))*smoothstep(.0,.25*r,wall-t);
        if(axial)fade*=smoothstep(-.04,.83,sin(a*2.+1.4*T+.23*j+.42*sin(3.*a+Seed)))
                        *smoothstep(.14,.28,length(d.xy))*mix(.45,.82,j*.5);
        outCol=mix(outCol,vec3(.067,.002,.025),slash*.95*fade);
        outCol+=fade*(vec3(.98,.015,.056)*(slit+slash*.4+line(arc,.052)*keep)
                    +(axial?vec3(.62,.03,.04):vec3(1.52,.65,.53))*(bolt+slit*slit*.45));
    }
    // A travelling wake on the outer edges. Three torn currents share the direction of thrust.
    if(Lite<.5 && feed>.0){
        for(int k=0;k<3;k++){
            float j=float(k);
            float plane=axial?(min(front*.80,3.3+8.*j*j)-o.z)*rz:foot+span*(j-1.)*.25;
            if(plane<0. || plane>=wall)continue;
            vec3 p=o+plane*d;
            if(p.z<0.||p.z>front)continue;
            float r=bore(p.z);
            vec2 q=p.xy/r;
            float h=length(q);
            float ang=atan(q.y,q.x+.0001);
            float theta=ang-1.52*log2(1.+p.z*.071)+5.16*T+j*2.094+.36*sin(.147*p.z-22.*T);
            float stroke=h-1.22-.114*sin(theta*2.+.43*T)-.063*sin(5.*theta+1.25*T);
            float mask=smoothstep(.05,.97,sin(theta+.8*sin(theta*2.)))*smoothstep(.0,.8*r,front-p.z);
            mask*=smoothstep(-.17,.0,p.z/Reach-rupture)*(1.-smoothstep(.76*Far,.98*Far,plane));
            if(axial)mask*=smoothstep(.07,.94,sin(2.*ang+1.4*T+.22*j+.42*sin(3.*ang+Seed)))*.78;
            float glint=line(stroke,.027)+.35*line(stroke-.105,.014);
            float dark=line(stroke+.047,.069);
            outCol=mix(outCol,vec3(.046,.001,.015),feed*dark*mask*.88);
            outCol+=feed*mask*vec3(1.2,.066,.045)*(glint+.34*line(stroke,.132));
        }
    }
    // After the white frame: 0.8 s of crushed blacks and a vignette, so the beam is
    // the only bright thing, with a white-hot eye where the axis vanishes.
    vec3 tip=vec3(0.,0.,max(1.,front))-o;
    float toTip=length(tip);
    float ang=length(cross(d,tip/max(.001,toTip)));
    float post=Local*smoothstep(.2,.26,T)*(1.-smoothstep(.31,.5,T));
    if(post>0.){
        vec2 sc=uv*2.-1.;
        float vig=1.-.55*smoothstep(.45,1.35,length(sc*vec2(Size.x/Size.y,1.))*.8);
        float lum=dot(outCol,vec3(.3,.59,.11));
        outCol=mix(outCol,max(outCol-.07,0.)*.35*vig,post*(1.-smoothstep(.55,1.3,lum)));
        outCol+=post*(vec3(1.,.55,.3)*.9*line(ang,.05)+vec3(1.,.3,.12)*.55*line(ang,.12));
    }
    // Hero grade while the crane rises: the beam is the brightest, most saturated
    // thing in the film (the storm before it is capped lower).
    // Power shot: the caster and near ground are inked black against the blast.
    float inkS=Local*smoothstep(.2,.24,T)*(1.-smoothstep(1.1,1.6,T));
    outCol*=1.-.93*inkS*(1.-smoothstep(4.,7.,wall));
    float hero=Local*(.48*smoothstep(.21,.42,T)+.52*smoothstep(.79,1.19,T))*(1.-smoothstep(3.2,4.6,T));
    if(hero>0.){
        float l=dot(outCol,vec3(.3,.59,.11));
        // Reds only, pushed toward crimson: orange highlights read as a comet.
        float redness=smoothstep(.05,.3,outCol.r-max(outCol.g,outCol.b));
        vec3 rich=max(vec3(0.),vec3(l)+(outCol-vec3(l))*1.5)*vec3(1.5,.9,.95);
        outCol=mix(outCol,rich,hero*redness*smoothstep(.1,.35,l));
    }
    // Terminus: when the front reaches the end, the far end detonates (unless a hill hides it).
    float boom=flight-Transit-.15;
    if(boom>0. && boom<1.6 && Flashes>0.){
        float grow=40.*min(1.,boom/.25);
        float angR=grow/max(1.,toTip);
        float ball=1.-smoothstep(.55*angR,1.5*angR,ang);
        float seen=smoothstep(-grow,0.,wall-toTip+grow);
        vec3 hue=mix(mix(vec3(2.4,2.3,2.2),vec3(1.6,.5,.25),smoothstep(.0,.35,boom)),vec3(.63,.06,.09),smoothstep(.35,.8,boom));
        outCol+=Flashes*hue*ball*seen*(1.-smoothstep(.8,1.6,boom))*(.5+.5*line(ang,.2*angR+.001));
    }
    // Cut on a surge: the frame blooms hot for a few ticks as the shot changes.
    outCol+=outCol*1.1*CutFlash+vec3(1.,.42,.25)*.16*CutFlash;
    fragColor=vec4(mix(texture(Scene,uv).rgb,outCol,Fade),1.);
}
