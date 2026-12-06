package model;

/**
 * 青鱼（Cheep-cheep）：一个类管三种形态，水下关与狂暴投放的主力。
 *
 * <h2>对象号与分派</h2>
 * <ul>
 *   <li>{@code $0a} 灰青鱼 {@link Kind#GREY}、{@code $0b} 红青鱼 {@link Kind#RED}
 *       （asm:604-605）：都走 asm:9596 {@code MoveSwimmingCheepCheep}，
 *       区别只在 {@code SwimCCXMoveData} 给的横向速度（asm:9592）。</li>
 *   <li>{@code $14} 飞青鱼 {@link Kind#FLYING}（asm:613-614）：走
 *       asm:9923 {@code MoveFlyingCheepCheep}，从画面下沿窜上来。</li>
 * </ul>
 * <p>分派表见 asm:9097-9098（游泳两条都指向同一例程）与 asm:9107（飞鱼）。
 *
 * <h2>初始化（asm:8244 {@code InitCheepCheep} / asm:8420 {@code InitFlyingCheepCheep}）</h2>
 * <p>两者都先 {@code jsr SmallBBox}（asm:8210）：把 {@code Enemy_BoundBoxCtrl} 置 {@code $09}，
 * 并把 {@code Y_Speed}/{@code Y_MoveForce} 清 0、{@code MovingDir} 置 2（向左）。
 * 游泳形态随后取 LSFR 的 d4 作 {@code CheepCheepMoveMFlag}（决定先向上还是先向下），
 * 并把当前 Y 存进 {@code CheepCheepOrigYPos} 作为往返基点。
 *
 * <h2>游泳形态的位移（asm:9596-9662）</h2>
 * <ol>
 *   <li><b>恒定左移</b>：{@code Enemy_X_MoveForce -= SwimCCXMoveData[ID-$0a]}，
 *       借位落到 X 上——{@code $40}/{@code $80} 即 0.25 / 0.5 px 每帧。
 *       {@code Enemy_X_Speed} 在初始化时已被清 0，之后没人读它。</li>
 *   <li><b>只有槽位 ≥ 2 才上下摆</b>（asm:9620 {@code cpx #$02 / bcc ExSwCC}）：
 *       前两个槽位的青鱼笔直横穿。本作没有槽位数组，用存活列表下标近似。</li>
 *   <li><b>±15px 往返</b>：每帧往 {@code Enemy_YMF_Dummy} 加减 {@code $20}
 *       （8 帧 1px），与 {@code CheepCheepOrigYPos} 相差达到 {@code $0f} 就翻转
 *       {@code CheepCheepMoveMFlag}（asm:9647-9662）。</li>
 * </ol>
 *
 * <h2>飞鱼形态的位移（asm:9923-9960）</h2>
 * <p>水平走 {@code MoveEnemyHorizontally}（速度由 {@code FlyCCXSpeedData} 按伪随机档位选出），
 * 垂直走 {@code SetXMoveAmt}（重力 {@code $0d}、限速 {@code $05}）落到
 * asm:7705 {@code ImposeGravity}：{@code Enemy_Y_Speed} 是<b>整数像素/帧</b>，
 * 小数累在 {@code Enemy_Y_MoveForce}，每溢出一次速度 +1px。初速 {@code $fb} = −5px/帧、
 * 初位置 {@code $f8}，于是它从画面下沿冲上来、约 100 帧后到顶再落下。
 *
 * <h2>判定盒</h2>
 * <p>{@code $09} 号盒（asm:12767 {@code BoundBoxCtrlData} 第 9 项，asm:12777
 * {@code $03,$0e,$0d,$14}）＝精灵内 (3,14)-(13,20) 的 <b>10×6</b> 盒，
 * 贴着格子下部。这是「青鱼很难踩中」的真正原因，与乌贼、子弹比尔共用同一号盒。
 *
 * <h2>刻意不做的</h2>
 * <ul>
 *   <li>asm:9934-9957 那段「按 {@code Y_MoveForce>>4} 查 {@code PRandomSubtracter}
 *       （asm:9917，只有 5 字节）再给小数累加器补 {@code $10}」的代码：
 *       偏移最大可到 15，越界读进 {@code FlyCCBPriority} 乃至后面的指令字节，
 *       属于不可复述的残余代码。它在表内（偏移 0-4）命中时效果也只是让某个高度上的
 *       下降略陡一点，故不复刻。</li>
 *   <li>{@code FrenzyEnemyTimer} 的门控与 {@code FlyCCTimerData} 的节流
 *       （asm:8421-8428）：飞鱼只由狂暴子系统投放，那个子系统本作还没实现。
 *       本类只负责「造一条鱼、把它初始化好」。</li>
 *   <li>被踩/被火球后的「慢慢下沉」（{@code Enemy_State} d5 分支）：本作一律
 *       {@code alive = false} 移出列表，与 {@link Blooper} 同口径。</li>
 * </ul>
 */
