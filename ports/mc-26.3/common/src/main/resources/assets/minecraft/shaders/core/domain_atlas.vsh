#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DomainData {
    mat4 Clip;
    mat4 ModelViewMat;
    mat4 ProjMat;
    mat4 Unclip;
    vec4 dAge;
    vec4 dAxis;
    vec4 dBase;
    vec4 dBeat;
    vec4 dCenter;
    vec4 dDraw;
    vec4 dEmitter;
    vec4 dForward;
    vec4 dFront;
    vec4 dHit;
    vec4 dOrigin;
    vec4 dParams;
    vec4 dPlane;
    vec4 dRadiance;
    vec4 dScar0;
    vec4 dScar1;
    vec4 dScar2;
    vec4 dScar3;
    vec4 dScar4;
    vec4 dSilver;
    vec4 dStep;
    vec4 dStep0;
    vec4 dStep1;
    vec4 dStep10;
    vec4 dStep11;
    vec4 dStep2;
    vec4 dStep3;
    vec4 dStep4;
    vec4 dStep5;
    vec4 dStep6;
    vec4 dStep7;
    vec4 dStep8;
    vec4 dStep9;
    vec4 dStroke;
    vec4 dStyle;
    vec4 dSun;
    vec4 dTime;
    vec4 dTint;
    vec4 dTransitClock;
};
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 0) out vec2 uv;
layout(location = 2) in vec4 Color;


#define Tint dTint
layout(location = 1) out vec4 shade;
void main(){
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    shade=Color*Tint;
    uv=UV0;
}
