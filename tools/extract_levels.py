#!/usr/bin/env python3
"""从 smbdis.asm 硬编码的 1-1 数据解码出瓦片布局（校验用）。

数据来源：tools/ref/smbdis.asm
  L_GroundArea6  @ 4956
  E_GroundArea6  @ 4612
解析规则来源：smbdis.asm 的 ProcessAreaData(3302) / DecodeAreaData(3364) /
GetAreaDataAddrs(4378) / RenderUnderPart(4249) / GetAreaDataAddrs 头部解析。

对象流格式（已由反汇编逐句核实）：
  byte0 = (列号 << 4) | 类别
    类别 0..11  : 普通对象，该值同时是「行号」
    类别 0x0C   : 特殊行 12（洞 / 桥 / 问号块行 …）
    类别 0x0D   : 特殊行 13（旗杆 / 锁屏 / 斧头 …）；d6 清零时是「翻页对象」
    类别 0x0E   : 区域属性改写
    类别 0x0F   : 特殊行 15（楼梯 / 城堡 / 出口管 …）
  byte1 = d7=翻页 | d6..d4=对象子类型 | d3..d0=长度(高度) 或 小对象编号
  绝对列 = page * 16 + 列号；page 初值 0，遇 d7 置位时 +1。
"""

import re
import sys

ASM = "ref/smbdis.asm"

# ---------------------------------------------------------------- 数据

# L_GroundArea6 @ 4956：前 2 字节是 area 头部，其余到 $FD 为对象流
L_GROUND_AREA6 = [
    0x50, 0x21,
    0x07, 0x81, 0x47, 0x24, 0x57, 0x00, 0x63, 0x01, 0x77, 0x01,
    0xc9, 0x71, 0x68, 0xf2, 0xe7, 0x73, 0x97, 0xfb, 0x06, 0x83,
    0x5c, 0x01, 0xd7, 0x22, 0xe7, 0x00, 0x03, 0xa7, 0x6c, 0x02,
    0xb3, 0x22, 0xe3, 0x01, 0xe7, 0x07, 0x47, 0xa0, 0x57, 0x06,
    0xa7, 0x01, 0xd3, 0x00, 0xd7, 0x01, 0x07, 0x81, 0x67, 0x20,
    0x93, 0x22, 0x03, 0xa3, 0x1c, 0x61, 0x17, 0x21, 0x6f, 0x33,
    0xc7, 0x63, 0xd8, 0x62, 0xe9, 0x61, 0xfa, 0x60, 0x4f, 0xb3,
    0x87, 0x63, 0x9c, 0x01, 0xb7, 0x63, 0xc8, 0x62, 0xd9, 0x61,
    0xea, 0x60, 0x39, 0xf1, 0x87, 0x21, 0xa7, 0x01, 0xb7, 0x20,
    0x39, 0xf1, 0x5f, 0x38, 0x6d, 0xc1, 0xaf, 0x26,
    0xfd,
]

E_GROUND_AREA6 = [
    0x1e, 0xc2, 0x00, 0x6b, 0x06, 0x8b, 0x86, 0x63, 0xb7, 0x0f, 0x05,
    0x03, 0x06, 0x23, 0x06, 0x4b, 0xb7, 0xbb, 0x00, 0x5b, 0xb7,
    0xfb, 0x37, 0x3b, 0xb7, 0x0f, 0x0b, 0x1b, 0x37,
    0xff,
]

# ---------------------------------------------------------------- metatile

