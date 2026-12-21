# -*- coding: utf-8 -*-
"""候选展开页（2×5）布局示意：240dp 宽，行高按 buildCandLayout 计算。"""
from PIL import Image, ImageDraw, ImageFont
import glob

S = 3
W = 240
FUNC = 24
ROWS = [(3, 2), (1, 2), (2, 3), (1, 1), (0, 0)]
COLS_, ROWS_ = 2, 5
body_top = 24
body_h = 180
cell_h = body_h / ROWS_
H = body_top + body_h + FUNC
BG1, BG2 = (18, 21, 26), (12, 14, 18)
KEY = (44, 48, 56)
TXT = (238, 241, 247)
SUB = (140, 148, 162)

cjk = None
for p in ["/usr/share/fonts/truetype/arphic/uming.ttc",
          "/usr/share/fonts/truetype/droid/DroidSansFallbackFull.ttf"] + glob.glob(
        "/usr/share/fonts/**/*.ttf", recursive=True):
    try:
        ImageFont.truetype(p, 12)
        cjk = p
        break
    except Exception:
        continue

img = Image.new("RGB", (W * S, H * S), BG2)
d = ImageDraw.Draw(img)
for y in range(H * S):
    t = y / float(H * S)
    d.line([(0, y), (W * S, y)], fill=(int(BG1[0] + (BG2[0] - BG1[0]) * t),
                                        int(BG1[1] + (BG2[1] - BG1[1]) * t),
                                        int(BG1[2] + (BG2[2] - BG1[2]) * t)))

words = [["加速度", "减速度"], ["加深", "减少"], ["加油", "价钱"], ["家具", "假期"], ["加入", "既然"]]
font = ImageFont.truetype(cjk, int(15 * S))
for r in range(ROWS_):
    for c in range(COLS_):
        x0 = c * (W / 2) + 3
        y0 = body_top + r * cell_h + 2
        x1 = (c + 1) * (W / 2) - 3
        y1 = body_top + (r + 1) * cell_h - 2
        d.rounded_rectangle([x0 * S, y0 * S, x1 * S, y1 * S], radius=4 * S, fill=KEY)
        t = words[r][c]
        tw = d.textlength(t, font=font) / S
        d.text(((x0 + x1) / 2 * S - tw * S / 2, (y0 + y1) / 2 * S - 8 * S), t, font=font, fill=TXT)

fw = W / 4
f2 = ImageFont.truetype(cjk, int(12 * S))
for i in range(4):
    x0, y0 = i * fw, H - FUNC
    d.rounded_rectangle([x0 * S + 2 * S, y0 * S + 2 * S, (x0 + fw) * S - 2 * S, H * S - 2 * S],
                        radius=3 * S, fill=KEY)
    cx, cy = x0 + fw / 2, y0 + FUNC / 2
    if i == 0:
        d.line([(cx + 2) * S, (cy - 4) * S, (cx - 2) * S, cy * S], fill=SUB, width=2 * S)
        d.line([(cx - 2) * S, cy * S, (cx + 2) * S, (cy + 4) * S], fill=SUB, width=2 * S)
    elif i == 1:
        d.line([(cx - 2) * S, (cy - 4) * S, (cx + 2) * S, cy * S], fill=SUB, width=2 * S)
        d.line([(cx + 2) * S, cy * S, (cx - 2) * S, (cy + 4) * S], fill=SUB, width=2 * S)
    elif i == 2:
        tw = d.textlength("ABC", font=f2) / S
        d.text((cx * S - tw * S / 2, cy * S - 6 * S), "ABC", font=f2, fill=SUB)
    else:
        d.line([(cx - 4) * S, (cy - 3) * S, (cx + 3) * S, (cy - 3) * S], fill=SUB, width=2 * S)
        d.line([(cx - 4) * S, (cy - 3) * S, (cx - 4) * S, (cy + 1) * S], fill=SUB, width=2 * S)
        d.line([(cx + 3) * S, (cy - 3) * S, (cx + 3) * S, (cy + 1) * S], fill=SUB, width=2 * S)
        d.line([(cx - 2) * S, (cy + 3) * S, (cx + 2) * S, (cy + 3) * S], fill=SUB, width=2 * S)

img = img.resize((W * 2, H * 2), Image.LANCZOS)
out = "/home/user/Doubao/chats/38413045616944421/WatchIME/build/cand_grid_preview.png"
img.save(out)
print(out, img.size)
