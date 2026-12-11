package model;

/**
 * 玩家（04-detailed-design.md §2）。
 *
 * <p><b>P0 阶段只建结构与状态机骨架</b>：字段、形态/物理/生命三维状态、
 * 转换规则表都已就位；但每一处涉及数值的运算都先经 {@link Tuning#requireApproved()}，
 * 未核准时直接抛异常，绝不用占位值跑出假轨迹。
 */
public final class Player {

    /** 形态（由道具决定）。 */
    public enum Form { SMALL, BIG, FIRE }

    /** 物理状态。与 {@link Form} 正交（02-architecture.md §4.3）。 */
    public enum Phys { GROUND, JUMP, FALL, SKID, CROUCH, CLIMB, SWIM, DEAD }

    /** 生命/表现层状态。 */
    public enum Life { ALIVE, DYING, TRANSFORMING }

    // ---- 位置与速度：全部定点（1/16 像素） ----

    /** 世界坐标 x（定点，1/16 像素）。原版 X_Position×16；只在整像素上加，故恒为 16 的倍数。 */
    public int x;
    /** 世界坐标 y（定点）。 */
    public int y;
    /**
     * 水平速度 = 原版 {@code Player_X_Speed}，即 4.4 定点的高字节。
     * 单位 1/16 像素/帧：+40 表示 2.5 像素/帧。
     */
    public int vx;
    /**
     * 摩擦累加器 = 原版 {@code Player_X_MoveForce}（$0705，无符号 8 位）。
     * 只参与 ImposeFriction 的 16 位「速度:亚分数」加减，不参与位移。
     * 反汇编把它批注成 "dummy variable"，但那只是没认出来。
     */
    public int xMoveForce;
    /**
     * 位置亚像素累加器 = 原版 {@code SprObject_X_MoveForce}（$0400，对象槽 0 即玩家）。
     * MovePlayerHorizontally 每帧往里加 {@code (vx & 0x0F) << 4}，溢出进位即整像素位移。
     *
     * <p><b>必须与 {@link #xMoveForce} 分开</b>：两条 equate 地址不同（asm:353 vs asm:387）。
     * 若误合并成一个字节，满速行走会变成约 2.09 像素/帧而非 1.5，跑步同理跑偏。
     */
    public int xSubPixel;
    /** |vx| 的无符号字节值 = 原版 {@code Player_XSpeedAbsolute}，只由 ImposeFriction 写入。 */
    public int xSpeedAbs;

    // ---- 垂直速度：原版三字节 8.8 结构（smbdis.asm:7693-7730 ImposeGravity） ----
    //
    // 与水平的 4.4 不同精度，别混用。物理意义：速度 = vy + vyFraction/256 像素/帧，
    // yDummy 是把 vyFraction 积分成整像素进位的累加器（等价于位置的小数部分）。

    /** 垂直速度整数部分 = 原版 {@code SprObject_Y_Speed}，有符号 8 位，单位整像素/帧。 */
    public int vy;
    /** 垂直速度小数部分 = 原版 {@code SprObject_Y_MoveForce}，无符号 8 位，单位 1/256 像素/帧。 */
    public int vyFraction;
    /** 位置亚像素进位累加器 = 原版 {@code SprObject_YMF_Dummy}，无符号 8 位。 */
    public int yDummy;

    /** 本帧生效的垂直力 = 原版 {@code VerticalForce}（上升用）。 */
    public int verticalForce;
    /** 下落垂直力 = 原版 {@code VerticalForceDown}，起跳时按档位写入；未起跳时用入口初值。 */
    public int verticalForceDown = Tuning.INIT_VERTICAL_FORCE_DOWN;

    /** 原版 {@code JumpSwimTimer}（$0782，属帧计时器组，每帧自减）。 */
    public int jumpSwimTimer;
    /** 原版 {@code DiffToHaltJump}，起跳时置 1，上升不足该像素数即转入下落。 */
    public int diffToHaltJump;
    /** 起跳点 y（定点，1/16 像素）= 原版 {@code JumpOrigin_Y_Position}。 */
    public int jumpOriginY;

    /** 原版 {@code SwimmingFlag}：水关中游泳。 */
    public boolean swimming;
    /** 原版 {@code Whirlpool_Flag}：漩涡，仅影响起跳档位取 6。 */
    public boolean whirlpool;

    /**
     * 原版 {@code Player_State}：0=地面，1=跳跃/游泳，2=下落，3=攀爬。
     *
     * <p>它与 {@link #phys} 不是一回事：`phys` 是设计层的表现状态枚举，
     * 本字段是反汇编里那个字节，物理分支严格按它走。
     */
    public int playerState = STATE_GROUND;

    public static final int STATE_GROUND = 0;
    public static final int STATE_JUMP = 1;
    public static final int STATE_FALL = 2;
    public static final int STATE_CLIMB = 3;

    /**
     * 玩家 y 的高位上限，照 asm:6447 {@code cmp #$02}。
     *
     * <p>原版 y 由 8 位低位与高位 {@code Player_Y_HighPos} 拼成，高位到 2 即
     * y ≥ 512 像素，此时已掉出屏幕下沿。
     */
    public static final int Y_HIGH_POS_LIMIT = 2 * 256;

    /** 朝向：+1 右 / -1 左（渲染用；原版 PlayerFacingDir 是 1/2/3，见 {@link #facingDir}）。 */
    public int facing = 1;

    /** 原版 {@code PlayerFacingDir}：1=右，2=左，3=左右同按（原版直接存按键位）。 */
    public int facingDir = 1;
    /**
     * 原版 {@code Player_MovingDir}：1=向右，2=向左。由上一帧速度符号决定。
     *
     * <p>初值必须是 <b>0</b>（既非左也非右）——原版这个单元格在 BSS 里，整份 asm 只在
     * asm:5605 {@code SetMoveDir} 和 asm:6218 {@code ProcSkid} 写它、<b>从不初始化</b>，
     * 所以开局是 0。RAM 实测 1-1 开局那一帧：{@code $45}(MovingDir)=0、{@code $33}(FacingDir)=1。
     *
     */
    public int movingDir = 0;

    /** 原版 {@code RunningTimer}，按 B 时置 {@link Tuning#RUN_TIMER}，每帧自减。 */
    public int runningTimer;
    /** 原版 {@code RunningSpeed}，为 0 或 abs 速度值，供加速档判定。 */
    public int runningSpeed;

    /** 本帧算出的动画计时设置（原版 {@code PlayerAnimTimerSet}），由加速度下标决定。 */
    public int animTimerSet;

    /**
     * 原版 {@code PlayerAnimTimer}（$0781）：归零时装帧并重载 {@link #animTimerSet}
     * （asm:14667-14670）。asm 由 Timers 区统一自减（asm:786-798），这里等价实现。
     */
    public int animTimer;

    /**
     * 原版 {@code PlayerAnimCtrl}：当前动画帧序号，在 0..extent 间循环
     * （asm:14671-14677，extent 取 {@code FourFrameExtent}=3 / 攀爬 {@code ThreeFrameExtent}=2）。
     */
    public int animCtrl;

    /** 原版 {@code FireballThrowingTimer}：非零表示正在播投火球帧（asm:6300-6303）。 */
    public int fireballThrowTimer;

    /**
     * 原版 {@code PlayerGfxOffset}（asm:14488 写入）：本帧 {@code PlayerGraphicsTable}
     * 的字节偏移。由 {@link #resolveGraphics} 每帧算出，渲染层只读不猜。
     */
    public int gfxOffset;

    /** 本帧 {@code Left_Right_Buttons} 快照，供选帧用（asm:14607-14609 要读它）。 */
    private int lastLRButtons;

    /** 本帧 A 键快照（asm:14648-14650 游泳动画判定要读）。 */
    private boolean aHeld;

    /** 原版 {@code ClimbSideTimer}（$0789，帧计时器组内）：攀爬时左右换向的冷却帧数。 */
    public int climbSideTimer;

    /**
     * 原版 {@code Player_X_Scroll}：本帧水平位移量，供 ScrollHandler 用作滚动量。
     */
    public int xScroll;

    /**
     * 原版 {@code Player_CollisionBits}：位=1 表示该侧未被挡住。
     * 初值 {@link Tuning#COLLISION_BITS_FREE}，由碰撞解算清位。
     */
    public int collisionBits = Tuning.COLLISION_BITS_FREE;

    /** 当前游戏引擎子程序号（原版 GameEngineSubroutine），仅用于入场时的速度上限特例。 */
    public int gameEngineSubroutine;

    public Form form = Form.SMALL;
    public Phys phys = Phys.FALL;
    public Life life = Life.ALIVE;

    /** 通用计时器（变身冻结等，语义随 life 变化）。 */
    public int timer;

    /**
     * 本帧是否刚落地（asm:12006 {@code LandPlyr}）。
     *
     * <p>World 用它清零连踩计数（asm:12021），所以必须在 {@link #step} 开头复位，
     * 否则标记会一直挂着，连踩链永远接不起来。
     */
    public boolean landedThisFrame;

    /**
     * 本帧是否刚起跳（asm:6135 {@code PJumpSnd} 的触发点）。
     *
     * <p>与 {@link #landedThisFrame} 同构：{@link #step} 开头复位，成功起跳时置位。
     * Player 不持音频依赖（音效统一由 World 发事件），故这里只留标记。
     */
    public boolean jumpedThisFrame;

    /**
     * 受伤后的无敌计时，照 asm:100 的 {@code InjuryTimer = $079e}。
     *
     * <p>它不是帧计数：原版 {@code DecTimers}(asm:790-800) 只有当下标超过 {@code $14}
     * 的「区间计时器」到点时才递减，周期 21 帧，因此每减 1 约 21 帧。
     * 受伤时置 {@link World#INJURY_TIMER_INIT}（8），归零前玩家不再受伤（asm:11391）。
     *
     * <p>渲染层据此让玩家隔帧闪烁（asm:14437）。
     */
    public int injuryTimer;

