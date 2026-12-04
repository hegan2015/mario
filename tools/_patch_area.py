#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""一次性补丁：AreaDecoder 补 CastleObject（跳转表下标 18）+ 修 ChkMTLow 索引 bug。

所有锚点取自 src/model/AreaDecoder.java 原文，断言失败即中止；数值与行号
均按 tools/ref/smbdis.asm 核对过，见各处注释。
"""
import sys

P = 'src/model/AreaDecoder.java'
src = open(P, encoding='utf-8').read()


def sub(old, new):
    global src
    n = src.count(old)
    if n != 1:
        print('锚点出现 %d 次，中止：%r' % (n, old[:70]))
        sys.exit(1)
    src = src.replace(old, new)


# ---------------------------------------------------------------- 1) 下标常量
# 跳转表 smbdis.asm:3493-3499：特殊行 $0f 段依次 EndlessRope(16)、
# BalancePlatRope(17)、CastleObject(18)、StaircaseObject(19)、ExitPipe(20)。
# 现有 IDX_STAIRCASE = 19 正好对上，故城堡补 18。
sub(
    "    private static final int IDX_QB_ROW_LOW = 15;\n",
    "    private static final int IDX_QB_ROW_LOW = 15;\n"
    "    private static final int IDX_CASTLE = 18;\n",
)

# ---------------------------------------------------------------- 2) 城堡数据表
sub(
    "    private static final int[] STAIRCASE_ROW = {3, 3, 4, 5, 6, 7, 8, 9, 10};\n",
    "    private static final int[] STAIRCASE_ROW = {3, 3, 4, 5, 6, 7, 8, 9, 10};\n"
    "\n"
    "    /**\n"
    "     * 城堡图形，11 行 × 5 列 metatile。逐字节照抄 asm:3700 {@code CastleMetatiles}。\n"
    "     *\n"
    "     * <p>表是<b>水平镜像</b>存的：$46/$48 在 Palette1_MTiles（asm:2174-2186）里分别是\n"
    "     * castle window left / right，而表第 2 行写的是 {@code $00,$48,$47,$46,$00}——\n"
    "     * 「左」位置放的是 right 窗。只有镜像后才两窗归位，故渲染时列序要反过来。\n"
    "     */\n"
    "    private static final int[] CASTLE_METATILES = {\n"
    "        0x00, 0x45, 0x45, 0x45, 0x00,\n"
    "        0x00, 0x48, 0x47, 0x46, 0x00,\n"
    "        0x45, 0x49, 0x49, 0x49, 0x45,\n"
    "        0x47, 0x47, 0x4a, 0x47, 0x47,\n"
    "        0x47, 0x47, 0x4b, 0x47, 0x47,\n"
    "        0x49, 0x49, 0x49, 0x49, 0x49,\n"
    "        0x47, 0x4a, 0x47, 0x4a, 0x47,\n"
    "        0x47, 0x4b, 0x47, 0x4b, 0x47,\n"
    "        0x47, 0x47, 0x47, 0x47, 0x47,\n"
    "        0x4a, 0x47, 0x4a, 0x47, 0x4a,\n"
    "        0x4b, 0x47, 0x4b, 0x47, 0x4b,\n"
    "    };\n"
    "    /** 城堡宽 5 列：原版把长度固定为 4（asm:3716 {@code ldy #$04}），长度 4→0 共 5 列。 */\n"
    "    private static final int CASTLE_COLUMNS = 5;\n"
    "    /** 城堡最末行 + 1：原版 $06 载入 $0b（asm:3722），画到第 10 行即止（asm:3735）。 */\n"
    "    private static final int CASTLE_ROW_LIMIT = 11;\n"
    "    /** 原版在城堡倒数第二列的第 10 行补一块砖挡住玩家（asm:3765-3766）。 */\n"
    "    private static final int CASTLE_STOP_BRICK_COL = 3;\n"
    "    private static final int CASTLE_STOP_BRICK_ROW = 10;\n"
    "    private static final int CASTLE_STOP_BRICK_METATILE = 0x52;\n",
)

# ---------------------------------------------------------------- 3) 分派
sub(
    "            case IDX_STAIRCASE:\n",
    "            case IDX_CASTLE:\n"
    "                renderCastle(buf, o);\n"
    "                return;\n"
    "            case IDX_STAIRCASE:\n",
)

# ---------------------------------------------------------------- 4) 渲染实现
sub(
    "    private static void renderUnder(int[][] buf, int row, int col, int metatile, int count) {\n",
    "    /**\n"
    "     * 城堡。照 asm:3713 {@code CastleObject}。\n"
    "     *\n"
    "     * <p>原版逐列画：屏幕列每前进一格，{@code AreaObjectLength} 就从 4 递减到 0\n"
    "     *（asm:3720 用它当表内列偏移，asm:3353 每列 dec），所以第一列取的是表列 4。\n"
    "     * 纵向自 {@code $07}（b1 低半字节 = 起始行）画到第 10 行，每行表偏移 +5。\n"
    "     */\n"
    "    private static void renderCastle(int[][] buf, Obj o) {\n"
    "        int startRow = o.length; // b1 & 0x0f；1-1 为 6，即城堡房身 5 行(6..10)\n"
    "        int rows = CASTLE_ROW_LIMIT - startRow;\n"
    "        for (int i = 0; i < rows; i++) {\n"
    "            for (int col = 0; col < CASTLE_COLUMNS; col++) {\n"
    "                int tableCol = CASTLE_COLUMNS - 1 - col; // 表是镜像的，列序反过来\n"
    "                put(buf, startRow + i, o.column + col,\n"
    "                        CASTLE_METATILES[i * CASTLE_COLUMNS + tableCol]);\n"
    "            }\n"
    "        }\n"
    "        put(buf, CASTLE_STOP_BRICK_ROW, o.column + CASTLE_STOP_BRICK_COL,\n"
    "                CASTLE_STOP_BRICK_METATILE);\n"
    "    }\n"
    "\n"
    "    private static void renderUnder(int[][] buf, int row, int col, int metatile, int count) {\n",
)

# ------------------------------------------------- 5) 修 ChkMTLow 的下限表索引
sub(
    "                // 块缓冲落盘前的下限过滤：同一调色板里太小的编号视为空\n"
    "                if (mt < BLOCK_BUFF_LOW_BOUNDS[(mt & 0xc0) >> 6]) {\n",
    "                // 块缓冲落盘前的下限过滤。asm:3268-3282 ChkMTLow 取 mt 的 bit6\n"
    "                //（and #%11000000 / asl / rol 之后只剩 0 或 1）去查表，不是调色板号——\n"
    "                // 表后两项 $88/$c0 是取不到的死数据。按调色板号索引会把 $40-$7f 段\n"
    "                //（城堡 $45-$4b、绳索、栅栏）误当空块清掉。\n"
    "                if (mt < BLOCK_BUFF_LOW_BOUNDS[(mt & 0x40) >> 6]) {\n",
)

# 表注释里的出处行号改正
sub(
    "    /** 低于该值的同一调色板 metatile 不写进块缓冲。asm:4296 */\n",
    "    /** 低于该值的 metatile 不写进块缓冲，按 mt 的 bit6（$00-$7f / $80-$ff）取。asm:3295 */\n",
)

# ---------------------------------------------------------------- 6) 碰撞归类
sub(
    "            // 地形/实心块/管/问号块/旗杆：六面都挡\n"
    "            default:\n"
    "                return TileMap.Collision.SOLID;\n",
    "            // 地形、实心块、竖管、问号块、隐藏块、楼梯、城堡门口挡路砖：六面都挡\n"
    "            case 0x54: case 0x62: case 0x69: case 0x61:\n"
    "            case 0x52: // 地下/城堡关的地形与砖共用此 metatile，原版也分不开，暂按实心\n"
    "            case 0x10: case 0x11: case 0x12: case 0x13: case 0x14: case 0x15:\n"
    "            case 0xc0: case 0xc1: case 0x5f: case 0x60:\n"
    "                return TileMap.Collision.SOLID;\n"
    "            // 其余（城堡 $45-$4b 装饰、旗杆、水面等）不挡；旗杆待抓杆逻辑接管\n"
    "            default:\n"
    "                return TileMap.Collision.PASSABLE;\n",
)

open(P, 'w', encoding='utf-8').write(src)
print('补丁完成，新行数', src.count('\n'))