public final class CheepCheep implements Enemy {

    /** 三种形态。 */
    public enum Kind {
        /** 灰青鱼 {@code $0a}：横移 0.25px/帧（{@code SwimCCXMoveData} 首项 {@code $40}）。 */
        GREY(EnemySpawner.GREY_CHEEP, 0x40),
        /** 红青鱼 {@code $0b}：横移 0.5px/帧（第二项 {@code $80}）。 */
        RED(EnemySpawner.RED_CHEEP, 0x80),
        /** 飞青鱼 {@code $14}：不横移，速度由 {@link #flying} 现算。 */
        FLYING(EnemySpawner.FLYING_CHEEP, 0);

        final int id;
        /** asm:9592 {@code SwimCCXMoveData}：每帧从 X 小数累加器里减掉的值（8.8）。 */
        final int xMove;
        /** 形态的静态横速，16 单位/像素/帧；飞鱼动态算，这里是 0。 */
        final int vx;

        Kind(int id, int xMove) {
            this.id = id;
            this.xMove = xMove;
            this.vx = -(xMove >> 4);
        }
    }

    /** asm:9618-9619 {@code lda #$20}：游泳形态每帧的垂直步长（8.8，8 帧 1px）。 */
    static final int SWIM_Y_STEP = 0x20;
    /** asm:9658 {@code cmp #$0f}：离出生点达到 15px 就掉头。 */
    static final int SWIM_RANGE_PX = 0x0f;
    /** asm:9623 {@code cmp #$10}：{@code CheepCheepMoveMFlag} 达到它就向下，否则向上。 */
    static final int MOVE_FLAG_DOWN = 0x10;
    /** asm:8247：{@code CheepCheepMoveMFlag} 取 LSFR 的这一位。 */
    static final int MOVE_FLAG_BIT = 0x10;

    /** asm:9931 {@code ldy #$0d}：飞鱼重力（8.8/帧）。 */
    static final int FLY_GRAVITY = 0x0d;
    /** asm:9932 {@code lda #$05}：飞鱼垂直限速（像素/帧）。 */
    static final int FLY_MAX_SPEED = 0x05;
    /** asm:8440 {@code lda #$fb}：飞鱼初始垂直速度，−5px/帧。 */
    static final int FLY_Y_SPEED_INIT = -0x05;
    /** asm:8500 {@code lda #$f8}：飞鱼初始 Y——画面下沿（240）再往下 8px。 */
    public static final int FLY_SPAWN_Y = 0xf8;
    /** asm:8417 {@code FlyCCTimerData}：投放后把 {@code FrenzyEnemyTimer} 回填成这些值。 */
    public static final int[] FLY_TIMER_DATA = {0x10, 0x60, 0x20, 0x48};
    /** asm:8429 {@code ldy #$03}：飞鱼只进槽位 0-2（二次通关困难模式放宽到 0-3，本作未接）。 */
    public static final int FLY_MAX_ONSCREEN = 3;
    /** asm:8406 {@code FlyCCXPositionData}：出生 X 相对玩家坐标的偏移。 */
    static final int[] FLY_X_POS_DATA = {
        0x80, 0x30, 0x40, 0x80, 0x30, 0x50, 0x50, 0x70,
        0x20, 0x40, 0x80, 0xa0, 0x70, 0x40, 0x90, 0x68,
    };
    /** asm:8412 {@code FlyCCXSpeedData}：水平速度（8.4 定点）。 */
    static final int[] FLY_X_SPEED_DATA = {
        0x0e, 0x05, 0x06, 0x0e, 0x1c, 0x20, 0x10, 0x0c, 0x1e, 0x22, 0x18, 0x14,
    };
    /** asm:8446 {@code cpy #$19}：玩家横速达到 {@code $19}（1.5px/帧）时速度档再上一级。 */
    static final int FLY_FAST_PLAYER_SPEED = 0x19;