    /** 是否着地。等价原版 {@code Player_State == 0}，故不设独立字段，避免两个真相。 */
    public boolean onGround() {
        return playerState == STATE_GROUND;
    }

    /** 蹲下标志（原版 CrouchingFlag）。仅大 Mario 有效。 */
    public boolean crouching;

    // ---- 本帧的物理中间量（原版 MaximumLeftSpeed/MaximumRightSpeed/FrictionAdder） ----

    /** 本帧左行速度下限（有符号）。 */
    int maxLeftSpeed;
    /** 本帧右行速度上限（有符号）。 */
    int maxRightSpeed;
    /** 本帧加速度加数（16 位，已含滑行翻倍）。 */
    int frictionAdder;

    // ---- 碰撞（原版 SideCollisionTimer） ----

    /** 原版 {@code SideCollisionTimer}：侧面碰撞后短暂锁定。 */
    public int sideCollisionTimer;

    /**
     * 本帧侧面撞到的横管下口所在列 / 行（-1 = 未撞），照 asm:12088-12092 {@code PipeDwnS}。
     *
     * <p>原版这里是<b>就地</b>写 {@code ChangeAreaTimer} 与 {@code GameEngineSubroutine}；
     * 计时器要读相机页、换区要重建世界，两件事都只有 {@link World} 做得了，
     * 所以这里只记坐标，由 {@code World.checkSidePipeEntry} 消费后清零。
     */
    public int sidePipeTx = -1;
    /** 见 {@link #sidePipeTx}。 */
    public int sidePipeTy = -1;

    /**
     * 本帧左右脚所在 metatile，照 asm:11982-11992 的 {@code $00}/{@code $01}。
     *
     * <p>{@code HandlePipeEntry}（asm:12275-12278）判的就是这两个值等不等于
     * {@code $11}/{@code $10}——只有可进入竖管的管口才会同时出现这一对。
     */
    public int footLeftTile;
    /** 见 {@link #footLeftTile}。 */
    public int footRightTile;

    /**
     * 原版 {@code Player_CollisionBits} 的方向位。
     *
     * <p><b>口径</b>：位为 <b>1 = 该方向畅通</b>，0 = 被挡住（同 asm:11924 初始化的 $ff）。
     * 原版只有 {@code ImpedePlayerMove}（asm:12350）会清位，而且只清 bit0/bit1（左右）；
     * 上下两位从不被清，所以 {@code & Up_Down_Buttons} 那几处掩码恒等于按键本身。
     *
     * <p>注意位号与「上/下」重名但不通用：bit0/bit1 同时是手柄左/右键的位，
     * 这也是 asm:6229 能直接 {@code and Left_Right_Buttons} 的原因。
     */
    /** 右侧被挡（原版位 0）。 */
    public static final int COLLIDE_RIGHT = 0x01;
    /** 左侧被挡（原版位 1）。 */
    public static final int COLLIDE_LEFT = 0x02;

    /** 原版 {@code Player_MovingDir} 取值：1 = 向右。 */
    public static final int MOVING_RIGHT = 1;
    /** 原版 {@code Player_MovingDir} 取值：2 = 向左。 */
    public static final int MOVING_LEFT = 2;

    /**
     * {@code ImpedePlayerMove} 的入参「撞在哪一侧」，取值直接照抄原版临时变量
     * {@code $00} 的两档（asm:12321 {@code ldx $00 / dex / bne RImpd}）：
     * <b>$02 = 撞左、$01 = 撞右</b>。
     *
     * <p>它不是运动方向：侧面探点里第一个探点（{@code adder+3}，玩家左缘 x+2）命中记为
     * 「撞左」，第二个探点（{@code adder+5}，右缘 x+13）记为「撞右」；脚部那条路则直接把
     * {@code Player_MovingDir}（同样 1=右/2=左）塞进 {@code $00}（asm:12013-12014）。
     * 搞混会把人朝右跑时蹭到身后方块误判成正面撞墙。
     */
    public static final int SIDE_LEFT = 0x02;
    /** 见 {@link #SIDE_LEFT}（原版 {@code $00} 的 1 档）。 */
    public static final int SIDE_RIGHT = 0x01;

    /**
     * 单帧推进。顺序见 04-detailed-design.md §2.4：
     * 先水平后垂直，各自独立解算。逻辑层不接受 dt（固定 1/60）。
     *
     * <p>P0 阶段：先过数值核准关，再进物理。未核准即抛。
     */
    public void step(Input in, Input prev, World w) {
        Tuning.requireApproved();

        landedThisFrame = false;
        jumpedThisFrame = false;

        // --- 以下为 P1 起逐步填充的实现骨架，全部依赖 Tuning 中待核准的常量 ---

        // asm:5560-5591 SaveJoypadData → Left_Right_Buttons：选帧也要读（asm:14608）。
        // 含 asm:5583-5590 的「地面 + 下 + 左右同按 → 方向位作废」（蹲下锁左右）。
        //
        // **必须排在起跳之前**：原版这段在 asm:5591 {@code jsr PlayerMovementSubs} 之前跑，
        // 那时 Player_State 还是起跳前的 $00，作废条件成立；起跳要等
        // PlayerMovementSubs → PlayerPhysicsSub → InitJS（asm:6094-6095）才把 state 置 1。
        // 顺序颠倒则起跳当帧 state 已是 1，「地面上」不成立 → 方向位不许作废 → 蹲着起跳的
        // 那一帧多施加一次水平加速。实测（pipe 脚本，常按下+右+跑，A 脉冲起跳，
        // 基准来自 tools/oracle_frames.py 真跑 ROM）：颠倒时原版帧 2 的
        // Player_X_MoveForce 停在 0、本作被推成 152，位置从帧 81 起逐帧多 1px。
        // 注意修正后它并不等于 pipe 差分全对——本作缺开局那一帧 PlayerEntrance，
        // 起跳后首帧不判 SKID，位置改从帧 9 起少 1px，成因见 docs/06 §4。
        lastLRButtons = leftRightButtons(joypadBits(in));
        aHeld = (joypadBits(in) & Tuning.PAD_A) != 0;

        // 0) asm:6042 PlayerPhysicsSub：帧计时器自减 + 跳跃启动。
        //    必须排在水平之前——起跳会把 Player_State 改成 1，而 X_Physics 要用它选档。
        playerPhysicsSub(in, prev);

        // 1) 水平：加速/摩擦/转向（SKID），夹到 MAX_RIGHT_SPEED / MAX_LEFT_SPEED。
        //    传上面按「起跳前」状态算好的 lr：X_Physics 读的就是那份 Left_Right_Buttons。
        if (playerState != STATE_CLIMB) {
            updateHorizontal(in, lastLRButtons);
        }

        // 2) 垂直：攀爬走上/下键选档的 ClimbingSub，其余走重力。
        //    三条路径互斥——原版 asm:5887-5898 ProcMove 用 Player_State 做跳表。
        //    状态 $00 走 asm:5904 {@code OnGroundStateSub}，**完全不碰垂直方向**
        //    （不选力、不积分、不改位置）；只有 $01 JumpSwimSub 与 $02 FallingSub
        //    才 jmp MovePlayerVertically。
        //    少了这条「地面不走重力」的门，走出平台边缘的那一帧就会先掉一格：
        //    原版要等同一帧末尾的 BG 碰撞（asm:11911 SetFallS）把状态改成下落，
        //    下一帧才开始积分（ROM 实测：离开 y=144 的砖后首帧 vyF 仍是 $00 而不是 $60）。
        if (playerState == STATE_CLIMB) {
            climbSub(in);
        } else if (playerState != STATE_GROUND) {
            updateVertical(in, prev);
        }

        // 3) 碰撞：先水平后垂直（顺序不可改，否则墙跳 bug 复现不出来）
        //    asm:5606 PlayerSubs: jsr ScrollHandler —— 原版滚动段夹在「移动」（asm:5592
        //    PlayerMovementSubs）与「背景碰撞」（asm:5610 PlayerBGCollision）之间，
        //    故本帧撞墙置的 SideCollisionTimer（asm:12319 ImpedePlayerMove）不影响本帧滚动。
        //    放到碰撞之后会让相机在撞墙当帧少滚 1px（ROM 实测：1-1 跳跃脚本帧 199 差 1）。
        if (w != null) {
            w.stepScrollPhase();
        }
        resolveCollisions(w.tileMap);

        // 4) 状态转移
        updateState();

        // 5) 选帧（asm:14436 PlayerGfxHandler → ProcessPlayerAction）。
        //    放在状态转移之后：ProcessPlayerAction 读的是本帧的 Player_State。
        resolveGraphics(w.frame());
    }

    /**
     * 变身闪存的选帧驱动，供 {@link World} 在玩家状态为 {@link Life#TRANSFORMING}
     * 时单独调用（那期间 {@link #step} 整段不跑，否则物理会打断闪现）。
     *
     * @param frameCounter 世界帧计数，用来做 asm:14697 的 {@code and #$03} 门控
     */
    public void stepTransformGraphics(int frameCounter) {
        resolveGraphics(frameCounter);
    }

