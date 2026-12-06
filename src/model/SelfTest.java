package model;

/**
 * 无头自测入口（对应 02-architecture.md §7「单元层」）。
 *
 * <p>用法：{@code ./run.sh --test}，退出码 0 表示全绿。
 *
 * <p>当前只覆盖 P0 阶段可验证的部分：定点数位运算、帧循环计数。
 * 物理/敌人/关卡相关断言必须等 ROM 核准数值后再加——
 * 没有 ROM 就断言具体数值等于编造（需求 R7.3）。
 */
public final class SelfTest {

    private SelfTest() {}

    public static void main(String[] args) {
        Asserts.resetCounters();

        fixedRepresentation();
        fixedNegativeRounding();
        fixedRoundPx();
        tuningGuard();
        inputEdges();
        frameOrder();
        frameClock();
        horizontalPhysics();
        verticalPhysics();
        tileCollision();
        cameraFollow();
        areaDecode11();
        areaScenery();
        enemyStream11();
        levelAddressing();
        levelLoading();
        flagpole();
        castleVictoryMode();
        timerFreeze();
        injuryInvincibility();
        stompIgnoresVerticalOffset();
        stompChainScoring();
        underwaterFlag();
        blooper();
        hammerBro();
        kickedShellScoring();
        flagpoleGrabFreezesTimer();
        deathLifecycle();
        gameOverAndLives();
        sideCollisionTimerExpires();
        respawnRestoresAreaMusic();
        powerUpItems();
        flagRaiseAndNextArea();
        brickShatterAndBump();
        coinTilePickup();
        coinTileAllLevels();
        fireballThrowing();
        koopaVariants();
        paratroopaVariants();
        podoboo();
        piranhaPlants();
        bowser();
        enemyCoverage();

        System.exit(Asserts.summary());
    }

    /** 1 像素 = 16 亚像素 的拆分与合成必须互逆。 */
    private static void fixedRepresentation() {
        System.out.println("[Fixed] 表示与合成");
        Asserts.eq("of(0,0)=0", Fixed.of(0, 0), 0);
        Asserts.eq("of(1,0)=16", Fixed.of(1, 0), 16);
        Asserts.eq("of(1,8)=24", Fixed.of(1, 8), 24);
        Asserts.eq("of(2,15)=47", Fixed.of(2, 15), 47);

        Asserts.eq("px(24)=1", Fixed.px(24), 1);
        Asserts.eq("sub(24)=8", Fixed.sub(24), 8);
        Asserts.eq("px(47)=2", Fixed.px(47), 2);
        Asserts.eq("sub(47)=15", Fixed.sub(47), 15);

        // 别名与主名必须一致（两文档命名分歧的兜底）
        Asserts.eq("pixel==px", Fixed.pixel(-13), Fixed.px(-13));
        Asserts.eq("subpixel==sub", Fixed.subpixel(-13), Fixed.sub(-13));

        // 亚像素越界只保留低 4 位
        Asserts.eq("of(0,16)=0（截断低4位）", Fixed.of(0, 16), 0);
        Asserts.eq("of(0,17)=1（截断低4位）", Fixed.of(0, 17), 1);
    }

    /**
     * 负数必须靠算术右移向下取整。
     * 这一条是「不能用 double、不能用 / 」的直接证据。
     */
    private static void fixedNegativeRounding() {
        System.out.println("[Fixed] 负数舍入");

        Asserts.eq("px(-1)=-1（向下取整）", Fixed.px(-1), -1);
        Asserts.eq("sub(-1)=15", Fixed.sub(-1), 15);
        Asserts.eq("px(-16)=-1", Fixed.px(-16), -1);
        Asserts.eq("sub(-16)=0", Fixed.sub(-16), 0);
        Asserts.eq("px(-17)=-2", Fixed.px(-17), -2);
        Asserts.eq("sub(-17)=15", Fixed.sub(-17), 15);

        // 关键：-1/16 用 / 得 0，用 >> 得 -1。必须与 >> 一致。
        Asserts.that("-1 >> 4 == -1 而非 -1/16==0",
                (-1 >> 4) == -1 && (-1 / 16) == 0,
                "移位与除法的差异应存在：(-1>>4)=" + (-1 >> 4) + " (-1/16)=" + (-1 / 16));

        // 合成/拆分互逆（负数也成立）
        for (int p = -3; p <= 3; p++) {
            for (int s = 0; s < 16; s++) {
                int f = Fixed.of(p, s);
                Asserts.that("of 互逆 px=" + p + " sub=" + s,
                        Fixed.px(f) == p && Fixed.sub(f) == s,
                        "f=" + f + " px=" + Fixed.px(f) + " sub=" + Fixed.sub(f));
            }
        }
    }

    /** 就近取整必须正负对称。 */
    private static void fixedRoundPx() {
        System.out.println("[Fixed] 就近取整");
        Asserts.eq("round(0)=0", Fixed.roundPx(Fixed.of(0, 0)), 0);
        Asserts.eq("round(0.4375)=0", Fixed.roundPx(Fixed.of(0, 7)), 0);
        Asserts.eq("round(0.5)=1", Fixed.roundPx(Fixed.of(0, 8)), 1);
        Asserts.eq("round(1.4375)=1", Fixed.roundPx(Fixed.of(1, 7)), 1);
        Asserts.eq("round(1.5)=2", Fixed.roundPx(Fixed.of(1, 8)), 2);

        // 负数对称性
        Asserts.eq("round(-0.4375)=0", Fixed.roundPx(Fixed.of(-1, 9)), 0);
        Asserts.eq("round(-0.5)=-1", Fixed.roundPx(Fixed.of(-1, 8)), -1);
        Asserts.eq("round(-1.5)=-2", Fixed.roundPx(Fixed.of(-2, 8)), -2);
    }

    /**
     * Tuning：物理常量必须与反汇编逐字节一致；资源仍被拦在门外。
     * 这些断言是「完全一致」的第一道防线——常量抄错一位数字，
     * 后面的逐帧 diff 会全部作废，所以在此直接钉死。
     */
    private static void tuningGuard() {
        System.out.println("[Tuning] 物理常量 vs 反汇编");
        tuningHorizontal();
        tuningVertical();
        tuningCollision();
        tuningGuards();
    }

    /** 水平物理表（smbdis.asm:6027-6036）。 */
    private static void tuningHorizontal() {
        Asserts.that("PHYSICS_READY 已放行", Tuning.PHYSICS_READY, "应为 true");
        Asserts.that("ROM_ASSETS_APPROVED 仍为 false（CHR 位图只能来自 ROM）",
                !Tuning.ROM_ASSETS_APPROVED,
                "仓库不分发版权像素，无 ROM 不应放行资源");

        Asserts.eq("X 亚像素 1px=16 单位（4.4 定点）", Tuning.X_SUBPIXEL, 16);

        int[] maxLeft = Tuning.MAX_LEFT_SPEED;
        Asserts.eq("MaxLeftXSpdData 长度 3", maxLeft.length, 3);
        Asserts.eq("MaxLeft[0] = $d8 = -40", maxLeft[0], -40);
        Asserts.eq("MaxLeft[1] = $e8 = -24", maxLeft[1], -24);
        Asserts.eq("MaxLeft[2] = $f0 = -16", maxLeft[2], -16);

        int[] maxRight = Tuning.MAX_RIGHT_SPEED;
        Asserts.eq("MaxRightXSpdData 长度 4", maxRight.length, 4);
        Asserts.eq("MaxRight[0] = $28 = 40", maxRight[0], 40);
        Asserts.eq("MaxRight[1] = $18 = 24", maxRight[1], 24);
        Asserts.eq("MaxRight[2] = $10 = 16", maxRight[2], 16);
        Asserts.eq("MaxRight[3] = $0c = 12", maxRight[3], 12);

        int[] friction = Tuning.FRICTION_DATA;
        Asserts.eq("FrictionData 长度 3", friction.length, 3);
        // 无符号 8 位，直接做 16 位加数；按有符号读成 -28/-104/-48 是误读
        Asserts.eq("Friction[0] = $e4 = 228（跑步）", friction[0], 0xe4);
        Asserts.eq("Friction[1] = $98 = 152（走路）", friction[1], 0x98);
        Asserts.eq("Friction[2] = $d0 = 208（减速）", friction[2], 0xd0);

        Asserts.eq("跑动计时器 = $0a", Tuning.RUN_TIMER, 0x0a);
        Asserts.eq("跑动速度阈值 = $21", Tuning.RUN_SPEED_THRESHOLD, 0x21);
    }

    /** 垂直物理表（smbdis.asm:6015-6024）与跳跃档位（:6090-6107）。 */
    private static void tuningVertical() {
        Asserts.eq("Y 亚像素 1px=256 单位（8.8 定点）", Tuning.Y_SUBPIXEL, 256);
        Asserts.eq("最大下落速度 = $04", Tuning.MAX_FALL_SPEED, 4);

        int[] jump = Tuning.JUMP_M_FORCE;
        Asserts.eq("JumpMForceData 长度 7", jump.length, 7);
        Asserts.eq("JumpMForce[0] = $20", jump[0], 0x20);
        Asserts.eq("JumpMForce[1] = $20", jump[1], 0x20);
        Asserts.eq("JumpMForce[2] = $1e", jump[2], 0x1e);
        Asserts.eq("JumpMForce[3] = $28", jump[3], 0x28);
        Asserts.eq("JumpMForce[4] = $28", jump[4], 0x28);
        Asserts.eq("JumpMForce[5] = $0d（游泳）", jump[5], 0x0d);
        Asserts.eq("JumpMForce[6] = $04（漩涡）", jump[6], 0x04);

        int[] fall = Tuning.FALL_M_FORCE;
        Asserts.eq("FallMForceData 长度 7", fall.length, 7);
        Asserts.eq("FallMForce[0] = $70", fall[0], 0x70);
        Asserts.eq("FallMForce[2] = $60", fall[2], 0x60);
        Asserts.eq("FallMForce[3] = $90", fall[3], 0x90);
        Asserts.eq("FallMForce[5] = $0a（游泳）", fall[5], 0x0a);
        Asserts.eq("FallMForce[6] = $09（漩涡）", fall[6], 0x09);

        int[] ySpd = Tuning.PLAYER_Y_SPD;
        Asserts.eq("PlayerYSpdData 长度 7", ySpd.length, 7);
        Asserts.eq("PlayerYSpd[0] = $fc = -4", ySpd[0], -4);
        Asserts.eq("PlayerYSpd[3] = $fb = -5", ySpd[3], -5);
        Asserts.eq("PlayerYSpd[5] = $fe = -2（游泳）", ySpd[5], -2);
        Asserts.eq("PlayerYSpd[6] = $ff = -1（漩涡）", ySpd[6], -1);

        int[] init = Tuning.INIT_M_FORCE;
        Asserts.eq("InitMForceData 长度 7", init.length, 7);
        Asserts.eq("InitMForce[0] = $00", init[0], 0x00);
        Asserts.eq("InitMForce[5] = $80（只有游泳非零）", init[5], 0x80);

        int[] br = Tuning.JUMP_SPEED_BRACKETS;
        Asserts.eq("跳跃档位阈值 4 个", br.length, 4);
        Asserts.eq("档位[0] = $09", br[0], 0x09);
        Asserts.eq("档位[1] = $10", br[1], 0x10);
        Asserts.eq("档位[2] = $19", br[2], 0x19);
        Asserts.eq("档位[3] = $1c", br[3], 0x1c);

        Asserts.eq("跳跃计时器 = $20", Tuning.JUMP_TIMER, 0x20);
        Asserts.eq("松手即转下落 = $01（DiffToHaltJump）",
                Tuning.DIFF_TO_HALT_JUMP, 1);
        Asserts.eq("水面顶起力 = $18", Tuning.WATER_UP_FORCE, 0x18);
        Asserts.eq("攀爬垂直力 = $28", Tuning.CLIMB_VERTICAL_FORCE, 0x28);
    }

