#!/usr/bin/env python3
"""从原版 ROM 导出「逐帧玩家/相机」基准帧表（CSV），供 probe.DiffCli 比对。

为什么需要它：docs/06 §4 的 V6「逐帧差分」一直缺一份**原版跑出来的基准**。
本机没有 FCEUX/Mesen，`probe/DiffCli` 只能比两份自产帧表，证明不了「与原版一致」。
本脚本用 nes-py（纯 Python + C++ 后端的 NES 模拟器，可直接读 2KB RAM）
真跑 ROM，把每帧四个量导出成与 `scratch/diff-a.csv` 完全相同的四列格式：

    frame,playerXpx,playerYpx,cameraLeft

取值口径（全部换成本作的世界坐标，见 docs/04 §9）：
    playerXpx  = Player_PageLoc*256 + Player_X_Position   （原版 X 是屏幕内坐标，加页号才是世界坐标）
    playerYpx  = Player_Y_HighPos*256 + Player_Y_Position （原版 Y 是 8 位寄存器，
                                                          死亡下坠/掉坑会跨高位，只取低字节会在
                                                          y>255 时回绕成 3、7、12… 假分叉）
    cameraLeft = ScreenLeft_PageLoc*256 + ScreenLeft_X_Pos（屏幕左缘的世界坐标）

变量地址全部取自 tools/ref/smbdis.asm 的零页定义（行号见下），不猜：
    Player_X_Position   $86    smbdis.asm:303
    Player_Y_Position   $ce    smbdis.asm:326
    Player_PageLoc      $6d    smbdis.asm:295
    ScreenLeft_PageLoc  $071a  smbdis.asm:115
    ScreenLeft_X_Pos    $071c  smbdis.asm:117
    OperMode            $0770  smbdis.asm:69
    SavedJoypad1Bits    $06fc  smbdis.asm:54

用法：
    python3 tools/oracle_frames.py [-o out.csv] [--frames N]
                                  [--input right|runright|none|jumpright|stomp|pipe]
    ROM 路径默认按 run.sh 的探测顺序找，也可 --rom 指定。

    right     一直按住 →（走路）
    runright  一直按住 → + B（跑）
    none      不按
    jumpright 按住 →，每隔一段时间满跳一次
    stomp     按住 →，按相位起跳去踩敌人
    pipe      按住 → + B + ↓，A 按相位脉冲（进管）
    脚本口径必须与 probe/FrameTable 的入参一一对应，否则帧表不可比。

对齐约定：t=0 取「按 Start 之后、OperMode 变成 1 且玩家可动的第一帧」。
本作探针 probe/FrameTable 用同样的起点（世界建好后的第一帧），两边帧号才可比。
"""

import argparse
import os
import sys

# SMB 手柄位序：nes-py 的控制器缓冲是 8 个独立字节（各 1 bit）
A, B, SELECT, START, UP, DOWN, LEFT, RIGHT = range(8)

ADDR = {
    "player_x": 0x86,
    "player_y": 0xCE,
    "player_y_high": 0xB5,
    "player_page": 0x6D,
    "screen_left_page": 0x71A,
    "screen_left_x": 0x71C,
    "oper_mode": 0x770,
    "saved_joy1": 0x6FC,
    "player_state": 0x1D,
    "world_number": 0x75F,
    "level_number": 0x75C,
    # 下面 5 个是 docs/01-requirements.md R2.1 表里列出、但此前没进表的量。
    # 速度两个是**有符号**的 6502 字节：read() 原样返回 0..255，取符号要自己减 256。
    "player_x_sub": 0x705,      # Player_X_MoveForce（smbdis.asm:387）
    "player_y_sub": 0x433,      # Player_Y_MoveForce（smbdis.asm:362）
    "player_x_speed": 0x57,     # Player_X_Speed（smbdis.asm:284）
    "player_y_speed": 0x9F,     # Player_Y_Speed（smbdis.asm:311，与 SprObject_Y_Speed 同址）
    "frame_counter": 0x09,      # FrameCounter（smbdis.asm:51）
}

# run.sh 的探测顺序（与 --test/启动一致，避免两处口径漂移）
NAME_PATTERNS = ["*马里奥*", "*玛莉*", "*Mario*", "*SMB*"]


