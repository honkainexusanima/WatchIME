#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""瘦身脚本（跑完接着跑 tools/pack_dict.py 转成二进制格式）：把 18 万词的核心索引拆成「内置核心 + 可下载扩展包」，并精简繁体短语表。

做法：
1. py.idx 只保留高频词（freq >= CORE_MIN），编码由 py\t词\t频\生僻 改为 词\t频，
   拼音在运行期用 charpy.txt 现算，体积从 1.49MB 降到约 0.33MB。
2. 低频词写入 repo_extra/packs/ext.idx.gz 作为扩展词库（App 内可下载安装）。
3. 生僻字不再落盘：运行期由 charpy.txt（4.4 万字全表）合成，功能不变。
4. tsp.txt 去掉「按单字映射即可得到」的冗余条目（48458 → 约 9700），并改存 tsp.txt.gz。
"""
import gzip, hashlib, json, os

CORE_MIN = 20

# 常用但语料词频偏低的词，强制留在内置（手表上高频要用）
WHITELIST = set("""输入法 拼音 键盘 手表 手环 表盘 屏幕 电量 充电 蓝牙 无线 网络 流量 信号 密码 账号 验证码
聊天 消息 语音 通话 短信 通讯录 联系人 朋友圈 视频 照片 相机 相册 录音 音乐 播放 暂停 音量 耳机
天气 温度 下雨 下雪 空气质量 地图 导航 位置 公交 地铁 打车 支付 扫码 付款 收款 红包 转账 余额
设置 更新 下载 安装 卸载 备份 恢复 文件 文件夹 图片 文档 笔记 备忘 提醒 闹钟 日历 日程 计时器
购物 快递 外卖 订单 退款 优惠券 评价 收藏 搜索 分享 复制 粘贴 剪切 删除 撤回 编辑 保存 发送
今天 明天 昨天 后天 前天 上午 下午 中午 晚上 早上 凌晨 周末 星期 小时 分钟 秒钟 现在 刚才 马上
吃饭 睡觉 起床 上班 下班 上学 放学 作业 考试 上课 下课 开会 加班 请假 出差 回家 出门 洗澡 刷牙
爸爸 妈妈 爷爷 奶奶 姥姥 姥爷 哥哥 姐姐 弟弟 妹妹 儿子 女儿 老公 老婆 孩子 朋友 同事 老师 同学
高兴 开心 难过 生气 累 困 饿 渴 舒服 头疼 感冒 发烧 医院 药店 吃药 打针 体检 血压 血糖 心率
散步 跑步 锻炼 健身 减肥 游泳 骑车 爬山 旅游 拍照 看电影 听歌 逛街 买菜 做饭 洗碗 打扫 收拾
可爱 漂亮 好看 好吃 好玩 厉害 不错 可以 好的 收到 明白 谢谢 抱歉 对不起 没关系 再见 晚安 早安
表情 符号 标点 空格 换行 繁体 简体 生僻 联想 词库 剪贴板 主题 字体 键盘大小 收起 中文 英文 数字
手表版 输入 输出 重启 关机 开机 充电器 数据线 存储 内存 流畅 卡顿 闪退 升级 版本 权限 通知 震动""".split())
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app/src/main/assets")
PACKS = os.path.join(ROOT, "repo_extra/packs")


def read_idx(path):
    rows = []
    with gzip.open(path, "rt", encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line:
                continue
            p, w, fr, r = line.split("\t")
            rows.append((p, w, int(fr), r))
    return rows


def write_idx(path, rows):
    raw = "".join("%s\t%d\n" % (w, f) for w, f in rows).encode("utf-8")
    with gzip.open(path, "wb", compresslevel=9) as f:
        f.write(raw)


def main():
    rows = read_idx(os.path.join(ASSETS, "py.idx.gz"))
    core, ext = [], []
    for p, w, f, r in rows:
        if r != "0":
            continue
        if f >= CORE_MIN or len(w) == 1 or w in WHITELIST:
            core.append((w, f))
        else:
            ext.append((w, f))
    write_idx(os.path.join(ASSETS, "py.idx.gz"), core)

    os.makedirs(PACKS, exist_ok=True)
    pack_path = os.path.join(PACKS, "ext.idx.gz")
    write_idx(pack_path, sorted(ext, key=lambda x: -x[1]))
    raw = open(pack_path, "rb").read()
    json.dump({"items": [{
        "name": "扩展词库",
        "file": "ext.idx.gz",
        "size": len(raw),
        "sha256": hashlib.sha256(raw).hexdigest(),
        "desc": "约 %d 条低频词，补齐后词量与原版一致" % len(ext),
    }]}, open(os.path.join(PACKS, "index.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)

    # 繁体短语表精简
    ts = {}
    for line in open(os.path.join(ASSETS, "ts.txt"), encoding="utf-8"):
        t = line.rstrip("\n").split("\t")
        if len(t) >= 2:
            ts[t[0]] = t[1]
    keep = []
    for line in open(os.path.join(ASSETS, "tsp.txt"), encoding="utf-8"):
        s, t = line.rstrip("\n").split("\t")
        if "".join(ts.get(c, c) for c in s) != t:
            keep.append(line.rstrip("\n"))
    os.remove(os.path.join(ASSETS, "tsp.txt"))
    with gzip.open(os.path.join(ASSETS, "tsp.txt.gz"), "wb", compresslevel=9) as f:
        f.write(("\n".join(keep) + "\n").encode("utf-8"))

    total = 0
    for x in os.listdir(ASSETS):
        sz = os.path.getsize(os.path.join(ASSETS, x))
        total += sz
        print("%-14s %8d" % (x, sz))
    print("核心 %d 条 / 扩展 %d 条；assets 合计 %.2f MB"
          % (len(core), len(ext), total / 1e6))


if __name__ == "__main__":
    main()
