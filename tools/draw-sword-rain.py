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

# Owner, 2026-11-23 (ref: crystal swords of light): long faceted crystal blades, no hilt - a sharp point, the widest third of the way down, a
# slow taper to the root; two facets either side of a ridge, one catching the light; a thin wave of light running down inside; bright edges
# with a faint rainbow fringe (red out on one side, blue on the other). Gold-white, see-through. Six cuts: width, length of point, wave.
CUTS = [(9, 30, .055, 1), (6, 22, .08, 1), (12, 40, .045, 1), (8, 34, .07, 2), (5.5, 18, .1, 1), (10, 28, .06, 2)]
for v, (half, taper, freq, waves) in enumerate(CUTS):
    S4 = 4
    h4, w4 = 256 * S4, 64 * S4
    yy, xx = np.mgrid[0:h4, 0:w4].astype(np.float32) / S4
    top, bot = 3.0, 252.0
    t = np.clip((yy - top) / (bot - top), 0, 1)
    wid = half * np.clip((yy - top) / taper, 0, 1) ** .7 * (1 - .45 * np.clip((t - .3) / .7, 0, 1))
    wid = np.where((yy < top) | (yy > bot), 0, wid)
    x = xx - 32
    inside = np.clip((wid - np.abs(x)) * 1.5, 0, 1)
    rel = np.where(wid > 0, x / np.maximum(wid, 1e-3), 0)
    facet = np.where(rel < 0, .85, .45)            # the left facet catches the light
    ridge = np.clip(1 - np.abs(rel) * 6, 0, 1)
    rim = np.clip(1 - np.abs(np.abs(x) - wid) * 1.2, 0, 1) * (wid > .5)
    wave = np.zeros_like(x)
    for k in range(waves):
        cx = wid * .32 * np.sin(yy * freq * (1 + .5 * k) + k * 2.1)
        wave = np.maximum(wave, np.clip(1 - np.abs(x - cx) * 1.4, 0, 1) * (t > .06) * (t < .94))
    wave *= inside
    out_l = np.clip(1 - np.abs(x + wid + 1.2) * .9, 0, 1) * (wid > .5)
    out_r = np.clip(1 - np.abs(x - wid - 1.2) * .9, 0, 1) * (wid > .5)
    a = np.clip(inside * (.22 + .25 * facet) + ridge * inside * .25 + rim * .9 + wave * .85 + (out_l + out_r) * .35, 0, 1)
    white = np.clip(rim * .85 + wave + ridge * inside * .5 + inside * facet * .45, 0, 1)
    R = QI[0] + (255 - QI[0]) * white + out_l * 60
    G = QI[1] + (255 - QI[1]) * white - (out_l + out_r) * 30
    B = QI[2] + (255 - QI[2]) * white + out_r * 120
    big = np.stack([np.clip(R, 0, 255), np.clip(G, 0, 255), np.clip(B, 0, 255), a * 255], -1).astype(np.uint8)
    img = Image.fromarray(big, 'RGBA').resize((64, 256), Image.LANCZOS)
    glow = img.getchannel('A').filter(ImageFilter.GaussianBlur(5))
    g = np.array(glow, np.float32) / 255
    arr = np.array(img, np.float32)
    arr[..., 3] = np.clip(arr[..., 3] + g * .35 * 255 * (1 - arr[..., 3] / 255), 0, 255)
    atlas.alpha_composite(Image.fromarray(arr.astype(np.uint8)), (64 * v, 0))

# --- the portal: a ripple of molten gold in the air (reference: the treasury's openings), white-hot at the heart,
#     uneven swirling rings running out from it, fading to nothing at the rim; no runes, no hard edge ---
S = 192
yy, xx = np.mgrid[0:S, 0:S]
dx, dy = (xx - S / 2 + .5) / (S / 2), (yy - S / 2 + .5) / (S / 2)
r = np.hypot(dx, dy)
th = np.arctan2(dy, dx)
rng = np.random.default_rng(11)
wob = sum(np.sin(th * k + rng.uniform(0, 6.28)) * rng.uniform(.02, .05) for k in (2, 3, 5, 7))
rr = r * (1 + wob)                                     # rings that are not quite round
# A whole number of turns of th, so the spiral has no seam where the angle wraps round.
bands = np.clip(np.sin(2 * np.pi * rr * 6.5 - th) * .5 + .5, 0, 1) ** 2
fade = np.clip(1 - rr, 0, 1) ** 1.3
core = np.exp(-(r / .3) ** 2)
lum = np.clip(core * 1.4 + bands * fade * (.8 + .6 * np.clip(1 - rr / .7, 0, 1)) + fade * .25, 0, 1.2)
col = np.zeros((S, S, 4), np.float32)
col[..., 0] = 255
col[..., 1] = np.clip(120 + 150 * lum, 0, 255)
col[..., 2] = np.clip(20 + 235 * (lum - .55), 0, 255)
col[..., 3] = np.clip(lum, 0, 1) * 255 * (r < 1)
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

