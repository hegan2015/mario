#!/usr/bin/env python3
"""用 nes-py 真跑 ROM，导出开局阶段的游戏内倒计时状态，用于核对 HUD 计时器口径。

为什么需要它：`GameTimerDisplay`（$07f8）是**三位十进制数字**，不是整数秒，原版
`Entrance_GameTimerSetup`（smbdis.asm:2868-2873）把它写成 [4,0,1] 即「401」，
而 `GameTimerCtrlTimer`（$0787）在 RAM 里初值是 0 —— 所以开局那一帧之后
`RunGameTimer`（asm:6437-6469）会立刻减一次并置 ctrl=$18(24)，此后每 24 帧减 1。
不实测就分不清「本作从 400 起」与原版「401 起、首帧即减」是否同一回事。

输出列：
    t,timer,ctrl,player_x
`timer` 是按十进制数字拼回的整数（d0*100 + d1*10 + d2）。
`t=0` 是开局锚点帧，口径与 `tools/oracle_frames.py` 完全一致（OperMode=1 且
玩家位于 $(40,176)，此前已经过「位置被清零」阶段）；本作 `probe.FrameTable` 的
frame 0（世界建好、尚未 step）对应**原版 t=1 之后的稳定态**，比对时记住差 1 帧。

用法：
    python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py    # 一次性
    .tmp/nesenv/bin/python tools/oracle_timer.py [--frames 30] [--rom 路径]
"""

import argparse
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def _load_frames_tool():
    """复用 oracle_frames.py 的 ROM 探测与 make_env/bits，避免两处口径漂移。"""
    path = os.path.join(HERE, "oracle_frames.py")
    spec = importlib.util.spec_from_file_location("oracle_frames", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--frames", type=int, default=30, help="开局后导出多少帧")
    ap.add_argument("--rom", default=None, help="ROM 路径（省略则按 run.sh 的探测顺序找）")
    ap.add_argument("--press-start-at", type=int, default=30, help="第几帧按 Start")
    args = ap.parse_args()

    of = _load_frames_tool()
    rom = args.rom or of.find_rom()
    if not rom:
        print("找不到 ROM，请用 --rom 指定", file=sys.stderr)
        return 2

    env, np = of.make_env(rom)
    env.reset()
    start = of.bits(np, start=True)
    idle = of.bits(np)

    def ram(addr):
        return int(env.ram[addr])

    def timer_value():
        return ram(0x7F8) * 100 + ram(0x7F9) * 10 + ram(0x7FA)

    phase = 0        # 0=标题，1=OperMode 已变 1，2=玩家位置被清零过
    started = False
    base = None
    print("t,timer,ctrl,player_x")
    for f in range(args.frames * 4 + 1200):
        # 按住 Start 会让 GameMenuRoutine 反复开局，只按两帧
        press = (not started) and f in (args.press_start_at, args.press_start_at + 2)
        env._frame_advance(start if press else idle)
        mode = ram(0x770)
        if not started:
            if phase == 0:
                if mode == 1:
                    phase = 1
            elif phase == 1:
                if ram(0x86) == 0 and ram(0xCE) == 0:
                    phase = 2
            if phase == 2 and mode == 1 and ram(0x86) == 0x28 and ram(0xCE) == 0xB0:
                started = True
                base = f
                print("0,%d,%d,%d" % (timer_value(), ram(0x787), ram(0x86)))
            continue
        t = f - base
        if t > args.frames:
            break
        print("%d,%d,%d,%d" % (t, timer_value(), ram(0x787), ram(0x86)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
