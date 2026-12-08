package model;

/**
 * 龟类敌人：绿龟、红龟、铁头。原版对象号分别是 {@code $00}/{@code $03}/{@code $02}。
 *
 * <p>三态：<b>行走</b> → 被踩<b>缩壳</b> → 再踩/侧撞<b>滑行壳</b>。滑行速度取
 * smbdis.asm:11292 {@code DemotedKoopaXSpdData: dc.b $08, $f8}，即 ±0.5 px/帧。
 * 行走与重力参数与 {@link Goomba} 相同（同走 {@code MoveNormalEnemy}，见
 * asm:9087-9090 的 {@code EnemyMovementSubs} 前四项都是 {@code MoveNormalEnemy}）。
 *
 * <h2>三种变体为何共用一个类</h2>
 * 它们的行走、重力、踩踏、踢壳代码<b>完全同一条</b>（{@code MoveNormalEnemy} +
 * {@code EnemyStomped} + {@code HandlePECollisions}），差异只有两条开关：
 * <ul>
 *   <li>{@link Kind#RED}：脚下没有地面时<b>转身</b>而不是掉下去——asm:12431
 *       {@code NoEToBGCollision} 跳到 asm:12573 {@code ChkForRedKoopa}，
 *       命中 {@code Enemy_ID == RedKoopa} 且 {@code Enemy_State == 0} 就转
 *       asm:12614 {@code ChkForBump_HammerBroJ} → asm:12624 {@code InvEnemyDir} 反向。</li>
 *   <li>{@link Kind#BUZZY}：火球打不穿（asm:11061 {@code FireballEnemyCollision} 的免疫例外）。</li>
 * </ul>
 * 这里按需求 R3.1 不抽敌人公共基类，只用一个枚举区分差异，避免把 180 行的
 * 行走/踩踏逻辑复制三份。
 *
 * <p>飞龟（{@code $0e/$0f/$10}）不走这里，见 {@link Paratroopa}——它连「缩壳/踢壳」
 * 都没有，踩一下只是掉翅膀变回行走龟。
 */
public final class Koopa implements Enemy {

    /** 行走态碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 行走态碰撞盒高（像素）。龟比 Goomba 高，站姿 24px。 */
    public static final int BOX_H = 24;
    /** 缩壳后的碰撞盒高（像素）。 */
    public static final int SHELL_H = 16;
    /** 铁头站立高度：比龟矮一头，与 {@link Goomba} 同高 16px。 */
    public static final int BUZZY_BOX_H = 16;

    /** 状态机。 */
    public enum State {
        /** 正常行走。 */
        WALKING,
        /** 静止的壳。 */
        SHELL,
        /** 被踢出的滑行壳。 */
        SLIDING
    }

    /** 龟的原版对象号变体，只影响「边缘转身」与「抗火」两条开关。 */
    public enum Kind {
        /** 绿龟 {@code $00}：走到边缘会掉下去。 */
        GREEN,
        /** 红龟 {@code $03}：脚下无地面时转身，不掉下去。 */
        RED,
        /** 铁头 {@code $02}（Buzzy Beetle）：行为同绿龟，但火球打不穿。 */
        BUZZY
    }

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;
    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;
    /** 水平速度，单位 16 单位/帧。 */
    private int vx;
    /** 垂直速度，8.8 定点。 */
    private int vy8;

    private State state = State.WALKING;
    private boolean alive = true;

    /**
     * 壳的复活倒计时，照 asm:11509-11511 写入、asm:9311-9353 {@code ReviveStunned} 递减。
     *
     * <p><b>单位是「区间计时器次」，不是帧</b>：原版这颗是 {@code EnemyIntervalTimer}
     * （{@code $0796}），落进 asm:796-800 的区间计时器段（下标 {@code ≥ $15}），
     * 每 {@code $14 + 1 = 21} 帧才减 1。所以 {@code $10} 换算成帧约 336 帧（5.6 秒），
     * 这正好对上「缩壳后放着不管、过几秒它自己爬起来」的手感；按帧减会变成 16 帧复活。
     */
    private int intervalTimer;

