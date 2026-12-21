#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成可下载的输入方式包：五笔86 码表、仓颉五代码表、手写模板。

源数据（放 tools/data/codesrc/，不进仓库）：
    wubi86.dict.yaml          https://raw.githubusercontent.com/rime/rime-wubi/master/wubi86.dict.yaml
    Unihan_DictionaryLikeData.txt  https://www.unicode.org/Public/UCD/latest/ucd/Unihan.zip（取 kCangjie）
    graphics.txt              https://raw.githubusercontent.com/skishore/makemeahanzi/master/graphics.txt

用法：
    python3 tools/make_codepacks.py
产物在 tools/data/codepacks/，上传到更新仓 codes/ 目录。
"""
import gzip, json, os, sys, numpy as np
from scipy.ndimage import convolve

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, 'data', 'codesrc')
OUT = os.path.join(HERE, 'data', 'codepacks')
G = 16


def read_rank():
    """常用字频次，用于没有权重的码表排序。"""
    f = os.path.join(HERE, '..', 'app', 'src', 'main', 'assets', 'charrank.txt')
    rank = {}
    if os.path.exists(f):
        for i, ch in enumerate(open(f, encoding='utf-8').read()):
            if not ch.isspace() and ch not in rank:
                rank[ch] = i
    return rank


def freq_of(ch, rank):
    r = rank.get(ch)
    if r is None:
        return 300
    return int(130000 * (0.998 ** r)) or 1


def build_wubi():
    path = os.path.join(SRC, 'wubi86.dict.yaml')
    rank = read_rank()
    chars, phrases = [], []
    seen = set()
    started = False
    for line in open(path, encoding='utf-8'):
        if line.startswith('...'):
            started = True
            continue
        if not started or line.startswith('#') or '\t' not in line:
            continue
        p = line.rstrip('\n').split('\t')
        if len(p) < 3:
            continue
        w, code, wt = p[0], p[1], p[2]
        if not code or len(code) > 4 or not code.isalpha():
            continue
        if code == w:
            continue
        try:
            weight = int(wt)
        except ValueError:
            continue
        key = (code, w)
        if key in seen:
            continue
        seen.add(key)
        if len(w) == 1:
            chars.append((code, w, weight))
        elif 2 <= len(w) <= 4:
            phrases.append((code, w, weight))
    phrases.sort(key=lambda x: -x[2])
    phrases = phrases[:12000]
    rows = chars + phrases
    rows.sort(key=lambda x: (x[0], -x[2]))
    buf = ''.join('%s\t%s\t%d\n' % r for r in rows)
    p = os.path.join(OUT, 'wubi86.pack.gz')
    with gzip.open(p, 'wb', 9) as f:
        f.write(buf.encode())
    print('wubi86 单字 %d 词 %d 字节 %d' % (len(chars), len(phrases), os.path.getsize(p)))


def build_cangjie():
    path = os.path.join(SRC, 'Unihan_DictionaryLikeData.txt')
    rank = read_rank()
    rows = []
    for line in open(path, encoding='utf-8'):
        if '\tkCangjie\t' not in line or line.startswith('#'):
            continue
        parts = line.rstrip('\n').split('\t')
        if len(parts) < 3 or not parts[0].startswith('U+'):
            continue
        cp, val = parts[0], parts[2]
        code = val.split(' ')[0].lower()
        if not code or any(c < 'a' or c > 'z' for c in code):
            continue
        ch = chr(int(cp[2:], 16))
        rows.append((code, ch, freq_of(ch, rank)))
    rows.sort(key=lambda x: (x[0], -x[2]))
    buf = ''.join('%s\t%s\t%d\n' % r for r in rows)
    p = os.path.join(OUT, 'cangjie5.pack.gz')
    with gzip.open(p, 'wb', 9) as f:
        f.write(buf.encode())
    print('cangjie5 字 %d 字节 %d' % (len(rows), os.path.getsize(p)))


def build_hand():
    k = np.array([[1, 2, 1], [2, 4, 2], [1, 2, 1]], dtype=float)
    k /= k.sum()

    def render(medians):
        pts = [(x, y) for st in medians for x, y in st]
        if not pts:
            return None
        a = np.array(pts, dtype=float)
        x0, y0 = a.min(0)
        x1, y1 = a.max(0)
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        s = max(x1 - x0, y1 - y0, 1)
        img = np.zeros((G, G))
        for st in medians:
            q = np.array(st, dtype=float)
            q[:, 0] = (q[:, 0] - cx) / s + 0.5
            q[:, 1] = (q[:, 1] - cy) / s + 0.5
            for i in range(len(q) - 1):
                for t in np.linspace(0, 1, 6):
                    x = q[i, 0] + (q[i + 1, 0] - q[i, 0]) * t
                    y = q[i, 1] + (q[i + 1, 1] - q[i, 1]) * t
                    if 0 <= x < 1 and 0 <= y < 1:
                        img[int(y * G), int(x * G)] += 1
        return convolve(img, k, mode='constant')

    out = bytearray()
    n = 0
    for line in open(os.path.join(SRC, 'graphics.txt'), encoding='utf-8'):
        d = json.loads(line)
        v = render(d['medians'])
        if v is None:
            continue
        v = v / (v.max() or 1)
        v[v < 0.10] = 0
        q = np.clip((v * 15).round(), 0, 15).astype(np.uint8).ravel()
        b = d['character'].encode()
        out.append(len(b))
        out += b
        out += bytes((q[::2] | (q[1::2] << 4)).tolist())
        n += 1
    p = os.path.join(OUT, 'hand.pack.gz')
    with gzip.open(p, 'wb', 9) as f:
        f.write(bytes(out))
    print('hand 字 %d 字节 %d' % (n, os.path.getsize(p)))


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    build_wubi()
    build_cangjie()
    build_hand()