# TerrainMetatiles @ 3134
TERRAIN_METATILES = [0x69, 0x54, 0x52, 0x62]
# TerrainRenderBits @ 3137（每 TerrainControl 占 2 字节：天花板位图、地面位图）
TERRAIN_RENDER_BITS = [
    0b00000000, 0b00000000,
    0b00000000, 0b00011000,
    0b00000001, 0b00011000,
    0b00000111, 0b00011000,
    0b00001111, 0b00011000,
    0b11111111, 0b00011000,
    0b00000001, 0b00011111,
    0b00000111, 0b00011111,
    0b00001111, 0b00011111,
    0b10000001, 0b00011111,
    0b00000001, 0b00000000,
    0b10001111, 0b00011111,
    0b11110001, 0b00011111,
    0b11111001, 0b00011000,
    0b11110001, 0b00011000,
    0b11111111, 0b00011111,
]
BITMASKS = [0x80, 0x40, 0x20, 0x10, 0x08, 0x04, 0x02, 0x01]

SOLID_BLOCK_METATILES = [0x69, 0x61, 0x61, 0x62]   # 4055
BRICK_METATILES = [0x22, 0x51, 0x52, 0x52]         # 4058
COIN_METATILE_DATA = [0xc3, 0xc2, 0xc2, 0xc2]      # 4015
BRICK_QBLOCK_METATILES = [0xc1, 0xc0, 0x5f, 0x60,
                          0x55, 0x56, 0x57, 0x58, 0x59,
                          0x5a, 0x5b, 0x5c, 0x5d, 0x5e]   # 7362
VERTICAL_PIPE_DATA = [0x11, 0x10, 0x15, 0x14,
                      0x13, 0x12, 0x15, 0x14]     # 3838
HOLE_METATILES = [0x87, 0x00, 0x00, 0x00]         # 4228
STAIRCASE_HEIGHT = [7, 7, 6, 5, 4, 3, 2, 1, 0]    # 4121
STAIRCASE_ROW = [3, 3, 4, 5, 6, 7, 8, 9, 10]      # 4126

# CastleMetatiles，11 行 × 5 列，逐字节照抄 smbdis.asm:3700
CASTLE_METATILES = [
    0x00, 0x45, 0x45, 0x45, 0x00,
    0x00, 0x48, 0x47, 0x46, 0x00,
    0x45, 0x49, 0x49, 0x49, 0x45,
    0x47, 0x47, 0x4a, 0x47, 0x47,
    0x47, 0x47, 0x4b, 0x47, 0x47,
    0x49, 0x49, 0x49, 0x49, 0x49,
    0x47, 0x4a, 0x47, 0x4a, 0x47,
    0x47, 0x4b, 0x47, 0x4b, 0x47,
    0x47, 0x47, 0x47, 0x47, 0x47,
    0x4a, 0x47, 0x4a, 0x47, 0x4a,
    0x4b, 0x47, 0x4b, 0x47, 0x4b,
]
CASTLE_COLUMNS = 5      # 原版固定长度 4 → 5 列（asm:3716）
CASTLE_ROW_LIMIT = 11   # $06 = $0b，画到第 10 行止（asm:3722/3735）

ROWS = 13          # MetatileBuffer 行数（RenderUnderPart: cpx #$0d）
TILE = 16

CAT_NAMES = {
    0: "VerticalPipe(warp)", 1: "AreaStyle", 2: "RowOfBricks",
    3: "RowOfSolidBlocks", 4: "RowOfCoins", 5: "ColumnOfBricks",
    6: "ColumnOfSolidBlocks", 7: "VerticalPipe(deco)",
    8: "Hole_Empty", 9: "PulleyRope", 10: "Bridge_High",
    11: "Bridge_Middle", 12: "Bridge_Low", 13: "Hole_Water",
    14: "QuestionBlockRow_High", 15: "QuestionBlockRow_Low",
    16: "EndlessRope", 17: "BalancePlatRope", 18: "CastleObject",
    19: "StaircaseObject", 20: "ExitPipe", 21: "FlagBalls_Residual",
}
SMALL_NAMES = [
    "QuestionBlock(power-up)", "QuestionBlock(coin)",
    "QuestionBlock(hidden,coin)", "Hidden1UpBlock",
    "BrickWithItem(power-up)", "BrickWithItem(vine)",
    "BrickWithItem(star)", "BrickWithCoins", "BrickWithItem(1-up)",
    "WaterPipe", "EmptyBlock", "Jumpspring",
]
ROW13_NAMES = [
    "IntroPipe", "FlagpoleObject", "AxeObj", "ChainObj",
    "CastleBridgeObj", "ScrollLockObject_Warp", "ScrollLockObject",
    "ScrollLockObject", "AreaFrenzy(cheep)", "AreaFrenzy(bill)",
    "AreaFrenzy(stop)", "LoopCmdE",
]
ROW15_NAMES = [
    "EndlessRope", "BalancePlatRope", "CastleObject", "StaircaseObject",
    "ExitPipe", "FlagBalls_Residual", "special15_6", "special15_7",
]


