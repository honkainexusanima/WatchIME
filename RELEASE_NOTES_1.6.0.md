## v1.6.0

多音字。

以前每个字只认一个读音，调只挂在 diao 下面，输入 tiao 打不出它；词语也一样，调 在词里一律按 diao 拼，tiaozheng 打不出调整。

- 新增 assets/charpy2.txt：多音字的其它读音，共 138 字。这些读音是从词库里真实出现的词语反推出来的，不是词典里没人用的怪读音——刀 不会因此多出 diao，鸟 也不会多出 diao
- 新增 assets/wordpy.txt：1333 个多音词的正确拼音覆盖表，用 pypinyin 的词语注音生成。调整 tiaozheng、银行 yinhang、重庆 chongqing、快乐 kuaile 现在都能按真实读音打出来
- 简拼跟着走：调整的首字母是 tz，不是 dz
- 生成脚本 tools/gen_charpy2.py，词库换了重跑一遍就行

实测：tiao → 条 跳 调 挑；tiaozheng → 调整；yinhang → 银行；chongqing → 重庆；dan → 但 单 蛋 石 弹；xie → 写 些 血 解 谢；le → 了 乐 勒 肋；liao → 了 料 聊 疗。