    /**
     * 这颗壳自己的连撞计数，照 asm:11653 {@code inc ShellChainCounter,x}。
     *
     * <p>原版 {@code ShellChainCounter}（{@code $0492}）与 {@code Enemy_State} 同段、
     * <b>按敌人槽下标寻址</b>，所以每只壳各记各的。早先本移植用 {@link World} 上的一个
     * 全局计数，同屏两颗滑行壳同时刷分时分数会串在一起。
     */
    private int shellChain;

    /** 打一颗壳后写入的复活倒计时（区间计时器次），asm:11497 {@code RevivalRateData} 第 0 项。 */
    public static final int REVIVE_INTERVAL_TICKS = 0x10;

    /** 复活后的水平速度绝对值，asm:9210 {@code RevivedXSpeed: dc.b $08, $f8}。 */
    private static final int REVIVE_SPEED = 0x08;

    /** 变体，默认绿龟（保持既有两参构造的行为不变）。 */
    private final Kind kind;

    /**
     * 绿龟。
     *
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素（指碰撞盒左上角）
     */
    public Koopa(int worldX, int pixelY) {
        this(worldX, pixelY, Kind.GREEN);
    }

    /**
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素（指碰撞盒左上角）
     * @param kind   变体（绿龟/红龟/铁头）
     */
    public Koopa(int worldX, int pixelY, Kind kind) {
        this.x = worldX;
        this.y8 = pixelY << 8;
        this.vx = Tuning.ENEMY_WALK_SPEED;
        this.kind = kind;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }

    /**
     * 壳的复活倒计时，照原版 {@code EnemyIntervalTimer}（{@code $0796}）。
     *
     * <p>行走态恒 0（原版这颗计时器平时不参与行走逻辑）；缩壳/滑行时从
     * {@link #REVIVE_INTERVAL_TICKS} 往下数，归零即复活成行走龟。
     */
    @Override public int timer() { return intervalTimer; }

    @Override public boolean alive() { return alive; }

    /** 这颗壳自己的连撞计数，见 {@link #shellChain}。 */
    @Override public int shellChainCount() { return shellChain; }

    @Override public void incShellChain() { shellChain++; }

    /** 对象号按变体返回，照 asm:597-599 {@code GreenKoopa/RedKoopa/BuzzyBeetle}。 */
    @Override public int id() {
        switch (kind) {
            case RED:   return EnemySpawner.RED_KOOPA;
            case BUZZY: return EnemySpawner.BUZZY_BEETLE;
            default:    return EnemySpawner.GREEN_KOOPA;
        }
    }

    /** 掉头，照 asm:11702-11708：水平速度取反。缩壳时 {@code vx} 为 0，取反仍为 0。 */
    @Override public void turnAround() { vx = -vx; }

    /** 当前状态。 */
    public State state() { return state; }

    /** 变体（绿龟/红龟/铁头）。 */
    public Kind kind() { return kind; }

    /**
     * 火球打不死。
     *
     * <p>依据 asm:11061 {@code FireballEnemyCollision}：命中后先按对象号判免疫，
     * 铁头（{@code $02}）在免疫表内，火球穿过它继续飞。这里用同一开关让
     * {@link World} 的火球判定跳过本对象。
     */
    @Override public boolean fireballProof() { return kind == Kind.BUZZY; }

    /** 当前碰撞盒高度（像素），随状态与变体变化。 */
    @Override public int boxHeight() {
        if (state != State.WALKING) {
            return SHELL_H;
        }
        return kind == Kind.BUZZY ? BUZZY_BOX_H : BOX_H;
    }

    @Override public int boxWidth() { return BOX_W; }

    @Override public boolean stompable() { return alive; }