    /**
     * asm:14586-14688 选帧，并把结果写进 {@link #gfxOffset}。
     *
     * <p>动画推进按 asm:14663-14679 {@code AnimationControl}：{@code PlayerAnimTimer}
     * 归零时装帧、把 {@code PlayerAnimTimerSet} 重载进来、{@code PlayerAnimCtrl} 自增
     * 到上限回零。计时器本身的每帧自减来自 asm:790-800 的 frame-timer 区
     * （{@code PlayerAnimTimer = $0781}，落在 Timers=$0780 起 21 个之内）。
     *
     * <p>变身走 asm:14694-14727 {@code HandleChangeSize}：每 4 帧推进一拍（asm:14697
     * {@code and #$03}），到 10 归零并清 {@code PlayerChangeSizeFlag}。
     */
    private void resolveGraphics(int frameCounter) {
        if (animTimer != 0) {
            animTimer--;                                  // asm:796-798 DecTimers
        }
        updateFireballThrowTimer();
        if (life == Life.TRANSFORMING) {
            // asm:14445-14446 PlayerChangeSizeFlag 置位即走 HandleChangeSize，
            // 此时不做常规选帧（asm:14442-14446 的分支顺序）。
            int ctrl = (frameCounter & 3) == 0 ? (animCtrl + 1) % 10 : animCtrl;
            animCtrl = ctrl;
            gfxOffset = PlayerSprite.changeSizeOffset(form == Form.SMALL, ctrl);
            return;
        }
        if (life == Life.DYING) {
            // asm:14483-14485 PlayerKilled 走 ldY #$0e 单独取表，不经过常规姿势选帧。
            // 缺这条会把死亡画成跳跃帧（死亡动画原地不动），渲染只信任 gfxOffset。
            gfxOffset = PlayerSprite.killedOffset();
            return;
        }
        int lrButtons = lastLRButtons;
        int pose = PlayerSprite.poseIndex(playerState, swimming, crouching, vx,
                lrButtons, xSpeedAbs, movingDir, facingDir, fireballThrowTimer != 0);
        // asm:14645-14650：游泳时 jump/swim 计时器、animCtrl、A 键三者皆空则不推进
        // 动画（静止漂浮时冻结帧号）。
        boolean swimIdle = pose == PlayerSprite.Y_SWIM
                && jumpSwimTimer == 0 && animCtrl == 0 && !aHeld;

        int mode = PlayerSprite.animationMode(pose, playerState, vy != 0, swimIdle);
        if (mode == PlayerSprite.MODE_RESET) {
            animCtrl = 0;                                 // asm:14620-14621
        }
        // AnimationControl asm:14663-14679 的顺序不能反：先 jsr GetCurrentAnimOffset
        // 用「推进前」的 animCtrl 求偏移并压栈，再判 timer 是否归零决定推进，
        // 最后 pla 取回偏移。若先推进再取偏移，整段动画会比原版晚一帧。
        gfxOffset = PlayerSprite.gfxOffset(pose, form == Form.SMALL, animCtrl);
        // MODE_HOLD（下落/静止漂浮）根本不碰计时器，只有 MODE_CYCLE 才推进。
        if (mode != PlayerSprite.MODE_CYCLE || animTimer != 0) {
            return;                                       // asm:14668 bne ExAnimC
        }
        animTimer = animTimerSet;                         // asm:14669-14670
        int next = animCtrl + 1;
        // asm:14674-14677 cmp $00 / bcc：next < extent 才继续，否则回 0
        animCtrl = next < PlayerSprite.frameExtent(pose) ? next : 0;
    }

    /** 手柄位图，位序与原版 {@code SavedJoypadBits} 一致。 */
    static int joypadBits(Input in) {
        int b = 0;
        if (in.jump) b |= Tuning.PAD_A;
        if (in.run) b |= Tuning.PAD_B;
        if (in.up) b |= Tuning.PAD_UP;
        if (in.down) b |= Tuning.PAD_DOWN;
        if (in.left) b |= Tuning.PAD_LEFT;
        if (in.right) b |= Tuning.PAD_RIGHT;
        return b;
    }

    /**
     * 投掷姿势的持续时间，照 asm:14492-14499 原文的顺序：
     * <pre>
     *   lda FireballThrowingTimer ; beq 结束
     *   lda PlayerAnimTimer
     *   cmp FireballThrowingTimer
     *   sty FireballThrowingTimer ; 先写 0
     *   bcs 结束                  ; 动画计时器 &gt;= 投掷计时器 = 已追上
     *   sta FireballThrowingTimer ; 否则跟着动画计时器走
     * </pre>
     *
     * <p>所以它<b>不是</b>「每帧自减的帧数计时器」：投掷姿势一直持续到动画计时器
     * 追上并归零，约一个动画周期（{@code PlayerAnimTimerSet} 帧）。写成自减会让
     * 投掷帧和原版的持续时间对不上，也会让 animTimer 的相位被拉扯。
     */
    private void updateFireballThrowTimer() {
        if (fireballThrowTimer == 0) {
            return;
        }
        if (animTimer >= fireballThrowTimer) {
            fireballThrowTimer = 0;             // asm:14497 sty $00 + bcs 跳过
        } else {
            fireballThrowTimer = animTimer;     // asm:14499 sta
        }
    }

    /**
     * 原版 {@code Left_Right_Buttons}：含 asm:5583-5590 的「地面 + 下 + 左右同按
     * → 方向位全部作废」。水平物理与选帧必须读同一份，否则会出现「画面在滑步、
     * 人在往前走」。
     */
    private int leftRightButtons(int pad) {
        return directionsCanceled(pad) ? 0 : pad & 0x03;
    }

    /**
     * 原版 {@code Up_Down_Buttons}（{@code $0b}）：与 {@link #leftRightButtons} 同一条
     * asm:5583-5590 规则——「地面 + 下 + 左右同按」会把这两份方向位一起清零。
     *
     * <p>竖管入口（asm:12272 {@code lda Up_Down_Buttons}）读的就是这份，所以
     * 「按住 ↓ + 按着方向键跑」在原版里根本不构成进管条件：方向键按着时下键已被作废。
     */
    int upDownButtons(int pad) {
        return directionsCanceled(pad) ? 0 : pad & 0x0c;
    }

    /** asm:5583-5590：地面 + 下 + 左右同按 → 方向位作废。 */
    private boolean directionsCanceled(int pad) {
        return onGround() && (pad & Tuning.PAD_DOWN) != 0 && (pad & 0x03) != 0;
    }

    /**
     * 起跳启动与帧计时器，照 smbdis.asm:6042 {@code PlayerPhysicsSub}。
     *
     * <p><b>必须排在水平物理之前</b>：起跳会把 {@code Player_State} 置 1（跳跃），
     * 而 asm:6119 {@code X_Physics} 按它选水平速度上限。顺序颠倒则起跳当帧仍按地面档加速。
     *
     * <p>本方法只管「按下沿」那一帧的事；按住 A 的续力属于 {@link #selectVerticalForce}
     * （原版在 JumpSwimSub 里，是每帧的力选择，不是事件）。
     */
    void playerPhysicsSub(Input in, Input prev) {
        // asm:790-800 DecTimers：JumpSwimTimer（$0782）属帧计时器组，每帧自减，到 0 为止。
        if (jumpSwimTimer > 0) {
            jumpSwimTimer--;
        }

        // asm:6046-6067：攀爬态在这里选上/下档并直接 rts，A 键起跳整段跳过。
        if (playerState == STATE_CLIMB) {
            selectClimbForces(in);
            return;
        }

        // asm:6070-6075 CheckForJumping：只在 A 键按下沿起跳，按住不会连跳。
        boolean aNow = (joypadBits(in) & Tuning.PAD_A) != 0;
        boolean aPrev = (joypadBits(prev) & Tuning.PAD_A) != 0;
        if (!aNow || aPrev) {
            return;
        }

        // asm:6077-6083 ProcJumping：地面随便跳；空中仅游泳态且以下之一才允许。
        if (playerState != STATE_GROUND) {
            if (!swimming) {
                return;
            }
            boolean timerLive = jumpSwimTimer != 0;
            boolean falling = vy >= 0;
            if (!timerLive && !falling) {
                return;
            }
        }

        // asm:6085-6093 InitJS：清速度小数与位置小数，记录起跳点。
        jumpSwimTimer = Tuning.JUMP_TIMER;
        yDummy = 0;
        vyFraction = 0;
        jumpOriginY = y;
        playerState = STATE_JUMP;

        // asm:6132-6139 PJumpSnd：起跳音效与 InitJS 同帧选定。
        jumpedThisFrame = true;

        // asm:6095-6107：起跳档位按「上一帧末」的水平速度定（xSpeedAbs 由水平物理写）。
        int tier = 0;
        for (int bracket : Tuning.JUMP_SPEED_BRACKETS) {
            if (xSpeedAbs >= bracket) {
                tier++;
            }
        }

        diffToHaltJump = 1;

        // asm:6109-6117：游泳固定走 5，有漩涡走 6；普通跳跃保留 0-4。
        if (swimming) {
            tier = whirlpool ? 6 : 5;
        }

        verticalForce = Tuning.JUMP_M_FORCE[tier];
        verticalForceDown = Tuning.FALL_M_FORCE[tier];
        vyFraction = Tuning.INIT_M_FORCE[tier];
        vy = Tuning.PLAYER_Y_SPD[tier];

        // asm:6124-6134：泳态已到水面附近（低位 < $14）时把垂直速度清零，
        // 「keep player from swimming above water level」。这里只清速度、不动位置，
        // 所以是按在 A 上时「这一下不再给上升速度」，重力随即把人压回水面。
        // 缺这一条，水下关连按 A 可以无限上浮（实测 2-2 游到 y=-1426px）。
        if (swimming && Fixed.px(y) < Tuning.WATER_SURFACE_Y) {
            vy = 0;
        }
    }

