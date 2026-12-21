# -*- coding: utf-8 -*-
"""按代码里的 dp 尺寸画出设置页的新结构：首页 + 两个二级页，用于视觉自检。"""
from PIL import Image, ImageDraw, ImageFont
import glob

S = 2
BG = (16, 19, 23)
CARD = (26, 30, 37)
TXT = (233, 238, 246)
BIG = (243, 246, 250)
SUB = (121, 129, 143)
DIM = (78, 86, 101)
ACC = (143, 187, 255)
ICON = (154, 164, 180)
ARROW = (107, 114, 128)
W = 240
ROW = 39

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


def chev(d, cx, cy):
    d.line([(cx - 4) * S, (cy - 3) * S, cx * S, cy * S], fill=ARROW, width=S)
    d.line([cx * S, cy * S, (cx - 4) * S, (cy + 3) * S], fill=ARROW, width=S)


def check(d, cx, cy):
    d.line([(cx - 4) * S, cy * S, (cx - 1) * S, (cy + 3) * S], fill=ACC, width=S)
    d.line([(cx - 1) * S, (cy + 3) * S, (cx + 4) * S, (cy - 3) * S], fill=ACC, width=S)


def icon(d, cx, cy):
    d.ellipse([(cx - 6) * S, (cy - 6) * S, (cx + 6) * S, (cy + 6) * S], outline=ICON, width=S)
    d.line([(cx - 3) * S, cy * S, (cx + 3) * S, cy * S], fill=ICON, width=S)


def panel(title, blocks, extra_h=0):
    """blocks: ('sec', 文字) / ('rows', [(标题, 副标题, 右值类型)]) / ('note', 文字) / ('slider', 标题, 值)"""
    h = 38 + 8 + 28
    for b in blocks:
        if b[0] == 'sec':
            h += 20
        elif b[0] == 'rows':
            h += 6 + ROW * len(b[1])
        elif b[0] == 'note':
            h += 6 + 30
        elif b[0] == 'slider':
            h += 6 + 62
    h += 16 + extra_h
    img = Image.new("RGB", (W * S, h * S), BG)
    d = ImageDraw.Draw(img)
    d.line([(10 * S, 19 * S), (22 * S, 19 * S)], fill=ARROW, width=2 * S)
    d.line([(10 * S, 19 * S), (16 * S, 13 * S)], fill=ARROW, width=2 * S)
    d.line([(10 * S, 19 * S), (16 * S, 25 * S)], fill=ARROW, width=2 * S)
    d.text((28 * S, 11 * S), "设置", font=f(14), fill=TXT)
    y = 46
    d.text((14 * S, y * S), title, font=f(20), fill=BIG)
    y += 28
    for b in blocks:
        if b[0] == 'sec':
            d.text((16 * S, (y + 6) * S), b[1], font=f(9), fill=DIM)
            y += 20
        elif b[0] == 'note':
            y += 6
            d.rounded_rectangle([8 * S, y * S, (W - 8) * S, (y + 30) * S], radius=14 * S, fill=CARD)
            d.text((18 * S, (y + 8) * S), b[1], font=f(8), fill=SUB)
            y += 30
        elif b[0] == 'slider':
            y += 6
            gh = 62
            d.rounded_rectangle([8 * S, y * S, (W - 8) * S, (y + gh) * S], radius=14 * S, fill=CARD)
            icon(d, 19, y + 15)
            d.text((38 * S, (y + 7) * S), b[1], font=f(11.5), fill=TXT)
            tw = d.textlength(b[2], font=f(11))
            d.text(((W - 16) * S - tw, (y + 8) * S), b[2], font=f(11), fill=ACC)
            ty = y + 42
            d.rounded_rectangle([38 * S, (ty - 9) * S, 52 * S, (ty + 9) * S], radius=4 * S, fill=(44, 52, 68))
            d.text((41 * S, (ty - 6) * S), "－", font=f(11), fill=TXT)
            d.rounded_rectangle([(W - 52) * S, (ty - 9) * S, (W - 38) * S, (ty + 9) * S], radius=4 * S, fill=(44, 52, 68))
            d.text(((W - 49) * S, (ty - 6) * S), "＋", font=f(11), fill=TXT)
            d.line([56 * S, ty * S, (W - 56) * S, ty * S], fill=(60, 68, 84), width=2 * S)
            px = 56 + int((W - 112) * 0.42)
            d.ellipse([(px - 5) * S, (ty - 5) * S, (px + 5) * S, (ty + 5) * S], fill=ACC)
            y += gh
        elif b[0] == 'rows':
            y += 6
            gh = ROW * len(b[1])
            d.rounded_rectangle([8 * S, y * S, (W - 8) * S, (y + gh) * S], radius=14 * S, fill=CARD)
            for i, (t, s, kind) in enumerate(b[1]):
                ry = y + ROW * i
                if i:
                    d.line([46 * S, ry * S, (W - 14) * S, ry * S], fill=(38, 43, 52), width=1)
                icon(d, 19, ry + ROW / 2)
                d.text((38 * S, (ry + 7) * S), t, font=f(11.5), fill=TXT)
                if s:
                    d.text((38 * S, (ry + 22) * S), s, font=f(8), fill=SUB)
                cy = ry + ROW / 2
                if kind == 'check':
                    check(d, W - 17, cy)
                elif kind == 'on':
                    d.text(((W - 26) * S, (cy - 6) * S), "开", font=f(9), fill=ACC)
                else:
                    chev(d, W - 17, cy)
            y += gh
    return img


home = panel("腕语输入法", [
    ('rows', [("语言与输入方式", "中文（拼音）", 'chev'), ("主题", "玻璃夜", 'chev'),
              ("偏好设置", "大小 100%，高度 100%，振动 开", 'chev'),
              ("文字纠正", "繁体 关，生僻字 开，联想 开", 'chev'), ("字体", "系统默认", 'chev')]),
    ('rows', [("词典", "用户词 0 条，在线 40 个包", 'chev'), ("剪贴板", "最多 50 条，自动保存 开", 'chev'),
              ("表情符号", "9 组，可搜索", 'chev')]),
    ('rows', [("高级", "诊断、更新、启用", 'chev'), ("关于", "v1.6.0", 'chev')]),
])

prefs = panel("偏好设置", [
    ('sec', "键盘尺寸"),
    ('slider', "键盘大小", "104%"),
    ('slider', "键盘高度", "100%"),
    ('note', "拖动滑块每 1% 一档，两侧的 － ＋ 按住可连续微调。"),
    ('sec', "反馈"),
    ('rows', [("按键振动", "已开启", 'on')]),
])

clip = panel("剪贴板", [
    ('sec', "容量"),
    ('slider', "条数上限", "50 条"),
    ('note', "超出上限时，最早的暂存条目先被顶掉。"),
    ('sec', "行为"),
    ('rows', [("自动保存复制内容", "复制后自动进暂存", 'on'), ("清空暂存", "永久保存的条目留下", 'chev')]),
])

gap = 14
Wt = home.width * 3 + gap * 2 * S
Ht = max(home.height, prefs.height, clip.height)
out = Image.new("RGB", (Wt, Ht), (10, 12, 15))
x = 0
for im in (home, prefs, clip):
    out.paste(im, (x, 0))
    x += im.width + gap * S
p = "/home/user/Doubao/chats/38413045616944421/WatchIME/build/pages_preview.png"
out.save(p)
print(p, out.size)
