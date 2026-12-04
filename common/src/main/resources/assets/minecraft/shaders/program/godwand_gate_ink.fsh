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
// Sword Rain: the lens broken by a sword (2026-11-24), 0..1 - the frame split into shards of glass round the point, each slid, colour-split and
// shaded on its own, jittering, with bright seams between: a broken, glitching picture rather than cracks drawn over it.
uniform float Shatter;
uniform float Grade;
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

vec2 hash2(vec2 p) {
    p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
    return fract(sin(p) * 43758.5453);
}

void main() {
    vec2 at = warped(texCoord);
    // The broken lens: Voronoi shards in a space squeezed toward the point, so they are fine at the centre and large at the edges.
    vec2 shardH = vec2(0.5), shardSplit = vec2(0.0);
    float seam = 0.0;
    if (Shatter > 0.0) {
        vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
        vec2 d = (texCoord - vec2(0.5)) * aspect;
        vec2 p = d * 6.0 / (0.25 + length(d));
        vec2 g = floor(p), f = fract(p), id = g;
        float f1 = 9.0, f2 = 9.0;
        for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
            vec2 o = vec2(float(x), float(y)), c = o + hash2(g + o) - f;
            float dd = dot(c, c);
            if (dd < f1) { f2 = f1; f1 = dd; id = g + o; } else if (dd < f2) f2 = dd;
        }
        shardH = hash2(id + 17.0);
        // Re-rolled every few frames: the broken picture jumps and stutters.
        vec2 jit = hash2(id + floor(WarpTime * 7.0)) - 0.5;
        vec2 slide = (shardH - 0.5) * 0.1 + jit * 0.018 + normalize(d + 1e-4) * 0.02 * shardH.x;
        at += slide * Shatter / aspect;
        shardSplit = (0.003 + 0.012 * shardH.y) * Shatter * normalize(shardH - 0.5 + 1e-4);
        seam = 1.0 - smoothstep(0.0, 0.035, sqrt(f2) - sqrt(f1));
    }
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
    if (Shatter > 0.0) {
        scene = vec3(texture(DiffuseSampler, at + shardSplit).r, scene.g, texture(DiffuseSampler, at - shardSplit).b);
        // Each shard catches the light differently; a few go negative for a frame as the glitch tears them.
        scene *= mix(1.0, 0.7 + 0.6 * shardH.x, Shatter);
        if (shardH.y > 0.93 && fract(WarpTime * 3.5 + shardH.x) < 0.3) scene = mix(scene, vec3(1.0) - scene, Shatter);
        scene = mix(scene, vec3(1.0, 0.97, 0.9), seam * 0.6 * Shatter);
    }
    // Sword Rain's night (art review, 2026-11-26): the world cooled to a dim blue-teal and less colourful, the bright light kept as it is, so the
    // white and gold of the spell stand out from everything else.
    // Ice Domain's grade (owner, 2026-12-04: the colours not beautiful enough; refs: ice caverns): Grade 1..2. Shadows sink to deep navy,
    // the mid tones turn saturated azure, the light stays cyan-white, and the contrast rises, so the pale ice reads as lit glass in the dark.
    // Grade above 1 also carries Ice Domain's closing-in (2 per 64th of it, over the grade's own 0..1), so no new uniform (and no adapter) is needed.
    float spot = Grade > 1.0 ? floor((Grade - 1.0) / 2.0) / 64.0 : 0.0;
    if (Grade > 1.0 && Ink < 0.5) {
        float g = Grade - 1.0 - 128.0 * spot;
        float l = dot(scene, vec3(0.2126, 0.7152, 0.0722));
        vec3 sat = max(mix(vec3(l), scene, 1.35), 0.0);
        vec3 toned = sat * mix(vec3(0.5, 0.74, 1.28), vec3(0.94, 1.02, 1.06), smoothstep(0.12, 0.8, l));
        vec3 s = clamp(toned, 0.0, 1.0);
        s = mix(s, s * s * (3.0 - 2.0 * s), 0.5);
        s += vec3(0.0, 0.01, 0.035) * (1.0 - smoothstep(0.0, 0.18, l));
        scene = mix(scene, s, g);
        vec2 v = texCoord - 0.5;
        scene *= 1.0 - g * 0.4 * smoothstep(0.25, 0.75, dot(v, v) * 2.0);
    } else if (Grade > 0.0 && Ink < 0.5) {  // skip under impact/censor ink frames so midnight vignette never crushes silhouettes or key colour
        float l = dot(scene, vec3(0.2126, 0.7152, 0.0722));
        vec3 cool = mix(vec3(l), scene, 0.45) * vec3(0.80, 0.94, 1.12) * 0.82;
        // The spell's gold is spared the cooling and warmed a touch (owner, 2026-11-29: it looked washed out, "a little more gold, not too much").
        float warm = smoothstep(0.04, 0.22, scene.r - scene.b) * smoothstep(0.08, 0.3, l);
        scene = mix(scene, cool, Grade * (1.0 - smoothstep(0.45, 0.8, l)) * (1.0 - 0.85 * warm));
        scene = mix(scene, scene * vec3(1.06, 0.98, 0.78), Grade * warm * 0.7);
        // A soft dark edge, so the world and the spell's light sit in one picture (owner, 2026-11-27: no grain - it read as noise).
        vec2 v = texCoord - 0.5;
        scene *= 1.0 - Grade * 0.35 * smoothstep(0.25, 0.75, dot(v, v) * 2.0);
    }
    // (owner, 2026-12-04) the beat before the bloom: the whole frame goes black and one point of blue light hangs where the bud is - a
    // light drawn on the screen, not the bud itself. Spot 0..0.5 is the dark coming in; 0.5..1 the point sweeping one stroke of light
    // across the black, its trail thinning behind it, then bursting (refs: docs/refs/ice-domain/quiet-dot-trail-ref-*).
    if (spot > 0.0 && Ink < 0.5) {
        float dark = min(spot * 2.0, 1.0), ph = max(spot * 2.0 - 1.0, 0.0);
        float u = smoothstep(0.0, 1.0, min(ph / 0.8, 1.0)), b = max(ph - 0.8, 0.0) / 0.2;
        float asp = OutSize.x / OutSize.y;
        vec2 P = texCoord * vec2(asp, 1.0), S = vec2(CenterX * asp, CenterY);
        const float RA = 0.38, SWEEP = 2.1;
        vec2 C0 = S + vec2(RA, 0.0), q = P - C0;
        float t = mod(3.14159265 - atan(q.y, q.x), 6.2831853) / SWEEP;   // 0 at the bud, 1 at the stroke's end, along the arc
        float ha = 3.14159265 - SWEEP * u;
        vec2 H = C0 + RA * vec2(cos(ha), sin(ha));
        float dist = abs(length(q) - RA), back = u - t;
        float tt = (back >= 0.0 && back <= 0.45 && u > 0.0) ? 1.0 - back / 0.45 : 0.0;
        float fade = 1.0 - b;
        float lw = dist / (0.0012 + 0.0035 * tt);
        float line = exp(-lw * lw) * pow(max(tt, 1e-4), 1.3) * fade;
        float lglow = exp(-dist / (0.01 + 0.02 * tt)) * tt * tt * 0.5 * fade;
        float dh = length(P - H);
        float r = (0.006 + 0.45 * b * b) * (1.0 + 0.15 * sin(WarpTime * 14.0) * (1.0 - step(0.001, u)));   // throbs while it waits
        float core = exp(-(dh / r) * (dh / r));
        float halo = exp(-dh / (r * 4.0 + 0.012));
        float wide = exp(-dh / (0.12 + 0.6 * b));
        float streak = exp(-abs(P.y - H.y) / (r * 0.5 + 0.002)) * exp(-abs(P.x - H.x) / (0.12 + 0.7 * b));
        vec3 dot_ = vec3(1.0) * (core + line) + vec3(0.3, 0.58, 1.0) * (halo * 0.9 + lglow) + vec3(0.08, 0.22, 0.6) * wide * 0.45
                + vec3(0.55, 0.8, 1.0) * streak * 0.5;
        scene = scene * (1.0 - dark) + dot_ * dark;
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
    float tone = abs(smoothstep(0.30, 0.36, dot(scene, vec3(0.2126, 0.7152, 0.0722))) - smoothstep(0.025, 0.085, edge));
    // Ink 3 and 4: the same two frames in violet (Purple's blast, owner 2026-11-19), deep violet and bright lilac instead of black and white.
    // Ink 5 and 6: in gold (Sword Rain's 開天, 2026-11-22), burnt black and molten gold.
    bool violet = Ink > 2.5 && Ink < 4.5, gold = Ink > 4.5;
    float mode = gold ? Ink - 4.0 : violet ? Ink - 2.0 : Ink;
    if (mode > 1.5) tone = 1.0 - tone;
    vec3 col = gold ? mix(vec3(0.07, 0.03, 0.0), vec3(1.0, 0.83, 0.4), tone) : violet ? mix(vec3(0.05, 0.0, 0.13), vec3(0.88, 0.48, 1.0), tone) : vec3(tone);
    fragColor = vec4(col, 1.0);
}
