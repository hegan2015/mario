#!/usr/bin/env python3
"""实测原版 CurrentPageLoc / CurrentColumnPos 与相机位置的关系。

为什么需要它：docs/06 §2「循环命令」行原本记着一条**无 ROM 支撑的推算口径**——
「渲染器当前页 = 相机页 + 1」，用来顶替本工程缺失的流式页面指针。这条口径直接决定
4-4 / 7-4 / 8-4 的回环门控在横向的哪一点结算，错一点就整段不对。

原版的两处判据都在 RAM 里，读出来即可，不必推：
    ProcLoopCommand（asm:7827-7834）
        lda CurrentColumnPos    ; 必须 == 0 才结算
        lda CurrentPageLoc      ; 用它与 LoopCmdPageNumber 比
    而相机左缘是 ScreenLeft_PageLoc + ScreenLeft_X_Pos。

本脚本跑真 ROM，逐帧采这两个量，然后用
    floor((camX + K) / 256) == CurrentPageLoc
对 K 求解，检验「解析器领先相机一个常数像素量」这个模型是否成立，并给出实测的页跳变点。

实测结论（1-1「右跑+周期跳」6000 帧）：
    K = 374，命中 5999/6000 帧；唯一反例是 camX=394 那一帧（解析器落后一列后自纠）。
    页跳变点：camX=138 时 CurrentPageLoc 1→2，camX=395 时 2→3。
    即「相机页 + 1」只在页内偏移 < 138 像素时成立，之后是 +2。
    相机静止时 CurrentColumnPos==0 可持续数十帧（camX∈[138,176] 共 39 帧），
    所以门控窗口远不止一帧——本工程据此把「页号跳变」改成直接判列号 0。
World.parserPage() / parserColumn() 就是按这个 K=374 实现的。

用法：
    python3 tools/oracle_parser_page.py [-n FRAMES] [--input runright|jumpright|right]
    # 需要 nes-py 环境；本机用 mario/.tmp/nesenv/bin/python 跑
ROM 路径默认按 run.sh 的探测顺序找（与 oracle_frames.py 同一套 find_rom）。
"""
import argparse
import csv
import os
import sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import oracle_frames as of  # noqa: E402

# 全部取自 smbdis.asm 的零页/页内定义，不猜：
CUR_PAGE = 0x0725   # CurrentPageLoc      smbdis.asm:144
CUR_COL = 0x0726    # CurrentColumnPos    smbdis.asm:145
SL_PAGE = 0x071A    # ScreenLeft_PageLoc  smbdis.asm:115
SR_PAGE = 0x071B    # ScreenRight_PageLoc smbdis.asm:116
SL_X = 0x071C       # ScreenLeft_X_Pos    smbdis.asm:117


