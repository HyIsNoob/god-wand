#version 150
uniform sampler2D Scene;
uniform vec4 Vector;
uniform vec4 State;
in vec2 at;
out vec4 fragColor;

float hash(float n) { return fract(sin(n*127.1+13.7)*43758.5453); }

void main(){
    vec2 size=vec2(textureSize(Scene,0));
    float power=-Vector.w, t=State.x;
    vec2 center=vec2(.5)+vec2(Vector.x*.12,Vector.y*.08)+vec2(.044,-.017)*power;
    vec2 p=(at-center)*vec2(size.x/size.y,1.);
    float r=length(p), a=atan(p.y,p.x+.00001);
    float edge=power*smoothstep(.18,.78,r);
    float rush=step(.5,Vector.z)*power;
    // Accelerate scenery out of the periphery while keeping the sight line sharp.
    vec2 ray=(at-center)*edge*(.135+.12*rush);
    vec2 tap=at-ray*(.30*rush*(1.-smoothstep(.0,4.,t)));
    vec3 base=texture(Scene,at).rgb;
    vec3 blur=vec3(0.);
    for(int i=1;i<=5;i++) blur+=texture(Scene,tap-ray*float(i)*.2).rgb*.2;
    vec3 col=mix(base,blur,edge*.88);
    float lane=a*19.;
    float seed=hash(floor(lane));
    float front=fract(seed*9.+t*(.11+.13*seed));
    float d=abs(fract(lane)-.24-.54*seed)*r;
    float slash=exp(-d*(21.+69.*seed))*smoothstep(.24+.34*front,.49+.44*front,r);
    float flare=exp(-abs(r-.26-.085*t-.11*sin(a*3.+t*.27))*24.);
    float gain=power*smoothstep(.16,.47,r);
    col*=1.-.36*edge;
    col+=mix(vec3(.08,.54,1.),vec3(.85,1.,1.),seed)*gain
         *(.84*slash*smoothstep(.29,.6,seed)+.29*flare*(.55+.45*cos(5.*a-t)));
    // Two offset silver streamers shear past the sides of the first-person view.
    // Keeping the leading edges off centre leaves the crosshair and hit target clear.
    if(Vector.z>.5 && t<5.){
        float sector=floor(a*9.);
        float id=hash(sector+47.);
        float u=fract(t*(.145+.12*id)+id*7.);
        float head=.22+.99*u*u;
        float tail=head-.06-.40*u;
        float spine=abs(fract(a*9.)-.2-.6*id)*r;
        float streak=smoothstep(tail,head,r)*(1.-smoothstep(head,head+.026,r));
        col+=mix(vec3(.14,.57,1.),vec3(.85,1.,1.),id)*streak*gain
             *(exp(-spine*15.)+.36*exp(-spine*3.))*smoothstep(.18,.45,r);
    }
    if(Vector.z>.5 && t<4.){
        for(int i=0;i<2;i++){
            float side=i==0 ? -1. : 1.;
            float u=clamp((t-.55*float(i)+.4)/3.35,0.,1.);
            float x=(at.x-.5)*side*2.;
            float y=(at.y-.5)*side;
            float head=.52+.76*u;
            float tail=.32+.53*u;
            float along=smoothstep(tail,tail+.29,x)*(1.-smoothstep(head-.1,head,x));
            float arc=y-.26*(x-.55)+.26*(x-.7)*(x-.7)-.23+.41*u;
            float w=.006+.017*smoothstep(.53,1.,x);
            float core=exp(-abs(arc)/w);
            float halo=exp(-abs(arc)*19.);
            float split=exp(-abs(arc+.065-.048*(x-.3))/(w*.36));
            col+=sin(3.14159*u)*along*(vec3(.75,.93,1.)*(.91*core+.46*split)
                       +vec3(.15,.56,1.)*halo*.58);
        }
    }
    fragColor=vec4(col,1.);
}
