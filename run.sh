#!/usr/bin/env bash
# 超级马里奥兄弟 · 帧级复刻（P0 骨架）
#
#   ./run.sh            编译并启动游戏（当前会显示「逻辑未启用」，见 README/文档 §7）
#   ./run.sh --test     跑全部无头自测（model + probe + ui），退出码即结论
#   ./run.sh --probe    跑差分比对器自测（probe 层）
#   ./run.sh --clean    清理 out/
#
# 说明：P0 阶段数值未从 ROM 核准，游戏逻辑按需求 R7.3 主动拒绝运行，
# 这不是故障，是刻意设计。有 ROM 后按 docs/01-requirements.md §7 解锁。
set -euo pipefail
cd "$(dirname "$0")"

SRC_DIRS="src/model src/ui"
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

case "${1:-}" in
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
    exit "$rc"
    ;;
  --probe)
    build
    run_probe_tests
    ;;
  "")
    build
    exec java -cp "$OUT" ui.MarioGame
    ;;
  *)
    echo "未知参数：$1（可用：--test / --probe / --clean）" >&2
    exit 2
    ;;
esac
