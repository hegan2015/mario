#!/usr/bin/env python3
"""把 src/model/LevelData.java 里的 34 张关卡流/敌人流逐字节对照真实 ROM 的 PRG。

为什么要单独一个工具：
    gen_area_data.py 只证明「Java 表 == smbdis.asm 文本」，那是同源自证。
    本工具往上顶一层：把表拿去真实 ROM 的 PRG 里搜，命中才算「本机 ROM 的关卡数据
    与我们的表逐字节一致」。这条证据比「抄 asm 抄得准」强，也是「逐帧对照原版」的
    前置条件——若连关卡数据都和 ROM 不符，帧表比对没有意义。

判据：
    每张表（以 $fd / $ff 终止符结尾）必须作为连续字节串出现在 32KB PRG 里。
    ROM 是 iNES：16 字节 header + PRG + CHR，PRG 的 CPU 地址 $8000-$ffff 映射到
    偏移 16..16+32768（PRG 就 32KB，单 bank，无需 bank 切换）。

用法：
    python3 tools/check_levels_against_rom.py [ROM 路径]
    默认取 run.sh 自动探测的同一位置：~/游戏文件/小霸王rom/超级玛莉.NES，其次 ./tools/rom/
    退出码 0 = 全部命中。

注：不打印 ROM 内容、不落盘任何 ROM 字节，只报命中偏移与表名。
"""

import glob
import os
import re
import sys

JAVA = os.path.join("src", "model", "LevelData.java")
PRG_OFF = 16
PRG_LEN = 32768

DEFAULT_CANDIDATES = [
    os.path.expanduser("~/游戏文件/小霸王rom/超级玛莉.NES"),
    os.path.expanduser("~/游戏文件/小霸王rom/超级玛莉.Nes"),
]


def find_rom(argv):
    if len(argv) > 1:
        return argv[1]
    for p in DEFAULT_CANDIDATES:
        if os.path.isfile(p):
            return p
    for pat in ("*马里奥*", "*玛莉*", "*Mario*", "*SMB*"):
        for ext in (".nes", ".NES"):
            hits = glob.glob(os.path.join("tools", "rom", pat + ext))
            if hits:
                return hits[0]
    return None


def parse_tables(path):
    """解析 LevelData.java 的两张二维表，返回 {'LEVELS': [(名称, 字节串)], 'ENEMY': [...]}。"""
    text = open(path, encoding="utf-8").read()
    out = {}
    for name in ("LEVELS", "ENEMY"):
        m = re.search(r"static final byte\[\]\[\] %s = \{(.*?)\n    \};" % name, text, re.S)
        if not m:
            raise SystemExit("解析失败：找不到 %s 表" % name)
        body = m.group(1)
        tables = []
        # 每张表以 // [n] 名字 开头，到下一个 // [ 或结尾为止
        chunks = re.split(r"\n        // \[(\d+)\] (\S+)", body)
        # chunks: [前缀, idx0, name0, 内容0, idx1, name1, 内容1, ...]
        for i in range(1, len(chunks), 3):
            idx, label, content = chunks[i], chunks[i + 1], chunks[i + 2]
            data = bytes(int(v, 16) for v in re.findall(r"\(byte\) 0x([0-9a-fA-F]{2})", content))
            tables.append((label, data))
        out[name] = tables
    return out


def main(argv):
    rom = find_rom(argv)
    if not rom:
        print("未找到 ROM（可用参数指定路径）")
        return 2
    raw = open(rom, "rb").read()
    if raw[:4] != b"NES\x1a":
        print("不是 iNES 文件：%s" % rom)
        return 2
    prg = raw[PRG_OFF:PRG_OFF + PRG_LEN]
    print("ROM: %s" % rom)
    print("PRG: %d 字节，header 后半段 PRG 页数 = %d" % (len(prg), raw[4]))

    tables = parse_tables(JAVA)
    bad = 0
    total = 0
    for name in ("LEVELS", "ENEMY"):
        rows = tables[name]
        print("\n== %s：%d 张表 ==" % (name, len(rows)))
        for i, (label, data) in enumerate(rows):
            total += 1
            if len(data) <= 2:
                # 空表（只有终止符，如 GroundArea10/16 的敌人流）：无从比对，
                # 别在 PRG 里搜一个 0xff —— 全 ROM 到处都是，那样命中是假阳性。
                print("  [N/A ] %-18s %3d 字节（空表，仅终止符，不参与比对）"
                      % (label, len(data)))
                total -= 1
                continue
            pos = prg.find(data)
            if pos < 0:
                # 退一步：只报前 8 字节是否出现过，便于判断是「整表不同」还是「差几个字节」
                head = prg.find(data[:8])
                where = "前 8 字节在 PRG 偏移 %d" % head if head >= 0 else "前 8 字节也没出现"
                print("  [MISS] %-18s %3d 字节，%s" % (label, len(data), where))
                bad += 1
            else:
                print("  [ OK ] %-18s %3d 字节 @ PRG 偏移 %d（CPU $%04x）"
                      % (label, len(data), pos, 0x8000 + pos))
    print("\n合计：命中 %d / %d，未命中 %d" % (total - bad, total, bad))
    return 0 if bad == 0 else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
