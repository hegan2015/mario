package model;

/**
 * 被顶碎的砖块飞出的一「列」碎砖，照 asm:7417 {@code SpawnBrickChunks}。
 *
 * <p><b>为什么两个对象却能看到 4 片</b>：原版只给每个 block object 一个
 * 水平速度（{@code $f0}，即 -1 像素/帧，全部向左），左右分开是靠
 * asm:14189-14202 {@code DrawBrickChunks} 里的<b>镜像摆放</b>做到的：
 * <pre>
 * $00 = 原位的相对 x
 * 第二片的 x = 原位的相对 x - 当前相对 x + 原位的相对 x + 6
 *            = 2 * 原位 - 当前 + 6
 * </pre>
 * 当前 x 越往左，镜像片就越往右，于是看起来是「一片向左、一片向右」。
 * 这里如实建模：一个 {@code BrickChunk} = 原版一个 block object，
 * 对外提供左片/右片两个屏幕位置。
 *
 * <p><b>速度单位</b>：水平速度走 {@code MoveObjectHorizontally} 的 1/16 像素口径，
 * {@code $f0} 符号扩展后是 -1 像素/帧；垂直速度 {@code $fa}/{@code $fc} 是整像素口径，
 * 即 -6 / -4 像素/帧。统一到本项目定点（{@link Fixed#PIXEL}=16）后为 -16 / -96 / -64。
 */
public final class BrickChunk {

    /** 水平速度，asm:7421-7422 {@code lda #$f0}：-1 像素/帧。 */
    private static final int VX = -1 * Fixed.PIXEL;

    /** 上面那列碎砖的垂直初速，asm:7424 {@code lda #$fa}：-6 像素/帧。 */
    private static final int VY_TOP = -6 * Fixed.PIXEL;

    /** 下面那列碎砖的垂直初速，asm:7426 {@code lda #$fc}：-4 像素/帧。 */
    private static final int VY_BOTTOM = -4 * Fixed.PIXEL;

    /** 重力，asm:7663 {@code lda #$50}：80/256 像素每帧 = 5/16 像素，即定点 5。 */
    private static final int GRAVITY = 5;

    /** 最大垂直速度，asm:7655 {@code MaxSpdBlockData} 第 2 项 {@code $08}：8 像素/帧。 */
    private static final int MAX_SPEED = 8 * Fixed.PIXEL;

    /** 右片相对左片的基准偏移，asm:14194 / 14202 {@code adc #$06}。 */
    private static final int MIRROR_BIAS = 6 * Fixed.PIXEL;

    /** 掉出屏幕下沿即销毁，asm:7479-7481 判 {@code Block_Y_HighPos} 非零。 */
    private static final int BOTTOM_LIMIT_PX = 240;

    private final int originX;
    private int x;
    private int y;
    private int vy;
    private boolean alive = true;

    private BrickChunk(int originX, int y, int vy) {
        this.originX = originX;
        this.x = originX;
        this.y = y;
        this.vy = vy;
    }

    /**
     * 为一块被顶碎的砖生成两列碎砖（对应原版两个 block object）。
     *
     * @param blockX 砖块左上角的逻辑像素 x
     * @param blockY 砖块左上角的逻辑像素 y
     */
    public static BrickChunk[] shatter(int blockX, int blockY) {
        int x = blockX * Fixed.PIXEL;
        int top = blockY * Fixed.PIXEL;
        // asm:7433-7439：第二个对象的 x 与第一个相同，y 是「第一个的 y + 8」
        int bottom = (blockY + 8) * Fixed.PIXEL;
        return new BrickChunk[] {
            new BrickChunk(x, top, VY_TOP),
            new BrickChunk(x, bottom, VY_BOTTOM),
        };
    }

    /** 当前垂直速度（定点，负值向上）。as 数据来自 {@code $fa}/{@code $fc}，自测用。 */
    public int vy() {
        return vy;
    }

    /** 推进一帧：加重力、限速、位移、掉出屏幕即销毁（asm:7462-7481）。 */
    public void step() {
        if (!alive) {
            return;
        }
        vy += GRAVITY;
        if (vy > MAX_SPEED) {
            vy = MAX_SPEED;
        }
        x += VX;
        y += vy;
        if (Fixed.px(y) >= BOTTOM_LIMIT_PX) {
            alive = false;
        }
    }

    public boolean alive() {
        return alive;
    }

    /** 左片（当前对象本身）的屏幕 x：一路向左。 */
    public int leftPieceX() {
        return Fixed.px(x);
    }

    /** 右片（镜像片）的屏幕 x：{@code 2×原位 − 当前 + 6}，随左片左移而右移。 */
    public int rightPieceX() {
        return Fixed.px(2 * originX - x + MIRROR_BIAS);
    }

    /** 两片共用的逻辑像素 y（asm:14195-14197 两个精灵同 Y）。 */
    public int topPx() {
        return Fixed.px(y);
    }
}
