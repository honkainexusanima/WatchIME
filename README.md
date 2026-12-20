# 腕语输入法 WanYuIME

Android 手表中文输入法，纯 Java 手写 Canvas 键盘，无第三方依赖，适配 240×320、240×240 等小屏。

- 包名：`com.wanyu.ime`
- 版本：1.0.0（versionCode 1）
- 最低系统：Android 5.0（API 21）

## 功能

**中文输入**
- 26 键拼音，内置 18.3 万词条（常用 15 万 + 生僻 3.3 万），支持全拼、前缀、音节切分组合（如 `nihao`→你好，`woaini`→我爱你）
- 中/英一键切换；顶部「中/EN」长按可选择已安装语言包
- 繁体输出开关（OpenCC 简繁词表，词级优先，如 头发→頭髮）
- 生僻字候选开关（Unihan 读音扩展字）
- 连续联想：上一词字接龙 + 用户二元组学习，提交后继续联想下一词

**词库**
- 在线下载词库（成语、网络热词、人名地名）
- 导入本地词库文件（`拼音<TAB>词` 或纯词表）
- 手动添加/删除用户词；剪贴板内容可批量加入词库

**表情与符号**
- Emoji 1900+，9 个分类：表情、人物、动物、食物、出行、活动、物品、符号、旗帜
- Emoji 搜索：支持中文拼音（如 `xiao`）与英文名（如 `flag`）
- 符号 6 个分类：常用、标点、数学、符号、单位、数字

**快捷输入**
- 长按数字不放手左右滑动：上标 ⁰¹²³、下标 ₀₁₂₃、带圈 ①②③、分数 ½⅓¼¾
- 长按字母：小写/大写/带音标字母（语言包提供）
- 长按退格连续删除；长按候选词加入词库
- 顶栏「▾」收起键盘

**剪贴板**
- 自动捕获系统复制内容（可关闭）
- 暂存 / 永久（★）两种保存方式
- 条数上限 10/20/30/50/100（仅裁剪暂存）
- 勾选后批量删除、批量加入词库、读取系统剪贴板

**外观与扩展**
- 键盘大小 70%–130%、高度紧凑/标准/宽松
- 主题：5 款内置 + 在线下载
- 字体：系统默认 + 米游社手表版字体库（原神、崩铁、绝区零等 9 款，豆包 CDN / GitHub 双源）+ 本地导入字体
- 语言/输入方式：中文拼音、English 内置；可下载日本語かな、Русский、Français、Deutsch、Español、Português
- 应用内检查更新（GitHub update.json，豆包 CDN / GitHub 双下载源，sha256 校验）

## 安装与启用

1. 安装 `WanYuIME.apk`
2. 手表「设置 → 语言和输入法 → 输入法」勾选「腕语输入法」
3. 在「当前输入法」中选择「腕语输入法」
4. 点击任意输入框弹出键盘

## 构建

```bash
./build.sh
# 产物：build/WanYuIME.apk
```

脚本使用 Android SDK build-tools（aapt2 / d8 / apksigner）与 JDK 17 直接构建，不依赖 Gradle。

## 更新与资源方案

与米游社手表版一致：

- 更新清单：`WatchIME-update` 仓库 `update.json`（versionCode / versionName / apkUrlDoubao / apkUrlGithub / notes / size / sha256）
- 安装包同时发布在 GitHub Release 与豆包 CDN
- 字体沿用米游社手表版在线字体方案（`MiyousheWatch-update/fonts/compressed`）
- 主题、语言包、词库分别放在 `WatchIME-update` 的 `themes/`、`langs/`、`dicts/`，附 `index.json`
