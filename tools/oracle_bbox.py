#!/usr/bin/env python3
"""逐帧 dump 原版碰撞相关的原始内存：FrameCounter、玩家/敌人包围盒控制值与包围盒坐标。

用途：四列帧表看不出 1-1 第 192 帧分叉的成因（原版 297px / 本作 295px）。
本脚本直接读原版 RAM，得到「隔帧判据用的 FrameCounter 现值」「玩家 BoundBoxCtrl」
「槽 0 敌人的 BoundBoxCtrl」以及双方包围盒的四个坐标——把推演换成实测。

地址（tools/ref/smbdis.asm）：
    FrameCounter        $09      smbdis.asm:51
    Player_BoundBoxCtrl $0499    smbdis.asm:371
    Enemy_BoundBoxCtrl  $049a    smbdis.asm:372
    BoundingBox_UL/LR   $04ac/$04ae  smbdis.asm:440-441
      布局：玩家盒 UL_x=$04ac UL_y=$04ad LR_x=$04ae LR_y=$04af
            敌人槽 0 盒从 $04b0 起（每条 4 字节，先玩家后敌人）
    Enemy_X_Position    $87 / Enemy_PageLoc $6e

用法：python3 tools/oracle_bbox.py [--from 184] [--to 196]
"""

import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import oracle_frames as of  # noqa: E402

ADDR_START = 184


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--rom")
    ap.add_argument("--from", dest="frm", type=int, default=184)
    ap.add_argument("--to", dest="to", type=int, default=196)
    ap.add_argument("--press-start-at", type=int, default=30)
    ap.add_argument("--slots", action="store_true",
                    help="另打印全部 8 个敌人盒槽（$04b0+4n）与各槽 x/state，用于定位真正接触的那只")
    ap.add_argument("--input", default="right",
                    choices=["right", "none", "jumpright", "stomp"],
                    help="按键脚本，口径与 tools/oracle_frames.py 一致（jumpright 才需要逐帧对齐跳键相位）")
    args = ap.parse_args(argv)

    rom = of.find_rom(args.rom)
    env, np = of.make_env(rom)
    env.reset()
    idle = of.bits(np)
    right = of.bits(np, right=True)
    start = of.bits(np, start=True)
    ram = env.ram

    started = False
    phase = 0
    t = 0
    # 段起点相对帧号 + 重进期间不按键：与 tools/oracle_frames.py 的 jumpright 同口径，
    # 否则跳键相位差一帧就会被当成「包围盒/隔帧判据」的差异。
    anchor = 0
    prev_zero = False
    for f in range(4000):
        if not started:
            action = idle
        elif args.input == "right":
            action = right
        elif args.input == "jumpright":
            action = idle if prev_zero else of.bits(np, right=True, a=of.jump_down(t - anchor))
        elif args.input == "stomp":
            action = idle if prev_zero else of.bits(np, right=True, a=of.stomp_down(t - anchor))
        else:
            action = idle
        if not started and f in (args.press_start_at, args.press_start_at + 2):
            action = start
        env._frame_advance(action)

        mode = int(ram[0x770])
        if not started:
            if phase == 0:
                if mode == 1:
                    phase = 1
            elif phase == 1:
                if int(ram[0x86]) == 0 and int(ram[0xCE]) == 0:
                    phase = 2
            ok = (phase == 2 and mode == 1 and int(ram[0x86]) == 0x28
                  and int(ram[0xCE]) == 0xB0)
            if ok:
                started = True
                t = 1
            continue

        pxx = int(ram[0x6D]) * 256 + int(ram[0x86])
        pyy = int(ram[0xCE])
        if prev_zero and pxx == 0x28 and pyy == 0xB0:
            anchor = t
        prev_zero = (pxx == 0 and pyy == 0)
        if args.frm <= t <= args.to:
            fc = int(ram[0x09])
            pctl = int(ram[0x499])
            ectl = int(ram[0x49a])
            pul, puy = int(ram[0x4AC]), int(ram[0x4AD])
            plr, ply = int(ram[0x4AE]), int(ram[0x4AF])
            eul, euy = int(ram[0x4B0]), int(ram[0x4B1])
            elr, ely = int(ram[0x4B2]), int(ram[0x4B3])
            px = int(ram[0x6D]) * 256 + int(ram[0x86])
            ex = int(ram[0x6E]) * 256 + int(ram[0x87])
            ey = int(ram[0xCF])
            cam = int(ram[0x71A])
            ecb = int(ram[0x491])
            print("t=%3d FrameCounter=$%02x(%d) parity=%d cam=%d | player x=%d box[%d,%d]x[%d,%d] ctl=%d"
                  " | enemy0 x=%d y=%d box[%d,%d]x[%d,%d] ctl=%d st=%d cbits=$%02x"
                  % (t, fc, fc, fc & 1, cam, px, pul, plr, puy, ply, pctl,
                     ex, ey, eul, elr, euy, ely, ectl, int(ram[0x1E]), ecb))
            if args.slots:
                parts = []
                for n in range(8):
                    b = 0x4B0 + 4 * n
                    parts.append("%d:x%d bx[%d,%d]y[%d,%d] st%d"
                                 % (n, int(ram[0x87 + n]) | (int(ram[0x6e + n]) << 8),
                                    int(ram[b]), int(ram[b + 2]),
                                    int(ram[b + 1]), int(ram[b + 3]),
                                    int(ram[0x1e + n])))
                print("     slots " + " | ".join(parts))
        t += 1
        if t > args.to:
            break
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
