#version 150
// God Wand Blue/Red/Purple VFX. UV v < 2: the VFX atlas, tinted (no alpha cut-off, so edges stay soft).
// UV v >= 2: a procedural effect: id = floor(v) - 2, seed = floor(u), local (0..1, 0..1) = the fractional parts.
// Colour comes from a ramp built from the vertex tint (dark, tint, white hot); vertex alpha is the master alpha.

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float VfxTime;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.1, 0.17, 0.13));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

float fbm(vec3 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return v * 1.0333333;
}

float fbm3(vec3 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return v * 1.1071429;
}

float fbm2(vec3 p) {
    float v = 0.5 * noise(p);
    p = p * 2.03 + vec3(1.7, 9.2, 3.1);
    v += 0.25 * noise(p);
    return v * 1.3333333;
}

vec3 ramp(vec3 tint, float v) {
    vec3 dark = tint * 0.16;
    // Ink stays ink: a near-black tint only lifts to a dark wine, it never burns to white.
    float lum = dot(tint, vec3(0.3, 0.59, 0.11));
    vec3 hot = lum < 0.08 ? tint * 2.0 + vec3(0.16, 0.0, 0.03) : mix(tint, vec3(1.0), 0.6);
    return v < 0.5 ? mix(dark, tint, v * 2.0) : mix(tint, hot, (v - 0.5) * 2.0);
}

float ridge(float n) { return 1.0 - abs(n * 2.0 - 1.0); }
float sq(float x) { return x * x; }
float safePow(float x, float y) { return !(x > 0.0) ? 0.0 : pow(x, y); }

mat2 rot(float a) {
    float c = cos(a), s = sin(a);
    return mat2(c, -s, s, c);
}

#ifndef GODWAND_GOJO_ONLY
// Tileable (period 1 in p): lattice ids wrapped by the cell count, so a pattern runs on seamlessly from one tile to the next.
float hashP(vec2 c, float per, float s) { return hash(vec3(mod(c, per), s)); }

float noiseP(vec2 x, float per, float s) {
    vec2 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hashP(i, per, s), hashP(i + vec2(1.0, 0.0), per, s), f.x), mix(hashP(i + vec2(0.0, 1.0), per, s), hashP(i + vec2(1.0, 1.0), per, s), f.x), f.y);
}

float fbmP(vec2 p, float per, float s) {
    float v = 0.0, a = 0.5;
    vec2 x = p * per;
    for (int i = 0; i < 4; i++) {
        v += a * noiseP(x, per, s);
        x *= 2.0; per *= 2.0; a *= 0.5;
    }
    return v * 1.0666667;
}

float fbmP2(vec2 p, float per, float s) {
    vec2 x = p * per;
    float v = 0.5 * noiseP(x, per, s);
    x *= 2.0; per *= 2.0;
    v += 0.25 * noiseP(x, per, s);
    return v * 1.3333333;
}

float fbmP3(vec2 p, float per, float s) {
    float v = 0.0, a = 0.5;
    vec2 x = p * per;
    for (int i = 0; i < 3; i++) {
        v += a * noiseP(x, per, s);
        x *= 2.0; per *= 2.0; a *= 0.5;
    }
    return v * 1.1428571;
}

// Distances to the nearest and second nearest cell point of an n x n tileable voronoi.
vec2 vorP(vec2 p, float n, float s) {
    vec2 g = p * n, gi = floor(g), gf = fract(g);
    float d1 = 8.0, d2 = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 o = vec2(float(i), float(j));
            vec2 id = mod(gi + o, n);
            vec2 r = o + vec2(hash(vec3(id, s)), hash(vec3(id, s + 7.0))) - gf;
            float d = dot(r, r);
            if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) { d2 = d; }
        }
    }
    return vec2(sqrt(d1), sqrt(d2));
}



float flakeEase(float x) { x = clamp(x, 0.0, 1.0); return 1.0 - (1.0 - x) * (1.0 - x) * (1.0 - x); }

// Width of a crystal blade along it (0 root .. 1 tip): rising from the root, tapering, a narrow neck, a spear head, the point.
float flakeProfile(float u) {
    if (u < 0.0 || u > 1.0) return -1.0;
    if (u < 0.1) return u / 0.1;
    if (u < 0.78) return mix(1.0, 0.55, (u - 0.1) / 0.68);
    if (u < 0.83) return mix(0.55, 0.32, (u - 0.78) / 0.05);
    if (u < 0.9) return mix(0.32, 1.0, (u - 0.83) / 0.07);
    return mix(1.0, 0.0, (u - 0.9) / 0.1);
}

// Keeps the blade from o along dir (len long, widest hw) where P lies deeper inside it than in anything so far: the depth (to its edge),
// the height across it (1 on the spine, 0 at the edge) and the normal of the facet P is on.
// A dendrite: rising from its root, then thinning steadily to a fine point (no spear head - that read as a drawn arrow).
float flakeTaper(float u) {
    if (u < 0.0 || u > 1.0) return -1.0;
    return u < 0.08 ? u / 0.08 : safePow(1.0 - (u - 0.08) / 0.92, 0.6);
}

void flakeBlade(vec2 P, vec2 o, vec2 dir, float len, float hw, inout float best, inout float hgt, inout vec2 nrm) {
    if (len < 0.004) return;
    vec2 d = P - o;
    float x = dot(d, dir), y = dot(d, vec2(-dir.y, dir.x));
    float w = hw > 0.0 ? hw * flakeProfile(x / len) : -hw * flakeTaper(x / len);
    float depth = w - abs(y);
    if (depth > best) {
        best = depth;
        hgt = clamp(1.0 - abs(y) / max(w, 1e-4), 0.0, 1.0);
        nrm = (y >= 0.0 ? 1.0 : -1.0) * vec2(-dir.y, dir.x);
    }
}

// Design E of the snowflake (owner, 2026-12-04; build/flake-designs, refs docs/refs/ice-domain/snowflake-carved-ice-ref.png and
// radiate-freeze-ref-*): carved into a frozen lake. Units: 1 = the flake's arm.
float eHash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float eNoise(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(eHash(i), eHash(i + vec2(1, 0)), f.x), mix(eHash(i + vec2(0, 1)), eHash(i + vec2(1, 1)), f.x), f.y); }
float eFbm(vec2 p) { float v = 0.0, k = 0.5; for (int i = 0; i < 5; i++) { v += k * eNoise(p); p = p * 2.03 + 17.1; k *= 0.5; } return v; }
vec2 eRot(vec2 p, float a) { float c = cos(a), s = sin(a); return vec2(c * p.x + s * p.y, -s * p.x + c * p.y); }
float eLine(vec2 p, vec2 a, vec2 b) { vec2 pa = p - a, ba = b - a; float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0); return length(pa - ba * h); }
// A flat blade from o at angle ang: half-width rising from wRoot to wMax at peak (0..1), then to a point. How far inside (negative outside).
float eBlade(vec2 p, vec2 o, float ang, float len, float wRoot, float wMax, float peak) {
    vec2 q = eRot(p - o, ang);
    float t = clamp(q.x / len, 0.0, 1.0);
    float w = t < peak ? mix(wRoot, wMax, t / peak) : wMax * (1.0 - (t - peak) / (1.0 - peak));
    return min(w - abs(q.y), min(q.x, len - q.x));
}
// The flake folded onto one arm (x along it, 0..30 degrees): six broad plates with a window cut through each, six spears with barbs
// swept back like arrows, fine needles between.
float eFlake(vec2 w) {
    vec2 o = 0.1 * vec2(0.8660254, 0.5);
    float d = eBlade(w, o, 0.5235988, 0.62, 0.06, 0.17, 0.45);
    d = min(d, -eBlade(w, o + 0.2 * vec2(0.8660254, 0.5), 0.5235988, 0.3, 0.02, 0.07, 0.5));
    d = max(d, eBlade(w, vec2(0.04, 0.0), 0.0, 0.95, 0.016, 0.022, 0.15));
    d = max(d, eBlade(w, vec2(0.62, 0.0), 2.55, 0.12, 0.012, 0.016, 0.2));
    d = max(d, eBlade(w, vec2(0.82, 0.0), 2.55, 0.09, 0.012, 0.016, 0.2));
    d = max(d, eBlade(w, vec2(0.1, 0.02), 0.26, 0.72, 0.006, 0.008, 0.2));
    return d;
}
// The frozen lake: steel blue-grey ice, frost in drifts, fine flecks (shared with the ice floor).
// fw: how far p moves across one pixel; the fine flecks (finer than a pixel far off, only noise there) are left out where they can't show.
vec3 eLake(vec2 p, float fw) {
    float n = eFbm(p * 2.2), m = eFbm(p * 9.0 + 4.0);
    vec3 c = mix(vec3(0.2, 0.24, 0.31), vec3(0.4, 0.47, 0.56), smoothstep(0.25, 0.8, n));
    c = mix(c, vec3(0.6, 0.67, 0.75), smoothstep(0.62, 0.85, m) * 0.5);
    float fleck = 1.0 - smoothstep(0.3, 0.6, fw * 38.0);
    if (fleck > 0.01) c += vec3(0.5, 0.56, 0.62) * smoothstep(0.66, 0.8, eFbm(p * 38.0 + 3.0)) * smoothstep(0.45, 0.8, eFbm(p * 5.0 + 9.0)) * 0.45 * fleck;
    return c;
}

