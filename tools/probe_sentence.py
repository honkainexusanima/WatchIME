# -*- coding: utf-8 -*-
"""用 Python 复刻 Dict.query 的连打逻辑，验证长句拼音能否出整句候选。"""
import gzip, math, sys

charpy = {}
with open('/home/user/Doubao/chats/38413045616944421/WatchIME/app/src/main/assets/charpy.txt', encoding='utf-8') as f:
    for line in f:
        t = line.find('\t')
        if t > 0:
            charpy[ord(line[0])] = line[t + 1:].strip()

def pinyin_of(w):
    sb = []
    for ch in w:
        p = charpy.get(ord(ch))
        if p is None:
            return ''
        sb.append(p)
    return ''.join(sb)

rows = []
with gzip.open('/home/user/Doubao/chats/38413045616944421/WatchIME/app/src/main/assets/py.idx.gz', 'rt', encoding='utf-8') as f:
    for line in f:
        t = line.find('\t')
        if t <= 0:
            continue
        w = line[:t]
        try:
            fr = int(line[t + 1:].strip())
        except Exception:
            continue
        p = pinyin_of(w)
        if not p:
            continue
        rows.append((p, w, fr, len(w) == 1 and fr <= 0))

# 生僻字补齐（charpy 里未收录的单字，freq=0）
have = set(ord(w) for (p, w, fr, r) in rows if len(w) == 1)
for cp, py in charpy.items():
    if cp not in have:
        rows.append((py, chr(cp), 0, True))

rows.sort(key=lambda r: (r[0], -r[2]))
py = [r[0] for r in rows]
word = [r[1] for r in rows]
freq = [r[2] for r in rows]
rare = [r[3] for r in rows]
print('entries', len(rows))

def lower_bound(key):
    lo, hi = 0, len(py)
    while lo < hi:
        mid = (lo + hi) >> 1
        if py[mid] < key:
            lo = mid + 1
        else:
            hi = mid
    return lo

def seg_cands(s, rare_on, mx):
    r = []
    lo = lower_bound(s)
    i = lo
    while i < len(py) and len(r) < mx:
        if py[i] != s:
            break
        if not rare[i] and freq[i] > 0:
            r.append((word[i], freq[i]))
        i += 1
    if len(r) < 2:
        chars = []
        i = lo
        while i < len(py) and len(chars) < mx:
            if py[i] != s:
                break
            if not rare[i] and freq[i] > 0 and len(word[i]) == 1:
                chars.append(word[i])
            i += 1
        for ch in chars:
            i = lo
            while i < len(py):
                if py[i] != s:
                    break
                if word[i] == ch:
                    r.append((word[i], freq[i]))
                    break
                i += 1
    r.sort(key=lambda c: -c[1])
    return r

def combine(inp, out, rare_on):
    n = len(inp)
    NEG = -1e18
    word_cost, char_cost = 11.5, 13.0
    sc = [NEG] * (n + 1)
    cut = [0] * (n + 1)
    sc[n] = 0.0
    for i in range(n - 1, -1, -1):
        for l in range(1, 9):
            if i + l > n:
                break
            if sc[i + l] == NEG:
                continue
            cs = seg_cands(inp[i:i + l], rare_on, 3)
            if not cs:
                continue
            c = cs[0]
            cost = word_cost if len(c[0]) >= 2 else char_cost
            v = math.log(c[1] + 1) - cost + sc[i + l]
            if v > sc[i]:
                sc[i] = v
                cut[i] = l
    if sc[0] == NEG:
        print('  [combine] 无解')
        return
    groups = []
    p = 0
    while p < n:
        l = cut[p]
        if l <= 0:
            print('  [combine] 断点异常')
            return
        cs = seg_cands(inp[p:p + l], rare_on, 3)
        if not cs:
            print('  [combine] 段无候选', inp[p:p + l])
            return
        groups.append((inp[p:p + l], cs))
        p += l
    print('  [combine] 切分:', ' / '.join(g[0] for g in groups), '  段数', len(groups))
    if not groups or len(groups) > 10:
        print('  [combine] 段数超限，放弃')
        return
    texts, scores = [''], [0.0]
    for seg, cs in groups:
        nt, ns = [], []
        for i in range(len(texts)):
            for j in range(min(3, len(cs))):
                nt.append(texts[i] + cs[j][0])
                ns.append(scores[i] + math.log(cs[j][1] + 1))
        order = sorted(range(len(nt)), key=lambda k: -ns[k])
        texts, scores = [], []
        for k in order:
            if len(texts) >= 6:
                break
            if nt[k] in texts:
                continue
            texts.append(nt[k])
            scores.append(ns[k])
    ins = 0
    for i in range(min(6, len(texts))):
        t = texts[i]
        if not t or t in out:
            continue
        out.insert(ins, t)
        ins += 1

def query(inp, rare_on=False, verbose=True):
    out = []
    inp = inp.lower().replace("'", '')
    if not inp:
        return out
    has_exact = False
    lo = lower_bound(inp)
    exact, pref, rare_idx = [], [], []
    cap = 0
    i = lo
    while i < len(py) and cap < 1500:
        if not py[i].startswith(inp):
            break
        cap += 1
        if rare[i]:
            if rare_on:
                rare_idx.append(i)
            i += 1
            continue
        if freq[i] <= 0:
            i += 1
            continue
        (exact if py[i] == inp else pref).append(i)
        i += 1
    exact.sort(key=lambda k: -freq[k])
    pref.sort(key=lambda k: -freq[k])
    common_cap = 68 if rare_on else 80
    has_exact = len(exact) > 0
    for k in exact[:common_cap]:
        if word[k] not in out:
            out.append(word[k])
    for k in pref:
        if len(out) >= common_cap:
            break
        if word[k] not in out:
            out.append(word[k])
    # 简拼
    if len(inp) >= 2 and len(out) < 64:
        pass  # 首字母索引对长串基本命中不了，略
    if not has_exact and len(inp) >= 4 and len(out) < 24:
        if verbose:
            print('  走 combine（此前候选 %d 个）' % len(out))
        combine(inp, out, rare_on)
    elif verbose:
        print('  不走 combine：hasExact=%s 候选=%d 长度=%d' % (has_exact, len(out), len(inp)))
    return out

for q in ['ni', 'woxiang', 'woxiangqubeijing', 'jintiantianqihenhao',
          'woxihuannizhongguoren', 'mingtianwomenyiqiqukanxiangshanhongye']:
    r = query(q)
    print(q, '->', len(r), r[:6])
    print()
