#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 shade;
out vec3 offset;
void main(){
    vec4 eye=ModelViewMat*vec4(Position,1.);
    gl_Position=ProjMat*eye;
    offset=eye.xyz;
    shade=Color;
}
