package model;

/**
 * 库巴（Bowser），城堡关终点 BOSS。敌人对象号 {@code $2d}。
 *
 * <h2>行为</h2>
 * <ul>
 *   <li><b>不可踩</b>：{@link #stompable()} 恒 {@code false}，踩上去只会受伤
 *       （需求 E-11「特定击败条件」）。</li>
 *   <li><b>多段血</b>：{@link #INIT_HIT_POINTS} 发火球才倒下；未归零时
 *       {@link #kill(World)} 只扣血并放一声撞击音。</li>
 *   <li><b>在原点附近踱步</b>：横移出范围就换向，防止 BOSS 跑出自己的平台。</li>
 *   <li><b>周期性跳跃</b>：{@code frameTimer} 走完一次起跳。</li>
 *   <li><b>吐火</b>：仅世界 6 及以后（{@link #WORLD_FLAME_FROM}），
 *       吐出的火见 {@link BowserFlame}。</li>
 * </ul>
 *
 * <h2>数值来源与已知偏离（必须如实登记）</h2>
 * <p>本工作区<b>没有</b> SMB 反汇编源码，因此<b>不虚构 {@code asm:} 行号</b>，
 * 也不臆造 ROM 常量。能对齐项目的地方一律复用<b>已被自测锁定</b>的
 * {@link Tuning} 常量：
 * <ul>
 *   <li>横向速度、重力、最大下落速度全部取自 {@code Tuning.ENEMY_*}；</li>
 *   <li>血量 {@link #INIT_HIT_POINTS} 按需求 E-11 的「特定击败条件」取 5，
 *       并在自测里固定住；此处无反汇编可核对具体数值；</li>
 *   <li>起跳初速 {@link #JUMP_VY} 为 2 像素/帧（8.8 定点 -512），是行为合理的取值，
 *       <b>非</b>从 ROM 抄来的常量。</li>
 * </ul>
 * 拿到反汇编后应逐项替换并补出处。
 *
 * <p><b>清场策略</b>：原版打倒库巴会连带清空桥上敌人。本作<b>不</b>在
 * {@link #kill(World)} 里清列表——该方法是火球碰撞中
 * {@code for (Enemy e : enemies)} 内部调用的，直接 {@code clear()} 会抛
 * {@code ConcurrentModificationException}。城堡关的终点是斧头，
 * 碰到斧头后既有的 {@code stepBridgeCollapse} 会统一 {@code enemies.clear()}，
 * 因此行为上等价，且不引入并发问题。
 */
public final class Bowser implements Enemy {

    /** 对象号 {@code $2d}。 */
    public static final int ID = 0x2d;

    /** 判定盒宽（像素）：库巴体宽两列。 */
    public static final int BOX_W = 32;

    /** 判定盒高（像素）：三行精灵。 */
    public static final int BOX_H = 24;

    /** 血量：5 发火球。 */
    public static final int INIT_HIT_POINTS = 5;

    /** 横移速度（16 单位/像素），取项目敌人步行速度的量级 0.5 像素/帧。 */
    static final int SPEED = -Tuning.ENEMY_WALK_SPEED;

    /** 起跳初速（8.8 定点）：-2 像素/帧。 */
    static final int JUMP_VY = -2 << 8;

    /** 起跳等待帧数初值。 */
    static final int JUMP_WAIT_FRAMES = 0x20;

    /** 空中计时的回补帧数。 */
    static final int JUMP_REST_FRAMES = 0x20;

    /** 吐火间隔帧数。 */
    static final int FIRE_INTERVAL = 0x20;

    /** 从第几世界开始吐火。 */
    static final int WORLD_FLAME_FROM = 6;

    /** 离原点多远就换向（像素）。 */
    static final int ORIGIN_RANGE_PX = 0x21;

