"""Author the wheel's 1:1 pixel sprites. Optional tooling: Python + Pillow."""
from pathlib import Path
import math
from PIL import Image, ImageDraw

COLORS = [(139, 216, 255), (72, 152, 255), (255, 100, 54),
          (224, 62, 112), (176, 135, 89), (180, 99, 236), (255, 156, 56), (104, 214, 255),
          (90, 140, 255), (235, 198, 78),
          (255, 207, 90), (184, 240, 255)]
N = len(COLORS)



def drill(base, ridge, groove):
    im = Image.new('RGBA', (24, 24))
    # One constant-pitch helix on a tapered cone, shared by both drill icons.
    for z in range(19):
        radius = 7.5 * (1 - z / 18)
        for x in range(4, 21):
            if abs(x - 12) > radius:
                continue
            side = (x - 12) / radius if radius else 0
            phase = (z / 6 + math.asin(side) / math.pi) % 1
            color = ridge if phase < .25 else groove if phase < .43 else base
            shade = 1.08 - (side + 1) * .17
            im.putpixel((x, z + 4), tuple(min(255, round(c * shade)) for c in color) + (255,))
    return im


def icon(mode):
    im = Image.new('RGBA', (24, 24))
    d = ImageDraw.Draw(im)
    color = COLORS[mode]
    dark = tuple(c // 3 for c in color)
    light = tuple(min(255, c // 2 + 125) for c in color)
    # A few separated motes, with hard pixel edges rather than a blur.
    if mode != 5:
        for x, y in [(3, 4), (20, 7), (4, 19), (18, 20)]:
            d.point((x, y), fill=dark)
    if mode == 0:  # A player enclosed by a pale-blue protective sphere.
        d.ellipse((2, 1, 21, 22), outline=color)
        d.arc((4, 1, 19, 22), 200, 290, fill=light, width=2)
        d.rectangle((10, 5, 13, 8), fill=(214, 237, 249))
        d.rectangle((9, 10, 14, 15), fill=(107, 168, 207))
        d.rectangle((7, 10, 8, 15), fill=light)
        d.rectangle((15, 10, 16, 15), fill=light)
        d.rectangle((9, 16, 11, 19), fill=(90, 124, 166))
        d.rectangle((13, 16, 14, 19), fill=(90, 124, 166))
        d.arc((2, 15, 21, 22), 0, 180, fill=light)
    elif mode == 1:  # White energy core radiating out into blue, without a wet highlight.
        d.ellipse((2, 2, 21, 21), fill=(22, 65, 157))
        d.ellipse((3, 3, 20, 20), fill=(36, 105, 234))
        d.ellipse((5, 5, 18, 18), fill=(53, 157, 255))
        d.ellipse((7, 7, 16, 16), fill=(120, 209, 255))
        d.ellipse((9, 9, 14, 14), fill=(213, 246, 255))
        d.rectangle((10, 10, 13, 13), fill=(255, 255, 255))
        d.line((11, 5, 11, 8), fill=(191, 237, 255))
        d.line((15, 12, 18, 12), fill=(169, 225, 255))
        d.line((5, 14, 8, 13), fill=(169, 225, 255))
        d.line([(0, 17), (2, 15)], fill=color)
        d.line([(21, 5), (23, 3)], fill=(99, 190, 255))
    elif mode == 2:  # Red-hot spiral drill pointing down.
        d.polygon([(6, 5), (7, 0), (10, 4), (15, 1), (17, 5)], fill=(255, 83, 37))
        im.alpha_composite(drill((235, 65, 30), (255, 197, 78), (116, 28, 22)))
        d.point((3, 14), fill=color)
        d.point((20, 11), fill=(255, 193, 73))
    elif mode == 3:  # Black hole with a deep red-pink accretion rim.
        d.ellipse((2, 2, 21, 21), fill=(72, 15, 43))
        d.ellipse((4, 3, 19, 20), fill=(13, 6, 16), outline=color, width=2)
        d.arc((4, 3, 19, 20), 195, 310, fill=(255, 114, 164))
        d.line([(0, 16), (6, 13), (16, 10), (23, 7)], fill=(165, 30, 73), width=3)
        d.line([(1, 15), (7, 12), (17, 9), (22, 7)], fill=(244, 73, 130))
        d.ellipse((8, 6, 16, 15), fill=(7, 5, 11))
        d.line([(4, 17), (11, 16), (18, 13), (23, 10)], fill=(202, 43, 103))
    elif mode == 4:  # Horizontal drill made of ordinary brown earth.
        d.line((0, 5, 5, 5), fill=(245, 218, 165))
        d.line((1, 11, 5, 11), fill=(255, 237, 196))
        d.line((0, 18, 5, 18), fill=(222, 185, 129))
        im.alpha_composite(drill((176, 135, 89), (239, 205, 151), (103, 72, 48)).transpose(Image.Transpose.ROTATE_90))
        d.point((1, 14), fill=(185, 142, 94))
    elif mode == 5:  # Purple atom: three orbital paths, electrons and a bright nucleus.
        d.ellipse((7, 7, 16, 16), fill=(50, 25, 76))
        for tilt, paint in [(0, (145, 78, 199)), (math.pi / 3, (211, 153, 255)), (-math.pi / 3, (176, 103, 235))]:
            points = []
            for i in range(65):
                angle = math.tau * i / 64
                x, y = 10 * math.cos(angle), 4 * math.sin(angle)
                points.append((round(11.5 + x * math.cos(tilt) - y * math.sin(tilt)),
                               round(11.5 + x * math.sin(tilt) + y * math.cos(tilt))))
            d.line(points, fill=paint)
        d.ellipse((9, 9, 14, 14), fill=(171, 86, 226))
        d.ellipse((10, 10, 13, 13), fill=(237, 199, 255))
        d.rectangle((11, 10, 12, 11), fill=(255, 237, 255))
        for x, y in [(21, 11), (7, 3), (6, 19)]:
            d.rectangle((x, y, x + 1, y + 1), fill=(225, 182, 255))
    elif mode == 6:  # A single flaming arrow: flame streams back along the shaft from a white-hot head.
        # Shaft with fletching, visible past the flame.
        d.line([(3,20),(16,7)],fill=(150,82,40),width=2)
        d.line([(4,20),(16,8)],fill=(255,226,150))
        d.polygon([(1,19),(4,18),(3,22)],fill=(235,66,15))
        d.polygon([(3,16),(6,17),(4,20)],fill=(255,140,40))
        d.polygon([(5,21),(5,18),(8,19)],fill=(196,44,14))
        # Flame wrapped round the front of the shaft, its tongues licking back (outer red, orange, yellow core).
        d.polygon([(18,4),(10,8),(6,10),(9,11),(6,14),(10,13),(9,16),(13,13),(19,7)],fill=(196,44,14))
        d.polygon([(18,5),(12,8),(9,10),(11,11),(9,13),(12,12),(12,14),(15,11),(18,7)],fill=(255,106,28))
        d.polygon([(17,6),(13,9),(12,11),(15,9),(17,7)],fill=(255,196,70))
        # Barbed broadhead, white-hot at the core.
        d.polygon([(23,0),(14,3),(17,5),(18,6),(20,9)],fill=(120,40,16))
        d.polygon([(22,1),(16,3),(18,5),(20,7)],fill=(255,150,40))
        d.polygon([(21,2),(18,3),(20,5)],fill=(255,246,214))
        for x,y in [(3,11),(8,21),(13,18),(22,11)]: d.point((x,y),fill=(255,223,108))
    elif mode == 8:  # Blue / Red (owner, 2026-11-20): one violet sphere in the middle, glowing from within.
        def put(x, y, c):
            if 0 <= x < 24 and 0 <= y < 24: im.putpixel((x, y), c + (255,))
        ramp = [(34, 8, 70), (70, 18, 140), (120, 40, 215), (170, 90, 255), (220, 170, 255), (255, 240, 255)]
        R = 9.5
        for y in range(24):
            for x in range(24):
                dx, dy = (x + .5 - 12) / R, (y + .5 - 12) / R
                rr = dx * dx + dy * dy
                if rr > 1:
                    # A thin violet haze just outside the rim.
                    if rr < 1.25: put(x, y, (52, 14, 96))
                    continue
                nz = math.sqrt(1 - rr)
                # Glowing from the core outward, a little light from the upper left, darker at the rim.
                v = .55 * (1 - math.sqrt(rr)) + .35 * nz + .2 * max(0, -dx * .6 - dy * .7)
                put(x, y, ramp[max(0, min(5, int(v * 6.4)))])
        for x, y in [(8, 7), (9, 7), (8, 8)]: put(x, y, (255, 240, 255))
        for x, y in [(2, 4), (21, 3), (3, 20), (20, 21), (22, 12)]: put(x, y, (190, 120, 255))
    elif mode == 9:  # Block Dominion: golden-rimmed monolithic cube surrounded by orbiting mini blocks.
        gold, gold_l, gold_d = (235, 198, 78), (255, 238, 168), (146, 110, 34)
        stone_top, stone_l, stone_r = (176, 170, 162), (118, 114, 118), (74, 72, 82)
        # Orbiting halo ring behind the cube
        d.ellipse((1, 4, 22, 20), outline=gold_d)
        d.arc((1, 4, 22, 20), 200, 345, fill=gold)
        # Isometric central block (top diamond, left face, right face)
        d.polygon([(12, 5), (18, 8), (12, 11), (6, 8)], fill=stone_top)
        d.polygon([(6, 8), (12, 11), (12, 18), (6, 15)], fill=stone_l)
        d.polygon([(18, 8), (12, 11), (12, 18), (18, 15)], fill=stone_r)
        # Crisp golden bevel edges
        d.line([(12, 5), (18, 8), (18, 15), (12, 18), (6, 15), (6, 8), (12, 5)], fill=gold)
        d.line([(6, 8), (12, 11), (18, 8)], fill=gold_l)
        d.line([(12, 11), (12, 18)], fill=gold_l)
        # Four smaller orbiting pixel blocks around the halo
        for bx, by in [(2, 9), (19, 6), (19, 15), (3, 16)]:
            d.rectangle((bx, by, bx + 2, by + 2), fill=stone_l, outline=gold)
            d.point((bx, by), fill=gold_l)
    elif mode == 10:  # Sword Rain: one gold sword point-down in front of a fan of thin light swords falling the same way.
        def put(x, y, c):
            if 0 <= x < 24 and 0 <= y < 24: im.putpixel((x, y), c + (255,))
        core, gold, deep, glow = (255, 244, 210), (255, 207, 90), (150, 96, 24), (120, 84, 30)
        # The light swords behind: diagonal, point down-left, a white edge on a gold blade, a short guard.
        for ox, oy in [(-7, -3), (6, -6), (-2, 6)]:
            for i in range(9):
                x, y = 17 + ox - i, 3 + oy + i
                put(x, y, gold if i else core); put(x + 1, y, glow)
            put(17 + ox + 1, 3 + oy - 1, gold); put(17 + ox - 1, 3 + oy + 1, deep)
        # The main sword, upright and point down: pommel, grip, wide guard, blade with a white fuller, tip.
        put(11, 1, gold); put(12, 1, gold)
        for y in range(2, 5): put(11, y, deep); put(12, y, deep)
        for x in range(7, 17): put(x, 5, gold)
        put(7, 6, deep); put(16, 6, deep)
        for y in range(6, 19):
            put(10, y, gold); put(11, y, core); put(12, y, core); put(13, y, gold)
        for y, xs in [(19, (11, 12)), (20, (11, 12)), (21, (11,))]:
            for x in xs: put(x, y, core if y < 21 else gold)
        for x, y in [(9, 22), (14, 22), (11, 23), (12, 23)]: put(x, y, glow)
    elif mode == 11:  # Ice Domain: a six-armed crystal snowflake, pale cyan with a white core.
        def put(x, y, c):
            if 0 <= x < 24 and 0 <= y < 24: im.putpixel((x, y), c + (255,))
        def seg_dist(px, py, ax, ay, bx, by):
            vx, vy = bx - ax, by - ay
            t = max(0.0, min(1.0, ((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy + 1e-9)))
            return math.hypot(px - (ax + vx * t), py - (ay + vy * t))
        white, pale, cyan, deep, halo = (255, 255, 255), (218, 248, 255), (142, 222, 255), (64, 148, 204), (36, 86, 132)
        cx, cy = 11.5, 11.5
        arms, barbs, web = [], [], []
        for k in range(6):
            a = -math.pi / 2 + k * math.pi / 3
            ca, sa = math.cos(a), math.sin(a)
            arms.append((cx, cy, cx + ca * 10.2, cy + sa * 10.2))
            bx, by = cx + ca * 5.6, cy + sa * 5.6
            for side in (-1, 1):
                ba = a + side * math.pi / 3
                barbs.append((bx, by, bx + math.cos(ba) * 3.4, by + math.sin(ba) * 3.4))
            a2 = a + math.pi / 3
            web.append((cx + ca * 4.0, cy + sa * 4.0, cx + math.cos(a2) * 4.0, cy + math.sin(a2) * 4.0))
        for y in range(24):
            for x in range(24):
                px, py = x + 0.0, y + 0.0
                r = math.hypot(px - cx, py - cy)
                da = min(seg_dist(px, py, *s) for s in arms)
                db = min(seg_dist(px, py, *s) for s in barbs)
                dw = min(seg_dist(px, py, *s) for s in web)
                if r <= 2.1:
                    put(x, y, white)
                elif r <= 3.1 and da <= 1.2:
                    put(x, y, pale)
                elif da <= 0.62:
                    put(x, y, white if r < 4.5 or r > 8.6 else pale)
                elif db <= 0.58:
                    put(x, y, pale if r > 7.4 else cyan)
                elif dw <= 0.55:
                    put(x, y, cyan)
                elif da <= 1.15 or db <= 1.05:
                    put(x, y, deep)
        for x, y in [(2, 3), (21, 3), (2, 20), (21, 20)]:
            put(x, y, halo)
    else:  # Silent Gate: the winged gate of heaven, its doorway white (owner, 2026-11-15: "just the gate with wings").
        def put(x, y, c):
            if 0 <= x < 24 and 0 <= y < 24: im.putpixel((x, y), c + (255,))
        ring, pale, white, halo = (104, 214, 255), (214, 245, 255), (255, 255, 255), (40, 96, 150)
        stone, stone_d, stone_l, gold = (126, 150, 176), (62, 80, 106), (186, 206, 226), (255, 214, 130)
        # The left wing, spread low and level beside the gate, its tip drooping (owner, 2026-11-15: raised tips read as horns); mirrored for the right.
        # W leading edge, P feathers, C seams and tips.
        wing = ["...WWWW", ".WWPPPP", "WPPPPPP", "PPCPCPP", "PC.C.CP", "C..C..C"]
        paint = {'W': white, 'P': pale, 'C': ring}
        for y, row in enumerate(wing):
            for x, ch in enumerate(row):
                if ch in paint: put(x, y + 9, paint[ch]); put(23 - x, y + 9, paint[ch])
        # The gate in front: a lintel with gold studs, pillars lit on their inner edge, the doorway white with a glowing rim, a step.
        top = 5  # a tall gate, its wings spread level from the top of its pillars
        for x in range(6, 18): put(x, top, stone_l); put(x, top + 1, stone); put(x, 22, stone_l); put(x, 23, stone_d)
        for x in (6, 11, 12, 17): put(x, top, gold)
        for y in range(top + 2, 22):
            put(7, y, stone_d); put(8, y, stone); put(15, y, stone); put(16, y, stone_d)
            for x in range(9, 15):
                if y == top + 2 and x in (9, 14): put(x, y, stone); continue
                put(x, y, ring if x in (9, 14) else pale if x in (10, 13) or y == top + 2 else white)
        for x in (3, 4, 19, 20): put(x, 23, ring)
        for x, y in [(1, 23), (22, 23)]: put(x, y, halo)
    return im


def build():
    atlas = Image.new('RGBA', (N * 40, 120))
    for mode in range(len(COLORS)):
        for state in range(3):
            tile = Image.new('RGBA', (40, 40))
            d = ImageDraw.Draw(tile)
            edge = [(3, 0), (36, 0), (39, 3), (39, 36), (36, 39), (3, 39), (0, 36), (0, 3)]
            d.polygon(edge, fill=(27, 25, 30))
            d.line(edge + [edge[0]], fill=(12, 11, 15))
            trims = [
                [(110, 161, 190), (169, 221, 246), (228, 246, 255)],
                [(46, 102, 181), (71, 149, 237), (147, 211, 255)],
                [(177, 84, 37), (239, 137, 57), (255, 204, 128)],
                [(139, 41, 99), (206, 63, 135), (248, 145, 207)],
                [(113, 108, 117), (210, 164, 80), (236, 222, 179)],
                [(132, 63, 185), (184, 90, 237), (211, 142, 255)],
                [(179, 76, 28), (242, 137, 37), (255, 217, 144)],
                [(61, 134, 190), (104, 214, 255), (214, 245, 255)],
                [(52, 78, 170), (90, 140, 255), (255, 120, 110)],
                [(152, 118, 42), (235, 198, 78), (255, 238, 168)],
                [(150, 104, 28), (255, 207, 90), (255, 244, 210)],
                [(78, 156, 202), (156, 228, 255), (235, 252, 255)],
            ]
            trim = trims[mode][state]
            d.rectangle((2, 2, 37, 37), outline=trim, width=2)
            highlight = (163, 153, 160) if state == 0 else (255, 237, 176)
            if mode < 4:
                highlight = tuple(min(255, c + 40) for c in trim)
            elif mode == 5:
                highlight = (187, 124, 225) if state == 0 else (224, 180, 255)
            d.line([(4, 4), (35, 4), (35, 5)], fill=highlight)
            d.line([(4, 35), (35, 35), (35, 6)], fill=(50, 44, 55))
            d.rectangle((5, 5, 34, 34), fill=(22 + state * 3, 19 + state * 2, 28 + state * 4))
            for x, y in [(7, 2), (28, 3), (36, 11), (2, 25), (12, 36), (30, 36)]:
                d.point((x, y), fill=(61, 56, 65))
            color = COLORS[mode]
            for x, y in [(4, 4), (33, 4), (4, 33), (33, 33)]:
                d.rectangle((x, y, x + 2, y + 2), fill=color)
                d.point((x, y), fill=tuple(min(255, c + 45) for c in color))
            if mode == 8:  # Its frame half blue, half red (owner, 2026-11-20); the dark ground like the others.
                blue_trim = [(46, 102, 181), (71, 149, 237), (147, 211, 255)][state]
                red_trim = [(150, 40, 46), (225, 60, 64), (255, 150, 150)][state]
                for y in range(40):
                    for x in range(40):
                        inner = 4 <= x <= 35 and 4 <= y <= 35
                        if inner or tile.getpixel((x, y))[3] == 0:
                            continue
                        r, g, b_, a_ = tile.getpixel((x, y))
                        if (r, g, b_) in ((27, 25, 30), (12, 11, 15)):
                            continue
                        c = blue_trim if x < 20 else red_trim
                        tile.putpixel((x, y), c + (255,))
                for x0, y0 in [(4, 4), (33, 4), (4, 33), (33, 33)]:
                    c = (90, 140, 255) if x0 < 20 else (255, 80, 80)
                    d.rectangle((x0, y0, x0 + 2, y0 + 2), fill=c)
                    d.point((x0, y0), fill=tuple(min(255, v + 45) for v in c))
            tile.alpha_composite(icon(mode), (8, 8))
            atlas.alpha_composite(tile, (mode * 40, state * 40))
    assert atlas.size == (N * 40, 120)
    out = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/godwand/textures/gui/skill_wheel.png'
    out.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out)
    print(out)
    if '--sectors' not in __import__('sys').argv:
        return
    sectors_n = 10  # Wheel is paginated at 10 fixed sectors per page regardless of total skills.
    sectors = Image.new('RGBA', ((sectors_n + 1) * 224, 224))
    sector_pen = ImageDraw.Draw(sectors)
    for y in range(-112, 112, 2):
        for x in range(-112, 112, 2):
            radius = math.hypot(x + 1, y + 1)
            if not 48 <= radius <= 112:
                continue
            angle = math.atan2(y + 1, x + 1) + math.pi / 2
            slot = math.floor(angle / (math.tau / sectors_n) + .5) % sectors_n
            if abs(math.remainder(angle - slot * math.tau / sectors_n, math.tau)) > math.pi / sectors_n - .025:
                continue
            idle = (18, 17, 20, 64)
            hover = (96, 87, 76, 105)
            for column, paint in [(sectors_n, idle), (slot, hover)]:
                sector_pen.rectangle((column * 224 + x + 112, y + 112,
                                                   column * 224 + x + 113, y + 113), fill=paint)
    sectors.save(out.with_name('skill_sectors.png'))


if __name__ == '__main__':
    build()
