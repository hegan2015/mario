#!/usr/bin/env bash
# 超级马里奥兄弟 · 帧级复刻
#
#   ./run.sh               编译并启动游戏（1-1 关卡数据与物理真实，图块为手绘占位）
#   ./run.sh --test        跑全部无头自测（model + probe + ui + audio），退出码即结论
#   ./run.sh --probe       跑差分比对器自测（probe 层）
#   ./run.sh --diff A.csv B.csv   比对两份帧表（基准 vs 本作），分叉时退出码 1
#   ./run.sh --music       单独试听地面关 BGM
#   ./run.sh --clean       清理 out/
#   ./run.sh --help        本说明
#
# 用自有 CHR dump 替换手绘图块（仓库不分发任何版权像素，需自行从卡带导出）：
#   ./run.sh -Dsmb.chr=/path/to/self-dumped.nes
#   ./run.sh -Dsmb.chr=/path/to/self-dumped.chr
# 读不到会打印原因并退回手绘，不会静默冒充原版画面。
#
# 以 -D/-X 开头的参数原样透传给 JVM，其余参数按子命令解析。
set -euo pipefail
cd "$(dirname "$0")"

SRC_DIRS="src/model src/ui src/audio"
PROBE_DIR="probe"
OUT=out

build() {
  mkdir -p "$OUT"
  # shellcheck disable=SC2086
  javac --release 17 -encoding UTF-8 -d "$OUT" \
    $(find $SRC_DIRS $PROBE_DIR -name '*.java')
}

run_model_tests() {
  echo "=== 逻辑内核自测 ==="
  java -cp "$OUT" model.SelfTest
}

run_probe_tests() {
  echo "=== 差分比对器自测 ==="
  java -cp "$OUT" probe.ProbeSelfTest
}

run_ui_tests() {
  echo "=== 渲染自测（无头） ==="
  java -Djava.awt.headless=true -cp "$OUT" ui.UiSelfTest
}

run_audio_tests() {
  echo "=== 音乐层自测 ==="
  java -cp "$OUT" audio.AudioSelfTest
}

JVM_ARGS=()
REST=()
for a in "$@"; do
  case "$a" in
    -D* | -X*) JVM_ARGS+=("$a") ;;
    *) REST+=("$a") ;;
  esac
done
set -- "${REST[@]:-}"
[ $# -gt 0 ] || set -- ""

case "$1" in
  --help | -h)
    sed -n '2,17p' "$0"
    ;;
  --clean)
    rm -rf "$OUT"
    echo "已清理 $OUT"
    ;;
  --test)
    build
    rc=0
    run_model_tests || rc=1
    echo
    run_probe_tests || rc=1
    echo
    run_ui_tests || rc=1
    echo
    run_audio_tests || rc=1
    exit "$rc"
    ;;
  --probe)
    build
    run_probe_tests
    ;;
  --diff)
    # 用法：./run.sh --diff 基准.csv 本作.csv
    # 退出码：0 一致 / 1 分叉 / 2 用法或读文件失败
    shift
    build
    java -cp "$OUT" probe.DiffCli "$@"
    ;;
  --music)
    build
    exec java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$OUT" audio.MusicDemo
    ;;
  "")
    build
    exec java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$OUT" ui.MarioGame
    ;;
  *)
    echo "未知参数：$1（可用：--test / --probe / --diff / --music / --clean / --help）" >&2
    exit 2
    ;;
esac
