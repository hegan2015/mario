package model;

/**
 * Goomba（栗宝宝）。原版对象号 {@code $06}（{@link EnemySpawner#GOOMBA}）。
 *
 * <p>行为照 smbdis.asm 的 {@code MoveNormalEnemy}(asm:9294) 与
 * {@code ImposeGravitySprObj}(asm:7667) 简化移植：恒定水平速度、受重力、
 * 撞到实心块转身、被踩扁后进入「扁」状态并在
 * {@link Tuning#GOOMBA_FLAT_FRAMES} 帧后移除。
 *
 * <p><b>坐标约定</b>：{@link #x()} / {@link #y()} 与 {@link Player} 一致，
 * 用 {@link Fixed#PIXEL}＝16 单位/像素。内部垂直位置用 8.8 定点（256＝1px），
 * 因为原版重力增量 {@link Tuning#ENEMY_GRAVITY} 是按 8.8 定义的，
 * 换成 16 单位会引入除不尽的累积误差。
 *
 * <p><b>未实现</b>（需 ROM 真值，见 docs/05 §7）：踩扁后的敌人之间碰撞、
 * 屏幕外冻结（{@code EnemyOffscrBitsMasked}）、成组踩踏连击计分。
 */
public final class Goomba implements Enemy {

    /** 碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 碰撞盒高（像素）。 */
    public static final int BOX_H = 16;

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;
    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;
    /** 水平速度，单位 16 单位/帧。 */
    private int vx;
    /** 垂直速度，8.8 定点。 */
    private int vy8;

    /** 被踩扁后剩余的「扁」帧数；0 表示未被踩。 */
    private int flatTimer;
    private boolean alive = true;

    /**
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素
     */
    public Goomba(int worldX, int pixelY) {
        this.x = worldX;
        this.y8 = pixelY << 8;
        this.vx = Tuning.ENEMY_WALK_SPEED;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return flatTimer; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.GOOMBA; }
    @Override public void turnAround() { vx = -vx; }

    /** 是否已被踩扁（仍在「扁」状态倒计时中）。 */
    public boolean flattened() { return flatTimer > 0; }

    /**
     * 被踩扁即算已消灭：压扁倒计时期间 {@link #alive()} 仍是 {@code true}
     * （还要继续画那个扁片），但对玩家来说这只 Goomba 已经不存在了。
     */
    @Override public boolean defeated() { return !alive || flatTimer > 0; }

    @Override public boolean stompable() { return alive && flatTimer == 0; }

    @Override public int boxWidth() { return BOX_W; }

    @Override public int boxHeight() { return BOX_H; }

    /**
     * 碰撞盒左右边界——<b>不是</b>精灵尺寸。
     *
     * <p>原版 Goomba 走 asm:8141 {@code InitGoomba → jmp SmallBBox}，
     * asm:8210 {@code SmallBBox: lda #$09}，即用 {@code BoundBoxCtrlData} 索引 9
     * （asm:12777）＝ UL(3,14) LR(13,20)：水平只占 x+3..x+13（宽 10px），
     * 而不是 16px 全宽。
     *
     * <p>为什么必须逐像素对齐：盒宽 16 会让玩家在 1-1 撞那只 Goomba 时
     * 提前 1 帧判碰撞（ROM 实测玩家 x=294 时两盒还差 1px 不重叠）。
     */
    @Override public int hitboxLeft() { return Fixed.px(x()) + Tuning.BBOX_CTRL_SMALL_ENEMY[0]; }

    @Override public int hitboxRight() { return Fixed.px(x()) + Tuning.BBOX_CTRL_SMALL_ENEMY[2]; }

    /**
     * 上下边界同样走 ctrl 9：{@code $cf}+14 .. {@code $cf}+20。
     *
     * <p>本作 y 记的是精灵顶，比原版 {@code $cf} 大 {@link Tuning#ENEMY_Y_MINUS_CF}，
     * 故换算成 +6/+12。之前用取整盒 16 高（{@code [y,y+16]}），盒顶比原版高 6px、
     * 盒底低 4px，1-1 那只 Goomba 会早 2 帧判接触（stomp 段帧 195 起 22 处分叉）。
     * 原版同帧实测：{@code $cf}=184、盒 [198,204]、玩家盒底 194（未踩）→ 199（踩到）。
     */
    @Override
    public int hitboxTop() {
        return Fixed.px(y()) + Tuning.BBOX_CTRL_SMALL_ENEMY[1] - Tuning.ENEMY_Y_MINUS_CF;
    }

