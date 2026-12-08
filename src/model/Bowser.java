package model;

/**
 * 库巴（Bowser），城堡关终点 BOSS。敌人对象号 {@code $2d}。
 *
 * <h2>一帧的行为</h2>
 * <p>逐段照 smbdis.asm:10153 {@code BowserControl}（{@code RunBowser} 的正常态分支）：
 * <pre>
 *   EnemyFrenzyBuffer = 0
 *   ChkMouth     嘴张着（BowserBodyControls d7）→ 跳过下面整段，直接到 HammerChk
 *   FeetTmr      脚下动画计时器（本作不建模，见「已知偏离」）
 *   ResetMDr     每 16 帧把 Enemy_MovingDir 置 2
 *   B_FaceP      计时器未到期且库巴在玩家左侧 → 朝右、速度 2、两个计时器都回 $20
 *   GetPRCmp     每 4 帧才真正横移一次（这一段是 asm:10191-10215）
 *   HammerChk    计时器为 0 的窗口：先 MoveEnemySlowVert，再丢锤子，最后重设计时器
 *   MakeBJump    计时器为 1：{@code dec Enemy_Y_Position}、Y_Speed = $fe
 *   ChkFireB     吐火（世界 8 或世界 1-5，见 {@link #firesInWorld}）
 * </pre>
 *
 * <p><b>帧计时器先减后判</b>：{@code EnemyFrameTimer}（{@code $078a}）与
 * {@code BowserFireBreathTimer}（{@code $0790}）都落在 {@code Timers $0780}+$00..$14
 * 的「逐帧计时器区」，NMI 里 {@code DecTimers}（asm:790-800）在
 * {@code OperModeExecutionTree}（asm:835）之<b>前</b>跑。所以本类在 {@link #step} 开头
 * 先各减 1，再按减完的值分支——顺序反过来会让起跳/吐息整体晚一帧。
 *
 * <h2>竖向：{@code $80} 附近的慢浮</h2>
 * <p>计时器（初值 {@code $20}，重设值取 {@code PRandomRange} 的 17/65/49/33）走完 →
 * 「归零窗口」开在计时器变 1 的那一帧。窗口内才施重力 {@code $0f}、最大 2 px/帧
 * （{@link Tuning#BOWSER_GRAVITY}），并且只要 Y 仍 ≥ {@code $80} 就当场重设计时器
 * （asm:10227-10233）。于是库巴在 {@code y = $80} 上下小幅浮动，不是本作编的数值：
 * 8-4 敌人流里库巴的出生 Y 正是 {@code $80}。
 *
 * <h2>横向：1/4 帧一步</h2>
 * <p>只有 {@code FrameCounter & %00000011 == 0} 的帧才把 {@code BowserMovementSpeed}
 * （有符号，单位像素）加到 X 上；其余三帧不动。出「原点 ± MaxRangeFromOrigin」范围
 * 就把速度改成指向原点（范围值每次回到原点时从 {@code PRandomRange} 重取，17/65/17/49）。
 * {@code Enemy_MovingDir == 1}（朝右）时跳过这段夹紧，于是一路向右追。
 *
 * <h2>已知偏离（必须如实登记）</h2>
 * <ul>
 *   <li><b>只建一个对象</b>：原版 {@code InitBowser}(asm:8505) 立刻用
 *       {@code DuplicateEnemyObj} 把自己复制成前/后两半（前后各 16 px 精灵）；
 *       本作的精灵是单张 32 px 宽，因此不复制。判定盒 32×24 直接按整体取。</li>
 *   <li><b>不建模 {@code BowserFeetCounter}</b>：它只驱动脚下动画帧
 *       （{@code BowserBodyControls} d0），本作库巴精灵不区分脚部帧。</li>
 *   <li><b>不建模 {@code Enemy_State} 的 d3/d5</b>：原版锤子出手时清投掷者的 d3、
 *       被打倒时置 d5 并继续往下掉到 {@code $e0} 才清场；本作直接 {@code alive=false}
 *       + 入队结算事件，清场交给城堡关的 {@code stepBridgeCollapse}。</li>
 *   <li><b>不建模 misc 槽上限</b>：原版锤子进 {@code $2a-$32} 共 9 个 misc 槽，
 *       槽满或对应敌人槽被占就不出锤（asm:6881-6886）；本作锤子进自由列表
 *       {@code World.hammers}，只受「一次 1 把 × 间隔」约束。</li>
 *   <li><b>伪随机只取槽 0</b>：原版用 {@code PseudoRandomBitReg,x}（x = 敌人槽号），
 *       本作敌人不持有槽号，统一读 {@code World.pseudoRandomByte(0)}。</li>
 *   <li><b>落地吸附</b>：原版 {@code RunBowser} 不做块碰撞；本作保留「落进实心地形
 *       就吸附到面上」只是防止合成关卡里库巴陷进地面。</li>
 * </ul>
 *
 * <h2>清场策略</h2>
 * <p>原版打倒库巴会连带清空桥上敌人。本作<b>不</b>在 {@link #kill(World)} 里清列表——
 * 该方法是火球碰撞中 {@code for (Enemy e : enemies)} 内部调用的，直接 {@code clear()}
 * 会抛 {@code ConcurrentModificationException}。城堡关的终点是斧头，碰到斧头后既有的
 * {@code stepBridgeCollapse} 会统一 {@code enemies.clear()}，因此行为等价且无并发问题。
 */