    /** 碰撞盒与块缓冲（smbdis.asm:12767 BoundBoxCtrlData）。 */
    private static void tuningCollision() {
        // 逐字节核对 BoundBoxCtrlData 的前三行（asm:12768-12770），
        // 不依赖「哪一行属于哪个形态」这一尚未确证的映射。
        Asserts.eq("ctrl $00 行 left", Tuning.BBOX_CTRL_0[0], 2);
        Asserts.eq("ctrl $00 行 top", Tuning.BBOX_CTRL_0[1], 8);
        Asserts.eq("ctrl $00 行 right", Tuning.BBOX_CTRL_0[2], 14);
        Asserts.eq("ctrl $00 行 bottom", Tuning.BBOX_CTRL_0[3], 32);

        Asserts.eq("ctrl $01 行 left", Tuning.BBOX_CTRL_1[0], 3);
        Asserts.eq("ctrl $01 行 top", Tuning.BBOX_CTRL_1[1], 20);
        Asserts.eq("ctrl $01 行 right", Tuning.BBOX_CTRL_1[2], 13);
        Asserts.eq("ctrl $01 行 bottom", Tuning.BBOX_CTRL_1[3], 32);

        Asserts.eq("ctrl $02 行 left", Tuning.BBOX_CTRL_2[0], 2);
        Asserts.eq("ctrl $02 行 top", Tuning.BBOX_CTRL_2[1], 20);
        Asserts.eq("ctrl $02 行 right", Tuning.BBOX_CTRL_2[2], 14);
        Asserts.eq("ctrl $02 行 bottom", Tuning.BBOX_CTRL_2[3], 32);

        // bboxRow 必须与三行数据一一对应，越界不许静默兜底
        Asserts.that("bboxRow(0) 返回第 0 行", Tuning.bboxRow(0) == Tuning.BBOX_CTRL_0, "");
        Asserts.that("bboxRow(1) 返回第 1 行", Tuning.bboxRow(1) == Tuning.BBOX_CTRL_1, "");
        Asserts.that("bboxRow(2) 返回第 2 行", Tuning.bboxRow(2) == Tuning.BBOX_CTRL_2, "");
        boolean threw = false;
        try {
            Tuning.bboxRow(3);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        Asserts.that("bboxRow(3) 抛 IllegalArgumentException", threw, "越界被静默接受了");

        Asserts.eq("PlayerBGUpperExtent[大] = $20", Tuning.PLAYER_BG_UPPER_EXTENT[0], 0x20);
        Asserts.eq("PlayerBGUpperExtent[小] = $10", Tuning.PLAYER_BG_UPPER_EXTENT[1], 0x10);

        int[] adder = Tuning.BLOCK_BUFFER_ADDER;
        Asserts.eq("BlockBufferAdderData 长度 3", adder.length, 3);
        Asserts.eq("Adder[1] = $07", adder[1], 0x07);
        Asserts.eq("Adder[2] = $0e", adder[2], 0x0e);
    }

    /** 两道放行开关必须各自独立生效。 */
    private static void tuningGuards() {
        Tuning.requireApproved();  // 物理已核准，不应抛

        boolean threw = false;
        try {
            Tuning.requireAssets();
        } catch (IllegalStateException e) {
            threw = true;
        }
        Asserts.that("requireAssets() 无 ROM 时必须抛异常", threw,
                "资源未就绪却放行了，会让渲染画出假图块");
    }

    /** 输入的「按下沿」必须与上一帧比较后得出。 */
    private static void inputEdges() {
        System.out.println("[Input] 按下沿");

        Input none = Input.NONE;
        Asserts.eq("空输入 horizontalSign=0", none.horizontalSign(), 0);

        Input jumpHeld = new Input(false, false, false, false, false, true);
        Asserts.that("首次按下跳跃 -> 有沿",
                jumpHeld.edge(none).jump, "应检测到按下沿");
        Asserts.that("连续按住第二帧 -> 无沿",
                !jumpHeld.edge(jumpHeld).jump, "按住不应重复触沿");

        Input rightHeld = new Input(false, true, false, false, false, false);
        Asserts.eq("右移 horizontalSign=1", rightHeld.horizontalSign(), 1);
        Input leftHeld = new Input(true, false, false, false, false, false);
        Asserts.eq("左移 horizontalSign=-1", leftHeld.horizontalSign(), -1);

        // 左右同按：右侧优先（文档待确认项，此处锁定当前约定）
        Input both = new Input(true, true, false, false, false, false);
        Asserts.eq("左右同按右侧优先", both.horizontalSign(), 1);

        // prev 为 null 时应按 NONE 处理，不抛 NPE
        boolean ok = true;
        try {
            new Input(false, false, false, false, false, true).edge(null);
        } catch (NullPointerException e) {
            ok = false;
        }
        Asserts.that("edge(null) 不抛 NPE", ok, "prev=null 应视作 NONE");
    }

    /** 记录步骤调用顺序的 World 子类，用来验证帧循环顺序本身。 */
    private static final class OrderWorld extends World {
        final java.util.List<String> order = new java.util.ArrayList<>();

        OrderWorld(Level level) {
            super(level);
        }

        @Override protected void stepInput(Input in) { order.add("input"); super.stepInput(in); }
        @Override protected void stepTimers() { order.add("timers"); }
        @Override protected void stepInjuryBlink() { order.add("injuryBlink"); }
        @Override protected void stepPlayer() { order.add("player"); }
        @Override protected void stepCamera() { order.add("camera"); }
        @Override protected void stepScroll() { order.add("scroll"); }
        @Override protected void stepEnemies() { order.add("enemies"); }
        @Override protected void stepEnemyCollision() { order.add("enemyCollision"); }
        @Override protected void stepItems() { order.add("items"); }
        @Override protected void stepEntityCollision() { order.add("entityCollision"); }
        @Override protected void stepEvents() { order.add("events"); }
        @Override protected void stepLevelExit() { order.add("exit"); }
        @Override protected void stepTimer() { order.add("timer"); }
        @Override protected void stepFrameCount() { order.add("frameCount"); super.stepFrameCount(); }
    }

    private static Level emptyLevel() {
        return new Level(1, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                0, java.util.List.<byte[]>of(), new TileMap(16, 16));
    }

    /**
     * 帧循环顺序必须与 02-architecture.md §3 完全一致，且敌人碰撞隔帧生效。
     * 顺序错了会让边界帧行为分叉，这正是差分测试最先抓到的偏差。
     */
    private static void frameOrder() {
        System.out.println("[World] 帧循环顺序");

        OrderWorld w = new OrderWorld(emptyLevel());
        w.step(Input.NONE);
        Asserts.eq("第 0 帧帧计数=1", w.frame(), 1);
        Asserts.eq("第 0 帧步骤顺序",
                String.join(">", w.order),
                "input>timers>injuryBlink>player>camera>scroll>enemies>enemyCollision>"
                        + "items>entityCollision>events>exit>timer>frameCount");

        w.order.clear();
        w.step(Input.NONE);
        Asserts.eq("第 1 帧帧计数=2", w.frame(), 2);
        Asserts.eq("第 1 帧步骤顺序（无敌人碰撞）",
                String.join(">", w.order),
                "input>timers>injuryBlink>player>camera>scroll>enemies>"
                        + "items>entityCollision>events>exit>timer>frameCount");

        // 旗杆先于计时器（asm:5334 FlagpoleRoutine 在 5335 RunGameTimer 之前），Bug9 回归。
        int iExit = w.order.indexOf("exit");
        int iTimer = w.order.indexOf("timer");
        Asserts.that("通关判定排在关卡计时之前", iExit >= 0 && iTimer > iExit,
                "exit=" + iExit + " timer=" + iTimer);

        // 隔帧规律：偶数帧判定，奇数帧跳过
        Asserts.that("frame=0 判定敌人碰撞", World.enemyCollisionOnFrame(0),
                "偶数帧应判定");
        Asserts.that("frame=1 跳过敌人碰撞", !World.enemyCollisionOnFrame(1),
                "奇数帧应跳过");
        Asserts.that("frame=2 判定敌人碰撞", World.enemyCollisionOnFrame(2),
                "偶数帧应判定");

        // 物理与碰撞都已实现：真实 World 必须能连续推进，且状态真的在变。
        // 这条原先断言「必须抛异常」（P0 阶段的桩防线），现在反过来证明能跑；
        // 不能删掉——留着它才能拦住「某天又把某个步骤改回桩却不自知」。
        World real = new World(emptyLevel());
        boolean threw = false;
        try {
            for (int i = 0; i < 5; i++) {
                real.step(Input.NONE);
            }
        } catch (IllegalStateException | UnsupportedOperationException e) {
            threw = true;
        }
        Asserts.that("真实 World.step 连续 5 帧不再抛异常", !threw,
                "仍有步骤是桩，异常类型见上");
        Asserts.eq("真实 World 帧计数如实增长", real.frame(), 5);
        Asserts.that("空地图上玩家受重力真的下落", real.player.y > 0,
                "y(定点)=" + real.player.y + "，说明垂直物理没接进帧循环");
    }

    /**
     * 补帧累加器：逻辑步长必须与刷新率无关。
     * 这是 02-architecture.md §3 的核心保证，纯整数运算即可精确验证。
     */
    private static void frameClock() {
        System.out.println("[FrameClock] 固定步长补帧");

        long step = FrameClock.STEP_NANOS;
        Asserts.eq("STEP_NANOS ≈ 1/60 秒", step, 16_666_666L);

        // 整一步 → 走 1 帧
        FrameClock c1 = new FrameClock();
        Asserts.eq("整 1 步 → 1 帧", c1.advance(step), 1);
        Asserts.eq("整 1 步后无余量", c1.pendingNanos(), 0);

        // 不足一步 → 不走，且余量保留
        FrameClock c2 = new FrameClock();
        Asserts.eq("半步 → 0 帧", c2.advance(step / 2), 0);
        Asserts.eq("半步余量保留", c2.pendingNanos(), step / 2);

        // 连续两次半步 → 第二次凑满，走 1 帧（这是 120Hz 能对齐的关键）
        Asserts.eq("再半步 → 1 帧", c2.advance(step / 2), 1);

        // 60Hz 与 120Hz 跑同样时长，逻辑总步数必须相同
        int total60 = runFor(c1, 60, step);
        FrameClock c120 = new FrameClock();
        int total120 = runFor(c120, 120, step / 2);
        Asserts.that("60Hz 与 120Hz 一秒内逻辑步数相同",
                total60 == total120,
                "60Hz=" + total60 + " 120Hz=" + total120);

        // 144Hz 同样对齐（每帧步长非整数倍，最易出偏差）
        FrameClock c144 = new FrameClock();
        int total144 = runFor(c144, 144, 1_000_000_000L / 144);
        Asserts.that("60Hz 与 144Hz 一秒内逻辑步数差不超过 1",
                Math.abs(total60 - total144) <= 1,
                "60Hz=" + total60 + " 144Hz=" + total144);

        // 单次巨量延时必须有上限，不能一次补几百帧（防死亡螺旋）
        FrameClock c3 = new FrameClock();
        int burst = c3.advance(step * 1000);
        Asserts.eq("巨量延时被限制在 MAX_STEPS_PER_CALL",
                burst, FrameClock.MAX_STEPS_PER_CALL);
        Asserts.eq("触顶后积压被丢弃", c3.pendingNanos(), 0);
    }

    /**
     * 水平物理（smbdis.asm 6027-6036 / 6119-6272 / 7541-7588）。
     *
     * <p>断言的期望值都可由表值与加速度<b>手算</b>出来，不是抄来的经验值，
     * 每条上方写明算术过程，便于回查。
     */
    private static void horizontalPhysics() {
        System.out.println("[Player] 水平物理（MaxLeftXSpdData/MaxRightXSpdData/FrictionData）");

        final Input RIGHT = new Input(false, true, false, false, false, false);
        final Input RIGHT_B = new Input(false, true, false, false, true, false);
        final Input LEFT = new Input(true, false, false, false, false, false);

        // ---- 1) 走路上限 24，加速度 152/帧 ----
        // 24*256=6144；6144/152≈40.4 帧 → 60 帧必然到顶。
        Player p = grounded();
        Asserts.eq("起步首帧只进亚分数，不产生整像素位移", p.x, 0);
        p.updateHorizontal(RIGHT);
        Asserts.eq("首帧速度仍为 0", p.vx, 0);
        Asserts.eq("首帧亚分数 = FRICTION_DATA[1] = 152", p.xMoveForce, 152);

        for (int i = 0; i < 60; i++) {
            p.updateHorizontal(RIGHT);
        }
        Asserts.eq("走路满速 = MaxRightXSpdData[1] = 24", p.vx, 24);
        Asserts.eq("走路 |速度| 同上", p.xSpeedAbs, 24);
        Asserts.eq("走路动画计时 = PlayerAnimTmrData[1] = 4", p.animTimerSet, 4);
        Asserts.eq("按住右 → MovingDir=1", p.movingDir, 1);
        Asserts.eq("按住右 → facingDir=1", p.facingDir, 1);
        Asserts.eq("渲染朝向 +1", p.facing, 1);

        // ---- 2) 满速位移速率：vx=24 → $00=1，$01=(24&$0f)<<4=128 ----
        // 300 帧 xSubPixel 累计 300*128=38400，38400/256=150 次进位；
        // 位移 = 300*1 + 150 = 450 像素。
        int x0 = p.x;
        for (int i = 0; i < 300; i++) {
            p.updateHorizontal(RIGHT);
        }
        Asserts.eq("满速行走 300 帧位移 450 像素（1.5/帧）",
                p.x - x0, 450 * Tuning.X_SUBPIXEL);

        // ---- 3) 跑步上限 40 ----
        // 40*256=10240；10240/228≈44.9 帧。
        Player r = grounded();
        for (int i = 0; i < 80; i++) {
            r.updateHorizontal(RIGHT_B);
        }
        Asserts.eq("跑步满速 = MaxRightXSpdData[0] = 40", r.vx, 40);
        Asserts.eq("跑步动画计时 = PlayerAnimTmrData[0] = 2", r.animTimerSet, 2);
        Asserts.eq("按 B → RunningTimer 保持 10", r.runningTimer, Tuning.RUN_TIMER);

        // vx=40 → $00=2，$01=(40&$0f)<<4=128 → 300 帧 = 300*2+150 = 750 像素
        int rx0 = r.x;
        for (int i = 0; i < 300; i++) {
            r.updateHorizontal(RIGHT_B);
        }
        Asserts.eq("满速跑 300 帧位移 750 像素（2.5/帧）",
                r.x - rx0, 750 * Tuning.X_SUBPIXEL);

        // ---- 4) 松手减速：每帧 152，40 帧后落到 0 并停住 ----
        // 24*256=6144，6144-40*152=64>0 → vx 归 0，此后 beq SetAbsSpd 不再变化。
        Player s = grounded();
        for (int i = 0; i < 60; i++) {
            s.updateHorizontal(RIGHT);
        }
        for (int i = 0; i < 60; i++) {
            s.updateHorizontal(Input.NONE);
        }
        Asserts.eq("松手后速度归零", s.vx, 0);
        Asserts.eq("松手后 |速度| 归零", s.xSpeedAbs, 0);
        int sx = s.x;
        for (int i = 0; i < 60; i++) {
            s.updateHorizontal(Input.NONE);
        }
        Asserts.eq("零速后不再漂移（不会反向加速）", s.x, sx);

        // ---- 5) 低速反向键瞬间掉头 + 清零（ProcSkid 分支）----
        // abs=8 < SKID_CANCEL_SPEED=11 → movingDir 被置成 facingDir 且速度清零，
        // 随后按左键施加 152，16 位结果 -152 → 高字节 -1。
        Player k = grounded();
        k.vx = 8;
        k.facingDir = 1;
        k.movingDir = 1;
        k.updateHorizontal(LEFT);
        Asserts.eq("低速反向键：当帧速度 = -1", k.vx, -1);
        Asserts.eq("低速反向键：facingDir 改左(2)", k.facingDir, 2);
        Asserts.eq("低速反向键：MovingDir 按新速度改左(2)", k.movingDir, 2);
        Asserts.eq("渲染朝向 -1", k.facing, -1);

        // ---- 6) 顶墙按方向键不加速 ----
        // ImposeFriction 入口 and Player_CollisionBits：右侧被挡（bit0=0）→ 视为无输入。
        Player w = grounded();
        w.collisionBits = Tuning.COLLISION_BITS_FREE & ~Tuning.PAD_RIGHT;
        for (int i = 0; i < 30; i++) {
            w.updateHorizontal(RIGHT);
        }
        Asserts.eq("右侧被挡时按右不产生速度", w.vx, 0);

        // ---- 7) 空中不施加摩擦，但速度上限照旧由 abs 决定 ----
        // Player_State≠0 且 abs<AIR_FAST_SPEED → ChkRFast（y=1,temp=1），
        // 无方向输入时 LRAir 直接跳过 ImposeFriction，速度不变。
        Player a = new Player();
        a.playerState = Player.STATE_FALL;
        a.phys = Player.Phys.FALL;
        a.movingDir = 1;
        a.facingDir = 1;
        a.vx = 10;
        int ax = a.x;
        for (int i = 0; i < 30; i++) {
            a.updateHorizontal(Input.NONE);
        }
        Asserts.eq("空中无输入时速度不变", a.vx, 10);
        Asserts.that("空中仍按速度产生位移", a.x != ax, "x 未变");

        // ---- 8) 地面下键优先：下+右 时方向位作废 ----
        // asm:5573-5582：地面按下「下」且有左右 → Left_Right_Buttons 清零。
        Player c = grounded();
        Input DOWN_RIGHT = new Input(false, true, false, true, false, false);
        for (int i = 0; i < 30; i++) {
            c.updateHorizontal(DOWN_RIGHT);
        }
        Asserts.eq("下+右：地面方向位作废，不加速", c.vx, 0);
    }

    /** 竖直起跳一次，返回最大上升高度（1/16 像素）。{@code holdA} 决定全程是否按住 A。 */
    private static int jumpApex(boolean holdA) {
        Player p = new Player();
        p.playerState = Player.STATE_GROUND;
        p.xSpeedAbs = 0;
        int y0 = p.y;

        Input press = new Input(false, false, false, false, false, true);
        p.playerPhysicsSub(press, Input.NONE);

        // 起跳帧 A 已按下；按住时后续帧 A 仍在，故 prev 也给 press。
        Input frame = holdA ? press : Input.NONE;
        int minY = p.y;
        for (int i = 0; i < 300; i++) {
            p.updateVertical(frame, frame);
            minY = Math.min(minY, p.y);
            if (p.vy >= 0 && p.y >= y0) {
                break;      // 已落回起跳点，上升阶段结束
            }
        }
        return y0 - minY;
    }

    /** 垂直物理：起跳初始化、重力积分、可变跳跃高度、终端速度。 */
    private static void verticalPhysics() {
        System.out.println("[Player] 垂直物理（JumpMForce/FallMForce，8.8 定点）");

        // ---- 1) 地面起跳初始化（水平静止 → 档位 0） ----
        Player p = new Player();
        p.playerState = Player.STATE_GROUND;
        p.xSpeedAbs = 0;
        int y0 = p.y;
        Input jump = new Input(false, false, false, false, false, true);
        p.playerPhysicsSub(jump, Input.NONE);

        Asserts.eq("起跳：Player_State 转为跳跃(1)", p.playerState, Player.STATE_JUMP);
        Asserts.eq("起跳：vy = PlayerYSpdData[0] = -4", p.vy, Tuning.PLAYER_Y_SPD[0]);
        Asserts.eq("起跳：vyFraction = InitMForceData[0] = 0", p.vyFraction, Tuning.INIT_M_FORCE[0]);
        Asserts.eq("起跳：上升力 = JumpMForceData[0]", p.verticalForce, Tuning.JUMP_M_FORCE[0]);
        Asserts.eq("起跳：下落力 = FallMForceData[0]", p.verticalForceDown, Tuning.FALL_M_FORCE[0]);
        Asserts.eq("起跳：JumpSwimTimer = $20", p.jumpSwimTimer, Tuning.JUMP_TIMER);
        Asserts.eq("起跳：位置小数清零", p.yDummy, 0);
        Asserts.eq("起跳：记录起跳点", p.jumpOriginY, y0);

        // ---- 2) 起跳后一帧：位置用加速前的 vy，重力只进小数 ----
        int yBefore = p.y;
        p.updateVertical(jump, jump);
        Asserts.eq("按住 A：首帧仍用上升力", p.verticalForce, Tuning.JUMP_M_FORCE[0]);
        Asserts.eq("按住 A：首帧上移 4 像素", yBefore - p.y, 4 * Fixed.PIXEL);
        Asserts.eq("按住 A：首帧 vy 未变（重力先进小数）", p.vy, -4);
        Asserts.eq("按住 A：首帧 vyFraction = $20", p.vyFraction, 0x20);

        // ---- 3) 按住 A 的跳跃更高（可变跳跃高度的核心结论） ----
        int heldHeight = jumpApex(true);
        int tapHeight = jumpApex(false);
        Asserts.that("按住 A 比松开 A 跳得高", heldHeight > tapHeight,
                "held=" + heldHeight + " tap=" + tapHeight);
        Asserts.that("松开 A 矮至少 8 像素", heldHeight - tapHeight > 8 * Fixed.PIXEL,
                "held=" + heldHeight + " tap=" + tapHeight);

        // ---- 4) 下落终端速度锁在 MAX_FALL_SPEED，且不越界 ----
        Player f = new Player();
        f.playerState = Player.STATE_FALL;
        f.vy = 0;
        f.vyFraction = 0;
        int maxSeen = 0;
        for (int i = 0; i < 240; i++) {
            f.updateVertical(Input.NONE, Input.NONE);
            maxSeen = Math.max(maxSeen, f.vy);
        }
        Asserts.eq("下落峰值速度 = MAX_FALL_SPEED(4)", maxSeen, Tuning.MAX_FALL_SPEED);
        Asserts.eq("下落 240 帧后仍锁在上限", f.vy, Tuning.MAX_FALL_SPEED);

        // ---- 5) 空中禁止二段跳（非游泳态） ----
        Player a = new Player();
        a.playerState = Player.STATE_JUMP;
        a.vy = -3;
        a.jumpSwimTimer = 5;
        a.swimming = false;
        a.playerPhysicsSub(jump, Input.NONE);   // A 按下沿
        Asserts.eq("空中非游泳态：按 A 不改 vy", a.vy, -3);
        Asserts.eq("空中非游泳态：状态不变", a.playerState, Player.STATE_JUMP);

        // ---- 6) 起跳档位随水平速度提升（asm:6095-6107 的比较链） ----
        int[] speeds = {0, 0x09, 0x10, 0x19, 0x1c};
        int[] expectTier = {0, 1, 2, 3, 4};
        for (int i = 0; i < speeds.length; i++) {
            Player q = new Player();
            q.playerState = Player.STATE_GROUND;
            q.xSpeedAbs = speeds[i];
            q.playerPhysicsSub(jump, Input.NONE);
            Asserts.eq("水平速度 $" + Integer.toHexString(speeds[i]) + " → 跳跃档位 " + expectTier[i],
                    q.verticalForce, Tuning.JUMP_M_FORCE[expectTier[i]]);
        }
    }

    /** 站在地上、朝右、静止的玩家。 */
    private static Player grounded() {
        Player p = new Player();
        p.playerState = Player.STATE_GROUND;
        p.phys = Player.Phys.GROUND;
        p.facingDir = 1;
        p.movingDir = 1;
        return p;
    }


    /**
     * 瓦片碰撞（smbdis.asm:11903 PlayerBGCollision）。
     *
     * <p>几何全部按探测表算死，用例里的坐标准是<b>手算</b>出来的：
     * 小 Mario 用组 0，脚部探测在 {@code Y+0x20}、侧面在 {@code Y+0x08/0x18}、
     * 头部在 {@code Y+0x04}；行号换算要减掉 {@link Tuning#STATUS_BAR_HEIGHT}。
     */
    private static void tileCollision() {
        System.out.println("[Player] 瓦片碰撞（PlayerBGCollision/ImpedePlayerMove）");

        // ---- 落地：脚部探测命中实心，且 Y 低 4 位 < 5 → LandPlyr ----
        // y=100 → 脚探 y=132 → 行 (132-32)/16=6；左脚列 (100+3)/16=6，右脚列 (100+12)/16=7
        TileMap floor = new TileMap(16, 13);
        floor.setTile(6, 6, 1, TileMap.Collision.SOLID);
        floor.setTile(7, 6, 1, TileMap.Collision.SOLID);
        Player p1 = smallPlayer(100, 100);
        p1.vy = 2;
        p1.playerState = Player.STATE_FALL;
        p1.resolveCollisions(floor);
        Asserts.eq("落地：状态转为地面", p1.playerState, Player.STATE_GROUND);
        Asserts.eq("落地：vy 清零", p1.vy, 0);
        Asserts.eq("落地：vy 小数清零", p1.vyFraction, 0);
        Asserts.eq("落地：Y 吸附到瓦片边界(=96px)", Fixed.px(p1.y), 96);
        Asserts.that("落地：记录脚部碰撞位",
                (p1.collisionBits & Player.COLLIDE_FEET) != 0, "位未置起");

        // ---- 走出平台边缘必须转为下落 ----
        // 此用例专门盯一个已修过的 bug：若「假设悬空」不放在探测之前，
        // playerState 会永远停在 GROUND，玩家就悬空滑行。
        TileMap ledge = new TileMap(16, 13);
        ledge.setTile(6, 6, 1, TileMap.Collision.SOLID);
        ledge.setTile(7, 6, 1, TileMap.Collision.SOLID);
        Player p2 = smallPlayer(140, 100);      // 脚探列 (140+3)/16=8、(140+12)/16=9，脚下无块
        p2.playerState = Player.STATE_GROUND;
        p2.vy = 2;
        p2.resolveCollisions(ledge);
        Asserts.eq("走出平台边缘：不再算地面", p2.playerState, Player.STATE_FALL);
        Asserts.that("走出平台边缘：未被吸附", Fixed.px(p2.y) == 100, "y=" + Fixed.px(p2.y));

        // ---- 撞头：正在上升且头顶实心 ----
        // 小 Mario 走组 2，头探点 = y + Y_Adder[14](18) = 123 → 行 (123-32)/16=5，列 (100+8)/16=6
        // 侧面探在行 5/6，脚探在行 6，故只放 (6,5) 一块，避免串扰
        TileMap ceiling = new TileMap(16, 13);
        ceiling.setTile(6, 5, 1, TileMap.Collision.SOLID);
        Player p3 = smallPlayer(100, 105);
        p3.vy = -2;
        p3.playerState = Player.STATE_JUMP;
        p3.resolveCollisions(ceiling);
        Asserts.eq("撞头：vy 置为 HEAD_BUMP_SPEED", p3.vy, Tuning.HEAD_BUMP_SPEED);
        Asserts.that("撞头：记录头部碰撞位",
                (p3.collisionBits & Player.COLLIDE_HEAD) != 0, "位未置起");
        Asserts.that("撞头：状态未被误降级", p3.playerState == Player.STATE_JUMP,
                "state=" + p3.playerState);

        // ---- 撞墙：侧面命中实心 → 清零速度并推回 1 像素 ----
        // 侧面探列：(100+2)/16=6、(100+13)/16=7；行 4/5 分别对应 Y+8=108、Y+24=124
        TileMap wall = new TileMap(16, 13);
        wall.setTile(7, 4, 1, TileMap.Collision.SOLID);
        wall.setTile(7, 5, 1, TileMap.Collision.SOLID);
        Player p4 = smallPlayer(100, 100);
        p4.movingDir = Player.MOVING_RIGHT;
        p4.vx = 24;
        p4.resolveCollisions(wall);
        Asserts.eq("撞墙：水平速度清零", p4.vx, 0);
        Asserts.eq("撞墙：向左推回 1 像素", Fixed.px(p4.x), 99);
        Asserts.that("撞墙：记录右侧碰撞位",
                (p4.collisionBits & Player.COLLIDE_RIGHT) != 0, "位未置起");

        // ---- 单向平台：只有下落时挡，上升时穿过 ----
        TileMap oneway = new TileMap(16, 13);
        oneway.setTile(6, 6, 1, TileMap.Collision.ONEWAY);
        oneway.setTile(7, 6, 1, TileMap.Collision.ONEWAY);
        Player p5 = smallPlayer(100, 100);
        p5.vy = -2;                              // 上升中
        p5.resolveCollisions(oneway);
        Asserts.that("单向平台：上升时穿过", p5.playerState != Player.STATE_GROUND,
                "state=" + p5.playerState);
        Player p6 = smallPlayer(100, 100);
        p6.vy = 2;                               // 下落中
        p6.resolveCollisions(oneway);
        Asserts.eq("单向平台：下落时站住", p6.playerState, Player.STATE_GROUND);

        // ---- 空地图：不该产生任何碰撞位 ----
        Player p7 = smallPlayer(100, 100);
        p7.vy = 2;
        p7.playerState = Player.STATE_FALL;
        p7.resolveCollisions(new TileMap(16, 13));
        Asserts.eq("空地图：不会落地", p7.playerState, Player.STATE_FALL);
        Asserts.eq("空地图：速度不变", p7.vy, 2);
    }

    /** 摄像机跟随与锁屏（asm:5379 ScrollHandler）。 */
    private static void cameraFollow() {
        System.out.println("[Camera] 跟随与锁屏（ScrollHandler）");

        Camera c1 = new Camera(Camera.ScrollLock.NONE);
        Player p1 = smallPlayer(40, 100);
        p1.xScroll = 3;
        c1.update(p1, null, 0);
        Asserts.eq("玩家在 80px 内不滚", c1.leftBound(), 0);

        Camera c2 = new Camera(Camera.ScrollLock.NONE);
        Player p2 = smallPlayer(100, 100);
        p2.xScroll = 3;
        c2.update(p2, null, 0);
        Asserts.eq("位移 3 递减为 2 像素", c2.leftBound(), 2);

        Camera c3 = new Camera(Camera.ScrollLock.NONE);
        Player p3 = smallPlayer(100, 100);
        p3.xScroll = 1;
        c3.update(p3, null, 0);
        Asserts.eq("位移 1 不递减", c3.leftBound(), 1);

        Camera c4 = new Camera(Camera.ScrollLock.NONE);
        Player p4 = smallPlayer(100, 100);
        p4.xScroll = -2;
        c4.update(p4, null, 0);
        Asserts.eq("向左位移不滚（永不回退）", c4.leftBound(), 0);

        Camera c5 = new Camera(Camera.ScrollLock.NONE);
        Player p5 = smallPlayer(100, 100);
        p5.xScroll = 3;
        p5.sideCollisionTimer = 5;
        c5.update(p5, null, 0);
        Asserts.eq("侧面碰撞计时器未到期不滚", c5.leftBound(), 0);

        Camera c6 = new Camera(Camera.ScrollLock.FORCED);
        Player p6 = smallPlayer(200, 100);
        p6.xScroll = 4;
        c6.update(p6, null, 0);
        Asserts.eq("FORCED 锁屏不滚", c6.leftBound(), 0);

        Camera c7 = new Camera(Camera.ScrollLock.BOUNDARY);
        Player p7 = smallPlayer(300, 100);
        p7.xScroll = 3;
        c7.setBoundaryStop(1);
        c7.update(p7, null, 0);
        Asserts.eq("BOUNDARY 停在停止点", c7.leftBound(), 1);

        Camera c8 = new Camera(Camera.ScrollLock.NONE);
        Player p8 = smallPlayer(150, 100);
        p8.xScroll = 3;
        c8.update(p8, null, 0);
        Asserts.eq("越过 112px 用原位移全速", c8.leftBound(), 3);

        // ---- 滚动锁翻转列（asm:3582-3585 ScrollLockObject）----
        // 2-2 末端 41 号对象在列 199（页 12）：相机滚到「右缘页 == 12」就锁住。
        Camera c9 = new Camera(Camera.ScrollLock.NONE, java.util.List.of(199));
        Player p9 = smallPlayer(0, 100);
        p9.xScroll = 3;
        for (int i = 0; i < 5000; i++) {
            p9.x = Fixed.of(c9.leftBound() + 150, 0);   // 玩家一直贴在屏幕右侧推
            c9.update(p9, null, i);
        }
        Asserts.eq("滚动锁：右缘页停在锁点所在页", (c9.leftBound() + 255) >>> 8, 12);
        int held = c9.leftBound();
        p9.x = Fixed.of(held + 150, 0);
        c9.update(p9, null, 0);
        Asserts.eq("滚动锁：锁住后不再滚动", c9.leftBound(), held);

        // 锁点在页 0 且尚未滚动时即锁死：翻转为「每经过一个翻一次」的奇偶语义，
        // 不是「到点即停」，所以首个翻点之后状态为锁。
        Camera c10 = new Camera(Camera.ScrollLock.NONE, java.util.List.of(8));
        Player p10 = smallPlayer(100, 100);
        p10.xScroll = 3;
        c10.update(p10, null, 0);
        Asserts.eq("滚动锁：首个翻点所在页立即锁死", c10.leftBound(), 0);

        // 没有翻转列 = 永不锁（1-1 全程无 39/40/41 对象）
        Camera c11 = new Camera(Camera.ScrollLock.NONE, java.util.List.of());
        Player p11 = smallPlayer(0, 100);
        p11.xScroll = 3;
        for (int i = 0; i < 5000; i++) {
            p11.x = Fixed.of(c11.leftBound() + 150, 0);
            c11.update(p11, null, i);
        }
        Asserts.that("无滚动锁对象：一路滚到关卡尽头也不停", c11.leftBound() > 4096, "");
    }

    /** 造一个小 Mario，像素坐标由参数给。 */
    private static Player smallPlayer(int px, int py) {
        Player p = new Player();
        p.form = Player.Form.SMALL;
        p.x = Fixed.of(px, 0);
        p.y = Fixed.of(py, 0);
        p.vx = 0;
        p.vy = 0;
        return p;
    }

    /** 让累加器跑 {@code calls} 次，每次喂 {@code nanos}，返回逻辑总步数。 */
    private static int runFor(FrameClock c, int calls, long nanos) {
        int total = 0;
        for (int i = 0; i < calls; i++) {
            total += c.advance(nanos);
        }
        return total;
    }

    /**
     * 1-1 对象流解码（{@link AreaDecoder}）。
     *
     * <p>期望值全部来自 smbdis.asm:4956 {@code L_GroundArea6} 的原始字节，
     * 并已用 {@code tools/extract_levels.py} 独立解一遍，人工比对经典 1-1 布局
     *（三个坑、六根管道高度 2/3/4/4/2/2、两组金字塔、8 级楼梯、旗杆列 198）。
     */
    private static void areaDecode11() {
        System.out.println("[AreaDecoder] 1-1 对象流解码");

        Level lv = Levels.world11();
        TileMap m = lv.tileMap();

        Asserts.eq("瓦片图列数", m.width(), 208);
        Asserts.eq("瓦片图行数", m.height(), AreaDecoder.ROWS);
        Asserts.eq("时间上限（GameTimerData 档位 1）", lv.timeLimit(), 400);
        Asserts.eq("原始对象表段数（关卡+敌人）", lv.rawObjectTable().size(), 2);

        // ---- 基础地形：overworld 地面填第 11/12 行 ----
        Asserts.eq("第 11 行地形 metatile", m.tileAt(0, 11), 0x54);
        Asserts.eq("第 12 行地形 metatile", m.tileAt(0, 12), 0x54);
        Asserts.eq("第 10 行地面以上为空（该列无背景装饰）", m.tileAt(5, 10), 0);

        // ---- 三个坑：Hole_Empty 的 length+1 语义 ----
        Asserts.eq("坑 1 首列", m.tileAt(69, 11), 0);
        Asserts.eq("坑 1 末列", m.tileAt(70, 11), 0);
        Asserts.eq("坑 1 左侧有地面", m.tileAt(68, 11), 0x54);
        Asserts.eq("坑 1 右侧有地面", m.tileAt(71, 11), 0x54);
        Asserts.eq("坑 2 三格全空", m.tileAt(86, 11) + m.tileAt(87, 11) + m.tileAt(88, 11), 0);
        Asserts.eq("坑 2 右侧有地面", m.tileAt(89, 11), 0x54);
        Asserts.eq("坑 3 两格全空", m.tileAt(153, 12) + m.tileAt(154, 12), 0);
        Asserts.eq("坑 3 右侧有地面", m.tileAt(155, 12), 0x54);

        // ---- 问号块 / 砖块 ----
        Asserts.eq("x16 问号块(金币)", m.tileAt(16, 7), 0xc0);
        Asserts.eq("x20 砖", m.tileAt(20, 7), 0x51);
        Asserts.eq("x21 问号块(蘑菇)", m.tileAt(21, 7), 0xc1);
        Asserts.eq("x24 砖（砖行 5 格：20..24）", m.tileAt(24, 7), 0x51);
        Asserts.eq("x25 砖行之外为空", m.tileAt(25, 7), 0);
        Asserts.eq("x22 高空问号块在第 3 行", m.tileAt(22, 3), 0xc0);
        Asserts.eq("x80..87 砖行 8 格", m.tileAt(87, 3), 0x51);
        Asserts.eq("x88 砖行之外为空", m.tileAt(88, 3), 0);

        // ---- 隐藏块 ----
        Asserts.eq("x64 隐藏 1-up", m.tileAt(64, 6), 0x60);

        // ---- 管道：宽 2 列，高度 2/3/4/4/2/2 ----
        Asserts.eq("x28 管道顶（装饰管）", m.tileAt(28, 9), 0x12);
        Asserts.eq("x28 管道身", m.tileAt(28, 10), 0x14);
        Asserts.eq("x28 管道上沿为空", m.tileAt(28, 8), 0);
        Asserts.eq("x29 管道第二列", m.tileAt(29, 9), 0x12);
        Asserts.eq("x30 管道只有两列宽", m.tileAt(30, 9), 0);
        Asserts.eq("x38 管道 3 格高", m.tileAt(38, 8), 0x12);
        Asserts.eq("x46 管道 4 格高", m.tileAt(46, 7), 0x12);
        Asserts.eq("x57 可进入管道顶", m.tileAt(57, 7), 0x10);
        Asserts.eq("x179 末段管道 2 格高", m.tileAt(179, 9), 0x12);

        // ---- 金字塔与楼梯（ColumnOfSolidBlocks / StaircaseObject）----
        Asserts.eq("x134 金字塔首级 1 格", m.tileAt(134, 10), 0x61);
        Asserts.eq("x134 金字塔首级上沿为空", m.tileAt(134, 9), 0);
        Asserts.eq("x137 金字塔末级 4 格", m.tileAt(137, 7), 0x61);
        Asserts.eq("x140 对侧金字塔首级 4 格", m.tileAt(140, 7), 0x61);
        Asserts.eq("x143 对侧金字塔末级 1 格", m.tileAt(143, 10), 0x61);
        Asserts.eq("x143 末级上沿为空", m.tileAt(143, 9), 0);
        Asserts.eq("x181 楼梯首级 1 格", m.tileAt(181, 10), 0x61);
        Asserts.eq("x189 楼梯末级 8 格", m.tileAt(189, 3), 0x61);
        Asserts.eq("x190 楼梯之外为空", m.tileAt(190, 3), 0);

        // ---- 旗杆 ----
        Asserts.eq("x198 旗杆顶球", m.tileAt(198, 0), 0x24);
        Asserts.eq("x198 旗杆杆身", m.tileAt(198, 9), 0x25);
        Asserts.eq("x198 旗杆底座", m.tileAt(198, 10), 0x61);
        Asserts.eq("x199 旗杆只有一列", m.tileAt(199, 0), 0);

        // ---- 城堡（CastleObject，asm:3713；对象在 col=202、b1 低半字节=6）----
        Asserts.eq("x202 城堡上沿为空（起始行 6）", m.tileAt(202, 5), 0);
        Asserts.eq("x202 首列整列为空（镜像后取表列 4 = $00）", m.tileAt(202, 6), 0);
        Asserts.eq("x203 塔顶 $45", m.tileAt(203, 6), 0x45);
        Asserts.eq("x204 塔顶中列 $45", m.tileAt(204, 6), 0x45);
        Asserts.eq("x203 左窗 $46（表镜像，右窗在表列 1）", m.tileAt(203, 7), 0x46);
        Asserts.eq("x205 右窗 $48", m.tileAt(205, 7), 0x48);
        Asserts.eq("x204 门顶 $4a", m.tileAt(204, 9), 0x4a);
        Asserts.eq("x204 门底 $4b", m.tileAt(204, 10), 0x4b);
        Asserts.eq("x206 城堡末列砖墙 $47", m.tileAt(206, 10), 0x47);
        Asserts.eq("x207 城堡之外为空", m.tileAt(207, 6), 0);
        Asserts.eq("x205 门口挡路砖 $52", m.tileAt(205, 10), 0x52);
        Asserts.eq("城堡不盖住第 12 行地面", m.tileAt(204, 11), 0x54);
        Asserts.that("城堡不算墙", m.collisionAt(204, 8) == TileMap.Collision.PASSABLE, "");
        // 门口这块挡路砖就是原版 asm:3765 PlayerStop 放的 $52（put brick at floor to stop
        // player at end of level）。$52 在原版是「不带横线的可破坏砖」（asm:2050），
        // 所以这里不该断言 SOLID——它挡人靠的是「非 PASSABLE」，
        // 与砖块同一口径（Player.probe 把 SOLID/ONEWAY/BREAKABLE 都当实心）。
        Asserts.that("城堡门口砖挡住玩家",
                m.collisionAt(205, 10) != TileMap.Collision.PASSABLE,
                "collision=" + m.collisionAt(205, 10));

        // ---- 碰撞分类 ----
        Asserts.that("地面可站", m.collisionAt(0, 11) == TileMap.Collision.SOLID, "");
        Asserts.that("旗杆不挡人（待抓杆逻辑接管）",
                m.collisionAt(198, 5) == TileMap.Collision.PASSABLE, "");
        Asserts.that("实心块可站", m.collisionAt(137, 7) == TileMap.Collision.SOLID, "");
        Asserts.that("管道可站", m.collisionAt(57, 7) == TileMap.Collision.SOLID, "");
        Asserts.that("砖块可撞碎", m.collisionAt(20, 7) == TileMap.Collision.BREAKABLE, "");
        Asserts.that("坑里可穿过", m.collisionAt(69, 11) == TileMap.Collision.PASSABLE, "");
    }

    /**
     * 背景/前景装饰（{@link AreaDecoder}，asm:3082-3226 {@code RenderSceneryTerrain}）。
     *
     * <p>为什么必须单测：头部解出的 {@code backgroundScenery} 早先全工程没有消费者，
     * 1-1 的天空里既没有云也没有山和灌木——字节解对了，画面却是空的。
     * 期望值取自 asm:3085 {@code BackSceneryData} 的 1-1 用到的页 0 段。
     */
    private static void areaScenery() {
        System.out.println("[AreaDecoder] 背景/前景装饰");

        // ---- 1-1：头部 $50 $21 → 背景=2（山与灌木），前景=0 ----
        AreaDecoder.Result r = AreaDecoder.decode(Levels.L_GROUND_AREA6.clone(), Levels.AREA_TYPE_GROUND);
        Asserts.eq("1-1 背景装饰类型", r.backgroundScenery, 2);
        Asserts.eq("1-1 前景装饰类型", r.foregroundScenery, 0);
        TileMap m = r.tileMap;

        // 山：第 0-4 列，图案表一项连写 3 行
        Asserts.eq("山左首行为空（表项 $00）", m.tileAt(0, 9), 0);
        Asserts.eq("山左自第 10 行起", m.tileAt(0, 10), 0x05);
        Asserts.eq("山中顶行", m.tileAt(2, 8), 0x07);
        Asserts.eq("山中中行", m.tileAt(2, 9), 0x06);
        Asserts.eq("山中底行", m.tileAt(2, 10), 0x0a);
        Asserts.eq("山右顶行", m.tileAt(3, 9), 0x08);
        Asserts.eq("山右底行", m.tileAt(3, 10), 0x09);
        Asserts.eq("地形盖住装饰（第 11 行仍是地面）", m.tileAt(0, 11), 0x54);

        // 云：第 8-10 列，占第 1-2 行
        Asserts.eq("云左", m.tileAt(8, 1), 0x80);
        Asserts.eq("云左第二行", m.tileAt(8, 2), 0x83);
        Asserts.eq("云中", m.tileAt(9, 1), 0x81);
        Asserts.eq("云右", m.tileAt(10, 1), 0x82);

        // 灌木：第 11-15 列，只画第 10 行
        Asserts.eq("灌木左", m.tileAt(11, 10), 0x02);
        Asserts.eq("灌木中", m.tileAt(12, 10), 0x03);
        Asserts.eq("灌木右", m.tileAt(15, 10), 0x04);

        Asserts.that("山不挡人", m.collisionAt(0, 10) == TileMap.Collision.PASSABLE,
                "collision=" + m.collisionAt(0, 10));
        Asserts.that("云不挡人", m.collisionAt(8, 1) == TileMap.Collision.PASSABLE,
                "collision=" + m.collisionAt(8, 1));

        // ---- 远景按「页 % 3」循环：页 3 回到页 0 的数据（asm:3168-3181） ----
        // 头部 $00 $10：地形控制 0（不铺地板）、背景=1（云）；随后翻到页 3 并放一个
        // 只改滚动锁的 no-op 对象（行 13、b1=$45 → 下标 39），用来把关卡撑到 4 页。
        byte[] clouds = {0x00, 0x10, (byte) 0x0d, (byte) 0x23, (byte) 0x0d, (byte) 0x45, (byte) 0xfd};
        TileMap c = AreaDecoder.decode(clouds, Levels.AREA_TYPE_GROUND).tileMap;
        Asserts.eq("云数据列数（4 页）", c.width(), 64);
        Asserts.eq("页 0 第 0 列（云右，自第 9 行）", c.tileAt(0, 9), 0x82);
        Asserts.eq("页 0 第 0 列第二行", c.tileAt(0, 10), 0x85);
        Asserts.eq("页 0 第 3 列（云左，自第 1 行）", c.tileAt(3, 1), 0x80);
        Asserts.eq("页 1 第 16 列无装饰（表项 $00）", c.tileAt(16, 0), 0);
        Asserts.eq("页 1 第 18 列（第 0 行起）", c.tileAt(18, 0), 0x80);
        Asserts.eq("页 2 第 35 列（自第 5 行）", c.tileAt(35, 5), 0x80);
        Asserts.eq("页 3 复用页 0", c.tileAt(48, 9), 0x82);

        // ---- 前景装饰：头部最低 3 位 = 1 即「水中」，整列铺水面与水 ----
        byte[] water = {0x01, 0x01, (byte) 0xfd};
        AreaDecoder.Result wr = AreaDecoder.decode(water, AreaAddress.TYPE_WATER);
        TileMap w = wr.tileMap;
        Asserts.eq("水中前景类型", wr.foregroundScenery, 1);
        Asserts.eq("第 0 行是水面线", w.tileAt(0, 0), 0x86);
        Asserts.eq("第 1 行是水", w.tileAt(0, 1), 0x87);
        Asserts.eq("第 10 行仍是水", w.tileAt(0, 10), 0x87);
        Asserts.eq("地形盖住前景（第 11 行仍是水底地形）", w.tileAt(0, 11), 0x69);
        Asserts.that("水不挡人", w.collisionAt(0, 0) == TileMap.Collision.PASSABLE,
                "collision=" + w.collisionAt(0, 0));

        // ---- 最低 3 位 >= 4 归 BackgroundColorCtrl，不算前景装饰（asm:4404-4412） ----
        byte[] colorCtrl = {0x07, 0x00, (byte) 0xfd};
        AreaDecoder.Result cc = AreaDecoder.decode(colorCtrl, Levels.AREA_TYPE_GROUND);
        Asserts.eq("d2-d0=7 不算前景装饰", cc.foregroundScenery, 0);
        Asserts.eq("d2-d0=7 不往缓冲写东西", cc.tileMap.tileAt(0, 0), 0);
    }

    /**
     * 1-1 敌人对象流解码（{@link EnemySpawner}，移植自 smbdis.asm:7887）。
     *
     * <p>按原版方式驱动：屏幕右边界逐 16px 右移，每次把空槽填满。原版敌人是边滚边生成的，
     * 所以只能这样驱动，不能一次性解成静态列表。
     */
    private static void enemyStream11() {
        System.out.println("[EnemySpawner] 1-1 敌人对象流解码");

        byte[] data = Levels.E_GROUND_AREA6;
        Asserts.eq("敌人流字节数", data.length, 30);
        Asserts.eq("敌人流终止符", data[data.length - 1] & 0xff, EnemySpawner.TERMINATOR);

        EnemySpawner sp = new EnemySpawner(data, 0); // WorldNumber：1-1 为 0
        java.util.List<EnemySpawner.Spawn> spawns = new java.util.ArrayList<>();
        int firstGoombaX = -1;

        // 右边界要推进到超出关卡宽度：1-1 宽 208 列 = 3328px（page 13），
        // 其敌人流里 $0f 页控制会把 pageLoc 推到 11，末个对象在 ~2832px；
        // 上限给小了会把对象永远留在「扩展边界之外」，流读不到终止符。
        for (int world = 0; world <= 16 * 256 && !sp.exhausted(); world += 16) {
            int rightPage = world / 256;
            int rightX = world % 256;
            for (int slot = 0; slot < EnemySpawner.MAX_SLOTS && !sp.exhausted(); slot++) {
                int before = sp.offset();
                java.util.List<EnemySpawner.Spawn> got =
                        sp.next(slot, rightPage, rightX, false, false);
                if (got.isEmpty() && sp.offset() == before) {
                    break; // 本帧没有可生成的（对象还在窗口右侧），等右边界继续推进
                }
                for (EnemySpawner.Spawn s : got) {
                    spawns.add(s);
                    if (firstGoombaX < 0 && s.id == EnemySpawner.GOOMBA) {
                        firstGoombaX = s.worldX;
                    }
                }
            }
        }

        Asserts.that("敌人流读到终止符", sp.exhausted(), "offset=" + sp.offset());
        Asserts.eq("行 $0e 解出的 AreaPointer（1-1 的 bonus 区）", sp.areaPointer(), 0xc2);
        Asserts.eq("行 $0e 解出的 EntrancePage", sp.entrancePage(), 0);
        Asserts.that("1-1 至少生成一个敌人", !spawns.isEmpty(), "spawns=" + spawns.size());
        Asserts.that("首个 Goomba 存在", firstGoombaX >= 0, "firstGoombaX=" + firstGoombaX);
        // 注意：成组敌人（$37-$3e）的坐标取「生成当帧的屏幕右边界」（asm:8777-8796），
        // 不是对象标称列，所以这里不钉死具体像素，只把清单打出来供人工比对；
        // 精确值待有 ROM 基线后由差分测试裁定。
        System.out.println("    生成 " + spawns.size() + " 个敌人：");
        for (EnemySpawner.Spawn s : spawns) {
            System.out.println("      " + s);
        }
    }

    /**
     * 32 关寻址（{@link LevelLoader} → {@link AreaAddress}）。
     *
     * <p>期望值直接取自 {@code smbdis.asm:4461} {@code WorldAddrOffsets} 与
     * {@code smbdis.asm:4467} {@code AreaAddrOffsets} 两张表，不另行推算。
     */
    private static void levelAddressing() {
        System.out.println("[LevelLoader] 32 关寻址");

        // 世界 1/2/4/7 的 area 表占 5 项（index 1 是 pipe intro），其余占 4 项
        Asserts.eq("world1 的 area 项数", LevelLoader.areaCount(1), 5);
        Asserts.eq("world4 的 area 项数", LevelLoader.areaCount(4), 5);
        Asserts.eq("world7 的 area 项数", LevelLoader.areaCount(7), 5);
        Asserts.eq("world3 的 area 项数", LevelLoader.areaCount(3), 4);
        Asserts.eq("world8 的 area 项数", LevelLoader.areaCount(8), 4);

        // 5 项的世界：关卡落在序号 0/2/3/4，序号 1（$29 pipe intro）不参与
        Asserts.eq("1-1 的 area 序号", LevelLoader.areaNumber(1, 1), 0);
        Asserts.eq("1-2 的 area 序号", LevelLoader.areaNumber(1, 2), 2);
        Asserts.eq("1-3 的 area 序号", LevelLoader.areaNumber(1, 3), 3);
        Asserts.eq("1-4 的 area 序号", LevelLoader.areaNumber(1, 4), 4);
        Asserts.eq("1-1 的 area 编号", LevelLoader.areaPointer(1, 1), 0x25);
        Asserts.eq("1-2 的 area 编号", LevelLoader.areaPointer(1, 2), 0xc0);
        Asserts.eq("1-4 的 area 编号", LevelLoader.areaPointer(1, 4), 0x60);

        // 4 项的世界与关卡 1:1 对应
        Asserts.eq("3-1 的 area 序号", LevelLoader.areaNumber(3, 1), 0);
        Asserts.eq("3-4 的 area 序号", LevelLoader.areaNumber(3, 4), 3);
        Asserts.eq("8-4 的 area 编号", LevelLoader.areaPointer(8, 4), 0x65);

        // area 编号 bit6-5 → 背景类型（不是关卡视觉风格 AreaStyle）
        Asserts.that("1-1 是地上",
                LevelLoader.backgroundOf(AreaAddress.areaType(0x25)) == Level.Background.OVERWORLD, "");
        Asserts.that("1-2 是地下",
                LevelLoader.backgroundOf(AreaAddress.areaType(0xc0)) == Level.Background.UNDERGROUND, "");
        Asserts.that("2-2 是水下",
                LevelLoader.backgroundOf(AreaAddress.areaType(0x01)) == Level.Background.UNDERWATER, "");
        Asserts.that("1-4 是城堡",
                LevelLoader.backgroundOf(AreaAddress.areaType(0x60)) == Level.Background.CASTLE, "");

        // 越界必须抛，不能静默回退到某个 area
        Asserts.that("world 越界抛异常", throwsIae(() -> LevelLoader.load(0, 1)), "");
        Asserts.that("world 越界抛异常（上界）", throwsIae(() -> LevelLoader.load(9, 1)), "");
        Asserts.that("stage 越界抛异常", throwsIae(() -> LevelLoader.load(1, 0)), "");
        Asserts.that("stage 越界抛异常（上界）", throwsIae(() -> LevelLoader.load(1, 5)), "");
    }

    /**
     * 32 关全部可解码，且 1-1 与手写期数据源逐格一致。
     *
     * <p>原版就是「一张 area 表 + 一个对象流解码器」覆盖全 32 关，所以这里逐关解码，
     * 断言不抛异常、瓦片图非空。
     */
    private static void levelLoading() {
        System.out.println("[LevelLoader] 32 关全部可解码");

        java.util.List<Level> all = LevelLoader.all();
        Asserts.eq("关卡总数", all.size(), 32);

        StringBuilder widths = new StringBuilder();
        for (Level l : all) {
            widths.append(l.id()).append(':').append(l.tileMap().width()).append(' ');
        }
        System.out.println("    各关宽度（列）：" + widths);

        int empty = 0;
        for (Level l : all) {
            boolean hasTile = false;
            for (int col = 0; col < l.tileMap().width() && !hasTile; col++) {
                for (int row = 0; row < l.tileMap().height(); row++) {
                    if (l.tileMap().tileAt(col, row) != 0) {
                        hasTile = true;
                        break;
                    }
                }
            }
            if (!hasTile) {
                empty++;
            }
        }
        Asserts.eq("没有整关全空的关卡", empty, 0);

        // 1-1 必须与 Levels.world11()（同一份 L_GroundArea6）逐格一致
        Level w11 = LevelLoader.load(1, 1);
        TileMap loaded = w11.tileMap();
        TileMap hand = Levels.world11().tileMap();
        Asserts.eq("1-1 宽度与 Levels.world11 一致", loaded.width(), hand.width());
        int diff = 0;
        int firstCol = -1;
        int firstRow = -1;
        for (int col = 0; col < loaded.width(); col++) {
            for (int row = 0; row < loaded.height(); row++) {
                if (loaded.tileAt(col, row) != hand.tileAt(col, row)) {
                    if (diff == 0) {
                        firstCol = col;
                        firstRow = row;
                    }
                    diff++;
                }
            }
        }
        Asserts.that("1-1 逐格与 Levels.world11 一致", diff == 0,
                "差异 " + diff + " 格，首个 (" + firstCol + "," + firstRow + ")");
        Asserts.that("1-1 出口是旗杆", w11.exit() == Level.Exit.FLAGPOLE, "");
        Asserts.eq("1-1 倒计时 400", w11.timeLimit(), 400);

        // 地下关第 11、12 行地形改用地面 metatile $54（smbdis.asm:3253-3262）
        Level w12 = LevelLoader.load(1, 2);
        Asserts.that("1-2 是地下背景", w12.background() == Level.Background.UNDERGROUND, "");
        Asserts.eq("1-2 第 11 行地形为 $54", w12.tileMap().tileAt(2, 11), 0x54);
        Asserts.eq("1-2 第 12 行地形为 $54", w12.tileMap().tileAt(2, 12), 0x54);
        // 第 0 列首对象是 row $0e 的 AlterAreaAttributes，第 1 列起换成 TerrainControl=1，
        // 所以第 0 列还有整墙、第 1 列顶行已空（smbdis.asm:3542-3562）
        Asserts.eq("1-2 第 0 列顶行仍是墙", w12.tileMap().tileAt(0, 0), 0x52);
        Asserts.eq("1-2 第 1 列顶行已是空", w12.tileMap().tileAt(1, 0), 0x00);

        Asserts.that("1-4 出口是斧头", LevelLoader.load(1, 4).exit() == Level.Exit.AXE, "");
        Asserts.that("8-4 是城堡背景",
                LevelLoader.load(8, 4).background() == Level.Background.CASTLE, "");
        Asserts.that("2-2 是水下背景",
                LevelLoader.load(2, 2).background() == Level.Background.UNDERWATER, "");

        // ---- 滚动锁翻转列（对象 39/40/41，asm:3521-3523 / asm:3582-3585）----
        // 2-2 末端一个 41 号对象在列 199；1-1 没有；1-2 有两个（41@178 + 39@198）。
        Asserts.eq("1-1 没有滚动锁对象", w11.scrollLockColumns().size(), 0);
        Asserts.eq("2-2 有一个滚动锁对象", LevelLoader.load(2, 2).scrollLockColumns().size(), 1);
        Asserts.eq("2-2 滚动锁在列 199", LevelLoader.load(2, 2).scrollLockColumns().get(0), 199);
        int lockOutOfRange = 0;
        for (int w = 1; w <= 8; w++) {
            for (int s = 1; s <= 4; s++) {
                Level lv = LevelLoader.load(w, s);
                for (int col : lv.scrollLockColumns()) {
                    if (col < 0 || col >= lv.tileMap().width()) {
                        lockOutOfRange++;
                    }
                }
            }
        }
        Asserts.eq("32 关的滚动锁列都落在关卡宽度内", lockOutOfRange, 0);
        Asserts.eq("1-2 有两个滚动锁对象（warp 变体 + 普通）",
                w12.scrollLockColumns().size(), 2);
        Asserts.eq("1-2 首个滚动锁在列 178", w12.scrollLockColumns().get(0), 178);
        Asserts.eq("1-2 第二个滚动锁在列 198", w12.scrollLockColumns().get(1), 198);
    }

    /**
     * 旗杆通关判定（需求 L-06）。照 asm:12190 {@code RunFR}：玩家右边界越过旗杆列即通关。
     */
    private static void flagpole() {
        System.out.println("[World] 旗杆通关判定");

        Level w11 = LevelLoader.load(1, 1);
        Asserts.that("1-1 出口是旗杆", w11.exit() == Level.Exit.FLAGPOLE, "");

        // 旗杆球在第 0 行、metatile $24（AreaDecoder#renderFlagpole，asm:3967）
        int col = -1;
        for (int tx = 0; tx < w11.tileMap().width(); tx++) {
            if (w11.tileMap().tileAt(tx, 0) == 0x24) {
                col = tx;
                break;
            }
        }
        Asserts.that("1-1 第 0 行能找到旗杆球 $24", col >= 0, "未找到");
        System.out.println("    旗杆列：" + col);

        // 差 1 像素：右边界 = col*16-1，不该通关
        World before = new World(w11);
        before.player.x = Fixed.of(col * 16 - before.player.boxWidth() - 1, 0);
        before.player.y = Fixed.of(100, 0);
        before.step(Input.NONE);
        Asserts.that("差 1 像素未通关", !before.levelComplete, "");
        Asserts.eq("未通关不计分", before.score, 0);

        // 刚好触到：右边界 = col*16
        World hit = new World(w11);
        hit.player.x = Fixed.of(col * 16 - hit.player.boxWidth(), 0);
        hit.player.y = Fixed.of(100, 0);
        hit.step(Input.NONE);
        Asserts.that("右边界触到旗杆列即挂杆", hit.exitPhase == World.ExitPhase.SLIDE, "");
        Asserts.that("挂杆当帧还不算通关（要滑到杆底）", !hit.levelComplete, "");
        // 分值按触碰高度分档：y=100 落在 $50..$67 带 → 800 分（asm:12152 FlagpoleYPosData）
        Asserts.eq("y=100 触碰得 800 分", hit.score, 800);
        Asserts.that("通关入队 SCORE 事件", hasEventOfType(hit, World.Event.Type.SCORE), "");
        Asserts.that("通关入队 SOUND 事件", hasEventOfType(hit, World.Event.Type.SOUND), "");

        // 五档分值：照 asm:12152 FlagpoleYPosData 配 asm:6574 FlagpoleScoreMods
        int[][] bands = {{0x18, 5000}, {0x22, 2000}, {0x50, 800}, {0x68, 400}, {0x90, 100},
                         {0xa0, 100}};
        for (int[] b : bands) {
            World w = new World(w11);
            w.player.x = Fixed.of(col * 16 - w.player.boxWidth(), 0);
            w.player.y = Fixed.of(b[0], 0);
            w.step(Input.NONE);
            Asserts.eq("y=" + b[0] + " 触碰得 " + b[1] + " 分", w.score, b[1]);
        }

        // 滑杆演出（asm:5811 FlagpoleSlide）：挂杆后 1 像素/帧下滑，停在 $9e，
        // 然后强制右行（asm:5826 PlayerEndLevel），走到城堡挡砖即通关。
        World slide = new World(w11);
        slide.player.x = Fixed.of(col * 16 - slide.player.boxWidth(), 0);
        slide.player.y = Fixed.of(0x18, 0);
        slide.step(Input.NONE);
        Asserts.that("触杆后进入滑杆阶段", slide.exitPhase == World.ExitPhase.SLIDE, "");
        int y0 = Fixed.px(slide.player.y);
        slide.step(Input.NONE);
        Asserts.eq("滑杆 1 像素/帧", Fixed.px(slide.player.y), y0 + 1);
        int frames = 0;
        while (slide.exitPhase == World.ExitPhase.SLIDE && frames < 1000) {
            slide.step(Input.NONE);
            frames++;
        }
        Asserts.eq("滑到 $9e 停住", Fixed.px(slide.player.y), 0x9e);
        Asserts.that("滑杆结束转右行", slide.exitPhase == World.ExitPhase.WALK, "");

        int xAtWalk = Fixed.px(slide.player.x);
        frames = 0;
        while (slide.exitPhase == World.ExitPhase.WALK && frames < 4000) {
            slide.step(Input.NONE);
            frames++;
        }
        Asserts.that("右行确实往右走", Fixed.px(slide.player.x) > xAtWalk, "");
        Asserts.that("走到城堡挡砖即通关", slide.levelComplete, "");
        Asserts.that("演出结束进入 DONE", slide.exitPhase == World.ExitPhase.DONE, "");

        // 斧头关（1-4 城堡）没有旗杆，不应被旗杆判定误判为通关
        Level castle = LevelLoader.load(1, 4);
        Asserts.that("1-4 出口是斧头", castle.exit() == Level.Exit.AXE, "");
        World cw = new World(castle);
        cw.player.x = Fixed.of(Math.max(0, castle.tileMap().width() * 16 - 48), 0);
        cw.player.y = Fixed.of(100, 0);
        cw.step(Input.NONE);
        Asserts.that("斧头关没有旗杆，不按旗杆规则通关", !cw.levelComplete, "");

        // 城堡斧头：斧头瓦片 $c5 在第 6 行（AreaDecoder.AXE_ROW/AXE_METATILE）
        int axeCol = -1;
        for (int tx = 0; tx < castle.tileMap().width(); tx++) {
            if (castle.tileMap().tileAt(tx, 6) == 0xc5) {
                axeCol = tx;
                break;
            }
        }
        Asserts.that("1-4 第 6 行能找到斧头 $c5", axeCol >= 0, "未找到");
        System.out.println("    斧头列：" + axeCol);

        // 站在斧头左侧（右边界与斧头左边界相切）：不算重叠，不该通关。
        // 盒是 [x+left, x+right] x [y+top, y+bottom]（见 Player.boxLeft），
        // 所以两个轴都要用「位置 - 盒内偏移」反解，不能直接拿 x/y 当盒角摆。
        World near = new World(castle);
        near.player.x = Fixed.of(axeCol * 16 - (near.player.boxRight() - Fixed.px(near.player.x)), 0);
        near.player.y = Fixed.of(6 * 16 - (near.player.boxTop() - Fixed.px(near.player.y)), 0);
        near.step(Input.NONE);
        Asserts.that("与斧头相切不算触发", !near.levelComplete, "");

        // 右边界进入斧头 1 像素：通关
        World axe = new World(castle);
        axe.player.x = Fixed.of(axeCol * 16 - (axe.player.boxRight() - Fixed.px(axe.player.x)) + 1, 0);
        axe.player.y = Fixed.of(6 * 16 - (axe.player.boxTop() - Fixed.px(axe.player.y)), 0);
        axe.step(Input.NONE);
        Asserts.that("碰到斧头即通关", axe.levelComplete, "");
        Asserts.that("斧头通关入队 SCORE 事件", hasEventOfType(axe, World.Event.Type.SCORE), "");
        Asserts.that("斧头通关入队 SOUND 事件", hasEventOfType(axe, World.Event.Type.SOUND), "");
    }

    /**
     * 城堡关通关演出 VictoryMode，照 asm:1113-1258。
     *
     * <p>覆盖五个任务号的推进顺序：塌桥 → SETUP → WALK → MESSAGES → END_WORLD，
     * 以及「演出期间冻结计时器与摄像机」「world 1-7 推进到下一世界第 1 关」。
     */
    private static void castleVictoryMode() {
        System.out.println("[World] 城堡关通关演出 VictoryMode");

        Level castle = LevelLoader.load(1, 4);
        World w = new World(castle);
        Asserts.that("刚开局不在演出里", w.victoryTask == World.VictoryTask.NONE, "");

        int axeCol = w.axeColumnForTest();
        Asserts.that("1-4 能找到斧头列", axeCol >= 0, "");

        // 真实游玩到斧头时相机已跟随玩家，leftBound 约在玩家左侧一个屏内。
        // 这里必须先把相机摆到那个位置：否则触发点与相机脱节，
        // 算出的终点页远离玩家，演出会把玩家推出地图并摔死（已实测）。
        w.camera.setLeftBound(Math.max(0, axeCol * 16 - 128));

        // 把玩家摆到斧头处，触发塌桥
        w.player.x = Fixed.of(axeCol * 16 - (w.player.boxRight() - Fixed.px(w.player.x)) + 1, 0);
        w.player.y = Fixed.of(6 * 16 - (w.player.boxTop() - Fixed.px(w.player.y)), 0);
        w.step(Input.NONE);
        Asserts.that("碰斧头进入塌桥任务", w.victoryTask == World.VictoryTask.BRIDGE_COLLAPSE,
                "victoryTask=" + w.victoryTask);
        Asserts.that("塌桥已开始", w.bridgeCollapsingForTest(), "");

        // 计时器在演出期间必须冻结（原版此时不走 RunGameTimer）
        int timeAtTrigger = w.timeLeft;
        int guard = 0;
        while (w.victoryTask == World.VictoryTask.BRIDGE_COLLAPSE && guard++ < 2000) {
            w.step(Input.NONE);
        }
        Asserts.that("塌桥结束进入 SETUP", w.victoryTask != World.VictoryTask.BRIDGE_COLLAPSE,
                "victoryTask=" + w.victoryTask);
        Asserts.eq("演出期间关卡时间未递减", w.timeLeft, timeAtTrigger);
        Asserts.that("塌桥结束不再标记塌陷中", !w.bridgeCollapsingForTest(), "");

        // 塌桥结束后应立刻走完 SETUP 进 WALK
        guard = 0;
        while (w.victoryTask != World.VictoryTask.WALK && guard++ < 100) {
            w.step(Input.NONE);
        }
        Asserts.that("进入 WALK 任务", w.victoryTask == World.VictoryTask.WALK,
                "victoryTask=" + w.victoryTask);
        Asserts.that("终点页已算出（屏幕右页+1）", w.destinationPageLoc > 0,
                "destinationPageLoc=" + w.destinationPageLoc);

        // 摄像机在演出期间由 WALK 手动驱动，不应被常规跟随覆盖
        int leftBeforeWalk = w.camera.leftBound();
        guard = 0;
        while (w.victoryTask == World.VictoryTask.WALK && guard++ < 20000) {
            w.step(Input.NONE);
        }
        Asserts.that("WALK 阶段能结束", w.victoryTask != World.VictoryTask.WALK,
                "victoryTask=" + w.victoryTask);
        Asserts.that("WALK 期间画面确实右滚", w.camera.leftBound() > leftBeforeWalk,
                leftBeforeWalk + " -> " + w.camera.leftBound());

        // WALK 结束后进入消息阶段
        Asserts.that("进入 MESSAGES 任务", w.victoryTask == World.VictoryTask.MESSAGES,
                "victoryTask=" + w.victoryTask);

        // 消息阶段应该打出 0x0c（THANK YOU MARIO!）
        boolean sawFirstMsg = false;
        guard = 0;
        while (w.victoryTask == World.VictoryTask.MESSAGES && guard++ < 5000) {
            for (World.Event e : w.events) {
                if (e.type == World.Event.Type.HUD && "victoryMessage=12".equals(e.detail)) {
                    sawFirstMsg = true;
                }
            }
            w.step(Input.NONE);
        }
        Asserts.that("打出第一条消息 $0c", sawFirstMsg, "");
        Asserts.that("消息阶段结束后进 END_WORLD",
                w.victoryTask == World.VictoryTask.END_WORLD, "victoryTask=" + w.victoryTask);

        // END_WORLD：world 1-7 应推进到下一世界第 1 关
        guard = 0;
        while (!w.areaComplete && guard++ < 2000) {
            w.step(Input.NONE);
        }
        Asserts.that("world 1-4 通关后标记切关", w.areaComplete, "");
        Asserts.eq("下一世界是 2", w.nextWorld, 2);
        Asserts.eq("下一关是 1", w.nextStage, 1);
        Asserts.that("未误标全游戏通关", !w.gameComplete, "");

        // asm:1235-1256：world 8 不走切关，而是等 B 键后才结束整局。
        World w8 = triggerAxe(8, 4);
        guard = 0;
        while (w8.victoryTask != World.VictoryTask.END_WORLD && guard++ < 30000) {
            w8.step(Input.NONE);
        }
        Asserts.that("8-4 走到 END_WORLD", w8.victoryTask == World.VictoryTask.END_WORLD,
                "victoryTask=" + w8.victoryTask);
        Asserts.that("8-4 不按 B 不结束", !w8.gameComplete && !w8.areaComplete, "");

        // asm:1233-1234：WorldEndTimer 未归零前根本不看 B 键，先等它走完。
        Asserts.eq("进 END_WORLD 时 WorldEndTimer 装载 6", w8.worldEndTimer, 6);
        guard = 0;
        while (w8.worldEndTimer != 0 && guard++ < 1000) {
            w8.step(Input.NONE);
        }
        Asserts.eq("WorldEndTimer 最终归零", w8.worldEndTimer, 0);
        Asserts.that("EndTimer 走完前不判通关", !w8.gameComplete, "");

        // B 键在 Input 里就是 run 位；需要一帧间隔形成按下沿。
        w8.step(Input.NONE);
        w8.step(new Input(false, false, false, false, true, false));
        Asserts.that("按 B 后全游戏通关", w8.gameComplete, "");
        Asserts.eq("通关后命数清零为 -1", w8.lives, -1);
        Asserts.that("通关后开放世界选择", w8.worldSelectEnabled, "");
    }

    /** 把玩家摆到斧头处触发塌桥，相机按真实跟随位置摆好。 */
    private static World triggerAxe(int world, int stage) {
        Level castle = LevelLoader.load(world, stage);
        World w = new World(castle);
        int axeCol = w.axeColumnForTest();
        w.camera.setLeftBound(Math.max(0, axeCol * 16 - 128));
        w.player.x = Fixed.of(axeCol * 16 - (w.player.boxRight() - Fixed.px(w.player.x)) + 1, 0);
        w.player.y = Fixed.of(6 * 16 - (w.player.boxTop() - Fixed.px(w.player.y)), 0);
        w.step(Input.NONE);
        return w;
    }

    /**
     * 计时器与演出互斥，照 asm:6439 {@code RunGameTimer}。
     *
     * <p>原版把 {@code GameEngineSubroutine} &lt; 8 作为「这一帧不跑常规逻辑」的判据，
     * {@code FlagpoleSlide}=4、{@code PlayerEndLevel}=5 都在区间内，所以过关演出期间
     * 时间是冻住的。这条曾经是反的（演出期间照减），这里锁死修正结果。
     */
    private static void timerFreeze() {
        System.out.println("[World] 计时器门控");

        // 常规状态：每 GAME_TIMER_CTRL(24) 帧减 1
        Level w11 = LevelLoader.load(1, 1);
        World normal = new World(w11);
        Asserts.eq("常规子程序号是 PlayerCtrlRoutine", normal.gameEngineSubroutine,
                World.SUB_PLAYER_CTRL);
        int t0 = normal.timeLeft;
        for (int i = 0; i < Tuning.GAME_TIMER_CTRL * 3; i++) {
            normal.step(Input.NONE);
        }
        Asserts.eq("常规状态 72 帧减 3", normal.timeLeft, t0 - 3);

        // 抓杆后进入演出：计时器冻结
        int col = -1;
        for (int tx = 0; tx < w11.tileMap().width(); tx++) {
            if (w11.tileMap().tileAt(tx, 0) == 0x24) {
                col = tx;
                break;
            }
        }
        World show = new World(w11);
        show.player.x = Fixed.of(col * 16 - show.player.boxWidth(), 0);
        show.player.y = Fixed.of(0x18, 0);
        show.step(Input.NONE);
        Asserts.eq("抓杆后子程序号切到 FlagpoleSlide", show.gameEngineSubroutine,
                World.SUB_FLAGPOLE_SLIDE);
        int frozen = show.timeLeft;
        // 只跑演出前段（滑杆约 133 帧）。这一段对应 asm:6441 的
        // 「子程序号 < 8 时计时器不递减」，不能跑满到换分阶段——
        // 那之后 timeLeft 会被 AwardGameTimerPoints 有意扣减。
        for (int i = 0; i < 100; i++) {
            show.step(Input.NONE);
        }
        Asserts.eq("滑杆演出期间计时器不变", show.timeLeft, frozen);
        Asserts.eq("滑杆期间子程序号仍为 FlagpoleSlide", show.gameEngineSubroutine,
                World.SUB_FLAGPOLE_SLIDE);

        // 把演出跑到底：滑完 → 右行进城堡 → 升旗五步 → 剩余时间换成分数。
        for (int i = 0; i < 1500; i++) {
            show.step(Input.NONE);
        }
        Asserts.eq("滑完杆后子程序号切到 PlayerEndLevel", show.gameEngineSubroutine,
                World.SUB_PLAYER_END_LEVEL);
        Asserts.eq("换分结束后游戏时间归零", show.timeLeft, 0);
        Asserts.that("换分使分数增长", show.score > 0, "score=" + show.score);
        Asserts.that("升旗流程走到切关", show.areaComplete, "flagTask=" + show.flagTask);

        // 时间到 100 时播一次警告音（asm:6452-6460）。
        // 原版在递减「之前」比对当前显示，所以 101→100 之后的那一轮才播。
        World warn = new World(w11);
        warn.timeLeft = 101;
        boolean warned = false;
        for (int i = 0; i < Tuning.GAME_TIMER_CTRL * 2 + 1; i++) {
            warn.step(Input.NONE);
            for (World.Event e : warn.events) {
                if (e.type == World.Event.Type.SOUND && "timewarn".equals(e.detail)) {
                    warned = true;
                }
            }
        }
        Asserts.eq("两轮后递减到 99", warn.timeLeft, 99);
        Asserts.that("倒计时到 100 播警告音", warned, "未播 timewarn");
    }

    /**
     * 受伤无敌：{@code InjuryTimer} 必须真的递减到期。
     *
     * <p>这是 Bug1 的回归测试——原先只置 {@code Life.INVULNERABLE} 标志而不递减，
     * 大 Mario 受伤一次就永久免疫碰撞。原版依据：asm:11410 置 8、
     * asm:11403 非零则不受伤、asm:11391 非零则整段跳过碰撞、asm:790-800 区间计时器每 21 帧减 1。
     */
    private static void injuryInvincibility() {
        System.out.println("[World] 受伤无敌计时");

        Level w11 = LevelLoader.load(1, 1);
        World w = new World(w11);
        for (int i = 0; i < 60; i++) {
            w.step(Input.NONE);
        }
        w.player.form = Player.Form.BIG;
        Asserts.eq("前置：初始无无敌计时", w.player.injuryTimer, 0);

        overlapGoomba(w);
        for (int i = 0; i < 4 && w.player.injuryTimer == 0; i++) {
            w.step(Input.NONE);
            overlapGoomba(w);
        }
        Asserts.eq("大 Mario 受伤后降为小形态", w.player.form.name(), Player.Form.SMALL.name());
        Asserts.eq("无敌计时置 8（asm:11410）", w.player.injuryTimer, World.INJURY_TIMER_INIT);
        Asserts.eq("主计时控制置 $ff（asm:11419）", w.timerControl, 0xff);
        Asserts.eq("子程序号切到 PlayerInjuryBlink（asm:11415）",
                w.gameEngineSubroutine, World.SUB_PLAYER_INJURY_BLINK);
        Asserts.eq("玩家状态置上升（asm:11416）", w.player.playerState, Player.STATE_JUMP);

        // 前 16 帧操作冻结，且所有计时器停摆（asm:5747-5748 / 786-789）。
        int tAfterInjury = w.timeLeft;
        int frozenFrames = 0;
        for (int i = 0; i < 16; i++) {
            if (w.blinkFreezesControl()) {
                frozenFrames++;
            }
            w.step(Input.NONE);
        }
        Asserts.eq("闪烁前 16 帧冻结操作", frozenFrames, 16);
        Asserts.that("冻结结束后不再冻结操作", !w.blinkFreezesControl(), "仍在冻结");
        Asserts.eq("受伤期间游戏计时不动", w.timeLeft, tAfterInjury);

        // 主计时控制从 $ff 减到 $c8 恰好 55 帧，届时收尾回常规控制（asm:5749-5777）。
        int untilBlinkEnd = 0;
        while (w.gameEngineSubroutine == World.SUB_PLAYER_INJURY_BLINK && untilBlinkEnd < 200) {
            w.step(Input.NONE);
            untilBlinkEnd++;
        }
        Asserts.eq("闪烁收尾在第 39 帧后（共 55 帧到 $c8）", untilBlinkEnd, 55 - 16);
        Asserts.eq("收尾后主计时控制归零", w.timerControl, 0);
        Asserts.eq("收尾后回到常规控制", w.gameEngineSubroutine, World.SUB_PLAYER_CTRL);

        // 无敌窗口内不应再受伤。
        overlapGoomba(w);
        w.step(Input.NONE);
        overlapGoomba(w);
        w.step(Input.NONE);
        Asserts.eq("无敌窗口内仍存活", w.player.life.name(), Player.Life.ALIVE.name());
        Asserts.that("无敌窗口内计时仍在走", w.player.injuryTimer > 0, "计时已归零");

        // 无敌计时必须最终归零：每次减 1 间隔 21 帧，8 个单位 → 148..168 帧（此处已走过 2 帧）。
        int untilImmune = 0;
        while (w.player.injuryTimer != 0 && untilImmune < 400) {
            w.step(Input.NONE);
            overlapGoomba(w);
            untilImmune++;
        }
        Asserts.eq("无敌计时最终归零", w.player.injuryTimer, 0);
        Asserts.that("归零耗时在 21×(8-1)+1..21×8 帧内",
                untilImmune + 2 >= 21 * (World.INJURY_TIMER_INIT - 1) + 1
                        && untilImmune + 2 <= 21 * World.INJURY_TIMER_INIT,
                "实际 " + untilImmune + " 帧");

        // 无敌结束后碰撞必须恢复：小 Mario 再挨一下就死。
        for (int i = 0; i < 4 && w.player.life == Player.Life.ALIVE; i++) {
            overlapGoomba(w);
            w.step(Input.NONE);
        }
        Asserts.eq("无敌结束后碰敌即死（碰撞已恢复）", w.player.life.name(), Player.Life.DYING.name());
    }

    /**
     * 抓杆那一帧不得被扣时间（Bug9 行为面回归）。
     *
     * <p>原版 asm:5334 {@code FlagpoleRoutine} 先于 asm:5335 {@code RunGameTimer}；
     * 顺序反了的话，抓杆帧会先扣一格时间，若正好扣到 0，同一帧就判死——
     * 玩家明明抓住旗杆却被判掉命。顺序本身由 {@link #frameOrder()} 断言。
     */
    private static void flagpoleGrabFreezesTimer() {
        System.out.println("[World] 抓杆帧不扣时间");

        Level w11 = LevelLoader.load(1, 1);
        int col = -1;
        for (int tx = 0; tx < w11.tileMap().width(); tx++) {
            if (w11.tileMap().tileAt(tx, 0) == 0x24) {
                col = tx;
                break;
            }
        }
        World w = new World(w11);
        w.player.x = Fixed.of(col * 16 - w.player.boxWidth(), 0);
        w.player.y = Fixed.of(0x18, 0);
        w.timeLeft = 1;
        int before = w.timeLeft;
        w.step(Input.NONE);
        Asserts.eq("抓杆后子程序号切到 FlagpoleSlide", w.gameEngineSubroutine,
                World.SUB_FLAGPOLE_SLIDE);
        Asserts.eq("抓杆那一帧时间未被扣", w.timeLeft, before);
        Asserts.eq("抓杆那一帧不判死", w.player.life.name(), Player.Life.ALIVE.name());
    }

    /**
     * 踩踏判定只看「是否在下落」，不看像素容差（Bug6 回归）。
     *
     * <p>原版 asm:11379-11380 是 {@code lda Player_Y_Speed / bmi ChkInj / bne EnemyStomped}，
     * 位置完全不参与。原先这里自创了「脚底超出敌人头顶 8px 以内」的容差，
     * 于是下落中深撞进敌人身体会被误判成受伤。
     */
    private static void stompIgnoresVerticalOffset() {
        System.out.println("[World] 踩踏判定不看垂直容差");

        Level w11 = LevelLoader.load(1, 1);

        // 正向：下落 + 深度重叠 → 仍算踩踏
        World w = new World(w11);
        for (int i = 0; i < 60; i++) {
            w.step(Input.NONE);
        }
        while (w.frame() % 2 != 0) {          // 对齐到「解算碰撞」的偶数帧
            w.step(Input.NONE);
        }
        w.player.y = Fixed.of(Fixed.px(w.player.y) - 40, 0);
        w.player.vy = 2;
        w.player.vyFraction = 0;
        w.enemies.clear();
        // 怪盒 [y, y+16] 必须落进玩家盒 [y+20, y+32] 内才有重叠，
        // 旧代码把怪摆在玩家 y 上，两盒实际不相交。
        int goombaY = w.player.boxBottom() - Goomba.BOX_H;
        Goomba g = new Goomba(w.player.x, goombaY);
        w.enemies.add(g);
        int overlap = Math.min(w.player.boxBottom(), goombaY + Goomba.BOX_H)
                - Math.max(w.player.boxTop(), goombaY);
        Asserts.that("前置：包围盒深度重叠（超过旧的 8px 容差）", overlap > 8, "重叠仅 " + overlap + "px");
        w.step(Input.NONE);
        Asserts.that("下落中深度重叠判踩踏", g.flattened(), "Goomba 未被踩扁");
        Asserts.eq("踩踏后玩家未受伤", w.player.life.name(), Player.Life.ALIVE.name());
        Asserts.eq("踩踏反弹速度 -4（asm:11512 SBnce，非 11478 的 -3）",
                w.player.vy, World.STOMP_BOUNCE_SPEED);
        Asserts.eq("STOMP_BOUNCE_SPEED 就是 -4", World.STOMP_BOUNCE_SPEED, -4);

        // 反向：上升中同样重叠 → 受伤（asm:11379 bmi 分支）
        World w2 = new World(w11);
        for (int i = 0; i < 60; i++) {
            w2.step(Input.NONE);
        }
        while (w2.frame() % 2 != 0) {
            w2.step(Input.NONE);
        }
        w2.player.form = Player.Form.BIG;
        w2.player.y = Fixed.of(Fixed.px(w2.player.y) - 40, 0);
        w2.player.vy = -2;
        w2.player.vyFraction = 0;
        w2.enemies.clear();
        Goomba g2 = new Goomba(w2.player.x, w2.player.boxBottom() - Goomba.BOX_H);
        w2.enemies.add(g2);
        w2.step(Input.NONE);
        Asserts.that("上升中重叠不判踩踏", !g2.flattened(), "Goomba 被误踩");
        Asserts.eq("上升中重叠玩家受伤", w2.player.form.name(), Player.Form.SMALL.name());
    }

    /**
     * 踢壳计分（asm:11347-11374 {@code HandlePECollisions} 的踢壳分支）。
     *
     * <p>与踩死敌人在同一个碰撞函数里，但是两条完全不同的路：
     * <ul>
     *   <li>点数控制码 = {@code StompChainCounter + 3}（asm:11367-11369）；</li>
     *   <li><b>不增加</b>连踩计数、<b>不增加</b>连踩计时（踢完就 {@code ExPEC}/{@code rts}）；</li>
     *   <li><b>不给</b>玩家 -4 反弹——原版这条分支根本不碰 {@code Player_Y_Speed}。</li>
     * </ul>
     *
     * <p>而且踢壳<b>与玩家是否在下落无关</b>：原版踢壳判定（asm:11347）排在
     * {@code ChkForPlayerInjury}（asm:11377）之前，玩家站着碰到壳也会踢出去。
     */
    private static void kickedShellScoring() {
        System.out.println("[World] 踢壳计分");

        Level w11 = LevelLoader.load(1, 1);
        World w = new World(w11);
        for (int i = 0; i < 60; i++) {
            w.step(Input.NONE);
        }
        while (!World.enemyCollisionOnFrame(w.frame())) {
            w.step(Input.NONE);
        }
        int landY = Fixed.px(w.player.y);

        // 先踩一次，把行走的龟打成静止的壳
        w.enemies.clear();
        Koopa k = new Koopa(w.player.x, landY - 32);
        w.enemies.add(k);
        w.player.y = Fixed.of(landY - 32, 0);
        w.player.vy = 2;
        w.player.vyFraction = 0;
        w.step(Input.NONE);
        Asserts.eq("前置：踩一次后变成静止的壳", k.state().name(), Koopa.State.SHELL.name());
        // 踩行走的乌龟只是缩壳、没被消灭，不该计入击杀数
        // （否则「击杀数」会虚高，烟花公式的输入就错了）
        Asserts.eq("踩龟缩壳不计入击杀数", w.killCount, 0);

        // 再碰一次：这次是踢壳，且玩家垂直速度为 0（不下落）也照样踢
        while (!World.enemyCollisionOnFrame(w.frame())) {
            w.step(Input.NONE);
        }
        int chainBefore = w.stompChainCounter;
        int floateyBefore = w.floateyNums.size();
        // 玩家盒是 [y+20, y+32]，壳盒是 [y, y+16]（走 Player.boxTop 反解）：
        // 直接把玩家 y 设为 k.y() 会让玩家盒整体落在壳盒下方，两盒不相交，踢不到。
        w.player.y = Fixed.of(Fixed.px(k.y()) - (w.player.boxTop() - Fixed.px(w.player.y)), 0);
        w.player.vy = 0;
        w.player.vyFraction = 0;
        w.step(Input.NONE);

        Asserts.eq("踢壳后变成滑行壳", k.state().name(), Koopa.State.SLIDING.name());
        Asserts.eq("踢壳不增加连踩计数", w.stompChainCounter, chainBefore);
        Asserts.eq("踢壳新增一个浮空数字", w.floateyNums.size(), floateyBefore + 1);
        Asserts.eq("踢壳点数控制码 = 连踩计数 + 3",
                w.floateyNums.get(floateyBefore).control, chainBefore + 3);
        Asserts.that("踢壳不给 -4 反弹（asm:11374 直接 rts）",
                w.player.vy != World.STOMP_BOUNCE_SPEED, "vy=" + w.player.vy);
        Asserts.eq("踢壳后玩家未受伤", w.player.life.name(), Player.Life.ALIVE.name());

        // 反向：踩「滑行中」的壳不算踢壳，走 EnemyStomped（asm:11352 asl 取 d7 为进位）
        while (!World.enemyCollisionOnFrame(w.frame())) {
            w.step(Input.NONE);
        }
        int chainBefore2 = w.stompChainCounter;
        w.player.y = Fixed.of(Fixed.px(k.y()) - 16, 0);
        w.player.vy = 2;
        w.player.vyFraction = 0;
        w.step(Input.NONE);
        Asserts.eq("踩滑行壳 → 停成静止的壳", k.state().name(), Koopa.State.SHELL.name());
        Asserts.eq("踩滑行壳累加连踩计数", w.stompChainCounter, chainBefore2 + 1);
        Asserts.eq("踩滑行壳给 -4 反弹", w.player.vy, World.STOMP_BOUNCE_SPEED);
    }

    /**
     * 在玩家身上叠一只 Goomba，制造必然碰撞。
     *
     * <p>玩家垂直速度为 0 → 原版不判踩踏（asm:11379-11380 要求速度为正），
     * 因此只会判成受伤。
     *
     * <p>摆位必须按真实盒算：玩家盒是 {@code [y+top, y+bottom]}，小 Mario 为
     * {@code [y+20, y+32]}；Goomba 盒是 {@code [y, y+16]}。「两者同 y」时两盒
     * <b>并不相交</b>（玩家盒整体落在怪盒下方），碰撞根本不会触发。
     * 这里把怪盒顶对齐到玩家盒底上方一整只怪的高度，使其落在玩家盒内。
     */
    private static void overlapGoomba(World w) {
        w.enemies.clear();
        w.enemies.add(new Goomba(w.player.x, w.player.boxBottom() - Goomba.BOX_H));
    }

    /** 本帧是否入队过某类事件。 */
    private static boolean hasEventOfType(World w, World.Event.Type type) {
        for (World.Event e : w.events) {
            if (e.type == type) {
                return true;
            }
        }
        return false;
    }

    /**
     * 踩敌计分（需求 S-03、asm:11440 {@code EnemyStomped} → 11500 {@code HandleStompedShellE}）。
     *
     * <p>原版不在敌人身上加分，而是在碰撞处理里按连踩计数结算：
     * 点数控制码 = {@code StompChainCounter + StompTimer}，随后 {@code StompTimer} 自增
     * （asm:11503-11508）。控制码经 {@link World#FLOATEY_POINTS} 换成分值，
     * 浮空数字存活 5 帧后才真正落账（asm:1284 {@code FloateyNumbersRoutine}）。
     */
    private static void stompChainScoring() {
        System.out.println("[World] 踩敌连击计分");

        Level w11 = LevelLoader.load(1, 1);
        World w = new World(w11);
        for (int i = 0; i < 60; i++) {
            w.step(Input.NONE);
        }
        int landY = Fixed.px(w.player.y);
        Asserts.eq("前置：连踩计数从 0 开始", w.stompChainCounter, 0);

        int[] expect = {100, 200, 400};
        for (int k = 0; k < expect.length; k++) {
            // 隔帧解算：等到本帧会判敌人碰撞
            while (!World.enemyCollisionOnFrame(w.frame())) {
                w.step(Input.NONE);
            }
            // 悬在敌人正上方下落：既不落地（落地会清零连踩计数），又满足 vy>0。
            // 怪盒 [y, y+16] 必须落进玩家盒 [y+20, y+32]，故按盒底反推怪位置。
            w.player.y = Fixed.of(landY - 32, 0);
            w.player.vy = 2;
            w.player.vyFraction = 0;
            Goomba g = new Goomba(w.player.x, w.player.boxBottom() - Goomba.BOX_H);
            w.enemies.clear();
            w.enemies.add(g);

            int scoreBefore = w.score;
            w.step(Input.NONE);
            Asserts.that("第 " + (k + 1) + " 只被踩扁", g.flattened(), "未被踩");
            // 踩扁计入击杀数（自定义烟花公式的输入之一）。Goomba 被踩后
            // 走 flatTimer 倒计时、alive 仍为 true，所以这里验的是 Enemy.defeated()
            // 的口径：压扁中也算消灭。
            Asserts.eq("第 " + (k + 1) + " 只计入击杀数", w.killCount, k + 1);

            // 前几次的浮空数字还在屏上（显示 43 帧），所以看最新那个
            FloateyNum latest = w.floateyNums.get(w.floateyNums.size() - 1);
            Asserts.eq("第 " + (k + 1) + " 次踩敌新增一个浮空数字",
                    w.floateyNums.size(), k + 1);
            Asserts.eq("第 " + (k + 1) + " 次点数控制码 = 连踩计数", latest.control, k + 1);
            Asserts.eq("第 " + (k + 1) + " 次浮空数字文字", latest.text(),
                    Integer.toString(expect[k]));

            // 清掉被踩扁的敌人：踩踏后玩家被弹回原位，会和扁敌的包围盒重叠，
            // 而本节只验证连击计分，不验证「扁敌是否还伤人」，故移除以免互相干扰。
            w.enemies.clear();

            // 浮空数字出现 5 帧后才落账（asm:1289-1313），当帧不能加分
            Asserts.eq("踩中当帧不加分", w.score, scoreBefore);
            for (int i = 0; i < 5; i++) {
                w.step(Input.NONE);
            }
            Asserts.eq("5 帧后得 " + expect[k] + " 分", w.score - scoreBefore, expect[k]);
        }

        // 落地清零连踩计数（asm:12021 LandPlyr）
        Asserts.that("连踩计数已累加到 3", w.stompChainCounter >= 3,
                "actual=" + w.stompChainCounter);
        // 踩完被弹起，要等它落回地面；落地那一帧清计数
        for (int i = 0; i < 120 && !w.player.landedThisFrame; i++) {
            w.step(Input.NONE);
        }
        Asserts.that("后置：玩家已落地", w.player.landedThisFrame, "120 帧内没落地");
        Asserts.eq("落地后连踩计数清零", w.stompChainCounter, 0);

        // 控制码上限 $0b；$0b 不加分而是加命（asm:1310-1313）
        World oneUp = new World(w11);
        int livesBefore = oneUp.lives;
        oneUp.makeFloateyNum(0x20, 0, 0);
        Asserts.eq("超出上限的控制码被夹到 $0b", oneUp.floateyNums.get(0).control, 0x0b);
        Asserts.eq("控制码 $0b 显示为 1UP", oneUp.floateyNums.get(0).text(), "1UP");
        for (int i = 0; i < 6; i++) {
            oneUp.step(Input.NONE);
        }
        Asserts.eq("控制码 $0b 加到命数而非分数", oneUp.lives, livesBefore + 1);
        Asserts.eq("控制码 $0b 不加分", oneUp.score, 0);
    }

    /** 期望抛 {@link IllegalArgumentException}。 */
    private static boolean throwsIae(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }


    /**
     * 死亡流程闭环，照 asm:11428 KillPlayer / asm:5767 PlayerDeath / asm:2907 PlayerLoseLife。
     *
     * <p>回归的是「撞敌后永久假死」：life 置 DYING 却没有任何后续，
     * 玩家变成一具还能移动的尸体，撞到墙就永远卡住——用户实测报的「走一会走不动」。
     */
    private static void deathLifecycle() {
        World w = new World(LevelLoader.load(1, 1));
        Player p = w.player;

        // 1) 小 Mario 撞敌即死：复制 hurtPlayer 的判定前置（无敌计时为 0、子程序为常规控制）
        p.form = Player.Form.SMALL;
        p.life = Player.Life.ALIVE;
        w.gameEngineSubroutine = World.SUB_PLAYER_CTRL;
        w.killPlayer();
        Asserts.that("致死即置 DYING", p.life == Player.Life.DYING, "life=" + p.life);
        Asserts.eq("致死计入死亡次数", w.deaths, 1);
        // 同一局里再调一次不应重复计数（致死已置 DYING，属重复调用）
        w.killPlayer();
        Asserts.eq("重复致死不重复计数", w.deaths, 1);
        Asserts.that("致死切到死亡子程序 $0b", w.gameEngineSubroutine == 0x0b,
                "sub=" + w.gameEngineSubroutine);
        Asserts.that("致死竖直速度 $fc(-4) 向上弹", p.vy == -4, "vy=" + p.vy);
        Asserts.that("致死清零水平速度", p.vx == 0, "vx=" + p.vx);

        // 2) 死亡前 15 帧冻结（TimerControl 从 $ff 减到 $f0 之前不下落）
        int y0 = p.y;
        w.step(Input.NONE);
        Asserts.that("死亡冻结期位置不变", p.y == y0, "y=" + p.y + " y0=" + y0);
        Asserts.that("死亡冻结期子程序仍为 $0b", w.gameEngineSubroutine == 0x0b,
                "sub=" + w.gameEngineSubroutine);

        // 3) 掉出屏幕下沿后扣命并重生回出生点
        int lives0 = w.lives;
        for (int i = 0; i < 500 && p.life != Player.Life.ALIVE; i++) {
            w.step(Input.NONE);
        }
        Asserts.that("死亡后回到存活", p.life == Player.Life.ALIVE, "life=" + p.life);
        Asserts.that("死亡扣一条命", w.lives == lives0 - 1, "lives=" + w.lives);
        Asserts.that("重生回出生 x=40", Fixed.px(p.x) == 0x28, "x=" + Fixed.px(p.x));
        Asserts.that("重生回地面 y=176", Fixed.px(p.y) == 0xb0, "y=" + Fixed.px(p.y));
        Asserts.that("重生退回小 Mario", p.form == Player.Form.SMALL, "form=" + p.form);
        Asserts.that("重生子程序回常规控制", w.gameEngineSubroutine == World.SUB_PLAYER_CTRL,
                "sub=" + w.gameEngineSubroutine);

        // 4) 掉坑判死（asm:5625 PlayerHole）：否则会无限下落
        World w2 = new World(LevelLoader.load(1, 1));
        w2.player.y = Fixed.of(600, 0);
        w2.player.life = Player.Life.ALIVE;
        w2.step(Input.NONE);
        Asserts.that("掉出屏幕下沿判死", w2.player.life == Player.Life.DYING,
                "life=" + w2.player.life);
    }

    /**
     * 命数与 Game Over：初始命数、死亡扣命到负数、以及 Game Over 后世界必须停住。
     *
     * <p><b>为什么是 2 而不是 3</b>：asm:2722-2723 把 {@code NumberofLives} 置
     * {@code $02}，显示时再 {@code adc #$01}（asm:1724-1726）——屏幕上是「×3」，
     * 内存里是 2。掉命走 {@code dec} + {@code bpl}（asm:2913-2917），
     * 所以 2→1→0 都还能继续，0→-1 才 Game Over，正好死三次。
     * 早先直接把内存值写成 3，玩家实际有 4 条命，用户实测「命数不对」。
     *
     * <p><b>为什么 Game Over 后要冻结</b>：旧实现在命数见底后只是置
     * {@code gameOver}，{@code step()} 照常往下走，Mario 无限往屏幕外掉、
     * 计时器继续跳（实测 300 帧内 y 从 1026 掉到 2296）。原版此时进
     * {@code GameOverMode}（asm:2947），游戏本身不再推进。
     */
    private static void gameOverAndLives() {
        System.out.println("[World] 命数与 Game Over");

        World w = new World(LevelLoader.load(1, 1));
        Asserts.eq("初始命数内存值为 2（显示 ×3）", w.lives, 2);
        Asserts.that("开局不是 Game Over", !w.gameOver, "gameOver=" + w.gameOver);

        // 逐次走真实掉坑判死路径，数到第几次才 Game Over
        int deaths = 0;
        for (int round = 0; round < 5 && !w.gameOver; round++) {
            int before = w.lives;
            w.player.y = Fixed.of(600, 0);
            w.player.life = Player.Life.ALIVE;
            for (int i = 0; i < 900 && w.lives == before && !w.gameOver; i++) {
                w.step(Input.NONE);
            }
            if (w.lives != before || w.gameOver) {
                deaths++;
            }
        }
        Asserts.eq("死三次才 Game Over（不是四次）", deaths, 3);
        Asserts.eq("Game Over 时命数为 -1", w.lives, -1);
        Asserts.that("Game Over 标志已置", w.gameOver, "gameOver=" + w.gameOver);

        // Game Over 后世界必须停住：帧数与玩家位置都不再变
        int f0 = w.frame();
        int y0 = w.player.y;
        for (int i = 0; i < 300; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("Game Over 后帧计数停住", w.frame(), f0);
        Asserts.eq("Game Over 后玩家不再下落", w.player.y, y0);
    }

    /**
     * 侧面碰撞计时器必须逐帧递减。
     *
     * <p><b>为什么</b>：asm:787-800 {@code DecTimers} 用 {@code Timers} 表统一递减，
     * {@code SideCollisionTimer}（asm:88 记 {@code $0785}，相对基址 {@code $0780}
     * 下标 5）落在帧计时器段（下标 ≤ {@code $14}），所以是<b>每帧减 1</b>。
     * 本项目早先只在 {@code Player.impedePlayerMove} 里置 {@code $10}，
     * 全工程没有任何一处递减，于是：
     * <ul>
     *   <li>{@code Camera.scrollAmount} 见非零直接 {@code return 0}（asm:5389），摄像机永不滚；</li>
     *   <li>玩家却能继续右行，一路走出屏幕。</li>
     * </ul>
     * 用户实测现象：「吃完蘑菇后走到最右边，画面就不跟着动了」。
     * 实测漏递减时 {@code screenX} 涨到 591px 且 {@code leftBound} 卡在 131 不动。
     */
    private static void sideCollisionTimerExpires() {
        System.out.println("[World] 侧面碰撞计时器逐帧递减");

        World w = new World(LevelLoader.load(1, 1));
        w.player.sideCollisionTimer = Tuning.SIDE_COLLISION_TIMER;
        for (int i = 0; i < Tuning.SIDE_COLLISION_TIMER; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("置 $10 后走 16 帧应归零", w.player.sideCollisionTimer, 0);

        // 端到端：一路右行并周期性起跳（模拟越水管），撞墙后摄像机必须能继续滚。
        World run = new World(LevelLoader.load(1, 1));
        int firstCollide = -1;
        int boundAtCollide = -1;
        for (int f = 0; f < 900; f++) {
            boolean jump = (f % 40) < 16;
            run.step(new Input(false, true, false, false, true, jump));
            boolean colliding = (run.player.collisionBits & 0x03) != 0;
            if (colliding && firstCollide < 0) {
                firstCollide = f;
                boundAtCollide = run.camera.leftBound();
            }
        }
        Asserts.that("过程中确实发生过侧面碰撞", firstCollide >= 0,
                "firstCollide=" + firstCollide);
        Asserts.that("撞墙后摄像机继续滚动", run.camera.leftBound() > boundAtCollide + 32,
                "bound " + boundAtCollide + " -> " + run.camera.leftBound());
        int screenX = Fixed.px(run.player.x) - run.camera.leftBound();
        Asserts.that("玩家不会被甩出屏幕（screenX < 256）", screenX < 256, "screenX=" + screenX);
    }

    /**
     * 复活后必须重新要回区域 BGM。
     *
     * <p>死亡曲（{@code DIE}）是一次性的，播完即静音。原版复活进关卡时音乐引擎
     * 按区域重取曲目；本项目若不发这条事件，UI 层无从知道该换回来，
     * 表现为「死一次背景音乐就没了」。
     */
    private static void respawnRestoresAreaMusic() {
        System.out.println("[World] 复活要回区域 BGM");
        World w = new World(LevelLoader.load(1, 1));
        int marks = w.events.size();

        // 走真实掉坑判死路径，等命数扣一次触发 respawn
        w.player.y = Fixed.of(600, 0);
        w.player.life = Player.Life.ALIVE;
        int lives0 = w.lives;
        for (int i = 0; i < 900 && w.lives == lives0; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("已扣一命", w.lives, lives0 - 1);

        boolean sawDie = false;
        boolean sawRespawn = false;
        for (int i = marks; i < w.events.size(); i++) {
            World.Event e = w.events.get(i);
            if (e.type == World.Event.Type.SOUND && "die".equals(e.detail)) {
                sawDie = true;
            }
            if (e.type == World.Event.Type.SOUND && "respawn".equals(e.detail)) {
                sawRespawn = true;
            }
        }
        Asserts.that("死亡时发了 die 事件", sawDie, "没有 die 事件");
        Asserts.that("复活时发了 respawn 事件", sawRespawn,
                "没有 respawn 事件 → 死亡曲播完就永久静音");
    }

    /**
     * 地上的金币瓦片要能被吃到，照 asm:11952/11982/11992/12070 {@code CheckForCoinMTiles}
     * → asm:12123 {@code HandleCoinMetatile} → asm:7409 写空瓦片 + {@code GiveOneCoin}。
     *
     * <p><b>回归的是「金币只能看不能吃」</b>：修复前 {@code addCoin()} 只有问号块出币
     * 那一条路径会调用，玩家走到金币格上什么都不发生，瓦片也一直是 {@code $c2}，
     * 1-2 的 17 枚金币因此全部不可拾取。
     *
     * <p>摆位依据小马里奥的块缓冲几何（group=2 → adder=$0e，侧面探点 y=py+$18，
     * 行号 =(probeY-$20)/16）：要命中 (tx,ty) 就取 {@code py=ty*16+8}、
     * {@code px=tx*16-2}，此时侧面探点正好落在该格。
     */
    private static void coinTilePickup() {
        System.out.println("[World] 金币瓦片可拾取");

        World w = new World(LevelLoader.load(1, 2));
        TileMap m = w.tileMap;

        int before = w.coins;
        int hit = 0;
        int total = 0;
        for (int ty = 0; ty < m.height(); ty++) {
            for (int tx = 0; tx < m.width(); tx++) {
                int t = m.tileAt(tx, ty);
                if (t != Player.COIN_TILE && t != Player.WATER_COIN_TILE) {
                    continue;
                }
                total++;
                w.player.x = (tx * 16 - 2) * Fixed.PIXEL;
                w.player.y = (ty * 16 + 8) * Fixed.PIXEL;
                w.player.coinTx = -1;
                w.player.coinTy = -1;
                int c0 = w.coins;
                w.step(Input.NONE);
                if (w.coins == c0 + 1 && m.tileAt(tx, ty) == 0) {
                    hit++;
                }
            }
        }
        Asserts.that("1-2 里确实有金币瓦片", total > 0, "一枚都找不到");
        Asserts.eq("1-2 每枚金币都能拾取并擦掉瓦片", hit, total);
        Asserts.eq("拾取金币后总数对得上", w.coins - before, total);

        // 走过金币格时也应拾取。1-2 的金币都在 ty3/ty6 的高处，站着走不到，
        // 所以在贴着地面的那一行（站立时侧面探点落在 ty10）放一枚再走过去。
        World w2 = new World(LevelLoader.load(1, 2));
        int cx = 40;
        int cy = 10;
        Asserts.that("测试格下方是地面",
                w2.tileMap.collisionAt(cx, cy + 1) == TileMap.Collision.SOLID,
                "下方不是 SOLID，摆位前提不成立");
        w2.tileMap.setTile(cx, cy, Player.COIN_TILE, TileMap.Collision.PASSABLE);
        int coins0 = w2.coins;
        w2.player.x = (cx - 3) * 16 * Fixed.PIXEL;
        w2.player.y = (11 * 16 - 32 + 16) * Fixed.PIXEL;   // 站在地面上
        w2.player.coinTx = -1;
        w2.player.coinTy = -1;
        for (int i = 0; i < 60; i++) {
            w2.step(new Input(false, true, false, false, true, false));
        }
        Asserts.that("走过去也能吃到金币", w2.coins > coins0,
                "走了 60 帧金币仍是 " + w2.coins);
        Asserts.eq("走过的金币瓦片被擦掉", w2.tileMap.tileAt(cx, cy), 0);

        int coinsAfter = w2.coins;
        for (int i = 0; i < 10; i++) {
            w2.step(Input.NONE);
        }
        Asserts.eq("擦掉的金币不会重复计数", w2.coins, coinsAfter);
    }

    /**
     * 全部 32 关的金币瓦片都要能拾取（1-2 之外的关卡不能有同类缺陷）。
     *
     * <p>摆位与 {@link #coinTilePickup()} 同口径：{@code px=tx*16-2, py=ty*16+8}
     * 让小马里奥的侧面探点落在金币格上，再走一帧真实 {@code World#step}。
     *
     * <p>13 个关卡解码后没有散落金币瓦片（1-1、1-4、2-1、3-1、4-4、5-1、6-2、6-4、
     * 7-1、7-4、8-2、8-3、8-4），核对过它们的对象流里确实没有 {@code IDX_ROW_COINS}
     * 行对象——这些关的金币在问号块/砖块里，不走这条路。故断言分两层：逐关
     * {@code hit == total}（覆盖率），以及全关总数快照 348（防解码器漏行导致总数悄悄变 0）。
     */
    private static void coinTileAllLevels() {
        System.out.println("[World] 全部关卡金币瓦片可拾取");

        int grandTotal = 0;
        int grandHit = 0;
        int levelsWithCoins = 0;
        StringBuilder misses = new StringBuilder();
        for (Level lv : LevelLoader.all()) {
            World world = new World(lv);
            TileMap m = world.tileMap;
            int total = 0;
            int hit = 0;
            for (int ty = 0; ty < m.height(); ty++) {
                for (int tx = 0; tx < m.width(); tx++) {
                    int t = m.tileAt(tx, ty);
                    if (t != Player.COIN_TILE && t != Player.WATER_COIN_TILE) {
                        continue;
                    }
                    total++;
                    world.player.x = (tx * 16 - 2) * Fixed.PIXEL;
                    world.player.y = (ty * 16 + 8) * Fixed.PIXEL;
                    world.player.coinTx = -1;
                    world.player.coinTy = -1;
                    int c0 = world.coins;
                    world.step(Input.NONE);
                    if (world.coins == c0 + 1 && m.tileAt(tx, ty) == 0) {
                        hit++;
                    }
                }
            }
            grandTotal += total;
            grandHit += hit;
            if (total > 0) {
                levelsWithCoins++;
            }
            if (hit != total) {
                misses.append(lv.id()).append("(hit=").append(hit)
                        .append("/total=").append(total).append(") ");
            }
        }
        Asserts.that("有金币瓦片的关卡不止 1-2", levelsWithCoins >= 19,
                "只有 " + levelsWithCoins + " 关有金币瓦片");
        Asserts.that("每关金币瓦片都能拾取", misses.length() == 0,
                "有漏掉的关卡：" + misses);
        Asserts.eq("全关金币瓦片总数（ROM 数据快照）", grandTotal, 348);
        Asserts.eq("全关金币实际拾取数", grandHit, grandTotal);
    }

    /**
     * 道具实体：$c1 蘑菇块 / $5f 金币块 / 隐藏 1-up 的产出与拾取。
     *
     * <p>数值全部来自 asm:7126 {@code SetupPowerUp} 与 asm:11244
     * {@code HandlePowerUpCollision}，不是编的。
     */
    /**
     * 顶砖的表现层：大马里奥顶碎砖要飞出碎块（asm:7380 {@code BrickShatter} →
     * asm:7417 {@code SpawnBrickChunks}），小马里奥只把砖顶得上弹（asm:7482
     * {@code BouncingBlockHandler}）。
     *
     * <p><b>回归的是「零反馈」这个 bug</b>：修复前砖块在一帧内直接置 0，
     * 上方既没有碎块也没有位移，实测 20 帧内像素变化为 0。
     */
    private static void brickShatterAndBump() {
        System.out.println("[World] 顶砖的视觉反馈");

        // 找 1-1 里第一块可顶碎的砖
        World w = new World(LevelLoader.load(1, 1));
        int bx = -1, by = -1;
        outer:
        for (int ty = 0; ty < w.tileMap.height(); ty++) {
            for (int tx = 0; tx < w.tileMap.width(); tx++) {
                if (w.tileMap.collisionAt(tx, ty) == TileMap.Collision.BREAKABLE) {
                    bx = tx;
                    by = ty;
                    break outer;
                }
            }
        }
        Asserts.that("1-1 里能找到可顶碎的砖", bx >= 0, "没找到 BREAKABLE 瓦片");

        // ---- 地下关的砖（metatile $52）必须同样可顶碎 ----
        //
        // 回归的 bug：$52 曾被归为 SOLID（注释称「地形与砖共用此 metatile，暂按实心」），
        // 结果 1-2 里 584 块砖三种形态全顶不碎、连上弹都没有。
        // 原版明确把 $52 算可破坏砖：asm:2049-2050 的
        //   cmp #$51 / beq  ;breakable brick w/ line
        //   cmp #$52 / beq  ;breakable brick w/o line
        // 与 BrickMetatiles 第 3、4 项（asm:4058）一致。
        World ug = new World(LevelLoader.load(1, 2));
        int ux = -1, uy = -1;
        outer2:
        for (int ty = 0; ty < ug.tileMap.height(); ty++) {
            for (int tx = 0; tx < ug.tileMap.width(); tx++) {
                if (ug.tileMap.tileAt(tx, ty) == 0x52) {
                    ux = tx;
                    uy = ty;
                    break outer2;
                }
            }
        }
        Asserts.that("1-2 里能找到 $52 砖", ux >= 0, "没找到 metatile $52");
        Asserts.eq("地下关的 $52 归可破坏砖", ug.tileMap.collisionAt(ux, uy).name(), "BREAKABLE");

        ug.player.form = Player.Form.FIRE;
        ug.player.headBumpTx = ux;
        ug.player.headBumpTy = uy;
        ug.stepBlockBump();
        Asserts.eq("火焰马里奥在 1-2 顶碎 $52 砖", ug.tileMap.collisionAt(ux, uy).name(), "PASSABLE");
        Asserts.eq("碎块对象数 = 2", ug.brickChunks.size(), 2);

        // 小马里奥在 1-2 顶同一块砖：不碎、只上弹（形态区分在哪个关口都一样）
        World ugSmall = new World(LevelLoader.load(1, 2));
        ugSmall.player.form = Player.Form.SMALL;
        ugSmall.player.headBumpTx = ux;
        ugSmall.player.headBumpTy = uy;
        ugSmall.stepBlockBump();
        Asserts.eq("小马里奥在 1-2 顶不碎 $52 砖",
                ugSmall.tileMap.collisionAt(ux, uy).name(), "BREAKABLE");
        Asserts.eq("小马里奥在 1-2 只上弹", ugSmall.blockBumps.size(), 1);

        // 大马里奥：砖碎，飞出两列碎块
        w.player.form = Player.Form.BIG;
        w.player.headBumpTx = bx;
        w.player.headBumpTy = by;
        w.stepBlockBump();
        Asserts.eq("顶碎后砖块被移除", w.tileMap.collisionAt(bx, by).name(), "PASSABLE");
        Asserts.eq("碎块对象数 = 2（每对象画左右各一片 = 4 片）", w.brickChunks.size(), 2);

        BrickChunk top = w.brickChunks.get(0);
        BrickChunk bottom = w.brickChunks.get(1);
        Asserts.that("下面那片的初速比上面那片的绝对值小（$fa 与 $fc）",
                top.vy() < bottom.vy(), "top.vy=" + top.vy() + " bottom.vy=" + bottom.vy());

        int ox = bx * 16;
        int y0 = top.topPx();
        // 左右两片必须向相反方向分开：原版只给一个左移速度，右片靠镜像摆放
        Asserts.eq("起始时左片在原位", top.leftPieceX(), ox);
        Asserts.eq("起始时右片 = 原位 + 6（asm:14200 的 +6 偏移）", top.rightPieceX(), ox + 6);

        w.stepBlockEffects();
        Asserts.that("左片向左移动", top.leftPieceX() < ox, "left=" + top.leftPieceX());
        Asserts.that("右片向右移动", top.rightPieceX() > ox + 6, "right=" + top.rightPieceX());
        Asserts.that("碎块向上飞", top.topPx() < y0, "y " + y0 + " -> " + top.topPx());

        // 落到屏幕外必须被回收，否则碎块会永久堆积
        int guard = 0;
        while (!w.brickChunks.isEmpty() && guard++ < 400) {
            w.stepBlockEffects();
        }
        Asserts.that("碎块落地后被回收", w.brickChunks.isEmpty(), "还剩 " + w.brickChunks.size() + " 个");

        // 小马里奥：砖不碎，但要上弹一下再落回
        World small = new World(LevelLoader.load(1, 1));
        small.player.form = Player.Form.SMALL;
        small.player.headBumpTx = bx;
        small.player.headBumpTy = by;
        small.stepBlockBump();
        Asserts.eq("小马里奥顶不碎砖", small.tileMap.collisionAt(bx, by).name(), "BREAKABLE");
        Asserts.eq("小马里奥顶砖：产生 1 个上弹对象", small.blockBumps.size(), 1);
        Asserts.eq("上弹起点无位移", small.bumpOffsetPx(bx, by), 0);

        small.stepBlockEffects();
        Asserts.that("上弹后砖块向上位移（负值）", small.bumpOffsetPx(bx, by) < 0,
                "offset=" + small.bumpOffsetPx(bx, by));

        guard = 0;
        while (!small.blockBumps.isEmpty() && guard++ < 200) {
            small.stepBlockEffects();
        }
        Asserts.that("上弹结束后砖块回原位", small.bumpOffsetPx(bx, by) == 0,
                "offset=" + small.bumpOffsetPx(bx, by));
    }

    private static void powerUpItems() {
        System.out.println("[World] 道具实体");

        // 道具从块顶升起，rise 16 像素后才可交互（asm:7157-7161 的 state 到 $11）
        Item m = Item.spawnedFromBlock(Item.Type.MUSHROOM, 100, 96);
        TileMap map = new TileMap(32, 15);
        Asserts.eq("蘑菇种类码 = $00（PowerUpType）", m.type.code, 0x00);
        Asserts.that("刚生成时处于上升段、不可吃", m.isRising() && !m.isMoving(),
                "moving=" + m.isMoving() + " rising=" + m.isRising());

        int guard = 0;
        while (m.isRising() && guard++ < 200) {
            m.step(0, 0, map);
        }
        Asserts.that("上升 16 像素后转为可移动", m.isMoving(), "上升未结束，state=" + m.state);

        // 道具必须与瓦片/玩家共用同一坐标系。
        // 曾经的 bug：Item 内部按「行号 × 16 = 像素 y」算，而玩家与 TileMap 的世界 y
        // 是「32（状态栏）+ 行号 × 16」。结果蘑菇静置盒底 = 176，比地表 208 高 32px，
        // 悬在半空，站着的小马里奥（盒 [196,208]）根本吃不到，只有跳起来才碰得上。
        {
            TileMap real = LevelLoader.load(1, 1).tileMap();
            // 行 11 是地上关地表，其世界像素顶 = 32 + 11*16 = 208
            Item shroom = Item.spawnedFromBlock(Item.Type.MUSHROOM, 200, 32 + 11 * 16);
            int steps = 0;
            while (steps++ < 400 && !shroom.dead) {
                shroom.step(0, 0, real);
            }
            Asserts.eq("蘑菇静止盒底 = 行 11 地表 208", shroom.bottomPx(), 208);

            // 站在地上的玩家与蘑菇<b>同列</b>时必须盒相交（否则就是吃不到）
            World wStand = new World(LevelLoader.load(1, 1));
            wStand.player.form = Player.Form.SMALL;
            wStand.player.x = Fixed.of(shroom.leftPx(), 0);
            Asserts.that("站立玩家盒底 = 208（脚踩地表）",
                    wStand.player.boxBottom() == 208,
                    "boxBottom=" + wStand.player.boxBottom());
            Asserts.that("站着就能吃到蘑菇（盒相交）",
                    shroom.overlaps(wStand.player.boxLeft(), wStand.player.boxTop(),
                            wStand.player.boxRight(), wStand.player.boxBottom()),
                    "蘑菇盒=[" + shroom.leftPx() + "," + shroom.topPx() + ","
                            + shroom.rightPx() + "," + shroom.bottomPx() + ") 与玩家盒 ["
                            + wStand.player.boxLeft() + "," + wStand.player.boxTop() + ","
                            + wStand.player.boxRight() + "," + wStand.player.boxBottom() + ") 不相交");
        }

        // 吃蘑菇：小 → 大，并加 1000 分（asm:11246-11247 控制码 6）
        World w = new World(LevelLoader.load(1, 1));
        w.player.form = Player.Form.SMALL;
        w.player.life = Player.Life.ALIVE;
        int score0 = w.score;
        Item ready = Item.spawnedFromBlock(Item.Type.MUSHROOM, 0, 0);
        while (ready.isRising() && guard++ < 400) {
            ready.step(0, 0, map);
        }
        // 直接把道具挪到玩家身上，避免依赖关卡地形把玩家送到蘑菇旁。
        // 道具盒是 [y, y+16]、玩家盒是 [y+20, y+32]（小 Mario），同 y 摆放互不相交；
        // 按盒底反解，让道具整个落进玩家盒内。
        ready.x = w.player.x;
        ready.y = Fixed.of(w.player.boxBottom() - Item.SIZE, 0);
        w.items.add(ready);
        w.step(Input.NONE);
        Asserts.that("吃蘑菇后变大", w.player.form == Player.Form.BIG, "form=" + w.player.form);
        // 1000 分走 FloateyNum（asm:1289-1313 的 5 帧延迟落账），不是即时加
        for (int i = 0; i < 8; i++) {
            w.step(Input.NONE);
        }
        Asserts.that("吃蘑菇加 1000 分", w.score - score0 >= 1000,
                "加分=" + (w.score - score0));
        Asserts.that("蘑菇被移除", w.items.isEmpty(), "剩余 " + w.items.size() + " 个道具");

        // 大火吃火花 → 火球马里奥（asm:11258-11262：status 已为 1 时置 $02）
        World w2 = new World(LevelLoader.load(1, 1));
        w2.player.form = Player.Form.BIG;
        w2.player.life = Player.Life.ALIVE;
        Item flower = Item.spawnedFromBlock(Item.Type.FIRE_FLOWER, 0, 0);
        int g2 = 0;
        while (flower.isRising() && g2++ < 400) {
            flower.step(0, 0, map);
        }
        flower.x = w2.player.x;
        flower.y = Fixed.of(w2.player.boxBottom() - Item.SIZE, 0);
        w2.items.add(flower);
        w2.step(Input.NONE);
        Asserts.that("大火吃火花变火球马里奥", w2.player.form == Player.Form.FIRE, "form=" + w2.player.form);

        // 1-up 蘑菇加命而不变身（asm:11253 SetFor1Up）
        World w3 = new World(LevelLoader.load(1, 1));
        w3.player.form = Player.Form.SMALL;
        w3.player.life = Player.Life.ALIVE;
        int lives0 = w3.lives;
        Item oneUp = Item.spawnedFromBlock(Item.Type.ONE_UP, 0, 0);
        int g3 = 0;
        while (oneUp.isRising() && g3++ < 400) {
            oneUp.step(0, 0, map);
        }
        oneUp.x = w3.player.x;
        oneUp.y = Fixed.of(w3.player.boxBottom() - Item.SIZE, 0);
        w3.items.add(oneUp);
        w3.step(Input.NONE);
        Asserts.eq("1-up 加一条命", w3.lives, lives0 + 1);
        Asserts.that("1-up 不变身", w3.player.form == Player.Form.SMALL, "form=" + w3.player.form);

        // 顶 $c1 块出道具：这是 Bug3 的直接回归
        World w4 = new World(LevelLoader.load(1, 1));
        for (int tx = 0; tx < w4.tileMap.width() && w4.items.isEmpty(); tx++) {
            for (int ty = 0; ty < w4.tileMap.height(); ty++) {
                if (w4.tileMap.tileAt(tx, ty) == 0xc1) {
                    w4.player.headBumpTx = tx;
                    w4.player.headBumpTy = ty;
                    w4.stepBlockBump();
                    break;
                }
            }
        }
        Asserts.that("顶 $c1 块有道具产出", !w4.items.isEmpty(),
                "1-1 里顶了 $c1 块却没有道具");
        if (!w4.items.isEmpty()) {
            Asserts.that("$c1 块产出的是蘑菇或火花",
                    w4.items.get(0).type == Item.Type.MUSHROOM
                            || w4.items.get(0).type == Item.Type.FIRE_FLOWER,
                    "type=" + w4.items.get(0).type);
        }
    }

    /**
     * 旗杆之后的演出链：烟花 → 计时换分 → 升旗 → 收尾 → 切下一关。
     *
     * <p>状态机照 asm:10453 {@code RunStarFlagObj} 的五步子程序表。
     */
    private static void flagRaiseAndNextArea() {
        System.out.println("[World] 升旗与切关");

        // 走真实路径：抓住旗杆 → 滑下 → 右行进城堡 → 升旗五步。
        // 不直接改 exitPhase/flagTask，否则测的是自造的中间态而不是游戏本身。
        World w = new World(LevelLoader.load(1, 1));
        int poleCol = -1;
        for (int tx = 0; tx < w.tileMap.width(); tx++) {
            if (w.tileMap.tileAt(tx, 0) == 0x24) {
                poleCol = tx;
                break;
            }
        }
        Asserts.that("1-1 能扫到旗杆列", poleCol >= 0, "poleCol=" + poleCol);
        w.player.x = Fixed.of(poleCol * 16 - w.player.boxWidth(), 0);
        w.player.y = Fixed.of(0x18, 0);
        int g0 = 0;
        while (!w.levelComplete && g0++ < 2000) {
            w.step(Input.NONE);
        }
        Asserts.that("抓杆后演出走到本关完成", w.levelComplete, "跑了 " + g0 + " 帧仍未完成");
        Asserts.that("进城堡后升旗流程启动", w.flagTask != World.FlagTask.IDLE,
                "flagTask 仍为 IDLE");

        // ---- 烟花发数：自定义综合规则 ----
        // 注意：原版 asm:10467 GameTimerFireworks 只看时间末位（1/3/6 → 1/3/6 发）。
        // 这里按用户要求叠加「无死亡 / 击杀数 / 金币」加成，是**有意偏离复刻**
        // （FireworksCounter 在全反汇编里只有 5 处引用，没有任何一处读命数/金币/杀敌）。
        // 下面逐项验算四个输入各自的贡献，任何一项回归都会立刻红。
        World f = new World(LevelLoader.load(1, 1));
        f.timeLeft = 343;                       // 尾数 3 → 基数 3
        f.exitPhase = World.ExitPhase.DONE;
        f.flagTask = World.FlagTask.FIREWORKS;
        f.fireworksCounter = -1;
        f.flagTaskTick();
        // 新开一局 deaths=0、coins=0、killCount=0 → 只剩「无死亡 +2」
        Asserts.eq("尾数3：基数3 + 无死亡2 = 5 发", f.fireworksCounter, 5);
        Asserts.eq("5 发时表偏移 = 6-5 = 1", f.fireworksState, 1);

        Asserts.eq("尾数1：1 + 2 = 3 发", fireworkCountFor(1, 0, 0, 0), 3);
        Asserts.eq("尾数1 的表偏移 = 3", fireworkStateFor(1, 0, 0, 0), 3);
        // 尾数 6 的基数是 6，加 2 后被上限拉回 6
        Asserts.eq("尾数6：6 + 2 封顶 = 6 发", fireworkCountFor(6, 0, 0, 0), 6);
        Asserts.eq("尾数6 的表偏移 = 0", fireworkStateFor(6, 0, 0, 0), 0);
        // 末位不是 1/3/6 时基数为 0，只剩加成
        Asserts.eq("尾数8：基数0 + 无死亡2 = 2 发", fireworkCountFor(8, 0, 0, 0), 2);
        Asserts.eq("尾数8 的表偏移 = 6-2 = 4", fireworkStateFor(8, 0, 0, 0), 4);

        // 上限：爆炸位置表 FireworksXPosData/YPosData 各只有 6 项（asm:8627-8632），
        // idx = counter + state 必须落在 0..5，故发数不可能超过 6。
        Asserts.eq("加成拉满也不超过 6 发", fireworkCountFor(6, 0, 99, 99), 6);

        // 死亡：死过一次就没有「无死亡」那 2 发
        Asserts.eq("死过1次：尾数3 = 3 发", fireworkCountFor(3, 1, 0, 0), 3);
        // 击杀：每 10 个 +1，最多 +2
        Asserts.eq("杀9个：不够1发（0+2+0）", fireworkCountFor(0, 0, 9, 0), 2);
        Asserts.eq("杀10个：+1 发", fireworkCountFor(0, 0, 10, 0), 3);
        Asserts.eq("杀99个：最多 +2 发", fireworkCountFor(0, 0, 99, 0), 4);
        // 金币：满 20 枚 +1
        Asserts.eq("死过且金币19：仍不放", fireworkCountFor(0, 1, 0, 19), -1);
        Asserts.eq("死过且金币20：+1 发", fireworkCountFor(0, 1, 0, 20), 1);

        // 真放一遍：位置取自 FireworksXPosData/YPosData，32 帧一发，
        // 每发画 3 帧爆炸、24 帧后炸完才响 + 计 500 分。
        fireworkBursts();

        World f0 = new World(LevelLoader.load(1, 1));
        f0.timeLeft = 340;                      // 尾数 0 → 基数 0
        f0.deaths = 1;                          // 且死过：无死亡加成也拿不到
        f0.exitPhase = World.ExitPhase.DONE;
        f0.flagTask = World.FlagTask.FIREWORKS;
        f0.fireworksCounter = -1;
        f0.flagTaskTick();
        // 全项为 0 时仍沿用原版 asm:10479 的 `#$ff` 约定存 -1（不是 0）：
        // 该字节在原版按**有符号**用（asm:10522 的 beq + bmi），
        // 若存 0xff 会变成正 255，通过 stepRaiseFlag 的 `> 0` 检查，
        // 实际放出 255 颗烟花、白加 127500 分。
        Asserts.eq("尾数0 且死过 → 不放烟花（$ff 记为 -1）", f0.fireworksCounter, -1);

        // 回归：这个 -1 必须真的不触发烟花，而不只是存对了值。
        int firedBefore = f0.fireworksFired;
        int scoreBefore = f0.score;
        for (int i = 0; i < 30; i++) {
            f0.flagTask = World.FlagTask.RAISE_FLAG;
            f0.flagTaskTick();
        }
        Asserts.eq("$ff 标记不产生任何烟花", f0.fireworksFired, firedBefore);
        Asserts.eq("$ff 标记不产生烟花分", f0.score, scoreBefore);

        // 继续用刚才走过真实演出的 w，把剩下四步跑完：升旗 → 换分 → 等音乐 → 切关
        World run = w;
        int guard = 0;
        while (!run.areaComplete && guard++ < 4000) {
            run.step(Input.NONE);
        }
        Asserts.that("五步状态机能走到切关", run.areaComplete,
                "卡在 " + run.flagTask + "，又跑了 " + guard + " 帧");
        Asserts.eq("计时被换分换空", run.timeLeft, 0);
        Asserts.that("剩余时间确实换成了分数", run.score > 0, "score=" + run.score);
        Asserts.eq("旗帜升到杆顶", run.flagY, World.FLAG_Y_TOP);

        // 切关：World 只算出下一关的坐标，不自我重建（重建由上层做，见 stepNextArea 注释）
        Asserts.that("走完五步后标记本关结束", run.areaComplete, "areaComplete 未置起");
        Asserts.eq("1-1 之后 world 不变", run.nextWorld, 1);
        Asserts.eq("1-1 之后是 1-2", run.nextStage, 2);

        // 下一关确实是地下关：按 World 算出的坐标加载，核对关型
        Level after = LevelLoader.load(run.nextWorld, run.nextStage);
        Asserts.that("1-2 是地下关", after.background() == Level.Background.UNDERGROUND,
                "bg=" + after.background());

        // 新开一局的 1-2：计时取自关卡时限，玩家落在出生点且存活
        World fresh = new World(after);
        Asserts.eq("1-2 计时为关卡时限", fresh.timeLeft, after.timeLimit());
        Asserts.that("1-2 玩家在出生点附近", Fixed.px(fresh.player.x) < 100,
                "x=" + Fixed.px(fresh.player.x));
        Asserts.that("1-2 玩家存活", fresh.player.life == Player.Life.ALIVE,
                "life=" + fresh.player.life);

        // 1-4 → 2-1：跨世界推进（asm:5852-5856 LevelNumber 到 3 后进下一世界）
        World last = new World(LevelLoader.load(1, 4));
        last.exitPhase = World.ExitPhase.DONE;
        last.flagTask = World.FlagTask.NEXT_AREA;
        int g2 = 0;
        while (!last.areaComplete && g2++ < 100) {
            last.flagTaskTick();
        }
        Asserts.eq("1-4 之后进第 2 世界", last.nextWorld, 2);
        Asserts.eq("1-4 之后是 2-1", last.nextStage, 1);

        // 斧头塌桥：城堡关碰斧头进入塌桥演出
        World castle = null;
        for (Level lv : LevelLoader.all()) {
            if (lv.exit() == Level.Exit.AXE) {
                castle = new World(lv);
                break;
            }
        }
        Asserts.that("存在斧头出口的城堡关", castle != null, "32 关里没有斧头关");
        if (castle != null) {
            int axeCol = castle.axeColumnForTest();
            Asserts.that("城堡关能扫到斧头列", axeCol >= 0, "axeCol=" + axeCol);
            // 把玩家放到斧头格上，让真实的碰撞判定触发，不直接改状态字段。
            // 盒上边界是 y + 行内 top 偏移，直接给 y 会让盒整体偏下、压不到斧头格；
            // 故按 boxTop 反解，使盒顶对齐斧头格顶。
            castle.player.x = Fixed.of(axeCol * 16 + 4, 0);
            castle.player.y = Fixed.of(
                    World.AXE_ROW * 16 - (castle.player.boxTop() - Fixed.px(castle.player.y)), 0);
            castle.step(Input.NONE);
            Asserts.that("碰到斧头后桥开始塌", castle.bridgeCollapsingForTest(),
                    "bridgeCollapsing=false");
            int g3 = 0;
            while (castle.bridgeCollapsingForTest() && g3++ < 300) {
                castle.step(Input.NONE);
            }
            Asserts.that("桥塌完（逐块塌完而非一帧消失）", !castle.bridgeCollapsingForTest(),
                    "300 帧后仍在塌");
            Asserts.that("塌桥用了多帧", g3 > 1, "只用了 " + g3 + " 帧，像是一帧全塌");
            Asserts.that("桥塌完后城堡关判定完成", castle.levelComplete,
                    "levelComplete=false");
        }
    }

    /**
     * 造一个「已经走到 GameTimerFireworks 那一步」的世界，跑一步，返回它。
     *
     * <p>参数是自定义规则的四个输入：时间尾数、死亡次数、击杀数、金币数。
     */
    private static World fireworkWorld(int timeLeft, int deaths, int kills, int coins) {
        World w = new World(LevelLoader.load(1, 1));
        w.timeLeft = timeLeft;
        w.deaths = deaths;
        w.killCount = kills;
        w.coins = coins;
        w.exitPhase = World.ExitPhase.DONE;
        w.flagTask = World.FlagTask.FIREWORKS;
        w.fireworksCounter = 0;
        w.flagTaskTick();
        return w;
    }

    /** 给定四个输入时算出的发数（-1 = 不放）。 */
    private static int fireworkCountFor(int digit, int deaths, int kills, int coins) {
        return fireworkWorld(digit, deaths, kills, coins).fireworksCounter;
    }

    /** 同上，返回 star flag object 的 Enemy_State（决定烟花用位置表里哪几项）。 */
    private static int fireworkStateFor(int digit, int deaths, int kills, int coins) {
        return fireworkWorld(digit, deaths, kills, coins).fireworksState;
    }

    /**
     * 烟花的真放一遍：位置、节拍、动画帧数与结算时机。
     *
     * <p>照 asm:8628 {@code InitFireworks}（32 帧一发、位置查两张表）与
     * asm:10410 {@code RunFireworks}（每 8 帧换一帧图，第 3 帧后炸完 → Sfx_Blast + 500 分）。
     */
    private static void fireworkBursts() {
        System.out.println("[World] 过关烟花：位置、节拍、爆炸结算");

        World w = new World(LevelLoader.load(1, 1));
        w.timeLeft = 346;                        // 尾数 6 → 基数 6，加无死亡 2 后封顶仍是 6
        w.exitPhase = World.ExitPhase.DONE;
        w.flagTask = World.FlagTask.FIREWORKS;
        w.fireworksCounter = 0;
        w.flagTaskTick();
        Asserts.eq("尾数6 → 6 发（基数为 6，被上限拉回）", w.fireworksCounter, 6);
        Asserts.eq("6 发的表偏移 = 0（表项从头用起）", w.fireworksState, 0);

        int poleCol = -1;
        for (int tx = 0; tx < w.tileMap.width(); tx++) {
            if (w.tileMap.tileAt(tx, 0) == 0x24) {
                poleCol = tx;
                break;
            }
        }
        Asserts.that("1-1 扫到旗杆列", poleCol >= 0, "poleCol=" + poleCol);

        // 旗子升到顶之后 RaiseFlagSetoffFWorks 才点烟花（asm:10520）。
        w.flagY = World.FLAG_Y_TOP;
        w.flagTask = World.FlagTask.RAISE_FLAG;
        w.flagTaskTick();
        Asserts.eq("第一发立刻生成（进这一步时节流计时器已归零）", w.fireworksFired, 1);
        Asserts.eq("发数减到 5", w.fireworksCounter, 5);

        // 位置 = 旗杆世界坐标 − $30 + FireworksXPosData[counter + state]，
        // 首发 idx = 5 → X 偏移 $20、Y = $30（asm:13078 两张位置表）。
        Firework first = w.fireworks.get(0);
        int polePx = poleCol * Tuning.TILE;
        Asserts.eq("首发 X = 旗杆 − $30 + 表项 5($20)", first.x, polePx - 0x30 + 0x20);
        Asserts.eq("首发 Y = 表项 5($30)", first.y, 0x30);

        // 节拍：两发之间隔 32 帧（FrenzyEnemyTimer），第 33 次推进才来下一发。
        for (int i = 0; i < World.FIREWORKS_INTERVAL; i++) {
            w.flagTaskTick();
        }
        Asserts.eq("32 帧内只有一发", w.fireworksFired, 1);
        w.flagTaskTick();
        Asserts.eq("第 33 帧来第二发", w.fireworksFired, 2);
        Asserts.eq("第二发用表项 4（Y = $60）", w.fireworks.get(1).y, 0x60);

        // 动画：8 帧一换图，第 24 帧炸完并结算（asm:10410 RunFireworks）。
        Firework fw = new Firework(0, 0);
        Asserts.eq("起始画第 0 帧", fw.gfxIndex(), 0);
        for (int i = 0; i < 8; i++) {
            fw.step();
        }
        Asserts.eq("8 帧后画第 1 帧", fw.gfxIndex(), 1);
        Asserts.that("8 帧后还在", fw.alive(), "第 8 帧就结束了");
        for (int i = 0; i < 8; i++) {
            fw.step();
        }
        Asserts.eq("16 帧后画第 2 帧", fw.gfxIndex(), 2);
        for (int i = 0; i < 7; i++) {
            fw.step();
        }
        Asserts.that("23 帧时还没炸完", fw.alive(), "第 23 帧就已结束");
        Asserts.that("第 24 帧炸完", fw.step(), "第 24 帧应返回炸完");
        Asserts.that("炸完后不再活", !fw.alive(), "炸完后 alive() 仍为 true");
        Asserts.that("炸完后 step 不再报炸完", !fw.step(), "已炸完还在回报炸完");

        // 分数与音效都记在炸完那一刻（asm:10428 FireworksSoundScore），不是生成时。
        World s = new World(LevelLoader.load(1, 1));
        s.flagY = World.FLAG_Y_TOP;
        s.flagTask = World.FlagTask.RAISE_FLAG;
        s.fireworksCounter = 1;
        s.fireworksState = 5;
        s.flagTaskTick();
        Asserts.eq("装填一发准备炸", s.fireworksFired, 1);
        int scoreBefore = s.score;
        boolean heardEarly = false;
        for (int i = 0; i < 23; i++) {
            s.step(Input.NONE);
            for (World.Event e : s.events) {
                if (e.type == World.Event.Type.SOUND && "fireworks".equals(e.detail)) {
                    heardEarly = true;
                }
            }
            s.events.clear();
        }
        Asserts.eq("炸完前不计分", s.score, scoreBefore);
        Asserts.that("炸完前不响", !heardEarly, "第 23 帧内就响了");

        s.step(Input.NONE);
        Asserts.eq("炸完计 500 分", s.score, scoreBefore + 500);
        boolean heard = false;
        for (World.Event e : s.events) {
            if (e.type == World.Event.Type.SOUND && "fireworks".equals(e.detail)) {
                heard = true;
            }
        }
        Asserts.that("炸完响 Sfx_Blast", heard, "没有 fireworks 音效事件");
        Asserts.eq("炸完后对象回收", s.fireworks.size(), 0);
        s.events.clear();
    }

    /** B 键：只按 B、不给方向，避免顺带让玩家跑起来干扰落点。 */
    private static final Input PRESS_B = new Input(false, false, false, false, true, false);

    /**
     * 自测用固定敌人：不动、不受重力，把火球命中判定钉在确定位置上。
     *
     * <p>不用真实 Goomba 是因为它会走会掉——命中发生在第几帧取决于地形和帧数，
     * 断言就会变成「多给几帧应该能中」那种不稳定的写法。
     */
    private static final class StubEnemy implements Enemy {

        private final int px;

        private final int py;

        private final boolean proof;

        private boolean alive = true;

        StubEnemy(int px, int py, boolean proof) {
            this.px = px;
            this.py = py;
            this.proof = proof;
        }

        @Override public int x() { return Fixed.of(px, 0); }

        @Override public int y() { return Fixed.of(py, 0); }

        @Override public int vx() { return 0; }

        @Override public int vy() { return 0; }

        @Override public int timer() { return 0; }

        @Override public boolean alive() { return alive; }

        @Override public boolean fireballProof() { return proof; }

        /** 盒子故意做得又高又薄：火球下落反弹的整个区间都被覆盖，命中时机不受帧数影响。 */
        @Override public int boxWidth() { return 8; }

        @Override public int boxHeight() { return 200; }

        @Override public void step(World w) {
            // 桩不动
        }

        @Override public void kill(World w) { alive = false; }
    }

    /**
     * 火球：投掷条件、同屏两颗上限、落地反弹、打敌人、出屏消失。
     *
     * <p>每条都对着 tools/ref/smbdis.asm 的对应行号断言，不写「看起来对」的期望值。
     */
    private static void fireballThrowing() {
        System.out.println("[World] 火球投掷与弹射");

        World w = new World(LevelLoader.load(1, 1));
        w.player.form = Player.Form.FIRE;
        w.player.life = Player.Life.ALIVE;
        // 先落地站稳：投掷条件要求玩家在地面高度（asm:6289-6291 Player_Y_HighPos）。
        for (int i = 0; i < 30; i++) {
            w.step(Input.NONE);
        }
        w.enemies.clear();

        w.step(PRESS_B);
        Fireball f0 = w.fireballs[0];
        Asserts.that("火焰形态按 B 投出火球", f0.active(), "state=" + f0.state);
        Asserts.eq("投掷计数 +1", w.fireballCounter, 1);
        Asserts.eq("朝右投出 → 横向速度 = $40", f0.vx, 0x40);
        Asserts.eq("纵向初速 = $04", f0.vy, 4 * Fixed.PIXEL);

        int x0 = f0.x;
        w.step(PRESS_B);
        Asserts.eq("按住 B 不连发（asm:6281-6282）", w.fireballCounter, 1);
        Asserts.that("火球在推进", f0.x > x0, "x " + x0 + " → " + f0.x);

        // 第二颗落到另一个槽（FireballCounter & 1）
        w.step(Input.NONE);
        w.step(PRESS_B);
        Asserts.eq("松开再按投出第二颗", w.fireballCounter, 2);
        Asserts.that("第二颗占用另一个槽", w.fireballs[1].active(),
                "slots=" + w.fireballs[0].active() + "," + w.fireballs[1].active());

        // 同屏两颗都在时再按：轮到的槽非空，投不出去
        w.step(Input.NONE);
        w.step(PRESS_B);
        Asserts.eq("两颗都在场时投不出第三颗", w.fireballCounter, 2);

        // 落地反弹：初始 vy 向下，撞地后给 $fd（向上 3px/帧），且只会反弹一次
        World wb = new World(LevelLoader.load(1, 1));
        wb.player.form = Player.Form.FIRE;
        wb.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            wb.step(Input.NONE);
        }
        wb.enemies.clear();
        wb.step(PRESS_B);
        Fireball fb = wb.fireballs[0];
        int guard = 0;
        while (fb.vy >= 0 && guard++ < 60) {
            wb.step(Input.NONE);
        }
        Asserts.that("落地后反弹（vy 转负）", fb.vy < 0, "vy=" + fb.vy + " 帧数=" + guard);
        Asserts.eq("反弹速度 = $fd（向上 3px/帧）", fb.vy, -3 * Fixed.PIXEL);
        Asserts.that("反弹标志已置位", fb.bounced, "bounced=false");

        // 反弹后脚下没块的帧要清掉标志（asm:12748-12750 ClearBounceFlag）：
        // 所以「第二次落地」本身并不必然爆炸，爆炸只发生在
        // 「上升中仍有块」或「块一直在、反弹标志没被清」这两种情况。
        World wg = new World(LevelLoader.load(1, 1));
        wg.player.form = Player.Form.FIRE;
        for (int i = 0; i < 30; i++) {
            wg.step(Input.NONE);
        }
        wg.enemies.clear();
        wg.step(PRESS_B);
        Fireball fg = wg.fireballs[0];
        fg.bounced = true;
        fg.y = Fixed.of(64, 0);          // 挪到屏幕上部空中，脚下必然无块
        wg.step(Input.NONE);
        Asserts.that("脚下无块时反弹标志被清零（asm:12748-12750）", !fg.bounced,
                "bounced 仍为 true");

        // 上升中碰地 → 直接爆炸（asm:12735-12736 lda Fireball_Y_Speed / bmi InitFireballExplode）
        Fireball fh = wg.fireballs[1];
        fh.spawnFrom(wg.player, 1);
        fh.state = Fireball.STATE_ACTIVE;    // 跳过投出帧，直接当它已在飞行
        fh.bounced = false;
        fh.vy = -3 * Fixed.PIXEL;
        fh.y = Fixed.of(208, 0);             // 盒底 y+14 落进 row 11 的实心地面
        wg.step(Input.NONE);
        Asserts.that("上升中碰地即爆炸（asm:12735-12736）", fh.exploding(),
                "state=" + fh.state);

        // 爆炸只播 6 帧就熄灭（asm:14262-14270：$80..$85，到 $86 时 (state>>1)&7 == 3）
        int boom = 0;
        while (fh.exploding() && boom++ < 20) {
            wg.step(Input.NONE);
        }
        Asserts.eq("爆炸持续 6 帧后熄灭", boom, Fireball.EXPLODE_FRAMES);

        // 打敌人：命中即炸，敌人死
        World wc = new World(LevelLoader.load(1, 1));
        wc.player.form = Player.Form.FIRE;
        wc.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            wc.step(Input.NONE);
        }
        wc.enemies.clear();
        wc.step(PRESS_B);
        Fireball fc = wc.fireballs[0];
        StubEnemy target = new StubEnemy(Fixed.px(fc.x) + 24, Fixed.px(fc.y) - 40, false);
        wc.enemies.add(target);
        guard = 0;
        while (target.alive && guard++ < 40) {
            wc.step(Input.NONE);
        }
        Asserts.that("火球打死敌人", !target.alive, "40 帧内没命中");
        Asserts.that("命中后火球转爆炸态", fc.exploding(), "state=" + fc.state);

        // 火球免疫：Buzzy Beetle 那类硬壳敌连碰撞都不处理（asm:11178-11180）
        World wd = new World(LevelLoader.load(1, 1));
        wd.player.form = Player.Form.FIRE;
        wd.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            wd.step(Input.NONE);
        }
        wd.enemies.clear();
        wd.step(PRESS_B);
        Fireball fd = wd.fireballs[0];
        StubEnemy armored = new StubEnemy(Fixed.px(fd.x) + 24, Fixed.px(fd.y) - 40, true);
        wd.enemies.add(armored);
        for (int i = 0; i < 40; i++) {
            wd.step(Input.NONE);
        }
        Asserts.that("免疫火球的敌人不被火球打死", armored.alive, "被火球打死了");

        // 出屏即消失（asm:6370-6371，掩掉 %11001100 后有位即 EraseFB）
        World we = new World(LevelLoader.load(1, 1));
        we.player.form = Player.Form.FIRE;
        we.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            we.step(Input.NONE);
        }
        we.enemies.clear();
        we.step(PRESS_B);
        Fireball fe = we.fireballs[0];
        // 挪到屏幕左边外面：boxRight 仍在视口左界之外
        fe.x = Fixed.of(we.camera.leftBound() - 100, 0);
        we.step(Input.NONE);
        Asserts.that("飞出屏幕即熄灭", !fe.active(), "state=" + fe.state);

        // 不是火焰形态投不出火球（asm:6276-6277）
        World wf = new World(LevelLoader.load(1, 1));
        wf.player.form = Player.Form.BIG;
        wf.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            wf.step(Input.NONE);
        }
        wf.enemies.clear();
        wf.step(PRESS_B);
        Asserts.eq("非火焰形态按 B 不投火球", wf.fireballCounter, 0);
        Asserts.that("非火焰形态没有火球在场", !wf.fireballs[0].active(), "槽 0 被占了");

