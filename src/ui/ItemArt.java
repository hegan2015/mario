package ui;

/**
 * 道具精灵的点阵查表：蘑菇 / 火之花 / 星星 / 1-UP 蘑菇。
 *
 * <p>与 {@link EnemyArt} 同一套约定：自绘占位点阵（CHR ROM 不在仓库里），
 * 字符写精灵子调色板的颜色位（{@code .}/{@code 1}/{@code 2}/{@code 3}），
 * 左上角画在 {@code (x, y)}，其中 {@code y} 是判定盒顶边
 * （{@link model.Item#topPx()} 的语义）。
 *
 * <p>尺寸固定 16×16，对应 {@link model.Item#SIZE}：道具判定盒与画面必须同尺寸，
 * 否则会出现「看着没碰到却被吃掉」或「明明踩上去了却没吃到」。
 */
public final class ItemArt {

    private ItemArt() {}

    /** 道具精灵边长：与判定盒 {@link model.Item#SIZE} 一致。 */
    public static final int SIZE = 16;

    /**
     * 蘑菇类用子调色板 6，火焰类与星星用 5。
     *
     * <p>依据 {@link NesPalette#GROUND}：子调色板 6 为 {@code $0f,$16,$30,$27}
     * （黑/红/白/棕），红伞白点正合适；子调色板 5 为 {@code $0f,$1a,$30,$27}
     * （黑/绿/白/棕），能画绿茎的火之花与绿伞的 1-UP 蘑菇。
     */
    public static final int PALETTE_MUSHROOM = 6;
    public static final int PALETTE_FLOWER = 5;
    public static final int PALETTE_STAR = 6;
    /** 1-UP 蘑菇：绿伞白点，故与 1 号位为绿 {@code $1a} 的子调色板 5 同组。 */
    public static final int PALETTE_ONE_UP = 5;

    private static final String[] MUSHROOM = {
        "................",
        "....11111111....",
        "..111111111111..",
        ".11111111111111.",
        ".11221111112211.",
        ".11221111112211.",
        ".11111111111111.",
        ".11221111112211.",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "....33333333....",
        "....33333333....",
        "...3322222233...",
        "...3322222233...",
        "....33333333....",
    };

    private static final String[] FLOWER = {
        "................",
        "................",
        "....22222222....",
        "..222222222222..",
        ".22222222222222.",
        ".22221111112222.",
        ".22211111111222.",
        ".22211111111222.",
        ".22221111112222.",
        ".22222222222222.",
        "..222222222222..",
        "...2222222222...",
        "......1111......",
        "......1111......",
        "....11111111....",
        "..111111111111..",
    };

    private static final String[] STAR = {
        ".......11.......",
        "......1111......",
        "......1111......",
        ".....111111.....",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "...1111111111...",
        "..1111.11.1111..",
        "..111..11..111..",
        ".111...11...111.",
        ".11....11....11.",
        "......1111......",
        ".....11..11.....",
        "................",
    };

    private static final int[] P_MUSHROOM = EnemyArt.decode(MUSHROOM, SIZE, SIZE, "蘑菇");
    private static final int[] P_FLOWER = EnemyArt.decode(FLOWER, SIZE, SIZE, "火之花");
    private static final int[] P_STAR = EnemyArt.decode(STAR, SIZE, SIZE, "星星");

    /** 蘑菇（{@code PowerUpType = 0}）。 */
    public static int[] mushroom() {
        return P_MUSHROOM;
    }

    /**
     * 1-UP 蘑菇：与普通蘑菇<b>同一形状</b>，只换子调色板（绿伞）。
     *
     * <p>这正是原版的做法——{@code PowerUpType} 改一位就变成绿蘑菇，
     * 点阵本身不变。
     */
    public static int[] oneUp() {
        return P_MUSHROOM;
    }

    /** 火之花（{@code PowerUpType = 1}）。 */
    public static int[] flower() {
        return P_FLOWER;
    }

    /** 无敌星（{@code PowerUpType = 2}）。 */
    public static int[] star() {
        return P_STAR;
    }
}
