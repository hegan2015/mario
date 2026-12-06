package ui;

/**
 * 烟花爆炸点阵：32×32 三帧，比原版 16×16 大一倍（面积 4 倍）。
 *
 * <h2>为什么不再复用 {@link FireballArt#explosion}</h2>
 * 原版烟花与火球爆炸共用同一套 8×8 图块（{@code DrawExplosion_Fireworks} 与
 * {@code DrawExplosion_Fireball} 都取 {@code ExplosionTiles}，asm:14256），
 * 移植时也就直接复用了火球那三帧。但 16×16 的点阵里有效图案只占中间 12px，
 * 整屏看几乎就是个小黄点——用户反馈「不明显」。这里改成独立的大图，
 * <b>有意偏离原版</b>（登记在 docs/06 §6）。
 *
 * <h2>点阵是程序生成，不是手打字符画</h2>
 * 32×32 手打要写 96 行且极易错位，改由几何公式生成：以中心为原点，
 * 按半径分层、按角度打放射尖、用固定哈希做边缘抖动。哈希是确定性的，
 * 同一帧每次生成的图案完全一致，因此可被自测逐像素校验。
 *
 * <h2>三帧的语义</h2>
 * <ol>
 *   <li>起爆：中心亮核 + 刚炸开的短射线</li>
 *   <li>全开：半径最大的球体，外层放射尖刺（视觉最强的一帧）</li>
 *   <li>溃散：中心空掉，只剩外圈碎屑</li>
 * </ol>
 */
public final class FireworkArt {

    private FireworkArt() {}

    /** 点阵边长。取 32 是为了正好覆盖原版 16×16 的 4 倍面积且不越出屏幕。 */
    public static final int SIZE = 32;

    /** 帧数，与 {@link model.Firework#GFX_FRAMES} 一致（时序仍由模型层决定）。 */
    public static final int FRAMES = 3;

    /**
     * 绘制时相对 {@link model.Firework#x}/{@link model.Firework#y} 的左上偏移。
     *
     * <p>模型里的坐标是按原版 16×16 点阵给的，现在点阵放大到 32×32，
     * 若仍按左上角对齐，爆炸中心会整体右下移 8px。往左上各挪 8px 让中心不动：
     * {@code (SIZE - 16) / 2}。
     */
    public static final int DRAW_OFFSET = (SIZE - 16) / 2;

    /**
     * 精灵子调色板号。
     *
     * <p>出处 asm:14293-14294 {@code lda #$02 / sta Sprite_Attributes,y}：属性字节
     * {@code $02} 的低 2 位是 2，精灵子调色板 = {@code 4 + 2 = 6}
     * （{@code NesPalette.GROUND[6]} = 黑/红/<b>白</b>/橙）。
     *
     * <p>早先这里写 {@code 4}，注释还声称「同 {@link FireballArt#PALETTE}」——但
     * {@link FireballArt#PALETTE} 早已改为 {@link FireballGfx#PALETTE}（=6），
     * 这处漏改，结果烟花最亮一层画成了黄（{@code $18}）而不是原版的白（{@code $30}）。
     * 与「32×32 大点阵」的偏离无关，是独立的错值。
     */
    public static final int PALETTE = 4 + 2;

    /** 颜色位上限，生成时钳制用。 */
    private static final int MAX_COLOR_BIT = 3;

    private static final int[][] PATTERNS = {
            buildBurst(), buildFull(), buildScatter(),
    };

    /** 取某一帧点阵，{@code frame} 越界钳到合法范围。 */
    public static int[] frame(int frame) {
        int f = Math.max(0, Math.min(frame, FRAMES - 1));
        return PATTERNS[f];
    }

    // ---------------------------------------------------------------- 生成

    private static final double CX = (SIZE - 1) / 2.0;
    private static final double CY = (SIZE - 1) / 2.0;

    /** 第 0 帧：起爆。中心实心亮核，外接一圈短射线。 */
    private static int[] buildBurst() {
        double[][] rings = {
                // {内半径, 外半径, 颜色位}
                {0.0, 5.2, 3},
                {5.2, 8.4, 2},
        };
        return generate((x, y, dx, dy, r, angle) -> {
            for (double[] ring : rings) {
                if (r >= ring[0] && r < ring[1]) {
                    return (int) ring[2];
                }
            }
            // 短射线：12 条方向上零星浅色，制造「刚炸开」的毛刺感。
            // 起爆帧也不能太小——它停留 8 帧才切到全开帧，太小会像没反应。
            if (r < 12.4 && radialSpike(angle, 12, 0.55) && hashJitter(x, y, 3)) {
                return r < 10.6 ? 2 : 1;
            }
            return 0;
        });
    }