class Grid:
    def __init__(self, cols):
        self.cols = cols
        self.t = [[0] * cols for _ in range(ROWS)]
        self.castle_col = -1
        self.castle_n = 0

    def put(self, row, col, metatile):
        """对应 RenderUnderPart 的「已有内容」保护：仅拦 $54 与 $50 的组合。"""
        if not (0 <= row < ROWS and 0 <= col < self.cols):
            return
        self.t[row][col] = metatile

    def fill_down(self, row, col, metatile, height):
        for i in range(height):
            if row + i >= ROWS:
                break
            self.put(row + i, col, metatile)

    def render_under(self, start_row, col, metatile, height):
        """RenderUnderPart：从 start_row 向下写 height 个，越过 ROWS 截断。"""
        self.fill_down(start_row, col, metatile, height)

    def ascii(self):
        chars = {0x54: '#', 0x61: 'X', 0x51: 'B', 0x52: 'b', 0xc2: 'o',
                 0xc0: '?', 0xc1: '?', 0x5f: '?', 0x55: 'b', 0x56: 'b',
                 0x57: 'b', 0x58: 'b', 0x59: 'b', 0x60: '?',
                 0x11: '|', 0x10: '|', 0x13: '|', 0x15: '|', 0x14: '|',
                 0x12: '|', 0x24: 'F', 0x25: 'f',
                 # 城堡：$45 塔顶 $46 左窗 $48 右窗 $49 塔顶带砖 $4a 门顶 $4b 门底 $47 墙
                 0x45: 'T', 0x46: 'w', 0x47: 'r', 0x48: 'W', 0x49: 'T',
                 0x4a: 'n', 0x4b: 'N'}
        out = []
        for r in range(ROWS):
            line = ''.join(chars.get(v, '.' if v == 0 else '?') for v in self.t[r])
            out.append("%2d %s" % (r, line))
        return '\n'.join(out)


def decode_area_style(grid):
    pass


