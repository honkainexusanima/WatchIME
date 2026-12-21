#!/bin/bash
# 在桌面 JVM 上跑真实词典：./tools/jvmtest/run.sh nhao nihao shang
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JDK="${JDK:-/home/user/.doubao/agent_mode/workspace/sdk/jdk-17.0.9+9}"
OUT="$ROOT/tools/jvmtest/out"
rm -rf "$OUT"; mkdir -p "$OUT"
"$JDK/bin/javac" -encoding UTF-8 -d "$OUT" \
  "$ROOT/app/src/main/java/com/wanyu/ime/Dict.java" \
  $(find "$ROOT/tools/jvmtest/stub" -name '*.java')
"$JDK/bin/java" -cp "$OUT" probe.DictProbe "$ROOT" "$@"
