"""Author the Sword Rain atlas: a pixel-art light sword with its glow baked in, a golden ripple portal, a soft glow.
Optional tooling: Python + Pillow + numpy. Writes common/src/main/resources/assets/godwand/textures/misc/sword_rain.png (1024x256 RGBA).
Regions (kept in step with SwordRainDraw): six SWORDs at 64*v,0,64,256 (tip at the top), PORTAL 384,0,192,192, GLOW 576,0,64,64."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageFilter

W, H = 1024, 256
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

for v, make in enumerate((longsword, jian, greatsword, saber, spear, flame)):
    mask = silhouette(make).resize((64, 256), Image.LANCZOS)
    m = np.array(mask, np.float32) / 255
    glow = np.array(mask.filter(ImageFilter.GaussianBlur(6)), np.float32) / 255
    alpha = np.clip(m * .78 + glow * .45 * (1 - m), 0, 1)
    rgba = np.zeros((256, 64, 4), np.float32)
    rgba[..., 0], rgba[..., 1], rgba[..., 2] = QI
    rgba[..., 3] = alpha * 255
    atlas.alpha_composite(Image.fromarray(rgba.astype(np.uint8)), (64 * v, 0))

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

out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/misc/sword_rain.png'
out.parent.mkdir(parents=True, exist_ok=True)
atlas.save(out)
print(out)