    /**
     * 踩「静止的壳」是踢壳，不是踩死。
     *
     * <p>依据 asm:11347-11358 {@code HandlePECollisions}：{@code Enemy_State} 去掉 d7 后
     * {@code >= $02}（即缩壳/滑行态）且 ID 不是 Goomba，就走踢壳分支——
     * 给 {@code $03 + StompChainCounter} 分，<b>不加连踩计数、不给 -4 反弹</b>。
     *
     * <p>只有 {@link State#SHELL} 算「静止的壳」；{@link State#SLIDING} 的 d7 已被置位
     * （asm:11352 {@code asl} 取 d7 为进位 → {@code bcs ChkForPlayerInjury}），
     * 踩它走的是 {@code EnemyStomped} → 停下，不是踢壳。
     */
    @Override public boolean stompKicksShell() { return alive && state == State.SHELL; }

    /**
     * 滑行壳是敌人间碰撞的「主动方」，照 asm:11631 {@code Enemy_State >= $06}：
     * 滑行态 state 为 {@code $03 | d7 = $83}，静止壳 {@code $02}、行走 {@code $00} 都跨不过这条线。
     */
    @Override public boolean slidingShell() { return alive && state == State.SLIDING; }

    @Override
    public void stomp(World w) {
        switch (state) {
            case WALKING:
                // 踩行走龟 → 缩壳。壳比站姿矮，需要把 y 下移对齐地面。
                // 站姿高度按变体取值（绿/红龟 24、铁头 16），不能写死 BOX_H。
                int standH = standHeight();
                state = State.SHELL;
                vx = 0;
                y8 += (standH - SHELL_H) << 8;
                // asm:11509-11511：被打成壳时写复活倒计时 $10（困难模式 $0b）。
                intervalTimer = REVIVE_INTERVAL_TICKS;
                w.emit(World.Event.Type.SOUND, "stomp");
                break;
            case SHELL:
                // 踩静止壳 → 踢出（朝玩家来的方向，此处按原版取向左）
                state = State.SLIDING;
                vx = Tuning.ENEMY_WALK_SPEED;
                w.emit(World.Event.Type.SOUND, "kick");
                break;
            case SLIDING:
                // 踩滑行壳 → 停下（asm:11352 的 d7 走 ChkForPlayerInjury → EnemyStomped
                // → HandleStompedShellE：状态回 $04 并**重写**倒计时 $10）。
                state = State.SHELL;
                vx = 0;
                intervalTimer = REVIVE_INTERVAL_TICKS;
                w.emit(World.Event.Type.SOUND, "stomp");
                break;
            default:
                break;
        }
    }

    /** 站姿高度（像素），按变体区分：绿/红龟 24，铁头与栗宝宝同高 16。 */
    private int standHeight() {
        return kind == Kind.BUZZY ? BUZZY_BOX_H : BOX_H;
    }

    /**
     * 壳的复活倒计时到点 → 变回行走龟，照 asm:9339-9353 {@code ReviveStunned}。
     *
     * <pre>
     * 计时器非 0 → 什么都不做（原版跳到 ChkKillGoomba 检查栗宝宝擦除）
     * 计时器 = 0 → Enemy_State 清零（回正常态）
     *             副方向 = (FrameCounter & 1) + 1，即 1=右 / 2=左
     *             水平速度 = RevivedXSpeed[FrameCounter & 1]：$08 / $f8
     * </pre>
     *
     * <p>原版那颗方向与速度取自同一个 {@code FrameCounter} 的 d0，所以方向与速度天然一致；
     * 这里同样用一个判断，别拆成两个随机源。
     */
    private void revive(World w) {
        int standH = standHeight();
        state = State.WALKING;
        vx = (w.frame() & 1) == 0 ? REVIVE_SPEED : -REVIVE_SPEED;
        // 站姿比壳高 8px，脚底不动 → 盒顶抬回去。
        y8 -= (standH - SHELL_H) << 8;
        intervalTimer = 0;
    }

