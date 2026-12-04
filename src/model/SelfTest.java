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
     * Tuning 的防线：未核准时读取必须抛异常。
     * 这是 P0 阶段唯一能对 Tuning 做的真实验证——数值本身无 ROM 不可验。
     */
    private static void tuningGuard() {
        System.out.println("[Tuning] 未核准防线");

        Asserts.that("ROM_APPROVED 当前为 false", !Tuning.ROM_APPROVED,
                "P0 阶段不应已核准");
        Asserts.that("ROM_SHA1 当前为空", Tuning.ROM_SHA1.isEmpty(),
                "actual=\"" + Tuning.ROM_SHA1 + "\"");

        boolean threw = false;
        try {
            Tuning.requireApproved();
        } catch (IllegalStateException e) {
            threw = true;
        }
        Asserts.that("requireApproved() 未核准时抛 IllegalStateException", threw,
                "没有抛异常，防线失效");

        // 占位值必须是 PENDING，不能是 0（0 会被误当成真实数值）
        Asserts.eq("ACC_GROUND_WALK 仍是占位", Tuning.ACC_GROUND_WALK, Tuning.PENDING);
        Asserts.eq("GRAVITY_RISE 仍是占位", Tuning.GRAVITY_RISE, Tuning.PENDING);
        Asserts.eq("GRAVITY_FALL 仍是占位", Tuning.GRAVITY_FALL, Tuning.PENDING);
        Asserts.eq("MAX_RUN 仍是占位", Tuning.MAX_RUN, Tuning.PENDING);

        // 以下不是物理手感常量，出处是需求 P-02（硬件规格），因此允许有真实值
        Asserts.eq("屏幕宽 256（需求 P-02）", Tuning.SCREEN_W, 256);
        Asserts.eq("屏幕高 240（需求 P-02）", Tuning.SCREEN_H, 240);
        Asserts.eq("逻辑瓦片 16px（256/16=16 列）", Tuning.TILE, 16);
        Asserts.eq("FPS 60（NTSC）", Tuning.FPS, 60);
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