    /** 第 1 帧：全开。最大球体 + 外层尖刺，是面积与亮度最大的一帧。 */
    private static int[] buildFull() {
        return generate((x, y, dx, dy, r, angle) -> {
            if (r <= 3.4) {
                return 3;                       // 亮核
            }
            if (r <= 9.8) {
                // 主体做颗粒质感：大面积 2 号橙里掺约 1/4 的 3 号浅橙，
                // 纯色铺满会像一块圆饼，掺色才看得出在「炸」
                return hashJitter(x, y, 17) ? 2 : 3;
            }
            if (r <= 12.4) {
                // 主体外缘做不规则收边，避免正圆显得呆板
                return hashJitter(x, y, 7) ? 2 : 0;
            }
            // 放射尖刺：12 方向，长度到 15.4
            if (r <= 15.4 && radialSpike(angle, 12, 0.62)) {
                return r <= 13.8 ? 3 : 1;
            }
            return 0;
        });
    }

    /** 第 2 帧：溃散。中心空掉，沿 12 个方向只剩断续的碎屑带。 */
    private static int[] buildScatter() {
        return generate((x, y, dx, dy, r, angle) -> {
            if (r < 8.2 || r > 15.4) {
                return 0;                       // 内圈已散尽
            }
            // 只保留 12 个方向上的碎屑，方向之间留空——否则整圈铺满
            // 会读成一团脏噪点，而不是「炸开后四散的火星」
            if (!radialSpike(angle, 12, 0.30)) {
                return 0;
            }
            // 外圈按棋盘格留一半像素做稀疏感。这里不能用 hashJitter 逐像素
            // 随机剔除：随机会让某些方向的整条碎屑带被抽空，出现大片空洞。
            if (r > 11.5 && ((x + y) & 1) != 0) {
                return 0;
            }
            return r < 11.8 ? 2 : 1;
        });
    }

    /** 逐像素取样回调：给定像素坐标与相对中心的坐标、极坐标，返回颜色位。 */
    private interface Sampler {
        int sample(int x, int y, double dx, double dy, double radius, double angle);
    }

    private static int[] generate(Sampler sampler) {
        int[] pat = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double dx = x - CX;
                double dy = y - CY;
                double r = Math.sqrt(dx * dx + dy * dy);
                double angle = Math.atan2(dy, dx);
                int v = sampler.sample(x, y, dx, dy, r, angle);
                pat[y * SIZE + x] = Math.max(0, Math.min(v, MAX_COLOR_BIT));
            }
        }
        return pat;
    }

    /**
     * 某角度是否落在 {@code n} 条均匀射线的瓣内。
     *
     * <p>{@code cos(n * angle) > threshold} 即等角间隔的瓣；threshold 越小瓣越宽。
     */
    private static boolean radialSpike(double angle, int n, double threshold) {
        return Math.cos(n * angle) > threshold;
    }

    /**
     * 固定哈希抖动，用来打散圆的光滑边缘、给大面积铺色掺出颗粒感。
     *
     * <p>不能用 {@code Math.random}：那会让每帧、每次运行都不同，
     * 自测无法逐像素断言，画面也会闪烁不定。
     *
     * <p>必须传<b>整数像素坐标</b>而不是 {@code round(dx * 2)} 那种缩放值：
     * 缩放会把坐标压成偶数，乘奇数素数后低位只剩 {@code {0,2}}，
     * 异或 salt 又只得 {@code {1,3}}，{@code (h & 3) != 0} 便恒为真，
     * 抖动会整体失效（大面积掺色全成同一色位、碎屑成片缺失）。
     * 取出前再走一遍移位乘法混合，保证低位分布均匀。
     */
    private static boolean hashJitter(int x, int y, int salt) {
        int h = x * 0x27d4eb2d ^ y * 0x165667b1 ^ salt * 0x9e3779b9;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return (h & 0b11) != 0;        // 约 3/4 保留
    }
}