    private int x;
    private int y8;
    private int vy8;
    /** 朝向：+1 向右，-1 向左。 */
    private int dir = -1;
    /** 起跳倒计时：正数递减，负数表示空中（递增回 0）。 */
    private int frameTimer = JUMP_WAIT_FRAMES;
    /** 距下次吐火的剩余帧数。 */
    private int fireTimer = FIRE_INTERVAL;
    private int hitPoints = INIT_HIT_POINTS;
    /** 初始横坐标（原点）。 */
    private final int origX;
    private boolean alive = true;

    /**
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素
     */
    public Bowser(int worldX, int pixelY) {
        this.x = worldX;
        this.y8 = pixelY << 8;
        this.origX = worldX;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return dir * SPEED; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return frameTimer; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.BOWSER; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 踩不死。 */
    @Override public boolean stompable() { return false; }

    /** 剩余血量（自测用）。 */
    public int hitPoints() { return hitPoints; }

    /**
     * 火球命中：扣 1 点血，归零才倒下。
     *
     * <p>未归零时放一声撞击音、火球照常消失（由调用方 {@code fb.explode()} 负责）。
     */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        if (--hitPoints > 0) {
            w.emit(World.Event.Type.SOUND, "collision");
            return;
        }
        alive = false;
        vy8 = JUMP_VY;
        w.emit(World.Event.Type.SOUND, "victory");
        w.emit(World.Event.Type.SCORE, "bowser");
    }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        stepHorizontal(w);
        stepVertical(w);
        stepFire(w);
    }

    /** 横移 + 原点范围夹紧。 */
    private void stepHorizontal(World w) {
        // 面朝玩家：玩家重心在右侧就朝右走。
        dir = (w.player.boxLeft() + w.player.boxWidth() / 2 >= Fixed.px(x) + BOX_W / 2) ? 1 : -1;

        int next = x + dir * SPEED;
        int nextPixel = Fixed.px(next);
        if (solidAt(w.tileMap, nextPixel + (dir > 0 ? BOX_W : 0), Fixed.px(y()) + BOX_H / 2)) {
            dir = -dir;                                   // 撞墙换向
            return;
        }
        x = next;

        int offPx = Fixed.px(x) - Fixed.px(origX);
        if (Math.abs(offPx) >= ORIGIN_RANGE_PX) {
            dir = offPx > 0 ? -1 : 1;                     // 出范围就往回走
        }
    }

    /** 重力 + 周期性起跳。 */
    private void stepVertical(World w) {
        if (frameTimer > 0) {
            frameTimer--;
            if (frameTimer == 0) {
                vy8 = JUMP_VY;                            // 起跳
                frameTimer = -JUMP_REST_FRAMES;           // 负数期间表示「空中」
            }
        } else if (frameTimer < 0) {
            frameTimer++;                                 // 空中不计时
        }

        vy8 += Tuning.ENEMY_GRAVITY;
        int maxVy = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxVy) {
            vy8 = maxVy;
        }
        y8 += vy8;

        int footPy = Fixed.px(y()) + BOX_H;
        if (vy8 > 0 && solidAt(w.tileMap, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (((footPy - Tuning.STATUS_BAR_HEIGHT) >> 4) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - BOX_H) << 8;
            vy8 = 0;
            if (frameTimer < 0) {
                frameTimer = 0;                           // 落地后开始下一次起跳倒计时
            }
        }
    }

    /** 吐火：世界 6 起，按固定间隔朝玩家方向吐。 */
    private void stepFire(World w) {
        if (w.level.world() < WORLD_FLAME_FROM) {
            return;
        }
        if (--fireTimer > 0) {
            return;
        }
        fireTimer = FIRE_INTERVAL;
        int mouthPx = Fixed.px(x) + (dir > 0 ? BOX_W : 0);
        w.spawnBowserFlame(mouthPx, Fixed.px(y()) + BOX_H / 2, dir);
    }

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
        if (row < 0 || col < 0) {
            return false;
        }
        if (col >= map.width() || row >= map.height()) {
            return true;      // 世界边界外按实心处理
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }
}
