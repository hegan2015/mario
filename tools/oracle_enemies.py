#!/usr/bin/env python3
"""扩展版原版帧探针：在四列之外再导出全部敌人对象的坐标/状态。

为什么需要：`scratch/oracle-right.csv` 只有 `frame,playerXpx,playerYpx,cameraLeft`
四列，1-1 一直按右时两侧在第 192 帧分叉（原版 297px / 本作 295px），
而四列里看不出到底是「敌人位置不同」还是「碰撞判定的隔帧相位不同」——
必须把敌人对象也导出来才能定性。

地址全部取自 tools/ref/smbdis.asm 的零页/内存定义，不猜：
    Enemy_X_Position    $87（页面内像素 x，8 字节槽）  smbdis.asm:304
    Enemy_PageLoc       $6e                            smbdis.asm:296
    Enemy_Y_Position    $cf                            smbdis.asm:327
    Enemy_State         $1e                            smbdis.asm:275
    Enemy_Flag          $0f                            smbdis.asm:378
    Player_X_Position   $86 / Player_PageLoc $6d / Player_Y_Position $ce
    ScreenLeft_PageLoc  $071a / ScreenLeft_X_Pos $071c

用法：
    python3 tools/oracle_enemies.py [-o out.csv] [--frames N] [--input right|none]
输出列：
    frame,playerXpx,playerYpx,cameraLeft,enemies
    enemies 是 '|' 分隔的 `槽:世界x:y:state:flag`，槽号即对象缓冲下标，无敌人时为空。
"""

import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import oracle_frames as of  # noqa: E402  复用找 ROM / 构造环境 / 手柄位序

ENEMY_SLOTS = 8
ADDR = dict(of.ADDR)
ADDR.update({
    "enemy_x": 0x87,
    "enemy_page": 0x6E,
    "enemy_y": 0xCF,
    "enemy_state": 0x1E,
    "enemy_flag": 0x0F,
})


def dump(rom_path, frames, input_mode, out_path, press_start_at=30):
    env, np = of.make_env(rom_path)
    env.reset()
    idle = of.bits(np)
    right = of.bits(np, right=True)
    start = of.bits(np, start=True)

    rows = []
    started = False
    phase = 0
    t = 0
    # 与 tools/oracle_frames.py 的 jumpright 完全同口径（段起点相对帧号 + 重进期间不按键），
    # 否则敌人坐标的相位对不上本作 probe.EnemyTrace：A 键相位错一帧，敌人被踩的时机就变。
    anchor = 0
    prev_zero = False
    for f in range(frames * 4 + 1200):
        if not started:
            action = start if f in (press_start_at, press_start_at + 2) else idle
        else:
            if input_mode == "right":
                action = right
            elif input_mode == "jumpright":
                action = idle if prev_zero else of.bits(
                    np, right=True, a=of.jump_down(t - anchor))
            else:
                action = idle
        env._frame_advance(action)

        mode = int(env.ram[ADDR["oper_mode"]])
        if not started:
            if phase == 0:
                if mode == 1:
                    phase = 1
            elif phase == 1:
                if int(env.ram[ADDR["player_x"]]) == 0 and int(env.ram[ADDR["player_y"]]) == 0:
                    phase = 2
            ok = (phase == 2 and mode == 1
                  and int(env.ram[ADDR["player_x"]]) == 0x28
                  and int(env.ram[ADDR["player_y"]]) == 0xB0)
            if ok:
                started = True
                rows.append(row(env, 0))
                t = 1
                if t > frames:
                    break
            continue

        px = int(env.ram[ADDR["player_page"]]) * 256 + int(env.ram[ADDR["player_x"]])
        py = int(env.ram[ADDR["player_y"]])
        if prev_zero and px == 0x28 and py == 0xB0:
            anchor = t
        prev_zero = (px == 0 and py == 0)
        rows.append(row(env, t))
        t += 1
        if t > frames:
            break

    with open(out_path, "w", encoding="ascii") as fh:
        fh.write("frame,playerXpx,playerYpx,cameraLeft,enemies\n")
        for r in rows:
            fh.write(r + "\n")
    return len(rows)


def row(env, frame):
    ram = env.ram
    px = int(ram[ADDR["player_page"]]) * 256 + int(ram[ADDR["player_x"]])
    py = int(ram[ADDR["player_y"]])
    cam = int(ram[ADDR["screen_left_page"]]) * 256 + int(ram[ADDR["screen_left_x"]])
    parts = []
    for slot in range(ENEMY_SLOTS):
        flag = int(ram[ADDR["enemy_flag"] + slot])
        state = int(ram[ADDR["enemy_state"] + slot])
        # Enemy_Flag 为 0 表示空槽；state 的 d7/d5 是「已死/不可碰」标记，保留原值
        if flag == 0:
            continue
        wx = int(ram[ADDR["enemy_page"] + slot]) * 256 + int(ram[ADDR["enemy_x"] + slot])
        wy = int(ram[ADDR["enemy_y"] + slot])
        parts.append("%d:%d:%d:%d:%d" % (slot, wx, wy, state, flag))
    return "%d,%d,%d,%d,%s" % (frame, px, py, cam, "|".join(parts))


def main(argv):
    ap = argparse.ArgumentParser(description="导出原版逐帧玩家+敌人状态")
    ap.add_argument("--rom")
    ap.add_argument("-o", "--out", default="scratch/oracle-enemies.csv")
    ap.add_argument("--frames", type=int, default=300)
    ap.add_argument("--input", default="right", choices=["right", "none", "jumpright"])
    args = ap.parse_args(argv)

    rom = of.find_rom(args.rom)
    if not rom or not os.path.isfile(rom):
        print("找不到 ROM，可用 --rom 指定", file=sys.stderr)
        return 2
    d = os.path.dirname(args.out)
    if d:
        os.makedirs(d, exist_ok=True)
    n = dump(rom, args.frames, args.input, args.out)
    print("ROM: %s" % rom)
    print("导出 %d 帧 → %s" % (n, args.out))
    return 0 if n > 0 else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
