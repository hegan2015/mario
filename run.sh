#!/usr/bin/env bash
# 超级马里奥兄弟 · 帧级复刻
#
#   ./run.sh               编译并启动游戏（自动用上自备 ROM 的真实 CHR 图块）
#   ./run.sh --test        跑全部无头自测（model + probe + ui + audio），退出码即结论
#   ./run.sh --probe       跑差分比对器自测（probe 层）
#   ./run.sh --diff A.csv B.csv   比对两份帧表（基准 vs 本作），分叉时退出码 1
#   ./run.sh --oracle [N] [script]  逐帧对照原版 ROM：nes-py 真跑一遍导出基准表，再跑本作探针，
#                          最后分段比对（默认 3000 帧）。需要 nes-py，见下方说明。
#   ./run.sh --music       单独试听地面关 BGM
#   ./run.sh --clean       清理 out/
#   ./run.sh --help        本说明
#
# 用自有 CHR dump 替换手绘图块（仓库不分发任何版权像素，需自行从卡带导出）：
#   ./run.sh -Dsmb.chr=/path/to/self-dumped.nes
#   ./run.sh -Dsmb.chr=/path/to/self-dumped.chr
# 读不到会打印原因并退回手绘，不会静默冒充原版画面。
#
# 不想每次手打参数时，以下四种任一即可自动找到 ROM（优先级从高到低）：
#   1) 命令行显式传 -Dsmb.chr=...   （最高，不会被自动探测覆盖）
#   2) 环境变量 SMB_CHR=/path/to/xxx.nes  ./run.sh
#   3) 环境变量 SMB_ROM_DIR=/某个目录  ./run.sh   （只在该目录里找）
#   4) 按下列目录顺序自动探测，命中即用：
#        tools/rom/  →  ~/游戏文件/小霸王rom/  →  ~/Downloads/
#      文件名须含「马里奥/玛莉/Mario/SMB」（不区分 .nes/.NES/.chr/.CHR），
#      因此同一个目录里放着的魂斗罗、俄罗斯方块、赛车不会被误认成马里奥。
# 自动探测只在启动游戏时生效；--test/--probe 等无头子命令不读 ROM。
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
  # 存档必须隔离：UI 自测会造出 Game Over 并把 ContinueWorld 落盘，
  # 不指定 -Dsmb.save 就会写到用户真实的 ~/.mario-java-save 上（污染玩家进度）。
  # 用一次性临时目录，跑完即删。
  local savedir rc=0
  savedir="$(mktemp -d "${TMPDIR:-/tmp}/smb-uitest-XXXXXX")"
  java -Djava.awt.headless=true -Dsmb.save="$savedir/save.txt" -cp "$OUT" ui.UiSelfTest || rc=$?
  rm -rf "$savedir"
  return $rc
}

run_audio_tests() {
  echo "=== 音乐层自测 ==="
  java -cp "$OUT" audio.AudioSelfTest
}

# 逐帧对照原版 ROM。三段式：原版基准表 → 本作帧表 → 分段比对，任一段失败即整体失败。
#
# 依赖 nes-py（纯 Python 后端的 NES 模拟器，能直接读 2KB RAM）。只这个子命令需要它，
# 编译/自测/游戏本体都不碰；没装不会影响别的功能。装一次即可：
#   python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py
# 放在 .tmp/ 下是故意的：这个 venv 只是本机对照用的工具，不进仓库。
run_oracle_diff() {
  local frames="${1:-3000}" script="${2:-right}" py rc=0
  py="${NESPY_PY:-.tmp/nesenv/bin/python}"
  if [ ! -x "$py" ]; then
    if python3 -c 'import nes_py' >/dev/null 2>&1; then
      py=python3
    else
      echo "[oracle] 找不到 nes-py（只此子命令需要，不影响编译/自测/游戏）。" >&2
      echo "  装一次：python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py" >&2
      echo "  或指向已有环境：NESPY_PY=/path/to/python ./run.sh --oracle" >&2
      return 2
    fi
  fi
  build
  mkdir -p .tmp
  echo "=== ① 原版基准表（nes-py 真跑 ROM，$frames 帧，脚本 $script）==="
  "$py" tools/oracle_frames.py -o ".tmp/oracle-$script.csv" --frames "$frames" --input "$script" || {
    echo "[oracle] 原版基准导出失败，先单独跑它看报错：$py tools/oracle_frames.py" >&2
    return 2
  }
  echo
  echo "=== ② 本作帧表（probe.FrameTable，同一份 $script 脚本）==="
  java -cp "$OUT" probe.FrameTable "$frames" "$script" ".tmp/act-$script-$frames.csv" || return 2
  echo
  echo "=== ③ 逐帧比对（tools/diff_frames.py）==="
  # 退出码原样透出：0 一致 / 1 分叉 / 2 用法或读文件失败。
  python3 tools/diff_frames.py ".tmp/oracle-$script.csv" ".tmp/act-$script-$frames.csv" || rc=$?
  return $rc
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

# 已经显式传了 -Dsmb.chr 就尊重用户的选择，不再探测。
user_gave_chr() {
  local a
  for a in ${JVM_ARGS[@]+"${JVM_ARGS[@]}"}; do
    case "$a" in -Dsmb.chr=*) return 0 ;; esac
  done
  return 1
}

