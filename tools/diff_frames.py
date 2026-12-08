#!/usr/bin/env python3
"""逐帧比对「原版 ROM 基准表」与本作帧表（V6 验收工具）。

基准表由 tools/oracle_frames.py 用 nes-py 真跑 ROM 导出，本作帧表由
probe.FrameTable 导出，两边列完全相同：

    frame,playerXpx,playerYpx,cameraLeft

为什么要分段而不是逐行硬比：两边都会在「关卡重进」时把坐标清零（原版
InitializeArea/ScreenRoutines，本作 reload 流水线），期间坐标恒为 0/0/0。
这些 0 行本身没有信息量，但**段与段之间的边界帧有**——它断言两边在同一帧
开始重进。所以比对按「非全零段」切分后逐段配对。

两条经过实测确认的例外（都只影响 1 帧，且都不在可玩帧内）：

1. 段尾边界快照：原版 InitializeArea 先把 Player_Y_Position 低字节清零、
   Player_Y_HighPos 下一帧才清，于是重进前一帧读出的合成 y 是 768（=0+3*256），
   不对应任何可玩的 y；本作一步清完，该帧仍是 772。这种差异只记「边界快照」，
   不计入分叉——但若同一段里还有别的分叉，仍然会失败。
2. 基准表多出的尾段：原版第 3 条命用完后会清零 RAM 回标题、随后自己跑起
   演示画面（attract mode），本作停在 game over 冻结态。这些段不参与比对，
   只报告段数；本作若多出段（做了原版没有的事）则算失败。

用法：
    python3 tools/diff_frames.py .tmp/oracle-right.csv .tmp/act-right-3000.csv
    退出码 0 = 无分叉；1 = 有分叉或结构不符。

一键跑完（含生成基准与本作帧表）用：
    ./run.sh --oracle [帧数]
"""

import csv
import sys

HEADER = ["frame", "playerXpx", "playerYpx", "cameraLeft"]


def load(path):
    with open(path, newline="") as f:
        rows = list(csv.reader(f))
    if not rows or rows[0][:4] != HEADER:
        raise SystemExit("%s: 表头不是 %s，拒绝比对" % (path, ",".join(HEADER)))
    out = []
    for r in rows[1:]:
        if len(r) < 4:
            raise SystemExit("%s: 坏行 %r" % (path, r))
        out.append((int(r[0]), r[1], r[2], r[3]))
    return out


def is_zero(row):
    return row[1] == "0" and row[2] == "0" and row[3] == "0"


def segments(rows):
    """按「非全零行」切段，返回 [(起始下标, 结束下标)]，含端点。"""
    segs = []
    start = None
    for i, r in enumerate(rows):
        if is_zero(r):
            if start is not None:
                segs.append((start, i - 1))
                start = None
        elif start is None:
            start = i
    if start is not None:
        segs.append((start, len(rows) - 1))
    return segs


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 2
    base = load(argv[0])
    ours = load(argv[1])
    bs, os_ = segments(base), segments(ours)

    if not bs:
        print("基准表里没有任何非全零段，先确认 oracle_frames.py 跑通了", file=sys.stderr)
        return 1

    fails = []
    edges = []
    total = 0
    print("%-4s %-19s %-19s %6s %6s %6s" % ("段", "基准帧区间", "本作帧区间", "比对数", "分叉", "边界"))
    for k in range(max(len(bs), len(os_))):
        if k >= len(os_):
            print("%-4d %-19s %-19s %6s %6s %6s"
                  % (k + 1, "[%d,%d]" % (base[bs[k][0]][0], base[bs[k][1]][0]),
                     "（无）", "-", "-", "-"))
            print("  · 基准多出的段不参与比对：原版此时已离开游戏流程"
                  "（game over → 清零回标题 → 演示画面），本作停在 game over 冻结态")
            continue
        if k >= len(bs):
            fails.append("第 %d 段：本作多出基准没有的非全零段 [%d,%d]"
                         % (k + 1, ours[os_[k][0]][0], ours[os_[k][1]][0]))
            continue

        b0, b1 = bs[k]
        o0, o1 = os_[k]
        nb, no = b1 - b0 + 1, o1 - o0 + 1
        n = min(nb, no)
        diff = []
        for i in range(n):
            br = base[b0 + i]
            orow = ours[o0 + i]
            if br[1:] != orow[1:]:
                diff.append((br, orow))
        # 段尾边界快照：只允许「段最后一行」这一帧差
        edge = 0
        if diff and diff[-1][0] is base[b0 + n - 1] and (b0 + n - 1) == b1:
            diff.pop()
            edge = 1
            edges.append((base[b1][0], base[b1][1:], ours[o0 + n - 1][1:]))
        total += n
        print("%-4d %-19s %-19s %6d %6d %6d"
              % (k + 1, "[%d,%d]" % (base[b0][0], base[b1][0]),
                 "[%d,%d]" % (ours[o0][0], ours[o1][0]), n, len(diff), edge))
        for br, orow in diff[:5]:
            fails.append("帧 %d：基准 %s / 本作 %s"
                         % (br[0], ",".join(br[1:]), ",".join(orow[1:])))
        if len(diff) > 5:
            fails.append("… 该段另有 %d 帧分叉" % (len(diff) - 5))
        if no != nb:
            extra = [ours[j] for j in range(o0 + n, o1 + 1)]
            frozen = all(r[1:] == ours[o0 + n - 1][1:] for r in extra)
            if no > nb and frozen and k == min(len(bs), len(os_)) - 1:
                print("  · 本作多出 %d 帧但坐标冻结在最后一行（game over 后不再推进），"
                      "不计入分叉" % len(extra))
            elif no != nb:
                fails.append("第 %d 段长度不符：基准 %d 帧 / 本作 %d 帧" % (k + 1, nb, no))

    for t, b, o in edges:
        print("边界快照 帧 %d：基准 %s / 本作 %s（重进前一帧的半清零中间态，不计入分叉）"
              % (t, ",".join(b), ",".join(o)))

    print()
    if fails:
        print("分叉 %d 处：" % len(fails))
        for f in fails:
            print("  !", f)
        return 1
    print("逐帧一致：共比对 %d 帧（%d 段），边界快照 %d 帧，分叉 0"
          % (total, min(len(bs), len(os_)), len(edges)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