    /**
     * 判定盒，asm:12777 {@code $03,$0e,$0d,$14}：{@code (x+3,y+14)} 到 {@code (x+13,y+20)}。
     * 宽 = 右−左 = 10，高 = 下−上 = 6。
     */
    static final int BOX_LEFT = 0x03;
    static final int BOX_TOP = 0x0e;
    static final int BOX_RIGHT = 0x0d;
    static final int BOX_BOTTOM = 0x14;

    /** 落出画面这么远（像素）就回收——顶替原版的 {@code EnemyOffscrBitsMasked} 离屏回收。 */
    private static final int KILL_Y = 0x108;
    /** 落后画面左缘这么多（像素）就回收。 */
    private static final int KILL_X_BEHIND = 0x40;

    private final Kind kind;
    /** 世界坐标 x，{@link Fixed#PIXEL} 单位/像素；原版 X 是整像素，故亚像素恒为 0。 */
    private int x;
    /** 横向小数累加器（原版 {@code Enemy_X_MoveForce}，8.8）。 */
    private int xForce;
    /** 纵向位置，8.8 定点（原版 Y_Position 整像素 + 8.8 哑元的合成）。 */
    private int y8;
    /** 出生时的 y（8.8）——游泳形态靠它做 ±15px 往返。 */
    private int origY8;
    /** 飞鱼的垂直速度整数部分（原版 {@code Enemy_Y_Speed}，像素/帧，有符号）。 */
    private int ySpeed;
    /** 飞鱼的垂直速度小数部分（原版 {@code Enemy_Y_MoveForce}，0..255）。 */
    private int yForce;
    /** 游泳形态的掉头标志：{@code $00} 向上、{@code $10} 向下。 */
    private int moveFlag;
    /** 形态的静态横速，16 单位/像素/帧（飞鱼为现算值）。 */
    private int vx;
    private boolean alive = true;

    /**
     * 游泳形态：由对象流或狂暴子系统生成。
     *
     * @param worldX 世界坐标 x（{@link Fixed} 单位）
     * @param spawnY 出生像素 Y（原版 {@code CheepCheepOrigYPos} 的来处）
     * @param kind   灰/红
     * @param lfsr   生成当帧的伪随机字节，取 d4 作 {@code CheepCheepMoveMFlag}
     *               （asm:8246-8248）；测试里传 0 即「先向上」
     */
    public CheepCheep(int worldX, int spawnY, Kind kind, int lfsr) {
        if (kind == Kind.FLYING) {
            throw new IllegalArgumentException("飞青鱼要用 flying(...)：坐标与速度都得现算");
        }
        this.kind = kind;
        this.x = worldX;
        this.y8 = spawnY << 8;
        this.origY8 = y8;
        this.moveFlag = lfsr & MOVE_FLAG_BIT;
        this.vx = kind.vx;
    }

    /** 游泳形态的便捷构造：{@code CheepCheepMoveMFlag} 置 0（先向上）。 */
    public CheepCheep(int worldX, int spawnY, Kind kind) {
        this(worldX, spawnY, kind, 0);
    }