#endif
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

    if (effect == 0) {
        // ORB (owner references 28-34): one designed sphere per quad. A thin crisp rim ring, a deep interior with fine streaks spiralling
        // into a white-hot core, thin bright filaments, and fine shards torn off round the outside. Sphere radius = 1/1.55 of the quad half.
        // seed mod 4: 0 blue energy (bright body, folds, lens flare), 1 red (dark, spiral flakes, rim flames), 2 purple (dark, wound strands,
        // purple and ink shards). floor(seed / 4) = level: 1 ready / charged (busier), 2 bursting (core floods the sphere).
        float variant = mod(seed, 4.0), level = floor(seed / 4.0);
        // Level + 4: a solo Blue or Red (owner, 2026-11-19): its streaks rush into the core, fast and strong.
        // Level + 8: the 3D act's twin orbs (owner, 2026-11-20: calm, not swirling): smooth glassy energy.
        // Level + 12 (+0..3 nearer the burst): the small Purple, unstable (owner, 2026-11-20).
        bool unstable = level >= 12.0;
        if (unstable) level -= 12.0;
        bool calm = level >= 8.0;
        if (calm) level -= 8.0;
        bool rush = level >= 4.0;
        if (rush) level -= 4.0;
        bool isBlue = variant == 0.0, isRed = variant == 1.0, isPurple = variant == 2.0, isPlanet = variant == 3.0;
        float R = 1.0 / 1.55;
        float d = length(q) / R;
        if (d > 1.56 && (!isBlue || abs(q.y) > 0.12)) discard;
        float ang = atan(q.y, q.x);
        vec2 dir = vec2(cos(ang), sin(ang));
        if (unstable) {
            // About to burst: the outline boils and bulges, blue and red tear at each other inside the violet with dark gaps between, the
            // heart flickers erratically, flares lick off the rim. All of it worse as it nears bursting (k).
            float k = clamp(level / 3.0, 0.0, 1.0);
            float flick = hash(vec3(floor(t * 14.0), seed, 1.0));
            // A true sphere (owner, 2026-11-20: no bulges); the instability is in its heart and its pulsing size (drawn in BlueRedDraw).
            float uu = d;
            float dz = clamp(d, 0.0, 0.999);
            vec3 n3 = vec3(q / R, sqrt(1.0 - dz * dz));
            vec3 w = vec3(fbm3(n3 * 2.0 + t * 1.3), fbm3(n3 * 2.0 - t * 1.1 + 4.0), 0.0);
            float f1 = fbm(n3 * 2.5 + w * 2.0 + vec3(0.0, 0.0, t * 2.0));
            float f2 = fbm(n3 * 3.5 - w * 1.5 - vec3(0.0, 0.0, t * 2.6) + 9.0);
            vec3 body = mix(tint * 0.5, vec3(0.2, 0.45, 1.0), smoothstep(0.55, 0.8, f1));
            body = mix(body, vec3(1.0, 0.15, 0.3), smoothstep(0.6, 0.85, f2) * 0.8);
            body *= 0.55 + 0.65 * smoothstep(0.25, 0.65, f1 * f2 * 2.0);
            body += vec3(1.0, 0.92, 1.0) * exp(-d * d * (5.0 - 2.0 * k)) * (0.7 + 0.9 * flick);
            float rimU = exp(-sq((uu - 1.0) / 0.06));
            body += mix(tint, vec3(1.0), 0.5) * rimU * (0.8 + 0.6 * flick);
            float od = max(uu - 1.0, 0.0);
            float inside = smoothstep(1.02, 0.96, uu);
            col = mix(mix(tint, vec3(1.0), 0.3), body, inside);
            a = max(inside, clamp(exp(-od * 8.0) * 0.45, 0.0, 1.0) * smoothstep(1.6, 1.2, d));
        } else if (calm) {
            // A clear sphere of energy: deep at the rim, brightening smoothly to a hot heart (white for Blue, red for Red), a few soft veins
            // of light drifting slowly over it, a crisp thin fresnel rim, a soft halo outside. No spiral.
            float dz = clamp(d, 0.0, 0.999), z = sqrt(1.0 - dz * dz);
            vec3 n3 = vec3(q / R, z);
            n3.xz = n3.xz * rot(t * 0.22);
            n3.yz = n3.yz * rot(t * 0.13);
            float veins = safePow(ridge(fbm(n3 * 1.8 + vec3(0.0, 0.0, t * 0.25))), 7.0);
            float haze = fbm3(n3 * 1.1 - vec3(t * 0.1));
            // Blue exactly as Red, in blue (owner, 2026-11-20): its heart a bright blue, not white.
            // Blue deeper and thicker (owner, 2026-11-20: it read pale, its veins showed and its heart outshone Red's).
            vec3 heart = isRed ? vec3(1.0, 0.28, 0.3) : vec3(0.25, 0.5, 1.0);
            vec3 deep = isRed ? tint * 0.3 : vec3(0.02, 0.08, 0.45);
            vec3 full = isRed ? tint * 0.95 : vec3(0.08, 0.32, 1.0);
            vec3 body = mix(deep, full, smoothstep(0.0, 1.0, z)) * (0.85 + 0.3 * haze);
            body += mix(tint, heart, 0.5) * veins * (isRed ? 0.7 : 0.3);
            body += heart * exp(-d * d * 4.5) * (0.9 + 0.3 * level) * (isRed ? 1.0 : 0.75);
            float fres = safePow(1.0 - z, 2.4);
            body += (isRed ? mix(tint, vec3(1.0), 0.25) : vec3(0.15, 0.45, 1.0)) * fres * 1.1;
            float od = max(d - 1.0, 0.0);
            float inside = smoothstep(1.015, 0.985, d);
            col = mix(mix(tint, heart, 0.3), body, inside);
            a = mix(clamp(exp(-od * 7.0) * 0.55, 0.0, 1.0) * smoothstep(1.5, 1.1, d), 1.0, inside);
        } else if (rush) {
            // A solo Blue or Red (owner, 2026-11-19): energy pouring into its centre. Spiral streams in log-radius move inward, so they speed
            // up as they near the core; a second finer layer runs faster; outside the rim the same streams are wisps being drawn in.
            float lr = log(max(d, 0.02)), sp = (1.0 + 0.4 * level) * (isRed ? 1.25 : 1.0);
            float a1 = ang + (isRed ? 1.7 : 1.2) * lr + t * 0.9 * sp;
            float s1 = fbm(vec3(cos(a1) * 3.0, sin(a1) * 3.0, lr * 2.4 + t * 3.0 * sp));
            float a2 = ang + (isRed ? 2.4 : 1.8) * lr + t * 1.3 * sp;
            float s2 = fbm3(vec3(cos(a2) * 6.0 + 4.0, sin(a2) * 6.0, lr * 4.0 + t * 5.0 * sp));
            float streams = safePow(ridge(s1), 5.0) * 0.9 + safePow(ridge(s2), 9.0) * 0.7;
            // Violet for the small Purple (owner, 2026-11-20), white at its heart.
            vec3 bright = isRed ? vec3(1.0, 0.3, 0.34) : isPurple ? vec3(0.86, 0.6, 1.0) : vec3(0.55, 0.95, 1.0);
            vec3 coreC = isRed ? vec3(1.0, 0.16, 0.2) : isPurple ? vec3(1.0, 0.96, 1.0) : vec3(0.88, 0.97, 1.0);
            float inner = 1.0 - min(d, 1.0), od = max(d - 1.0, 0.0);
            float core = exp(-d * d * (isRed ? 6.0 : 7.0)), rim = exp(-sq((d - 1.0) / 0.07));
            vec3 cIn = tint * (0.12 + 0.5 * inner) + mix(tint, bright, 0.6) * streams * (0.5 + inner) + coreC * core * (1.2 + 0.5 * level)
                     + mix(tint, bright, 0.5) * rim * 0.6;
            float aOut = clamp(streams * exp(-od * 4.5) * 1.1 + exp(-od * 6.0) * 0.45 + rim * 0.6, 0.0, 1.0) * smoothstep(1.5, 1.15, d);
            float inside = smoothstep(1.02, 0.97, d);
            col = mix(mix(tint, bright, 0.4), cIn, inside);
            a = mix(aOut, 1.0, inside);
        } else {
        // Blue's rim is never a clean circle: a slow lumpy swell plus fast crackle.
        // (Owner, 2026-11-18: soft and glossy, so only the slow swell and a little crackle: thicker and thinner in places, never noisy.)
        float wob = isBlue ? (fbm2(vec3(dir * 1.3, t * 0.35)) - 0.5) * 0.22 + (noise(vec3(dir * 4.0, t * 1.1)) - 0.5) * 0.04
                           : isPlanet ? 0.0 : (fbm2(vec3(dir * 2.5, t * 0.8)) - 0.5) * 0.03;
        float dd = d - wob;
        vec3 hot = mix(tint, vec3(1.0), 0.6);
        float rimLine = exp(-sq((dd - 1.0) / (isBlue ? 0.035 : 0.022)));
        if (dd < 1.0) {
            float dz = clamp(d, 0.0, 0.999);
            float z = sqrt(1.0 - dz * dz);
            vec3 n3 = vec3(q / R, z);
            n3.xz = n3.xz * rot(t * 0.3);
            n3.yz = n3.yz * rot(t * 0.17);
            float fres = safePow(1.0 - z, 3.0);
            if (isPlanet) {
                // A sphere of churning matter (the owner's 2D frame): cloudy texture flowing across it, dark and bright patches, fine speckles,
                // a soft lit rim. level 0 drifts one way (Red), 1 the other (Blue).
                // Churning (owner, 2026-11-18): the clouds boil and turn in all directions, they do not slide sideways.
                vec3 m = n3 * 2.4;
                m.xz = m.xz * rot(t * (level > 0.5 ? -0.35 : 0.35));
                m.xy = m.xy * rot(t * 0.22);
                vec3 wv = vec3(fbm3(m * 1.3 + t * 0.4), fbm3(m * 1.3 - t * 0.33 + 5.0), fbm3(m * 1.3 + t * 0.27 + 9.0));
                float cloud = fbm(m + (wv - 0.5) * 2.2);
                float speck = step(0.93, noise(n3 * 38.0 + t)) * 0.6;
                // Ref 43 (owner, 2026-11-18): dark, black and colour, not white: deep black patches, colour in the folds, white only in a few sparks.
                float lit = smoothstep(0.42, 0.85, cloud);
                col = mix(tint * 0.03, tint * (0.55 + 0.7 * cloud), lit) + vec3(1.0) * safePow(cloud, 7.0) * 0.5 + hot * (speck * 0.5 + rimLine * 0.5) + tint * fres * 0.6;
                a = smoothstep(1.0, 0.975, dd);
            } else {
            // Fine streaks along log spirals, flowing in towards the core.
            float sp = ang - (isRed ? 2.6 : 1.8) * log(max(d, 0.03)) + t * (isRed ? 1.1 : 0.7);
            float flakes = fbm3(vec3(cos(sp) * 5.5, sin(sp) * 5.5, log(max(d, 0.03)) * 2.2 + t * 1.6));
            flakes = smoothstep(0.5, 0.8, flakes) * smoothstep(0.0, 0.25, d);
            // Thin bright filaments (ridged noise) drifting through the volume.
            float fil = safePow(ridge(fbm(n3 * 2.2 + vec3(0.0, 0.0, t * 0.6))), isBlue ? 10.0 : 16.0);
            float coreK = level >= 2.0 ? 1.4 : isPurple ? 6.0 : isBlue ? 9.0 : 5.0;
            float core = exp(-d * d * coreK);
            vec3 body;
            if (isBlue) {
                float folds = fbm3(n3 * 1.6 + t * 0.35);
                // Deep blue at the edge, cyan folds, white only in thin creases and the core (refs 33, 34).
                body = mix(tint * 0.28, tint * 0.85, folds * 0.7 + (1.0 - fres) * 0.25);
                body += mix(tint, vec3(0.55, 0.95, 1.0), 0.6) * safePow(ridge(fbm3(n3 * 1.3 - t * 0.25)), 7.0) * 0.8;
            } else {
                body = tint * (0.07 + 0.22 * fres) + tint * 0.12 * fbm3(n3 * 2.0 + t * 0.2);
            }
            vec3 c3 = body + tint * flakes * (isBlue ? 0.3 : 1.25) + hot * fil * (isBlue ? 0.7 : 0.65 + 0.4 * level);
            if (isPurple) {
                // Strands wound round the ball (ref 30), lit from within between the dark coils.
                vec3 m = n3;
                m.xy = m.xy * rot(0.5);
                float lat = asin(clamp(m.y, -1.0, 1.0)), lon = atan(m.z, m.x);
                float coil = sin(lat * 26.0 + lon * 1.5 + fbm3(m * 2.5 + t * 0.3) * 6.0 - t * 2.2);
                c3 += hot * safePow(max(coil, 0.0), 22.0) * (0.35 + 0.65 * z) * 1.3;
            }
            // Red keeps its core hot red with only a small white heart (owner, 2026-11-18: red dominant, not a white lamp).
            // Red: bright but all red, no white heart at all (owner, round 49).
            c3 += (isRed ? vec3(1.0, 0.12, 0.16) * 0.8 : vec3(1.0, 0.97, 1.0)) * core * (1.1 + 0.6 * level);
            if (isBlue) {
                // Glassy energy (owner, 2026-11-18): no drawn outline. The edge is a soft cyan fresnel band that thickens towards the rim, a wide
                // refraction glow just inside it, and soft highlights that follow the curve of the surface; the edge melts into the glow outside.
                vec3 n0 = vec3(q / R, z);
                vec3 cyan = mix(tint, vec3(0.55, 0.95, 1.0), 0.65);
                c3 += cyan * safePow(1.0 - z, 1.6) * 0.75;
                c3 += cyan * exp(-sq((dd - 0.86) / 0.12)) * 0.35;
                float spec = safePow(max(dot(n0, normalize(vec3(-0.45, 0.55, 0.7))), 0.0), 18.0);
                float spec2 = safePow(max(dot(n0, normalize(vec3(0.5, -0.4, 0.75))), 0.0), 40.0);
                c3 += vec3(0.85, 0.97, 1.0) * (spec * 0.55 + spec2 * 0.25);
                col = c3;
                // Fades only over the last few percent, handing over to the halo outside at the same strength, so no gap opens between them.
                a = mix(0.85, 1.0, smoothstep(1.0, 0.8, dd));
            } else {
                c3 += hot * rimLine * 1.5 + tint * fres * 0.35;
                col = c3;
                a = smoothstep(1.0, 0.975, dd);
            }
            }
        } else {
            float od = dd - 1.0;
            float corona = fbm2(vec3(dir * 2.2, od * 4.0 - t * 1.4));
            float glowF = exp(-od * (isBlue ? 7.0 : 11.0)) * (0.35 + 0.5 * corona);
            // Fine shards torn off the rim and spun away (ref 28): thin bands of noise along the angle.
            float shards = 0.0;
            if (!isPlanet && !isBlue) {
                float shardN = fbm2(vec3(dir.x * 3.0 + t * 0.15, dir.y * 3.0, od * 3.0 - t * 1.1));
                float spin = ang + od * 3.0 - t * 0.8;
                float thin = safePow(ridge(noise(vec3(cos(spin) * 7.0, sin(spin) * 7.0, od * 2.0 + t))), 18.0);
                shards = smoothstep(0.55, 0.66, shardN) * thin * smoothstep(0.5, 0.06, od) * (0.6 + 0.4 * level);
            }
            float ink = isPurple ? smoothstep(0.6, 0.7, fbm2(vec3(dir * 3.5 - t * 0.1, od * 3.0 + 7.0))) * smoothstep(0.42, 0.08, od) * 0.85 : 0.0;
            float flames = isRed ? smoothstep(0.58, 0.82, fbm2(vec3(dir * 4.0, od * 7.0 - t * 3.0))) * exp(-od * 9.0) : 0.0;
            if (isBlue) {
                float fire = fbm2(vec3(q.x * 4.0, q.y * 2.4 - t * 2.8, t * 0.35 + 3.0));
                fire = smoothstep(0.48, 0.78, fire) * exp(-od * 2.6) * (0.35 + smoothstep(-0.7, 1.0, q.y) * 1.1);
                flames = max(flames, fire);
            }
            // Blue: no thin shards and no bright ring outside; a soft cyan halo continues the inside edge outward.
            float ringK = isBlue ? 0.0 : 1.0;
            if (isBlue) { glowF = exp(-od * 4.0) * (0.75 + 0.25 * corona); }
            float v = rimLine * 1.4 * ringK + glowF + shards * 1.3 + flames * 1.2;
            col = mix(isBlue ? mix(tint, vec3(0.55, 0.95, 1.0), 0.45) : tint * 1.1, hot, clamp(rimLine * ringK + shards, 0.0, 1.0));
            col = mix(col, vec3(0.03, 0.0, 0.05), ink);
            a = clamp(max(v, ink), 0.0, 1.0);
        }
        if (isBlue) {
            // A horizontal lens flare through the core (ref 33).
            float fl = exp(-abs(q.y) * 70.0) * exp(-abs(q.x) * 2.0) * (0.55 + 0.35 * level);
            col += vec3(fl);
            a = max(a, clamp(fl, 0.0, 1.0));
        }
        }
    } else if (effect == 1) {
        // FLOW: an energy ribbon, x along (tail 0, head 1), y across; noise streams along it and eats its edges.
        float across = 1.0 - abs(q.y);
        if (across <= 0.01) discard;
        float n = fbm2(vec3(p.x * 5.0 - t * 2.2, q.y * 1.5, seed));
        float streak = fbm2(vec3(p.x * 14.0 - t * 4.0, q.y * 6.0, seed * 3.1));
        float shape = across * (0.25 + 0.75 * smoothstep(0.0, 0.25, p.x)) * smoothstep(1.0, 0.85, p.x);
        float v = shape * (0.6 + n * 0.8) + streak * 0.35 * across;
        col = ramp(tint, clamp(v * 1.1, 0.0, 1.0));
        a = smoothstep(0.16, 0.4, v) * clamp(v * 1.4, 0.0, 1.0);
    } else if (effect == 2) {
        // FLAME: base at y = 1, tip at y = 0; noise rises through it and bends its outline.
        float h = 1.0 - p.y;
        float width = (1.0 - h) * 0.75 + 0.05;
        if (abs(q.x) > width + 0.38) discard;
        float dist = fbm2(vec3(q.x * 3.0, h * 3.0 - t * 3.0, seed));
        float body = smoothstep(width, width * 0.35, abs(q.x + (dist - 0.5) * 0.7 * h));
        float v = body * (1.25 - h) * (0.65 + dist * 0.7);
        col = ramp(tint, clamp(v, 0.0, 1.0));
        a = smoothstep(0.08, 0.45, v);
    } else if (effect == 3) {
        // SMOKE: a billowing puff, self-shaded.
        float d = length(q);
        if (d > 1.15) discard;
        float n = fbm2(vec3(q * 2.0, t * 0.3 + seed));
        col = ramp(tint, 0.3 + n * 0.55);
        a = smoothstep(1.0, 0.2, d + (n - 0.5) * 0.7) * (0.5 + n * 0.5);
    } else if (effect == 4) {
        // SHOCK: a shockwave ring, noisy.
        float d = length(q);
        if (d > 1.02) discard;
        float n = fbm2(vec3(q * 3.0, t + seed));
        float ring = exp(-sq((d - 0.82) / 0.06)) + exp(-sq((d - 0.82) / 0.25)) * 0.35 * step(d, 0.82);
        float v = ring * (0.6 + n * 0.7);
        col = ramp(tint, clamp(v, 0.0, 1.0));
        a = clamp(v, 0.0, 1.0) * step(d, 1.0);
    } else if (effect == 5 || effect == 17) {
        // BOLT: a flickering electric strip, white-hot core; 17 (Purple's, owner 2026-11-20): violet through to its core, no white.
        float n = noise(vec3(p.x * 20.0 - t * 30.0, seed, 0.0));
        float core = exp(-sq(q.y / 0.12));
        float glow = exp(-sq(q.y / 0.55)) * 0.6;
        float flick = 0.65 + 0.35 * sin(t * 90.0 + seed);
        float v = (core * 1.4 + glow) * (0.7 + n * 0.5) * flick;
        col = effect == 5 ? ramp(tint, clamp(v, 0.0, 1.0)) + vec3(core * 0.6) : mix(tint * 0.35, tint * 1.6, clamp(v, 0.0, 1.0));
        a = clamp(v, 0.0, 1.0);
    } else if (effect == 6) {
        // SPARK: a twinkling four-point star.
        float d = length(q);
        float star = exp(-abs(q.x) * 25.0) * exp(-abs(q.y) * 2.5) + exp(-abs(q.y) * 25.0) * exp(-abs(q.x) * 2.5);
        float v = star + exp(-d * d * 12.0) * 0.8;
        col = ramp(tint, clamp(v, 0.0, 1.0));
        a = clamp(v * (0.6 + 0.4 * sin(t * 20.0 + seed * 7.0)), 0.0, 1.0);
    } else if (effect == 7) {
        // RAYS: a radial burst of streaks, flickering.
        float ang = atan(q.y, q.x);
        float d = length(q);
        float r = safePow(noise(vec3(ang * 12.0, t * 2.0, seed)), 3.0);
        float v = r * smoothstep(0.05, 0.25, d) * smoothstep(1.0, 0.5, d) * 1.5 + exp(-d * d * 20.0) * 0.8;
        col = ramp(tint, clamp(v, 0.0, 1.0));
        a = clamp(v, 0.0, 1.0);
    } else if (effect == 9) {
        // SPEEDLINES: anime speed lines streaming out from the centre of the view, a dark vignette closing in.
        float ang = atan(q.y, q.x);
        float d = length(q);
        float lines = safePow(noise(vec3(ang * 46.0, t * 9.0, seed)), 10.0) * smoothstep(0.25, 0.95, d);
        float vign = smoothstep(0.55, 1.35, d);
        col = mix(vec3(0.0), tint, lines);
        a = clamp(lines * 1.6 + vign * 0.75, 0.0, 1.0);
    } else if (effect == 12) {
        // BRUSH (Red): a stroke of ink or red paint torn by energy. x runs tail (0) to head (1), y across. The stroke wanders inside its quad
        // (warped centreline), its streaks are few and bent rather than ruled, its edges break sharply, and on some stretches it splits into
        // several thin strands. Light comes in local hot patches that drift along it, never as a highlight down the whole body. Ink is
        // uneven: thick in places, thin and see-through in others, with ember-red cracks.
        if (abs(q.y) > 0.98) discard;
        float warp = fbm2(vec3(p.x * 2.0 - t * 1.2, seed, 0.5));
        float qy = q.y + (warp - 0.5) * 0.6;
        float across = 1.0 - abs(qy);
        if (across <= 0.04) discard;
        float edgeN = noise(vec3(p.x * 9.0 - t * 1.5, qy > 0.0 ? seed : seed + 5.0, t * 0.7));
        float edge = 0.05 + 0.62 * edgeN * (1.0 - 0.45 * p.x);
        float body = smoothstep(edge, edge + 0.03, across);
        if (body < 0.004) discard;
        float striae = fbm2(vec3(p.x * 1.6 - t * 1.4, qy * 3.5 + warp * 2.0, seed * 1.7));
        float split = smoothstep(0.45, 0.65, noise(vec3(p.x * 3.0 - t * 0.8, seed + 2.0, 0.0)));
        float strands = smoothstep(0.25, 0.55, abs(sin((qy + warp) * 7.0 + seed)));
        // Ink tears, it does not split into bristles (strands on wide ink strokes read as a zigzag pattern).
        bool ink = dot(tint, vec3(0.3, 0.59, 0.11)) < 0.08;
        body *= mix(1.0, strands, split * (ink ? 0.2 : 1.0));
        // Dry brush: the streaks punch holes along the stroke (more towards the tail) instead of shading it, so it never reads as a lit tube.
        float bristle = smoothstep(0.42, 0.56, striae + 0.45 * smoothstep(0.0, 0.5, p.x));
        a = body * bristle * smoothstep(1.0, 0.93, p.x);
        if (a < 0.004) discard;
        float hotN = fbm2(vec3(p.x * 2.5 - t * 2.0, qy * 1.5, seed + 9.0));
        float hot = smoothstep(ink ? 0.68 : 0.58, ink ? 0.82 : 0.78, hotN) * across;
        // Ink is uneven: dense in places, thin and see-through in others.
        // Thin ink stays dark ink, not grey glass: it only thins to about half.
        if (ink) a *= clamp(0.55 + 0.7 * fbm2(vec3(p.x * 3.0 - t * 0.5, qy * 2.0, seed + 4.0)), 0.0, 1.0);
        vec3 bright = ink ? vec3(0.62, 0.02, 0.05) : mix(tint, vec3(1.0, 0.92, 0.9), 0.65);
        col = tint * (0.85 + 0.3 * striae);
        col = mix(col, bright, hot);
    } else if (effect == 15) {
        // GALAXY (Purple's tear, owner 2026-11-19): deep space inside the slit, a drifting violet-pink-blue nebula, fine stars, and a bright rim.
        float across = abs(q.y);
        float neb = fbm3(vec3(p.x * 4.0 + t * 0.04, q.y * 1.6, seed));
        float swirl = fbm3(vec3(p.x * 9.0 - neb * 2.0 - t * 0.06, q.y * 3.0, seed + 4.0));
        vec3 space = vec3(0.015, 0.0, 0.04);
        vec3 nebula = mix(vec3(0.35, 0.05, 0.75), vec3(0.95, 0.30, 0.85), smoothstep(0.4, 0.8, swirl));
        nebula = mix(nebula, vec3(0.20, 0.35, 1.0), smoothstep(0.55, 0.9, neb) * 0.5);
        float cloud = smoothstep(0.42, 0.85, neb * 0.6 + swirl * 0.4) * (1.0 - across * 0.6);
        float star = step(0.9965, hash(vec3(floor(gl_FragCoord.xy * 0.5), seed))) * (1.0 - across);
        float rim = smoothstep(0.62, 0.95, across);
        col = space + nebula * cloud * 0.9 + vec3(star) + vec3(0.85, 0.65, 1.0) * rim * 1.2;
        a = smoothstep(1.0, 0.92, across);
    } else if (effect == 16) {
        // SOLID: plain colour, fully opaque (cinematic bars).
        col = tint;
        a = 1.0;
    } else if (effect == 14) {
        // CHALK (Red's charge, owner refs 2026-11-19): a dry, grainy streak like chalk dragged fast. Many fine hairlines run along it, speckled
        // with grain; it breaks up towards its ragged edges and its tail; a pale hot line runs down its middle.
        float wob = noise(vec3(p.x * 3.0 - t * 0.5, seed, 1.0)) - 0.5;
        float across = abs(q.y + wob * 0.35);
        float hair = noise(vec3(p.x * 1.2 - t * 0.4, q.y * 26.0, seed));
        float fine = noise(vec3(p.x * 6.0 - t * 0.9, q.y * 70.0, seed + 3.0));
        // Smooth grain, never a grid (a hashed grid showed as squares up close).
        float grain = noise(vec3(p.x * 260.0, q.y * 48.0, seed));
        float edge = 0.55 + 0.35 * noise(vec3(p.x * 7.0, seed + 5.0, t * 0.6));
        float body = smoothstep(edge, edge - 0.25, across);
        a = body * smoothstep(0.32, 0.62, hair * 0.65 + fine * 0.35) * (0.45 + 0.55 * grain)
          * smoothstep(0.0, 0.12, p.x) * smoothstep(1.0, 0.85, p.x) * (0.55 + 0.45 * p.x);
        // Dark (ink) chalk keeps its colour; only a coloured stroke gets the hot line.
        float lit = dot(tint, vec3(0.3, 0.59, 0.11)) < 0.08 ? 0.0 : 0.35;
        col = mix(tint, tint * 1.6 + vec3(0.15, 0.0, 0.0), smoothstep(0.22, 0.0, across) * lit);
    } else if (effect == 13) {
        // PLASMA (Blue): liquid energy. A softer cousin of BRUSH: the body is eaten from the edges and from inside by slowly churning noise
        // (more towards the tail, which dissolves), its colour pools deep in thin parts and saturated in thick ones, and it glows in soft hot
        // spots that slide along it towards the head (inward).
        if (abs(q.y) > 0.98) discard;
        float warp = fbm2(vec3(p.x * 2.0 - t * 1.6, q.y * 1.5, seed));
        float across = 1.0 - abs(q.y + (warp - 0.5) * 0.35);
        if (across <= 0.04) discard;
        float n = fbm2(vec3(p.x * 3.0 - t * 2.4 + warp * 0.8, q.y * 2.5 + warp, seed * 1.3));
        float edgeN = fbm2(vec3(p.x * 4.0 - t * 1.8, q.y * 0.5 + seed, t * 0.7));
        float erosion = 0.15 + 0.5 * (1.0 - smoothstep(0.0, 0.5, p.x));
        float m = across * (0.75 + 0.5 * edgeN) - erosion * (1.0 - n);
        a = smoothstep(0.08, 0.45, m) * smoothstep(1.0, 0.9, p.x);
        if (a < 0.004) discard;
        float hot = smoothstep(0.62, 0.85, n) * (0.4 + 0.6 * p.x);
        col = mix(tint * 0.4, tint, smoothstep(0.1, 0.6, m)) + mix(tint, vec3(1.0), 0.6) * hot * 0.8;
    } else if (effect == 11) {
        // RING: a FLOW-shaped ribbon that keeps its colour (the owner's ref 40 red and blue rings): saturated body, soft frayed edges, only a thin
        // white thread down the middle.
        float across = 1.0 - abs(q.y);
        if (across <= 0.01) discard;
        float n = fbm2(vec3(p.x * 4.0 - t * 1.6, q.y * 1.2, seed));
        float shape = across * smoothstep(0.0, 0.2, p.x) * smoothstep(1.0, 0.9, p.x);
        float v = shape * (0.7 + n * 0.6);
        col = tint * (0.75 + 0.5 * n) + vec3(1.0) * smoothstep(0.82, 0.97, across) * 0.45 * shape;
        a = smoothstep(0.08, 0.35, v);
    } else if (effect == 10) {
        // DEBRIS: a jagged shard, dark with a lit rim on one side.
        float d = length(q);
        float ang = atan(q.y, q.x);
        float edge = 0.55 + 0.35 * noise(vec3(ang * 1.6, seed, 0.0)) + 0.1 * noise(vec3(ang * 5.0, seed + 3.0, 0.0));
        float inside = smoothstep(edge, edge - 0.06, d);
        float lit = smoothstep(edge - 0.2, edge, d) * smoothstep(-0.2, 0.8, q.x - q.y);
        col = mix(tint * 0.12, mix(tint, vec3(1.0), 0.4), lit * 0.8);
        a = inside;
#ifndef GODWAND_GOJO_ONLY
    } else if (effect == 18 || effect == 19) {
        if (ColorModulator.r < 0.001 && ColorModulator.g < 0.001 && ColorModulator.b < 0.001 && ColorModulator.a > 0.5) {
            fragColor = vec4(1.0);
            return;
        }
        // ICE (Ice Domain). seed even: the body, alpha blended; seed odd: its light, added. floor(seed / 2) picks the pattern, so a body and
        // its light line up. Tint = the colour at this point (the lily gradient); the shader adds the glass, the veins, the fractures, the glints.
        bool lit = mod(seed, 2.0) > 0.5;
        float s = floor(seed / 2.0);
        float tt = VfxTime + s * 1.37;
        // Glitter frozen in the ice: a few cells of a fine grid hold a star that twinkles on its own clock.
        vec2 gs = effect == 18 ? vec2(70.0, 20.0) : vec2(18.0, 30.0);
        vec2 gc = floor(p * gs), gf = fract(p * gs) - 0.5;
        float gh = hash(vec3(gc, s));
        float glint = step(effect == 18 ? 0.8 : 0.93, gh) * exp(-dot(gf, gf) * 28.0) * (0.5 + 0.5 * sin(tt * (2.0 + 4.0 * gh) + gh * 40.0));
        if (effect == 18) {
            // PETAL: x base (0) to tip (1), y across. Clear glass in the middle, denser and paler toward its frosted, slightly broken edges,
            // light welling up from the base and flowing slowly out along it, a midrib and side veins sweeping toward the tip.
            float e = abs(q.y);
            float edgeN = fbmP2(vec2(p.x * 0.45, q.y * 0.1), 20.0, s + 3.0);
            float keep = 1.0 - smoothstep(0.86, 1.0, e + (edgeN - 0.5) * 0.18);
            if (keep <= 0.001) discard;
            float wob = (eNoise(vec2(p.x * 6.0, s)) - 0.5) * 0.06;
            float mid = exp(-sq((q.y + wob) / 0.045)) * smoothstep(0.98, 0.6, p.x);
            float sv = abs(fract(p.x * 7.0 - e * 1.6) - 0.5);
            float veins = exp(-sq(sv / 0.05)) * smoothstep(0.05, 0.4, e) * smoothstep(1.0, 0.7, e) * smoothstep(1.0, 0.75, p.x) * 0.55;
            float rim = exp(-sq((e - 0.9) / 0.06)) * keep;
            float base = exp(-p.x * 4.0);
            // Cut crystal, not glass: 2x2 jittered Voronoi mosaic of flat facets.
            vec2 fg = vec2(p.x * 9.0, q.y * 3.2) + vec2(s * 1.3, s * 0.7);
            vec2 fg2 = fg - 0.5;
            vec2 fi = floor(fg2), ff = fract(fg2) + 0.5;
            float f1 = 8.0, f2 = 8.0;
            vec2 cellId = fi;
            for (int j = 0; j <= 1; j++) {
                for (int i = 0; i <= 1; i++) {
                    vec2 o = vec2(float(i), float(j));
                    vec2 r = o + (0.15 + 0.70 * vec2(hash(vec3(fi + o, s)), hash(vec3(fi + o, s + 5.0)))) - ff;
                    float d = dot(r, r);
                    if (d < f1) { f2 = f1; f1 = d; cellId = fi + o; } else if (d < f2) { f2 = d; }
                }
            }
            float facet = hash(vec3(cellId, s + 11.0));
            float seam = exp(-sq((sqrt(f2) - sqrt(f1)) / 0.04));
            // A facet turned toward the light flares, slowly, as the light moves over it.
            float flare = smoothstep(0.82, 1.0, 0.5 + 0.5 * sin(tt * 0.9 + facet * 40.0));
            vec3 prism = mix(vec3(0.75, 0.9, 1.25), vec3(1.2, 0.85, 1.25), facet);
            if (!lit) {
                // Light, clear ice: no dark rim (owner, 2026-12-03: the edges read too heavy); the edge goes frosted white instead. Facets stay subtle and the whole petal holds a soft inner light: crystal, not stained glass.
                float dens = 0.24 + 0.16 * smoothstep(0.3, 1.0, e) + 0.08 * p.x + 0.04 * facet;
                col = tint * (1.0 + 0.18 * facet) * mix(vec3(1.0), prism, 0.5);
                col = mix(col, vec3(1.0), 0.3 * base + 0.45 * smoothstep(0.6, 1.0, e));
                a = clamp(dens, 0.0, 1.0) * keep;
            } else {
                float v = mid * 0.7 * smoothstep(0.0, 0.18, p.x) + veins * 0.45 + rim * 0.45 + seam * 0.38 + flare * 0.15 * facet + glint * 1.8 + base * 0.25 + 0.28 * (1.0 - 0.4 * p.x);
                col = mix(tint * prism, vec3(1.0), clamp(mid + glint + flare * 0.15 + seam * 0.42 + base * 0.5, 0.0, 1.0));
                a = clamp(v, 0.0, 1.0) * keep;
            }
        } else {
            // CRYSTAL face: sculpted sapphire-turquoise facets with refractive per-cell depth and restrained quad seams.
            vec2 g = vec2(p.x * 3.2, p.y * 8.5) + vec2(s * 0.7, s * 0.3);
            vec2 g2 = g - 0.5;
            vec2 gi = floor(g2), gfr = fract(g2) + 0.5;
            float d1 = 8.0, d2 = 8.0;
            vec2 cellId = gi;
            for (int j = 0; j <= 1; j++) {
                for (int i = 0; i <= 1; i++) {
                    vec2 o = vec2(float(i), float(j));
                    vec2 jit = 0.15 + 0.70 * vec2(hash(vec3(gi + o, s)), hash(vec3(gi + o, s + 7.0)));
                    vec2 r = o + jit - gfr;
                    float d = dot(r, r);
                    if (d < d1) { d2 = d1; d1 = d; cellId = gi + o; } else if (d < d2) { d2 = d; }
                }
            }
            float facet = hash(vec3(cellId, s + 13.0));
            vec3 prism = mix(vec3(0.68, 0.94, 1.24), vec3(1.08, 0.88, 1.26), facet);
            float facetFlare = smoothstep(0.76, 0.98, 0.5 + 0.5 * sin(tt * 0.75 + facet * 38.0)) * facet;
            float crack = exp(-sq((sqrt(d2) - sqrt(d1)) / 0.032));
            float cloud = 0.67 * eNoise(vec2(p.x * 2.5, p.y * 4.0 - tt * 0.08) + vec2(s * 3.1, s * 1.7))
                        + 0.33 * eNoise(vec2(p.x * 5.1, p.y * 8.2 - tt * 0.16) + vec2(s * 7.3, s * 4.9));
            float edge = exp(-sq(min(p.x, 1.0 - p.x) / 0.022));
            float sweep = exp(-sq((p.x + p.y * 0.6 - fract(tt * 0.12 + s * 0.13) * 2.2 + 0.4) / 0.08));
            if (!lit) {
                col = mix(tint * 0.50, mix(tint * prism, vec3(0.95, 0.99, 1.0), 0.30 * facet), clamp(0.24 + 0.44 * facet + 0.28 * p.y + 0.22 * cloud, 0.0, 1.0));
                a = clamp(0.68 + 0.20 * cloud + 0.08 * facet, 0.0, 1.0);
            } else {
                float v = crack * 0.50 * (0.45 + cloud) + edge * 0.22 + sweep * 0.45 + facetFlare * 0.45 + glint * 1.4;
                col = mix(tint * prism, vec3(1.0), clamp(edge * 0.5 + glint + sweep * 0.7 + facetFlare * 0.6, 0.0, 1.0));
                a = clamp(v, 0.0, 1.0);
            }
        }
    } else if (effect == 21) {
        // ICE FLOOR (Ice Domain). p = the position in a 64-block tile of the world; EVERY layer tiles, so the ice runs on unbroken.
        float fw = length(fwidth(p));
        if (seed >= 1.5) {
            float dpt = fbmP2(p, 6.0, 1.0);
            vec2 g = p * 9.0, g2 = g - 0.5, gi = floor(g2), gf = fract(g2) + 0.5;
            float d1 = 8.0, d2 = 8.0;
            for (int j = 0; j <= 1; j++) {
                for (int i = 0; i <= 1; i++) {
                    vec2 o = vec2(float(i), float(j));
                    vec2 id = mod(gi + o, 9.0);
                    vec2 r = o + (0.15 + 0.70 * vec2(hash(vec3(id, 2.0)), hash(vec3(id, 9.0)))) - gf;
                    float d = dot(r, r);
                    if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) { d2 = d; }
                }
            }
            float diff = sqrt(d2) - sqrt(d1);
            float crack = exp(-sq(diff / 0.022)) * smoothstep(0.25, 0.55, dpt);
            float deep = exp(-sq(diff / 0.075));
            col = mix(vec3(0.17, 0.22, 0.31), vec3(0.33, 0.42, 0.54), smoothstep(0.25, 0.8, dpt));
            col = mix(col, tint * 0.75, 0.3) * (0.88 + 0.24 * dpt);
            col = mix(col, tint * 0.8 + vec3(0.03, 0.06, 0.1), deep * 0.25);
            col = mix(col, vec3(0.68, 0.76, 0.86), clamp(crack * 0.5, 0.0, 1.0));
            a = clamp(0.9 + 0.1 * crack, 0.0, 1.0);
        } else {
            vec2 warp = vec2(fbmP2(p, 6.0, 11.0), fbmP2(p, 6.0, 12.0)) - 0.5;
            vec2 pw = fract(p + warp * 0.035);
            float dpt = fbmP3(p, 6.0, 1.0);
            float drift = fbmP2(p, 14.0, 4.0);
            vec2 c1 = vorP(pw, 9.0, 2.0);
            float wob = noiseP(p * 160.0, 160.0, 5.0);
            float crack = exp(-sq((c1.y - c1.x) / (0.012 + 0.02 * wob))) * smoothstep(0.25, 0.55, dpt);
            float deep = exp(-sq((c1.y - c1.x) / 0.075));
            float fine = (drift > 0.55 && fw * 40.0 < 0.6)
                    ? exp(-sq(abs(noiseP(pw * 40.0, 40.0, 7.0) - 0.5) / 0.045)) * smoothstep(0.55, 0.8, drift) : 0.0;
            float bubble = 0.0, glint = 0.0;
            if (fw * 384.0 < 1.5) {
                vec2 bg = p * 384.0, bc = floor(bg), bf = fract(bg) - 0.5;
                float bh = hashP(bc, 384.0, 9.0);
                bubble = step(0.95, bh) * smoothstep(0.22, 0.08, length(bf));
                glint = step(0.992, bh) * exp(-dot(bf, bf) * 30.0) * (0.5 + 0.5 * sin(VfxTime * (2.0 + 5.0 * bh) + bh * 50.0));
            }
            float sheen = safePow(0.5 + 0.5 * sin(6.2831853 * 3.0 * (p.x + p.y) - VfxTime * 0.35), 12.0);
            col = mix(vec3(0.17, 0.22, 0.31), vec3(0.33, 0.42, 0.54), smoothstep(0.25, 0.8, dpt));
            col = mix(col, tint * 0.75, 0.3) * (0.88 + 0.24 * dpt);
            col = mix(col, tint * 0.8 + vec3(0.03, 0.06, 0.1), deep * 0.25);
            float milk = clamp(crack * 0.5 + fine * 0.12 + smoothstep(0.7, 0.92, drift) * 0.12, 0.0, 1.0);
            col = mix(col, vec3(0.68, 0.76, 0.86), milk);
            col += vec3(0.6, 0.8, 1.0) * bubble * 0.2 + vec3(1.0) * glint * 1.2 + tint * sheen * 0.1;
            a = clamp(0.9 + 0.1 * crack, 0.0, 1.0);
        }
    } else if (effect == 22) {
        // SNOWFLAKE (Ice Domain), design E (owner, 2026-12-04): carved into a frozen lake, and the freeze running out from the heart without
        // a break - one front, fast then easing, running on ahead along the arms, its edge ragged with frost, the cold breath it throws
        // streaked outward behind it; where it has passed the ground is lake ice with the flake cut in it, cracks running on out. Tint r =
        // ticks since the flake began (/ 64), g = its glow; an odd seed is the light pass. Units: 1 = the flake's arm; the sheet spans 2.
        bool lit = mod(seed, 2.0) > 0.5;
        bool lite = seed >= 1.5;
        float T = vertexColor.r * 64.0, glowK = vertexColor.g;
        vec2 v = q * 2.0;
        float r = length(v), ang = atan(v.y, v.x);
        if (r > 2.0) discard;
        float fa = mod(ang + 0.5235988, 1.0471976) - 0.5235988;
        vec2 w = r * vec2(cos(abs(fa)), sin(abs(fa)));
        float g = clamp(T / 40.0, 0.0, 1.0), R = 1.75 * (1.0 - safePow(1.0 - g, 1.7));
        float lead = 0.2 * safePow(0.5 + 0.5 * cos(ang * 6.0), 6.0) + 0.08 * safePow(0.5 + 0.5 * cos(ang * 6.0 + 3.14159265), 8.0);
        float rag = lite ? 0.06 * (eNoise(vec2(ang * 3.0, r * 4.0)) - 0.5)
                         : 0.06 * (eFbm(vec2(ang * 3.0, r * 4.0)) - 0.5) + 0.025 * (eNoise(vec2(ang * 40.0, r * 30.0)) - 0.5);
        float ahead = r - R * (0.8 + lead) + rag;                      // > 0: the front has not got there yet
        float shown = smoothstep(0.04, -0.06, ahead);
        float edgeFade = smoothstep(2.0, 1.6, r);
        float d = eFlake(w);
        float aa = fwidth(d) + 0.001;
        float inside = smoothstep(-aa, aa, d) * shown;
        float lakeFw = length(fwidth(v * 0.5));   // derivatives taken here, outside the branches below
        // Each pass works out only what it draws, and each term only where it shows (owner, 2026-12-05: lag - this sheet fills the
        // screen while the camera is over the flake, and every term was being worked out for every pixel twice).
        float mistBand = exp(-sq((ahead + 0.12) / (0.18 + 0.3 * g))) * (1.0 - 0.8 * smoothstep(0.4, 1.0, g));
        if (!lit) {
            // The ground turned to lake ice where the front has passed, the cut a little lighter and clearer, the cold breath over it.
            float mist = 0.0;
            if (mistBand > 0.004) {
                float streak = lite ? eNoise(vec2(ang * 14.0, r * 1.6 - g * 4.5))
                                    : eFbm(vec2(ang * 26.0, r * 1.2 - g * 5.0)) * 0.7 + 0.5 * eFbm(vec2(ang * 9.0 + 3.0, r * 3.0 - g * 4.0));
                mist = clamp(mistBand * (0.15 + 1.1 * streak * streak), 0.0, 0.9) * smoothstep(0.0, 0.03, g);
            }
            float ka = shown * edgeFade;
            a = clamp(ka * 0.9 + mist * (1.0 - ka * 0.9), 0.0, 0.95);
            if (a <= 0.003) discard;
            vec3 lake = vec3(0.0);
            if (ka > 0.003) {
                if (lite) {
                    float ln = eNoise(v * 1.1);
                    lake = mix(vec3(0.2, 0.24, 0.31), vec3(0.45, 0.52, 0.62), smoothstep(0.2, 0.85, ln));
                } else {
                    lake = eLake(v * 0.5, lakeFw);
                }
            }
            vec3 ice = mix(lake, lake * 0.75 + vec3(0.22, 0.28, 0.36), inside * 0.6);
            col = (ice * ka * 0.9 + vec3(0.74, 0.82, 0.92) * mist * (1.0 - ka * 0.9)) / max(a, 1e-3);
            col = mix(col, vec3(0.74, 0.82, 0.92), mist * ka * 0.6);
        } else {
            float lv = 0.0;
            if (abs(d) < 0.09 && shown > 0.002) {
                float chip = 0.8 + 0.4 * smoothstep(0.3, 0.7, eNoise(v * 30.0));
                float rim = (exp(-abs(d) / 0.0028) + 0.35 * inside * exp(-d / 0.012)) * chip * shown;
                float rim2 = inside * exp(-sq((d - 0.018) / 0.0025)) * 0.45 * chip;
                float dust = (!lite && d < 0.0) ? shown * (1.0 - inside) * exp(-max(-d, 0.0) / 0.012) * smoothstep(0.6, 0.8, eFbm(v * 45.0)) * 0.7 : 0.0;
                float rimFrost = lite ? 0.0 : shown * exp(-abs(d) / 0.014) * smoothstep(0.58, 0.82, eFbm(v * 55.0 + 7.0));
                lv += rim * 0.5 + rim2 * 0.6 + dust * 0.4 + rimFrost * 0.4;
            }
            float crackOn = smoothstep(0.1, -0.05, ahead - 0.15);
            if (crackOn > 0.002) {
                float cracks = 0.0;
                int crackStep = lite ? 3 : 1;
                for (int i = 0; i < 18; i += crackStep) {
                    float fi = float(i), a0 = fi * 0.3490659 + (eHash(vec2(fi, 5.0)) - 0.5) * 0.25, bend = 0.08 * (eHash(vec2(fi, 7.0)) - 0.5);
                    float len = 0.75 + 0.9 * eHash(vec2(fi, 6.0));
                    vec2 ca = 0.35 * vec2(cos(a0), sin(a0)), cb = (0.35 + len) * vec2(cos(a0 + bend), sin(a0 + bend));
                    float dl = eLine(v, ca, cb);
                    if (dl < 0.016)
                        cracks += exp(-abs(dl + 0.004 * (eNoise(v * 40.0 + fi) - 0.5)) / 0.0016) * (0.4 + 0.6 * eNoise(v * 12.0 + fi));
                }
                lv += cracks * (1.0 - inside * 0.6) * crackOn * 0.35;
            }
            lv *= edgeFade;
            if (abs(ahead) < 0.25) lv += exp(-sq(ahead / 0.06)) * (0.6 + 0.8 * (lite ? eNoise(vec2(ang * 12.0, r * 28.0)) : eFbm(vec2(ang * 18.0, r * 50.0)))) * (1.0 - smoothstep(0.85, 1.0, g)) * 0.25;
            float rays = safePow(0.5 + 0.5 * cos(ang * 12.0), 30.0) * 0.6 + safePow(0.5 + 0.5 * cos(ang * 36.0 + 1.3), 60.0) * 0.4;
            float flash = 1.0 + 0.5 * exp(-g * 8.0);   // the game adds its own bloom and halos: kept low
            float L = (0.5 * exp(-r / 0.04) + 0.18 * exp(-r / 0.15) + rays * exp(-r / (0.1 + 0.2 * g)) * 0.3)
                    * smoothstep(0.0, 0.04, g) * flash;
            col = mix(vec3(0.85, 0.92, 1.0), vec3(0.78, 0.9, 1.0), clamp(L / (lv + L + 1e-4), 0.0, 1.0));
            a = clamp((lv + L) * glowK, 0.0, 1.0);
            if (a <= 0.003) discard;
        }
    } else if (effect == 23) {
        // ICE SWEEP (Ice Domain moves; owner, 2026-12-05: "rẻ tiền", refs hslash-5..7): a band of cutting light, added. x from its tail (0)
        // to its head (1), y across. A white-hot core line, a cold body torn at both edges, streaks of speed racing along it toward the head,
        // the tail breaking up into frost; the head burns brightest. Pattern (seed / 2) odd: a ground wave (frost ferns, no core line).
        float s = floor(seed / 2.0);
        bool ground = mod(s, 2.0) > 0.5;
        float tt = VfxTime + s * 1.37;
        float e = abs(q.y);
        float n = fbm3(vec3(p.x * 5.0 - tt * 1.6, q.y * 1.6, s * 0.31));
        float n2 = fbm3(vec3(p.x * 14.0 - tt * 3.2, q.y * 4.0, s * 0.53 + 3.0));
        // torn edges: the band's width breathes along it and is bitten away by the noise
        float edge = 0.62 + 0.3 * (n - 0.5) + 0.16 * (n2 - 0.5);
        float keep = smoothstep(edge + 0.12, edge - 0.18, e);
        if (keep <= 0.002) discard;
        // the tail crumbles into frost, the head is clipped sharp
        float tail = smoothstep(0.0, 0.55, p.x + (n2 - 0.5) * 0.45) * smoothstep(1.0, 0.94, p.x);
        float streak = safePow(noise(vec3(p.x * 2.2 - tt * 4.5, q.y * 26.0, s)), 4.0) * 1.6;
        float core = ground ? 0.0 : exp(-sq(q.y / (0.07 + 0.05 * n)));
        float body = exp(-sq(e / 0.55)) * (0.45 + 0.75 * n);
        float head = exp(-sq((1.0 - p.x) / 0.12));
        float fern = 0.0;
        if (ground) {
            vec2 fg = vec2(p.x * 40.0, q.y * 6.0);
            float fh = abs(fract(fg.x + fg.y * 0.6 * sign(q.y)) - 0.5);
            fern = exp(-sq(fh / 0.08)) * smoothstep(0.2, 0.9, n2) * smoothstep(1.0, 0.3, e);
        }
        float v = core * 1.3 + body * (ground ? 0.6 : 0.75) + streak * body * 0.9 + fern * 0.7 + head * 0.6 * (1.0 - e);
        col = mix(tint, vec3(1.0), clamp(core * 1.1 + streak * 0.4 + head * 0.5 + fern * 0.5, 0.0, 1.0));
        a = clamp(v * keep * tail, 0.0, 1.0);
        if (a <= 0.003) discard;
    } else if (effect == 24) {
        // ICE RIFT: frozen-in-time glacial light fissure — deep frosted indigo cavity illuminated by
        // still, radiating glacial light rays framing a razor-straight blinding white central cut.
        float s = floor(seed / 2.0);
        float tt = VfxTime + s * 1.37;
        float e = abs(q.y);
        float inside = smoothstep(0.99, 0.90, e);
        if (inside <= 0.002) discard;
        float env = smoothstep(0.0, 0.18, p.x) * smoothstep(1.0, 0.82, p.x);
        float coreW = (0.048 + 0.022 * sin(3.14159265 * p.x)) * (0.35 + 0.65 * env);
        float coreEdge = smoothstep(coreW + 0.036, coreW * 0.55, e);
        float innerGlow = exp(-sq(e / (coreW * 2.4 + 0.045)));
        float outerGlow = exp(-sq(e / 0.42));
        // Still, frozen-in-time radial light rays emanating outward from the cut (zero scrolling, zero stars).
        float rayA = safePow(0.5 + 0.5 * sin(p.x * 26.0 + s * 1.7), 6.0);
        float rayB = safePow(0.5 + 0.5 * sin(p.x * 61.0 - 1.2 + s * 3.1), 8.0);
        float rayC = safePow(0.5 + 0.5 * sin(p.x * 115.0 + 0.6), 10.0);
        float shimmer = 0.90 + 0.10 * sin(tt * 0.65 + p.x * 9.0);
        float rays = (rayA * 0.55 + rayB * 0.45 + rayC * 0.30) * shimmer * smoothstep(coreW, 0.88, e) * exp(-sq(e / 0.56)) * env;
        vec3 baseIce = vec3(0.016, 0.048, 0.145);
        vec3 lilac = vec3(0.72, 0.62, 1.0);
        vec3 cyan = vec3(0.42, 0.90, 1.0);
        vec3 lightTint = mix(cyan, lilac, smoothstep(0.18, 0.78, e));
        col = baseIce;
        col += lightTint * (innerGlow * 0.64 + outerGlow * 0.18 + rays * 0.52);
        col = mix(col, vec3(1.0), clamp(coreEdge + innerGlow * 0.28, 0.0, 1.0));
        col *= mix(1.0, 0.42, smoothstep(0.76, 0.96, e));
        a = inside;
    } else if (effect == 20) {
        // ICE GLOW: a soft light with wisps of frost mist and a hot centre (added), instead of a flat round card.
        float d = length(q);
        if (d > 1.0) discard;
        float n = fbm3(vec3(q * 1.8, t * 0.15));
        float v = safePow(1.0 - d, 2.2) * (0.55 + 0.65 * n) + exp(-d * d * 30.0) * 0.6;
        col = mix(tint, vec3(1.0), exp(-d * d * 18.0));
        a = clamp(v, 0.0, 1.0);
#endif
    } else if (effect == 8) {
        // NEBULA: the void behind the merge, dark smoke drifting, red on the left, blue on the right, violet between.
        // Darker (owner, 2026-11-18): near black, long streaks of smoke drifting sideways, red on one side, blue on the other, a violet seam.
        // Redone (owner, round 39): soft, blurred, no fine texture (ref 42). Wide horizontal smoke banks drifting sideways, lit red on the left,
        // magenta in the middle, blue on the right, dark gaps between them; mostly black.
        vec2 u = q * 2.6;   // roughly -1..1 across the screen
        float w1 = noise(vec3(u.x * 0.7 - t * 0.05, u.y * 3.2, t * 0.02));
        float w2 = noise(vec3(u.x * 1.3 + t * 0.03, u.y * 5.5 + w1 * 1.2, t * 0.03 + 5.0));
        float bank = smoothstep(0.38, 0.85, w1 * 0.65 + w2 * 0.35);
        vec3 side = mix(vec3(0.60, 0.05, 0.10), vec3(0.48, 0.10, 0.62), smoothstep(-0.9, 0.0, u.x));
        side = mix(side, vec3(0.08, 0.16, 0.75), smoothstep(0.0, 0.9, u.x));
        float fall = exp(-u.y * u.y * 2.2);   // brightest through the middle band, black towards top and bottom
        // Darker still (owner, round 41) so the spheres stand out.
        col = vec3(0.002, 0.0, 0.004) + side * bank * fall * 0.22 + side * 0.012 * fall;
        a = 1.0;
    } else if (effect == 25) {
        // VORTEX: dark inward-swirling spatial distortion halo for Hollow Purple (sheared obsidian spirals + white-violet warp rims).
        float d = length(q);
        if (d > 1.0) discard;
        float ring = smoothstep(0.24, 0.48, d) * smoothstep(1.0, 0.56, d);
        if (ring < 0.004) discard;
        float ang = atan(q.y, q.x);
        float lr = log(max(d, 0.06));
        float sp1 = ang + 3.4 * lr - t * 2.4;
        float sp2 = ang + 5.2 * lr - t * 3.6;
        float warp1 = fbm3(vec3(cos(sp1) * 2.6, sin(sp1) * 2.6, lr * 3.0 + t * 3.4 + seed * 0.13));
        float warp2 = fbm2(vec3(cos(sp2) * 4.2 + 3.0, sin(sp2) * 4.2, lr * 4.6 + t * 5.0 + seed * 0.29));
        float body = smoothstep(0.28, 0.72, warp1 * 0.7 + warp2 * 0.3);
        float rimShear = safePow(ridge(warp1), 6.0) * 0.75 + safePow(ridge(warp2), 8.0) * 0.55;
        float innerGlow = smoothstep(0.62, 0.34, d);
        vec3 darkObsidian = vec3(0.015, 0.004, 0.03);
        vec3 warpLight = mix(tint * 1.35 + vec3(0.18, 0.04, 0.32), vec3(0.92, 0.85, 1.0), 0.55);
        col = darkObsidian + tint * innerGlow * 0.45 + warpLight * rimShear;
        a = clamp((body * 0.88 + rimShear * 0.65) * ring, 0.0, 1.0);
    } else {
        discard;
    }
    fragColor = vec4(col, a * vertexColor.a) * ColorModulator;
    if (fragColor.a < 0.003) discard;
}
