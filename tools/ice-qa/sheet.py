"""Contact sheets for an Ice Domain QA run. Usage: python tools/ice-qa/sheet.py <run dir> <out prefix>"""
import os, sys
from PIL import Image, ImageDraw

d, out = sys.argv[1], sys.argv[2]
for prefix, label in (('a-', 'cutscene'), ('d-', 'domain'), ('e-', 'dive')):
    names = sorted(f for f in os.listdir(d) if f.startswith(prefix) and f.endswith('.png'))
    if not names:
        continue
    tw, cols = 384, 4
    first = Image.open(os.path.join(d, names[0]))
    th = int(first.height * tw / first.width)
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new('RGB', (tw * cols, th * rows), (12, 16, 24))
    pen = ImageDraw.Draw(sheet)
    for i, n in enumerate(names):
        x, y = (i % cols) * tw, (i // cols) * th
        sheet.paste(Image.open(os.path.join(d, n)).convert('RGB').resize((tw, th)), (x, y))
        pen.rectangle((x, y, x + 76, y + 16), fill=(0, 0, 0))
        pen.text((x + 4, y + 3), n[:-4], fill=(170, 238, 255))
    path = f'{out}-{label}.png'
    sheet.save(path)
    print(path, len(names))