    /** 飞鱼构造（包内可见：{@code SelfTest} 直接给定初速，绕过 LSFR 与玩家坐标）。 */
    CheepCheep(int worldX, int spawnY, int vx) {
        this.kind = Kind.FLYING;
        this.x = worldX;
        this.y8 = spawnY << 8;
        this.origY8 = y8;
        this.vx = vx;
        this.ySpeed = FLY_Y_SPEED_INIT;
        this.yForce = 0;
    }

    /**
     * 生成一条飞青鱼，照 asm:8420-8502 {@code InitFlyingCheepCheep}。
     *
     * <p><b>节流归调用方</b>：原版前两步——{@code FrenzyEnemyTimer} 未归零就直接返回
     * （asm:8421-8422）、归零时按 {@code FlyCCTimerData} 回填（asm:8424-8428）——属于
     * 疯狂子系统，见 {@link Frenzy#poll}；本节只做 asm:8430-8502 的对象初始化。
     *
     * <p>槽位号（原版 {@code x}，0-4）在本工程用「屏幕附近还活着的敌人个数」顶替，
     * 见 {@link Frenzy#slotsInUse}：本作没有出屏回收，拿 {@code enemies.size()}
     * 当槽位号会让 8-4 这种场上长期挂着十几只敌人的关卡永远投不出飞鱼
     * （asm:8433-8435 {@code cpx $00 / bcs} 要求槽位号 &lt; 3）。
     * 同一个数还兼作取 LSFR 的下标，这也是本作其它敌人取 LSFR 的既有口径。
     *
     * @return 新鱼；槽位号已到上限（≥ {@link #FLY_MAX_ONSCREEN}）时返回 {@code null}
     */
    public static CheepCheep flying(World w) {
        int slot = Frenzy.slotsInUse(w);
        if (slot >= FLY_MAX_ONSCREEN) {
            return null;
        }
        int r1 = w.pseudoRandomByte(slot);
        int r2 = w.pseudoRandomByte(slot + 1);
        int r3 = w.pseudoRandomByte(slot + 2);

        // asm:8442-8462：先按玩家横速定档（0 / 4 / 8），加 LSFR 低 2 位后查速度表。
        // asm:8446 是**无符号**比较（bcc），所以玩家向左的高速（负值补码 ≥ $19）同样进 8 档。
        int playerVx = w.player.vx;
        int base = 0;
        if (playerVx != 0) {
            base = ((playerVx & 0xff) >= FLY_FAST_PLAYER_SPEED) ? 8 : 4;
        }
        int speedIdx = base + (r1 & 0x03);
        int speed = FLY_X_SPEED_DATA[speedIdx % FLY_X_SPEED_DATA.length];

        // asm:8453-8458：$00 先存上面那个偏移；第二字节低 2 位非零时改存第三字节低半字节。
        int posOff = ((r2 & 0x03) != 0) ? (r3 & 0x0f) : speedIdx;
        posOff &= 0x0f;

        // asm:8467-8496：d1 置位时出生点取玩家坐标**加**偏移，否则取减；
        // 同样在 d1 置位且玩家没在动时把速度取反（asm:8473-8479 的 inc MovingDir）。
        boolean d1 = (posOff & 0x02) != 0;
        if (d1 && playerVx == 0) {
            speed = -speed;
        }
        int px = Fixed.px(w.player.x);
        int spawnPx = d1 ? px + FLY_X_POS_DATA[posOff] : px - FLY_X_POS_DATA[posOff];
        return new CheepCheep(spawnPx * Fixed.PIXEL, FLY_SPAWN_Y, speed);
    }

    /** 形态。 */
    public Kind kind() { return kind; }

