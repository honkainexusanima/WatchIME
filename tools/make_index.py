# -*- coding: utf-8 -*-
"""重建 dicts/index.json：40 个词库（3 个通用 + 9 个综合学科 + 28 个细分学科）。

用法：python3 tools/make_index.py，会读取 dicts/ 下每个 txt 计算 size/sha256，
并按 CDN 映射表写入 url 字段。
"""
import hashlib
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DICT_DIR = os.path.join(ROOT, "..", "WatchIME-update", "dicts")
DICT_DIR = os.path.normpath(DICT_DIR)

# 顺序 + 展示名
ORDER = [
    ("chengyu.txt", "成语词库", "通用"),
    ("network.txt", "网络热词", "通用"),
    ("names.txt", "人名地名", "通用"),
    ("gushi.txt", "古诗文·综合", "古诗"),
    ("gushi-xianqin.txt", "古诗·先秦汉魏", "古诗"),
    ("gushi-tang.txt", "古诗·唐诗", "古诗"),
    ("gushi-song.txt", "古诗·宋词", "古诗"),
    ("gushi-yuanmingqing.txt", "古诗·元曲明清", "古诗"),
    ("shizheng.txt", "时政·综合", "时政"),
    ("shizheng-zhengce.txt", "时政·政策文件", "时政"),
    ("shizheng-guoji.txt", "时政·国际外交", "时政"),
    ("lishi.txt", "历史·综合", "历史"),
    ("lishi-xianqin.txt", "历史·先秦秦汉", "历史"),
    ("lishi-suitang.txt", "历史·魏晋隋唐", "历史"),
    ("lishi-songyuan.txt", "历史·宋元明清", "历史"),
    ("lishi-jindai.txt", "历史·近现代", "历史"),
    ("zhengzhi.txt", "政治·综合", "政治"),
    ("zhengzhi-lilun.txt", "政治·政治学理论", "政治"),
    ("zhengzhi-zhidu.txt", "政治·中国制度", "政治"),
    ("dili.txt", "地理·综合", "地理"),
    ("dili-ziran.txt", "地理·自然地理", "地理"),
    ("dili-renwen.txt", "地理·人文地理", "地理"),
    ("wuli.txt", "物理·综合", "物理"),
    ("wuli-lixue.txt", "物理·力学", "物理"),
    ("wuli-shengxue.txt", "物理·声学", "物理"),
    ("wuli-guangxue.txt", "物理·光学", "物理"),
    ("wuli-dianxue.txt", "物理·电磁学", "物理"),
    ("wuli-rexue.txt", "物理·热学", "物理"),
    ("wuli-yuanzi.txt", "物理·原子核物理", "物理"),
    ("huaxue.txt", "化学·综合", "化学"),
    ("huaxue-wuji.txt", "化学·无机与元素", "化学"),
    ("huaxue-youji.txt", "化学·有机化学", "化学"),
    ("shengwu.txt", "生物·综合", "生物"),
    ("shengwu-xibao.txt", "生物·细胞与代谢", "生物"),
    ("shengwu-yichuan.txt", "生物·遗传与进化", "生物"),
    ("shengwu-shengtai.txt", "生物·稳态与生态", "生物"),
    ("youxi.txt", "游戏·综合", "游戏"),
    ("youxi-mihoyo.txt", "游戏·米哈游", "游戏"),
    ("youxi-changshang.txt", "游戏·厂商与产品", "游戏"),
    ("youxi-leixing.txt", "游戏·类型与术语", "游戏"),
]

CDN = json.load(open("/tmp/cdn_new.json"))  # {file: url}

items = []
for fn, name, grp in ORDER:
    p = os.path.join(DICT_DIR, fn)
    data = open(p, "rb").read()
    it = {
        "name": name,
        "file": fn,
        "size": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "ver": 1,
        "group": grp,
    }
    if fn in CDN:
        it["url"] = CDN[fn]
    items.append(it)

out = {"ver": 3, "items": items}
path = os.path.join(DICT_DIR, "index.json")
open(path, "w", encoding="utf-8").write(json.dumps(out, ensure_ascii=False, indent=1) + "\n")
total = sum(i["size"] for i in items)
print("词库数", len(items), "总字节", total, "索引", os.path.getsize(path))
for i in items:
    print("%-24s %-18s %7d %s" % (i["file"], i["name"], i["size"], "CDN" if "url" in i else "RAW"))