    @Override
    public void kill(World w) {
        if (state == State.WALKING) {
            // 侧向撞击行走龟 = 缩壳（不致死），照原版
            stomp(w);
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        // asm:11173 ShellOrBlockDefeat → asm:11185-11187 {lda #$02 ;award 200 points by default}
        // → jsr SetupFloateyNumber。龟不属于 Goomba/HammerBro 两个特例，故取默认的 200 分。
        w.makeFloateyNum(SHELL_DEFEAT_CTRL, Fixed.px(x), y());
    }

    /** 被打死时的点数控制码，asm:11185 {@code lda #$02}（= 200 分）。 */
    private static final int SHELL_DEFEAT_CTRL = 0x02;

    /**
     * 被壳或砖块打败 = 原版 {@code ShellOrBlockDefeat}(asm:11173)。
     *
     * <p>与 {@link #kill} 的区别：行走态的龟<b>也直接死</b>。原版在这里无条件置
     * {@code Enemy_State} 的 d5（asm:11181-11184），所以滑行壳撞上一只正在走的龟是「撞死」
     * 而不是「撞成壳」。{@link #kill} 保留行走态缩壳，是因为它承担的是玩家侧撞的语义。
     */
    @Override
    public void shellDefeat(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        // asm:11185-11187 {lda #$02 ;award 200 points by default} → jsr SetupFloateyNumber。
        w.makeFloateyNum(SHELL_DEFEAT_CTRL, Fixed.px(x), y());
    }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // 0. 壳的复活倒计时，asm:9311-9353 ReviveStunned。
        //    位置照原版：ReviveStunned 在 MoveNormalEnemy 的开头，早于移动与重力；
        //    计时器归零那一帧只切状态与速度就 rts（不移动）。递减节奏走区间计时器
        //    （每 21 帧一次），不能按帧减——见 intervalTimer 的注释。
        if (state != State.WALKING) {
            if (intervalTimer > 0 && w.intervalTimerTick()) {
                intervalTimer--;
            }
            if (intervalTimer == 0) {
                revive(w);
                return;
            }
        }
        TileMap map = w.tileMap;
        int boxH = boxHeight();

        // 1. 撞墙转身 + 水平移动（静止壳不移动）
        //    探点用本帧移动前的 X：asm:9072-9080 里 EnemyToBGCollisionDet 在
        //    EnemyMovementSubs 之前；Y 取盒中心那一行（原版 +$14 落行 10，实测定案为
        //    空行，见 Goomba.step 注释与 .tmp/bbprobe.py）。
        if (vx != 0) {
            int probeX = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
            if (solidAt(map, probeX, Fixed.px(y()) + boxH / 2)) {
                vx = -vx;
            }
            x += vx;
        }

        // 2. 重力
        vy8 += Tuning.ENEMY_GRAVITY;
        int maxVy = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxVy) {
            vy8 = maxVy;
        }
        y8 += vy8;

        // 3. 落地吸附
        int footPy = Fixed.px(y()) + boxH;
        if (vy8 > 0 && solidAt(map, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (rowOf(footPy) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - boxH) << 8;
            vy8 = 0;
        }

        // 4. 红龟走到边缘转身（asm:12431 NoEToBGCollision → asm:12573 ChkForRedKoopa
        //    → asm:12614 ChkForBump_HammerBroJ → InvEnemyDir 反向）
        //    只有「已落地」（vy8 == 0）才判，否则刚出生还在下落时会被误判成走到边缘。
        if (kind == Kind.RED && state == State.WALKING && vx != 0 && vy8 == 0) {
            int leadPx = Fixed.px(x) + (vx < 0 ? 0 : BOX_W);
            if (!solidAt(map, leadPx, footPy + 1)) {
                vx = -vx;
            }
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

    private static int rowOf(int pixelY) {
        return (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }
}
