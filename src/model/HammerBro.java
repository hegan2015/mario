package model;

/**
 * 锤子兄弟（对象号 {@code $05}）。
 *
 * <p><b>行为</b>（需求 E-06「投掷锤子，左右移动」）：在地面上左右走动、撞墙/临边转身，
 * 周期性朝玩家方向投出 {@link Hammer}（抛物线），并在投掷时偶尔起跳。可被踩死，
 * 计分 1000（见 {@code docs/04-detailed-design.md}：壳/砖块砸死 HammerBro 记 1000）。
 *
 * <p><b>数值出处</b>：{@code tools/ref/smbdis.asm} 就在本地，原版例程可查——
 * 对象号 {@code HammerBro = $05}（asm:600）、初始化 {@code InitHammerBro}（asm:8189）、
 * 行为 {@code ProcHammerBro}（asm:9214，内含 {@code HammerBroJumpCode}/{@code HJump}
 * 与 {@code HammerBroJumpLData} 跳长表）。但这些例程里的<b>具体数值本作尚未逐条核对</b>：
 * 移动与重力目前复用项目已校准的
 * {@link Tuning#ENEMY_GRAVITY}、{@link Tuning#ENEMY_MAX_FALL_SPEED}，
 * 水平速度取 {@link Tuning#ENEMY_WALK_SPEED} 的绝对值；投掷间隔与跳跃速度仍是
 * <b>本项目给定值，不是原版真值</b>。要转正请照 {@code model/Blooper.java} 的做法：
 * 逐条搬常量并在 {@code SelfTest} 里按 asm 行号锁定。
 */
public final class HammerBro implements Enemy {

    /** 碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 碰撞盒高（像素）。原版 Hammer Bro 比 Goomba 高，按两格处理。 */
    public static final int BOX_H = 24;

    /** 水平速度（16 单位/像素/帧）。 */
    public static final int SPEED = -Tuning.ENEMY_WALK_SPEED;

    /** 投掷间隔（帧）。本项目给定值。 */
    public static final int THROW_INTERVAL = 64;

    /** 投掷时的跳跃初速（8.8 定点，负值向上）。本项目给定值。 */
    public static final int JUMP_VY8 = -3 << 8;

    private int x;
    private int y8;
    private int vx;
    private int vy8;
    private int throwTimer;
    private int throwsSoFar;
    private boolean alive = true;

    public HammerBro(int pixelX, int pixelY) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
        this.vx = -SPEED;                 // 初始朝左，与多数敌人的方向习惯一致
        this.throwTimer = THROW_INTERVAL;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return throwTimer; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.HAMMER_BRO; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }
    @Override public boolean stompable() { return true; }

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
        y8 += vy8;

        // 3. 落地吸附
        boolean grounded = false;
        int footPy = Fixed.px(y()) + BOX_H;
        if (vy8 > 0 && solidAt(map, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (rowOf(footPy) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - BOX_H) << 8;
            vy8 = 0;
            grounded = true;
        }

        // 4. 临边转身（已落地才判，避免刚出生下落时误判）
        if (grounded && vx != 0) {
            int leadPx = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
            if (!solidAt(map, leadPx, footPy + 1)) {
                vx = -vx;
            }
        }

        // 5. 投锤：按固定间隔朝玩家方向投出，且每隔一次附带起跳
        if (--throwTimer <= 0) {
            throwTimer = THROW_INTERVAL;
            int dir = (w.player.x < x) ? -1 : 1;
            w.spawnHammer(Fixed.px(x) + (dir < 0 ? 0 : BOX_W),
                    Fixed.px(y()) - Hammer.BOX, dir, this);
            if (grounded && (throwsSoFar++ % 2 == 0)) {
                vy8 = JUMP_VY8;
            }
        }
    }

    @Override
    public void stomp(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
        w.emit(World.Event.Type.SCORE, "hammerbro");
    }

    @Override
    public void kill(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        w.emit(World.Event.Type.SCORE, "hammerbro");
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
