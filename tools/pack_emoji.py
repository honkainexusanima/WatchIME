#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 emoji.txt 里那串可推出来的拼接拼音去掉，加载时按关键词现算。

原格式：emoji \\t 组 \\t 关键词串 + 空格 + 拼接拼音 + 空格 + 分类 \\t 英文名
新格式：emoji \\t 组 \\t 拼音前原文 \\t 拼音后原文 \\t 英文名
"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(HERE, 'data', 'emoji_src.txt')
DST = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'emoji.txt')

# 用工具链里的拼音表，和 App 里的 charPy 一致
py = {}
for line in open(os.path.join(HERE, 'data', 'charpy.txt'), encoding='utf-8'):
    if '\t' in line:
        ch, p = line.rstrip('\n').split('\t', 1)
        py[ch] = p.strip()

def pinyin(s):
    out = []
    for ch in s:
        if ch not in py:
            return None
        out.append(py[ch])
    return ''.join(out)

kept = 0
lines = []
for line in open(SRC, encoding='utf-8'):
    line = line.rstrip('\n')
    if not line:
        continue
    p = line.split('\t')
    if len(p) != 4:
        lines.append(line)
        continue
    body = p[2]
    toks = [t for t in body.split(' ') if t]
    found = None
    for j, t in enumerate(toks):
        if len(t) < 8 or not t.isascii() or not t.isalpha() or not t.islower():
            continue
        head = ''.join(t for t in toks[:j] if not t.isascii())
        if pinyin(head) == t:
            idx = body.index(t)
            found = (body[:idx], body[idx + len(t):])
            break
    if found:
        kept += 1
        lines.append('\t'.join([p[0], p[1], found[0], found[1], p[3]]))
    else:
        lines.append(line)
open(DST, 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
print('行数', len(lines), '去掉拼音', kept, '原样', len(lines) - kept,
      '字节', os.path.getsize(SRC), '->', os.path.getsize(DST))
