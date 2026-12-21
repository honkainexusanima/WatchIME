#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成学科/兴趣词库 txt 与 dicts/index.json"""
import hashlib, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from dicts_data import GROUPS

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "repo_extra", "dicts")

# 非汉字词条无法自动注音，替换为等价中文说法
EXTRA = {
    "古诗文": ["大庇天下寒士俱欢颜"],
    "生物词库": ["脱氧核糖核酸", "核糖核酸", "淋巴细胞", "细胞毒性淋巴细胞"],
    "化学词库": ["酸碱值", "细颗粒物"],
    "时政热词": ["第六代移动通信", "环境社会治理"],
    "游戏词库": ["蒸汽平台"],
}

CJK = re.compile(r"^[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]+$")


def words(text):
    seen, out = set(), []
    for w in text.split():
        w = w.strip()
        if len(w) < 2 or not CJK.match(w) or w in seen:
            continue
        seen.add(w)
        out.append(w)
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    items = []
    old = {}
    idx_path = os.path.join(OUT, "index.json")
    if os.path.exists(idx_path):
        try:
            for it in json.load(open(idx_path, encoding="utf-8"))["items"]:
                old[it["file"]] = it
        except Exception:
            pass

    for name, fn, data in GROUPS:
        ws = words(data)
        for extra in EXTRA.get(name, []):
            if CJK.match(extra) and extra not in ws:
                ws.append(extra)
        body = "\n".join(ws) + "\n"
        path = os.path.join(OUT, fn)
        with open(path, "w", encoding="utf-8") as f:
            f.write(body)
        raw = body.encode("utf-8")
        items.append({
            "name": name,
            "file": fn,
            "size": len(raw),
            "sha256": hashlib.sha256(raw).hexdigest(),
        })
        print("%-6s %5d 条 %7d 字节" % (name, len(ws), len(raw)))

    # 保留原有三份词库
    for fn in ("chengyu.txt", "network.txt", "names.txt"):
        if fn in old:
            items.append(old[fn])

    order = ["chengyu.txt", "network.txt", "names.txt"]
    items.sort(key=lambda it: (order.index(it["file"]) if it["file"] in order else 99))
    with open(idx_path, "w", encoding="utf-8") as f:
        json.dump({"items": items}, f, ensure_ascii=False, indent=1)
    print("index.json 共 %d 个词库" % len(items))


if __name__ == "__main__":
    main()
