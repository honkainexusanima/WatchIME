# -*- coding: utf-8 -*-
"""生成腕语输入法所需词库/表情/繁简数据。"""
import os, re, gzip, json, html, unicodedata, csv
from collections import defaultdict

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(BASE, 'data')
ASSETS = os.path.join(BASE, 'app/src/main/assets')
os.makedirs(ASSETS, exist_ok=True)

CJK = lambda c: '\u4e00' <= c <= '\u9fff' or '\u3400' <= c <= '\u4dbf' or '\U00020000' <= c <= '\U0003ffff'

def plain(py):
    py = py.strip().lower()
    py = py.replace('ü', 'v').replace('ǖ', 'v').replace('ǘ', 'v').replace('ǚ', 'v').replace('ǜ', 'v')
    py = unicodedata.normalize('NFD', py)
    py = ''.join(ch for ch in py if not unicodedata.combining(ch))
    return re.sub(r'[^a-z]', '', py)

# ---------- Unihan 读音 ----------
unihan = {}
with open('/tmp/Unihan_Readings.txt', encoding='utf-8') as f:
    for line in f:
        if '\tkMandarin\t' not in line:
            continue
        cp, _, val = line.rstrip('\n').split('\t')
        try:
            ch = chr(int(cp[2:], 16))
        except Exception:
            continue
        first = val.split(' ')[0]
        py = plain(first)
        if py:
            unihan[ch] = py

# ---------- jieba 词频 ----------
words = []
char_freq = {}
with open(os.path.join(DATA, 'jieba_dict.txt'), encoding='utf-8') as f:
    for line in f:
        parts = line.split(' ')
        if len(parts) < 2:
            continue
        w, fr = parts[0], parts[1]
        try:
            fr = int(fr)
        except Exception:
            continue
        if len(w) == 1 and CJK(w):
            char_freq[w] = max(char_freq.get(w, 0), fr)
        words.append((w, fr))

# ---------- 拼音 ----------
from pypinyin import lazy_pinyin

def word_pinyin(w):
    try:
        parts = lazy_pinyin(w, errors='ignore')
    except Exception:
        return None
    if len(parts) != len(w):
        return None
    out = []
    for p in parts:
        p = plain(p)
        if not p:
            return None
        out.append(p)
    return ''.join(out)

# 单字拼音：优先 pypinyin，其次 Unihan
char_py = {}
for c in list(char_freq.keys()) + list(unihan.keys()):
    p = None
    try:
        r = lazy_pinyin(c, errors='ignore')
        if len(r) == 1:
            p = plain(r[0])
    except Exception:
        p = None
    if not p:
        p = unihan.get(c)
    if p:
        char_py[c] = p

entries = {}  # word -> (py, freq, rare)
# 常用单字
for c, fr in char_freq.items():
    py = char_py.get(c)
    if py:
        entries[c] = (py, fr, 0)
# 生僻字（Unihan 中有读音但 jieba 没有的汉字）
rare_added = 0
for c, py in unihan.items():
    if c in entries:
        continue
    if not CJK(c):
        continue
    entries[c] = (py, 0, 1)
    rare_added += 1

# 词语
cands = []
for w, fr in words:
    if len(w) < 2 or len(w) > 8:
        continue
    if not all(CJK(ch) for ch in w):
        continue
    if fr < 2:
        continue
    cands.append((w, fr))
cands.sort(key=lambda x: -x[1])
cands = cands[:140000]
for w, fr in cands:
    if w in entries:
        continue
    py = word_pinyin(w)
    if py:
        entries[w] = (py, fr, 0)

rows = [(py, w, fr, rare) for w, (py, fr, rare) in entries.items()]
rows.sort(key=lambda r: (r[0], -r[2], r[1]))
# 限制同一拼音过多候选，避免包体膨胀
count = defaultdict(int)
final = []
for py, w, fr, rare in rows:
    if not rare:
        count[py] += 1
        if count[py] > 80:
            continue
    final.append((py, w, fr, rare))

idx_path = os.path.join(ASSETS, 'py.idx')
with open(idx_path, 'w', encoding='utf-8') as f:
    for py, w, fr, rare in final:
        f.write('%s\t%s\t%d\t%d\n' % (py, w, fr, rare))
raw = open(idx_path, 'rb').read()
with gzip.open(idx_path + '.gz', 'wb', compresslevel=9) as f:
    f.write(raw)
os.remove(idx_path)
print('词条', len(final), '常用', sum(1 for r in final if not r[3]), '生僻', sum(1 for r in final if r[3]))
print('py.idx.gz', round(os.path.getsize(idx_path + '.gz') / 1e6, 2), 'MB')

# 单字拼音表（供用户词/剪贴板加词计算拼音）
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'data', 'charpy.txt'), 'w', encoding='utf-8') as f:
    for c, py in sorted(char_py.items()):
        f.write('%s\t%s\n' % (c, py))

# ---------- 英文常用词 ----------
en = []
try:
    with open(os.path.join(DATA, 'ecdict.csv'), encoding='utf-8') as f:
        for row in csv.DictReader(f):
            w = (row.get('word') or '').strip()
            if not re.match(r"^[a-z][a-z'\-]{1,12}$", w):
                continue
            try:
                fr = int(float(row.get('frq') or 0))
            except Exception:
                fr = 0
            if fr <= 0:
                continue
            en.append((w, fr))
