package ui;

/**
 * 火球与爆炸精灵的点阵表。
 *
 * <h2>点阵是自绘占位，不是 ROM 提取</h2>
 * 与 {@link EnemyArt} 一样：真实点阵在 CHR ROM 里，仓库不含任何版权像素。
 * 字符直接写<b>精灵子调色板的颜色位</b>：
 * <ul>
 *   <li>{@code .} = 0 透明</li>
 *   <li>{@code 1} = 1 号位（{@code $16} 红）</li>
 *   <li>{@code 2} = 2 号位（{@code $27} 橙）</li>
 *   <li>{@code 3} = 3 号位（{@code $18} 浅橙）</li>
 * </ul>
 *
 * <h2>为什么是子调色板 6</h2>
 * asm:14248 {@code DrawFirebar} 与 asm:14293 {@code DrawExplosion_Fireworks} 都往 OAM 属性
 * 里写 {@code $02}，即属性低 2 位 = 2。本项目子调色板下标按「0-3 背景、4-7 精灵」
 * （见 {@link NesPalette#GROUND}），故下标 = {@code 4 + 2 = 6} = {@code $0f,$16,$30,$27}
 * （黑/红/白/橙），与火焰 Mario 同一组。
 *
 * <p>早先这里写的是 4（{@code $0f,$16,$27,$18}），依据是「这组是红橙配色，像火焰」——
 * 但那是<b>普通</b> Mario 的组，不是 asm 指定的那组。取值统一到 {@link FireballGfx#PALETTE}，
 * 免得手绘与此处的真 CHR 两条路径配色不一致。
 *
 * <h2>尺寸与坐标</h2>
 * 火球 8×8、画在判定盒上沿（{@code Fireball.boxTop()}）；爆炸 16×16——原版由 4 个
 * 8×8 图块拼成（asm:14268 {@code DrawExplosion_Fireworks} 的 {@code DumpFourSpr}），
 * 因此绘制时要相对火球中心向外扩 4px，见 {@code Renderer.drawFireballs}。
 */
public final class FireballArt {

    private FireballArt() {}

    /** 火球精灵边长：原版火球是单个 8×8 精灵。 */
    public static final int W = 8;

    /** 爆炸精灵边长：2×2 个 8×8 图块拼成 16×16。 */
    public static final int EXPLODE_W = 16;

    /** 爆炸的动画帧数：asm:14264-14266 把 {@code (state>>1)&7} 截到 3 即熄灭，故取 3 帧。 */
    public static final int EXPLODE_FRAMES = 3;

    /** 精灵子调色板号，见类注释；与真 CHR 路径共用同一取值。 */
    public static final int PALETTE = FireballGfx.PALETTE;

    // ------------------------------------------------------------------
    // 火球：8×8，两帧交替做出「滚动」感
    // ------------------------------------------------------------------

    private static final String[] FIRE_A = {
        "...333..",
        "..3223..",
        ".321123.",
        "32111123",
        "32111123",
        ".321123.",
        "..3223..",
        "...333..",
    };

    private static final String[] FIRE_B = {
        "..333...",
        "..3223..",
        ".321123.",
        "32111123",
        "32111123",
        ".321123.",
        "..3223..",
        "..333...",
    };

    // ------------------------------------------------------------------
    // 爆炸：16×16，三帧从实心小团扩成散开的火屑
    // ------------------------------------------------------------------

    private static final String[] EXPLODE_0 = {
        "................",
        "................",
        "................",
        ".....333333.....",
        "....32222223....",
        "...3211111123...",
        "..321111111123..",
        "..321111111123..",
        "..321111111123..",
        "..321111111123..",
        "...3211111123...",
        "....32222223....",
        ".....333333.....",
        "................",
        "................",
        "................",
    };

    private static final String[] EXPLODE_1 = {
        "................",
        "....33333333....",
        "..332222222233..",
        ".33211111111233.",
        "33211......11233",
        "3211........1123",
        "3211........1123",
        "321..........123",
        "321..........123",
        "3211........1123",
        "3211........1123",
        "33211......11233",
        ".33211111111233.",
        "..332222222233..",
        "....33333333....",
        "................",
    };

    private static final String[] EXPLODE_2 = {
        "................",
        "...3........3...",
        "..3..........3..",
        ".3............3.",
        "3..............3",
        "................",
        "3.....3333.....3",
        ".....322223.....",
        ".....322223.....",
        "3.....3333.....3",
        "................",
        "3..............3",
        ".3............3.",
        "..3..........3..",
        "...3........3...",
        "................",
    };

    private static final int[][] EXPLOSIONS = {
        parse(EXPLODE_0, EXPLODE_W, EXPLODE_W),
        parse(EXPLODE_1, EXPLODE_W, EXPLODE_W),
        parse(EXPLODE_2, EXPLODE_W, EXPLODE_W),
    };

    private static final int[] FIRE_A_PAT = parse(FIRE_A, W, W);
    private static final int[] FIRE_B_PAT = parse(FIRE_B, W, W);

    /** 火球点阵，{@code phase} 取 0/1 交替两帧。 */
    public static int[] fireball(int phase) {
        return (phase & 1) == 0 ? FIRE_A_PAT : FIRE_B_PAT;
    }

    /** 爆炸点阵，{@code frame} 取 0..{@link #EXPLODE_FRAMES}-1，越界钳到最后一帧。 */
    public static int[] explosion(int frame) {
        int f = Math.max(0, Math.min(frame, EXPLODE_FRAMES - 1));
        return EXPLOSIONS[f];
    }

    /**
     * 把字符点阵解析成颜色位数组。
     *
     * <p>行列数当场校验：手绘表最容易出的错是某行多打或漏打一个字符，
     * 那会让图案整体错位、画出来像花屏却不报错。宁可开局就抛。
     */
    private static int[] parse(String[] rows, int w, int h) {
        if (rows.length != h) {
            throw new IllegalArgumentException("点阵行数 " + rows.length + " ≠ " + h);
        }
        int[] pat = new int[w * h];
        for (int y = 0; y < h; y++) {
            String row = rows[y];
            if (row.length() != w) {
                throw new IllegalArgumentException(
                        "点阵第 " + y + " 行宽 " + row.length() + " ≠ " + w + "：'" + row + "'");
            }
            for (int x = 0; x < w; x++) {
                char ch = row.charAt(x);
                pat[y * w + x] = ch == '.' ? 0 : ch - '0';
            }
        }
        return pat;
    }
}