public final class Bowser implements Enemy {

    /** 对象号 {@code $2d}。 */
    public static final int ID = 0x2d;

    /** 判定盒宽（像素）：库巴体宽两列。 */
    public static final int BOX_W = 32;

    /** 判定盒高（像素）：三行精灵。 */
    public static final int BOX_H = 24;

    /** 血量：5 发火球。出处 asm:8523-8524 {@code lda #$05 / sta BowserHitPoints}。 */
    public static final int INIT_HIT_POINTS = 5;

    /** 起跳初速（8.8 定点）：-2 像素/帧。出处 asm:10239-10240 {@code lda #$fe / sta Enemy_Y_Speed}。 */
    static final int JUMP_VY = -2 << 8;

    /** 初始竖向计时器。出处 asm:8519-8520 {@code lda #$20 / sta EnemyFrameTimer,x}。 */
    static final int INIT_FRAME_TIMER = 0x20;

    /** 初始吐息计时器。出处 asm:8516-8518 {@code lda #$df / sta BowserFireBreathTimer}。 */
    static final int INIT_FIRE_TIMER = 0xdf;

    /** 初始横移速度（像素/步）。出处 asm:8521-8522 {@code lda #$05 / lsr / sta BowserMovementSpeed}。 */
    static final int INIT_SPEED_PX = 0x02;

    /** 追玩家时改用的横移速度。出处 asm:10181-10182 {@code lda #$02 / sta BowserMovementSpeed}。 */
    static final int CHASE_SPEED_PX = 0x02;

    /** 每 16 帧把 {@code Enemy_MovingDir} 复位一次。出处 asm:10169-10172 {@code and #%00001111}。 */
    static final int DIR_RESET_MASK = 0x0f;

    /** 横向移动只在每 4 帧的一次上生效。出处 asm:10187-10189 {@code and #%00000011}。 */
    static final int MOVE_FRAME_MASK = 0x03;

    /** 库巴在屏幕内 X 到这个值就不再往右走。出处 asm:10184-10185 {@code cmp #$c8 / bcs}。 */
    static final int CHASE_LIMIT_SCREEN_X = 0xc8;

    /** 从第几世界开始丢锤子（1 起算）。出处 asm:10220-10221 {@code cmp #World6 / bcc}，{@code World6 = 5}（0 起算）。 */
    static final int WORLD_HAMMER_FROM = 6;

    /** 每帧计时器减到 1 的那一帧起跳、减到 0 的那一帧是窗口。 */
    static final int TIMER_JUMP = 1;

