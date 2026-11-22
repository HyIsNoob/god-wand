"""Author the Sword Rain atlas: a pixel-art light sword with its glow baked in, a golden ripple portal, a soft glow.
Optional tooling: Python + Pillow + numpy. Writes common/src/main/resources/assets/godwand/textures/misc/sword_rain.png (1024x256 RGBA).
Regions (kept in step with SwordRainDraw): six SWORDs at 64*v,0,64,256 (tip at the top), PORTAL 384,0,192,192, GLOW 576,0,64,64."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageFilter

W, H = 1024, 256
atlas = Image.new('RGBA', (W, H))

# --- six swords, each 16x64 pixel art drawn 4x, tip up (owner, 2026-11-22: many designs, not one) ---
WHITE, CORE, GOLD, EDGE, DEEP, GRIP, GEM = (255, 252, 236), (255, 236, 170), (255, 204, 80), (214, 150, 40), (140, 88, 20), (96, 56, 18), (255, 110, 60)
JADE, RED, STEEL = (120, 230, 190), (220, 50, 40), (236, 232, 220)

def blank():
    return Image.new('RGBA', (16, 64))

def blade(px, top, bottom, half_at, centre=7.5, core=True):
    """Blade rows top..bottom, half width from half_at(y); a white core, gold body, darker edge."""
    for y in range(top, bottom):
        half, cx = half_at(y), centre(y) if callable(centre) else centre
        for x in range(16):
            d = abs(x - cx)
            if d > half + .5: continue
            c = WHITE if core and d < .6 else CORE if d < half * .55 + .3 else GOLD if d < half else EDGE
            px.putpixel((x, y), c + (255,))

def guard(px, y, left, right, gem=GEM, color=GOLD):
    for x in range(left, right + 1):
        px.putpixel((x, y), color + (255,)); px.putpixel((x, y + 1), (EDGE if x in (left, right) else DEEP) + (255,))
    for x in (7, 8):
        px.putpixel((x, y), gem + (255,)); px.putpixel((x, y + 1), gem + (255,))

def grip(px, top, bottom, wrap=GRIP):
    for y in range(top, bottom):
        for x in (7, 8): px.putpixel((x, y), (GOLD if (x + y) % 3 == 0 else wrap) + (255,))

def pommel(px, y, gem=GEM):
    for x in range(6, 10): px.putpixel((x, y), GOLD + (255,)); px.putpixel((x, y + 1), EDGE + (255,))
    px.putpixel((7, y + 2), gem + (255,)); px.putpixel((8, y + 2), gem + (255,))

def longsword():
    px = blank(); blade(px, 1, 46, lambda y: 1 if y < 7 else 2); guard(px, 46, 2, 13); grip(px, 48, 58); pommel(px, 58); return px

def jian():          # slim straight blade, round guard, a red tassel from the pommel
    px = blank(); blade(px, 0, 44, lambda y: .5 if y < 5 else 1.2); guard(px, 44, 5, 10, gem=JADE); grip(px, 46, 56); pommel(px, 56, gem=JADE)
    for y in range(59, 64): px.putpixel((8 + (y % 2), y), RED + (255,)); px.putpixel((7, y), RED + (255,))
    return px

def greatsword():    # broad heavy blade with a fuller, square guard
    px = blank(); blade(px, 2, 44, lambda y: 2 if y < 8 else 3.5)
    for y in range(10, 42): px.putpixel((7, y), WHITE + (255,)); px.putpixel((8, y), WHITE + (255,))
    guard(px, 44, 1, 14); guard(px, 46, 3, 12); grip(px, 48, 57); pommel(px, 57); return px

def saber():         # a curved single-edged dao, swept back toward the tip
    px = blank(); blade(px, 2, 46, lambda y: 1 if y < 8 else 1.8, centre=lambda y: 7.5 + 3.5 * ((46 - y) / 44) ** 2)
    guard(px, 46, 4, 11); grip(px, 48, 59, wrap=RED); pommel(px, 59); return px

def spear():         # a long shaft with a leaf-shaped head and a tuft
    px = blank(); blade(px, 0, 18, lambda y: 0 if y < 2 else min(2.4, (y - 1) * .45) if y < 12 else max(.5, 2.4 - (y - 12) * .4))
    for y in range(18, 21):
        for x in range(5, 11): px.putpixel((x, y), RED + (255,))
    for y in range(21, 64): px.putpixel((7, y), DEEP + (255,)); px.putpixel((8, y), (GOLD if y % 6 == 0 else GRIP) + (255,))
    return px

def flame():         # a wavy blade like a flame, with a winged guard
    px = blank(); blade(px, 1, 46, lambda y: 1 if y < 6 else 2, centre=lambda y: 7.5 + math.sin(y * .32) * 1.0)
    guard(px, 46, 1, 14)
    for x, y in ((1, 45), (14, 45), (1, 44), (14, 44)): px.putpixel((x, y), GOLD + (255,))
    grip(px, 48, 58); pommel(px, 58); return px

for v, make in enumerate((longsword, jian, greatsword, saber, spear, flame)):
    big = make().resize((64, 256), Image.NEAREST)
    a = np.array(big)[..., 3].astype(np.float32) / 255
    glow = Image.fromarray((a * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(7))
    g = np.array(glow, np.float32) / 255 * .85
    halo = np.zeros((256, 64, 4), np.float32)
    halo[..., 0], halo[..., 1], halo[..., 2], halo[..., 3] = 255, 190, 70, np.clip(g * 255, 0, 255)
    sword = Image.fromarray(halo.astype(np.uint8))
    sword.alpha_composite(big)
    atlas.alpha_composite(sword, (64 * v, 0))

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

out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/misc/sword_rain.png'
out.parent.mkdir(parents=True, exist_ok=True)
atlas.save(out)
print(out)