    /**
     * 一帧水平物理，逐段照 smbdis.asm 搬：
     * <ol>
     *   <li>asm:6119 {@code X_Physics} —— 定加速度下标与左右速度上限</li>
     *   <li>asm:6196 {@code GetPlayerAnimSpeed} —— 定 RunningSpeed，低速反向键瞬间清零</li>
     *   <li>asm:6225 {@code ImposeFriction} —— 加减速度并夹到上限</li>
     *   <li>asm:7541 {@code MovePlayerHorizontally} —— 把速度落成整像素位移</li>
     *   <li>asm:5598-5605 —— 按新速度符号刷新 MovingDir（下一帧才用）</li>
     * </ol>
     *
     * <p><b>顺序要害</b>：MovingDir 在整帧最后才更新，所以 ImposeFriction 里的
     * 「朝向≠运动方向」判定用的是<b>上一帧</b>的 MovingDir。
     */
    void updateHorizontal(Input in) {
        updateHorizontal(in, leftRightButtons(joypadBits(in)));
    }

    /**
     * 同上，但由调用方传入本帧的 {@code Left_Right_Buttons}。
     *
     * <p>{@link #step} 走这一版，传的是**起跳之前**按 {@code Player_State} 算出的值——原版
     * asm:5583-5590 的作废判定早于 asm:5591 {@code jsr PlayerMovementSubs}，见那里的注释。
     * 自测直调单参版时没有起跳这一步，两者等价。
     */
    void updateHorizontal(Input in, int lr) {
        // asm:790-800 DecTimers：RunningTimer 属帧计时器组（Timers=$0780，偏移 3），每帧自减。
        // 原版在主循环最前面做，故「读」之前先「减」。step() 每帧只调本方法一次。
        if (runningTimer != 0) {
            runningTimer--;
        }

        final int pad = joypadBits(in);

        computeSpeedLimits(pad, lr);

        if (onGround()) {
            getPlayerAnimSpeed(pad);
            // asm:5903-5906：按方向键即改写朝向（原版直接存按键位，故可为 3）
            if (lr != 0) {
                facingDir = lr;
            }
            imposeFriction(lr);
        } else if (lr != 0) {
            // asm:5951-5955：空中只在有方向输入时才施加摩擦
            imposeFriction(lr);
        }

        // asm:5911 / 5952：位移量存为 Player_X_Scroll，供 ScrollHandler 用作滚动量
        xScroll = movePlayerHorizontally();

        // 渲染层只认 ±1；朝向 3（左右同按）按向右处理
        facing = facingDir == 2 ? -1 : 1;

        // asm:5598-5605：MovingDir 由新速度符号决定，速度为 0 时保持不变
        if (vx != 0) {
            movingDir = vx > 0 ? 1 : 2;
        }
    }

    /**
     * asm:6119-6189 {@code X_Physics}：算出本帧的 {@link #maxLeftSpeed}、
     * {@link #maxRightSpeed}、{@link #frictionAdder}。
     *
     * <p>两个下标来源不同、<b>不能合并</b>：<code>Y</code> 查速度上限表，
     * <code>$00</code>（temp）查加速度表，FastXSp 路径只加 temp 不加 Y。
     */
    private void computeSpeedLimits(int pad, int lr) {
        int y = 0;
        int temp = 0;
        boolean chkRFast = false;

        if (onGround()) {
            y = 1;                                            // asm:6135
            if (swimming) {
                // asm:6137-6139 判的是 AreaType==0（水关），与 SwimmingFlag 同源。
                // 这里不能再用一个「从不置 true」的旁路字段，否则水关一直走陆地档。
                chkRFast = true;
            } else {
                y = 0;                                        // asm:6141 dey
                if (lr != movingDir) {
                    chkRFast = true;                          // asm:6142-6144
                } else if ((pad & Tuning.PAD_B) != 0) {
                    runningTimer = Tuning.RUN_TIMER;          // asm:6169，然后直落 GetXPhy
                } else if (runningTimer != 0) {
                    // asm:6163 bne GetXPhy：y=0, temp=0
                } else {
                    chkRFast = true;                          // asm:6165-6166
                }
            }
        } else {
            if (xSpeedAbs >= Tuning.AIR_FAST_SPEED) {
                // asm:6140 bcs GetXPhy：y=0, temp=0
            } else {
                chkRFast = true;                              // asm:6141
            }
        }

        if (chkRFast) {                                       // asm:6151-6166 ChkRFast/FastXSp
            y++;
            temp++;
            if (runningSpeed != 0 || xSpeedAbs >= Tuning.RUN_SPEED_THRESHOLD) {
                temp++;
            }
        }

        maxLeftSpeed = Tuning.MAX_LEFT_SPEED[y];               // asm:6172-6173
        int rightIdx = y;
        if (gameEngineSubroutine == Tuning.GES_PLAYER_ENTRANCE) {
            rightIdx = 3;                                      // asm:6176-6180
        }
        maxRightSpeed = Tuning.MAX_RIGHT_SPEED[rightIdx];      // asm:6181-6182

        int data = Tuning.FRICTION_DATA[temp];                 // asm:6183-6184
        if (facingDir != movingDir) {
            frictionAdder = (data << 1) & 0x1ff;               // asm:6187-6188 16 位左移
        } else {
            frictionAdder = data;
        }
    }

    /**
     * asm:6196-6223 {@code GetPlayerAnimSpeed}。
     *
     * <p>只有三个出口会写 RunningSpeed：高速（=abs）、与运动同向（=0）、
     * 以及「除 A 键外无按键」（保持原值）。低速按反向键会把速度清零并掉头。
     */
    private void getPlayerAnimSpeed(int pad) {
        int y;
        if (xSpeedAbs >= Tuning.X_SPEED_ANIM_RUN) {
            runningSpeed = xSpeedAbs;                          // asm:6201 bcs SetRunSpd，A=xSpeedAbs
            y = 0;
        } else {
            y = xSpeedAbs >= Tuning.X_SPEED_ANIM_WALK ? 1 : 2;
            int a = pad & 0x7f;                                // asm:6207 去掉 A 键
            if (a == 0) {
                // asm:6209 beq SetAnimSpd：RunningSpeed 保持原值
            } else if ((a & 0x03) == movingDir) {
                runningSpeed = 0;                              // asm:6213-6214
            } else if (xSpeedAbs < Tuning.SKID_CANCEL_SPEED) {
                // asm:6216-6221 ProcSkid：低速按反向键 → 掉头并清零速度
                movingDir = facingDir;
                vx = 0;
                xMoveForce = 0;
                updateAbsSpeed();
            }
        }
        animTimerSet = Tuning.ANIM_TIMER[y];                    // asm:6223
    }

    /**
     * asm:6225-6262 {@code ImposeFriction}。
     *
     * <p>入口先做 {@code Left_Right_Buttons & Player_CollisionBits}：顶着墙按方向键
     * 等于没按，会转成减速。「向右」走加速分支（原版标签叫 LeftFrict，名不副实）。
     */
    private void imposeFriction(int lr) {
        int a = lr & (collisionBits & 0xff);                    // asm:6229
        if (a == 0) {                                          // asm:6230-6231
            if (vx == 0) {
                updateAbsSpeed();                              // asm:6233-6234 SetAbsSpd
                return;
            }
            addFriction(vx > 0 ? -1 : +1);                     // asm:6235-6236
            return;
        }
        addFriction((a & Tuning.PAD_RIGHT) == 0 ? -1 : +1);     // asm:6237-6239 JoypFrict
    }

    /**
     * 16 位加减：把 {@link #frictionAdder} 加到「速度:亚分数」对上，然后夹到上限。
     *
     * @param sign +1 加速向右（夹 {@link #maxRightSpeed}），-1 减速（夹 {@link #maxLeftSpeed}）
     */
    private void addFriction(int sign) {
        int v = vx * 256 + (xMoveForce & 0xff);                // asm:6240-6247 / 6250-6257
        v += sign * frictionAdder;
        vx = signedByte(v >> 8);
        xMoveForce = v & 0xff;

        // 只夹高字节，亚分数原样保留（原版 sta Player_X_Speed 只写高字节）
        if (sign > 0) {
            if (!(vx < maxRightSpeed)) {                       // asm:6248 bmi 不成立即夹
                vx = maxRightSpeed;
            }
        } else {
            if (!(vx >= maxLeftSpeed)) {                       // asm:6258 bpl 不成立即夹
                vx = maxLeftSpeed;
            }
        }
        updateAbsSpeed();
    }

    /** asm:6264-6270 {@code SetAbsSpd}：绝对值按 8 位二补求。 */
    private void updateAbsSpeed() {
        xSpeedAbs = vx >= 0 ? vx : (-vx) & 0xff;
    }

    /**
     * asm:7541-7588 {@code MovePlayerHorizontally}：把 4.4 速度拆成
     * 整像素位移（$00）+ 亚像素进位（$01），先把 $01 累进 {@link #xSubPixel}，
     * 再用进位修正位移。
     *
     * @return 本帧整像素位移（有符号），原版作为 Player_X_Scroll 返回
     */
    private int movePlayerHorizontally() {
        int spd = vx & 0xff;
        int lowToHigh = (spd << 4) & 0xff;                     // $01 = 低半字节移到高位
        int hi = spd >> 4;
        if (hi >= 8) {
            hi |= 0xf0;                                        // 符号扩展成 $00
        }

        int sum = (xSubPixel & 0xff) + lowToHigh;
        xSubPixel = sum & 0xff;
        int carry = (sum >> 8) & 1;

        int delta = signedByte(hi) + carry;
        x += delta * Tuning.X_SUBPIXEL;
        return delta;
    }

    /** 把 int 规范成 8 位有符号（-128..127）。 */
    static int signedByte(int b) {
        return ((b + 128) & 0xff) - 128;
    }


    /**
     * 一帧垂直物理，照 smbdis.asm:5921 {@code JumpSwimSub} + asm:7697 {@code ImposeGravity}。
     *
     * <p><b>精度</b>（与水平的 4.4 不同，别混用）：速度是 8.8 ——
     * {@link #vy} 为有符号整数部分（整像素/帧），{@link #vyFraction} 为小数部分（1/256 像素/帧）。
     * 位置整数部分落进 {@link #y}，1/256 的位置余数留在 {@link #yDummy}
     * （原版 {@code SprObject_YMF_Dummy}）。
     */
    void updateVertical(Input in, Input prev) {
        selectVerticalForce(in, prev);
        imposeGravity();
    }