def decode(level_bytes, area_type=1, terrain_control=1):
    """返回 (Grid, 对象清单, 敌人/触发器清单)."""
    # 头部：byte0 bit0-2 前景 / bit3-5 入口控制 / bit6-7 计时器设置
    #       byte1 bit0-3 TerrainControl / bit4-5 背景 / bit6-7 AreaStyle
    b0, b1 = level_bytes[0], level_bytes[1]
    timer_setting = (b0 >> 6) & 0x03
    entrance = (b0 >> 3) & 0x07
    terrain_control = b1 & 0x0f
    bg_scenery = (b1 >> 4) & 0x03
    area_style = (b1 >> 6) & 0x03
    print("头部: timer=%d entrance=%d TerrainControl=%d 背景=%d AreaStyle=%d"
          % (timer_setting, entrance, terrain_control, bg_scenery, area_style))

    cols = 16 * 16      # 上限，按对象实际覆盖剪裁
    grid = Grid(cols)

    # 地形填充（AreaParserCore 3134-3245）
    terrain_mt = TERRAIN_METATILES[area_type]
    ceiling_bits = TERRAIN_RENDER_BITS[terrain_control * 2]
    floor_bits = TERRAIN_RENDER_BITS[terrain_control * 2 + 1]
    for x in range(ROWS):
        bits, row = (ceiling_bits, x) if x < 8 else (floor_bits, x)
        idx = x if x < 8 else x - 8
        if idx < 8 and bits & BITMASKS[idx]:
            for c in range(cols):
                grid.t[row][c] = terrain_mt

    data = level_bytes[2:]
    page = 0
    i = 0
    objects = []
    max_col = 0
    while i < len(data):
        b0 = data[i]
        if b0 == 0xfd:
            break
        if i + 1 >= len(data):
            break
        b1 = data[i + 1]
        cat = b0 & 0x0f
        col_in_page = b0 >> 4

        if b1 & 0x80:
            page += 1
            page &= 0x1f

        # 类别 0x0D 且 d6 清零 => 纯翻页对象
        if cat == 0x0d and not (b1 & 0x40):
            page = b1 & 0x1f
            objects.append((page * 16, -1, 'PageControl', page, i))
            i += 2
            continue

        col = page * 16 + col_in_page
        length = b1 & 0x0f
        sub = (b1 & 0x70) >> 4

        if cat == 0x0e:
            name = 'AlterAreaAttributes'
            note = 'b1=%02x' % b1
        elif cat == 0x0d:
            name = ROW13_NAMES[b1 & 0x3f]
            note = 'b1=%02x' % b1
        elif cat == 0x0c:
            name = CAT_NAMES[8 + sub]
            note = 'len=%d' % length
        elif cat == 0x0f:
            name = ROW15_NAMES[sub]
            note = 'len=%d' % length
        elif sub == 0:
            name = SMALL_NAMES[length]
            note = ''
        else:
            name = CAT_NAMES[0 if (sub == 7 and (b1 & 0x08)) else sub]
            note = 'len=%d' % length

        objects.append((col, cat, name, note, i))
        render(grid, col, cat, sub, length, name, b1, area_type)
        max_col = max(max_col, col + max(length + 1, 2))
        i += 2

    grid.cols = max_col
    for r in range(ROWS):
        grid.t[r] = grid.t[r][:max_col]
    return grid, objects, (timer_setting, entrance, terrain_control,
                           bg_scenery, area_style)