        // 掉进坑里（纵向页号 ≥ 2）时投不出去（asm:6294-6296）
        World wh = new World(LevelLoader.load(1, 1));
        wh.player.form = Player.Form.FIRE;
        wh.player.life = Player.Life.ALIVE;
        wh.player.y = Fixed.of(0x140, 0);        // 320px，已在屏幕下方之外
        wh.enemies.clear();
        wh.step(PRESS_B);
        Asserts.eq("掉出屏幕下方时按 B 投不出火球", wh.fireballCounter, 0);

        // 横向撞墙：原版没有横向检测，火球飞进实心块后靠「底边那一格变实心」被接住，
        // 而不是在墙外沿弹回（asm:6368 MoveObjectHorizontally 纯位移；
        // Fireball_X_Speed 全文只写于 asm:6350，从不反转）。
        World ww = new World(LevelLoader.load(1, 1));
        TileMap wallMap = ww.level.tileMap();
        int wallCol = 10;
        for (int ty = 5; ty <= 10; ty++) {
            wallMap.setTile(wallCol, ty, 0x54, TileMap.Collision.SOLID);
        }
        Fireball fw = ww.fireballs[0];
        fw.spawnFrom(ww.player, 1);
        fw.x = Fixed.of(wallCol * 16 - 20, 0);   // 墙左侧 20px，5 帧内进入墙体
        fw.y = Fixed.of(6 * 16 + 32 - 4, 0);     // 墙中部高度，先不碰地面
        fw.vy = 0;
        boolean vxFlipped = false;
        int framesToHalt = -1;
        for (int i = 0; i < 20; i++) {
            fw.step(wallMap, ww.camera.leftBound());
            if (fw.vx != Fireball.X_SPEED_RIGHT) {
                vxFlipped = true;
            }
            if (!fw.active() && framesToHalt < 0) {
                framesToHalt = i;
                break;
            }
            if (fw.exploding() && framesToHalt < 0) {
                framesToHalt = i;
                break;
            }
        }
        Asserts.that("火球横向撞墙不会被反向弹开（原版无横向检测）", !vxFlipped,
                "vx 被改成了 " + fw.vx);
        Asserts.that("飞进实心块后转为爆炸而非穿墙飞走", framesToHalt >= 0,
                "20 帧内既没爆炸也没熄灭，x=" + Fixed.px(fw.x));

