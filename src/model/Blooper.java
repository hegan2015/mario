package model;

/**
 * 乌贼（Blooper）：水下关（2-2、7-2）的主力敌人，原版对象号 {@code $07}，
 * 走 asm:9469 {@code MoveBloober}（分派表 asm:9094）。
 *
 * <h2>数值出处</h2>
 * <p>本类逐条照 asm:9469 {@code MoveBloober} 与 asm:9521 {@code ProcSwimmingB} 复刻，
 * 每个常量都带行号。早先此处注释写的是「本工作区没有 SMB 反汇编源，数值是按原版
 * 可见行为给的合理实现值」——那是 {@code eeb21b4}/{@code 66ebff7} 时期的事实，反汇编
 * 后来已取到 {@code tools/ref/}（因版权 {@code .gitignore} 排除、不入库，见 docs/05 §0），
 * 但注释没人回改，于是这套自创参数一直挂着「无法核实」的名义留在代码里。
 * 本次替掉三个近似值：固定 32 帧准点翻转、纵向恒速 0.5px/帧、横向恒速 0.25px/帧。
 *
 * <h2>原版行为（与本类实现逐段对应）</h2>
 * <ol>
 *   <li><b>朝向不是定时重算，是按伪随机概率重算</b>（asm:9471-9486）：
 *       {@code PseudoRandomBitReg+1,x} 与 {@code BlooberBitmasks}（asm:9466，
 *       普通模式 {@code %00111111}）相与，<b>结果为 0 才重算</b>（约 1/64 的帧），
 *       非 0 直接去游动。所以原版乌贼是「一整段朝同一方向游、偶尔掉头」，
 *       不是本作原先那样每 32 帧准点掉头。</li>
 *   <li><b>重算朝向时奇偶槽走法不同</b>（asm:9477-9486）：偶数槽（0/2/4/6）用
 *       {@code PlayerEnemyDiff}（asm:12636）的 8 位差值符号判敌人在玩家左还是右；
 *       奇数槽（1/3/5/7）直接抄 {@code Player_MovingDir}。本作没有槽位数组，
 *       用存活列表下标顶替（{@link Podoboo#randomByte} 同口径，不在列表里时按槽 0）。</li>
 *   <li><b>纵向是一条三段状态机</b>（asm:9521-9575），状态记在
 *       {@code BlooperMoveCounter}（{@code $a0}，与 {@code Enemy_Y_Speed} 同址）：
 *       <ul>
 *         <li>段 0（d0=d1=0）每 8 帧给 {@code Enemy_Y_MoveForce} +1（asm:9531-9541），
 *             加到 2 时推进段 1；</li>
 *         <li>段 1（d0=1）每 8 帧 −1（asm:9543-9555），减到 0 时推进段 2 并把
 *             {@code EnemyIntervalTimer} 设为 2；</li>
 *         <li>段 2（d1=1）此后 {@code MoveForce} 停在 0——不再摆力，改成每 2 帧下移
 *             1px（asm:9561-9565）；间隔计时器到期后再看「敌人 +16px 是否仍小于玩家
 *             纵坐标」（asm:9569-9572），是则继续沉，否则计数器归 0、重新开始上浮。</li>
 *       </ul>
 *       每帧纵向位移是「减去 {@code MoveForce} 个<b>整像素</b>」（asm:9490-9495），
 *       {@code MoveForce} 在这里是像素速度不是小数累加器。于是一个上浮周期是
 *       8×1 + 8×2 + 8×1 = 32px（24 帧），快慢交替，与原先恒速 0.5px/帧的锯齿完全不同。</li>
 *   <li><b>横向速度恒等于纵向力</b>（asm:9536-9537 两条 {@code sta} 写同一个累加器值：
 *       {@code Enemy_Y_MoveForce} 与 {@code BlooperMoveSpeed}，后者 {@code $58} 与
 *       {@code Enemy_X_Speed} 同址）：横移跟着力走 0/1/2 px，于是上浮最快时横移最快、
 *       段 2 下沉时 {@code MoveForce=0} → <b>横向完全停住</b>。原版那种「斜着窜上来、
 *       然后戳在原地往下沉」的观感就来自这里，恒速横移给不出来。</li>
 *   <li><b>顶到状态栏下沿就不动</b>（asm:9493-9494 {@code cmp #$20 / bcc SwimX}）：
 *       新纵坐标 {@code < $20} 就不写回位置，但横向照走。</li>
 *   <li><b>不受重力</b>：{@code MoveBloober} 全程不调 {@code ImposeGravity}。</li>
 * </ol>
 *
 * <h2>与实现的差异（都是刻意选择，不是疏漏）</h2>
 * <ul>
 *   <li>asm:9472 用 {@code SecondaryHardMode} 作 {@code BlooberBitmasks} 的偏移
 *       （二次通关换 {@code %00000011}，重算朝向的概率从 1/64 升到 1/4）。本作未接
 *       二次通关困难模式——{@code World.java:1626} 给 spawner 传的就是 {@code false}，
 *       此处同样固定取普通模式那项，两处口径一致。</li>
 *   <li>asm:9518 {@code MoveDefeatedBloober → MoveEnemySlowVert}（{@code Enemy_State}
 *       d5 置位后慢慢下沉）：本作一律 {@code alive = false} 移出列表，
 *       与 {@link CheepCheep}、{@link Podoboo} 同口径。</li>
 *   <li>原版纵坐标是 8 位屏幕内坐标（{@code Floatdown} 的 {@code inc} 会在页内回绕），
 *       本作 {@code y8} 是不绕回的世界坐标（{@link #y8}），钳位与比较都按不绕回处理，
 *       与 {@link Podoboo} 类注释里那条「取等价的不绕回位置」是同一个取舍。</li>
 *   <li>asm:9570 的 {@code adc #$10} 前面没有 {@code sec}，进位是上一条算术指令留下的
 *       残值（6502 的 {@code lda}/{@code beq} 不碰 C）。这里按进位 0 算，
 *       等价于比较阈值差 1px，无法也不必复刻。</li>
 * </ul>
 *
 * <h2>验证现状（别把上面这些当成已经 ROM 实测）</h2>
 * <p>数值有 asm 行号可核，但 {@code ./run.sh --oracle} 的按键脚本只能进 1-1，
 * 乌贼只在 2-2、7-2 出现——所以本类属于 docs/06 表的<b>第一栏</b>（反汇编核准），
 * 不是第二栏（ROM 实测核准）。行为特征由 {@code SelfTest.blooper()} 钉住。
 */
