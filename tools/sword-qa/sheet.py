"""Contact sheets of a Sword Rain QA run, one per act. Usage: python tools/sword-qa/sheet.py <run dir> <out prefix> [every]
Frames b-NNN (build), c-NNN (attack and 開天); each tile is labelled with its tick. Needs Pillow."""
import os, sys
from PIL import Image, ImageDraw

d, out = sys.argv[1], sys.argv[2]
every = int(sys.argv[3]) if len(sys.argv) > 3 else 1
for prefix, lo, hi in (('b-', 0, 360), ('c-', 0, 200), ('c-', 200, 400)):
    names = sorted(f for f in os.listdir(d) if f.startswith(prefix) and lo <= int(f[2:5]) < hi)[::every]
    if not names: continue
    tw, cols = 320, 6
    first = Image.open(os.path.join(d, names[0])); th = int(first.height * tw / first.width)
    sheet = Image.new('RGB', (tw * cols, th * ((len(names) + cols - 1) // cols)))
    pen = ImageDraw.Draw(sheet)
    for i, n in enumerate(names):
        x, y = (i % cols) * tw, (i // cols) * th
        sheet.paste(Image.open(os.path.join(d, n)).convert('RGB').resize((tw, th)), (x, y))
        pen.rectangle((x, y, x + 46, y + 14), fill=(0, 0, 0)); pen.text((x + 3, y + 2), n[:5], fill=(255, 220, 120))
    path = f'{out}-{prefix[0]}{lo:03d}.png'; sheet.save(path); print(path, len(names))