def find_rom(explicit=None):
    """按 run.sh 的优先级找 ROM：显式路径 → tools/rom → ~/游戏文件/小霸王rom → ~/Downloads。"""
    if explicit:
        return explicit
    dirs = ["tools/rom",
            os.path.expanduser("~/游戏文件/小霸王rom"),
            os.path.expanduser("~/Downloads")]
    for d in dirs:
        if not os.path.isdir(d):
            continue
        for name in sorted(os.listdir(d)):
            low = name.lower()
            if not low.endswith((".nes", ".chr")):
                continue
            if any(p.strip("*") in name for p in NAME_PATTERNS if p.strip("*") in name):
                return os.path.join(d, name)
    return None


def ascii_rom_path(rom_path):
    """把 ROM 软链到一个纯 ASCII 路径，绕开 nes-py C++ 端的宽字符→窄字符截断 bug。

    硬证据（本机实测）：`lib_nes_env` 的 `Initialize(wchar_t* path)` 里是
    `std::string rom_path(ws.begin(), ws.end())`——直接把 4 字节的 wchar_t **按字节**
    塞进 std::string。路径里只要有非 ASCII 字符（本机 ROM 名是「超级玛莉.NES」），
    得到的就是垃圾路径，`ifstream` 打不开 → PRG/CHR 全空 → 第一次 `Step` **段错误**
    （`python tools/oracle_frames.py` 退出码 139，无任何 Python 异常）。
    软链到 ASCII 路径后同一份 ROM 正常跑通。
    """
    if rom_path.isascii():
        return rom_path
    import tempfile
    tmpdir = tempfile.mkdtemp(prefix="smb-oracle-")
    link = os.path.join(tmpdir, "rom.nes")
    if not os.path.exists(link):
        os.symlink(os.path.abspath(rom_path), link)
    return link


def make_env(rom_path):
    """构造 nes-py 环境，并绕开 numpy>=2 下 nes_py/_rom.py 的 uint8 溢出 bug。"""
    import numpy as np
    import nes_py._rom as rom_mod

    # prg_rom_stop 里 `self.prg_rom_size * 2**10` 在 numpy 2 下会 OverflowError
    # （prg_rom_size 是 np.uint8）。显式转 int 即等价且无副作用。
    # prg/chr 的 `size * 2**10` 在 numpy 2 下会 OverflowError（size 是 np.uint8）。
    # 显式转 int 即等价且无副作用。
    rom_mod.ROM.prg_rom_stop = property(
        lambda self: self.prg_rom_start + int(self.prg_rom_size) * 2 ** 10)
    rom_mod.ROM.chr_rom_stop = property(
        lambda self: self.chr_rom_start + int(self.chr_rom_size) * 2 ** 10)

    from nes_py.nes_env import NESEnv
    env = NESEnv(ascii_rom_path(rom_path))
    return env, np


def bits(np, **kw):
    """按 nes-py 的控制器缓冲口径打包：一个字节，位序 A,B,Select,Start,Up,Down,Left,Right。"""
    mask = 0
    for name, idx in (("a", A), ("b", B), ("select", SELECT), ("start", START),
                      ("up", UP), ("down", DOWN), ("left", LEFT), ("right", RIGHT)):
        if kw.get(name):
            mask |= 1 << idx
    return np.array([mask], dtype=np.uint8)


def read(env, key):
    return int(env.ram[ADDR[key]])


# 「右跑 + 周期跳」脚本。两侧必须用**同一份规则**，否则比对的是脚本差异不是物理差异：
# 从 t=1 起，每 JUMP_PERIOD 帧的前 JUMP_HOLD 帧按住 A（满跳够长），其余帧按右不按 A。
# 60 帧一次 = 约 1 秒一次，1-1 首屏能覆盖起跳、撞砖、踩 Goomba 三类事件。
JUMP_PERIOD = 60
JUMP_HOLD = 12


def jump_down(t):
    """t 帧是否按住 A（t=0 是锚点帧，未按键）。"""
    if t <= 0:
        return False
    return ((t - 1) % JUMP_PERIOD) < JUMP_HOLD


# 「踩敌」脚本：一直按右，只在 t ∈ [STOMP_PHASE, STOMP_PHASE + JUMP_HOLD) 按一次 A。
# 相位是**扫出来的**（.tmp/stomp_phase2.py 扫 0..200），不是手调：判据是原版
# Goomba 的 Enemy_State 变 $04（被踩扁）、StompChainCounter 变 1、玩家 Y 速度转 $fc。
# 实测 t=196 在 x=303 踩到 1-1 首屏那只 Goomba（它从 x=352 一路左移过来）。
# jumpright 每 60 帧一次满跳会**跨过**它（实测 900 帧内原版分数零跳变），
# 也就是说踩敌判定的正向路径此前完全没有差分覆盖，这条脚本补的就是这个洞。
STOMP_PHASE = 160


