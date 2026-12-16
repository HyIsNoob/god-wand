#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Unclip;
uniform vec3 Forward;
uniform vec3 Axis;
uniform vec4 Plane;    // unit screen tangent, centre UV
uniform vec4 Beat;     // reveal, split, world cut, age
uniform vec4 Emitter;  // local centre, current radius
uniform vec4 Params;   // progress, projected half width, refraction, grade
in vec2 at;
out vec4 fragColor;
vec3 pos(vec2 uv,float z){
    vec4 p=Unclip*vec4(uv*2.-1.,z*2.-1.,1.);
    return p.xyz/max(p.w,.00001);
}
float energy(float a){return exp(-abs(a));}
float sat(float a){return clamp(a,0.,1.);}
void main(){
    vec2 scale=vec2(float(textureSize(Scene,0).x)/float(textureSize(Scene,0).y),1.);
    vec2 tangent=Plane.xy, normal=vec2(-Plane.y,Plane.x);
    vec2 rel=(at-Plane.zw)*scale;
    float across=dot(rel,tangent);
    float u=across/max(.001,Params.y);
    float v=dot(rel,normal);
    float d=abs(v);
    float front=2.*Params.x-1.;
    float span=(1.-smoothstep(.75,1.04,abs(u)))*(1.-smoothstep(front-.08,front+.04,u));
    float depth=texture(Depth,at).r;
    vec3 world=pos(at,depth);
    bool worldCut=Beat.z>.5;
    // Keep the focal line clean. Displace the horizon as two rigid halves.
    // Fixed cross section. The apparent opening comes from opposing
    // displacement on the two banks, not a widening black mask.
    float slit=Beat.y*(.0021+.0018*(1.-smoothstep(.24,.42,Beat.w)));
    float nearLimit=worldCut?-8.14:-.10;
    float forwardDepth=dot(world-Emitter.xyz,Forward);
    float visible=worldCut?step(nearLimit,forwardDepth):smoothstep(-1.35,.85,forwardDepth);
    float ripple=Params.z*energy(d*65.)*.008*sin(66.*u-Beat.w*30.);
    float shift=(ripple+.009*Params.z*sign(v)*energy(d*32.))*span;
    vec2 offset=(tangent*.59+normal*.81)*shift;
    if(worldCut){
        // Inverse mapping. Each half moves rigidly, including the skyline.
        // Near geometry (especially the caster) stays on the camera side of the cut.
        float side=sign(v);
        float slide=Beat.y*(.139+.061*smoothstep(.12,.43,Beat.w));
        float lens=exp(-max(d-slit,0.)*34.);
        float shock=exp(-abs(d-.098*smoothstep(.145,.47,Beat.w))*74.);
        float bend=Beat.y*(.017+.062*lens+.014*shock);
        offset=side*(tangent*(slide+.054*lens*Beat.y)-normal*bend);
    }
    offset*=visible/scale;
    // Keep UV in bounds and fade out near the viewport border.
    vec2 border=mix(at,1.-at,step(vec2(0.),offset));
    vec2 sampleUV=at+offset*smoothstep(vec2(.0),vec2(.14),border);
    // Compress at the outside edge instead of snapping back to the intact scene.
    if(worldCut) sampleUV=at+offset*min(vec2(1.),.988*border/max(abs(offset),vec2(.0001)));
    if(any(lessThan(sampleUV,vec2(.001)))||any(greaterThan(sampleUV,vec2(.999))))sampleUV=at;
    float other=texture(Depth,sampleUV).r;
    float otherDepth=dot(pos(sampleUV,other)-Emitter.xyz,Forward);
    if(worldCut&&otherDepth<nearLimit)sampleUV=at;
    if(!worldCut)sampleUV=mix(at,sampleUV,smoothstep(-1.35,.85,otherDepth));
    vec3 col=texture(Scene,sampleUV).rgb;
    float x=dot(world-Emitter.xyz,Axis);
    float distanceToBlade=length(world-Emitter.xyz-Axis*clamp(x,-Emitter.w,Emitter.w*front));
    float falloff=1.-smoothstep(.0,3.6,distanceToBlade);
    float kick=Beat.x*Params.w;
    // Leave detail in the stone, including when the player stands inside the light.
    col*=1.-kick*.23;
    float white=worldCut?1.:0.;
    vec3 rim=mix(vec3(1.,.042,.025),vec3(.86,.94,1.),white);
    col+=rim*falloff*falloff*(.38+col.r)*kick*(1.48-1.07*white);
    // The projected source may be narrower than a pixel at range. Scale the
    // two axes together so its aura cannot form a vertical, square pillar.
    float along=across-Params.y*(Params.x-1.);
    float radius=max(.001,Params.y*Params.x);
    float feather=clamp(.49*radius,.002,.046);
    vec2 delta=vec2(max(0.,abs(along)-.68*radius),v);
    float aura=exp(-dot(delta,delta)/(.68*feather*feather));
    col+=mix(vec3(.42,.013,.026),vec3(.13,.146,.16),white)*
        (worldCut?span*energy(d*20.):aura)*visible*kick;
    if(worldCut&&Beat.y>0.){
        float gate=visible*Beat.x;
        float edge=d-slit;
        float aa=.82/float(textureSize(Scene,0).y);
        float inside=1.-smoothstep(-aa,aa,edge);
        vec3 silver=vec3(.86,.95,1.);
        float shock=energy((d-.098*smoothstep(.145,.47,Beat.w))*98.);
        float shine=1.-smoothstep(.21,.46,Beat.w);
        col+=silver*gate*Beat.y*(.25*shock*shine+.17*energy(d*38.));
        col=mix(col,vec3(.001,.002,.005),inside*gate);
        // A single, hard polished lip and a much dimmer opposite edge.
        float bevel=energy((edge-aa)*min(1350.,1.32/aa));
        float glint=v<0.?1.:.46;
        col+=silver*gate*Beat.y*glint*(bevel*2.48+.34*energy(edge*166.));
        col+=silver*gate*shine*Beat.y*energy(v*872.)*1.73;
    }
    fragColor=vec4(col,1.);
}