    /**
     * 同屏锤子上限。出处 asm:6869-6873 {@code HammerEnemyOfsData} 九项（杂项槽 0-8）：
     * 槽位占满后 {@code SpawnHammerObj} 返回进位清，投不出新锤（asm:6886-6891）。
     */
    static final int MAX_LIVE_HAMMERS = 9;

    private int x;
    private int y8;
    private int vy8;
    /** {@code Enemy_MovingDir}：{@code 1} = 右，{@code 2} = 左。 */
    private int movingDir = MOVING_LEFT;
    /** {@code BowserMovementSpeed}：有符号，单位像素，每 4 帧生效一次。 */
    private int speedPx = INIT_SPEED_PX;
    /** {@code EnemyFrameTimer}：竖向计时器。 */
    private int frameTimer = INIT_FRAME_TIMER;
    /** {@code BowserFireBreathTimer}：吐息计时器。 */
    private int fireTimer = INIT_FIRE_TIMER;
    /** {@code BowserFlameTimerCtrl}：吐息间隔取表下标。 */
    private int flameCtrl;
    /** {@code BowserBodyControls} 的 d7：嘴张着时不横移、不转向。 */
    private boolean mouthOpen;
    /** {@code MaxRangeFromOrigin}：允许偏离原点的像素数。 */
    private int maxRange;
    private int hitPoints = INIT_HIT_POINTS;
    /** 出生横坐标（原点），定点。 */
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