    @Override
    public int hitboxBottom() {
        return Fixed.px(y()) + Tuning.BBOX_CTRL_SMALL_ENEMY[3] - Tuning.ENEMY_Y_MINUS_CF;
    }

    @Override
    public void stomp(World w) {
        if (flatTimer > 0) {
            return;
        }
        flatTimer = Tuning.GOOMBA_FLAT_FRAMES;
        vx = 0;
        w.emit(World.Event.Type.SOUND, "stomp");
        // 这里不发 SCORE 事件：原版踩敌不给「本敌对象」加分，而是由碰撞处理按连踩
        // 计数结算（asm:11500-11508 HandleStompedShellE），落地在 World.awardStompedEnemy。
    }

    @Override
    public void kill(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        // 侧向撞击/顶砖打死，asm:11173 ShellOrBlockDefeat → asm:11188-11190
        // {lda #$01 ;award 100 points for goomba} → jsr SetupFloateyNumber。
        // 注意这是「按敌人种类定死 100 分」，与踩踏的连踩计数（asm:11503-11508）无关。
        w.makeFloateyNum(SHELL_DEFEAT_CTRL, Fixed.px(x), y());
    }

    /** 被打死时的点数控制码，asm:11190 {@code lda #$01}（= 100 分）。 */
    private static final int SHELL_DEFEAT_CTRL = 0x01;

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        if (flatTimer > 0) {
            // 扁状态：原地倒计时，结束后移除（照 asm:9361 ChkKillGoomba 的计时器语义）
            if (--flatTimer == 0) {
                alive = false;
            }
            return;
        }

        TileMap map = w.tileMap;

        // 1. 撞墙转身 + 水平移动
        //    探点用**本帧移动前**的 X：asm:9072-9080 RunNormalEnemies 的顺序是
        //    EnemyToBGCollisionDet（内含 DoEnemySideCheck）在 EnemyMovementSubs 之前，
        //    侧向探测看到的是上一帧走完的位置。探点像素照 BlockBuffer_X_Adder：
        //    左探 +$00、右探 +$10（=BOX_W）；BlockBuffer_Y_Adder 两个方向都是 +$14。
        //    Y 口径实测（.tmp/bbprobe.py 读原版 $0500 Block_Buffer）：原版站地 Goomba
        //    Enemy_Y=$b8，+$14 后 &$f0-$20 = $a0 → 行 10 是**空**，脚下行 11 才是 $54
        //    地面；行 10 对应本作世界 y 160..175，即盒中心那一行，故探点取 y+BOX_H/2。
        //    撞墙时 EnemyTurnAround（asm:11683 → RXSpd）只把 X_Speed 取反，X_MoveForce
        //    原样保留，同一帧的 EnemyMovementSubs 立刻按新速度走一步——所以取反后要马上
        //    x += vx，一帧都不丢。ROM 实测（1-1 撞墙那只 Goomba）像素 x 719 → 720 → 719：
        //    它在 720 那帧才转身，正是「探点用移动前 X」的直接证据（用移动后的位置探，
        //    会停在 719 上不动，永远走不出 720）。
        int probeX = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
        if (solidAt(map, probeX, Fixed.px(y()) + BOX_H / 2)) {
            vx = -vx;
        }
        x += vx;

        // 2. 重力（照 ImposeGravity，上限 ENEMY_MAX_FALL_SPEED）
        vy8 += Tuning.ENEMY_GRAVITY;
        int maxVy = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxVy) {
            vy8 = maxVy;
        }
        y8 += vy8;

        // 3. 落地吸附：脚下为实心则停在该瓦片顶面
        int footPy = Fixed.px(y()) + BOX_H;
        if (vy8 > 0 && solidAt(map, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (rowOf(footPy) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - BOX_H) << 8;
            vy8 = 0;
        }
    }

    // ---- 瓦片查询（参数一律为像素） ----

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = rowOf(pixelY);
        if (row < 0 || col < 0) {
            return false;
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }

    /** 世界像素 y → 瓦片行号（第 0 行对应世界 y＝{@link Tuning#STATUS_BAR_HEIGHT}）。 */
    private static int rowOf(int pixelY) {
        return (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }
}
