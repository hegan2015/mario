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
    public enum Life { ALIVE, DYING, TRANSFORMING, INVULNERABLE }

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
    /** 垂直速度（定点/帧）。 */
    public int vy;

    /** 朝向：+1 右 / -1 左（渲染用；原版 PlayerFacingDir 是 1/2/3，见 {@link #facingDir}）。 */
    public int facing = 1;

    /** 原版 {@code PlayerFacingDir}：1=右，2=左，3=左右同按（原版直接存按键位）。 */
    public int facingDir = 1;
    /** 原版 {@code Player_MovingDir}：1=向右，2=向左。由上一帧速度符号决定。 */
    public int movingDir = 1;

    /** 原版 {@code RunningTimer}，按 B 时置 {@link Tuning#RUN_TIMER}，每帧自减。 */
    public int runningTimer;
    /** 原版 {@code RunningSpeed}，为 0 或 abs 速度值，供加速档判定。 */
    public int runningSpeed;

    /** 本帧算出的动画计时设置（原版 {@code PlayerAnimTimerSet}），由加速度下标决定。 */
    public int animTimerSet;

    /**
     * 原版 {@code Player_CollisionBits}：位=1 表示该侧未被挡住。
     * 初值 {@link Tuning#COLLISION_BITS_FREE}，由碰撞解算清位。
     */
    public int collisionBits = Tuning.COLLISION_BITS_FREE;

    /** 当前关卡是否水关（原版 AreaType==0）。待关卡数据接入后由 Level 写入。 */
    public boolean waterArea;

    /** 当前游戏引擎子程序号（原版 GameEngineSubroutine），仅用于入场时的速度上限特例。 */
    public int gameEngineSubroutine;

    public Form form = Form.SMALL;
    public Phys phys = Phys.FALL;
    public Life life = Life.ALIVE;

    /** 通用计时器（无敌、变身冻结等，语义随 life 变化）。 */
    public int timer;

    /** 是否着地（由碰撞解算写入）。等价原版 {@code Player_State == 0}。 */
    public boolean onGround;

    /** 蹲下标志（原版 CrouchingFlag）。仅大 Mario 有效。 */
    public boolean crouching;

    // ---- 本帧的物理中间量（原版 MaximumLeftSpeed/MaximumRightSpeed/FrictionAdder） ----

    /** 本帧左行速度下限（有符号）。 */
    int maxLeftSpeed;
    /** 本帧右行速度上限（有符号）。 */
    int maxRightSpeed;
    /** 本帧加速度加数（16 位，已含滑行翻倍）。 */
    int frictionAdder;

    /**
     * 单帧推进。顺序见 04-detailed-design.md §2.4：
     * 先水平后垂直，各自独立解算。逻辑层不接受 dt（固定 1/60）。
     *
     * <p>P0 阶段：先过数值核准关，再进物理。未核准即抛。
     */
    public void step(Input in, Input prev, World w) {
        Tuning.requireApproved();

        // --- 以下为 P1 起逐步填充的实现骨架，全部依赖 Tuning 中待核准的常量 ---

        // 1) 水平：加速/摩擦/转向（SKID），夹到 MAX_WALK / MAX_RUN
        updateHorizontal(in);

        // 2) 垂直：重力（上升/下落不同）、跳跃初速与按住加成、终端速度
        updateVertical(in, prev);

        // 3) 碰撞：先水平后垂直（顺序不可改，否则墙跳 bug 复现不出来）
        resolveCollisions(w.tileMap);

        // 4) 状态转移
        updateState();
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
        // asm:790-800 DecTimers：RunningTimer 属帧计时器组（Timers=$0780，偏移 3），每帧自减。
        // 原版在主循环最前面做，故「读」之前先「减」。step() 每帧只调本方法一次。
        if (runningTimer != 0) {
            runningTimer--;
        }

        final int pad = joypadBits(in);
        int lr = pad & 0x03;

        // asm:5573-5582：地面且「下」与左右同按时，方向位全部作废（蹲下优先）。
        // 注意原版同时清空 Up_Down_Buttons，故此刻 CrouchingFlag 也为 0（原版怪癖，照搬）。
        if (onGround && (pad & Tuning.PAD_DOWN) != 0 && lr != 0) {
            lr = 0;
        }

        computeSpeedLimits(pad, lr);

        if (onGround) {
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

        movePlayerHorizontally();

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

        if (onGround) {
            y = 1;                                            // asm:6135
            if (waterArea) {
                chkRFast = true;                              // asm:6137-6139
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


    private void updateVertical(Input in, Input prev) {
        // 【待 ROM 核准】实现在 P1，数值取自 Tuning：
        // JUMP_INIT / JUMP_INIT_VX_FACTOR / JUMP_HOLD_BONUS /
        // GRAVITY_RISE / GRAVITY_FALL / MAX_FALL
        throw new UnsupportedOperationException("P1 实现：垂直物理");
    }

    private void resolveCollisions(TileMap map) {
        // 【待 ROM 核准】实现在 P1：先水平后垂直，单向平台用上一帧位置判定
        throw new UnsupportedOperationException("P1 实现：碰撞解算");
    }

    private void updateState() {
        // 【待 ROM 核准】状态转移表见 04-detailed-design.md §2.1
        throw new UnsupportedOperationException("P1 实现：状态转移");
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
}
