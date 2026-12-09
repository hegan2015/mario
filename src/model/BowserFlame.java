package model;

/**
 * 库巴吐出的火焰，敌人对象号 {@code $15}。
 *
 * <p>原版里它不是走普通敌人对象流的行为，而是库巴吐息时生成的独立投射物：
 * 沿水平方向匀速飞行，撞到实心地形或飞出屏幕即消失，碰到玩家造成伤害。
 *
 * <p><b>数值说明（重要）</b>：{@code tools/ref/smbdis.asm} 就在本地，原版例程可查——
 * {@code BowserFlame = $15}（asm:615）、生成 {@code InitBowserFlame}（asm:8555，
 * 间隔由 {@code SetFlameTimer} + $20 帧、困难模式再减 $10，asm:8566-8573；
 * 纵向位置取 {@code FlameYPosData}（asm:8549）按 LSFR 低 2 位选，asm:8574-8578）、
 * 移动 {@code ProcBowserFlame}（asm:10325，横向移动力默认 $40、困难模式 $60，
 * asm:10328-10331，每帧位移即该值减 {@code Enemy_X_MoveForce}）。
 * 但本作<b>尚未逐条核对这些常量</b>：这里不虚构 ROM 数值，改用两处
 * <b>项目内已被自测锁定</b>的口径——
 * <ul>
 *   <li>{@link #SPEED}（16 单位/像素）：1 像素/帧，与火球
 *       {@link Fireball} 的横向速度取同一量级；原版是 $40/$60 两级；</li>
 *   <li>{@link #LIFETIME_FRAMES}：仅用于防止火球无限累积的兜底上限，原版靠
 *       出屏判定（asm:10385 {@code jsr GetEnemyOffscreenBits} 取位，再把精灵
 *       Y 推到 $f8 使其不可见，asm:10391-10392）而非寿命计时。</li>
 * </ul>
 * 转正做法同 {@code model/Blooper.java}：把常量搬成 asm 真值并在
 * {@code SelfTest} 里按行号锁定。
 */
public final class BowserFlame {

    /** 水平速度，单位 16 单位/像素 → 1 像素/帧。 */
    static final int SPEED = Fixed.PIXEL;

    /** 存活帧数上限（兜底，避免投射物无限累积）。 */
    static final int LIFETIME_FRAMES = 96;

    /** 判定盒宽（像素）。 */
    public static final int BOX_W = 8;

    /** 判定盒高（像素）。 */
    public static final int BOX_H = 8;

    private int x;
    private int y8;
    /** 飞行方向：+1 向右，-1 向左。 */
    private final int dir;
    private int life;
    private boolean alive = true;

    /**
     * @param pixelX 出生点像素 x
     * @param pixelY 出生点像素 y
     * @param dir    飞行方向，正数向右、负数向左
     */
    public BowserFlame(int pixelX, int pixelY, int dir) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
        this.dir = dir >= 0 ? 1 : -1;
        this.life = LIFETIME_FRAMES;
    }

    public int x() { return x; }
    public int y() { return y8 >> 4; }
    public int vx() { return dir * SPEED; }
    public int vy() { return 0; }
    public boolean alive() { return alive; }

    /** 供自测：无条件置为已消亡。 */
    void expire() { alive = false; }

    /** 推进一帧：飞行 → 撞地形/超时消亡。 */
    void step(World w) {
        if (!alive) {
            return;
        }
        if (--life <= 0) {
            alive = false;
            return;
        }
        x += dir * SPEED;
        int pixelX = Fixed.px(x);
        int pixelY = Fixed.px(y());
        // 出屏（左/右各留一屏宽余量）即消亡，避免离开画面的火焰长期占内存。
        int camLeft = w.camera.leftBound();
        if (pixelX + BOX_W < camLeft - 256 || pixelX > camLeft + 512) {
            alive = false;
            return;
        }
        if (solidAt(w.tileMap, pixelX + (dir > 0 ? BOX_W : 0), pixelY + BOX_H / 2)) {
            alive = false;
        }
    }

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
        if (row < 0 || col < 0 || col >= map.width() || row >= map.height()) {
            return true;      // 世界边界外按实心处理，火焰不会飞出去
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }
}
