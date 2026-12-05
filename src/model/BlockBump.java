package model;

/**
 * 顶不碎的块（小马里奥顶砖块、顶已用过的问号块）向上弹起再落回，照 asm:7483
 * {@code BouncingBlockHandler}。
 *
 * <p>原版用一个 block object 承载：初速 {@code $fc}（-4 像素/帧）上升，每帧加重力
 * {@code $50}（80/256 = 5/16 像素），到顶后落回原位、低半字节越过 5 时结束。
 * 这里只记「相对原位的竖直偏移」，渲染时把该瓦片整体上移——不额外画一个块，
 * 否则会看到原地和上方各有一个块（原版靠 {@code Block_RepFlag} 换 metatile
 * 掩盖了这一点，本作直接移动瓦片更接近玩家看到的画面）。
 */
public final class BlockBump {

    /** 初始上弹速度，asm:7447 {@code lda #$fc}：-4 像素/帧。 */
    private static final int VY_INIT = -4 * Fixed.PIXEL;

    /** 重力，与碎砖同源 asm:7663 {@code lda #$50}：5/16 像素每帧。 */
    private static final int GRAVITY = 5;

    private final int tileX;
    private final int tileY;
    private int offset;      // 相对原位的竖直偏移（定点，负数=向上）
    private int vy;
    private boolean alive = true;

    public BlockBump(int tileX, int tileY) {
        this.tileX = tileX;
        this.tileY = tileY;
        this.vy = VY_INIT;
    }

    /** 推进一帧；落回原位或更低即结束，等价于 asm:7489 的「低半字节越过阈值」。 */
    public void step() {
        if (!alive) {
            return;
        }
        vy += GRAVITY;
        offset += vy;
        if (offset >= 0) {
            offset = 0;
            alive = false;
        }
    }

    public boolean alive() {
        return alive;
    }

    /** 该顶块所在的瓦片列。 */
    public int tileX() {
        return tileX;
    }

    /** 该顶块所在的瓦片行。 */
    public int tileY() {
        return tileY;
    }

    /** 当前竖直偏移（逻辑像素，负数表示已上移）。 */
    public int offsetPx() {
        return Fixed.px(offset);
    }
}
