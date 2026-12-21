# -*- coding: utf-8 -*-
"""按 SettingsActivity 的实际尺寸（dp）绘制设置页布局预览，用于视觉自检。

尺寸取自代码：list 边距 8dp、卡片圆角 14dp、行内边距 7dp、图标 22dp、
标题 11.5sp、副标题 8sp、箭头 14dp、分割线左缩进 38dp。
"""
from PIL import Image, ImageDraw, ImageFont
import glob

S = 3
BG = (16, 19, 23)
CARD = (26, 30, 37)
TXT = (233, 238, 246)
BIG = (243, 246, 250)
SUB = (121, 129, 143)
DIM = (78, 86, 101)
ICON = (154, 164, 180)
ARROW = (107, 114, 128)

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


def f(size):
    return ImageFont.truetype(cjk, int(size * S + 0.5))


GROUPS = [
    [("LANG", "语言与输入方式", "中文（拼音） · 可下载更多语言包"),
     ("THEME", "主题", "晨雾白 · 可下载更多"),
     ("TUNE", "偏好设置", "大小 100% · 高度 标准 · 振动 开"),
     ("CHECK", "文字纠正", "繁体 关 · 生僻字 开 · 联想 开"),
     ("FONT", "字体", "系统默认 · 可下载/导入字体")],
    [("BOOK", "词典", "用户词 0 条 · 在线 40 个词库包"),
     ("CLIP", "剪贴板", "最多 50 条 · 自动保存 开"),
     ("EMOJI", "表情符号", "9 组 · 可搜索 · 顶栏表情键直接呼出")],
    [("ADV", "高级", "下载诊断 · 检查更新 · 启用输入法"),
     ("INFO", "关于", "v1.4.1 · 纯本地引擎 · 无广告")],
]

ROW_H = 39
W = 240
head_h = 38 + 8 + 26 + 6  # 头部栏 + 大标题 + 副标题
total_h = head_h + sum(6 + ROW_H * len(g) for g in GROUPS) + 26
img = Image.new("RGB", (W * S, total_h * S), BG)
d = ImageDraw.Draw(img)

# 头部
d.line([(10 * S, 19 * S), (24 * S, 19 * S)], fill=ARROW, width=2 * S)
d.line([(10 * S, 19 * S), (17 * S, 13 * S)], fill=ARROW, width=2 * S)
d.line([(10 * S, 19 * S), (17 * S, 25 * S)], fill=ARROW, width=2 * S)
d.text((30 * S, 11 * S), "设置", font=f(14), fill=TXT)
d.text((W - 32) * S, int(13 * S), None) if False else None
d.text(((W - 34) * S, 13 * S), "v1.4.1", font=f(8), fill=DIM)

y = 38 + 8
d.text((14 * S, y * S), "腕语输入法", font=f(21), fill=BIG)
y += 26
d.text((14 * S, y * S), "26 键拼音 · 全拼/简拼 · 繁简 · 表情 · 剪贴板", font=f(8), fill=SUB)
y += 6


def glyph(kind, cx, cy, r=7):
    if kind == "FONT":
        d.text((cx * S - 5 * S, cy * S - 7 * S), "A", font=f(11), fill=ICON)
        return
    d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], outline=ICON, width=S)
    if kind == "CHECK":
        d.line([(cx - 4) * S, cy * S, (cx - 1) * S, (cy + 3) * S], fill=ICON, width=S)
        d.line([(cx - 1) * S, (cy + 3) * S, (cx + 4) * S, (cy - 3) * S], fill=ICON, width=S)
    elif kind == "BOOK":
        d.line([(cx - 3) * S, (cy - 4) * S, (cx - 3) * S, (cy + 4) * S], fill=ICON, width=S)
        d.line([(cx + 3) * S, (cy - 4) * S, (cx + 3) * S, (cy + 4) * S], fill=ICON, width=S)
        d.line([(cx - 3) * S, cy * S, (cx + 3) * S, cy * S], fill=ICON, width=S)
    elif kind == "EMOJI":
        d.arc([(cx - 4) * S, (cy - 1) * S, (cx + 4) * S, (cy + 5) * S], 20, 160, fill=ICON, width=S)
        d.ellipse([(cx - 3) * S, (cy - 4) * S, (cx - 2) * S, (cy - 3) * S], fill=ICON)
        d.ellipse([(cx + 2) * S, (cy - 4) * S, (cx + 3) * S, (cy - 3) * S], fill=ICON)
    elif kind == "ADV":
        for dy in (-4, 0, 4):
            d.line([(cx - 5) * S, (cy + dy) * S, (cx + 5) * S, (cy + dy) * S], fill=ICON, width=S)
    elif kind == "THEME":
        for i, a in enumerate((0, 72, 144, 216, 288)):
            import math
            px = cx + 3.5 * math.cos(math.radians(a))
            py = cy + 3.5 * math.sin(math.radians(a))
            d.ellipse([(px - 0.8) * S, (py - 0.8) * S, (px + 0.8) * S, (py + 0.8) * S], fill=ICON)
    elif kind == "TUNE":
        for a in range(0, 360, 45):
            import math
            d.line([(cx + 5 * math.cos(math.radians(a))) * S, (cy + 5 * math.sin(math.radians(a))) * S,
                    (cx + 7 * math.cos(math.radians(a))) * S, (cy + 7 * math.sin(math.radians(a))) * S],
                   fill=ICON, width=S)
    elif kind == "CLIP":
        d.rounded_rectangle([(cx - 3) * S, (cy - 5) * S, (cx + 3) * S, (cy + 5) * S], radius=1.5 * S, outline=ICON, width=S)
    elif kind == "INFO":
        d.text(((cx - 1) * S, (cy - 3) * S), "i", font=f(8), fill=ICON)
    elif kind == "LANG":
        d.line([(cx - 7) * S, cy * S, (cx + 7) * S, cy * S], fill=ICON, width=S)


for g in GROUPS:
    y += 6
    gh = ROW_H * len(g)
    d.rounded_rectangle([8 * S, y * S, (W - 8) * S, (y + gh) * S], radius=14 * S, fill=CARD,
                        outline=(34, 39, 47), width=1)
    for i, (kind, t, s) in enumerate(g):
        ry = y + ROW_H * i
        if i:
            d.line([46 * S, ry * S, (W - 14) * S, ry * S], fill=(38, 43, 52), width=1)
        glyph(kind, 19, ry + ROW_H / 2)
        d.text((38 * S, (ry + 7) * S), t, font=f(11.5), fill=TXT)
        d.text((38 * S, (ry + 22) * S), s, font=f(8), fill=SUB)
        cy = ry + ROW_H / 2
        d.line([((W - 19)) * S, (cy - 3) * S, ((W - 15)) * S, cy * S], fill=ARROW, width=S)
        d.line([((W - 15)) * S, cy * S, ((W - 19)) * S, (cy + 3) * S], fill=ARROW, width=S)
    y += gh

img = img.resize((W * 2, int(total_h * 2)), Image.LANCZOS)
out = "/home/user/Doubao/chats/38413045616944421/WatchIME/build/settings_preview.png"
img.save(out)
print(out, img.size)