public final class Blooper implements Enemy {

    /** 精灵与碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 精灵与碰撞盒高（像素）。 */
    public static final int BOX_H = 16;

    /** asm:9466 {@code BlooberBitmasks} 第 0 项 {@code %00111111}（普通模式）。 */
    static final int BITMASK_NORMAL = 0x3f;

    /** asm:9473-9474 取的是 {@code PseudoRandomBitReg+1,x}，x 为槽位。 */
    static final int LSFR_SLOT_OFS = 1;

    /** asm:9525-9532：{@code FrameCounter} 低 3 位非 0 就直接返回，即每 8 帧摆一次力。 */
    static final int FORCE_FRAME_MASK = 0x07;

    /** asm:9535 {@code adc #$01} 与 asm:9548 {@code sbc #$01}：每档一级。 */
    static final int FORCE_STEP = 1;

    /** asm:9538 {@code cmp #$02}：力加到 2 就从段 0 推进段 1。 */
    static final int FORCE_PHASE_OVER = 2;

    /** asm:9522-9523 {@code and #%00000010}：置位即段 2（下沉）。 */
    static final int COUNTER_FLOATDOWN_BIT = 0x02;

    /** asm:9529-9530 {@code lsr / bcs}：置位即段 1（减速）。 */
    static final int COUNTER_SLOW_BIT = 0x01;

    /** asm:9553-9554：进段 2 时把 {@code EnemyIntervalTimer} 设为 2（单位是间隔次，非帧）。 */
    static final int SINK_TIMER = 2;

    /** asm:9561-9565 {@code Floatdown}：{@code lsr / bcs} 隔帧，即每 2 帧下移 1px。 */
    static final int SINK_FRAME_MASK = 0x01;

