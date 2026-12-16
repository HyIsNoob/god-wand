#version 150
in vec4 shade;
in vec3 offset;
out vec4 fragColor;
void main(){
    // Thin only the background cuts that pass through the line of sight.
    // The player's attacks, the shrine and particles use separate batches.
    float d=length(offset);
    float focus=length(offset.xy)/max(.15,-offset.z);
    float mask=smoothstep(.64,2.58,d)*mix(.13,1.,smoothstep(.025,.19,focus));
    fragColor=vec4(shade.rgb,shade.a*mask);
}
