# -*- coding: utf-8 -*-
"""把 tools/dicts2_data*.py 的词条写成 WatchIME-update/dicts/*.txt，并重建 index.json。

规则：只保留纯汉字词条（1~12 字），去重、去空行，按 UTF-8 写入。
"""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)

import dicts2_data
import dicts2_data2
import dicts2_data3
import dicts2_data3b
import dicts2_data4

PACKS = {}
for mod in (dicts2_data, dicts2_data2, dicts2_data3, dicts2_data3b, dicts2_data4):
    PACKS.update(mod.PACKS)
# 补充模块：同名词库做并集（原词条 + 补充词条，去重交给下面的正则过滤）
for k, v in dicts2_data3b.PACKS.items():
    PACKS[k] = list(dicts2_data3.PACKS.get(k, [])) + list(v)

CJK = re.compile(r"^[\u4e00-\u9fa5]{1,12}$")

DICT_DIR = os.path.join(ROOT, "..", "WatchIME-update", "dicts")
DICT_DIR = os.path.normpath(DICT_DIR)

# 展示名与分类（用于索引里的 display / group）
META = {
    "gushi-xianqin.txt": ("古诗·先秦汉魏", "古诗文"),
    "gushi-tang.txt": ("古诗·唐诗", "古诗文"),
    "gushi-song.txt": ("古诗·宋词", "古诗文"),
    "gushi-yuanmingqing.txt": ("古诗·元曲明清", "古诗文"),
    "lishi-xianqin.txt": ("历史·先秦秦汉", "历史"),
    "lishi-suitang.txt": ("历史·魏晋隋唐", "历史"),
    "lishi-songyuan.txt": ("历史·宋元明清", "历史"),
    "lishi-jindai.txt": ("历史·近现代", "历史"),
    "zhengzhi-lilun.txt": ("政治·政治学理论", "政治"),
    "zhengzhi-zhidu.txt": ("政治·中国制度", "政治"),
    "shizheng-zhengce.txt": ("时政·政策文件", "时政"),
    "shizheng-guoji.txt": ("时政·国际外交", "时政"),
    "dili-ziran.txt": ("地理·自然地理", "地理"),
    "dili-renwen.txt": ("地理·人文地理", "地理"),
    "wuli-lixue.txt": ("物理·力学", "物理"),
    "wuli-shengxue.txt": ("物理·声学", "物理"),
    "wuli-guangxue.txt": ("物理·光学", "物理"),
    "wuli-dianxue.txt": ("物理·电磁学", "物理"),
    "wuli-rexue.txt": ("物理·热学", "物理"),
    "wuli-yuanzi.txt": ("物理·原子核物理", "物理"),
    "huaxue-wuji.txt": ("化学·无机与元素", "化学"),
    "huaxue-youji.txt": ("化学·有机化学", "化学"),
    "shengwu-xibao.txt": ("生物·细胞与代谢", "生物"),
    "shengwu-yichuan.txt": ("生物·遗传与进化", "生物"),
    "shengwu-shengtai.txt": ("生物·稳态与生态", "生物"),
    "youxi-mihoyo.txt": ("游戏·米哈游", "游戏"),
    "youxi-changshang.txt": ("游戏·厂商与产品", "游戏"),
    "youxi-leixing.txt": ("游戏·类型与术语", "游戏"),
}

report = []
for name, words in PACKS.items():
    seen, out = set(), []
    for w in words:
        w = w.strip()
        if not CJK.match(w) or w in seen:
            continue
        seen.add(w)
        out.append(w)
    path = os.path.join(DICT_DIR, name)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    report.append((name, len(out), os.path.getsize(path)))

for name, n, size in report:
    print("%-26s %4d 词  %6d B  %s" % (name, n, size, META.get(name, ("?",))[0]))
print("合计", sum(r[1] for r in report), "词")