    /**
     * 瞬时横移速度（定点/帧）：{@link #speedPx} 换算成定点。
     *
     * <p>注意它只在 1/4 的帧上真的加上去（见类注释「横向：1/4 帧一步」），
     * 所以<b>不能</b>拿它当平均速度用。
     */
    @Override public int vx() { return speedPx * Fixed.PIXEL; }

    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return frameTimer; }

    /** 仅用于测试：把竖向计时器摆到指定值，免得为了命中某个窗口跑上百帧。 */
    void forceFrameTimer(int value) { frameTimer = value; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.BOWSER; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 照 {@code Enemy_MovingDir} 原值（{@code 1}/右、{@code 2}/左），不由速度符号反推。 */
    @Override public int movingDir() { return movingDir; }

    /** 踩不死。 */
    @Override public boolean stompable() { return false; }

    /** 剩余血量（自测用）。 */
    public int hitPoints() { return hitPoints; }

    /** 吐息计时器（自测用）：归零那一帧翻嘴部开关。 */
    int fireTimer() { return fireTimer; }

    /** 嘴是否张着（自测用）。 */
    boolean mouthOpen() { return mouthOpen; }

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
        // DecTimers（asm:790-800）：帧计时器先减，本帧后面的判断都看减完的值。
        if (frameTimer > 0) {
            frameTimer--;
        }
        if (fireTimer > 0) {
            fireTimer--;
        }

        // ChkMouth（asm:10163-10167）：嘴张着就跳过整段横移/转向。
        if (!mouthOpen) {
            stepFacingAndMove(w);
        }
        stepVerticalAndHammer(w);
        stepFire(w);
    }

    /**
     * 横移与转向，照 asm:10168-10215（{@code FeetTmr} 之后到 {@code HammerChk} 之前）。
     */
    private void stepFacingAndMove(World w) {
        // ResetMDr（asm:10168-10172）：每 16 帧把移动方向复位成「左」。
        if ((w.frame() & DIR_RESET_MASK) == 0) {
            movingDir = MOVING_LEFT;
        }

        // B_FaceP（asm:10173-10186）：计时器未到期、且库巴在玩家左侧 → 转身追。
        if (frameTimer != 0) {
            if (Fixed.px(x) - Fixed.px(w.player.x) < 0) {
                movingDir = MOVING_RIGHT;
                speedPx = CHASE_SPEED_PX;
                frameTimer = INIT_FRAME_TIMER;
                fireTimer = Tuning.BOWSER_MOUTH_FRAMES;             // asm:10183 两个计时器都置 $20
                // asm:10184-10185：屏幕内 X ≥ $c8 就这一帧不横移。
                // Player.x/Enemy 世界坐标 vs 屏幕坐标差一个相机左界，必须减掉。
                if (Fixed.px(x) - w.camera.leftBound() >= CHASE_LIMIT_SCREEN_X) {
                    return;
                }
            }
        }

        // GetPRCmp（asm:10187-10189）：只有每 4 帧中的 1 帧真的横移。
        if ((w.frame() & MOVE_FRAME_MASK) != 0) {
            return;
        }

        // asm:10191-10197：回到原点时重取 MaxRangeFromOrigin。
        if (Fixed.px(x) == Fixed.px(origX)) {
            maxRange = Tuning.BOWSER_FRAME_TIMERS[w.pseudoRandomByte(0) & 0x03];
        }

        // GetDToO（asm:10199-10201）：X += BowserMovementSpeed。
        x += speedPx * Fixed.PIXEL;

        // asm:10202-10215：朝右时整段跳过；否则超出 MaxRangeFromOrigin 就把速度改成指向原点。
        if (movingDir == MOVING_RIGHT) {
            return;
        }
        int diff = Fixed.px(x) - Fixed.px(origX);
        int backSpeed = -1;
        int absDiff = diff;
        if (diff < 0) {
            absDiff = -diff;
            backSpeed = 1;
        }
        if (absDiff >= maxRange) {
            speedPx = backSpeed;
        }
    }

    /**
     * 竖向 + 丢锤子，照 asm:10216-10243（{@code HammerChk} / {@code MakeBJump} / {@code SetHmrTmr}）。
     *
     * <p><b>顺序是这一段的关键</b>：原版先判 {@code EnemyFrameTimer}——为 0 才走
     * {@code MoveEnemySlowVert}，然后才看世界号/帧号丢锤子，最后才重设计时器。
     * 若把重设放到锤子之前（本类早先的写法），计时器在锤子判断之前就已经非 0，
     * 库巴一辈子丢不出锤子。
     */
    private void stepVerticalAndHammer(World w) {
        if (frameTimer == 0) {
            // MoveEnemySlowVert（asm:10217-10218 → asm:7636-7639）：重力 $0f、最大 2 px/帧。
            vy8 += Tuning.BOWSER_GRAVITY;
            int maxVy = Tuning.BOWSER_MAX_FALL_SPEED << 8;
            if (vy8 > maxVy) {
                vy8 = maxVy;
            }
            y8 += vy8;

            // 本作保留的落地吸附（原版 RunBowser 不做块碰撞，见类注释「已知偏离」）。
            int footPy = Fixed.px(y()) + BOX_H;
            if (vy8 > 0 && solidAt(w.tileMap, Fixed.px(x) + BOX_W / 2, footPy)) {
                int surfacePy = (((footPy - Tuning.STATUS_BAR_HEIGHT) >> 4) << 4)
                        + Tuning.STATUS_BAR_HEIGHT;
                y8 = (surfacePy - BOX_H) << 8;
                vy8 = 0;
            }

            // asm:10219-10225：世界 ≥ 6、且每 4 帧一次才丢锤子。
            if (w.level.world() >= WORLD_HAMMER_FROM && (w.frame() & MOVE_FRAME_MASK) == 0) {
                trySpawnHammer(w);
            }

            // SetHmrTmr（asm:10227-10233）：还没落到 $80 以下就保持计时器 0。
            if (Fixed.px(y()) >= Tuning.BOWSER_TIMER_RESET_Y) {
                frameTimer = Tuning.BOWSER_FRAME_TIMERS[w.pseudoRandomByte(0) & 0x03];
            }
        } else if (frameTimer == TIMER_JUMP) {
            // MakeBJump（asm:10235-10243）：dec Y、InitVStf（清速度/惯性）、Y_Speed = $fe。
            y8 -= 1 << 8;
            vy8 = JUMP_VY;
        }
    }

    /**
     * 丢一把锤子，照 asm:6874-6907 {@code SpawnHammerObj} 的两道槽位门。
     *
     * <p>原版投掷前置 {@code Enemy_State} d3，锤子进入状态 2（{@code SetHSpd}，
     * asm:6933-6938）才清掉，效果是「手上还举着一把时不许再投」；同时杂项槽
     * （{@code Misc_State}，带 {@code HammerEnemyOfsData} 九项 = 槽 0-8）占满就投不出。
     * 本作没有槽位表，用 {@link Hammer#holding()} + 全局存活数近似这两道门。
     */
    private void trySpawnHammer(World w) {
        for (Hammer h : w.hammers) {
            if (h.owner() == this && h.holding()) {
                return;      // d3 还置着：手上那把没飞出去
            }
        }
        if (w.hammers.size() >= MAX_LIVE_HAMMERS) {
            return;          // 杂项槽位占满（asm:6886-6891）
        }
        w.spawnHammer(Fixed.px(x) + Tuning.HAMMER_DX,
                Fixed.px(y()) + Tuning.HAMMER_DY,
                movingDir == MOVING_RIGHT ? 1 : -1, this);
    }

    /**
     * 吐火，照 asm:10244-10262 {@code ChkFireB}。
     *
     * <p>两道门：
     * <ol>
     *   <li><b>世界号</b>（asm:10245-10247）：{@code cmp #World8 / beq SpawnFBr} 后
     *       {@code cmp #World6 / bcs} 跳过——{@code World6/World8} 是 <b>0 起算</b>的
     *       5/7，所以吐火的世界是「8」以及「1-5」，<b>6、7 反而不吐</b>。这是原版代码
     *       的字面行为（库巴只在 8-4 出现，实际效果就是世界 8 吐火），照搬不臆改。</li>
     *   <li><b>吐息计时器</b>（asm:10246-10247）：非 0 就跳过。</li>
     * </ol>
     * 计时器归零时：置 {@code $20} → 翻转嘴部 d7（asm:10250-10253）→ 嘴变<b>张开</b>
     * 就 {@code bmi ChkFireB} 直接跳过（asm:10254）；嘴变<b>闭合</b>才用
     * {@code SetFlameTimer}（asm:10316-10323，查 {@code FlameTimerData}）取下次间隔并吐火。
     * 于是「张嘴 32 帧 → 闭嘴并吐火 → 隔 191/64 帧 → 再张嘴」，一轮两次翻转只吐一团，
     * 不是本作早先那种「每 32 帧一团」。
     */
    private void stepFire(World w) {
        if (!firesInWorld(w.level.world())) {
            return;
        }
        if (fireTimer != 0) {
            return;
        }
        fireTimer = Tuning.BOWSER_MOUTH_FRAMES;
        mouthOpen = !mouthOpen;
        if (mouthOpen) {
            return;
        }
        int idx = flameCtrl & 0x07;
        flameCtrl = (flameCtrl + 1) & 0x07;
        fireTimer = Tuning.BOWSER_FLAME_TIMERS[idx];
        // 出生点照 asm:8589-8600 SpawnFromMouth：库巴 X-14 / Y+8；方向照
        // asm:10336-10342 ProcBowserFlame——原版火焰每帧无条件 `sbc #$01`，只往左飞。
        w.spawnBowserFlame(Fixed.px(x) + Tuning.BOWSER_FLAME_DX,
                Fixed.px(y()) + Tuning.BOWSER_FLAME_DY, -1);
    }

    /**
     * 这个世界里库巴吐不吐火，照 asm:10245-10247。
     *
     * <p>原版 {@code WorldNumber} 从 0 起算（{@code World1 = 0 … World8 = 7}）：
     * {@code cmp #World8 / beq} 命中世界 8；随后 {@code cmp #World6 / bcs} 把
     * 「≥ 世界 6」的挡掉，于是世界 6、7 不吐，世界 1-5 与世界 8 吐。
     * 库巴只在 8-4 出现，实际效果就是世界 8 吐火；这里照抄字面条件，
     * 好在自测里把 6/7 与 8 的差别锁住。
     */
    static boolean firesInWorld(int worldOneBased) {
        return worldOneBased == 8 || worldOneBased < 6;
    }

    /** 世界坐标是否落在实心瓦片上（越界按实心处理）。 */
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