    // ==================== 攀爬（藤蔓 / 旗杆） ====================

    /**
     * 攀爬态选上/下档，照 smbdis.asm:6046-6067。
     *
     * <pre>
     * ldy #$00
     * lda Up_Down_Buttons   ; bit3 上、bit2 下
     * and Player_CollisionBits
     * beq ProcClimb         ; 都没按 → y=0（原地不动）
     * iny                   ; y=1
     * and #%00001000        ; 按上？
     * bne ProcClimb         ; 是 → y=1
     * iny                   ; 否则 y=2（按下）
     * ProcClimb: ldx Climb_Y_MForceData,y ; → Player_Y_MoveForce
     *            lda #$08 / ldx Climb_Y_SpeedData,y ; → Player_Y_Speed
     *            bmi SetCAnim          ; 速度为负（上行）→ 动画计时 $08
     *            lsr                   ; 否则折半 → $04
     * </pre>
     *
     * <p><b>关于 `and Player_CollisionBits`</b>：原版这句掩码对上下键是无操作——
     * {@code $0490} 的上/下两位（bit3/bit2）从不被清（只有 ImpedePlayerMove 清左/右两位），
     * 永远是 1。所以这里只取按键即可，与 asm 等价。
     */
    private void selectClimbForces(Input in) {
        int pad = joypadBits(in);
        int ud = pad & (Tuning.PAD_UP | Tuning.PAD_DOWN);
        int idx;
        if (ud == 0) {
            idx = 0;
        } else if ((ud & Tuning.PAD_UP) != 0) {
            idx = 1;
        } else {
            idx = 2;
        }
        vyFraction = Tuning.CLIMB_Y_FORCE[idx] & 0xff;   // Player_Y_MoveForce
        // 表里上行档是 $ff，必须转成有符号 -1：vy 是带符号字段，
        // 直接把 0xff 存成 +255 会让「按上」变成急速下坠。
        vy = signedByte(Tuning.CLIMB_Y_SPEED[idx]);      // Player_Y_Speed
        // asm:6058-6063：上行用 $08，其余（含按下）折半成 $04。
        animTimerSet = vy < 0 ? 0x08 : 0x04;
    }

    /**
     * 一帧攀爬位移，照 smbdis.asm:5967 {@code ClimbingSub}。
     *
     * <p><b>与重力的差别</b>：这里没有「力累加成速度」那一步，{@code Climb_Y_MForceData}
     * 的 {@code $20}/{@code $ff} 只进 8 位假变量 {@link #yDummy}，其进位直接
     * {@code adc} 到位置（asm:5968-5982）：
     * <pre>
     * Player_YMF_Dummy += Player_Y_MoveForce   ; 8 位，进位进 carry
     * Player_Y_Position += Player_Y_Speed + carry
     * </pre>
     * 所以上行 1 像素/帧 + {@code $20} 的力，实际是每 8 帧多走 1 像素（1.125 像素/帧）；
     * 下行 {@code $ff} = −1 的力则是每 256 帧少走 1 像素，几乎察觉不到。
     *
     * <p>随后是左右换向（asm:5984-6006）：按下左右键时，用
     * {@code ClimbAdderLow/High} 把玩家横移 ±4/±14 像素并翻转朝向，冷却
     * {@link Tuning#CLIMB_SIDE_TIMER} 帧；没按键则把冷却清零。
     */
    private void climbSub(Input in) {
        // asm:790-800：ClimbSideTimer 属帧计时器组，每帧自减。
        if (climbSideTimer > 0) {
            climbSideTimer--;
        }

        // asm:5968-5982：力只进假变量，进位算进位移。
        int fracSum = (yDummy & 0xff) + (vyFraction & 0xff);
        yDummy = fracSum & 0xff;
        int carry = (fracSum >> 8) & 1;
        int delta = vy + carry;
        y += delta * Fixed.PIXEL;

        // asm:5983-5986：Left_Right_Buttons 先与 Player_CollisionBits 相与——
        // 贴着墙那边按方向键等于没按（直接清冷却、本帧不换向）。
        int lr = leftRightButtons(joypadBits(in)) & collisionBits;
        if (lr == 0) {
            climbSideTimer = 0;          // asm:6010 InitCSTimer：没按左右就清冷却
            return;
        }
        if (climbSideTimer != 0) {
            return;                      // asm:5988-5989：冷却未到，本帧不换向
        }
        climbSideTimer = Tuning.CLIMB_SIDE_TIMER;   // asm:5992：ldy #$18 / sty
        // 下标 = (按左 ? 2 : 0) + (朝左 ? 1 : 0)，同 asm:5994-6000 的两次 inx。
        int idx = (lr == Tuning.PAD_LEFT ? 2 : 0) + (facingDir == 2 ? 1 : 0);
        x += Tuning.CLIMB_X_ADDER[idx] * Tuning.X_SUBPIXEL;
        // asm:6004-6006：eor #%00000011 —— 朝向翻到按键的反方向。
        facingDir = lr ^ 0x03;
        facing = facingDir == 2 ? -1 : 1;
    }

    /**
     * 选本帧生效的重力，照 smbdis.asm:5921 {@code JumpSwimSub}。
     *
     * <p>可变跳跃高度的全部机关在这里：上升时用小重力（JumpMForce），一旦松开 A
     * 就换成大重力（FallMForce），上升很快被抵消，于是跳得矮。
     *
     * <p><b>两段互不短路</b>：asm:5923-5934 选完上升/下落力后还<b>落到</b>
     * asm:5937-5944 的 {@code ProcSwim}，泳态在那里再覆盖一次重力。
     * 早先这里用 {@code return} 提前退出，等于把水面那一段整段跳过了。
     */
    private void selectVerticalForce(Input in, Input prev) {
        boolean keepRise;
        if (vy >= 0) {
            keepRise = false;                                // asm:5923-5925 DumpFall
        } else {
            // asm:5926-5932：本帧与上帧都按住 A 才保持上升力。
            // 注意要求「两帧都按住」——中途补按 A 无法延长跳跃，这是原版行为。
            boolean aNow = (joypadBits(in) & Tuning.PAD_A) != 0;
            boolean aPrev = (joypadBits(prev) & Tuning.PAD_A) != 0;
            // asm:5931-5934：已松开 A 时，上升不足 DiffToHaltJump 像素仍用上升力。
            int risenPx = Fixed.px(jumpOriginY) - Fixed.px(y);
            keepRise = (aNow && aPrev) || risenPx < diffToHaltJump;
        }
        if (!keepRise) {
            verticalForce = verticalForceDown;
        }

        // asm:5937-5944 ProcSwim：泳态另有两件事，与上面选力无关，无条件执行。
        if (!swimming) {
            return;
        }
        getPlayerAnimSpeed(joypadBits(in));                  // asm:5938
        // asm:5939-5943：已升到水面附近（低位 &lt; $14）时换成水面重力 $18。
        // 少了这一条，上升力一直是 $0d（JUMP_M_FORCE[5]），一直按 A 就能一路游到地图之外。
        if (Fixed.px(y) < Tuning.WATER_SURFACE_Y) {
            verticalForce = Tuning.WATER_UP_FORCE;
        }
    }

    /**
     * 重力积分，逐句照 smbdis.asm:7697 {@code ImposeGravity}。
     *
     * <p><b>顺序要害</b>：原版先拿「本帧加速前」的 vy 去移动位置，之后才加速。
     * 把两步调换会让上升/下落各差一帧的速度，整条轨迹分叉。
     */
    private void imposeGravity() {
        // asm:7699-7703：位置小数 += 速度小数，进位留给下面的位置积分。
        int fracSum = (yDummy & 0xff) + (vyFraction & 0xff);
        yDummy = fracSum & 0xff;
        int carry = fracSum >> 8;

        // asm:7705-7715：位置 += vy + 进位。y 以 1/16 存储，故乘回 16；
        // 1/256 的位置余数已留在 yDummy，不会丢。
        int deltaPx = signedByte(vy) + carry;
        y += deltaPx * Fixed.PIXEL;

        // asm:7717-7723：重力加进速度小数，进位进速度整数。
        int addSum = (vyFraction & 0xff) + (verticalForce & 0xff);
        vyFraction = addSum & 0xff;
        vy = signedByte(vy + (addSum >> 8));

        // asm:7724-7731：下落终端速度。必须「速度到上限」且「小数过半」同时成立才夹，
        // 只判前者会让终端速度提前一帧到位。
        if (vy >= Tuning.MAX_FALL_SPEED && vyFraction >= 0x80) {
            vy = Tuning.MAX_FALL_SPEED;
            vyFraction = 0;
        }

        // asm:7733-7760 处理上升力 $01，而玩家这一路 asm:7595 传入的是 #$00，
        // 故对玩家恒不执行，不实现。
    }

