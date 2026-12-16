#version 330
#extension GL_ARB_separate_shader_objects : require
// God Wand Blue/Red/Purple VFX. UV v < 2: the VFX atlas, tinted (no alpha cut-off, so edges stay soft).
// UV v >= 2: a procedural effect: id = floor(v) - 2, seed = floor(u), local (0..1, 0..1) = the fractional parts.
// Colour comes from a ramp built from the vertex tint (dark, tint, white hot); vertex alpha is the master alpha.

uniform sampler2D Sampler0;
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Globals {
    ivec3 CameraBlockPos;
    float GlintAlpha;
    vec3 CameraOffset;
    float GameTime;
    vec2 ScreenSize;
    int MenuBlurRadius;
    int UseRgss;
};
// Seconds: GameTime is the game time over 24000 ticks (20 minutes).
#define VfxTime (GameTime * 1200.0)

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    if (texCoord0.y < 2.0) {
        vec4 c = texture(Sampler0, texCoord0) * vertexColor;
        if (c.a < 0.004) discard;
        fragColor = c * ColorModulator;
        return;
    }
    int effect = int(floor(texCoord0.y)) - 2;
    vec2 p = clamp((fract(texCoord0) - 0.001) / 0.998, 0.0, 1.0);
    float seed = floor(texCoord0.x);
    float t = VfxTime + seed * 1.37;
    vec3 tint = vertexColor.rgb;
    vec2 q = p * 2.0 - 1.0;
    vec3 col = tint;
    float a = 0.0;

    // Lite keeps the packed UV and dual-pass ice protocol, with analytic silhouettes.
    float r = length(q);
    float band = max(0., 1. - abs(q.y));
    float core = band * band;
    core *= core;
    if (effect == 0 || effect == 25) {
        float rim = 1. - smoothstep(.0,.058,abs(r-.645));
        float heart = 1. - smoothstep(.0,.63,r);
        float wave = .5+.5*sin(34.*r+t*6.+q.y*5.);
        col = tint*(.4+.6*wave+rim) + vec3(rim*.55+heart*heart);
        a = (1.-smoothstep(.62,.95,r))*(effect==25 ? smoothstep(.25,.55,r) : 1.);
    } else if (effect == 2) {
        a = p.y*(1.-smoothstep(.0,.1+.7*p.y,abs(q.x)));
    } else if (effect == 3 || effect == 20) {
        a = max(0.,1.-r);
        a *= a;
        if(effect==20) col += vec3(.65*a);
    } else if (effect == 4) {
        a = 1.-smoothstep(.0,.13,abs(r-.81));
    } else if (effect == 6) {
        a = (1.-smoothstep(.0,.09,abs(q.x*q.y)))*(1.-smoothstep(.0,1.,r));
    } else if (effect == 7 || effect == 9) {
        float ray = sin(atan(q.y,q.x+.00001)*58.+t*3.);
        a = smoothstep(.9,1.,ray)*smoothstep(.24,.9,r);
        if(effect==7) a *= 1.-smoothstep(.62,1.,r);
    } else if (effect == 8 || effect == 15) {
        col = mix(vec3(.18,.01,.07),vec3(.01,.04,.19),p.x)*(.55+.35*sin(q.y*9.+t));
        a = 1.;
    } else if (effect == 10) {
        a = 1.-smoothstep(.85,.95,abs(q.x)+abs(q.y));
    } else if (effect == 16) {
        a = 1.;
    } else if (effect == 18 || effect == 19) {
        if(max(max(ColorModulator.r,ColorModulator.g),ColorModulator.b)<.001 && ColorModulator.a>.5){
            fragColor=vec4(1.);
            return;
        }
        float edge = smoothstep(.62,.99,abs(q.y));
        float vein = 1.-smoothstep(.0,.09,abs(q.y+.2*sin(p.x*16.)));
        col += vec3(.48*edge+.24*vein);
        a = mod(seed,2.)>.5 ? .34*edge+.17*vein : .48+.4*edge;
    } else if (effect == 21) {
        vec2 tile = p*6.2831853;
        float seams = abs(sin(tile.x*7.+sin(tile.y*3.))+sin(tile.y*5.));
        col = vec3(.12,.36,.58)+vec3(.32,.44,.48)*(1.-smoothstep(.0,.09,seams));
        a = mod(seed,2.)>.5 ? .16 : .92;
    } else if (effect == 22) {
        float radius = 2.*r;
        float front = 1.75*min(1.,vertexColor.r*1.6);
        float axis = min(abs(q.y),abs(abs(q.x)*.8660254-abs(q.y)*.5));
        float arms = (1.-smoothstep(.003,.023,axis))*(1.-smoothstep(.86,1.,radius));
        float glow = 1.-smoothstep(.0,.09,abs(radius-front));
        col = vec3(.1,.36,.55)+vec3(.58,.72,.85)*(arms+glow);
        a = (1.-smoothstep(front,front+.08,radius))*(mod(seed,2.)>.5 ? vertexColor.g*(arms+glow) : .84);
    } else {
        // Ribbons, bolts, chalk, plasma and ice cuts.
        float pulse = .82+.18*sin(p.x*24.-t*9.);
        bool cut = effect==5 || effect==17 || effect>=23;
        a = cut ? core*pulse : band*band*pulse;
        if(effect!=17 && effect!=11) col += vec3(core*core*.64);
    }
    fragColor = vec4(col, clamp(a,0.,1.) * vertexColor.a) * ColorModulator;
    if (fragColor.a < .003) discard;
}
