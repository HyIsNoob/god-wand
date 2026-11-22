"""Author the Sword Rain atlas: a pixel-art light sword with its glow baked in, a golden ripple portal, a soft glow.
Optional tooling: Python + Pillow + numpy. Writes common/src/main/resources/assets/godwand/textures/misc/sword_rain.png (512x256 RGBA).
Regions (kept in step with SwordRainAtlas): SWORD 0,0,64,256 (tip at the top), PORTAL 64,0,192,192, GLOW 256,0,64,64."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageFilter

W, H = 512, 256
atlas = Image.new('RGBA', (W, H))

# --- the sword: 16x64 pixel art drawn 4x, tip up ---
px = Image.new('RGBA', (16, 64))
WHITE, CORE, GOLD, EDGE, DEEP, GRIP, GEM = (255, 252, 236), (255, 236, 170), (255, 204, 80), (214, 150, 40), (140, 88, 20), (96, 56, 18), (255, 110, 60)
def put(x, y, c):
    if 0 <= x < 16 and 0 <= y < 64: px.putpixel((x, y), c + (255,))
for y in range(2, 46):          # blade, a white core down a gold blade, darker edges, tapering to the tip
    half = 1 if y < 7 else 2
    for x in range(8 - half - 1, 8 + half + 1):
        d = abs(x - 7.5)
        put(x, y, WHITE if d < .6 else CORE if d < 1.6 else GOLD if d < 2.2 else EDGE)
put(7, 1, WHITE); put(8, 1, WHITE); put(7, 0, CORE)
for x in range(2, 14):           # guard with a gem
    put(x, 46, GOLD); put(x, 47, EDGE if x in (2, 13) else DEEP)
put(1, 46, EDGE); put(14, 46, EDGE); put(1, 45, GOLD); put(14, 45, GOLD)
put(7, 46, GEM); put(8, 46, GEM); put(7, 47, GEM); put(8, 47, GEM)
for y in range(48, 58):          # wrapped grip
    for x in (7, 8): put(x, y, GOLD if (y + x) % 3 == 0 else GRIP)
for x in range(6, 10):           # pommel
    put(x, 58, GOLD); put(x, 59, EDGE)
put(7, 60, GEM); put(8, 60, GEM)
big = px.resize((64, 256), Image.NEAREST)
# Soft gold glow round the blade, baked under the pixels.
a = np.array(big)[..., 3].astype(np.float32) / 255
glow = Image.fromarray((a * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(7))
g = np.array(glow, np.float32) / 255 * .85
halo = np.zeros((256, 64, 4), np.float32)
halo[..., 0], halo[..., 1], halo[..., 2], halo[..., 3] = 255, 190, 70, np.clip(g * 255, 0, 255)
sword = Image.fromarray(halo.astype(np.uint8))
sword.alpha_composite(big)
atlas.alpha_composite(sword, (0, 0))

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
atlas.alpha_composite(Image.fromarray(col.astype(np.uint8)), (64, 0))

# --- a soft glow ---
G = 64
yy, xx = np.mgrid[0:G, 0:G]
r = np.hypot(xx - G / 2 + .5, yy - G / 2 + .5) / (G / 2)
gl = np.zeros((G, G, 4), np.float32)
gl[..., 0:3] = 255
gl[..., 3] = np.clip(1 - r, 0, 1) ** 2 * 255
atlas.alpha_composite(Image.fromarray(gl.astype(np.uint8)), (256, 0))

out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/misc/sword_rain.png'
out.parent.mkdir(parents=True, exist_ok=True)
atlas.save(out)
print(out)
