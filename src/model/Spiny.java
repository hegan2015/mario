package model;

/**
 * 刺猬敌（原版 Spiny）：Lakitu 从云上投放的落地敌。
 *
 * <p><b>与 Goomba 的唯一关键差异是不可踩</b>：原版 Spiny 全身尖刺，
 * 踩上去等同于「侧向撞击」——玩家自己受伤，Spiny 毫发无损
 * （{@code Enemy_Flag} 的「可踩」位对 Spiny 不置位）。
 * 因此这里 {@link #stompable()} 恒为 false，踩踏判定在
 * {@code World.stepEnemyCollision} 里会直接走 {@code hurtPlayer} 分支。
 *
 * <p>可被火球击杀（{@link #kill(World)}），与原版一致。
 *
 * <p><b>数值来源</b>：本工作区没有反汇编源，无法核对具体行号与常量，
 * 因此行走速度/重力一律沿用 {@link Tuning} 里已被自测锁定的敌人常量
 * （{@code ENEMY_WALK_SPEED}/{@code ENEMY_GRAVITY}/{@code ENEMY_MAX_FALL_SPEED}），
 * 保证与 Goomba/Koopa 同一套物理口径，而不是另造一套无法复核的数字。
 */
public final class Spiny implements Enemy {

    /** 碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 碰撞盒高（像素）。 */
    public static final int BOX_H = 16;
    /** 水平速度（16 单位/像素，取敌人行走速度的绝对值）。 */
    public static final int SPEED = -Tuning.ENEMY_WALK_SPEED;

    private int x;
    private int y8;
    private int vx = SPEED;
    private int vy8;
    private boolean alive = true;

    public Spiny(int pixelX, int pixelY) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return 0; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.SPINY; }
    @Override public void turnAround() { vx = -vx; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 全身尖刺，踩不得。 */
    @Override public boolean stompable() { return false; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        TileMap map = w.tileMap;

        // 1. 撞墙转身 + 水平移动
        //    探点用本帧移动前的 X（asm:9072-9080 EnemyToBGCollisionDet 先于
        //    EnemyMovementSubs），Y 取盒中心那一行（原版 +$14 落行 10，实测定案为
        //    空行，见 Goomba.step 注释）。
        int probeX = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
        if (solidAt(map, probeX, Fixed.px(y()) + BOX_H / 2)) {
            vx = -vx;
        }
        x += vx;

        // 2. 重力
        vy8 += Tuning.ENEMY_GRAVITY;
        int maxVy = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxVy) {
            vy8 = maxVy;
        }

        // 3. 落地吸附
        boolean grounded = false;
        int footPy = Fixed.px(y()) + BOX_H;
        if (vy8 > 0 && solidAt(map, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (rowOf(footPy) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - BOX_H) << 8;
            vy8 = 0;
            grounded = true;
        }

        // 4. 临边转身（已落地才判，避免出生下落时误判）
        if (grounded && vx != 0) {
            int leadPx = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
            if (!solidAt(map, leadPx, footPy + 1)) {
                vx = -vx;
            }
        }
    }

    /** 踩踏：不可踩，走到这里说明调用方没先查 {@link #stompable()}，按无效果处理。 */
    @Override
    public void stomp(World w) {
        // 不改变状态：Spiny 踩不死
    }

    @Override
    public void kill(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        w.emit(World.Event.Type.SCORE, "spiny");
    }

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = rowOf(pixelY);
        if (row < 0 || col < 0) {
            return false;
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }

    private static int rowOf(int pixelY) {
        return (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }
}