# 自动找出用户自备的 ROM/CHR。找不到返回 1（由 Java 侧打印「未指定」并用手绘）。
# 只认名字里带 SMB 关键词的文件，免得把同目录的魂斗罗、俄罗斯方块当成马里奥。
#
# 探测目录（按顺序，命中即止）：
#   SMB_ROM_DIR 指定时只用它；否则 tools/rom → ~/游戏文件/小霸王rom → ~/Downloads。
# 最后那个是用户的「小霸王rom」合集目录，里面混着 7 个游戏，靠文件名筛出马里奥。
SMB_NAME_PATTERNS=('*马里奥*' '*玛莉*' '*Mario*' '*SMB*')

discover_chr() {
  local p dir pat
  if [ -n "${SMB_CHR:-}" ]; then
    if [ -f "$SMB_CHR" ]; then printf '%s\n' "$SMB_CHR"; return 0; fi
    printf '[CHR] SMB_CHR 指向的文件不存在：%s\n' "$SMB_CHR" >&2
    return 1
  fi

  local dirs=()
  if [ -n "${SMB_ROM_DIR:-}" ]; then
    if [ ! -d "$SMB_ROM_DIR" ]; then
      printf '[CHR] SMB_ROM_DIR 不是目录：%s\n' "$SMB_ROM_DIR" >&2
      return 1
    fi
    dirs+=("$SMB_ROM_DIR")
  else
    dirs+=("tools/rom")
    dirs+=("$HOME/游戏文件/小霸王rom")
    dirs+=("$HOME/Downloads")
  fi

  for dir in "${dirs[@]}"; do
    [ -d "$dir" ] || continue
    for pat in "${SMB_NAME_PATTERNS[@]}"; do
      # $pat 故意不加引号：要让它按通配符展开。glob 结果不会被再次拆词，
      # 所以即使 ROM 文件名里带空格也能整条取到。
      for p in "$dir"/$pat.nes "$dir"/$pat.NES "$dir"/$pat.chr "$dir"/$pat.CHR; do
        if [ -f "$p" ]; then printf '%s\n' "$p"; return 0; fi
      done
    done
  done
  return 1
}

case "$1" in
  --help | -h)
    # 打印文件头注释块（第 1 行 shebang 之后，到 set -euo 之前）。
    # 用范围表达式而非写死行号，免得以后改注释又忘了同步这里。
    awk 'NR == 1 { next } /^set -euo/ { exit } { print }' "$0"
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
  --oracle)
    shift
    run_oracle_diff "${1:-3000}" "${2:-right}"
    ;;
  "")
    build
    if ! user_gave_chr; then
      if chr_path="$(discover_chr)"; then
        JVM_ARGS+=("-Dsmb.chr=$chr_path")
        echo "[CHR] 自动使用 ROM：$chr_path"
        echo "[CHR] （如需换文件：SMB_CHR=/别的路径 ./run.sh；换目录：SMB_ROM_DIR=/某目录 ./run.sh）"
      else
        echo "[CHR] 未找到 ROM/CHR，将使用手绘占位图块（非原版像素）"
        if [ -n "${SMB_ROM_DIR:-}" ] && [ -d "$SMB_ROM_DIR" ]; then
          echo "[CHR] 你指定的目录里没有名字含「马里奥/玛莉/Mario/SMB」的 ROM：$SMB_ROM_DIR"
        elif [ -z "${SMB_ROM_DIR:-}" ]; then
          echo "[CHR] 自动探测的目录：tools/rom/、~/游戏文件/小霸王rom/、~/Downloads/"
        fi
        echo "[CHR] 指定方式：SMB_CHR=/path/to/xxx.nes ./run.sh"
        echo "[CHR] 或把目录告诉脚本：SMB_ROM_DIR=/path/to/romdir ./run.sh"
      fi
    fi
    exec java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$OUT" ui.MarioGame
    ;;
  *)
    echo "未知参数：$1（可用：--test / --probe / --diff / --oracle / --music / --clean / --help）" >&2
    exit 2
    ;;
esac
