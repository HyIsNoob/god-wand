#version 150
in vec2 uv;
in vec4 tint;
uniform float Age;
out vec4 fragColor;

float hash(vec2 p){
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float grain(vec2 p){
    vec2 b=floor(p), t=fract(p);
    t=t*t*(3.-2.*t);
    return mix(mix(hash(b),hash(b+vec2(1,0)),t.x),mix(hash(b+vec2(0,1)),hash(b+1.),t.x),t.y);
}
float soft(float x,float width){
    float aa=max(fwidth(x)*.6,.001);
    return 1.-smoothstep(width-aa,width+aa,abs(x));
}
void main(){
    float x=uv.x, y=fract(uv.y)*2.-1., k=floor(uv.y);
    float d=abs(y);
    if(k<.5){
        // Pass zero only. RGB tags are constant over a blade.
        if(tint.r>.5 && tint.g<.5){
            float stripe=soft(y-.62,.092)+soft(y+.76,.046);
            fragColor=vec4(vec3(min(1.,stripe)),tint.a*soft(y,.96));
            return;
        }
        if(tint.r>.5){
            float stripe=soft(y+.08,.63)*(1.-soft(y+.55,.035));
            vec3 ice=mix(vec3(.009,.002,.008),vec3(1.),stripe+soft(y-.79,.026));
            fragColor=vec4(ice,tint.a*soft(y,.98));
            return;
        }
        if(tint.g<.5){
            vec3 ink=vec3(.8,.007,.032)*smoothstep(.81,1.,d);
            ink+=vec3(1.)*(soft(y-.77,.042)+soft(y+.78,.018));
            fragColor=vec4(ink,tint.a*soft(y,.99));
            return;
        }
        // Obsidian interior. The leading lip carries the white glint.
        float flow=x*8.-Age*1.85;
        float streak=grain(vec2(flow,y*8.+x*2.));
        float cut=grain(vec2(flow*2.3,y*21.+x*5.-Age*.6));
        float r=y+.10*(cut-.5)+.07*sin(x*20.+Age*2.);
        float ragged=1.-smoothstep(.76,1.07,abs(r)-.21*streak);
        float rim=smoothstep(.54,.97,abs(r)+.29*streak-.12);
        vec3 col=mix(vec3(.018,.002,.014),vec3(.31,.002,.049),streak*streak*.45);
        col+=vec3(.72,.002,.05)*rim*(.54+.62*cut);
        col+=vec3(.85,.025,.08)*soft(r+.76,.046)*streak;
        float line=y-.31-.009*streak;
        float hot=soft(line,.066+.019*streak);
        col+=vec3(1.,.045,.025)*exp(-abs(line)*9.);
        col=mix(col,vec3(1.,.96,.87),hot);
        float scar=soft(r+.32,.024)*smoothstep(.45,.78,cut);
        col+=scar*vec3(.99,.06,.025);
        fragColor=vec4(col,tint.a*ragged);
    }else if(k<1.5){
        // Smooth feather, no hard boundary at either end.
        float a=exp(-d*d*6.)*(1.-smoothstep(.72,1.,d));
        float ends=smoothstep(0.,.17,min(x,1.-x));
        fragColor=vec4(tint.rgb,a*ends*tint.a);
    }else if(k<2.5){
        float s=grain(vec2(16.*x-4.*Age,3.*y));
        fragColor=vec4(tint.rgb,tint.a*soft(y,.31+.52*s)*(.36+.64*s));
    }else{
        fragColor=tint;
    }
}