# --- three giant swords of light for 開天 (owner, 2026-11-23: the steel model looked ugly): each 192x768 at (192*k, 256), tip up. One hue each, shaped
#     by light: a soft halo, a see-through blade, a white-hot ridge, bright edges, runes down the fuller, an ornate guard with a burning stone. ---
GIANTS = [((255, 214, 120), 34, 'winged'), ((190, 255, 228), 22, 'round'), ((255, 140, 80), 28, 'swept')]
GK = 4
for k, (hue, half, guard) in enumerate(GIANTS):
    w, h = 192 * GK, 768 * GK
    sil = Image.new('L', (w, h)); d = ImageDraw.Draw(sil)
    cx = w / 2
    tip, gy, grip_end = 10 * GK, 560 * GK, 700 * GK
    hw = half * GK
    # Blade: straight sides, a long ogive point.
    pts = []
    for y in range(tip, gy + 1, 8):
        u = (y - tip) / (gy - tip)
        ww = hw * (min(1, u / .16) ** .6) * (1 - .1 * u)
        pts.append((cx - ww, y))
    d.polygon(pts + [(2 * cx - x, y) for x, y in reversed(pts)], fill=255)
    # Guard.
    gw = hw * (3.1 if guard != 'round' else 2.2)
    if guard == 'winged':
        d.polygon([(cx - gw, gy - 26 * GK), (cx - hw, gy), (cx + hw, gy), (cx + gw, gy - 26 * GK), (cx + gw * .8, gy + 14 * GK), (cx - gw * .8, gy + 14 * GK)], fill=255)
    elif guard == 'round':
        d.ellipse([cx - gw, gy - 10 * GK, cx + gw, gy + 22 * GK], fill=255)
    else:
        d.polygon([(cx - gw, gy + 30 * GK), (cx - hw * .9, gy - 4 * GK), (cx + hw * .9, gy - 4 * GK), (cx + gw, gy + 30 * GK), (cx + gw * .7, gy + 16 * GK), (cx - gw * .7, gy + 16 * GK)], fill=255)
    d.rectangle([cx - 7 * GK, gy + 14 * GK, cx + 7 * GK, grip_end], fill=255)
    for ry in range(gy + 30 * GK, grip_end, 18 * GK): d.rectangle([cx - 10 * GK, ry, cx + 10 * GK, ry + 5 * GK], fill=255)
    d.ellipse([cx - 16 * GK, grip_end - 6 * GK, cx + 16 * GK, grip_end + 26 * GK], fill=255)
    # Runes down the fuller: short strokes.
    runes = Image.new('L', (w, h)); rd = ImageDraw.Draw(runes)
    rr = np.random.default_rng(31 + k)
    for y in range(90 * GK, gy - 40 * GK, 26 * GK):
        for _ in range(3):
            x0, y0 = cx + rr.uniform(-6, 6) * GK, y + rr.uniform(0, 18) * GK
            rd.line([(x0, y0), (x0 + rr.uniform(-7, 7) * GK, y0 + rr.uniform(3, 9) * GK)], fill=255, width=2 * GK)
    stone = Image.new('L', (w, h)); ImageDraw.Draw(stone).ellipse([cx - 9 * GK, gy - 4 * GK, cx + 9 * GK, gy + 14 * GK], fill=255)
    sm = sil.resize((192, 768), Image.LANCZOS)
    core = sil.filter(ImageFilter.MinFilter(41)).filter(ImageFilter.GaussianBlur(14)).resize((192, 768), Image.LANCZOS)
    m = np.array(sm, np.float32) / 255
    c = np.array(core, np.float32) / 255
    rim = np.clip(m - np.array(sm.filter(ImageFilter.MinFilter(5)), np.float32) / 255, 0, 1)
    glow = np.array(sm.filter(ImageFilter.GaussianBlur(14)), np.float32) / 255
    rn = np.array(runes.resize((192, 768), Image.LANCZOS), np.float32) / 255
    st = np.array(stone.resize((192, 768), Image.LANCZOS).filter(ImageFilter.GaussianBlur(2)), np.float32) / 255
    alpha = np.clip(m * .45 + c * .5 + rim * .6 + rn * .8 + st + glow * .45 * (1 - m), 0, 1)
    white = np.clip(c * .7 + rim * .6 + rn * .9 + st * .4, 0, 1)
    g = np.zeros((768, 192, 4), np.float32)
    for ch in range(3): g[..., ch] = hue[ch] + (255 - hue[ch]) * white
    g[..., 3] = alpha * 255
    atlas.alpha_composite(Image.fromarray(g.astype(np.uint8)), (192 * k, 256))

out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/misc/sword_rain.png'
out.parent.mkdir(parents=True, exist_ok=True)
atlas.save(out)
print(out)
