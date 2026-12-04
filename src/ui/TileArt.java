package ui;

/**
 * 手绘图块点阵：把 CHR tile 号映射成一块可辨认的 8×8 图案。
 *
 * <p><b>为什么需要这一层</b>：真实点阵在 CHR ROM 里，{@code smbdis.asm} 全文没有
 * 图块点阵（只有 tile 号映射 {@link MetatileGraphics}）。在没有合法 ROM 的前提下，
 * 原来的占位实现只能用「棋盘格 / 全色填充」填充，结果整关地面、砖块、水管、金币
 * 在画面上几乎无法区分，看起来就是一片噪声。
 *
 * <p>本类按 {@link MetatileGraphics} 各条目自带的语义注释（那些注释是原版 ROM 的
 * 原始注释的转录）把 tile 号归类，再按类别手绘规则图形：砖块画砖缝、地面画石块、
 * 水管画管身与高光、金币画椭圆。这是<b>自绘</b>，不是从 ROM 复制点阵。
 *
 * <p><b>调色板约束</b>：NES 硬件只把<b>索引 0</b> 强制成通用背景色
 * （{@link NesPalette#color} 里 {@code slot == 0} 走 {@code $3F00}），索引 3 是
 * 一个正常颜色。地面/地下/城堡关的地形子调色板里 3 号位恰好都是深色
 * （{@link NesPalette#GROUND} 前四组均为 {@code $0f} 黑），所以图案用
 * 索引 3 画砖缝与描边、1/2 画主体与高光，0 留作透明。
 *
 * <p><b>为什么要知道象限</b>：一个 metatile 是 2×2 个 8×8 tile，砖缝的错位、
 * 金币的椭圆、水管的管口都要跨 tile 才画得对。{@link ChrSheet#drawMetatile}
 * 会把 0..3 传给本类（0=左上、1=左下、2=右上、3=右下）。
 */
public final class TileArt {

    private TileArt() {}

    /** 图块类别。分类依据是 {@link MetatileGraphics} 表内各条目的语义注释。 */
    private enum Family {
        /** {@code $24} 空白 tile，原版用于隐藏块、空白块。 */
        BLANK,
        /** {@code $26} 天空填充，管身右半的上半格等。 */
        SKY,
        /** {@code $27} 纯黑实心，城堡窗洞、入口内部。 */
        DARK,
        /** {@code $45/$47} 可打碎砖块。 */
        BRICK,
        /** {@code $b4-$b7} 地面石块（cracked rock terrain）。 */
        ROCK,
        /** {@code $ab-$ae} 立体实心块（阶梯、白墙）。 */
        BLOCK3D,
        /** {@code $53-$56} 金币。 */
        COIN,
        /** {@code $60/$61/$64/$65} 水管管口。 */
        PIPE_RIM,
        /** {@code $68/$69} 水管管身。 */
        PIPE_SHAFT,
        /** {@code $a2/$a3} 旗杆杆身。 */
        POLE,
        /** {@code $9d/$9e} 城堡顶部（带垛口）。 */
        CASTLE_TOP,
        /** {@code $2f/$3d} 旗杆顶球。 */
        BALL,
        /** 未收录的 tile，画通用带边框方块。 */
        GENERIC,
    }

    /** 按 tile 号归类。范围全部出自 {@link MetatileGraphics} 的四张表。 */
    private static Family familyOf(int tile) {
        return switch (tile) {
            case 0x24 -> Family.BLANK;
            case 0x26 -> Family.SKY;
            case 0x27 -> Family.DARK;
            case 0x45, 0x47 -> Family.BRICK;
            case 0xb4, 0xb5, 0xb6, 0xb7 -> Family.ROCK;
            case 0xab, 0xac, 0xad, 0xae -> Family.BLOCK3D;
            case 0x53, 0x54, 0x55, 0x56 -> Family.COIN;
            case 0x60, 0x61, 0x64, 0x65 -> Family.PIPE_RIM;
            case 0x68, 0x69 -> Family.PIPE_SHAFT;
            case 0xa2, 0xa3 -> Family.POLE;
            case 0x9d, 0x9e -> Family.CASTLE_TOP;
            case 0x2f, 0x3d -> Family.BALL;
            default -> Family.GENERIC;
        };
    }

    /** 该 tile 是否有专门手绘的图案（否则走通用方块）。 */
    public static boolean hasArt(int tile) {
        return familyOf(tile) != Family.GENERIC;
    }

