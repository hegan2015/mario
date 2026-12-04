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
        Asserts.eq("Friction[0] = $e4 = -28", friction[0], -28);
        Asserts.eq("Friction[1] = $98 = -104", friction[1], -104);
        Asserts.eq("Friction[2] = $d0 = -48", friction[2], -48);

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

        // 未核准时，真实 World 的 step 必须炸掉，而不是静默跑出假轨迹
        World real = new World(emptyLevel());
        boolean threw = false;
        try {
            real.step(Input.NONE);
        } catch (IllegalStateException | UnsupportedOperationException e) {
            threw = true;
        }
        Asserts.that("未核准时真实 World.step 拒绝运行", threw,
                "未抛异常，说明占位值被当成真实数值用了");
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

    /** 让累加器跑 {@code calls} 次，每次喂 {@code nanos}，返回逻辑总步数。 */
    private static int runFor(FrameClock c, int calls, long nanos) {
        int total = 0;
        for (int i = 0; i < calls; i++) {
            total += c.advance(nanos);
        }
        return total;
    }
}