    /** asm:9570 {@code adc #$10}：与玩家比纵坐标时给敌人加的 16px 余量。 */
    static final int SINK_PLAYER_MARGIN_PX = 0x10;

    /** asm:9493-9494 {@code cmp #$20 / bcc SwimX}：状态栏下沿，越线就不更新纵向位置。 */
    static final int TOP_CLAMP_PX = 0x20;

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;

    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;

    /** asm:9522 的 {@code BlooperMoveCounter}（三段状态机，0/1/2）。 */
    private int moveCounter;

    /** asm:9533 的 {@code Enemy_Y_MoveForce}：纵向像素速度，同值兼作横向速度。 */
    private int moveForce;

    /** asm:9486 的 {@code Enemy_MovingDir}：1=右、2=左；抄玩家时可能是 0，见 {@link #vx()}。 */
    private int dir = MOVING_LEFT;

    /** asm:9554 的 {@code EnemyIntervalTimer}（{@code $0796}，每 21 帧才减 1）。 */
    private int sinkTimer;

    private boolean alive = true;

    /** asm:8207-8230 {@code InitBloober}：横速、纵力、计数器清 0，朝向给左。 */
    public Blooper(int worldX, int spawnPixelY) {
        this.x = worldX;
        this.y8 = spawnPixelY << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }

    /**
     * asm:9496-9516 {@code SwimX}/{@code LeftSwim}：横向位移量就是
     * {@code BlooperMoveSpeed}（＝当前的 {@code moveForce}），方向取 {@code MovingDir}。
     *
     * <p>原版 {@code dey / bne LeftSwim} 只把 1 当右，故 dir 为 2 <b>或 0</b> 都朝左——
     * 抄来的玩家朝向可能是 0（{@link Player#movingDir} 开局为 0），这里保持同一行为。
     */
    @Override
    public int vx() {
        return (dir == MOVING_RIGHT ? moveForce : -moveForce) * Fixed.PIXEL;
    }

    /** asm:9490-9495：每帧「减去力」，力为正即向上；本作 y 向下为正，故取负。 */
    @Override
    public int vy() {
        return -moveForce * Fixed.PIXEL;
    }

    /** 三段状态机当前段（0 加速上浮 / 1 减速上浮 / 2 下沉），供自测观察。 */
    @Override
    public int timer() { return moveCounter; }

    /** 当前力（纵向像素速度，兼横向速度），供自测观察。 */
    int moveForce() { return moveForce; }

    /** asm:9486：朝向是独立状态，段 2 横向停住时也不会归零。 */
    @Override
    public int movingDir() { return dir; }

    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.BLOOPER; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 可被踩死。 */
    @Override public boolean stompable() { return true; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // asm:790-800 DecTimers：IntervalTimerControl 归零的那些帧，间隔计时器才跟着减 1。
        // 原版对所有槽位一律减，与乌贼处在哪一段无关，故放在状态机之前。
        if (sinkTimer > 0 && w.intervalTimerTick()) {
            sinkTimer--;
        }

        // asm:9471-9486：伪随机命中（与结果为 0）才重算朝向，否则维持原方向继续游。
        retargetIfDue(w);

        // asm:9521-9575：三段状态机，改的是 moveForce / moveCounter / sinkTimer。
        procSwimming(w);

        // asm:9490-9495：整像素位移；新位置顶进状态栏（< $20）就不写回。
        int newYpx = (y8 >> 8) - moveForce;
        if (newYpx >= TOP_CLAMP_PX) {
            y8 = newYpx << 8;
        }

        // asm:9496-9516：按朝向横移（原版借位/进位落在页号上，本作 x 不分页）。
        // 位移量直接取 {@link #vx()}，不把那条三元式再抄一遍：抄成两份的话，
        // 改了这里而没改 vx()（或反之），自测「查 vx()」就测不到真正落地的位置——
        // 本次变异检验正是这样漏掉一例（把 vx() 改成恒 ±4 才被抓到）。
        x += vx();
    }

