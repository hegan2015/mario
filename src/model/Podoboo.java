package model;

/**
 * 岩浆泡（Podoboo）：城堡关里从画面下沿窜上来的火球。原版对象号 {@code $0c}，
 * 走 asm:8145 {@code InitPodoboo} 与 asm:9188 {@code MovePodoboo}
 * （分派表见 asm:9099 {@code EnemyMovementSubs}）。
 *
 * <h2>行为（逐条对 asm）</h2>
 * <ul>
 *   <li><b>不动横向</b>：{@code MovePodoboo} 只走垂直分支，全程没有横向推进。</li>
 *   <li><b>出生在画面外</b>：asm:8146-8149 把 {@code Enemy_Y_HighPos} 与
 *       {@code Enemy_Y_Position} 都设成 {@code $02}，计时器设 {@code $01}、
 *       状态清 {@code $00}。<b>Y_Speed 没有被初始化</b>，所以它在屏幕下方
 *       先按重力慢慢下沉。</li>
 *   <li><b>周期</b>：asm:9189 先看 {@code EnemyIntervalTimer}；
 *       为 0 就重设位置、给上抛初速 {@code $f9}（−7 px/帧）、并把计时器设成
 *       {@code (LSFR & $0f) | $06}；非 0 则直接进纵向移动。
 *       <b>{@code EnemyIntervalTimer} 在 {@code $0796}，属 asm:796-800 的
 *       {@code $15-$23} 间隔计时器段，每 {@code $14}（21）帧才减 1</b>
 *       ——把它当帧计时器会快 21 倍。本类靠 {@link World#intervalTimerTick()} 认这一帧。</li>
 *   <li><b>重力</b>：一律走 asm:7643 {@code MoveJ_EnemyVertically → SetHiMax}：
 *       力 {@code $1c}（28/256 px/帧²）、限速 {@code $03}。上行段不设限——
 *       asm:7712 的上行限速分支要求 {@code $01} 非 0，而 podoboo 走
 *       {@code MoveJ_EnemyVertically} 时只给了 {@code $00}/{@code $02}，
 *       所以那一段被 {@code beq ExVMove} 跳过。</li>
 *   <li><b>杀不掉</b>：asm:11341 触碰玩家一律 {@code InjurePlayer}（踩上去也受伤）；
 *       asm:11168 {@code ChkOtherEnemies} 对 podoboo 直接返回，火球/龟壳/顶块全都无效。</li>
 * </ul>
 *
 * <h2>与实现的差异：坐标怎么落到本作</h2>
 * <p>原版起始 Y 是「页 2、低字节 2」= 514，而绘制用低字节（NES OAM 只有 8 位 Y），
 * 页 2 时又被 asm:14054 的越界判断直接擦掉不画。所以它真正「看得见」的上升段，
 * 是从低字节 255（屏幕下沿之下）一路升到低字节 {@code 2}。
 * 本作没有页的概念、也不做绕回，因此取等价的不绕回位置
 * {@code 514 − 256 = 258}（{@link #START_Y}），即屏幕底 240 再往下 18px。
 * 这样起跳点、上升 224px 的顶点（≈34px，正好在状态栏下沿 32px 之下一线）
 * 与原版可见轨迹一致。
 */
public final class Podoboo implements Enemy {

    /** 碰撞盒（与本作其余敌人同口径：用精灵整框，不照抄原版 $09 的 10×6 小框）。 */
    private static final int BOX_W = 16;
    private static final int BOX_H = 16;

    /**
     * 起跳位置（像素）＝{@code 0x0202 − 0x100}。
     *
     * <p>推导见类注释：原版「页 2 + 低字节 2」在可见段上等效于屏幕下沿再往下 18px。
     */
    public static final int START_Y = 0x0202 - 0x100;

    /** 出生时计时器初值：asm:8150 {@code lda #$02 … lsr} → {@code $01}（单位是间隔计时器的次）。 */
    static final int INIT_TIMER = 1;

    /** 上抛初速：asm:9198-9199 {@code lda #$f9}（−7 px/帧）。 */
    static final int JUMP_SPEED = -7;

    /** 纵向量力：asm:7643 起 {@code MoveJ_EnemyVertically: ldy #$1c}（28/256 px/帧²）。 */
    static final int GRAVITY = 0x1c;

    /** 下落限速：asm:7647 {@code SetHiMax: lda #$03}。 */
    static final int MAX_FALL = 3;

    /** 重设计时器时的固定下限：asm:9196 {@code ora #$06}。 */
    static final int TIMER_BASE = 6;

    /** 计时器随机位掩码：asm:9195 {@code and #%00001111}。 */
    static final int TIMER_MASK = 0x0f;

    /** 世界坐标 x，单位 16 单位/像素（全程不变）。 */
    private final int x;

    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;

    /** 垂直速度，8.8 定点。 */
    private int vy8;

    /** 距下一次起跳还剩几个「间隔计时器次」（每 21 帧减 1）。 */
    private int timerTicks = INIT_TIMER;

    private boolean alive = true;

    /**
     * @param worldX       出生世界坐标 x，单位 16 单位/像素
     * @param spawnPixelY  对象流里的纵向坐标——按 asm:8146-8149 会被「画面下方」覆盖，
     *                     这里保留参数只为与其余敌人的构造口径一致
     */
    public Podoboo(int worldX, int spawnPixelY) {
        this.x = worldX;
        this.y8 = START_Y << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return 0; }
    @Override public int vy() { return vy8 >> 4; }

    /** 剩余起跳间隔，单位是间隔计时器的「次」（每 21 帧一次），不是帧。 */
    @Override public int timer() { return timerTicks; }

    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.PODOBOO; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 踩不死：asm:11341 对 podoboo 直接跳 {@code InjurePlayer}。 */
    @Override public boolean stompable() { return false; }

    /** 火球也打不掉：asm:11168 {@code ChkOtherEnemies} 遇到 podoboo 就返回。 */
    @Override public boolean fireballProof() { return true; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // asm:796-800：EnemyIntervalTimer 只在区间计时器归零的那一帧减 1。
        if (timerTicks > 0 && w.intervalTimerTick()) {
            timerTicks--;
        }
        // asm:9189-9199：计时器到期 → 重设位置、重设计时器、给上抛初速。
        if (timerTicks == 0) {
            restart(w);
        }
        // asm:7705 ImposeGravity：先按当前速度移动，再把重力加进速度。
        y8 += vy8;
        vy8 += GRAVITY;
        if (vy8 > MAX_FALL << 8) {
            vy8 = MAX_FALL << 8;
        }
    }

    /** asm:8189-8199：重设到画面下方 → 随机计时器 → 上抛。 */
    private void restart(World w) {
        y8 = START_Y << 8;
        vy8 = JUMP_SPEED << 8;
        timerTicks = TIMER_BASE | (randomByte(w) & TIMER_MASK);
    }

    /**
     * 取 asm:6386 {@code lda PseudoRandomBitReg+1,x} 的那一个字节。
     *
     * <p>{@code x} 是原版敌人槽位偏移（0-4），这里用它在敌人列表里的下标顶替。
     * 只在起跳那一次读，{@code indexOf} 的开销可以接受。读不到（自测里直接 new 出来的
     * 实例没进列表）时按槽 0 处理。
     */
    private int randomByte(World w) {
        int slot = w.enemies.indexOf(this);
        return w.pseudoRandomByte(1 + Math.max(0, slot));
    }
}