def stomp_down(t):
    """t 帧是否按住 A（踩敌脚本：只在 STOMP_PHASE 处跳一次）。"""
    if t <= 0:
        return False
    return STOMP_PHASE <= t < STOMP_PHASE + JUMP_HOLD


# 「进管」脚本：一直按右 + 跑(B) + 下，A 按周期脉冲。
#
# 为什么必须跑 + 跳才到得了管口：1-1 首屏那只 Goomba 从 x=352 一路左移，只按右实测
# 900 帧全程停在 x=297 被它挡死，走不到 col 57 那根可进入竖管（世界 X≈912）。
# 周期跳能越过它继续右进。
#
# 「下」全程按住是安全的：原版 checkPipeEntry（asm:12270-12283）只在玩家贴身地面、
# 且双脚 metatile 恰为 $10/$11 时才消费 ↓，地面行走时按 ↓ 没有任何副作用
# （本作 World.java:3885 同样只在那里读 down）。一落到管口就自动进管，不必猜相位。
#
# period/hold/phase 是扫出来的（.tmp/PipeHunt6.java 在本作模型上扫 37×35×8 组）：
# 最早在第 692 帧进入竖管下钻。
PIPE_PERIOD = 37
PIPE_HOLD = 35
PIPE_PHASE = 4


def pipe_down(t):
    """t 帧是否按住 A（进管脚本：几乎全程按住 A，每周期末尾松 2 帧造出按下沿）。"""
    if t <= 0:
        return False
    return ((t - 1 + PIPE_PHASE) % PIPE_PERIOD) < PIPE_HOLD


# 与本作 probe.FrameTable.dumpJumpSegmented 对齐的两条口径（缺一条都会把脚本差算成物理差）：
#   1) 帧号相对「段起点」——玩家被摆回出生点/半程点的那一行。原版黑屏长度随区间计时器相位
#      浮动（1-1 实测 155…164 帧），用绝对帧号驱动 A 键必然错相。
#   2) 原版按键在 NMI 帧末由 ReadJoypads 写 SavedJoypad1Bits（asm:780，NonMaskableInterrupt
#      内），下一帧的 GameCoreRoutine 才消费；本作 World.step 当帧生效。
#      故本作第 f 步吃脚本第 f-1 帧的值（等价于脚本整体延后一帧）。


