#version 150
uniform sampler2D Scene;
uniform vec4 Step;
in vec2 at;
out vec4 fragColor;

// Extract small hot edges before the reduction. Keep daylight and the crimson sky dark.
vec3 sampleLight(vec2 d){
    vec3 c=texture(Scene,clamp(at+Step.xy*d,.001,.999)).rgb;
    if(Step.z<.5)return c;
    float red=smoothstep(.64,.99,c.r)*smoothstep(.09,.43,c.r-c.g);
    float white=smoothstep(.84,.996,min(c.r,min(c.g,c.b)));
    return c*max(red*.94,white*.91);
}
void main(){
    vec3 light;
    if(Step.z>.5){
        vec2 d=vec2(.5,.5);
        light=(sampleLight(d)+sampleLight(-d)+sampleLight(vec2(-d.x,d.y))+sampleLight(vec2(d.x,-d.y)))*.25;
    }else{
        // A rotated eight-tap disc prevents stacked axis-aligned box corners.
        light=sampleLight(vec2(0.))*.20;
        vec2 a=vec2(1.13,.47),b=vec2(-a.y,a.x);
        vec2 c=vec2(.81,1.94),e=vec2(-c.y,c.x);
        light+=(sampleLight(a)+sampleLight(-a)+sampleLight(b)+sampleLight(-b))*.14;
        light+=(sampleLight(c)+sampleLight(-c)+sampleLight(e)+sampleLight(-e))*.06;
    }
    fragColor=vec4(light,1.);
}