    /**
     * 玩家 × 背景碰撞，照 smbdis.asm:11903 {@code PlayerBGCollision}。
     *
     * <p>三段顺序不可调换：头部 → 脚部 → 侧面。原版就是这个顺序，
     * 且侧面判定要用到脚部判定后的位置。
     *
     * <p><b>坐标约定</b>：{@link TileMap} 第 0 行 = 世界 y
     * {@link Tuning#STATUS_BAR_HEIGHT}（状态栏不计入地块），故换算时要减掉。
     */
    void resolveCollisions(TileMap map) {
        // asm:11931-11936 ChkCollSize：先定块缓冲偏移。
        // 指令语义：蹲下 → 组 2；小 Mario → 组 2；大 Mario 游泳 → 组 1、否则 组 0
        // 组别判反会让头部探测点整体偏一格：小 Mario 会在离块还差 16px 时就判撞头，跳跃高度只剩 23px。
        int group;
        if (crouching || form == Form.SMALL) {
            group = 2;
        } else {
            group = swimming ? 1 : 0;
        }
        int adder = Tuning.BLOCK_BUFFER_ADDER[group];

        // asm:11911-11925：先「假设悬空」，再由脚部碰撞改回地面。
        // 这一步必须在探测之前——否则走出平台边缘后 playerState 停在 GROUND，
        // 永远不再改回 FALL，玩家就会悬空滑行。
        //
        // 但爬态不降级：asm:11917-11921 是
        // {@code lda Player_State / beq SetFallS / cmp #$03 / bne ChkOnScr}，
        // 只有状态 $00（地面）落进 SetFallS；状态 $03（爬）直接 bne 跳过。
        // 早先这里把 CLIMB 也算进来，结果攀爬态每帧被改成下落，
        // playerPhysicsSub 的爬档再也进不去，藤上完全无法移动。
        if (playerState == STATE_GROUND) {
            playerState = STATE_FALL;
        }

        // asm:11924-11925：lda #$ff / sta Player_CollisionBits —— 每帧重置成「各方向都畅通」，
        // 之后 ImpedePlayerMove 撞到哪侧就清哪一位（见 impedePlayerMove）。
        collisionBits = Tuning.COLLISION_BITS_FREE;

        checkHead(map, adder);
        checkFeet(map, adder);
        checkSides(map, adder);
    }

    /** 探测一个块缓冲点，返回该处瓦片；越界视为可穿透。 */
    private TileMap.Collision probe(TileMap map, int index) {
        int px = Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[index];
        int py = Fixed.px(y) + Tuning.BLOCK_BUFFER_Y_ADDER[index];
        int tx = px >> 4;
        int ty = (py - Tuning.STATUS_BAR_HEIGHT) >> 4;
        return map.collisionAt(tx, ty);
    }

    /** 普通金币瓦片（asm:12373 {@code cmp #$c2}）。 */
    public static final int COIN_TILE = 0xc2;
    /** 水下金币瓦片（asm:12375 {@code cmp #$c3}）。 */
    public static final int WATER_COIN_TILE = 0xc3;

    /** 本帧身体探点撞到的金币格列（-1 表示没撞到）。由 {@link World} 消费后清零。 */
    public int coinTx = -1;

    /** 本帧身体探点撞到的金币格行。 */
    public int coinTy = -1;

    /** 探测一个块缓冲点，返回<b>原始瓦片号</b>（{@link #probe} 只给碰撞属性，分不出空地与金币）。 */
    private int probeTile(TileMap map, int index) {
        int px = Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[index];
        int py = Fixed.px(y) + Tuning.BLOCK_BUFFER_Y_ADDER[index];
        return map.tileAt(px >> 4, (py - Tuning.STATUS_BAR_HEIGHT) >> 4);
    }

