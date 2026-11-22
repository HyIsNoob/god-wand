"""Author the 開天 impact-frame stamp of Sword Rain as brush calligraphy, from hand-placed stroke paths (no font file).
Optional tooling: Python + Pillow + numpy. Writes common/src/main/resources/assets/godwand/textures/gui/kaitian.png (512x256 RGBA)."""
from pathlib import Path
import math
import random
import numpy as np
from PIL import Image, ImageFilter

S = 2                      # supersampling
W, H = 512 * S, 256 * S
# Strokes per character on a 0..100 grid: points (x, y, pressure). Order and direction follow the brush.
KAI = [  # 開: the gate radical 門 with 开 inside
    [(13, 10, .9), (13, 50, 1.0), (13, 93, .8)],
    [(13, 10, .7), (40, 9, .8), (41, 11, .9), (41, 36, .8)],
    [(15, 23, .5), (39, 23, .6)],
    [(15, 35, .55), (39, 35, .65)],
    [(59, 10, .7), (87, 9, .85), (88, 12, 1.0), (88, 60, .95), (87, 90, .8), (80, 85, .5)],
    [(59, 11, .8), (59, 36, .7)],
    [(61, 23, .5), (86, 23, .6)],
    [(61, 35, .55), (86, 35, .65)],
    [(29, 51, .7), (71, 50, .9)],
    [(24, 67, .7), (76, 66, 1.0)],
    [(43, 51, .8), (43, 70, .9), (38, 81, .7), (31, 89, .35)],
    [(58, 51, .8), (58, 75, .95), (58, 91, .7)],
]
TIAN = [  # 天
    [(22, 22, .7), (50, 21, .8), (78, 20, .95)],
    [(12, 45, .75), (50, 43, .9), (88, 42, 1.05)],
    [(50, 21, .9), (50, 32, 1.0), (49, 46, 1.0), (41, 62, .85), (28, 78, .6), (12, 91, .3)],
    [(52, 49, .5), (61, 61, .75), (72, 74, 1.0), (84, 84, 1.25), (93, 88, .6)],
]


def catmull(points, step=.12):
    pts = [points[0]] + points + [points[-1]]
    out = []
    for i in range(1, len(pts) - 2):
        p0, p1, p2, p3 = pts[i - 1], pts[i], pts[i + 1], pts[i + 2]
        n = max(8, int(math.hypot(p2[0] - p1[0], p2[1] - p1[1]) / step))
        for k in range(n):
            t = k / n
            out.append(tuple(.5 * ((2 * p1[j]) + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t * t
                                   + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t * t * t) for j in range(3)))
    out.append(points[-1])
    return out


def stroke(mask, pts, ox, oy, scale, rng):
    path = catmull(pts)
    total = len(path)
    radius = 10 * S
    # Bristles: each is a thread offset across the brush; it lifts off (dry brush, 飞白) toward the end of a fast stroke.
    bristles = [(rng.uniform(-1, 1), rng.uniform(.55, 1.0), rng.uniform(.55, .98)) for _ in range(46)]
    yy, xx = np.mgrid[0:H, 0:W]
    for i, (x, y, p) in enumerate(path):
        cx, cy = ox + x * scale, oy + y * scale
        nx, ny = path[min(i + 1, total - 1)][0] - path[max(i - 1, 0)][0], path[min(i + 1, total - 1)][1] - path[max(i - 1, 0)][1]
        ln = math.hypot(nx, ny) or 1
        px, py = -ny / ln, nx / ln
        r = radius * p * (1.35 if i < 4 else 1)   # the brush presses in at the start
        u = i / total
        for off, ink, life in bristles:
            if u > life and rng.random() < .97:
                continue
            bx, by = cx + px * off * r, cy + py * off * r
            br = max(1.2 * S, r * .26)
            x0, x1, y0, y1 = int(bx - br) - 1, int(bx + br) + 2, int(by - br) - 1, int(by + br) + 2
            sub = (slice(max(0, y0), min(H, y1)), slice(max(0, x0), min(W, x1)))
            d = np.hypot(xx[sub] - bx, yy[sub] - by)
            mask[sub] = np.maximum(mask[sub], np.clip((br - d) / (1.2 * S), 0, 1) * ink)


def build():
    rng = random.Random(7)
    mask = np.zeros((H, W), np.float32)
    scale = 2.3 * S
    for strokes, ox in ((KAI, 22 * S), (TIAN, 266 * S)):
        for s in strokes:
            stroke(mask, s, ox, 12 * S, scale, rng)
    m = Image.fromarray((np.clip(mask, 0, 1) * 255).astype(np.uint8))
    m = m.filter(ImageFilter.GaussianBlur(.6 * S))
    outline = m.filter(ImageFilter.MaxFilter(11)).filter(ImageFilter.GaussianBlur(1.2 * S))
    shadow = m.filter(ImageFilter.MaxFilter(15)).filter(ImageFilter.GaussianBlur(3 * S))
    out = np.zeros((H, W, 4), np.float32)
    def over(rgb, alpha):
        a = alpha[..., None]
        out[..., :3] = out[..., :3] * (1 - a) + np.array(rgb, np.float32)[None, None, :] * a
        out[..., 3] = out[..., 3] + alpha * (1 - out[..., 3])
    sa = np.array(shadow, np.float32) / 255
    sh = np.zeros_like(sa); dx, dy = 12 * S, 14 * S
    sh[dy:, dx:] = sa[:-dy, :-dx]
    over((0, 0, 0), sh * .9)
    over((20, 12, 4), np.array(outline, np.float32) / 255)
    fill = np.array(m, np.float32) / 255
    t = np.linspace(0, 1, H)[:, None]
    gold = np.stack([np.interp(t, [0, .45, 1], [255, 255, 184]), np.interp(t, [0, .45, 1], [246, 207, 116]),
                     np.interp(t, [0, .45, 1], [214, 90, 15])], -1)[:, 0, :]
    grain = 1 - .12 * np.random.default_rng(3).random((H, W))
    layer = gold[:, None, :] * grain[..., None]
    a = fill[..., None]
    out[..., :3] = out[..., :3] * (1 - a) + layer * a
    out[..., 3] = out[..., 3] + fill * (1 - out[..., 3])
    img = Image.fromarray(np.dstack([np.clip(out[..., :3], 0, 255), np.clip(out[..., 3:] * 255, 0, 255)]).astype(np.uint8))
    img = img.resize((W // S, H // S), Image.LANCZOS)
    dest = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/gui/kaitian.png'
    img.save(dest)
    print(dest)


if __name__ == '__main__':
    build()
