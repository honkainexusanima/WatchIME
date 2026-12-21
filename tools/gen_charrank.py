# -*- coding: utf-8 -*-
"""生成 assets/charrank.txt：常用字按使用频率从高到低排一行。

数据源：wordfreq 的字频（zh 语料库 zipf 值），繁体变体用 opencc t2s 过滤掉，
只保留 charpy.txt 里有的简体字，取前 3500 个。

用法：pip install wordfreq jieba opencc-python-reimplemented
      python3 tools/gen_charrank.py
"""
import os

from opencc import OpenCC
from wordfreq import zipf_frequency

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHARS = os.path.join(ROOT, "app/src/main/assets/charpy.txt")
OUT = os.path.join(ROOT, "app/src/main/assets/charrank.txt")
LIMIT = 3500


def main():
    cc = OpenCC("t2s")
    chars, seen = [], set()
    with open(CHARS, encoding="utf-8") as f:
        for line in f:
            t = line.find("\t")
            if t <= 0:
                continue
            c = line[0]
            if c in seen:
                continue
            seen.add(c)
            if cc.convert(c) != c:   # 繁体变体不要
                continue
            chars.append(c)

    scored = [(zipf_frequency(c, "zh"), c) for c in chars]
    scored.sort(key=lambda x: (-x[0], x[1]))
    top = [c for z, c in scored if z > 0][:LIMIT]
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("".join(top) + "\n")
    print("%d chars -> %s (%d bytes)" % (len(top), OUT, len("".join(top).encode("utf-8"))))


if __name__ == "__main__":
    main()
