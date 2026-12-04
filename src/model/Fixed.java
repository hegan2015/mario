package model;

/**
 * 定点数：1 像素 = 16 亚像素。
 *
 * <p>原版 6502 无浮点，位置/速度用「像素 + 亚像素」两字节表示。
 * 用 {@code double} 会在每帧加法处引入舍入，几十帧后偏差方向不可预测，
 * 帧级复刻要求位级相同，所以只能用整数。
 *
 * <p>设计上<b>不做成对象</b>（见 02-architecture.md §4.1）：
 * 直接用 {@code int} 承载 + 静态方法，与汇编语义最近，且避免装箱开销。
 *
 * <p>命名：本文档族在两处给了两套名字——02-architecture.md §4.1 用
 * {@code pixel/subpixel}，04-detailed-design.md §1.2 用 {@code px/sub/of}。
 * 这里以更细的 04 为准实现，同时保留 02 的名字作别名，避免文档与代码打架。
 */
public final class Fixed {

    /** 一个像素的亚像素数。 */
    public static final int PIXEL = 16;

    /** 半个像素，用于四舍五入式判定。 */
    public static final int HALF = 8;

    private Fixed() {}

    /**
     * 取整数像素部分。
     *
     * <p><b>必须用算术右移</b>：{@code >>} 对负数向下取整，与原版一致；
     * 换成 {@code /} 会向零取整，负数结果不同（见 04-detailed-design.md §1.2）。
     */
    public static int px(int fixed) {
        return fixed >> 4;
    }

    /** 取亚像素部分（0..15，对负数也成立）。 */
    public static int sub(int fixed) {
        return fixed & 0xF;
    }

    /** 由像素与亚像素合成定点值。亚像素只取低 4 位。 */
    public static int of(int px, int sub) {
        return (px << 4) | (sub & 0xF);
    }

    // ---- 02-architecture.md 中的旧名字，保留别名 ----

    public static int pixel(int fixed) {
        return px(fixed);
    }

    public static int subpixel(int fixed) {
        return sub(fixed);
    }

    /**
     * 四舍五入到最近像素（正负对称，.5 远离零），用于「显示位置」这类需要就近取整的场合。
     *
     * <p>负数分支必须先取绝对值再右移：直接 {@code (fixed - HALF) >> 4} 会因算术右移
     * 向下取整而把 -0.44 像素舍成 -1，与「就近」相反。
     */
    public static int roundPx(int fixed) {
        return fixed >= 0 ? (fixed + HALF) >> 4 : -((-fixed + HALF) >> 4);
    }
}
