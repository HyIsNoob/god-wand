#version 150
uniform sampler2D Scene;
uniform sampler2D NearLight;
uniform sampler2D FarLight;
uniform float Radiance;
uniform float Silver;
uniform float Draw;
uniform vec4 Hit;    // impulse, ink, contact time, cut type
uniform vec4 Stroke; // tangent, shake gain, lite
in vec2 at;
out vec4 fragColor;
const vec3 red=vec3(1.,.014,.048), paper=vec3(1.,.949,.88), black=vec3(.015,.002,.012);
float hash(float x){return fract(sin(x*73.91)*15817.32);}
vec3 readAt(vec2 q){return texture(Scene,clamp(q,.001,.999)).rgb;}
float slit(float d,float w){return 1.-smoothstep(w,w+.0016,abs(d));}
void main(){
    vec2 sz=vec2(textureSize(Scene,0)),ratio=vec2(sz.x/sz.y,1.);
    vec2 p=(at-.5)*ratio;
    float r=length(p);
    float k=Hit.x,g=Hit.y,t=Hit.z,type=Hit.w;
    vec2 axis=Stroke.xy,perp=vec2(-axis.y,axis.x);
    float d=dot(p,perp),u=dot(p,axis);
    float band=floor((d+u*.08)*23.);
    float chip=hash(band+floor(t*1.4)*39.)-.5;
    float tear=step(2.5,type)*g*(type<3.5?sign(d)*.084*smoothstep(.26,1.65,t):chip*.06);
    vec2 uv=at+axis*tear/ratio;
    float speed=k*Stroke.z*smoothstep(.11,.84,r);
    vec2 v=(p*.069+axis*.009*sign(d))*speed/ratio;
    vec3 col=readAt(uv);
    if(Stroke.w<.5&&speed>.005){
        col=.54*col+.18*readAt(uv-v*.31)+.16*readAt(uv-v*.62)+.12*readAt(uv-v);
        col.r=mix(col.r,readAt(uv+v*.14).r,.47);
        col.b=mix(col.b,readAt(uv-v*.25).b,.45);
    }
    // Tapered ink strokes with different vanishing radii. Keep the reticle clear.
    float a=atan(p.y,p.x)*62.;
    float seed=hash(floor(a)+floor(t*1.3)*9.);
    float lines=slit((fract(a)-.5)*r,.005+.036*seed);
    float streak=lines*smoothstep(.22+.46*seed,.81+.2*seed,r);
    col*=1.-k*(.53*smoothstep(.26,.91,r)+.68*streak);
    col+=mix(red,vec3(.85,.94,1.),min(1.,Silver))*k*streak*step(.63,seed)*.87;
    // Drain daylight toward graphite without flattening the glints on the leading hand.
    if(Draw>.001){
        float luma=dot(col,vec3(.26,.63,.11));
        float shine=smoothstep(.59,.94,min(col.r,col.g));
        float dye=smoothstep(.14,.48,col.r-max(col.g,col.b));
        vec3 soot=vec3(.19,.16,.21)*luma+vec3(.32,.029,.034)*luma*luma;
        soot+=col*(shine*.72+dye*.83);
        float iris=smoothstep(.12,.79,r);
        col=mix(col,soot,Draw*.79)*(1.-.63*iris*Draw);
    }
    if(g>.001){
        float lum=dot(col,vec3(.299,.587,.114));
        float rim=smoothstep(.033,.19,length(vec2(dFdx(lum),dFdy(lum))));
        float block=hash(floor(gl_FragCoord.x*.4)+floor(gl_FragCoord.y*.4)*251.);
        float tone=smoothstep(.10,.58,lum+block*.04);
        float dark=1.-smoothstep(.03,.135,lum);
        vec3 ink=mix(black,red,tone);
        float stroke=slit(d,.0025)+slit(d-.013,.0008)*step(.1,abs(u));
        if(type>.5&&type<1.5){
            ink=mix(black,red,tone);
            stroke=slit(abs(d)-.006,.0017)+slit(d,.0012);
            ink*=1.-slit(d,.005);
            ink+=red*exp(-abs(d)*54.)*.37;
        }else if(type>1.5&&type<2.5){
            float crosshatch=min(abs(fract(d*14.+.5)-.5),abs(fract(u*14.+.5)-.5));
            stroke+=slit(crosshatch,.025)*(1.-smoothstep(.18,.42,r));
            ink=mix(red,black,tone);
            ink+=red*exp(-crosshatch*8.)*.56;
        }else if(type>2.5&&type<3.5){
            float split=smoothstep(.0,1.32,t);
            float nib=abs(d)-(.0016+.0029*split);
            ink=mix(vec3(.95,.97,1.),vec3(.006),tone);
            ink=mix(ink,vec3(.004),1.-smoothstep(-.001,.001,nib));
            stroke=slit(d,.0017)+slit(nib,.001)*step(.19,abs(u));
            ink+=vec3(.86,.94,1.)*exp(-abs(d)*131.)*.52;
        }else if(type>3.5){
            // The jaw, roof and horns make the silhouette. Leave the mouth clear.
            float silhouette=smoothstep(.067,.22,lum+.21*col.r);
            ink=t<.69?mix(vec3(.94),black,silhouette):mix(black,red,silhouette);
            stroke=slit((fract(a*.35)-.5)*r,.009)*smoothstep(.27,.64,r);
        }
        ink=mix(ink,paper,min(1.,rim*.87+stroke+streak*.85));
        ink*=.9+.1*block;
        // Preserve scene contrast even at the peak of an impact.
        col=mix(col,ink,min(g,.76));
    }
    if(Radiance>.001 && g<.99){
        vec3 closeLight=texture(NearLight,uv).rgb;
        vec3 halo=texture(FarLight,uv).rgb;
        vec3 light=closeLight*vec3(.72,.47,.42)+halo*vec3(.95,.42,.36);
        // Neutral highlights flare around white edges on contact. Keep crimson channels in the shadows.
        float cold=min(closeLight.g,closeLight.b)*1.53+min(halo.g,halo.b)*1.22;
        light=mix(light,vec3(.79,.9,1.)*cold,clamp(Silver,0.,1.));
        // Retain dark cores, rather than lifting every shadow in the frame.
        col+=light*Radiance*(1.-g)*(1.-clamp(col,0.,1.))*.86;
    }
    fragColor=vec4(col,1.);
}