    /**
     * 取一个 tile 的点阵，64 个调色板索引，行优先。
     *
     * @param tile CHR tile 号
     * @param quad 该 tile 在 metatile 里的位置：0=左上 1=左下 2=右上 3=右下
     */
    public static int[] pattern(int tile, int quad) {
        int[] out = new int[ChrSheet.TILE_SIZE * ChrSheet.TILE_SIZE];
        Family f = familyOf(tile);
        for (int y = 0; y < ChrSheet.TILE_SIZE; y++) {
            for (int x = 0; x < ChrSheet.TILE_SIZE; x++) {
                // 折算成 16×16 metatile 内的大坐标，跨 tile 的图案才能对齐
                int gx = ((quad & 2) != 0 ? 8 : 0) + x;
                int gy = ((quad & 1) != 0 ? 8 : 0) + y;
                out[y * ChrSheet.TILE_SIZE + x] = shade(f, tile, gx, gy);
            }
        }
        return out;
    }

    /** 单个像素的调色板索引。gx/gy 是 16×16 metatile 内的坐标。 */
    private static int shade(Family f, int tile, int gx, int gy) {
        return switch (f) {
            case BLANK, SKY -> 0;

            case DARK -> 1;

            // 砖缝：每 4 行一道横缝，竖缝隔层错位（奇数层在 x%8==3，偶数层在 x%8==7）
            case BRICK -> {
                if (gy % 4 == 0) {
                    yield 3;
                }
                boolean oddLayer = (gy / 4) % 2 == 1;
                int vMortar = oddLayer ? 3 : 7;
                if (gx % 8 == vMortar) {
                    yield 3;
                }
                yield gy % 4 == 1 ? 1 : 2;
            }

            // 地面石块：8px 网格的砖缝（索引 3 = 深色缝），块内左上打亮，其余为主体色
            case ROCK -> {
                if (gy % 8 == 0 || gx % 8 == 7) {
                    yield 3;
                }
                yield (gy % 8 == 1 || gx % 8 == 1) ? 1 : 2;
            }

            // 立体实心块：整块一个 16×16，四周深色描边；上/左一条高光形成斜面
            case BLOCK3D -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 3;                     // 描边
                }
                yield (gy <= 1 || gx <= 1) ? 1 : 2;
            }

            // 金币：16×16 内的椭圆，中间留一道竖向暗槽
            case COIN -> {
                double dx = (gx - 7.5) / 5.0;
                double dy = (gy - 7.5) / 7.0;
                if (dx * dx + dy * dy > 1.0) {
                    yield 0;
                }
                yield Math.abs(gx - 7.5) < 1.5 ? 2 : 1;
            }

            // 水管管口：上 4 行是管口的粗边，下面是管身；左侧竖向高光，两侧描边
            case PIPE_RIM -> {
                if (gx == 0 || gx == 15 || gy == 4) {
                    yield 3;                     // 两侧描边 + 管口与管身的分界
                }
                yield (gx >= 2 && gx <= 4) ? 2 : 1;   // 竖向高光
            }

            case PIPE_SHAFT -> {
                if (gx == 0 || gx == 15) {
                    yield 3;
                }
                yield (gx >= 2 && gx <= 4) ? 2 : 1;
            }

            // 旗杆杆身：正中一根 2px 宽的杆
            case POLE -> (gx == 7 || gx == 8) ? 1 : 0;

            // 城堡顶部：上 4 行是垛口（隔 4px 一个缺口），下面接砖墙
            case CASTLE_TOP -> {
                if (gy < 4) {
                    yield (gx % 8) < 4 ? 1 : 0;
                }
                yield gy == 4 ? 3 : 1;
            }

            // 旗杆顶球：球心在 (7.5, 11.5)、半径 4.5 的圆
            case BALL -> {
                double dx = gx - 7.5;
                double dy = gy - 11.5;
                yield dx * dx + dy * dy <= 20.25 ? 1 : 0;
            }

            // 通用方块：带边框，并按 tile 号在不同位置打一个缺口，保证不同 tile 可区分
            case GENERIC -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 2;
                }
                int mx = 2 + (tile & 3) * 3;
                int my = 2 + ((tile >> 2) & 3) * 3;
                yield (gx / 2 == mx / 2 && gy / 2 == my / 2) ? 0 : 1;
            }
        };
    }
}