    /**
     * asm:9471-9486：LSFR 掩码决定是否重算朝向。
     *
     * <p>掩码非 0 时原版直接 {@code bne BlooberSwim} 跳过整段重算——
     * 这就是「乌贼不会一帧一帧贴着你掉头」的出处。
     */
    private void retargetIfDue(World w) {
        int slot = Math.max(0, w.enemies.indexOf(this));   // 不在列表里按槽 0（同 Podoboo）
        int lsfr = w.pseudoRandomByte(LSFR_SLOT_OFS + slot) & 0xff;
        if ((lsfr & BITMASK_NORMAL) != 0) {
            return;
        }
        if ((slot & 1) != 0) {
            // asm:9479-9481：奇数槽抄玩家朝向（含 0，见 {@link #vx()} 的说明）。
            dir = w.player.movingDir;
            return;
        }
        // asm:9482-9485：偶数槽默认朝左，{@code PlayerEnemyDiff}（asm:12636）的差值
        // 为负（敌人在玩家左边）才 dey 成右。原版 A 是「页号相减再减借位」的高字节，
        // 其 d7 就等于世界像素差的符号，故这里直接用世界像素差，不必绕相机。
        int diff = Fixed.px(x) - Fixed.px(w.player.x);
        dir = diff >= 0 ? MOVING_LEFT : MOVING_RIGHT;
    }

    /**
     * asm:9521-9555 {@code ProcSwimmingB}：驱动上浮段的力，并在减到 0 时挂上下沉计时器。
     *
     * <p>段 2 的分支 {@code ChkForFloatdown} 在 {@link #step} 之外另走
     * {@link #chkForFloatdown}，因为原版那一段会绕过 8 帧节流。
     */
    private void procSwimming(World w) {
        if ((moveCounter & COUNTER_FLOATDOWN_BIT) != 0) {
            chkForFloatdown(w);                   // asm:9522-9523
            return;
        }
        if ((w.frame() & FORCE_FRAME_MASK) != 0) {
            return;                               // asm:9525-9532：每 8 帧才走一次
        }
        if ((moveCounter & COUNTER_SLOW_BIT) == 0) {
            // asm:9531-9541：加速段——力 +1（8 位回绕语义），加到 2 就推进状态。
            moveForce = (moveForce + FORCE_STEP) & 0xff;
            if (moveForce == FORCE_PHASE_OVER) {
                moveCounter++;
            }
        } else {
            // asm:9543-9555：减速段——力 −1，减到 0 就进段 2 并挂上间隔计时器。
            moveForce = (moveForce - FORCE_STEP) & 0xff;
            if (moveForce == 0) {
                moveCounter++;
                sinkTimer = SINK_TIMER;
            }
        }
    }

    /**
     * asm:9557-9575 {@code ChkForFloatdown}：间隔计时器未到期就无条件下沉；
     * 到期后只有「敌人 +16px 仍严格在玩家之上」才继续沉，否则重头上浮。
     */
    private void chkForFloatdown(World w) {
        // asm:9558-9561：计时器没到 → 直接进 Floatdown（原版 beq 未命中就落到下一段）。
        if (sinkTimer == 0
                && !((y8 >> 8) + SINK_PLAYER_MARGIN_PX < Fixed.px(w.player.y))) {
            moveCounter = 0;                      // asm:9573-9575：贴近玩家 → 清零，重新开始上浮
            return;
        }
        floatDown(w);                             // asm:9568-9572 bcc Floatdown
    }

    /** asm:9561-9565 {@code Floatdown}：隔帧下移 1px。 */
    private void floatDown(World w) {
        if ((w.frame() & SINK_FRAME_MASK) != 0) {
            return;
        }
        y8 = ((y8 >> 8) + 1) << 8;
    }

    /** 踩死 / 火球打死：原版乌贼一踩即毙。 */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
    }

    /** 被踩：与 {@link #kill} 同效（本作踩死即消失，不留壳），但音效是踩踏音而非击碎音。 */
    @Override
    public void stomp(World w) {
        if (!alive) {
            return;
        }
        // asm:11444-11445：踩踏统一 Sfx_EnemyStomp。原先这里直接调 kill()，会发成
        // 火球那种 Sfx_EnemySmack("kick")——踩乌贼的听感与原版不符。
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
    }
}