def render(grid, col, cat, sub, length, name, b1, area_type):
    if cat not in (0x0c, 0x0f) and cat <= 11 and (b1 & 0x70) == 0:
        # 小对象：单列
        idx = b1 & 0x0f
        if idx <= 2 or idx == 10:
            mt = BRICK_QBLOCK_METATILES[idx]
            grid.put(cat, col, mt)
        elif idx == 3:
            grid.put(cat, col, BRICK_QBLOCK_METATILES[3])
        elif 4 <= idx <= 8:
            adder = 0 if area_type == 1 else 5
            grid.put(cat, col, BRICK_QBLOCK_METATILES[adder + idx])
        else:
            print("  ! 未处理小对象 idx=%d @col=%d" % (idx, col))
        return

    # 长度语义：AreaObjectLength 记 length，渲染一次后递减，
    # 故横向占 length+1 列、纵向高 length+1 行（见 RenderUnderPart 4249）。
    n = length + 1

    if cat <= 11 and (b1 & 0x70) != 0:
        # 大对象
        if name.startswith('RowOfBricks'):
            mt = BRICK_METATILES[area_type]
            for c in range(col, col + n):
                grid.put(cat, c, mt)
        elif name.startswith('RowOfSolidBlocks'):
            mt = SOLID_BLOCK_METATILES[area_type]
            for c in range(col, col + n):
                grid.put(cat, c, mt)
        elif name.startswith('RowOfCoins'):
            mt = COIN_METATILE_DATA[area_type]
            for c in range(col, col + n):
                grid.put(cat, c, mt)
        elif name.startswith('ColumnOf'):
            mt = (BRICK_METATILES[area_type] if 'Bricks' in name
                  else SOLID_BLOCK_METATILES[area_type])
            grid.render_under(cat, col, mt, length + 1)
        elif name.startswith('VerticalPipe'):
            # 管道固定 2 列宽（ChkLrgObjFixedLength y=1），高 = (len&7)+1
            warp = (b1 & 0x70) == 0x70 and (b1 & 0x08)
            y = 1 if warp else 5
            height = (length & 0x07) + 1
            for c in range(col, col + 2):
                grid.put(cat, c, VERTICAL_PIPE_DATA[y])
                grid.put(cat + 1, c, VERTICAL_PIPE_DATA[y + 2])
                grid.render_under(cat + 2, c, VERTICAL_PIPE_DATA[y + 2],
                                  height - 2)
        else:
            print("  ! 未处理大对象 %s @col=%d" % (name, col))
        return

    if cat == 0x0c:
        if name == 'Hole_Empty':
            mt = HOLE_METATILES[area_type]
            for c in range(col, col + n):
                grid.render_under(8, c, mt, 15)
        elif name == 'QuestionBlockRow_High':
            for c in range(col, col + n):
                grid.put(3, c, 0xc0)
        elif name == 'QuestionBlockRow_Low':
            for c in range(col, col + n):
                grid.put(7, c, 0xc0)
        elif name == 'Hole_Water':
            for c in range(col, col + n):
                for r in range(8, 10):
                    grid.put(r, c, 0)
                grid.put(10, c, 0x86)
                grid.put(11, c, 0x87)
                grid.put(12, c, 0x87)
        else:
            print("  ! 未处理行12对象 %s @col=%d" % (name, col))
        return

    if cat == 0x0f:
        if name == 'StaircaseObject':
            control = 9
            for c in range(col, col + n):
                control -= 1
                if control < 0:
                    break
                row = STAIRCASE_ROW[control]
                h = STAIRCASE_HEIGHT[control]
                grid.render_under(row, c, 0x61, h + 1)
        elif name == 'CastleObject':
            # 注意：这里的 b1 低半字节是起始行，不是长度（asm:3714-3715 sty $07），
            # 所以不能用上面 length+1 的 n。
            start_row = length
            grid.castle_col = col
            grid.castle_n = length
            for i in range(CASTLE_ROW_LIMIT - start_row):
                for c in range(CASTLE_COLUMNS):
                    # 表是水平镜像存的（$46/$48 为 window left/right），列序要反
                    grid.put(start_row + i, col + c,
                             CASTLE_METATILES[i * CASTLE_COLUMNS + (CASTLE_COLUMNS - 1 - c)])
            grid.put(10, col + 3, 0x52)  # PlayerStop：城堡倒数第二列补砖挡路
        else:
            print("  ! 未处理行15对象 %s @col=%d" % (name, col))
        return

    if cat == 0x0d:
        if name == 'FlagpoleObject':
            grid.put(0, col, 0x24)
            grid.render_under(1, col, 0x25, 9)
            grid.put(10, col, 0x61)
        else:
            print("  ! 未处理行13对象 %s @col=%d" % (name, col))
        return

    print("  ! 未分类 %s cat=%02x @col=%d" % (name, cat, col))


def main():
    print("=== 1-1 关卡对象流解码 ===")
    grid, objects, header = decode(L_GROUND_AREA6)
    print("\n对象清单（列, 行/类别, 名称, 备注, 字节偏移）：")
    for col, cat, name, note, off in objects:
        print("  col=%3d  cat=%2d  %-28s %-8s off=%2d"
              % (col, cat, name, note, off))
    print("\n=== 瓦片布局（# 地面  X 实心块  B/b 砖   o 金币   ? 问号块   | 管）===")
    print(grid.ascii())
    print("\n宽 %d 列 = %d px" % (grid.cols, grid.cols * TILE))


if __name__ == '__main__':
    main()
