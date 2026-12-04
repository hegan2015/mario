package ui;

/**
 * 敌人精灵的点阵查表：Goomba / Koopa 的行走帧、扁帧、壳帧。
 *
 * <h2>为什么单独一个类，而不是并进 {@link SpriteArt}</h2>
 * {@code SpriteArt} 是按「CHR 图块号」组织的——玩家精灵由 {@code PlayerGraphicsTable}
 * 拆成 8×8 图块，渲染层只问「这个图块号长什么样」。敌人这边暂时没有对应的
 * 图块号表可用（{@code smbdis.asm} 只有对象号与行为，没有各敌人的 tile 编排），
 * 所以这里退一步，按「整只 16×N 的画面」组织。
 *
 * <h2>点阵是自绘占位，不是 ROM 提取</h2>
 * 真实敌人点阵在 CHR ROM 里，仓库不含任何版权像素。这里的图案是按经典轮廓
 * 手绘的占位图，字符直接写<b>精灵子调色板的颜色位</b>：
 * <ul>
 *   <li>{@code .} = 0 透明</li>
 *   <li>{@code 1} = 1 号位（地面关子调色板 5 的 {@code $1a} 绿）</li>
 *   <li>{@code 2} = 2 号位（{@code $30} 白）</li>
 *   <li>{@code 3} = 3 号位（{@code $27} 棕）</li>
 * </ul>
 *
 * <h2>坐标约定</h2>
 * 每只精灵的<b>左上角</b>画在 {@code (x, y)}，其中 {@code y} 是敌人判定盒顶边
 * （{@link model.Enemy#y()} 的语义，见 {@code Goomba.footPy = y + BOX_H}）。
 * 因此 Goomba（盒 16×16）画 16×16，行走中的 Koopa（盒 16×24）画 16×24，
 * 缩壳后的 Koopa（盒 16×16）画 16×16。尺寸必须与判定盒一致，否则玩家会觉得
 * 「明明没碰到却死了」。
 */
public final class EnemyArt {

    private EnemyArt() {}

    /** 所有敌人精灵的宽度（像素）：与原版敌人都是两格宽一致。 */
    public static final int W = 16;

    /** Goomba 高度：判定盒 {@code Goomba.BOX_H} = 16。 */
    public static final int GOOMBA_H = 16;

    /** 被踩扁的 Goomba 高度：原版扁帧只占下半身。 */
    public static final int GOOMBA_FLAT_H = 8;

    /** 行走中 Koopa 高度：判定盒 {@code Koopa.BOX_H} = 24（含头）。 */
    public static final int KOOPA_H = 24;

    /** 缩壳后 Koopa 高度：判定盒 {@code Koopa.SHELL_H} = 16。 */
    public static final int SHELL_H = 16;

    /**
     * 敌人使用的精灵子调色板号。
     *
     * <p>依据 {@link NesPalette#GROUND}：子调色板 5 为 {@code $0f,$1a,$30,$27}
     * （黑/绿/白/棕），正好够画绿壳的 Koopa 与棕身的 Goomba。
     */
    public static final int PALETTE = 5;

    // ------------------------------------------------------------------
    // Goomba：16×16，两帧走路（脚一开一合）+ 一帧扁
    // ------------------------------------------------------------------

    private static final String[] GOOMBA_A = {
        "................",
        ".....333333.....",
        "...3333333333...",
        "..333333333333..",
        ".33333333333333.",
        ".33333333333333.",
        ".33223333223333.",
        ".33223333223333.",
        ".33333333333333.",
        ".33333333333333.",
        ".33333333333333.",
        "..333333333333..",
        "..333333333333..",
        "...333....333...",
        "..3333....3333..",
        "..333......333..",
    };

    /** 第二帧只改脚下三行：双脚并拢，走起来才有脚步感。 */
    private static final String[] GOOMBA_B = {
        "................",
        ".....333333.....",
        "...3333333333...",
        "..333333333333..",
        ".33333333333333.",
        ".33333333333333.",
        ".33223333223333.",
        ".33223333223333.",
        ".33333333333333.",
        ".33333333333333.",
        ".33333333333333.",
        "..333333333333..",
        "..333333333333..",
        "...3333333333...",
        "..333333333333..",
        "...333....333...",
    };

    private static final String[] GOOMBA_FLAT = {
        "................",
        "....33333333....",
        "..333333333333..",
        ".33223333223333.",
        ".33223333223333.",
        "..333333333333..",
        "..333333333333..",
        "...333....333...",
    };