def collect(frames, mode, rom):
    """跑 ROM 采帧。t=0 为「OperMode=1 且玩家被摆在 (0x28,0xB0)」那一帧，与 oracle_frames 同锚点。"""
    env, np = of.make_env(rom)
    # nes-py 构造时不执行 cpu.reset()，不 reset 第一步就 BRK→段错误（见 oracle_frames 注释）
    env.reset()
    idle = of.bits(np)
    start = of.bits(np, start=True)

    started = False
    phase = 0
    t = 0
    rows = []
    for f in range(frames * 4 + 1200):
        if not started:
            # 只按两帧就松手：按住会让 GameMenuRoutine 反复开局
            action = start if f in (30, 32) else idle
        elif mode == "runright":
            action = of.bits(np, right=True, b=True)
        elif mode == "jumpright":
            action = of.bits(np, right=True, a=of.jump_down(t))
        else:
            action = of.bits(np, right=True)
        env._frame_advance(action)
        r = env.ram
        if not started:
            m = int(r[of.ADDR["oper_mode"]])
            if phase == 0:
                if m == 1:
                    phase = 1
            elif phase == 1:
                # 进 OperMode=1 后玩家位置会先被写 (40,176) 再清零重填，见过清零才算开局
                if int(r[of.ADDR["player_x"]]) == 0 and int(r[of.ADDR["player_y"]]) == 0:
                    phase = 2
            ok = (phase == 2 and m == 1 and int(r[of.ADDR["player_x"]]) == 0x28
                  and int(r[of.ADDR["player_y"]]) == 0xB0)
            if ok:
                started = True
            continue
        rows.append((t, int(r[SL_PAGE]), int(r[CUR_PAGE]), int(r[CUR_COL]),
                     int(r[SR_PAGE]), int(r[of.ADDR["player_page"]]),
                     int(r[of.ADDR["player_x"]]), int(r[SL_X])))
        t += 1
        if t >= frames:
            break
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("-n", "--frames", type=int, default=6000)
    ap.add_argument("--input", default="jumpright",
                    choices=["runright", "jumpright", "right"])
    ap.add_argument("--rom")
    ap.add_argument("-o", "--out", help="可选：逐帧 CSV 落盘路径")
    args = ap.parse_args()

    rom = of.find_rom(args.rom)
    if not rom:
        sys.exit("找不到 ROM：按 run.sh 的顺序探测 tools/rom、~/游戏文件/小霸王rom、~/Downloads 均为空")
    rows = collect(args.frames, args.input, rom)
    print("ROM %s\n帧数 %d 输入 %s" % (rom, len(rows), args.input))

    if args.out:
        with open(args.out, "w", newline="") as fh:
            w = csv.writer(fh)
            w.writerow(["t", "slpage", "curpage", "curcol", "srpage", "ppage", "px", "slx"])
            w.writerows(rows)
        print("逐帧数据已写 %s" % args.out)

    # ① 朴素假设「解析器页 = 相机页 + 1」成立多少帧
    diff = Counter(r[2] - r[1] for r in rows)
    print("① CurrentPageLoc - ScreenLeft_PageLoc 分布: %s" % dict(sorted(diff.items())))

    # ② CurrentColumnPos==0 与 CurrentPageLoc 跳变是否同帧
    colzero = [i for i, r in enumerate(rows) if r[3] == 0]
    pagejump = [i for i in range(1, len(rows)) if rows[i][2] != rows[i - 1][2]]
    print("② CurrentColumnPos==0 共 %d 帧，CurrentPageLoc 跳变 %d 次"
          % (len(colzero), len(pagejump)))
    zs, js = set(colzero), set(pagejump)
    print("   有跳变但列号非 0 的帧: %s" % [i for i in pagejump if i not in zs][:12])

    # ③ 解 floor((camX + K)/256) == CurrentPageLoc 的 K 区间
    fixed = []
    bad = []
    for r in rows:
        camx = r[1] * 256 + r[7]
        lo, hi = r[2] * 256 - camx, (r[2] + 1) * 256 - camx
        if not fixed:
            fixed = [lo, hi]
            continue
        nlo, nhi = max(fixed[0], lo), min(fixed[1], hi)
        if nhi <= nlo:
            bad.append(r)
        else:
            fixed = [nlo, nhi]
    if fixed and fixed[1] > fixed[0]:
        print("③ 拟合 floor((camX+K)/256)==CurrentPageLoc：K ∈ [%d, %d) 反例 %d 帧"
              % (fixed[0], fixed[1], len(bad)))
    else:
        # 边界恰好退化成一个点（实测就是这样：K=374），单独报出来
        print("③ 拟合 floor((camX+K)/256)==CurrentPageLoc：K 唯一解 %d，反例 %d 帧"
              % (fixed[0] if fixed else -1, len(bad)))
    for r in bad[:8]:
        camx = r[1] * 256 + r[7]
        print("   反例 t=%d camX=%d 实测页 %d（模型给 %d）"
              % (r[0], camx, r[2], (camx + fixed[0]) >> 8))

    # ④ 实测页跳变点：相机滚到哪一像素时解析器翻页
    print("④ 实测页跳变点（相机左缘世界像素）：")
    for i in pagejump:
        print("   t=%-5d 页 %d→%d 于 camX=%d（列号 %d）"
              % (rows[i][0], rows[i - 1][2], rows[i][2],
                 rows[i][1] * 256 + rows[i][7], rows[i][3]))


if __name__ == "__main__":
    main()
