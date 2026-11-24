#version 150
// Silent Gate impact frame, the anime kind: for a frame or two the picture is ink, two tones and nothing between. Ink 1: what is lit is white on black;
// Ink 2: the same turned over, black on white. Outlines survive as lines, so shapes in the dark are still drawn. Ink 0 passes the frame through.
uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Ink;
uniform float Bar;
// Blue/Red/Purple: the world bent round Purple (a swirl, a pinch and a ripple), 0 leaves the frame untouched.
uniform float CenterX;
uniform float CenterY;
uniform float Warp;
uniform float WarpRadius;
uniform float WarpTime;
// Sword Rain: a smear of motion along (BlurX, BlurY) on the screen, Blur long (a share of the width) - the fast sideways shots (owner, 2026-11-23).
uniform float Blur;
uniform float BlurX;
uniform float BlurY;
// Sword Rain: the colours torn apart for a few frames after each blow (red out, blue in, from the frame's centre), Aberration as a share of the width.
uniform float Aberration;
// Sword Rain: the frame tearing into sliding bands (a digital glitch) as the caster vanishes, 0..1.
uniform float Glitch;
in vec2 texCoord;
out vec4 fragColor;

float lum(vec2 uv) {
    return dot(texture(DiffuseSampler, uv).rgb, vec3(0.2126, 0.7152, 0.0722));
}

vec2 warped(vec2 uv) {
    if (Warp <= 0.0) return uv;
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 c = vec2(CenterX, CenterY);
    vec2 d = (uv - c) * aspect;
    float r = length(d), R = max(WarpRadius, 0.001);
    // Gravitational lensing round the sphere's edge: strongest just outside the rim, fading over about one radius; the light behind is pulled
    // towards the centre and dragged a little round it, so the background bends round Purple like round a black hole.
    // Owner, 2026-11-18: only a thin skin of bent space at the surface.
    float ring = smoothstep(0.9 * R, R, r) * exp(-max(r - R, 0.0) / (0.22 * R));
    float k = Warp * ring;
    float a = k * 0.6 + 0.03 * k * sin(WarpTime * 3.0 + r * 40.0);
    d = mat2(cos(a), -sin(a), sin(a), cos(a)) * d;
    d *= 1.0 - 0.45 * k * (R / max(r, 0.001));
    return c + d / aspect;
}

void main() {
    vec2 at = warped(texCoord);
    if (Glitch > 0.0) {
        float t = floor(WarpTime * 40.0);
        float band = floor(texCoord.y * 22.0 + 3.0 * fract(sin(t * 3.7) * 91.3));
        float h = fract(sin(band * 12.9898 + t * 78.233) * 43758.5453);
        if (h < Glitch * 0.6) at.x += (fract(h * 91.7) - 0.5) * 0.16 * Glitch;
    }
    vec3 scene = texture(DiffuseSampler, at).rgb;
    if (Blur > 0.0) {
        vec2 step = vec2(BlurX, BlurY) * Blur / 8.0;
        vec3 sum = scene;
        for (int i = 1; i <= 4; i++) sum += texture(DiffuseSampler, at + step * float(i)).rgb + texture(DiffuseSampler, at - step * float(i)).rgb;
        scene = sum / 9.0;
    }
    if (Aberration > 0.0) {
        vec2 off = (texCoord - vec2(0.5)) * Aberration * 2.0;
        scene = vec3(texture(DiffuseSampler, at + off).r, scene.g, texture(DiffuseSampler, at - off).b);
    }
    // The scope bars stay black: the frame flips, not the screen.
    if (Ink < 0.5 || texCoord.y < Bar || texCoord.y > 1.0 - Bar) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    // Ink 7 and 8: Sword Rain's censor shot (2026-11-24) - the world was covered in a key magenta; that is the ground, all else the figure:
    // black figure on white (7), or white on black (8). Flat, no lines: a silhouette.
    if (Ink > 6.5) {
        bool key = scene.r > 0.55 && scene.b > 0.55 && scene.g < 0.4;
        float t = key ? 1.0 : 0.0;
        if (Ink > 7.5) t = 1.0 - t;
        fragColor = vec4(vec3(t), 1.0);
        return;
    }
    vec2 px = 1.5 / OutSize;
    float edge = length(vec2(lum(texCoord + vec2(px.x, 0.0)) - lum(texCoord - vec2(px.x, 0.0)),
                             lum(texCoord + vec2(0.0, px.y)) - lum(texCoord - vec2(0.0, px.y))));
    // Lit or not, and the outlines drawn in the other tone: black lines inside what is white, white lines in the dark. A flat silhouette would lose the drawing.
    float tone = abs(smoothstep(0.30, 0.36, dot(scene, vec3(0.2126, 0.7152, 0.0722))) - smoothstep(0.04, 0.10, edge));
    // Ink 3 and 4: the same two frames in violet (Purple's blast, owner 2026-11-19), deep violet and bright lilac instead of black and white.
    // Ink 5 and 6: in gold (Sword Rain's 開天, 2026-11-22), burnt black and molten gold.
    bool violet = Ink > 2.5 && Ink < 4.5, gold = Ink > 4.5;
    float mode = gold ? Ink - 4.0 : violet ? Ink - 2.0 : Ink;
    if (mode > 1.5) tone = 1.0 - tone;
    vec3 col = gold ? mix(vec3(0.07, 0.03, 0.0), vec3(1.0, 0.83, 0.4), tone) : violet ? mix(vec3(0.05, 0.0, 0.13), vec3(0.88, 0.48, 1.0), tone) : vec3(tone);
    fragColor = vec4(col, 1.0);
}
