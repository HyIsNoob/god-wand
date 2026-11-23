"""Author the Sword Rain atlas: a pixel-art light sword with its glow baked in, a golden ripple portal, a soft glow.
Optional tooling: Python + Pillow + numpy. Writes common/src/main/resources/assets/godwand/textures/misc/sword_rain.png (1024x1024 RGBA).
Regions (kept in step with SwordRainDraw): six SWORDs at 64*v,0,64,256 (tip at the top), PORTAL 384,0,192,192, GLOW 576,0,64,64."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageFilter

W, H = 1024, 1024
atlas = Image.new('RGBA', (W, H))

# --- six swords of light ("kiếm khí", owner 2026-11-23): a sword's own silhouette, smooth, one colour, a little see-through; drawn 4x and scaled down
#     for clean edges, with a soft glow of the same colour round it. Tip up, pommel at the bottom, 64x256 each. ---
from PIL import ImageDraw

QI = (255, 214, 120)
K = 4

def silhouette(draw):
    img = Image.new('L', (64 * K, 256 * K))
    draw(ImageDraw.Draw(img), lambda *p: [(x * K, y * K) for x, y in p])
    return img

def blade(d, P, top, bottom, half, curve=lambda y: 0, taper=26):
    """A blade from its tip (top) to its guard (bottom): half width {half}, narrowing to a point over the last {taper} pixels."""
    left, right = [], []
    for y in range(top, bottom + 1, 2):
        w = half * min(1, (y - top) / taper) ** .8
        c = 32 + curve(y)
        left.append((c - w, y)); right.append((c + w, y))
    d.polygon(P(*(left + right[::-1])), fill=255)

def guard_grip_pommel(d, P, gy, gw, grip_to, pommel_r=7):
    d.polygon(P((32 - gw, gy), (32 + gw, gy), (32 + gw - 3, gy + 9), (32 - gw + 3, gy + 9)), fill=255)
    d.rectangle(P((29, gy + 9), (35, grip_to))[0] + P((29, gy + 9), (35, grip_to))[1], fill=255)
    d.ellipse([(32 - pommel_r) * K, (grip_to - 1) * K, (32 + pommel_r) * K, (grip_to + 2 * pommel_r - 1) * K], fill=255)

def longsword(d, P):
    blade(d, P, 4, 176, 9); guard_grip_pommel(d, P, 176, 26, 226)

def jian(d, P):
    blade(d, P, 2, 178, 5.5, taper=18); guard_grip_pommel(d, P, 178, 14, 230, 6)

def greatsword(d, P):
    blade(d, P, 6, 172, 15, taper=34); guard_grip_pommel(d, P, 172, 30, 222, 9)

def saber(d, P):
    blade(d, P, 6, 180, 8, curve=lambda y: 14 * ((180 - y) / 174) ** 2, taper=30); guard_grip_pommel(d, P, 180, 18, 230)

def spear(d, P):
    blade(d, P, 2, 70, 10, taper=30)
    d.rectangle([30 * K, 70 * K, 34 * K, 252 * K], fill=255)

def flame(d, P):
    blade(d, P, 4, 176, 9, curve=lambda y: 1.8 * math.sin(y * .12)); guard_grip_pommel(d, P, 176, 28, 226)

# --- the portal's heart (the rings round it are drawn live, spreading and fading): a soft white-hot core melting out through gold, a fine
#     glitter in it; nothing hard anywhere. ---
S = 192
yy, xx = np.mgrid[0:S, 0:S]
dx, dy = (xx - S / 2 + .5) / (S / 2), (yy - S / 2 + .5) / (S / 2)
r = np.hypot(dx, dy)
rng_p = np.random.default_rng(11)
specks = (rng_p.random((S, S)) > .99) * np.clip(1 - r, 0, 1)
heart = np.exp(-(r / .4) ** 2)
glow = np.exp(-(r / .75) ** 2)
alpha = np.clip(heart + glow * .35 + specks * .4, 0, 1) * np.clip((1 - r) / .25, 0, 1)
white = np.clip(heart * 1.3 + specks, 0, 1)
col = np.zeros((S, S, 4), np.float32)
base = np.array([255, 188, 84], np.float32)
for ch in range(3): col[..., ch] = base[ch] + (255 - base[ch]) * white
col[..., 3] = alpha * 255
atlas.alpha_composite(Image.fromarray(col.astype(np.uint8)), (384, 0))

# --- a soft glow ---
G = 64
yy, xx = np.mgrid[0:G, 0:G]
r = np.hypot(xx - G / 2 + .5, yy - G / 2 + .5) / (G / 2)
gl = np.zeros((G, G, 4), np.float32)
gl[..., 0:3] = 255
gl[..., 3] = np.clip(1 - r, 0, 1) ** 2 * 255
atlas.alpha_composite(Image.fromarray(gl.astype(np.uint8)), (576, 0))

# --- a soft puff of cloud or dust (owner: the clouds looked blocky): layered noise in a round falloff, white, at 640,0 (128x128) ---
P = 128
rngp = np.random.default_rng(23)
yy, xx = np.mgrid[0:P, 0:P]
r = np.hypot(xx - P / 2 + .5, yy - P / 2 + .5) / (P / 2)
noise = np.zeros((P, P), np.float32)
for octave, amp in ((8, .5), (16, .3), (32, .2)):
    small = rngp.random((octave, octave)).astype(np.float32)
    noise += amp * np.array(Image.fromarray((small * 255).astype(np.uint8)).resize((P, P), Image.BICUBIC), np.float32) / 255
puff = np.clip(np.clip(1 - r, 0, 1) ** 1.4 * (.55 + .9 * noise) - .08, 0, 1)
puff = np.array(Image.fromarray((puff * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2)), np.float32) / 255
pc = np.zeros((P, P, 4), np.float32)
pc[..., 0:3] = 255
pc[..., 3] = puff * 255
atlas.alpha_composite(Image.fromarray(pc.astype(np.uint8)), (640, 0))

# --- swords of cosmic crystal (owner, 2026-11-23, after Fengxi3D's three swords): a full sword - blade, guard, grip, pommel - the blade clear crystal
#     with a night sky inside it (indigo and violet haze, a scatter of stars, a gold glint here and there) and bright white-gold edges, the hilt
#     in gold. Three designs after the reference: 'wave' (a straight blade with a wave line inlaid, a rounded guard with two eyes), 'flame' (a
#     rippling blade, a looped guard, a long ridged grip), 'lattice' (a broad notched blade with diamonds down it, a framed guard round a stone).
#     Drawn at 4x on a 64x256 design grid and scaled to any size of the same 1:4 shape. ---
def cosmic_sword(w, h, design, seed, slim=1.0):
    S = 4
    W4, H4 = w * S, h * S
    k = w / 64.0
    P = lambda x, y: (32 * k * S + (x - 32) * k * S * slim if False else (x) * k * S, y * k * S)

    def pts(*p):
        return [((32 + (x - 32) * slim) * k * S, y * k * S) for x, y in p]

    blade = Image.new('L', (W4, H4)); bd = ImageDraw.Draw(blade)
    hilt = Image.new('L', (W4, H4)); hd = ImageDraw.Draw(hilt)
    inlay = Image.new('L', (W4, H4)); idr = ImageDraw.Draw(inlay)
    dark = Image.new('L', (W4, H4)); dd = ImageDraw.Draw(dark)
    edge = Image.new('L', (W4, H4)); ed = ImageDraw.Draw(edge)
    rng = np.random.default_rng(seed)
    if design == 'wave':
        top, gy, half = 4, 198, 8.5
        L, R = [], []
        for y in range(top, gy + 1):
            ww = half * min(1, (y - top) / 26) ** .75
            L.append((32 - ww, y)); R.append((32 + ww, y))
        bd.polygon(pts(*(L + R[::-1])), fill=255)
        wl = [(32 + 4.2 * math.sin((y - 30) * .09), y) for y in range(34, gy - 4)]
        idr.line(pts(*wl), fill=255, width=max(1, int(1.4 * k * S)))
        for y in range(52, gy - 8, 30): idr.ellipse([(32 - 1.3) * k * S, (y - 1.3) * k * S, (32 + 1.3) * k * S, (y + 1.3) * k * S], fill=255)
        hd.polygon(pts((18, gy - 2), (46, gy - 2), (43, gy + 14), (36, gy + 20), (28, gy + 20), (21, gy + 14)), fill=255)
        for cx in (26.5, 37.5): dd.ellipse([(cx - 3) * k * S, (gy + 4) * k * S, (cx + 3) * k * S, (gy + 10) * k * S], outline=255, width=max(1, int(k * S)))
        hd.rectangle([(29 * k * S), (gy + 20) * k * S, 35 * k * S, 232 * k * S], fill=255)
        dd.line(pts((32, gy + 22), (32, 230)), fill=255, width=max(1, int(.8 * k * S)))
        hd.polygon(pts((27, 232), (37, 232), (35, 242), (32, 246), (29, 242)), fill=255)
    elif design == 'flame':
        top, gy = 4, 194
        L, R = [], []
        for y in range(top, gy + 1):
            u = (y - top) / (gy - top)
            ww = 7.5 * min(1, (y - top) / 22) ** .75 * (1 + .12 * math.sin(y * .21))
            c = 32 + 3.2 * math.sin(y * .075) * (1 - .4 * u)
            L.append((c - ww, y)); R.append((c + ww, y))
        bd.polygon(pts(*(L + R[::-1])), fill=255)
        for j in range(3):
            fl = [(32 + 3.2 * math.sin(y * .075) + (j - 1) * 2.6 + 1.2 * math.sin(y * .23 + j), y) for y in range(26, gy - 6)]
            idr.line(pts(*fl), fill=180, width=max(1, int(.8 * k * S)))
        # the looped guard: two rings and a bar
        for cx in (22, 42): hd.ellipse([(cx - 9) * k * S, (gy - 4) * k * S, (cx + 9) * k * S, (gy + 12) * k * S], outline=255, width=max(2, int(3 * k * S)))
        hd.rectangle([20 * k * S, (gy + 1) * k * S, 44 * k * S, (gy + 6) * k * S], fill=255)
        hd.polygon(pts((29, gy + 10), (35, gy + 10), (34, 232), (30, 232)), fill=255)
        for y in range(gy + 16, 230, 6): dd.line(pts((29.5, y), (34.5, y)), fill=255, width=max(1, int(.7 * k * S)))
        hd.polygon(pts((32, 231), (37, 237), (32, 245), (27, 237)), fill=255)
    elif design == 'dragon':
        # 開天's blades (owner, 2026-11-23): broad and heavy, the two edges thick bands of ridged gold, a dragon's head for a guard with its horns
        # curling out either side, a scaled grip and a claw holding a pearl for a pommel.
        top, gy = 3, 184
        L, R, L2, R2 = [], [], [], []
        for y in range(top, gy + 1):
            ww = 15.5 * min(1, (y - top) / 36) ** .6 * (1 - .05 * (y - top) / (gy - top))
            L.append((32 - ww, y)); R.append((32 + ww, y))
            w2 = max(0, ww - 4.2)
            L2.append((32 - w2, y)); R2.append((32 + w2, y))
        bd.polygon(pts(*(L + R[::-1])), fill=255)
        ed.polygon(pts(*(L + R[::-1])), fill=255)
        ed.polygon(pts(*(L2 + R2[::-1])), fill=0)
        idr.line(pts((32, 40), (32, gy - 12)), fill=255, width=max(1, int(1.6 * k * S)))
        for y in range(60, gy - 20, 22): idr.polygon(pts((32, y - 5), (35, y), (32, y + 5), (29, y)), outline=255, width=max(1, int(.8 * k * S)))
        # A dragon's wings for a guard: swept up and out along the blade's edges, scrollwork cut into them, horns curling at their tips, and a
        # pearl set in the middle where the blade goes in.
        hd.polygon(pts((15.5, gy - 16), (48.5, gy - 16), (50, gy + 4), (14, gy + 4)), fill=255)
        for yl in (gy - 13, gy - 10): dd.line(pts((17, yl), (47, yl)), fill=255, width=max(1, int(.6 * k * S)))
        hd.polygon(pts((9, gy - 20), (16, gy - 6), (24, gy - 1), (32, gy), (40, gy - 1), (48, gy - 6), (55, gy - 20), (54, gy - 4), (46, gy + 7),
                       (36, gy + 13), (32, gy + 16), (28, gy + 13), (18, gy + 7), (10, gy - 4)), fill=255)
        for side in (-1, 1):
            curl = [(32 + side * (6 + 15 * t), gy + 9 - 14 * t * t + 2.5 * math.sin(t * 9)) for t in [i / 30 for i in range(31)]]
            dd.line(pts(*curl), fill=255, width=max(1, int(.8 * k * S)))
            for j in range(4):
                cx, cy = 32 + side * (9 + 4.5 * j), gy + 3 - 1.8 * j
                dd.arc([(cx - 2) * k * S, (cy - 2) * k * S, (cx + 2) * k * S, (cy + 2) * k * S], 200 if side > 0 else 300, 340 if side > 0 else 80, fill=255, width=max(1, int(.6 * k * S)))
            # The horn grows out of the wing's very tip and curls back over it (owner: no gap where they meet).
            tipx, tipy = 32 + side * 23, gy - 20
            spiral = []
            for i2 in range(48):
                t = i2 / 47
                th = t * 2.1 * math.pi
                rr = 6 * (1 - .72 * t)
                spiral.append((tipx + side * rr * math.sin(th), tipy - 6 + rr * math.cos(th)))
            hd.line(pts(*spiral), fill=255, width=max(2, int(2.6 * k * S)), joint='curve')
            hd.ellipse([(tipx - 2) * k * S, (tipy - 2) * k * S, (tipx + 2) * k * S, (tipy + 2) * k * S], fill=255)
        hd.ellipse([28 * k * S, (gy + 3) * k * S, 36 * k * S, (gy + 11) * k * S], fill=255)
        dd.ellipse([29.6 * k * S, (gy + 4.6) * k * S, 34.4 * k * S, (gy + 9.4) * k * S], outline=255, width=max(1, int(.7 * k * S)))
        # A heavy grip running up into the guard (owner: it must meet it), a collar where they join, the wrap in diagonal bands, and a claw of
        # three talons gripping a pearl for the pommel.
        hd.polygon(pts((27.5, gy + 8), (36.5, gy + 8), (36, 228), (28, 228)), fill=255)
        hd.polygon(pts((25, gy + 13), (39, gy + 13), (37.5, gy + 19), (26.5, gy + 19)), fill=255)
        dd.line(pts((25.5, gy + 16), (38.5, gy + 16)), fill=255, width=max(1, int(.6 * k * S)))
        for y in range(gy + 22, 226, 5): dd.line(pts((28, y), (36, y + 3.5)), fill=255, width=max(1, int(.8 * k * S)))
        hd.polygon(pts((25, 226), (39, 226), (37, 231), (27, 231)), fill=255)
        # Three talons from the collar closing round a pearl that sits right against it (owner: no gaps).
        hd.ellipse([27.5 * k * S, 230 * k * S, 36.5 * k * S, 239 * k * S], fill=255)
        dd.ellipse([29.5 * k * S, 232 * k * S, 34.5 * k * S, 237 * k * S], outline=255, width=max(1, int(.8 * k * S)))
        for side in (-1, 1):
            hd.line(pts((32 + side * 5.5, 229), (32 + side * 6.5, 234.5), (32 + side * 3.5, 239.5)), fill=255, width=max(2, int(2.2 * k * S)), joint='curve')
        hd.line(pts((32, 229), (32, 231)), fill=255, width=max(2, int(2.2 * k * S)))
    else:  # lattice
        top, gy = 6, 196
        L, R = [], []
        for y in range(top, gy + 1):
            ww = 10.5 * min(1, (y - top) / 30) ** .7
            if (y // 9) % 3 == 0 and y > top + 40: ww -= 1.2  # notches down the edges
            L.append((32 - ww, y)); R.append((32 + ww, y))
        bd.polygon(pts(*(L + R[::-1])), fill=255)
        for y in range(50, gy - 10, 15):
            idr.polygon(pts((32, y - 7), (37, y), (32, y + 7), (27, y)), outline=255, width=max(1, int(1.0 * k * S)))
        idr.line(pts((32, 20), (32, 44)), fill=255, width=max(1, int(1.0 * k * S)))
        hd.polygon(pts((20, gy - 4), (44, gy - 4), (48, gy + 6), (44, gy + 18), (20, gy + 18), (16, gy + 6)), outline=255, width=max(2, int(2.5 * k * S)))
        hd.ellipse([(26) * k * S, (gy + 1) * k * S, 38 * k * S, (gy + 13) * k * S], fill=255)
        dd.ellipse([(28.5) * k * S, (gy + 3.5) * k * S, 35.5 * k * S, (gy + 10.5) * k * S], fill=255)
        hd.rectangle([29 * k * S, (gy + 18) * k * S, 35 * k * S, 234 * k * S], fill=255)
        hd.ellipse([27.5 * k * S, 233 * k * S, 36.5 * k * S, 244 * k * S], outline=255, width=max(1, int(1.8 * k * S)))
    def arr(img, blur=0):
        im = img.resize((w, h), Image.LANCZOS)
        if blur: im = im.filter(ImageFilter.GaussianBlur(blur))
        return np.array(im, np.float32) / 255
    bl, hl, il, dk, eg = arr(blade), arr(hilt), arr(inlay), arr(dark), arr(edge)
    inner = arr(blade.filter(ImageFilter.MinFilter(max(3, int(2 * k * S) | 1))))
    rim = np.clip(bl - inner, 0, 1)
    glow = arr(blade, max(1, 2.5 * k)) * (1 - bl)
    # Gold crystal with a sky inside (owner, 2026-11-23: keep it gold): an amber haze from blurred noise, deeper toward the hilt, a scatter of
    # stars - the brightest with four-point sparkles - and the blade see-through between them. Two facets either side of a ridge, one lit.
    haze = np.array(Image.fromarray((rng.random((h, w)) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(3 * k)), np.float32) / 255
    haze = (haze - haze.min()) / max(1e-6, haze.max() - haze.min())
    stars = (rng.random((h, w)) > 1 - .016 / max(1, k)) * rng.random((h, w))
    big = (stars > .93).astype(np.float32)
    spark = np.zeros_like(stars)
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2)):
        spark = np.maximum(spark, np.roll(np.roll(big, dy, 0), dx, 1) * (.7 if abs(dx) + abs(dy) == 1 else .35))
    yy = np.linspace(0, 1, h)[:, None]
    deep = np.array([90, 46, 6], np.float32); amber = np.array([215, 140, 40], np.float32); pale = np.array([255, 228, 160], np.float32)
    sky = deep + (amber - deep) * haze[..., None] + (pale - amber) * np.clip(haze - .65, 0, 1)[..., None] * 2
    sky = sky * (.8 + .35 * (1 - yy))[..., None]
    cols = np.arange(w)[None, :].astype(np.float32)
    blade_x = np.where(bl > .5, cols, np.nan)
    with np.errstate(all='ignore'):
        mid = np.nanmean(blade_x, axis=1, keepdims=True)
    mid = np.where(np.isnan(mid), w / 2, mid)
    left = (cols < mid).astype(np.float32)
    ridge = np.clip(1 - np.abs(cols - mid) / max(1.0, .9 * k), 0, 1) * bl
    col = sky * (.85 + .3 * left[..., None])
    star = np.clip(stars * 2.4 + spark, 0, 1)[..., None]
    col = col + (np.array([255, 250, 225], np.float32) - col) * star
    white = np.clip(rim * 1.0 + il * .9 + ridge * .55, 0, 1)[..., None]
    col = col + (np.array([255, 246, 215], np.float32) - col) * white
    a_blade = np.clip(bl * (.18 + .22 * haze + .08 * left) + star[..., 0] * bl * .9 + rim * .95 + il * .85 * bl + ridge * .35 + glow * .4, 0, 1)
    # The hilt: polished gold, shaded down its length, its edges catching the light, dark lines in its details.
    hrim = np.clip(hl - arr(hilt.filter(ImageFilter.MinFilter(max(3, int(1.5 * k * S) | 1)))), 0, 1)
    shade = .72 + .28 * np.cos(np.linspace(0, 9, h))[:, None]
    metal = np.array([240, 190, 92], np.float32) * shade[..., None]
    metal = metal + (np.array([255, 245, 210], np.float32) - metal) * hrim[..., None] * .8
    metal = metal * (1 - .75 * dk[..., None])
    # Thick edges (the dragon blades): ridged gold, a different stuff from the crystal between them.
    xs, ys = np.meshgrid(np.arange(w, dtype=np.float32), np.arange(h, dtype=np.float32))
    # Polished, not striped (owner, 2026-11-23: the stripes read as warning tape): bright along the band's middle, darker to its sides.
    e_in = arr(edge.filter(ImageFilter.MinFilter(max(3, int(1.6 * k * S) | 1))), max(.5, .8 * k))
    edge_col = np.array([226, 170, 70], np.float32) * (.72 + .4 * e_in)[..., None]
    edge_col = edge_col + (np.array([255, 246, 210], np.float32) - edge_col) * (rim[..., None] * .9)
    col = col * (1 - eg[..., None]) + edge_col * eg[..., None]
    a_blade = np.maximum(a_blade, eg * .96)
    if design == 'dragon': a_blade = np.maximum(a_blade, bl * .82)  # the giant blades read solid
    hm = np.clip(hl, 0, 1)
    rgb = col * (1 - hm[..., None]) + metal * hm[..., None]
    a = np.clip(a_blade * (1 - hm) + hm * .97, 0, 1)
    out = np.dstack([np.clip(rgb, 0, 255), a * 255]).astype(np.uint8)
    return Image.fromarray(out)


DESIGNS = [('wave', 1.0), ('flame', 1.0), ('lattice', 1.0), ('wave', .8), ('flame', .85), ('lattice', .85)]
for v, (design, slim) in enumerate(DESIGNS):
    atlas.alpha_composite(cosmic_sword(64, 256, design, 40 + v, slim), (64 * v, 0))
for kk in range(3):
    atlas.alpha_composite(cosmic_sword(192, 768, 'dragon', 90 + kk), (192 * kk, 256))


# --- a ripple ring for the portals (640,128 128x128): a thin soft band of gold light, its inner edge a little brighter, drawn spreading out
#     from each portal's heart and fading as it goes. ---
R2 = 128
yy, xx = np.mgrid[0:R2, 0:R2]
rr2 = np.hypot((xx - R2 / 2 + .5) / (R2 / 2), (yy - R2 / 2 + .5) / (R2 / 2))
band = np.exp(-((rr2 - .82) / .07) ** 2) + .4 * np.exp(-((rr2 - .74) / .03) ** 2)
ring_img = np.zeros((R2, R2, 4), np.float32)
for ch, v in enumerate((255, 214, 140)): ring_img[..., ch] = v + (255 - v) * np.clip(band - .6, 0, 1)
ring_img[..., 3] = np.clip(band, 0, 1) * 255 * (rr2 < 1)
atlas.alpha_composite(Image.fromarray(ring_img.astype(np.uint8)), (640, 128))

# --- far swords (768+64v,0 64x256): soft simple streaks of gold light, a sword's outline blurred to what a few pixels can hold, so distant
#     swords do not glitter as they move (owner, 2026-11-23: the small swords kept flickering). ---
for v in range(4):
    far = np.zeros((256, 64, 4), np.float32)
    yy, xx = np.mgrid[0:256, 0:64].astype(np.float32)
    half = (5 + v) * np.clip((yy - 4) / 40, 0, 1) ** .6
    half = np.where(yy > 196, 3.0, half)
    core = np.exp(-(np.abs(xx - 31.5) / np.maximum(half, 1)) ** 2 * 1.5) * (yy > 4) * (yy < 246)
    guard = np.exp(-((yy - 198) / 3) ** 2) * np.exp(-((xx - 31.5) / (12 + 2 * v)) ** 2)
    a = np.clip(core * .9 + guard * .7, 0, 1)
    far[..., 0] = 255; far[..., 1] = 205 + 50 * np.clip(core - .5, 0, 1); far[..., 2] = 120 + 135 * np.clip(core - .5, 0, 1)
    far[..., 3] = a * 255
    atlas.alpha_composite(Image.fromarray(far.astype(np.uint8)), (768 + 64 * v, 0))

out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/misc/sword_rain.png'
out.parent.mkdir(parents=True, exist_ok=True)
atlas.save(out)
print(out)