        // ---- 投掷姿势（asm:14492-14505）----
        // 原版不是「把姿势索引换成 7」那么直接：先按常规姿势画完，再用 offset 7
        // 覆盖重绘一遍。所以投掷姿势优先级最高，且不改 PlayerAnimCtrl。
        World wp = new World(LevelLoader.load(1, 1));
        wp.player.form = Player.Form.FIRE;
        wp.player.life = Player.Life.ALIVE;
        for (int i = 0; i < 30; i++) {
            wp.step(Input.NONE);
        }
        wp.enemies.clear();
        int standGfx = wp.player.gfxOffset;
        wp.step(PRESS_B);
        Asserts.eq("投掷当帧仍画常规姿势（选帧在投火球之前）",
                wp.player.gfxOffset, standGfx);
        Asserts.nonZero("投掷计时器已置位", wp.player.fireballThrowTimer);

        wp.step(Input.NONE);
        int throwGfx = PlayerSprite.gfxOffset(PlayerSprite.Y_THROW, false, 0);
        Asserts.that("投掷帧与站立帧不是同一张（否则下面几条测不出东西）",
                throwGfx != standGfx, "都是 " + Integer.toHexString(standGfx));
        Asserts.eq("投出次帧起显示投掷姿势", wp.player.gfxOffset, throwGfx);