def dump(rom_path, frames, input_mode, out_path, press_start_at=30):
    env, np = make_env(rom_path)
    # 必须先 reset：nes-py 的 C++ 后端在构造时**不会**执行 cpu.reset()，
    # PC 停在 $0000，第一步就 BRK→IRQ 向量 $fff0 空转，随后在别处段错误。
    # （本机实测：不 reset 时 `_frame_advance` 第一次调用即 SIGSEGV 退出码 139。）
    env.reset()
    idle = bits(np)
    right = bits(np, right=True)
    start = bits(np, start=True)

    rows = []
    started = False
    start_frame = None
    t = 0
    anchor = 0        # 段起点（行号）：第 1 段从 0 起；每次摆位后更新
    prev_zero = False  # 上一行（x,y）=（0,0）→ 在重进流水线里，本帧不按键
    # 0 = 还在标题；1 = OperMode 已变 1（玩家对象还没重填）；2 = 玩家位置被清零过
    phase = 0
    for f in range(frames * 4 + 1200):
        if not started:
            # 标题画面停一会儿再按 Start：只按两帧就松手——按住不放会让
            # GameMenuRoutine 反复开局（实测按住会先把玩家摆到起点又清零重来）。
            action = start if f in (press_start_at, press_start_at + 2) else idle
        else:
            if input_mode == "right":
                action = right
            elif input_mode == "runright":
                # 右 + B：一直跑。对应 probe/FrameTable 的 runright 脚本。
                action = idle if prev_zero else bits(np, right=True, b=True)
            elif input_mode == "jumpright":
                action = idle if prev_zero else bits(
                    np, right=True, a=jump_down(t - anchor))
            elif input_mode == "stomp":
                action = idle if prev_zero else bits(
                    np, right=True, a=stomp_down(t - anchor))
            elif input_mode == "pipe":
                # 右 + 跑 + 下常按，A 按周期脉冲（相位详见 pipe_down 注释）
                action = idle if prev_zero else bits(
                    np, right=True, b=True, down=True, a=pipe_down(t - anchor))
            else:
                action = idle
        env._frame_advance(action)

        mode = read(env, "oper_mode")
        if not started:
            if phase == 0:
                if mode == 1:
                    phase = 1
            elif phase == 1:
                # 原版进 OperMode=1 后会把玩家位置清零重填（标题画面那局 1-1 的
                # $(40,176) 先被清掉），见过清零才算真正开局，否则会把标题残留值当锚点。
                if read(env, "player_x") == 0 and read(env, "player_y") == 0:
                    phase = 2
            # 锚点不是「OperMode 变 1」——那是 GameRoutines 入口，玩家对象还没填。
            # 而且开局过程中 player_x/y 会先被写一次 $(40,176) 又被清零（实测
            # 原版在 f=183 有一帧 40/176、f=184 回到 0/0、f=194 起才稳定 40/176），
            # 故要求**连续两帧**都是「mode=1 且 x=40,y=176」才算开局，取第一帧。
            ok = (phase == 2 and mode == 1 and read(env, "player_x") == 0x28
                  and read(env, "player_y") == 0xB0)
            if os.environ.get("ORACLE_DEBUG"):
                print("[dbg] f=%d mode=%d x=$%02x y=$%02x ok=%s"
                      % (f, mode, read(env, "player_x"), read(env, "player_y"), ok),
                      flush=True)
            if ok:
                started = True
                # t=0 就是这一帧（第二个连续 ok 帧，尚未按右），与本作
                # probe.FrameTable 的 frame 0（世界建好、还没 step）同义；
                # 下一帧起 action=right，记作 t=1（= step 一次之后）。
                start_frame = f
                px = read(env, "player_page") * 256 + read(env, "player_x")
                cam = read(env, "screen_left_page") * 256 + read(env, "screen_left_x")
                rows.append((0, px, 0xB0, cam))
                t = 1
                if t > frames:
                    break
            prev_ok = ok
            continue

        px = read(env, "player_page") * 256 + read(env, "player_x")
        # Player_Y_HighPos 是**状态标记**不是高位字节：1=屏内(0..255)、2=已掉出下沿。
        # 掉出后 Y 低字节继续按 8 位回绕（255→3→7…），真实下落位移要补回 256。
        yh = read(env, "player_y_high")
        py = read(env, "player_y") + (max(0, yh - 1) * 256)
        cam = read(env, "screen_left_page") * 256 + read(env, "screen_left_x")
        # 段起点：重进流水线（坐标读作 0/0）之后玩家被摆回出生点那一行，
        # 与 probe.FrameTable.dumpJumpSegmented 里「reloading() 由真变假那一帧」同义。
        if prev_zero and px == 0x28 and py == 0xB0:
            anchor = t
        prev_zero = (px == 0 and py == 0)
        rows.append((t, px, py, cam))
        t += 1
        if t > frames:
            break

    if start_frame is not None:
        print("开局锚点：原版第 %d 帧（mode=1 且 x=40,y=176）" % start_frame)

    with open(out_path, "w", encoding="ascii") as f:
        f.write("frame,playerXpx,playerYpx,cameraLeft\n")
        for r in rows:
            f.write("%d,%d,%d,%d\n" % r)
    return len(rows)


def main(argv):
    ap = argparse.ArgumentParser(description="从原版 ROM 导出逐帧基准帧表")
    ap.add_argument("--rom", help="ROM 路径（默认按 run.sh 顺序探测）")
    ap.add_argument("-o", "--out", default="scratch/oracle.csv", help="输出 CSV")
    ap.add_argument("--frames", type=int, default=600,
                    help="最大帧号（与原版/本作都按 0 起算，故导出 --frames+1 行）")
    ap.add_argument("--input", default="right",
                    choices=["right", "runright", "none", "jumpright", "stomp", "pipe"],
                    help="按键脚本：right=一直按右，runright=一直按右+跑（B），none=不动，"
                         "jumpright=一直按右且每 %d 帧按住 A %d 帧，"
                         "stomp=一直按右且只在第 %d 帧起按住 A %d 帧（踩敌），"
                         "pipe=一直按右+跑+下且 A 按 %d/%d 周期脉冲（进竖管）"
                         % (JUMP_PERIOD, JUMP_HOLD, STOMP_PHASE, JUMP_HOLD,
                            PIPE_HOLD, PIPE_PERIOD))
    args = ap.parse_args(argv)

    rom = find_rom(args.rom)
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
