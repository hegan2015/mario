#!/usr/bin/env bash
# 超级马里奥兄弟 · 帧级复刻
#
#   ./run.sh            编译并启动游戏（真实 1-1 关卡，图块仍是占位方块）
#   ./run.sh --test     跑全部无头自测（model + probe + ui + audio），退出码即结论
#   ./run.sh --probe    跑差分比对器自测（probe 层）
#   ./run.sh --music    试听地面关 BGM（音乐尚未接进游戏，单独入口）
#   ./run.sh --clean    清理 out/
#
# 说明：物理常量与关卡数据已按 smbdis.asm 核准，逻辑真实推进。
# 图块（CHR）与 HUD 字模仍待 ROM 资产，见 docs/01-requirements.md §7。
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
    echo
    run_audio_tests || rc=1
    exit "$rc"
    ;;
  --probe)
    build
    run_probe_tests
    ;;
  --music)
    build
    exec java -cp "$OUT" audio.MusicDemo
    ;;
  "")
    build
    exec java -cp "$OUT" ui.MarioGame
    ;;
  *)
    echo "未知参数：$1（可用：--test / --probe / --music / --clean）" >&2
    exit 2
    ;;
esac
