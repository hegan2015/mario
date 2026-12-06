package ui;

/**
 * 火球与火球爆炸的图块编排表，逐字节照抄 {@code smbdis.asm}。
 *
 * <h2>火球：单个 8×8</h2>
 * asm:14237-14252 {@code DrawFirebar}（{@code DrawFireball} 直接落入这段）：
 * <pre>
 *   tile = $64 ^ ((FrameCounter&gt;&gt;2) &amp;1)      ; $64/$65 每 4 帧换一次
 *   attr = $02                                  ; 低 2 位 = 2 号精灵调色板
 *   若 (FrameCounter&gt;&gt;3) &amp;1 → attr |= %11000000 ; 每 8 帧「横竖同时翻」
 * </pre>
 * 注意那个翻转是<b>横竖同时翻</b>，即 180° 旋转，不是单方向镜像——{@code $02}
 * 与 {@code $c2} 之间每 8 帧交替，配合 4 帧换图就是火球的滚动感。
 *
 * <h2>爆炸：同一个 tile 平铺成 2×2</h2>
 * asm:14256 {@code ExplosionTiles = $68,$67,$66}（3 帧，从实心到散开），
 * 每帧只有<b>一个</b>图块号：asm:14268-14300 {@code DrawExplosion_Fireworks} 用
 * {@code DumpFourSpr} 把同一个 tile 填进 4 个精灵槽，再靠属性拼成 16×16：
 * <pre>
 *   (x-4, y-4) 不翻      (x+4, y-4) 横翻
 *   (x-4, y+4) 竖翻      (x+4, y+4) 横竖都翻
 * </pre>
 * 所以爆炸不是「4 张不同的图」，这一点如果当成 2×2 独立图块去画，画面会散成
 * 四个不一样的角，是这类绘制的常见错法。
 *
 * <h2>调色板</h2>
 * asm:14248 与 asm:14293 都写 {@code $02}，即 OAM 属性低 2 位 = 2。本项目
 * {@code ChrSheet} 的子调色板下标按「0-3 背景、4-7 精灵」（见 {@link NesPalette#GROUND}），
 * 故下标为 {@code 4 + 2 = 6} = {@code $0f,$16,$30,$27}（黑/红/白/橙）——
 * 与火焰 Mario 同一组。{@link FireballArt#PALETTE} 早先写 4 是把「火焰配色」
 * 误当成了第 4 组（那组是普通 Mario 的红/橙棕/浅tan），已按本表的 {@link #PALETTE} 更正。
 *
 * <h2>不是 ROM 像素</h2>
 * 本类只有图块号、翻转与调色板，不含任何像素；像素一律从 ROM 的 CHR 取。
 */
public final class FireballGfx {

    /** 火球两帧图块，asm:14243 {@code eor #$64} 得到的两个值。 */
    public static final int FIRE_A = 0x64;
    public static final int FIRE_B = 0x65;

    /** 爆炸三帧图块，asm:14256 {@code ExplosionTiles}。 */
    private static final int[] EXPLOSION_TILES = {0x68, 0x67, 0x66};

    /** asm:14248/14293 写入 OAM 属性低 2 位的值。 */
    public static final int ATTR = 0x02;

    /** 精灵子调色板下标 = 4 + 属性低 2 位。 */
    public static final int PALETTE = 4 + ATTR;

    private FireballGfx() {
    }

    /**
     * 火球图块号：{@code phase} 取 0/1，对应 {@code (FrameCounter>>2)&1}。
     */
    public static int fireballTile(int phase) {
        return (phase & 1) == 0 ? FIRE_A : FIRE_B;
    }

    /**
     * 该帧火球是否「横竖同时翻」（asm:14250 {@code ora #%11000000}）。
     *
     * @param frameCounter 世界帧计数；bit3 置位时为真，即每 8 帧交替
     */
    public static boolean bothFlipped(int frameCounter) {
        return ((frameCounter >> 3) & 1) != 0;
    }

    /** 爆炸帧数，与 {@link FireballArt#EXPLODE_FRAMES} 同源（表长即帧数）。 */
    public static int explosionFrameCount() {
        return EXPLOSION_TILES.length;
    }

    /** 爆炸图块号：{@code frame} 越界钳到最后一帧，与 {@link FireballArt#explosion} 同口径。 */
    public static int explosionTile(int frame) {
        int f = Math.max(0, Math.min(frame, EXPLOSION_TILES.length - 1));
        return EXPLOSION_TILES[f];
    }
}