    @Override public int id() { return kind.id; }
    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vyFixed() >> 4; }
    @Override public int timer() { return 0; }   // 青鱼没有状态计时器（原版只有 MoveMFlag 与力累加器）
    @Override public boolean alive() { return alive; }
    @Override public int boxWidth() { return BOX_RIGHT - BOX_LEFT; }
    @Override public int boxHeight() { return BOX_BOTTOM - BOX_TOP; }

    /** 当前垂直速度（16 单位/像素/帧）。 */
    private int vyFixed() {
        if (kind != Kind.FLYING) {
            return moveFlag >= MOVE_FLAG_DOWN ? SWIM_Y_STEP : -SWIM_Y_STEP;
        }
        return (ySpeed << 8) + yForce;
    }

    /**
     * 判定盒贴着精灵内部 (3,14)-(13,20)，不是从左上角起的 10×6。
     *
     * <p>{@code boxWidth/Height} 表达不了这个偏移，所以直接覆写判交。
     */
    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        int ox = Fixed.px(x);
        int oy = y8 >> 8;
        return pRight > ox + BOX_LEFT && pLeft < ox + BOX_RIGHT
                && pBottom > oy + BOX_TOP && pTop < oy + BOX_BOTTOM;
    }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        if (kind == Kind.FLYING) {
            stepFlying(w);
        } else {
            stepSwimming(w);
        }
        recycleWhenOffscreen(w);
    }

    /** asm:9596-9662：恒定左移 +（槽位 ≥2 时）上下摆动。 */
    private void stepSwimming(World w) {
        moveHorizontally(-kind.xMove);

        if (slotIndexOf(w) < 2) {
            return;                             // asm:9620：前两个槽位不摆动
        }
        y8 += vyFixed();
        // asm:9647-9662：与出生点相差 15px 就掉头。
        int diffPx = (y8 - origY8) >> 8;
        if (diffPx >= SWIM_RANGE_PX) {
            moveFlag = 0;                       // 已经在下方 → 改成向上
        } else if (diffPx <= -SWIM_RANGE_PX) {
            moveFlag = MOVE_FLAG_DOWN;          // 已经在上面 → 改成向下
        }
    }

    /** asm:9923-9960：水平推进 + 重力 + 限速。 */
    private void stepFlying(World w) {
        moveHorizontally(vx << 4);
        // asm:7710-7717：位置先用当前速度推进（整数部分 + 小数累加器的进位）。
        y8 += (ySpeed << 8) + yForce;

        // asm:7721-7727：小数累加器加重力，溢出则整数速度 +1px。
        yForce += FLY_GRAVITY;
        if (yForce > 0xff) {
            yForce &= 0xff;
            ySpeed++;
        }
        // asm:7728-7736：限速（只限下降方向；上升方向的钳位在原版因 $07=0 被跳过）。
        if (ySpeed >= FLY_MAX_SPEED && yForce >= 0x80) {
            ySpeed = FLY_MAX_SPEED;
            yForce = 0;
        }
    }

    /**
     * 8.8 小数累加器推进横向位置，照 asm:9608-9617 的「减 force、借位落到 X」。
     *
     * <p>必须留着累加器而不是直接用速度：原版第一帧就会因借位把 X 挪一格，
     * 只按速度平移会差 1-3 帧相位。
     */
    private void moveHorizontally(int delta88) {
        xForce += delta88;
        while (xForce < 0) {
            xForce += 0x100;
            x -= Fixed.PIXEL;
        }
        while (xForce >= 0x100) {
            xForce -= 0x100;
            x += Fixed.PIXEL;
        }
    }

    /**
     * 离屏回收。原版靠 {@code EnemyOffscrBitsMasked} 把出屏对象标成可复用槽位，
     * 本作没有槽位数组，留在列表里会让青鱼一路漂到关卡左边界之外。
     */
    private void recycleWhenOffscreen(World w) {
        if ((y8 >> 8) > KILL_Y) {
            alive = false;
            return;
        }
        if (Fixed.px(x) < w.camera.leftBound() - KILL_X_BEHIND) {
            alive = false;
        }
    }

    /** 本对象在敌人列表里的序号（原版槽位号的近似）；不在列表里时按「会摆动」处理。 */
    private int slotIndexOf(World w) {
        int n = 0;
        for (Enemy e : w.enemies) {
            if (e == this) {
                return n;
            }
            n++;
        }
        return 2;
    }

    /** 被踩：踩踏音，直接消失（青鱼不留壳、无压扁帧）。 */
    @Override
    public void stomp(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
    }

    /** 火球/壳撞：击碎音。 */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
    }
}
