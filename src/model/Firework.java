package model;

/**
 * 过关烟花的一「发」爆炸，照 asm:10410 {@code RunFireworks}。
 *
 * <p>每发烟花是一个独立的 enemy object：位置在生成时由 {@code InitFireworks}
 * （asm:8628）算好，之后不再移动；{@code ExplosionGfxCounter} 每
 * {@link #FRAMES_PER_GFX} 帧加 1，画 3 帧爆炸图（0/1/2），第 4 次加 1 时
 * （{@code cmp #$03 / bcs}）炸完收工——<b>爆炸声与 500 分在这一刻才结算</b>，
 * 不是生成时。
 *
 * <p>坐标：{@code x}、{@code y} 都是世界像素，沿用「行 11 的砖块顶 = 208」这套
 * 与 TileMap 相同的逻辑空间；asm 里的 {@code FireworksYPosData} 值（{@code $60}
 * 等）本来就含状态栏高度，可直接当屏幕 y 用。
 */
public final class Firework {

    /** 每帧图案停留的帧数，asm:10416 {@code lda #$08 / sta ExplosionTimerCounter}。 */
    public static final int FRAMES_PER_GFX = 8;

    /** 爆炸图案帧数（不含「已炸完」），asm:10419-10422 {@code cmp #$03}。 */
    public static final int GFX_FRAMES = 3;

    /** 爆炸中心的世界 x（像素）。 */
    public final int x;

    /** 爆炸中心的世界 y（像素）。 */
    public final int y;

    private int gfx;

    private int timer = FRAMES_PER_GFX;

    public Firework(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /**
     * 推进一帧。
     *
     * @return 本帧是否「炸完」（该播 Sfx_Blast 并加 500 分）
     */
    public boolean step() {
        if (!alive()) {
            return false;
        }
        if (--timer > 0) {
            return false;
        }
        timer = FRAMES_PER_GFX;
        gfx++;
        return !alive();
    }

    /** 还没炸完（{@link #step()} 收工后即为 false）。 */
    public boolean alive() {
        return gfx < GFX_FRAMES;
    }

    /** 当前该画的图案帧，0..{@link #GFX_FRAMES}-1；越界钳到最后一帧，供渲染层直接用。 */
    public int gfxIndex() {
        return Math.min(gfx, GFX_FRAMES - 1);
    }
}
