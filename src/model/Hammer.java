package model;

/**
 * 锤子兄弟投出的锤子（抛物线飞行）。
 *
 * <p><b>坐标约定</b>：{@code x} 用 16 单位/像素（与 {@link Goomba#x()} 一致），
 * {@code y8} 用 8.8 定点（256 = 1 像素），与其它敌人相同。
 *
 * <p><b>数值出处</b>：本工作区没有 SMB 反汇编源，无法核对原版锤子的
 * 初速/重力常量，因此这里一律取本项目已校准的敌人物理常量
 * （{@link Tuning#ENEMY_GRAVITY}、{@link Tuning#ENEMY_MAX_FALL_SPEED}），
 * 水平速度取项目内「1 像素/帧」的等价量。这是<b>项目给定值</b>，不是原版真值。
 */
public final class Hammer {

    /** 碰撞盒边长（像素）。锤子按 8×8 处理，只看是否碰到玩家。 */
    public static final int BOX = 8;

    /** 水平速度（16 单位/像素/帧），±16 即 1 像素/帧。 */
    public static final int SPEED_X = 16;

    /** 初速向上（8.8 定点，负值 = 向上）。 */
    public static final int INIT_VY8 = -3 << 8;

    /** 存活帧上限，避免飞出屏幕后长期占用。 */
    public static final int LIFE_FRAMES = 120;

    private int x;
    private int y8;
    private final int vx;
    private int vy8;
    private int life = LIFE_FRAMES;
    private boolean alive = true;

    /**
     * @param pixelX  出生像素 x
     * @param pixelY  出生像素 y
     * @param dir     {@code +1} 朝右、{@code -1} 朝左
     */
    public Hammer(int pixelX, int pixelY, int dir) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
        this.vx = (dir >= 0 ? SPEED_X : -SPEED_X);
    }

    public int x() { return x; }
    public int y() { return y8 >> 4; }
    public int vx() { return vx; }
    public int vy() { return vy8 >> 4; }
    public boolean alive() { return alive; }

    /** 是否与玩家碰撞盒相交（参数为像素）。 */
    public boolean hits(int pLeft, int pTop, int pRight, int pBottom) {
        int l = Fixed.px(x);
        int t = Fixed.px(y());
        return l < pRight && l + BOX > pLeft && t < pBottom && t + BOX > pTop;
    }

    /** 一帧步进：水平匀速 + 垂直重力；飞出屏幕或到期即消亡。 */
    public void step(World w) {
        if (!alive) {
            return;
        }
        if (--life <= 0) {
            alive = false;
            return;
        }
        x += vx;
        vy8 += Tuning.ENEMY_GRAVITY;
        int maxFall = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxFall) {
            vy8 = maxFall;
        }
        y8 += vy8;

        int px = Fixed.px(x);
        int py = Fixed.px(y());
        // 出屏左右边界或落出下沿即消失
        if (px < w.camera.leftBound() - 16 || px > w.camera.leftBound() + 272 || py > 240) {
            alive = false;
            return;
        }
        if (solidAt(w.tileMap, px + BOX / 2, py + BOX)) {
            alive = false;
        }
    }

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
        if (row < 0 || col < 0) {
            return false;
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }
}
