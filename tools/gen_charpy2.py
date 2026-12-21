#!/usr/bin/env python3
# 生成两样东西（都用 pypinyin 的词语注音，不靠单字表拼）：
#   assets/wordpy.txt  —— 多音字词的正确拼音覆盖表（只在和单字表拼出来的不一致时才写）
#   assets/charpy2.txt —— 多音字的其它读音（只收在词库里真实出现的读音）
import gzip, os, sys
from pypinyin import pinyin, Style

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets')
def tone_free(s):
    s = ''.join(c for c in s if not c.isdigit())
    return s.replace('ü', 'v').replace('ǖ','v').replace('ǘ','v').replace('ǚ','v').replace('ǜ','v')

def word_py(w):
    r = pinyin(w, style=Style.TONE3, errors=lambda x: [''])
    out = []
    for item in r:
        s = tone_free(item[0]) if item and item[0] else ''
        out.append(s)
    return out if all(out) else None

def main():
    charpy = {}
    src = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'data', 'charpy.txt')
    if not os.path.exists(src):
        src = os.path.join(ASSETS, 'charpy.txt')
    for line in open(src, encoding='utf-8'):
        line = line.rstrip('\n')
        if '\t' not in line: continue
        ch, py = line.split('\t', 1)
        charpy[ch] = py.strip()
    words = []
    idxsrc = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'data', 'py.idx.txt')
    if os.path.exists(idxsrc):
        lines = open(idxsrc, encoding='utf-8')
    else:
        lines = gzip.open(os.path.join(ASSETS, 'py.idx.gz'), 'rt', encoding='utf-8')
    if True:
        for line in lines:
            line = line.rstrip('\n')
            if '\t' not in line: continue
            w, fr = line.split('\t', 1)
            try: fr = int(fr)
            except ValueError: continue
            words.append((w, fr))
    print('words', len(words))

    over = []
    stat = {}
    for w, fr in words:
        parts = word_py(w)
        if parts is None or len(parts) != len(w): continue
        base = [charpy.get(c, '') for c in w]
        if any(b == '' for b in base):
            # 有字不在单字表里，也写覆盖，保证能查得到
            pass
        if ''.join(base) != ''.join(parts):
            over.append((w, tuple(parts)))
        for c, s in zip(w, parts):
            d = stat.setdefault(c, {})
            d[s] = d.get(s, 0) + fr
    print('overrides', len(over))

    # 词拼音覆盖：同词同拼音只留一次
    seen = {}
    for w, parts in over:
        seen[w] = parts
    lines = [w + '\t' + ' '.join(p) for w, p in sorted(seen.items())]
    open(os.path.join(ASSETS, 'wordpy.txt'), 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
    print('wordpy bytes', os.path.getsize(os.path.join(ASSETS, 'wordpy.txt')))

    # 词库覆盖不到、但日常确实会用到的读音（都是更换声母/韵母的，纯声调差别不影响输入）
    SUP = {
        '地': 'de',    # 慢慢地
        '得': 'de dei',  # 跑得快 / 得先走
        '谁': 'shei',   # 口语，词库里只有 shui
        '系': 'ji',    # 系鞋带
        '石': 'dan',   # 一石米
        '么': 'mo',    # 幺么
        '大': 'dai',   # 大夫
    }
    for c, alts in SUP.items():
        prim = charpy.get(c)
        if prim is None: continue
        d = stat.setdefault(c, {})
        for a in alts.split():
            if a and a != prim:
                d[a] = max(d.get(a, 0), 100000)

    rows = []
    for c, d in stat.items():
        prim = charpy.get(c)
        if prim is None: continue
        cand = [(s, f) for s, f in d.items() if s != prim and f >= 100]
        cand.sort(key=lambda kv: -kv[1])
        if cand:
            rows.append(c + '\t' + ' '.join(s for s, f in cand[:4]))
    rows.sort()
    open(os.path.join(ASSETS, 'charpy2.txt'), 'w', encoding='utf-8').write('\n'.join(rows) + '\n')
    print('charpy2 chars', len(rows), 'bytes', os.path.getsize(os.path.join(ASSETS, 'charpy2.txt')))

if __name__ == '__main__':
    main()
