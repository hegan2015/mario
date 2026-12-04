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
        Asserts.that("ROM_ASSETS_APPROVED 仍为 false", !Tuning.ROM_ASSETS_APPROVED,
                "无 ROM 不应放行资源");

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
        @Override protected void stepPlayer() { order.add("player"); }
        @Override protected void stepCamera() { order.add("camera"); }
        @Override protected void stepScroll() { order.add("scroll"); }
        @Override protected void stepEnemies() { order.add("enemies"); }
        @Override protected void stepEnemyCollision() { order.add("enemyCollision"); }
        @Override protected void stepItems() { order.add("items"); }
        @Override protected void stepEntityCollision() { order.add("entityCollision"); }
        @Override protected void stepEvents() { order.add("events"); }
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
                "input>player>camera>scroll>enemies>enemyCollision>"
                        + "items>entityCollision>events>frameCount");

        w.order.clear();
        w.step(Input.NONE);
        Asserts.eq("第 1 帧帧计数=2", w.frame(), 2);
        Asserts.eq("第 1 帧步骤顺序（无敌人碰撞）",
                String.join(">", w.order),
                "input>player>camera>scroll>enemies>items>entityCollision>events>frameCount");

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
        // y=105 → 头探 y=109 → 行 (109-32)/16=4，列 (100+8)/16=6
        // 侧面探在行 5/6，脚探在行 6，故只放 (6,4) 一块，避免串扰
        TileMap ceiling = new TileMap(16, 13);
        ceiling.setTile(6, 4, 1, TileMap.Collision.SOLID);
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
}
