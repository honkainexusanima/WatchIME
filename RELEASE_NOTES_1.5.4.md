## v1.5.4

更新检查取版本号最高的那一份。

- 三个源（GitHub API / jsDelivr / raw）任一被缓存住，以前会拿着旧的 update.json 就当成结果
- 现在每份都解析，挑 versionCode 最大的用；有源失败不影响其它源