    /**
     * 金币瓦片检测，照 asm:12372 {@code CheckForCoinMTiles}。
     *
     * <p>原版在头部、左右脚、左右侧<b>每个探点</b>上各调一次这个例程：瓦片是
     * {@code $c2}（普通）或 {@code $c3}（水下）就置进位，调用方随即跳到
     * asm:12123 {@code HandleCoinMetatile} 擦掉瓦片并记一枚金币。
     *
     * <p>所以判定口径是「探点命中」，不是「玩家矩形与金币矩形相交」——后者会让
     * 金币隔着一格也被吸走。这里只记坐标，擦瓦片和计分交给 {@link World}
     * （保持「Player 不改地图」的分工，与顶砖头的 {@code headBumpTx/Ty} 同一套做法）。
     */
    private void checkCoinTile(TileMap map, int index) {
        if (coinTx >= 0) {
            return;      // 一帧只记一枚；原版命中即 rts 返回，同义
        }
        int t = probeTile(map, index);
        if (t != COIN_TILE && t != WATER_COIN_TILE) {
            return;
        }
        coinTx = (Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[index]) >> 4;
        coinTy = (Fixed.px(y) + Tuning.BLOCK_BUFFER_Y_ADDER[index]
                - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }

    /**
     * 头部碰撞，照 asm:11947-11976。
     *
     * <p>只有「头顶有实心块」且「正在上升」才生效；一旦撞到就立刻把垂直速度
     * 置正（{@link Tuning#HEAD_BUMP_SPEED}），即停止上升。
     */
    /** 本帧头顶撞到的方块列（-1 表示未撞）。由 World 消费后清零。 */
    public int headBumpTx = -1;

    /** 本帧头顶撞到的方块行（-1 表示未撞）。 */
    public int headBumpTy = -1;

    /**
     * asm:12359 {@code CheckForSolidMTiles}：按瓦片号高 2 位选阈值判「实心」。
     *
     * <p>注意判据是<b>瓦片号</b>而不是本作的 {@link TileMap.Collision}：本作把
     * 问号块（$5f/$60/$c0/$c1）也算成了 {@code SOLID}（它们确实挡人），但原版这几个
     * 值落在阈值之下，走的是可顶块那条路（速度写 $00 而不是 $01）。
     */
    static boolean solidMetatile(int tile) {
        int t = tile & 0xff;
        return t >= Tuning.SOLID_MTILE_UPPER_EXT[t >> 6];
    }

    private void checkHead(TileMap map, int adder) {
        int sizeIdx = form == Form.SMALL ? 0 : 1;
        if (Fixed.px(y) < Tuning.PLAYER_BG_UPPER_EXTENT[sizeIdx]) {
            return;      // asm:11947：太高（在状态栏内），不判头
        }
        if (probeTile(map, adder) == 0) {
            return;      // asm:11951：头上那块是空的（beq DoFootCheck）
        }
        checkCoinTile(map, adder);                    // asm:11952 头顶金币
        if (probe(map, adder) == TileMap.Collision.PASSABLE) {
            return;      // 金币/装饰不挡头
        }
        if (vy >= 0) {
            return;      // asm:11953-11954：没在上升，撞头无意义
        }
        // asm:11956-11958 `ldy $04 / cpy #$04 / bcc DoFootCheck`：$04 是 BlockBufferCollision
        // 按「撞头」口径返回的 Player_Y_Position 低 4 位（asm:13094 RetYC `and #%00001111`），
        // 小于 4 就不算撞头。少了这条，半嵌在块里的玩家会提前被判撞头。
        if ((Fixed.px(y) & 0x0f) < 4) {
            return;
        }
        // asm:11960-11976 分两条路，对垂直速度的处理不同：
        //  ① CheckForSolidMTiles 命中（实心块、$26 可爬块）→ asm:11974 {@code NYSpd} 写 $01；
        //  ② 否则（砖块/问号块等可顶块）→ asm:11968 PlayerHeadCollision → asm:7316
        //     {@code BumpBlock} 的 `sta Player_Y_Speed` 写的是 <b>$00</b>：玩家停在原地，
        //     靠小数余量继续累积才重新下落，顶点因此比「写 $01」多停 2-3 帧（ROM 实测帧 252-253）。
        // 另外水下关（asm:11965-11966 `ldy AreaType / beq NYSpd`）一律走 $01。
        // 两条路都**不碰** Player_Y_MoveForce：`sta Player_Y_Speed` 只写整数部分，
        // 清掉小数余量会让顶点位置偏离原版（ROM 实测该帧 vyF 仍是 $2c 而非 0）。
        boolean solidAbove = solidMetatile(probeTile(map, adder));
        vy = (solidAbove || swimming) ? Tuning.HEAD_BUMP_SPEED : 0;
        // 不碰 collisionBits：原版只有 ImpedePlayerMove 会清位，且只清 bit0/bit1（左右）。
        // 上下方向的位永远是 1，所以 asm:6049 的 `and Player_CollisionBits` 对上下键是空操作。
        // 记录撞中的方块，供 World 做「击碎/出物」（asm:11953 DoHeadCheck）。
        int hx = Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[adder];
        int hy = Fixed.px(y) + Tuning.BLOCK_BUFFER_Y_ADDER[adder];
        headBumpTx = hx >> 4;
        headBumpTy = (hy - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }

    /**
     * 脚部碰撞，照 asm:11977-12012 {@code DoFootCheck}。
     *
     * <p>探测点是 <b>两个</b>：{@code adder+1}（左脚）与 {@code adder+2}（右脚）。
     * 任一为实心即算踩到，但接着还要看 {@code Player_Y_Position} 的低 4 位：
     * 小于 5 算正常落地（{@code LandPlyr}），否则算「贴住瓦片侧面」而走
     * {@code ImpedePlayerMove} 把人推开——这条区分是原版特有的，
     * 丢了会出现「贴着墙也能站住」或者「落在方块边缘反而被弹开」。
     */
    private void checkFeet(TileMap map, int adder) {
        int py = Fixed.px(y);
        if (py >= 0xcf) {
            return;      // asm:11979：已经掉出屏幕下方，不判脚
        }
        checkCoinTile(map, adder + 1);      // asm:11982 左脚
        checkCoinTile(map, adder + 2);      // asm:11992 右脚
        footLeftTile = probeTile(map, adder + 1);      // asm:11982 $00
        footRightTile = probeTile(map, adder + 2);     // asm:11992 $01
        TileMap.Collision leftFoot = probe(map, adder + 1);
        TileMap.Collision rightFoot = probe(map, adder + 2);
        boolean leftSolid = standsOn(leftFoot);
        boolean rightSolid = standsOn(rightFoot);
        if (!leftSolid && !rightSolid) {
            return;
        }
        if (vy < 0) {
            return;      // asm:11998：还在上升，不判脚
        }
        if ((py & 0x0f) < 5) {
            land();      // asm:12008 LandPlyr
            return;
        }
        // asm:12010-12014：不是落在方块顶面，而是贴住侧面 → 按<b>运动方向</b>推开。
        // 原版这里 `lda Player_MovingDir / sta $00` 直接拿 MovingDir 当「撞哪一侧」
        // （1=右/2=左，与 SIDE_* 同值），所以不是「按方向推」而是「假装撞在朝前那侧」。
        impedePlayerMove(movingDir == MOVING_RIGHT ? SIDE_RIGHT : SIDE_LEFT);
    }

    /** 该瓦片能不能站：实心与单向平台都能，可破坏块在未击碎前也算实心。 */
    private static boolean standsOn(TileMap.Collision c) {
        return c == TileMap.Collision.SOLID || c == TileMap.Collision.ONEWAY
                || c == TileMap.Collision.BREAKABLE;
    }

    /**
     * 落地收尾，照 asm:12006-12010 {@code LandPlyr}。
     *
     * <p>{@code & #$f0} 把玩家对齐到瓦片边界，这一步不能省：
     * 不吸附的话玩家会半嵌进地面，下一帧脚部探测落空，于是开始反复抖动。
     */
    private void land() {
        // asm:12008-12010：{@code and #$f0} 把 y 吸附到瓦片边界。
        // 正常落地时本来就是对齐的（身高 16/32 且地面按瓦片对齐），
        // 这一步只在「半嵌进地面」时起作用；不吸附会下一帧脚部探测落空而反复抖动。
        y = (Fixed.px(y) & 0xF0) << 4;
        // asm:12021：落地清零连踩计数，World 在 stepPlayer 末尾读这个标记。
        landedThisFrame = true;
        vy = 0;
        vyFraction = 0;
        // asm:12016-12023 LandPlyr 只清 Player_Y_Speed / Player_Y_MoveForce / StompChainCounter，
        // **不碰** Player_YMF_Dummy。清掉会让「走出平台边缘后开始下落」的帧号整体提前 1 帧
        // （ROM 实测：站在 y=144 的砖上时 dummy 是 $6c，落下首帧的进位因此不同）。
        playerState = STATE_GROUND;
        // 同 checkHead：原版不清上下方向位（永远为 1），落地不碰 collisionBits。
    }

    /**
     * 侧面碰撞，照 asm:12020-12062。
     *
     * <p>对左右两侧各探测两个高度，任一命中就 {@link #impedePlayerMove()}。
     * 原版左右各探两次（上/下两个高度），只探一次会在台阶边缘漏判。
     */
    private void checkSides(TileMap map, int adder) {
        int py = Fixed.px(y);
        if (py < 0x20 || py >= 0xe4) {
            return;      // asm:12034-12038：在状态栏或屏幕底部之外，不判侧面
        }
        for (int i = 3; i <= 5; i++) {
            checkCoinTile(map, adder + i);     // asm:12070 侧面
            // asm:12049-12069 CheckSideMTiles：先看是不是可攀瓦片，是就抓上去，
            // 不要再走「挡住」——藤本身不挡人，抓杆/抓藤全靠这一处侧面探点触发。
            if (tryGrabClimbable(map, adder + i)) {
                return;
            }
            TileMap.Collision c = probe(map, adder + i);
            if (c == TileMap.Collision.PASSABLE || c == TileMap.Collision.ONEWAY) {
                continue;      // 单向平台不挡侧面，否则会撞在平台边缘过不去
            }
            if (trySidePipeEntry(map, adder + i)) {
                return;        // 横管口：交给换区，不再挡人
            }
            // 归属方向按<b>探点位置</b>定，不按 MovingDir：adder+3/+4 是玩家左缘（x+2），
            // adder+5 是右缘（x+13）。原版把这两侧分别记成 $00=2/$00=1（见 SIDE_LEFT）。
            impedePlayerMove(i <= 4 ? SIDE_LEFT : SIDE_RIGHT);
            return;
        }
    }

    /**
     * 侧面探点撞到横管下口就记下位置，照 asm:12082-12092。
     *
     * <p>三个条件缺一不可：{@code Player_State == 0}（站在地面）、
     * {@code PlayerFacingDir == 1}（朝右）、metatile 是横管下口 {@code $6c}（水下）或 {@code $1f}。
     * 命中后原版跳 {@code PipeDwnS}，<b>不再</b> {@code ImpedePlayerMove}——
     * 挡人的话玩家永远进不了管口，只会在管前贴着。
     *
     * <p>横管<b>上</b>口（{@code $1c}/{@code $6b}）在 asm:12040-12041 被显式放行，
     * 本工程把上口三格定为不挡（{@link AreaDecoder#collisionOf}），等价。
     */
    private boolean trySidePipeEntry(TileMap map, int index) {
        if (playerState != STATE_GROUND || facingDir != 1) {
            return false;
        }
        int t = probeTile(map, index);
        if (t != World.SIDE_PIPE_BOTTOM && t != World.SIDE_PIPE_BOTTOM_WATER) {
            return false;
        }
        int px = Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[index];
        int py = Fixed.px(y) + Tuning.BLOCK_BUFFER_Y_ADDER[index];
        sidePipeTx = px >> 4;
        sidePipeTy = (py - Tuning.STATUS_BAR_HEIGHT) >> 4;
        return true;
    }

    /**
     * 侧面探点撞到可攀瓦片就抓住，照 asm:12150-12240
     * {@code HandleClimbing}/{@code VineCollision}/{@code PutPlayerOnVine}。
     *
     * <p><b>为什么只认侧面探点</b>：原版 {@code jmp HandleClimbing} 的唯一入口在
     * {@code CheckSideMTiles}（asm:12069）。头部与脚部遇到可攀瓦片只是「跳过后续处理」
     * （asm:11999、11959 的 {@code bcs}），并不会抓住。写成「任意探点命中就抓」
     * 会让玩家在藤上方跳一下就粘住。
     *
     * <p><b>低半字节窗口</b>：asm:12152-12157 先 {@code cpy #$06 / bcc}、
     * {@code cpy #$0a / bcc}，只有探点横坐标落在 {@code $06-$09} 才继续——
     * 藤只有中间 4 像素宽，擦到边缘不算抓住。
     *
     * @param index 块缓冲探点下标（3..6 为左上下/右上下）
     */
    private boolean tryGrabClimbable(TileMap map, int index) {
        if (probeTile(map, index) != Tuning.VINE_TILE) {
            return false;
        }
        int px = Fixed.px(x) + Tuning.BLOCK_BUFFER_X_ADDER[index];
        int sub = px & 0x0f;
        if (sub < Tuning.CLIMB_WINDOW_MIN || sub >= Tuning.CLIMB_WINDOW_MAX) {
            return false;
        }
        grabVine(px >> 4);
        return true;
    }

    /**
     * 抓上藤，照 asm:12168 {@code VineCollision} 的 {@code PutPlayerOnVine} 段。
     *
     * <p>只做三件事：状态改爬、水平速度与亚像素力清零、
     * 沿当前朝向把左边缘吸附到「藤列×16 ± 7」，让身体正好骑在藤上。
     *
     * <p><b>纵向状态一个都不许清零</b>（这条是踩过的坑）：爬藤时侧面探点每帧仍会
     * 命中 {@code $26}，于是每帧都会再进一次本方法。原版 {@code PutPlayerOnVine}
     * （asm:12218-12238）从头到尾只写 {@code Player_State}、{@code Player_X_Speed}、
     * {@code Player_X_MoveForce} 与 X 坐标，<b>不碰</b> {@code Player_Y_Speed} /
     * {@code Player_Y_MoveForce} / {@code Player_YMF_Dummy} / {@code ClimbSideTimer}。
     * 早先这里顺手把 vy、yFraction、yDummy、climbSideTimer 一起清零，后果是两个：
     * <ol>
     *   <li>{@link #climbSub} 里「每 8 帧多进 1 像素」的假变量每帧被抹平，
     *       爬升变成死板的 1 像素/帧（原版约 0.875），下行 2 像素/帧也退化成 1；</li>
     *   <li>{@code climbSideTimer} 每帧被重置成 0，左右换向的 $18 帧冷却完全失效，
     *       按住方向键就变成每帧横移 14 像素。</li>
     * </ol>
     *
     * <p><b>已知偏离</b>：asm:12212-12217 还有一条
     * 「{@code Player_X_Position - ScreenLeft < $10} 则强制朝向为左」，
     * 需要相机左边界，而 {@code Player} 拿不到相机，此处不实现。
     * 影响仅限于「在最左缘抓藤时朝向该朝左却朝右」这一帧的贴图与吸附方向。
     */
    private void grabVine(int tileCol) {
        playerState = STATE_CLIMB;
        vx = 0;
        xMoveForce = 0;
        xSpeedAbs = 0;
        // asm:12227 ClimbXPosAdder-1,y：朝右 $f9(-7)、朝左 $07(+7)
        int snap = Tuning.CLIMB_SNAP_X[facingDir == 2 ? 1 : 0];
        x = (tileCol * Tuning.TILE + snap) * Fixed.PIXEL;
    }

    /**
     * 挡住水平移动，照 smbdis.asm:12319 {@code ImpedePlayerMove}。
     *
     * <p>三步：速度清零、往反方向推 1 像素、记碰撞位。
     * 「推 1 像素」不是修饰——不推的话玩家会嵌进墙里，下一帧仍判命中，
     * 于是永远卡死；推出来才能下一帧自然脱离。
     *
     * <p><b>往哪边推由「撞在哪一侧」定，不是由运动方向定</b>（见 {@link #SIDE_LEFT}）。
     * 原版的分支口径是 asm:12321-12332：<b>$00</b> 存的是撞到的侧（侧面探点循环里
     * 1=右、2=左；脚部路径里直接塞 MovingDir），然后：
     * <pre>
     *   $00=2（撞左）: ldy Player_X_Speed / cpy #$01 / bpl ExIPM  → 速度≥+1 只清位不推
     *   $00=1（撞右）: ldy Player_X_Speed / cpy #$00 / bmi ExIPM  → 速度&lt;0   只清位不推
     * </pre>
     * 「只清位不推」是给<b>擦着背面过</b>的情形：人朝右跑、左缘蹭到身后的方块角。
     * 早先这里拿 {@code movingDir} 当「撞哪一侧」，于是这种擦背被当成正面撞墙，
     * 每帧回推 1px —— 实测 stomp 脚本第 172-181 帧 x 从 266 一路被推到 255、
     * 相机跟着停住，而原版同一段 x 正常 267→277 前进。
     *
     * @param side 撞到的侧面：{@link #SIDE_LEFT} 或 {@link #SIDE_RIGHT}
     */
    private void impedePlayerMove(int side) {
        int push = 0;
        if (side == SIDE_LEFT) {
            if (vx < 1) {
                push = 1;    // asm:12327 bpl ExIPM：速度 ≥ +1 说明在往右走，只是擦背
            }
        } else if (vx >= 0) {
            push = -1;       // asm:12330 bmi ExIPM：速度 < 0 说明在往左走，只是擦背
        }
        // asm:12350-12351 ExIPM：txa / eor #$ff / and Player_CollisionBits —— 是<b>清</b>位。
        // 原版 $0490 的口径是「位 = 1 表示该方向未被挡住」，所以撞到哪一侧就把哪一侧
        // 的位清掉；早先这里写成 |= 置位，等于把「刚撞过的方向」标成「畅通」，
        // 于是顶着墙按方向键时 ImposeFriction 仍走加速分支（asm:6229 应为 0 → 走摩擦）。
        // X 取 $01（撞右）/ $02（撞左）后 eor #$ff，故清的就是同侧那位。
        collisionBits &= ~(side == SIDE_LEFT ? COLLIDE_LEFT : COLLIDE_RIGHT);
        if (push == 0) {
            return;          // asm:12324/12331 跳到 ExIPM：只清位
        }

        sideCollisionTimer = Tuning.SIDE_COLLISION_TIMER;
        // asm:12337 `sty Player_X_Speed`——只清<b>高字节</b>，不碰 Player_X_MoveForce（$0705）。
        // 这条区分是逐帧实测逼出来的（docs/06 §4.1）：撞墙期间亚分数余量原版一直留着，
        // 计时器走完后的第一帧接着累加，于是原版比「从 0 重新累积」早 1px 出发。
        vx = 0;
        x += push * Fixed.PIXEL;
        xSpeedAbs = 0;
    }

    /**
     * 状态转移，照 smbdis.asm:11911-11925 与 asm:12008。
     *
     * <p>原版把「置为下落」放在碰撞<b>之前</b>（每次物理前先假设悬空，
     * 由脚部碰撞再改回地面），这样才不会出现「站着不动就一直算地面」。
     */
    /**
     * 把原版 {@code Player_State} 映射到本项目的 {@link Phys}。
     *
     * <p><b>这里不再改 {@code playerState}</b>：「假设悬空」那一步已经提前到
     * {@link #resolveCollisions} 开头（照 asm:11911-11925），落地由
     * {@link #land()} 置回 {@code STATE_GROUND}。若在这里再判一次「不是地面就算下落」，
     * 会把跳跃上升态误降级成下落，跳起来就不受上升力控制了。
     */
    private void updateState() {
        switch (playerState) {
            case STATE_GROUND:
                phys = Phys.GROUND;
                break;
            case STATE_JUMP:
                phys = Phys.JUMP;
                break;
            case STATE_CLIMB:
                phys = Phys.CLIMB;
                break;
            default:
                phys = Phys.FALL;
                break;
        }
    }

    /**
     * 当前应使用的碰撞盒 ctrl 值。
     *
     * <p>取值路径照抄 smbdis.asm:5589-5599：大 Mario 用 {@code $01}，小 Mario 用 {@code $00}，
     * 蹲下用 {@code $02}。该处的分支结构与紧邻注释矛盾，映射已标为待 ROM 实测确认。
     */
    public int bboxCtrl() {
        if (form == Form.SMALL) {
            return Tuning.BBOX_CTRL_SMALL;
        }
        return crouching ? Tuning.BBOX_CTRL_BIG_CROUCH : Tuning.BBOX_CTRL_BIG;
    }

    /** 当前碰撞盒宽度（像素）= 行数据的 right - left。 */
    public int boxWidth() {
        Tuning.requireApproved();
        int[] row = Tuning.bboxRow(bboxCtrl());
        return row[2] - row[0];
    }

    /** 当前碰撞盒高度（像素）= 行数据的 bottom - top。 */
    public int boxHeight() {
        Tuning.requireApproved();
        int[] row = Tuning.bboxRow(bboxCtrl());
        return row[3] - row[1];
    }

    /**
     * 碰撞盒左边界（世界像素）。
     *
     * <p>照 asm:12854 {@code BoundingBoxCore}：盒四条边都是「精灵位置 + 行内偏移」，
     * 不是「位置 + 宽度」。行数据顺序为 left/top/right/bottom（asm:12945
     * {@code BoundBoxCtrlData}）。
     *
     * <p>{@code x}/{@code y} 是 16×32 精灵框的左上角，所以：
     * <ul>
     *   <li>小 Mario 行 {@code $00} = {2,8,14,32} → 盒 {@code [x+2, x+14] x [y+8, y+32]}</li>
     *   <li>大 Mario 行 {@code $01} = {3,20,13,32} → 盒 {@code [x+3, x+13] x [y+20, y+32]}</li>
     * </ul>
     * 只按 {@code [x, x+width]} 取盒会丢掉 top 偏移，使盒整体比精灵框高出一截：
     * 大 Mario 的盒底会停在离脚底 20px 处，于是走路穿过 Goomba 也不掉血。
     */
    public int boxLeft() {
        Tuning.requireApproved();
        return Fixed.px(x) + Tuning.bboxRow(bboxCtrl())[0];
    }

    /** 碰撞盒上边界（世界像素），= y + 行数据的 top 偏移。见 {@link #boxLeft()}。 */
    public int boxTop() {
        Tuning.requireApproved();
        return Fixed.px(y) + Tuning.bboxRow(bboxCtrl())[1];
    }

    /** 碰撞盒右边界（世界像素），= x + 行数据的 right 偏移。见 {@link #boxLeft()}。 */
    public int boxRight() {
        Tuning.requireApproved();
        return Fixed.px(x) + Tuning.bboxRow(bboxCtrl())[2];
    }

    /** 碰撞盒下边界（世界像素），= y + 行数据的 bottom 偏移。小/大均为 y+32，即脚底。 */
    public int boxBottom() {
        Tuning.requireApproved();
        return Fixed.px(y) + Tuning.bboxRow(bboxCtrl())[3];
    }

    /**
     * 死亡后重生：把玩家复位到「刚进关卡」的状态。
     *
     * <p>照 asm:2907 PlayerLoseLife → asm:2991 ContinueGame 的实际效果：
     * 关卡从头重载、玩家回出生点、<b>形态强制退回小 Mario</b>
     * （原版死亡会清空道具，大 Mario / 火 Mario 死后重来一律是小 Mario）。
     *
     * <p>必须显式复位每一个速度累加器：只要漏掉 xSubPixel 或 yDummy，
     * 重生后第一帧就会带着上一局的亚像素余量瞬移几像素。
     */
    /**
     * 死亡下坠的物理积分，照 asm:5767 {@code PlayerDeath} 走的那条路。
     *
     * <p><b>只做重力</b>：不读输入、不做碰撞。原版 asm:11904-11908 在子程序号等于
     * {@code $0b} 时直接跳过 {@code PlayerBGCollision}，所以尸体会穿过地面掉下去。
     * 少了这条「跳过碰撞」，尸体会站在地上不动，永远等不到扣命。
     */
    public void stepDeathPhysics() {
        // asm:5948-5953：尸体走的是 JumpSwimSub 尾部的特判——只要
        // GameEngineSubroutine == $0b，就无条件 `lda #$28 / sta VerticalForce`，
        // **不读 VerticalForceDown**。所以死亡期的重力是恒定的 $28，
        // 与形态、跑动速度档（FallMForceData 的 $70/$90）都无关。
        // 早先这里写 verticalForce = verticalForceDown，减速快约 2.8 倍，
        // 弹起高度只有 20px（原版 35px），整段死亡动画短 33 帧。
        verticalForce = Tuning.DEATH_VERTICAL_FORCE;
        imposeGravity();
    }

    public void resetForRespawn() {
        vx = 0;
        xMoveForce = 0;
        xSubPixel = 0;
        xSpeedAbs = 0;
        xScroll = 0;

        vy = 0;
        vyFraction = 0;
        yDummy = 0;
        verticalForce = 0;
        verticalForceDown = Tuning.INIT_VERTICAL_FORCE_DOWN;
        jumpSwimTimer = 0;
        jumpOriginY = 0;

        playerState = STATE_FALL;
        phys = Phys.FALL;
        life = Life.ALIVE;
        form = Form.SMALL;
        timer = 0;

        facing = 1;
        facingDir = 1;
        movingDir = 1;
        runningTimer = 0;
        runningSpeed = 0;

        animTimerSet = 0;
        animTimer = 0;
        animCtrl = 0;
        gfxOffset = 0;
        fireballThrowTimer = 0;

        crouching = false;
        swimming = false;
        whirlpool = false;
        landedThisFrame = false;
        injuryTimer = 0;
        collisionBits = Tuning.COLLISION_BITS_FREE;
        headBumpTx = -1;
        headBumpTy = -1;
        lastLRButtons = 0;
        aHeld = false;
    }
}