except Exception as e:
    print('ecdict skip', e)
en.sort(key=lambda x: -x[1])
seen = set()
en_final = []
for w, fr in en:
    if w in seen:
        continue
    seen.add(w)
    en_final.append(w)
    if len(en_final) >= 6000:
        break
with open(os.path.join(ASSETS, 'en.txt'), 'w', encoding='utf-8') as f:
    f.write('\n'.join(en_final))
print('英文词', len(en_final))

# ---------- 繁简 ----------
s2t = {}
with open('/tmp/STCharacters.txt', encoding='utf-8') as f:
    for line in f:
        if line.startswith('#') or not line.strip():
            continue
        p = line.split()
        if len(p) >= 2 and p[0] not in s2t:
            s2t[p[0]] = p[1].split(' ')[0]
with open(os.path.join(ASSETS, 'ts.txt'), 'w', encoding='utf-8') as f:
    for s, t in s2t.items():
        f.write('%s\t%s\n' % (s, t))
ph = {}
with open('/tmp/STPhrases.txt', encoding='utf-8') as f:
    for line in f:
        if line.startswith('#') or not line.strip():
            continue
        p = line.split()
        if len(p) >= 2 and 2 <= len(p[0]) <= 6 and p[0] not in ph:
            ph[p[0]] = p[1]
with open(os.path.join(ASSETS, 'tsp.txt'), 'w', encoding='utf-8') as f:
    for s, t in ph.items():
        f.write('%s\t%s\n' % (s, t))
print('繁简字', len(s2t), '词', len(ph))

# ---------- emoji ----------
zh = {}
zh_kw = {}
with open('/tmp/cldr_zh.xml', encoding='utf-8') as f:
    txt = f.read()
for m in re.finditer(r'<annotation cp="([^"]+)"([^>]*)>(.*?)</annotation>', txt):
    cp, attrs, body = m.group(1), m.group(2), html.unescape(m.group(3))
    if 'type="tts"' in attrs:
        zh[cp] = body.strip()
    else:
        zh_kw[cp] = body.strip()

GROUP_MAP = {
    'Smileys & Emotion': 0, 'People & Body': 1, 'Animals & Nature': 2,
    'Food & Drink': 3, 'Travel & Places': 4, 'Activities': 5,
    'Objects': 6, 'Symbols': 7, 'Flags': 8, 'Component': -1,
}
emoji_rows = []
group = None
sub = None
skintone = re.compile('[\U0001F3FB-\U0001F3FF]')
with open('/tmp/emoji-test.txt', encoding='utf-8') as f:
    for line in f:
        line = line.rstrip('\n')
        if line.startswith('# group:'):
            group = line.split(':', 1)[1].strip()
        elif line.startswith('# subgroup:'):
            sub = line.split(':', 1)[1].strip()
        elif '; fully-qualified' in line:
            code = line.split(';')[0].strip()
            try:
                em = ''.join(chr(int(x, 16)) for x in code.split())
            except Exception:
                continue
            if skintone.search(em):
                continue
            gi = GROUP_MAP.get(group, -1)
            if gi < 0:
                continue
            mm = re.match(r'.*?#\s*\S+\s+E[\d.]+\s+(.*)$', line)
            name = mm.group(1).strip() if mm else ''
            kws = zh_kw.get(em, '')
            tts = zh.get(em, '')
            kw = ' '.join(x for x in [tts, kws] if x)
            kw = kw.replace('|', ' ')
            pyk = ''.join(''.join(lazy_pinyin(ch)) for ch in kw if CJK(ch))
            if pyk:
                kw = kw + ' ' + pyk
            gkw = {0: '表情 笑脸 情绪', 1: '人物 手势 人', 2: '动物 植物',
                   3: '食物 饮料 吃', 4: '出行 地点 交通', 5: '活动 运动 游戏',
                   6: '物品 物件', 7: '符号 标志 标记', 8: ('国旗 国家 旗帜 旗' if name.startswith('flag:') else '旗帜 旗')}.get(gi, '')
            kw = (kw + ' ' + gkw + ' ' + name).strip().lower()
            emoji_rows.append((em, gi, kw, name))
with open(os.path.join(ASSETS, 'emoji.txt'), 'w', encoding='utf-8') as f:
    for em, gi, kw, name in emoji_rows:
        f.write('%s\t%d\t%s\t%s\n' % (em, gi, kw, name))
print('emoji', len(emoji_rows), round(os.path.getsize(os.path.join(ASSETS, 'emoji.txt')) / 1024, 0), 'KB')

# ---------- 成语词库（供下载） ----------
chengyu = []
for py, w, fr, rare in final:
    if len(w) == 4 and not rare:
        pys = [char_py.get(ch, '') for ch in w]
        if all(pys):
            chengyu.append('%s\t%s' % (''.join(pys), w))
chengyu = chengyu[:12000]
dicts_dir = os.path.join(BASE, 'repo_extra/dicts')
os.makedirs(dicts_dir, exist_ok=True)
open(os.path.join(dicts_dir, 'chengyu.txt'), 'w', encoding='utf-8').write('\n'.join(chengyu))
print('成语', len(chengyu))
print('总大小', round(sum(os.path.getsize(os.path.join(ASSETS, x)) for x in os.listdir(ASSETS)) / 1e6, 2), 'MB')
