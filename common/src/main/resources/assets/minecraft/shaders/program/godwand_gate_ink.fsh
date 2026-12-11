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
    // Ice Domain's grade (owner, 2026-12-04: the colours not beautiful enough; refs: ice caverns): Grade 1..2. All of it is mapped onto the
    // refs' steel-slate palette (below).
    // Grade above 1 also carries Ice Domain's closing-in (2 per 64th of it, over the grade's own 0..1), so no new uniform (and no adapter) is needed.
    float spot = Grade > 1.0 ? floor((Grade - 1.0) / 2.0) / 64.0 : 0.0;
    if (Grade > 1.0 && Ink < 0.5) {
        float g = Grade - 1.0 - 128.0 * spot;
        float dim = max(g - 1.0, 0.0);   // above 1: the full grade, and the world sunk under a move (IceDomainRenderer.moveDim)
        g = min(g, 0.85);
        // (owner, 2026-12-04: "the colours don't match the refs, take them from the images, make it all one") a gradient map onto the
        // palette measured from docs/refs/ice-domain (snowflake-carved-ice-ref, radiate-freeze-ref-*): desaturated steel slate, hue ~213,
        // from #0e141c through #1c2633, #303d4e, #4b5d76, #647996, #87a0be, #afcee9 to a blue-white; a little of the scene's own colour stays.
        float l = dot(scene, vec3(0.2126, 0.7152, 0.0722));
        float mx = max(scene.r, max(scene.g, scene.b));
        float t = clamp(mix(l, mx, 0.45) * 1.05, 0.0, 1.0);   // the brightest channel counts too, or a blue light would sink to black
        // (owner, 2026-12-07: "hơi đơn màu", layers of white and pale blue all as bright as each other, running together and burying the
        // things that matter) more depth between near, middle and far: the darks a deep indigo and ice blue, the middle an azure going to
        // a fresh ice cyan, white only at the very top (the hottest cores, the cut edges); more contrast, and more of each thing's own
        // colour kept so the cyan lines and the deep roots part from each other. Restore point before this pass: git tag ice-palette-before.
        t = mix(t, t * t * (3.0 - 2.0 * t), 0.55);
        t = mix(t, t * t * (1.6 - 0.6 * t) * smoothstep(0.0, 0.9, t) + t * smoothstep(0.8, 1.0, t) * 0.15, dim);   // mids down hard, the core kept
        vec3 ramp = mix(vec3(0.02, 0.03, 0.08), vec3(0.04, 0.07, 0.17), smoothstep(0.0, 0.12, t));
        ramp = mix(ramp, vec3(0.07, 0.14, 0.32), smoothstep(0.08, 0.26, t));
        ramp = mix(ramp, vec3(0.13, 0.27, 0.52), smoothstep(0.22, 0.42, t));
        ramp = mix(ramp, vec3(0.22, 0.45, 0.72), smoothstep(0.38, 0.58, t));
        ramp = mix(ramp, vec3(0.38, 0.69, 0.9), smoothstep(0.54, 0.74, t));
        ramp = mix(ramp, vec3(0.66, 0.89, 0.98), smoothstep(0.7, 0.9, t));
        ramp = mix(ramp, vec3(0.96, 0.99, 1.0), smoothstep(0.93, 1.0, t));
        vec3 s = mix(ramp, ramp * (0.75 + 0.5 * scene / max(mx, 0.02)), 0.4);
        // The world slash's crimson ribbons are the one warm accent (design palette): kept out of the grade.
        float crimson = smoothstep(0.08, 0.3, scene.r - max(scene.g, scene.b));
        scene = mix(scene, s, g * (1.0 - 0.9 * crimson));
        vec2 v = texCoord - 0.5;
        scene *= 1.0 - (g * 0.4 + dim * 0.35) * smoothstep(0.25 - 0.15 * dim, 0.75, dot(v, v) * 2.0);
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
    // light drawn on the screen, not the bud itself. Spot 0..0.5 is the dark coming in, 0.5..1 the point blazing up where it is into
    // the impact frame (a stroke across the screen was tried: it left the light far from where the lily then opens).
    if (spot > 0.0 && Ink < 0.5) {
        float dark = min(spot * 2.0, 1.0), b = max(spot * 2.0 - 1.0, 0.0);
        vec2 sd = (texCoord - vec2(CenterX, CenterY)) * vec2(OutSize.x / OutSize.y, 1.0);
        float d = length(sd);
        float r = (0.006 + 0.3 * b * b) * (1.0 + 0.15 * sin(WarpTime * 14.0) * (1.0 - b));   // throbbing, still once it blazes
        float core = exp(-(d / r) * (d / r));
        float halo = exp(-d / (r * 4.0 + 0.012));
        float wide = exp(-d / (0.12 + 0.6 * b));
        float streak = exp(-abs(sd.y) / (r * 0.5 + 0.002)) * exp(-abs(sd.x) / (0.12 + 0.7 * b));   // a thin flare across it
        // (owner, 2026-12-04) the point in the grade's steel blue: a blue-white core, a slate-blue halo and glow.
        vec3 dot_ = vec3(0.94, 0.97, 1.0) * core + vec3(0.46, 0.62, 0.9) * halo * 0.9 + vec3(0.16, 0.22, 0.34) * wide * 0.45 + vec3(0.66, 0.79, 0.95) * streak * 0.5;
        scene = scene * (1.0 - dark) + dot_ * dark;
    }
    // The scope bars stay black: the frame flips, not the screen.
    if (Ink < 0.5 || texCoord.y < Bar || texCoord.y > 1.0 - Bar) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    // Ink 13: Ice Domain's white frame: radiant sakuga flash white, razor cut & strong silhouettes as sharp ink, graphic corner speed-streaks.
    if (Ink > 12.5 && Ink < 13.5) {
        vec2 q = 2.5 / OutSize;
        float l = (lum(texCoord) * 2.0 + lum(texCoord + vec2(q.x, 0.0)) + lum(texCoord - vec2(q.x, 0.0))
                 + lum(texCoord + vec2(0.0, q.y)) + lum(texCoord - vec2(0.0, q.y))) / 6.0;
        float cutInk = smoothstep(0.75, 0.94, l);
        vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
        vec2 d = (texCoord - vec2(0.5)) * aspect;
        float r = length(d), ang = atan(d.y, d.x);
        float streakN = fract(sin(floor(ang * 44.0) * 91.7 + floor(WarpTime * 12.0) * 13.3) * 43758.5453);
        float streak = step(0.84, streakN) * smoothstep(0.45, 0.85, r);
        float inkMask = clamp(max(cutInk * 0.92, streak * 0.85), 0.0, 1.0);
        fragColor = vec4(mix(vec3(0.97, 0.98, 1.0), vec3(0.02, 0.03, 0.07), inkMask), 1.0);
        return;
    }
    // Ink 7 and 8: Sword Rain's censor shot (2026-11-24) - the world was covered in a key magenta; that is the ground, all else the figure:
    // black figure on white (7), or white on black (8). Flat, no lines: a silhouette.
    if (Ink > 6.5 && Ink < 8.5) {
        bool key = scene.r > 0.55 && scene.b > 0.55 && scene.g < 0.4;
        float t = key ? 1.0 : 0.0;
        if (Ink > 7.5) t = 1.0 - t;
        fragColor = vec4(vec3(t), 1.0);
        return;
    }
    vec2 px = 1.5 / OutSize;
    // Ink 9 and 10: Ice Domain's cut (owner, 2026-12-06, ref slash-progression-6): painted in red and black, what is lit a white cut through
    // it; the red laid on in broad strokes. 10 is the same with the red and black swapped round.
    // (owner, 2026-12-07, after r117: the frames read as a glitch - every busy block edge inked, the red in wavy bands) clean: three flat
    // tones from a softened picture, so only the big shapes survive - ink black, one red, a white cut - and only the strongest outlines
    // Ink 11 and 12: the same clean flat way in black and white (Ice Domain's dive): what is lit white on ink (11), or turned over (12)
    if (Ink > 10.5 && Ink < 12.5) {
        vec2 q = 3.0 / OutSize;
        float l = (lum(texCoord) * 2.0 + lum(texCoord + vec2(q.x, 0.0)) + lum(texCoord - vec2(q.x, 0.0))
                 + lum(texCoord + vec2(0.0, q.y)) + lum(texCoord - vec2(0.0, q.y))) / 6.0;
        vec2 r2 = 2.5 * q;
        float e2 = length(vec2(lum(texCoord + vec2(r2.x, 0.0)) - lum(texCoord - vec2(r2.x, 0.0)),
                               lum(texCoord + vec2(0.0, r2.y)) - lum(texCoord - vec2(0.0, r2.y))));
        float t = smoothstep(0.3, 0.33, l);
        t = mix(t, 1.0 - t, smoothstep(0.16, 0.24, e2) * 0.9);
        if (Ink > 11.5) t = 1.0 - t;
        fragColor = vec4(mix(vec3(0.02, 0.03, 0.06), vec3(0.97, 0.98, 1.0), t), 1.0);
        return;
    }
    if (Ink > 8.5 && Ink < 10.5) {
        vec2 q = 3.0 / OutSize;
        float l = (lum(texCoord) * 2.0 + lum(texCoord + vec2(q.x, 0.0)) + lum(texCoord - vec2(q.x, 0.0))
                 + lum(texCoord + vec2(0.0, q.y)) + lum(texCoord - vec2(0.0, q.y))) / 6.0;
        vec2 r2 = 2.5 * q;
        float e2 = length(vec2(lum(texCoord + vec2(r2.x, 0.0)) - lum(texCoord - vec2(r2.x, 0.0)),
                               lum(texCoord + vec2(0.0, r2.y)) - lum(texCoord - vec2(0.0, r2.y))));
        float v = 1.0 - abs(texCoord.y - 0.5) * 2.0;
        vec3 red = mix(vec3(0.62, 0.01, 0.05), vec3(0.92, 0.05, 0.11), v);
        vec3 black = vec3(0.02, 0.01, 0.025);
        float mid = smoothstep(0.16, 0.18, l), hi = smoothstep(0.58, 0.61, l);
        float crossFlare = exp(-abs(texCoord.y - 0.50) * 110.0) * smoothstep(0.0, 0.25, 1.0 - abs(texCoord.x - 0.5) * 1.4);
        vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
        float radialR = length((texCoord - vec2(0.5)) * aspect);
        float edgeFrame = smoothstep(0.75, 1.12, radialR);
        vec3 col = Ink > 9.5 ? mix(red, black, mid) : mix(black, red, mid);
        col = mix(col, black, edgeFrame * 0.55);
        col = mix(col, vec3(0.98, 0.97, 0.95), clamp(max(hi, crossFlare * 0.85), 0.0, 1.0));
        col = mix(col, black, smoothstep(0.16, 0.24, e2) * (1.0 - hi) * (Ink > 9.5 ? 1.0 - mid : mid));
        fragColor = vec4(col, 1.0);
        return;
    }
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
