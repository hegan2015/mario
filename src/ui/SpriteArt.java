package ui;

/**
 * 手绘玩家精灵点阵。
 *
 * <p>真实精灵图同样在 CHR ROM 里（{@code smbdis.asm} 只有 {@code PlayerGraphicsTable}
 * 的 tile 号，没有点阵），所以这里按「小 Mario 16×16、大 Mario 16×32」的经典轮廓
 * <b>自绘</b>像素图，不是复制 ROM 图案。
 *
 * <p>字符含义：{@code .} 透明、{@code R} 帽子/背带裤（红）、{@code S} 皮肤（橙）、
 * {@code B} 头发/鞋子（深色）。三档索引分别落到精灵子调色板的 1/2/3 号颜色，
 * 具体 RGB 由 {@link NesPalette#GROUND} 的第 4-6 组决定（小/大/火三种形态各一组）。
 */
public final class SpriteArt {

    private SpriteArt() {}

    /** 小 Mario：12×16。 */
    private static final String[] SMALL = {
        "...RRRRR....",
        "..RRRRRRRRR.",
        "..BBBSSSS...",
        ".BSBSSSSSSS.",
        ".BSBBSSSSSS.",
        ".BBSSSSSSSS.",
        "...SSSSSS...",
        "..RRRRRRR...",
        ".RRRRRRRRR..",
        "RRRRRRRRRRRR",
        "SSRRRRRRRSS.",
        "SSRRRRRRRSS.",
        "..RRRRRRRR..",
        "..RRR..RRR..",
        ".BBB....BBB.",
        "BBBB....BBBB",
    };

    /** 大 Mario / 火 Mario：12×28，比小 Mario 多一段躯干与更长的腿。 */
    private static final String[] BIG = {
        "...RRRRR....",
        "..RRRRRRRRR.",
        "..RRRRRRRRR.",
        "..BBBSSSS...",
        ".BSBSSSSSSS.",
        ".BSBBSSSSSS.",
        ".BBSSSSSSSS.",
        "...SSSSSS...",
        "..RRRRRRR...",
        ".RRRRRRRRR..",
        "RRRRRRRRRRRR",
        "SSRRRRRRRSS.",
        "SSRRRRRRRSS.",
        ".SRRRRRRRS..",
        "..RRRRRRRR..",
        "..RRRRRRRR..",
        "..RRRRRRRR..",
        "..RRRRRRRR..",
        "..RRRRRRRR..",
        "..RRR..RRR..",
        "..RRR..RRR..",
        "..RRR..RRR..",
        "..RRR..RRR..",
        "..RRR..RRR..",
        ".BBBB..BBBB.",
        "BBBBB..BBBBB",
        ".BBB....BBB.",
        "..BB....BB..",
    };

    /** 取某个形态的点阵行。返回的字符串等长，字符含义见类注释。 */
    public static String[] rows(boolean big) {
        return big ? BIG : SMALL;
    }

    /** 精灵宽度（像素）。 */
    public static int width() {
        return SMALL[0].length();
    }

    /** 精灵高度（像素）：小 Mario 16、大 Mario 28。 */
    public static int height(boolean big) {
        return rows(big).length;
    }

    /**
     * 把字符转成精灵子调色板索引：{@code .}→0、{@code R}→1、{@code S}→2、{@code B}→3。
     *
     * <p>号码顺序按实际调色板定：地面关精灵子调色板 4 是 {@code $0f,$16,$27,$18}，
     * 即 1 号位红 {@code #b53115}（帽/背带裤）、2 号位橙 {@code #f58a16}（脸/手）、
     * 3 号位橄榄绿 {@code #6d7c00}（头发/鞋）。
     */
    public static int indexOf(char c) {
        return switch (c) {
            case 'R' -> 1;
            case 'S' -> 2;
            case 'B' -> 3;
            default -> 0;
        };
    }
}
