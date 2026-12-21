#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把词表和单字表打包成二进制（py.idx.gz / charpy.bin.gz），体积比文本小一半。

py.idx.gz (W1):
  'W''1'
  varint 字符表字节数, 字符表(UTF-8，只在词里出现过的字)
  varint 词数, 每词: u8 前缀长度, u8 后缀字数, 后缀字符表下标(varint)*, varint 词频
  varint 单字数, 每字: varint 码点增量, varint 词频      # 只存常用字表以外的单字
charpy.bin.gz (C1):
  'C''1'
  varint 拼音个数, 每个: u8 长度, 字节
  每字: varint 码点增量, varint 拼音下标
"""
import gzip, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
ASSETS = os.path.join(ROOT, 'app', 'src', 'main', 'assets')
DATA = os.path.join(HERE, 'data')


def varint(n, out):
    while True:
        b = n & 0x7f
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            break


def main():
    # 单字表：优先用 tools/data 里的源文件，其次 assets
    src = os.path.join(DATA, 'charpy.txt')
    if not os.path.exists(src):
        src = os.path.join(ASSETS, 'charpy.txt')
    chars = []
    for line in open(src, encoding='utf-8'):
        line = line.rstrip('\n')
        if '\t' in line:
            ch, py = line.split('\t', 1)
            chars.append((ord(ch), py.strip()))
    chars.sort()
    pys = sorted({p for _, p in chars})
    pidx = {p: i for i, p in enumerate(pys)}
    buf = bytearray(b'C1')
    varint(len(pys), buf)
    for p in pys:
        b = p.encode()
        buf.append(len(b))
        buf += b
    prev = 0
    for cp, p in chars:
        varint(cp - prev, buf)
        prev = cp
        varint(pidx[p], buf)
    with gzip.open(os.path.join(ASSETS, 'charpy.bin.gz'), 'wb', 9) as f:
        f.write(bytes(buf))
    print('charpy.bin.gz', os.path.getsize(os.path.join(ASSETS, 'charpy.bin.gz')), 'chars', len(chars))

    # 常用字表：用来判断哪些单字可以直接按字频重算，不必存原词频
    rank = set()
    rp = os.path.join(ASSETS, 'charrank.txt')
    if os.path.exists(rp):
        for ch in open(rp, encoding='utf-8').read():
            if not ch.isspace():
                rank.add(ord(ch))

    # 词表
    idx = os.path.join(DATA, 'py.idx.txt')
    if not os.path.exists(idx):
        with gzip.open(os.path.join(ASSETS, 'py.idx.gz'), 'rt', encoding='utf-8') as f:
            text = f.read()
    else:
        text = open(idx, encoding='utf-8').read()
    words, singles = [], []
    for line in text.splitlines():
        if '\t' not in line:
            continue
        w, f = line.rsplit('\t', 1)
        try:
            f = int(f)
        except ValueError:
            continue
        if len(w) == 1:
            if ord(w) not in rank:
                singles.append((ord(w), f))
        else:
            words.append((w, f))
    print('words', len(words), 'kept singles', len(singles), 'dropped singles(常用字表)', 0)

    table = sorted({c for w, _ in words for c in w})
    tindex = {c: i for i, c in enumerate(table)}
    tb = ''.join(table).encode('utf-8')

    buf = bytearray(b'W1')
    varint(len(tb), buf)
    buf += tb
    varint(len(words), buf)
    words.sort()
    prev = []
    for w, f in words:
        cur = [tindex[c] for c in w]
        k = 0
        m = min(len(prev), len(cur))
        while k < m and prev[k] == cur[k]:
            k += 1
        buf.append(k)
        buf.append(len(cur) - k)
        for c in cur[k:]:
            varint(c, buf)
        varint(f, buf)
        prev = cur
    varint(len(singles), buf)
    prev = 0
    for cp, f in sorted(singles):
        varint(cp - prev, buf)
        prev = cp
        varint(f, buf)
    with gzip.open(os.path.join(ASSETS, 'py.idx.gz'), 'wb', 9) as f:
        f.write(bytes(buf))
    print('py.idx.gz', os.path.getsize(os.path.join(ASSETS, 'py.idx.gz')))


if __name__ == '__main__':
    main()