    // ------------------------------------------------------------------
    // Koopa：行走 16×24（头 + 壳 + 脚），缩壳 16×16
    // ------------------------------------------------------------------

    private static final String[] KOOPA_A = {
        "................",
        ".....111111.....",
        "....11111111....",
        "...1111111111...",
        "...1122111111...",
        "...1122111111...",
        "...1111111111...",
        "....11111111....",
        "....11111111....",
        "..111111111111..",
        ".11111111111111.",
        ".11111111111111.",
        ".11222222222211.",
        ".11222222222211.",
        ".11111111111111.",
        ".11111111111111.",
        ".11222222222211.",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "...1111111111...",
        "...111....111...",
        "..3333....3333..",
        "..333......333..",
    };

    /** 第二帧只改脚下两行，壳的图案不动。 */
    private static final String[] KOOPA_B = {
        "................",
        ".....111111.....",
        "....11111111....",
        "...1111111111...",
        "...1122111111...",
        "...1122111111...",
        "...1111111111...",
        "....11111111....",
        "....11111111....",
        "..111111111111..",
        ".11111111111111.",
        ".11111111111111.",
        ".11222222222211.",
        ".11222222222211.",
        ".11111111111111.",
        ".11111111111111.",
        ".11222222222211.",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "...1111111111...",
        "....11111111....",
        "...3333333333...",
        "...33......33...",
    };

    private static final String[] SHELL = {
        "................",
        "................",
        "....11111111....",
        "..111111111111..",
        ".11111111111111.",
        ".11222222222211.",
        ".11222222222211.",
        ".11111111111111.",
        ".11222222222211.",
        ".11111111111111.",
        ".11111111111111.",
        "..111111111111..",
        "..111111111111..",
        "...1111111111...",
        "....11111111....",
        "................",
    };

    private static final int[] P_GOOMBA_A = decode(GOOMBA_A, W, GOOMBA_H, "Goomba 帧 A");
    private static final int[] P_GOOMBA_B = decode(GOOMBA_B, W, GOOMBA_H, "Goomba 帧 B");
    private static final int[] P_GOOMBA_FLAT =
            decode(GOOMBA_FLAT, W, GOOMBA_FLAT_H, "Goomba 扁帧");
    private static final int[] P_KOOPA_A = decode(KOOPA_A, W, KOOPA_H, "Koopa 帧 A");
    private static final int[] P_KOOPA_B = decode(KOOPA_B, W, KOOPA_H, "Koopa 帧 B");
    private static final int[] P_SHELL = decode(SHELL, W, SHELL_H, "Koopa 壳");

    /** Goomba 走路帧，{@code frame} 取 0/1（其余按奇偶归一）。 */
    public static int[] goomba(int frame) {
        return (frame & 1) == 0 ? P_GOOMBA_A : P_GOOMBA_B;
    }

    /** 被踩扁的 Goomba（{@code Goomba.flattened()} 为真时画这个）。 */
    public static int[] goombaFlat() {
        return P_GOOMBA_FLAT;
    }

    /** Koopa 走路帧，{@code frame} 取 0/1。 */
    public static int[] koopa(int frame) {
        return (frame & 1) == 0 ? P_KOOPA_A : P_KOOPA_B;
    }

    /** 缩壳后的 Koopa。 */
    public static int[] shell() {
        return P_SHELL;
    }

    /**
     * 把字符画解码成调色板索引数组（行优先）。
     *
     * <p>宽高必须严格等于调用方声明值，否则抛异常——手绘点阵最容易多写或少写一格，
     * 静默容忍会让整只精灵错位，比直接失败更难查。
     */
    static int[] decode(String[] rows, int w, int h, String what) {
        if (rows.length != h) {
            throw new IllegalStateException(what + " 高度必须是 " + h + "，实际=" + rows.length);
        }
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            String line = rows[y];
            if (line.length() != w) {
                throw new IllegalStateException(what + " 第 " + y + " 行宽度必须是 " + w
                        + "，实际=" + line.length() + "（" + line + "）");
            }
            for (int x = 0; x < w; x++) {
                char c = line.charAt(x);
                out[y * w + x] = switch (c) {
                    case '.' -> 0;
                    case '1' -> 1;
                    case '2' -> 2;
                    case '3' -> 3;
                    default -> throw new IllegalStateException(
                            what + " 第 " + y + " 行第 " + x + " 列有未知字符 '" + c + "'");
                };
            }
        }
        return out;
    }
}