        int held = 0;
        boolean heldAllFrames = true;
        while (wp.player.fireballThrowTimer != 0 && held < 60) {
            heldAllFrames &= wp.player.gfxOffset == throwGfx;
            wp.step(Input.NONE);
            held++;
        }
        Asserts.that("投掷期间每帧都保持投掷帧", heldAllFrames, "中途掉回常规姿势");
        Asserts.that("投掷姿势持续多帧（不是一帧闪过）", held >= 2, "held=" + held);
        Asserts.that("投掷姿势不超过一个动画周期", held <= wp.player.animTimerSet + 1,
                "held=" + held + " animTimerSet=" + wp.player.animTimerSet);
        Asserts.eq("投掷结束后自动回到常规姿势", wp.player.gfxOffset, standGfx);
    }

    /**
     * 龟类三变体：对象号映射、铁头抗火与矮判定盒、红龟走到边缘转身。
     *
     * <p>红龟转身的 asm 依据：asm:12431 {@code NoEToBGCollision}（脚下没有地面）
     * 跳到 asm:12573 {@code ChkForRedKoopa}，命中 {@code Enemy_ID == $03} 且
     * {@code Enemy_State == 0} 就转 asm:12614 {@code ChkForBump_HammerBroJ}
     * → asm:12624 {@code InvEnemyDir} 反向。绿龟没有这条分支，直接掉下去。
     */
    private static void koopaVariants() {
        System.out.println("[Enemy] 龟类变体（绿/红/铁头）");

        // 1. 对象号 → 实现/变体
        {
            Enemy green = World.createEnemy(new EnemySpawner.Spawn(EnemySpawner.GREEN_KOOPA, 0, 0));
            Enemy red = World.createEnemy(new EnemySpawner.Spawn(EnemySpawner.RED_KOOPA, 0, 0));
            Enemy buzzy = World.createEnemy(new EnemySpawner.Spawn(EnemySpawner.BUZZY_BEETLE, 0, 0));
            Asserts.that("$00 解出绿龟", green instanceof Koopa k && k.kind() == Koopa.Kind.GREEN,
                    String.valueOf(green));
            Asserts.that("$03 解出红龟", red instanceof Koopa k && k.kind() == Koopa.Kind.RED,
                    String.valueOf(red));
            Asserts.that("$02 解出铁头", buzzy instanceof Koopa k && k.kind() == Koopa.Kind.BUZZY,
                    String.valueOf(buzzy));
            Asserts.that("$0c 解出岩浆泡",
                    World.createEnemy(new EnemySpawner.Spawn(EnemySpawner.PODOBOO, 0, 0))
                            instanceof Podoboo,
                    "PODOBOO 应解出 Podoboo");
            Asserts.that("尚未实现的对象号仍返回 null（不静默造出错误的敌人）",
                    // $17，仍属待实现（身份待核，见 docs/06）（docs/06）
                    World.createEnemy(new EnemySpawner.Spawn(0x17, 0, 0)) == null,
                    "$17 应尚未实现");
        }

        // 2. 铁头：抗火 + 矮判定盒
        Koopa buzzy = new Koopa(0, 0, Koopa.Kind.BUZZY);
        Asserts.that("铁头免疫火球（asm:11178 cmp #BuzzyBeetle）", buzzy.fireballProof(),
                "fireballProof=false");
        Asserts.that("绿龟不免疫火球", !new Koopa(0, 0).fireballProof(), "green 竟免疫");
        Asserts.eq("铁头站立盒高 16", buzzy.boxHeight(), Koopa.BUZZY_BOX_H);
        Asserts.eq("绿龟站立盒高 24", new Koopa(0, 0).boxHeight(), Koopa.BOX_H);

        // 3. 铁头缩壳不需要下移 y（16 → 16），绿龟需要（24 → 16）
        World w = new World(emptyLevel());
        int buzzyPy = Fixed.px(buzzy.y());
        buzzy.stomp(w);
        Asserts.eq("铁头缩壳后 y 不变", Fixed.px(buzzy.y()), buzzyPy);
        Koopa green = new Koopa(0, 0);
        green.stomp(w);
        Asserts.eq("绿龟缩壳后 y 下移 8px", Fixed.px(green.y()), 8);

        // 4. 红龟走到平台边缘转身，绿龟掉下去
        Asserts.eq("红龟在平台边缘转身（不坠落）", ledgeWalk(Koopa.Kind.RED), "turned");
        Asserts.eq("绿龟在平台边缘直接掉下去", ledgeWalk(Koopa.Kind.GREEN), "fell");
    }

    /**
     * 飞龟三变体：对象号映射、三种运动、踩掉翅膀降级成行走龟。
     *
     * <p>asm 依据：分派表 asm:9101-9103 给 {@code $0e/$0f/$10} 分别指
     * {@code MoveJumpingEnemy}/{@code ProcMoveRedPTroopa}/{@code MoveFlyGreenPTroopa}；
     * 中心位置 asm:8215-8222 {@code InitRedPTroopa}；踩踏降级 asm:11521 附近。
     */
    private static void paratroopaVariants() {
        System.out.println("[Enemy] 飞龟三变体（跳绿/红飞/飞绿）");

        // 1. 对象号 → 实现/变体
        {
            Enemy jump = World.createEnemy(
                    new EnemySpawner.Spawn(EnemySpawner.GREEN_PARATROOPA_JUMP, 0, 0));
            Enemy red = World.createEnemy(
                    new EnemySpawner.Spawn(EnemySpawner.RED_PARATROOPA, 0, 0));
            Enemy fly = World.createEnemy(
                    new EnemySpawner.Spawn(EnemySpawner.GREEN_PARATROOPA_FLY, 0, 0));
            Asserts.that("$0e 解出跳绿龟",
                    jump instanceof Paratroopa p && p.kind() == Paratroopa.Kind.GREEN_JUMP,
                    String.valueOf(jump));
            Asserts.that("$0f 解出红飞龟",
                    red instanceof Paratroopa p && p.kind() == Paratroopa.Kind.RED_FLY,
                    String.valueOf(red));
            Asserts.that("$10 解出飞绿龟",
                    fly instanceof Paratroopa p && p.kind() == Paratroopa.Kind.GREEN_FLY,
                    String.valueOf(fly));
            Asserts.eq("飞龟碰撞盒高 24", new Paratroopa(0, 0, Paratroopa.Kind.GREEN_JUMP).boxHeight(),
                    Paratroopa.BOX_H);
        }

        World w = new World(emptyLevel());

        // 2. 红飞龟：不横向移动，只围绕中心上下摆
        {
            int spawnPy = 100;              // < $80 → 中心 = 出生 + 48（asm:8216）
            Paratroopa red = new Paratroopa(0, spawnPy, Paratroopa.Kind.RED_FLY);
            int minPy = Integer.MAX_VALUE;
            int maxPy = Integer.MIN_VALUE;
            boolean movedHorizontally = false;
            for (int i = 0; i < 240; i++) {
                red.step(w);
                int py = Fixed.px(red.y());
                minPy = Math.min(minPy, py);
                maxPy = Math.max(maxPy, py);
                movedHorizontally |= red.x() != 0;
            }
            Asserts.that("红飞龟不横向移动（ProcMoveRedPTroopa 不调横向移动子程序）",
                    !movedHorizontally, "x 变了");
            Asserts.that("红飞龟确实上下摆（振幅 > 50px）", maxPy - minPy > 50,
                    "振幅=" + (maxPy - minPy));
        }

        // 3. 跳绿龟：落地后重新弹起（不是贴地不动）
        {
            TileMap map = new TileMap(20, 16);
            for (int tx = 0; tx < 20; tx++) {
                map.setTile(tx, 12, 1, TileMap.Collision.SOLID);
            }
            World gw = new World(new Level(1, 1, Level.Background.OVERWORLD,
                    Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                    0, java.util.List.<byte[]>of(), map));
            int groundPy = Tuning.STATUS_BAR_HEIGHT + 12 * 16;
            Paratroopa jumper = new Paratroopa(8 * 16 * Fixed.PIXEL,
                    groundPy - Paratroopa.BOX_H, Paratroopa.Kind.GREEN_JUMP);
            int minPy = Integer.MAX_VALUE;
            int maxPy = Integer.MIN_VALUE;
            for (int i = 0; i < 180; i++) {
                jumper.step(gw);
                int py = Fixed.px(jumper.y());
                minPy = Math.min(minPy, py);
                maxPy = Math.max(maxPy, py);
            }
            Asserts.that("跳绿龟落地后重新弹起（弹跳高度 > 30px）", maxPy - minPy > 30,
                    "振幅=" + (maxPy - minPy));
            Asserts.that("跳绿龟不会掉到地面以下", maxPy <= groundPy - Paratroopa.BOX_H,
                    "maxPy=" + maxPy + " groundTop=" + (groundPy - Paratroopa.BOX_H));
        }

        // 4. 飞绿龟：一侧走满 152 帧才反向（asm:9421 XMoveCntr_GreenPTroopa）
        {
            Paratroopa fly = new Paratroopa(0, 80, Paratroopa.Kind.GREEN_FLY);
            int firstVx = fly.vx();
            int flippedAt = -1;
            for (int i = 1; i <= 400; i++) {
                fly.step(w);
                if (flippedAt < 0 && fly.vx() == -firstVx) {
                    flippedAt = i;
                }
            }
            Asserts.eq("飞绿龟第 152 帧反向（19 步 × 4 帧 × 2 来回）", flippedAt, 152);
        }

        // 5. 踩飞龟 = 掉翅膀降级成同色行走龟，且原位替换（列表长度不变）
        {
            Paratroopa green = new Paratroopa(0, 0, Paratroopa.Kind.GREEN_FLY);
            Paratroopa red = new Paratroopa(0, 0, Paratroopa.Kind.RED_FLY);
            w.enemies.clear();
            w.enemies.add(green);
            w.enemies.add(red);
            green.stomp(w);
            red.stomp(w);
            Asserts.eq("踩飞龟后列表长度不变（原地替换，不是删+加）", w.enemies.size(), 2);
            Asserts.that("飞绿龟踩后变绿龟",
                    w.enemies.get(0) instanceof Koopa k && k.kind() == Koopa.Kind.GREEN,
                    String.valueOf(w.enemies.get(0)));
            Asserts.that("红飞龟踩后变红龟",
                    w.enemies.get(1) instanceof Koopa k && k.kind() == Koopa.Kind.RED,
                    String.valueOf(w.enemies.get(1)));
        }
    }

    /**
     * 在一块悬空平台上朝左走，返回 {@code "turned"} 或 {@code "fell"}。
     *
     * <p>平台为第 10 行、第 5..9 列（左边缘在第 5 列），敌人生在第 7 列上。
     * 只读到「发生过什么」为止，不关心走多少帧。
     */
    private static String ledgeWalk(Koopa.Kind kind) {
        TileMap map = new TileMap(20, 16);
        for (int tx = 5; tx <= 9; tx++) {
            map.setTile(tx, 10, 1, TileMap.Collision.SOLID);
        }
        Level level = new Level(1, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                0, java.util.List.<byte[]>of(), map);
        World w = new World(level);

        int startPxX = 7 * 16;
        int platformTop = Tuning.STATUS_BAR_HEIGHT + 10 * 16;
        Koopa k = new Koopa(startPxX * Fixed.PIXEL, platformTop - Koopa.BOX_H, kind);
        w.enemies.clear();
        w.enemies.add(k);

        int firstVx = k.vx();
        int startY = k.y();
        for (int i = 0; i < 240; i++) {
            k.step(w);
            if (k.y() > startY + 4) {
                return "fell";
            }
            if (k.vx() == -firstVx) {
                return "turned";
            }
        }
        return "neither";
    }

    /**
     * 岩浆泡（Podoboo，对象号 {@code $0c}）：只上下窜、周期取自伪随机寄存器、
     * 不可踩也不可杀。
     *
     * <p>asm 依据：asm:8145 {@code InitPodoboo}（Y 设成「页 2 / 低字节 2」、计时器 {@code $01}、
     * 状态清 0，<b>不初始化 Y_Speed</b>）、asm:9188 {@code MovePodoboo}（计时器为 0 就重设位置、
     * 上抛 {@code $f9}＝−7、把计时器设成 {@code (LSFR & $0f) | $06}）、asm:7643
     * {@code MoveJ_EnemyVertically}（力 {@code $1c}、限速 {@code $03}）、
     * asm:796-800（{@code EnemyIntervalTimer} 每 {@code $14} 帧才减 1）。
     */
    private static void podoboo() {
        System.out.println("[Enemy] 岩浆泡（Podoboo $0c）");

        // 1. 初值：出生在屏幕下沿之外、静止、计时器 1 个间隔次
        {
            Podoboo p = new Podoboo(0x60 * Fixed.PIXEL, 200);
            Asserts.eq("出生 y 在屏幕下沿之外（等效页绕回后 258）",
                    Fixed.px(p.y()), Podoboo.START_Y);
            Asserts.eq("出生时纵向速度为 0（InitPodoboo 不设 Y_Speed）", p.vy(), 0);
            Asserts.eq("出生计时器 = 1 个间隔次", p.timer(), Podoboo.INIT_TIMER);
            Asserts.eq("不横向移动", p.vx(), 0);
            Asserts.that("不可踩（踩上去也算受伤）", !p.stompable(), "stompable=true");
            Asserts.that("免疫火球（asm:11168 ChkOtherEnemies 跳过 Podoboo）",
                    p.fireballProof(), "fireballProof=false");
        }

        // 2. 跑 900 帧量起跳时机、上抛峰值、周期
        World w = podobooWorld();
        Podoboo p = new Podoboo(0x60 * Fixed.PIXEL, 200);
        w.enemies.add(p);
        int minPy = Integer.MAX_VALUE;
        int lastTimer = p.timer();
        int firstJump = -1;
        final int FRAMES_PER_INTERVAL_TICK = World.INTERVAL_TIMER_CTRL + 1;   // $14 数到 0 = 21 帧
        int lastJump = -1;
        boolean periodOk = true;
        int periodCount = 0;
        String periods = "";
        for (int f = 0; f < 900; f++) {
            w.step(Input.NONE);
            minPy = Math.min(minPy, Fixed.px(p.y()));
            if (firstJump < 0 && Fixed.px(p.y()) < Podoboo.START_Y) {
                firstJump = f;                // 起跳那一帧 y 立刻上移 7px
            }
            if (p.timer() > lastTimer) {      // 计时器被重设 = 一次新的起跳
                if (lastJump >= 0) {
                    int gap = f - lastJump;
                    periodCount++;
                    periods += gap + " ";
                    // 周期 = 21 帧 × 计时器值（控制值从 $14 数到 0 共 $15 = 21 帧才减 1），
                    // 而 (n & $0f) | $06 只可能是 6/7/14/15。
                    if (gap % FRAMES_PER_INTERVAL_TICK != 0) {
                        periodOk = false;
                    }
                    int ticks = gap / FRAMES_PER_INTERVAL_TICK;
                    if (ticks != 6 && ticks != 7 && ticks != 14 && ticks != 15) {
                        periodOk = false;
                    }
                }
                lastJump = f;
            }
            lastTimer = p.timer();
        }
        // 间隔计时器从 $14 起算，出生后第一次到期在第 20 帧，故首跳不超过 21 帧。
        Asserts.that("首次起跳在出生后 21 帧内（计时器 1 个间隔次）",
                firstJump >= 0 && firstJump <= FRAMES_PER_INTERVAL_TICK, "首跳帧=" + firstJump);
        // 上抛距离 = Σ|v|（v 取 −7…−1，每档约 256/28 帧）≈ 228px；
        // 原版从页 2 起跳、绘制只用低字节，落点同样是屏幕 y≈30。
        Asserts.that("上抛峰值落在状态栏下沿附近（y∈[26,34]）",
                minPy >= 26 && minPy <= 34, "峰值 y=" + minPy);
        Asserts.that("900 帧内至少起跳 4 次", periodCount >= 4, "次数=" + periodCount);
        Asserts.that("每次起跳间隔都是 21 帧 × {6,7,14,15}（LSFR 低位 | $06）",
                periodOk, "实测间隔=" + periods);
        // 下行限速 3px/帧：下落段任何一帧的位移不得超过它
        Asserts.that("下落限速 ≤ 3px/帧", p.vy() <= Podoboo.MAX_FALL * Fixed.PIXEL,
                "vy=" + Fixed.px(p.vy()));

        // 3. 撞上玩家只判受伤（不是被踩），岩浆泡自己不受影响
        World hw = podobooWorld();
        hw.player.form = Player.Form.BIG;
        Podoboo near = new Podoboo(hw.player.x, 200);
        hw.enemies.add(near);
        int guard = 0;
        while (hw.gameEngineSubroutine != World.SUB_PLAYER_INJURY_BLINK && guard < 200) {
            hw.step(Input.NONE);
            guard++;
        }
        Asserts.eq("岩浆泡窜上来撞到玩家 → 受伤子程序（asm:11341 InjurePlayer）",
                hw.gameEngineSubroutine, World.SUB_PLAYER_INJURY_BLINK);
        Asserts.that("岩浆泡没被踩死", near.alive(), "岩浆泡消失了");
    }

    /**
     * asm:597-622 的 {@code Enemy_ID} 全表：第二字节低 6 位落在这些值上才算敌人，
     * 落在 {@code $2e-$36} 是特殊对象（道具、旗、炮台…），不算敌人。
     */
    private static final java.util.Map<Integer, String> ENEMY_ID_NAMES = new java.util.LinkedHashMap<>();

    static {
        ENEMY_ID_NAMES.put(0x00, "GreenKoopa");
        ENEMY_ID_NAMES.put(0x02, "BuzzyBeetle");
        ENEMY_ID_NAMES.put(0x03, "RedKoopa");
        ENEMY_ID_NAMES.put(0x05, "HammerBro");
        ENEMY_ID_NAMES.put(0x06, "Goomba");
        ENEMY_ID_NAMES.put(0x07, "Blooper");
        ENEMY_ID_NAMES.put(0x08, "BulletBill");
        ENEMY_ID_NAMES.put(0x09, "TallEnemy");
        ENEMY_ID_NAMES.put(0x0a, "GreyCheep");
        ENEMY_ID_NAMES.put(0x0b, "RedCheep");
        ENEMY_ID_NAMES.put(0x0c, "Podoboo");
        ENEMY_ID_NAMES.put(0x0d, "PiranhaPlant");
        ENEMY_ID_NAMES.put(0x0e, "GrnParaJump");
        ENEMY_ID_NAMES.put(0x0f, "RedParatroopa");
        ENEMY_ID_NAMES.put(0x10, "GrnParaFly");
        ENEMY_ID_NAMES.put(0x11, "Lakitu");
        ENEMY_ID_NAMES.put(0x12, "Spiny");
        ENEMY_ID_NAMES.put(0x14, "FlyingCheep");
        ENEMY_ID_NAMES.put(0x15, "BowserFlame");
        ENEMY_ID_NAMES.put(0x16, "Fireworks");
        ENEMY_ID_NAMES.put(0x17, "BBill_CCheep_Frenzy");
        ENEMY_ID_NAMES.put(0x18, "Stop_Frenzy");
        ENEMY_ID_NAMES.put(0x2d, "Bowser");
    }

    /**
     * 纯词法遍历一条敌人对象流，统计「每个敌人号出现几次」。
     *
     * <p>与 {@link EnemySpawner#next} 的区别：这里不模拟屏幕窗口和槽数上限，
     * 只是把整条流从头读到 {@code $ff}，用于「实现覆盖率」这类**全关卡静态度量**。
     * 语义严格照 asm：
     * <ul>
     *   <li>行 {@code $0e}（区域指针）消费 <b>3</b> 字节（asm:8048 {@code Inc3B}）；</li>
     *   <li>行 {@code $0f}（页控制）消费 2 字节；</li>
     *   <li>组码 {@code $37-$3e} 展开成 2 或 3 只 Goomba / 绿龟（asm:8756）。</li>
     * </ul>
     */
    private static java.util.Map<Integer, Integer> censusEnemyIds(byte[] data) {
        java.util.Map<Integer, Integer> out = new java.util.TreeMap<>();
        int i = 0;
        while (i < data.length) {
            int b0 = data[i] & 0xff;
            if (b0 == 0xff) {
                break;
            }
            int row = b0 & 0x0f;
            if (i + 1 >= data.length) {
                break;
            }
            int b1 = data[i + 1] & 0xff;
            if (row == 0x0e) {           // 区域指针：3 字节
                i += (i + 2 < data.length) ? 3 : 2;
                continue;
            }
            if (row == 0x0f) {           // 页控制：2 字节
                i += 2;
                continue;
            }
            int id = b1 & 0x3f;
            if (id >= 0x37 && id < 0x3f) {   // 成组敌人
                int diff = id - 0x37;
                int real = (diff < 4) ? 0x06 : 0x00;
                int n = ((diff & 0x01) != 0) ? 3 : 2;
                out.merge(real, n, Integer::sum);
            } else if (ENEMY_ID_NAMES.containsKey(id)) {
                out.merge(id, 1, Integer::sum);
            }
            i += 2;
        }
        return out;
    }

    /**
     * 敌人实现覆盖率：把 {@code createEnemy} 的真实分派结果与 32 关对象流对齐。
     *
     * <p>这条测试专门防两类历史 bug：
     * <ol>
     *   <li>某个对象号明明实现了，度量工具（或人）仍把它算成「丢失」——
     *       本次就是 {@code $0c} Podoboo 被漏在「已实现」清单外；</li>
     *   <li>某个对象号出现在关卡里却既没实现、也没登记，被 {@code default->null} 静默丢弃。</li>
     * </ol>
     * 关键点：已实现集合<b>从 {@code createEnemy} 现算</b>，不是手抄常量，
     * 所以实现一变，断言立刻逼着更新对照表，不可能像旧扫描器那样长期失真。
     */
    private static void enemyCoverage() {
        System.out.println("[Coverage] 敌人对象号实现覆盖率");

        // 1. createEnemy 现算的已实现集合（$0d 食人花不走对象流，见 spawnPiranhaPlants）
        java.util.Set<Integer> implemented = new java.util.TreeSet<>();
        for (int id = 0x00; id <= 0x3f; id++) {
            if (World.createEnemy(new EnemySpawner.Spawn(id, 0, 0)) != null) {
                implemented.add(id);
            }
        }
        java.util.Set<Integer> expectedImplemented =
                new java.util.TreeSet<>(java.util.List.of(0x00, 0x02, 0x03, 0x05, 0x06, 0x07, 0x0c, 0x0e, 0x0f, 0x10, 0x11, 0x2d));
        Asserts.that("createEnemy 已实现的敌人号 = 对照表（新增敌人要记得同步）",
                implemented.equals(expectedImplemented),
                "expected=" + hex(expectedImplemented) + " actual=" + hex(implemented));
        // 不走 createEnemy 的两类：$0d 食人花按管位种（spawnPiranhaPlants），
        // $15 库巴火不是 Enemy（是 BowserFlame），由 spawnDueEnemies 单独投放。
        java.util.Set<Integer> handledOutsideCreateEnemy = new java.util.TreeSet<>(
                java.util.List.of(0x0d, 0x15));
        Asserts.that("$0d 食人花不由 createEnemy 产生（走画管流程）",
                !implemented.contains(0x0d), "$0d 竟出现在 createEnemy 分派里");
        Asserts.that("$15 库巴火不由 createEnemy 产生（不是 Enemy，走 spawnDueEnemies）",
                !implemented.contains(0x15), "$15 竟出现在 createEnemy 分派里");

        // 2. 扫描 32 关对象流，统计出现次数
        java.util.Map<Integer, Integer> census = new java.util.TreeMap<>();
        int levelsScanned = 0;
        for (int w = 1; w <= 8; w++) {
            for (int s = 1; s <= 4; s++) {
                Level lv;
                try {
                    lv = LevelLoader.load(w, s);
                } catch (RuntimeException e) {
                    continue;
                }
                java.util.List<byte[]> raw = lv.rawObjectTable();
                if (raw.size() < 2) {
                    continue;
                }
                levelsScanned++;
                for (java.util.Map.Entry<Integer, Integer> e : censusEnemyIds(raw.get(1)).entrySet()) {
                    census.merge(e.getKey(), e.getValue(), Integer::sum);
                }
            }
        }
        Asserts.eq("扫到 32 关", levelsScanned, 32);
        Asserts.that("食人花 $0d 从不出现在对象流里（只能靠管位生成）",
                !census.containsKey(0x0d), "对象流里竟有 $0d");

        // 3. 出现但未实现 = 已知缺口清单，必须一字不差
        //    「已实现」= createEnemy 能造出来的 + 由 spawnDueEnemies/spawnPiranhaPlants
        //    单独处理的两类（$0d 食人花、$15 库巴火）。
        java.util.Set<Integer> implementedAnywhere = new java.util.TreeSet<>(implemented);
        implementedAnywhere.addAll(handledOutsideCreateEnemy);
        java.util.Set<Integer> missing = new java.util.TreeSet<>(census.keySet());
        missing.removeAll(implementedAnywhere);
        java.util.Set<Integer> knownMissing = new java.util.TreeSet<>(
                java.util.List.of(0x17));
        Asserts.that("32 关里出现的未实现敌人号 = 已知缺口清单（多一个少一个都要改这里）",
                missing.equals(knownMissing),
                "expected=" + hex(knownMissing) + " actual=" + hex(missing));

        // 4. 已实现的不许再挂在缺口清单里（$0c 那次就是栽在这一条）
        java.util.Set<Integer> stale = new java.util.TreeSet<>(knownMissing);
        stale.retainAll(implementedAnywhere);
        Asserts.that("缺口清单里没有「其实已实现」的过期项", stale.isEmpty(),
                "过期项=" + hex(stale));

        // 5. 覆盖率数字（供 docs 记录）
        //    口径必须与第 3 步一致：用 implementedAnywhere（含 $0d/$15 这两类
        //    不走 createEnemy 的），否则 $15 的 8 个对象会被误算进「未实现」，
        //    覆盖率被系统性低估。
        int total = 0;
        int lost = 0;
        for (java.util.Map.Entry<Integer, Integer> e : census.entrySet()) {
            total += e.getValue();
            if (!implementedAnywhere.contains(e.getKey())) {
                lost += e.getValue();
            }
        }
        Asserts.that("对象流敌人总数 > 0（否则度量没生效）", total > 0, "total=" + total);
        // 交叉校验：未实现数必须等于缺口清单里各号在对象流中的出现次数之和，
        // 否则说明口径又分叉了（$15 那次就是这么发现的）。
        int expectedLost = 0;
        for (int id : knownMissing) {
            expectedLost += census.getOrDefault(id, 0);
        }
        Asserts.eq("未实现对象数 = 缺口清单各号出现次数之和", lost, expectedLost);
        System.out.printf("  覆盖率：敌人对象 %d 个，已实现 %d，未实现 %d（%.1f%%）%n",
                total, total - lost, lost, total == 0 ? 0 : 100.0 * lost / total);
    }

    private static String hex(java.util.Set<Integer> ids) {
        StringBuilder sb = new StringBuilder("[");
        for (int id : ids) {
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append(String.format("$%02x", id));
        }
        return sb.append(']').toString();
    }

    /**
     * 只有一行地面的手工关卡：可按需带若干「可进入竖管」位置，
     * 供食人花生成/复活用例使用。
     *
     * <p>{@code world}/{@code stage} 是刻意参数化的：{@code spawnPiranhaPlants}
     * 对 1-1 有硬编码豁免（asm:3851-3853），必须能在 1-1 与非 1-1 之间切换才能验到。
     */
    private static World pipeWorld(int world, int stage, AreaDecoder.PipeSpot... pipes) {
        TileMap map = new TileMap(64, 13);
        for (int c = 0; c < map.width(); c++) {
            map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
        }
        Level lv = new Level(world, stage, Level.Background.OVERWORLD,
                model.Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                400, 0, java.util.List.<byte[]>of(), map, java.util.List.of(pipes));
        return new World(lv);
    }

    private static int countPiranha(World w) {
        int n = 0;
        for (Enemy e : w.enemies) {
            if (e instanceof PiranhaPlant) {
                n++;
            }
        }
        return n;
    }

    private static void piranhaPlants() {
        System.out.println("[Enemy] 食人花（PiranhaPlant $0d）");

        // 1. 从管位生成：X 居中到 2 列宽管中间、Y 取管口行（含状态栏偏移）
        {
            World w = pipeWorld(4, 1, new AreaDecoder.PipeSpot(20, 10));
            Asserts.eq("每根可进入的管长一朵花", countPiranha(w), 1);
            PiranhaPlant p = null;
            for (Enemy e : w.enemies) {
                if (e instanceof PiranhaPlant) {
                    p = (PiranhaPlant) e;
                }
            }
            Asserts.that("管上真的建出了花", p != null, "没找到 PiranhaPlant");
            // asm:3862-3865：X = 管首列 ×16 再 +8
            Asserts.eq("花的 X 落在管正中（列 20 → 328px）",
                    Fixed.px(p.x()), 20 * 16 + 8);
            // asm:4312 GetAreaObjYPosition：管口行 ×16 + 状态栏 32px
            Asserts.eq("花的最低点 = 管口行 ×16 + 32（行 10 → 192px）",
                    Fixed.px(p.y()), 10 * 16 + Tuning.STATUS_BAR_HEIGHT);
            Asserts.eq("管口 Y 与最低点一致", p.pipeTopPx(), p.y() / Fixed.PIXEL);
            Asserts.that("出生姿态是「缩在管内」，尚未露出",
                    !p.risen(), "一出生就 risen");
            Asserts.eq("初速向下（asm:8816 $01）", p.vy(), Fixed.PIXEL);
            Asserts.that("上升方向标志初始为「向下」", !p.rising(), "一开始就在上升");
            Asserts.that("不可踩（asm:11341 碰到就受伤）", !p.stompable(), "stompable=true");
            Asserts.that("怕火球（asm:11163 豁免名单里没有 $0d）",
                    !p.fireballProof(), "fireballProof=true");
        }

        // 2. 1-1 永远不长花（asm:3851-3853 AreaNumber | WorldNumber 为 0 就跳过）
        {
            World w = pipeWorld(1, 1, new AreaDecoder.PipeSpot(20, 10),
                    new AreaDecoder.PipeSpot(40, 10));
            Asserts.eq("1-1 有管也不长花", countPiranha(w), 0);
        }

        // 3. 没有可进入的管就没有花；（世界号/关号非 1-1 时管数决定花数）
        {
            Asserts.eq("无管 → 无花", countPiranha(pipeWorld(4, 1)), 0);
            Asserts.eq("两根管 → 两朵花",
                    countPiranha(pipeWorld(4, 1,
                            new AreaDecoder.PipeSpot(10, 10),
                            new AreaDecoder.PipeSpot(30, 8))), 2);
        }

        // 4. 升降：玩家离得远才冒头，正好升 24px（$18），并且是逐帧挪不是瞬移
        {
            World w = pipeWorld(4, 1, new AreaDecoder.PipeSpot(20, 10));
            PiranhaPlant p = null;
            for (Enemy e : w.enemies) {
                if (e instanceof PiranhaPlant) {
                    p = (PiranhaPlant) e;
                }
            }
            int downPx = Fixed.px(p.y());
            for (int f = 0; f < 20; f++) {
                w.step(Input.NONE);
            }
            Asserts.that("升到顶之前不会瞬移（20 帧后仍未露出）",
                    !p.risen(), "20 帧内就到顶了，说明没按隔帧 1px 挪");
            int steps = 20;
            while (!p.risen() && steps < 300) {
                w.step(Input.NONE);
                steps++;
            }
            Asserts.that("玩家离得远时花会冒出头来", p.risen(), "300 帧都没升起来");
            Asserts.eq("升幅正好 = $18（24px，花自身高度）",
                    downPx - Fixed.px(p.y()), PiranhaPlant.RISE);
            Asserts.eq("到顶后进入静止计时（asm:10627-10630 $40）",
                    p.timer(), PiranhaPlant.REST_FRAMES);
            Asserts.that("到顶时方向标志为「向上」", p.rising(), "到顶了却不在上升状态");
        }

        // 5. 玩家贴管子时花不冒头（asm:10589-10599，横向距离 < $21 直接返回）
        {
            // 花放在列 2 → 中心 48px，与玩家出生点（列 0x28=40px，中心 48px）几乎重合
            World w = pipeWorld(4, 1, new AreaDecoder.PipeSpot(2, 10));
            PiranhaPlant p = null;
            for (Enemy e : w.enemies) {
                if (e instanceof PiranhaPlant) {
                    p = (PiranhaPlant) e;
                }
            }
            int downPx = Fixed.px(p.y());
            for (int f = 0; f < 200; f++) {
                w.step(Input.NONE);
            }
            Asserts.that("玩家站在管口附近时花一直缩着不冒头",
                    !p.risen(), "玩家就在旁边，花却升起来了");
            Asserts.eq("不冒头时停在最低点不动", Fixed.px(p.y()), downPx);
        }

        // 6. 被火球/龟壳打死：先把 Y 加 $18 让它缩回管内再消失（asm:11176-11181）
        {
            World w = pipeWorld(4, 1, new AreaDecoder.PipeSpot(20, 10));
            PiranhaPlant p = null;
            for (Enemy e : w.enemies) {
                if (e instanceof PiranhaPlant) {
                    p = (PiranhaPlant) e;
                }
            }
            for (int f = 0; f < 60; f++) {
                w.step(Input.NONE);
            }
            int beforePx = Fixed.px(p.y());
            p.kill(w);
            Asserts.that("被打死后不再是存活状态", !p.alive(), "alive 仍为 true");
            Asserts.eq("死亡时下移 $18 缩回管内（不是原地消失）",
                    Fixed.px(p.y()) - beforePx, PiranhaPlant.RISE);
            w.step(Input.NONE);
            Asserts.eq("死掉的花会被移出敌人列表", countPiranha(w), 0);
        }

        // 7. 回归：死亡重载后食人花必须重新种回去
        //    历史 bug：respawn() 里 enemies.clear() 后漏调 spawnPiranhaPlants，
        //    有竖管的关卡死一次后整关的花永久消失。
        {
            World w = pipeWorld(4, 1,
                    new AreaDecoder.PipeSpot(10, 10),
                    new AreaDecoder.PipeSpot(30, 8));
            Asserts.eq("复活前两朵花在位", countPiranha(w), 2);
            w.respawn();
            Asserts.eq("死亡重载后食人花被重新种回去（回归 bug）",
                    countPiranha(w), 2);
            // 1-1 的重载也不能凭空长出花
            World w11 = pipeWorld(1, 1, new AreaDecoder.PipeSpot(20, 10));
            w11.respawn();
            Asserts.eq("1-1 重载后仍然不长花", countPiranha(w11), 0);
        }
    }

    /**
     * 只有一行地面的手工城堡关：给岩浆泡这类不看地形的敌人用。
     *
     * <p>{@code timeLimit} 必须给正数：给 0 会让计数一帧就归零、当场判死
     * （见 {@link #emptyLevel()} 只能用于不跑帧的用例）。
     */
    /** 库巴（$2d）与库巴火（$15）的行为断言。 */
    private static void bowser() {
        System.out.println("[Enemy] 库巴（Bowser $2d）与库巴火（$15）");

        // 1. 初值：5 点血、不可踩、盒 32×24
        {
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            // 用字面量 5 而不是 Bowser.INIT_HIT_POINTS：后者是测试自己引用的常量，
            // 改了常量测试仍会通过（同义反复）。这里把「5 点血」这个约定锁死。
            Asserts.eq("初始血量 5 点（字面量锁定）", b.hitPoints(), 5);
            Asserts.eq("INIT_HIT_POINTS 与约定一致", Bowser.INIT_HIT_POINTS, 5);
            Asserts.that("不可踩（踩上去只会受伤）", !b.stompable(), "stompable=true");
            Asserts.eq("判定盒宽 32", b.boxWidth(), Bowser.BOX_W);
            Asserts.eq("判定盒高 24", b.boxHeight(), Bowser.BOX_H);
        }

        // 2. 五发火球才倒下，前四发只扣血
        {
            World w = bowserWorld(3);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            for (int i = 1; i <= Bowser.INIT_HIT_POINTS - 1; i++) {
                b.kill(w);
                Asserts.that("第 " + i + " 发后仍存活",
                        b.alive() && b.hitPoints() == Bowser.INIT_HIT_POINTS - i,
                        "alive=" + b.alive() + " hp=" + b.hitPoints());
            }
            b.kill(w);
            Asserts.that("第 5 发后倒下", !b.alive(), "第 5 发仍存活");
            Asserts.eq("倒下时血量为 0", b.hitPoints(), 0);
            Asserts.that("倒下入队 SCORE 事件（bowser）",
                    hasEvent(w, World.Event.Type.SCORE, "bowser"), "缺少 SCORE:bowser");
            // 已倒下后再打不应再扣成负数
            b.kill(w);
            Asserts.eq("倒下后再命中不越界", b.hitPoints(), 0);
        }

        // 3. 世界 1-5 不吐火
        {
            World w = bowserWorld(3);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            for (int f = 0; f < 120; f++) {
                w.step(Input.NONE);
            }
            Asserts.eq("世界 3 连跑 120 帧不产生库巴火", w.bowserFlames.size(), 0);
        }

        // 4. 世界 6 起吐火：火出现在库巴嘴侧且会水平飞行
        {
            World w = bowserWorld(6);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            int spawnedAt = -1;
            for (int f = 0; f < 80 && spawnedAt < 0; f++) {
                w.step(Input.NONE);
                if (!w.bowserFlames.isEmpty()) {
                    spawnedAt = f;
                }
            }
            Asserts.that("世界 6 在 80 帧内吐出至少一团火", spawnedAt >= 0,
                    "80 帧内无库巴火");
            if (spawnedAt >= 0) {
                BowserFlame fl = w.bowserFlames.get(0);
                int beforeX = fl.x();
                fl.step(w);
                Asserts.that("库巴火会水平移动", fl.x() != beforeX,
                        "x 未变化：" + beforeX);
            }
        }

        // 5. 库巴火：到期消亡、撞实心地形消亡
        {
            World w = bowserWorld(3);
            BowserFlame fl = new BowserFlame(0x80 * Fixed.PIXEL, 100, 1);
            for (int f = 0; f < BowserFlame.LIFETIME_FRAMES; f++) {
                fl.step(w);
            }
            Asserts.that("库巴火超过存活帧数后消亡", !fl.alive(), "仍存活");

            // 朝右飞向世界右边界（世界外按实心处理）→ 必定消亡
            BowserFlame fl2 = new BowserFlame((w.tileMap.width() - 1) * Fixed.PIXEL, 100, 1);
            boolean died = false;
            for (int f = 0; f < 40 && !died; f++) {
                fl2.step(w);
                died = !fl2.alive();
            }
            Asserts.that("库巴火撞到世界边界会消亡", died, "一直存活");

            // 撞到脚下地面（y 落在地表实心行）应消亡
            TileMap map = new TileMap(8, 13);
            for (int c = 0; c < map.width(); c++) {
                map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
            }
            Level lv = new Level(3, 4, Level.Background.CASTLE,
                    model.Camera.ScrollLock.NONE, Level.Exit.AXE, false,
                    400, java.util.List.<byte[]>of(), map);
            World w2 = new World(lv);
            BowserFlame fl3 = new BowserFlame(2 * Fixed.PIXEL, 12 * 16 + Tuning.STATUS_BAR_HEIGHT, 1);
            boolean died2 = false;
            for (int f = 0; f < 40 && !died2; f++) {
                fl3.step(w2);
                died2 = !fl3.alive();
            }
            Asserts.that("库巴火撞到实心地面会消亡", died2, "一直存活");
        }
    }

    /** 造一个指定世界的城堡关 World（地形：底部一行实心），供库巴测试用。 */
    private static World bowserWorld(int world) {
        TileMap map = new TileMap(32, 13);
        for (int c = 0; c < map.width(); c++) {
            map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
        }
        Level lv = new Level(world, 4, Level.Background.CASTLE,
                model.Camera.ScrollLock.NONE, Level.Exit.AXE, false,
                400, java.util.List.<byte[]>of(), map);
        return new World(lv);
    }

    /** 事件队列里是否有指定类型 + 明细的事件。 */
    private static boolean hasEvent(World w, World.Event.Type type, String detail) {
        for (World.Event e : w.events) {
            if (e.type == type && e.detail.equals(detail)) {
                return true;
            }
        }
        return false;
    }

    private static World podobooWorld() {
        TileMap map = new TileMap(32, 13);
        for (int c = 0; c < map.width(); c++) {
            map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
        }
        Level lv = new Level(3, 4, Level.Background.CASTLE,
                model.Camera.ScrollLock.NONE, Level.Exit.AXE, false,
                400, java.util.List.<byte[]>of(), map);
        return new World(lv);
    }

    /**
     * 水域标志接线：水下关必须让 {@code Player.swimming} 为 true。
     *
     * <p>此前整套泳姿/泳池物理早已写好，但这个标志从没被置位，等于水下关跑陆地物理。
     * 这里锁死三件事：水下关置 true、陆地关置 false、重生后不丢失。
     */
    private static void underwaterFlag() {
        System.out.println("[Level] 水域标志（SwimmingFlag）接线");

        World water = new World(LevelLoader.load(2, 2));
        Asserts.that("2-2 是水下背景",
                water.level.background() == Level.Background.UNDERWATER, "");
        Asserts.that("水下关构造后 Player.swimming == true",
                water.player.swimming, "swimming=false");

        World land = new World(LevelLoader.load(1, 1));
        Asserts.that("1-1 是陆地背景",
                land.level.background() != Level.Background.UNDERWATER, "");
        Asserts.that("陆地关构造后 Player.swimming == false",
                !land.player.swimming, "swimming=true");

        // 重生会走 resetForRespawn()（内含 swimming = false），必须被重新置回来。
        water.respawn();
        Asserts.that("水下关重生后 Player.swimming 仍为 true",
                water.player.swimming, "重生后 swimming 被清掉了");
    }

    /**
     * 乌贼 Blooper（{@code $07}）的行为特征。
     *
     * <p>锁住三件事：<b>不受重力</b>（长时间上下往复而不是一路掉下去）、
     * <b>可被踩死</b>、<b>横向朝玩家漂</b>。数值常量本身不作为断言目标——
     * 真正要守的是「行为形状」，这样日后换了精确常量测试也不会误红。
     */
    private static void blooper() {
        System.out.println("[Enemy] 乌贼（Blooper $07）");

        World w = podobooWorld();
        Blooper b = new Blooper(96 * Fixed.PIXEL, 100);
        Asserts.that("可被踩死", b.stompable(), "stompable=false");
        Asserts.that("不免疫火球", !b.fireballProof(), "fireballProof=true");
        Asserts.eq("碰撞盒宽 16", b.boxWidth(), 16);
        Asserts.eq("碰撞盒高 16", b.boxHeight(), 16);

        int startPy = Fixed.px(b.y());
        int minPy = startPy;
        int maxPy = startPy;
        int upFrames = 0;
        int downFrames = 0;
        for (int f = 0; f < 200; f++) {
            int prev = Fixed.px(b.y());
            b.step(w);
            int now = Fixed.px(b.y());
            if (now < prev) {
                upFrames++;
            } else if (now > prev) {
                downFrames++;
            }
            minPy = Math.min(minPy, now);
            maxPy = Math.max(maxPy, now);
        }

        Asserts.that("有上升段（不受重力，不会被一直往下拉）", upFrames > 0,
                "upFrames=0");
        Asserts.that("有下降段（上下往复而非单向漂走）", downFrames > 0,
                "downFrames=0");
        Asserts.that("纵向振幅足够大（不是原地抖动）", maxPy - minPy >= 8,
                "振幅=" + (maxPy - minPy));
        Asserts.that("长期不沉底（对比真实重力下落 200 帧会掉出屏幕）",
                maxPy - startPy < 200, "下沉了 " + (maxPy - startPy) + "px");

        // 横向：把玩家放在右侧，漂移方向应朝右（vx > 0）。
        w.player.x = b.x() + 40 * Fixed.PIXEL;
        for (int f = 0; f < Blooper.PHASE_FRAMES + 2; f++) {
            b.step(w);
        }
        Asserts.that("朝玩家方向横向漂移", b.vx() > 0, "vx=" + b.vx());

        // 踩死即消失。
        b.stomp(w);
        Asserts.that("被踩后不再是存活态", !b.alive(), "alive=true");
        Asserts.that("被踩后判定为已消灭", b.defeated(), "defeated=false");
    }

    /** 锤子兄弟（$05）：走动 + 定时扔锤子 + 隔次跳跃。 */
    private static void hammerBro() {
        System.out.println("[Enemy] 锤子兄弟（HammerBro $05）");
        World w = podobooWorld();
        HammerBro hb = new HammerBro(0x0c * Fixed.PIXEL, 200);
        Asserts.that("锤子兄弟可被踩", hb.stompable(), "stompable=false");
        w.enemies.add(hb);
        int maxHammers = 0;
        int minVy = 0;
        for (int f = 0; f < 300; f++) {
            w.step(Input.NONE);
            maxHammers = Math.max(maxHammers, w.hammers.size());
            minVy = Math.min(minVy, hb.vy());
        }
        Asserts.that("300 帧内至少扔出一把锤子", maxHammers > 0, "hammers=" + maxHammers);
        Asserts.that("会出现向上速度（跳跃）", minVy < 0, "minVy=" + minVy);
        hb.kill(w);
        Asserts.that("被击杀后不再存活", !hb.alive(), "alive=true");
    }

}
