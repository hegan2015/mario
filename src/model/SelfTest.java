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
        demoScript();
        intermediateScreen();
        reloadScreenTimerHold();
        frameOrder();
        frameClock();
        horizontalPhysics();
        verticalPhysics();
        tileCollision();
        cameraFollow();
        areaDecode11();
        ledgeCollision();
        castleBridgeUsedBlocks();
        introPipeArea();
        areaScenery();
        backgroundColorCtrlTest();
        alteredScenery();
        enemyStream11();
        levelAddressing();
        levelLoading();
        flagpole();
        castleVictoryMode();
        victoryLuigiMessage();
        hiddenOneUp();
        timerFreeze();
        injuryInvincibility();
        stompIgnoresVerticalOffset();
        stompChainScoring();
        underwaterFlag();
        waterSurfaceClamp();
        blooper();
        cheepCheep();
        platform();
        jumpSound();
        frenzy();
        vine();
        warpZone();
        pipeAreaChange();
        loopCommand();
        firebar();
        hammerBro();
        kickedShellScoring();
        shellReviveTimer();
        flagpoleGrabFreezesTimer();
        deathLifecycle();
        gameOverAndLives();
        sideCollisionTimerExpires();
        respawnRestoresAreaMusic();
        halfwayRespawn();
        respawnRebuildsTerrain();
        powerUpItems();
        flagRaiseAndNextArea();
        brickShatterAndBump();
        coinTilePickup();
        coinTileAllLevels();
        fireballThrowing();
        koopaVariants();
        paratroopaVariants();
        stompSoundsAndParatroopaDemote();
        podoboo();
        piranhaPlants();
        bowser();
        enemyIdsAndSideCollision();
        enemyVsEnemyCollision();
        enemyCoverage();
        saveData();

        System.exit(Asserts.summary());
    }

    /**
     * 死亡重进必须重建整关瓦片，照原版「重进时 AreaParser 重铺一遍关卡数据」。
     *
     * <p>回归的是 jumpright 第 2 段（重进后）从顶点起持续 1px 的 y 分叉：
     * 段 1 里被顶过的金币问号块 {@code $c0} 在本作变成「已用块」{@code $c4}（实心）后
     * 一直留在地图里，重进后再用头顶它走实心分支把 vy 弹成 {@code $01}
     * （{@code Tuning.HEAD_BUMP_SPEED}）；原版重进后它已复原成可顶块、vy 置 {@code $00}，
     * 于是顶点多停一帧。
     */
    private static void respawnRebuildsTerrain() {
        System.out.println("[World] 死亡重进重建瓦片");
        World w = new World(LevelLoader.load(1, 1));
        TileMap map = w.level.tileMap();

        int tx = -1;
        int ty = -1;
        for (int x = 0; x < map.width() && tx < 0; x++) {
            for (int y = 0; y < map.height(); y++) {
                if (map.tileAt(x, y) == 0xc0) {
                    tx = x;
                    ty = y;
                    break;
                }
            }
        }
        Asserts.that("1-1 里能找到金币问号块 $c0", tx >= 0, "tx=" + tx);
        if (tx < 0) {
            return;
        }
        int tile0 = map.tileAt(tx, ty);
        TileMap.Collision col0 = map.collisionAt(tx, ty);

        w.player.headBumpTx = tx;
        w.player.headBumpTy = ty;
        w.stepBlockBump();
        Asserts.eq("顶过之后变成已用块 $c4", map.tileAt(tx, ty), 0xc4);
        Asserts.eq("已用块是实心", map.collisionAt(tx, ty).name(), TileMap.Collision.SOLID.name());

        w.respawn();
        Asserts.eq("重进后问号块复原成 $c0", map.tileAt(tx, ty), tile0);
        Asserts.eq("重进后碰撞属性复原", map.collisionAt(tx, ty).name(), col0.name());
        w.player.headBumpTx = tx;
        w.player.headBumpTy = ty;
        w.stepBlockBump();
        Asserts.eq("重进后再顶，仍能出物（说明不是已用块）", map.tileAt(tx, ty), 0xc4);

        // 手工构造的测试关卡没有原始区数据，重建必须直接跳过，不能覆盖测试自己填的瓦片
        World hand = new World(emptyLevel());
        Asserts.that("手工关卡不重建（resetTerrain 返回 false）",
                !hand.level.resetTerrain(), "resetTerrain 应为 false");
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
        // $28 的出处是 asm:5956-5959，条件是 GameEngineSubroutine == $0b = PlayerDeath，
        // 不是攀爬；攀爬的数值见 tuningVine()。
        Asserts.eq("死亡下坠力 = $28", Tuning.DEATH_FALL_FORCE, 0x28);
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

    /**
     * 标题画面的吸引力演示脚本（原版 asm:1085-1110 {@code DemoActionData} /
     * {@code DemoTimingData} / {@code DemoEngine}）。
     *
     * <p>为什么必须单测：这张表是「原版演示看起来像原版」的唯一依据，而它本身是死数据——
     * 抄错一位、或者状态机把「计时到期」与「动作生效」的顺序弄反，现象都只是
     * 「演示看起来怪」，没有任何报错。这里把<b>数据</b>（逐字节）与<b>机制</b>
     * （首帧即生效、每段帧数、结束哨兵）分别钉死。
     */
    /**
     * 开场过渡黑屏（{@code DisplayIntermediate}，asm:1541）。
     *
     * <p>为什么值得单测：这段的<b>全部</b>内容就是「等多久」和「等到哪一步该出文字」。
     * 时长算错、阶段边界差一格，画面上都只表现为「黑屏停久了点」或者
     * 「WORLD 1-1 闪一下就没了」——没有断言就只能靠肉眼盯，而肉眼对 2.45 秒
     * 这种量级根本不敏感。所以这里把 147 帧这个数字钉死。
     */
    private static void intermediateScreen() {
        System.out.println("[Intermediate] 开场过渡黑屏");

        // ---- 时长常量：两个数都直接从 asm 推出来 ----
        // ScreenTimer 复位值是 $07（asm:1787 lda #$07 / sta ScreenTimer）。
        Asserts.eq("ScreenTimer 复位值 = 7", IntermediateScreen.SCREEN_TIMER_TICKS, 7);
        // ScreenTimer 在 Timers 里的下标是 $20（$07a0 - $0780），属于「间隔计时器」：
        // DecTimers（asm:790-795）平时只递减 0..$14 的帧计时器，每第 21 帧才轮到它。
        Asserts.eq("间隔计时器 21 帧一格", IntermediateScreen.FRAMES_PER_TICK, 21);
        Asserts.eq("单阶段停留 147 帧", IntermediateScreen.HOLD_FRAMES, 147);

        // ---- 阶段边界：第 1..147 帧是纯黑场，第 148 帧才出文字 ----
        IntermediateScreen s = new IntermediateScreen(1, 2, 2);
        Asserts.eq("初值未出文字", s.textVisible() ? 1 : 0, 0);
        Asserts.eq("初值未走完", s.done() ? 1 : 0, 0);

        for (int i = 1; i <= 146; i++) {
            s.step();
        }
        Asserts.eq("第 146 帧仍是纯黑场", s.textVisible() ? 1 : 0, 0);
        s.step();
        Asserts.that("第 147 帧出 WORLD 文字", s.textVisible(), "第 147 帧文字该出现了");
        Asserts.that("第 147 帧还没走完", !s.done(), "文字只出现一帧就结束，玩家看不到");

        for (int i = 0; i < 146; i++) {
            s.step();
        }
        Asserts.that("文字阶段第 146 帧仍在显示", !s.done(), "文字保持时间太短");
        s.step();
        Asserts.that("第 294 帧走完", s.done(), "两段 147 帧后该结束");

        // 走完后再调用是安全空操作——UI 层按步长循环，多推一帧不能出问题。
        Asserts.that("走完后再 step 仍返回 true", s.step(), "结束后 step 应恒为 true");
        Asserts.that("走完后仍标记 done", s.done(), "done 标志被回退了");

        // ---- 显示值：命数要 +1（原版写的是 NumberofLives+1）----
        Asserts.eq("命数 2 显示成 3", new IntermediateScreen(1, 1, 2).displayedLives(), 3);
        Asserts.eq("命数 0 显示成 1", new IntermediateScreen(1, 1, 0).displayedLives(), 1);
        Asserts.eq("世界号原样保留", new IntermediateScreen(8, 4, 5).worldNumber, 8);
        Asserts.eq("关卡号原样保留", new IntermediateScreen(8, 4, 5).levelNumber, 4);

        // ---- 跳过条件：asm:1546 AltEntranceControl != 0 时不显示 ----
        // 管道/横管换区进来再糊一屏黑屏会很突兀，原版就是直接跳 NoInter。
        World fresh = new World(LevelLoader.load(1, 1));
        Asserts.that("普通开局要显示过渡", IntermediateScreen.shouldShow(fresh),
                "开局不放 WORLD 1-1 黑屏");
        World fromPipe = new World(LevelLoader.load(1, 1), false, 3, 0);
        Asserts.that("管道换区进来不显示过渡", !IntermediateScreen.shouldShow(fromPipe),
                "从管子里出来又黑屏一次");
        World over = new World(LevelLoader.load(1, 1));
        over.gameOver = true;
        Asserts.that("游戏结束走另一套文案，不算普通过渡", !IntermediateScreen.shouldShow(over),
                "GameOverInter 与 WORLD x-y 文案冲突");
    }

    /**
     * 重进流水线的中间屏窗口由 {@code ScreenTimer} 决定，不是常数。
     *
     * <p>为什么必须钉死：这段窗口此前写成常量 140 帧（{@link World#RELOAD_SCREEN_HOLD_FRAMES}），
     * 在「一直按右」场景里恰好与原版对上，于是没人发现它只是相位对齐时的巧合。
     * 换一份按键脚本（jumpright）后原版窗口变成 131 帧、本作仍 140，黑屏就长 9 帧，
     * 重进之后整段帧号后移，逐帧差分里表现为「重生后到处都在分叉」——现象像物理 bug，
     * 实际只是这段计时器没照原版接。
     *
     * <p>原版语义（asm:1786-1788 {@code ResetScreenTimer} + asm:790-795 {@code DecTimers}）：
     * {@code ScreenTimer}（{@code $07a0}）在 {@code Timers} 里下标 {@code $20}，
     * 属「间隔计时器」，每 21 帧才减 1 格；复位成 7 后要数满 7 格窗口才结束，
     * 所以窗口长度 = 首格延迟（1..21，看区间计时器相位）+ 6 x 21 = 127..147 帧。
     */
    private static void reloadScreenTimerHold() {
        System.out.println("[Reload] 中间屏窗口由 ScreenTimer 驱动（相位相关，非常数）");

        Asserts.eq("窗口结束到摆位帧 = 21 帧（ROM 实测 546→567）",
                World.RELOAD_HOLD_END_TO_PLACE, 21);
        Asserts.eq("ScreenTimer 复位值 = 7", IntermediateScreen.SCREEN_TIMER_TICKS, 7);

        World w = new World(LevelLoader.load(1, 1));
        w.player.y = Fixed.of(600, 0);
        w.player.life = Player.Life.ALIVE;
        int lives0 = w.lives;
        for (int i = 0; i < 900 && w.lives == lives0; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("命已扣掉", w.lives, lives0 - 1);
        // asm:2997 ContinueGame 的 `sta TimerControl`：不照抄会让 IntervalTimerControl
        // 多冻 40 多帧，窗口跟着变长（实测黑屏 199 帧 vs 原版 155）。
        Asserts.eq("扣命当帧主计时控制清零", w.timerControl, 0);

        int setChain = -1;
        int holdEndChain = -1;
        int prevTimer = -1;
        int lastDecChain = -1;
        int decs = 0;
        int minGap = Integer.MAX_VALUE;
        int maxGap = 0;
        boolean sawSecondary = false;
        for (int i = 0; i < 1000 && w.reloading(); i++) {
            w.step(Input.NONE);
            if (!w.reloading()) {
                break;
            }
            if (w.reloadPhase() != World.ReloadPhase.SCREEN_ROUTINE) {
                sawSecondary |= w.reloadPhase() == World.ReloadPhase.SECONDARY;
                continue;
            }
            int chain = w.reloadScreenFrames();
            int timer = w.screenTimer();
            if (setChain < 0 && timer == IntermediateScreen.SCREEN_TIMER_TICKS) {
                setChain = chain;
            } else if (setChain >= 0 && prevTimer >= 0 && timer < prevTimer) {
                decs++;
                if (lastDecChain >= 0) {
                    int gap = chain - lastDecChain;
                    minGap = Math.min(minGap, gap);
                    maxGap = Math.max(maxGap, gap);
                }
                lastDecChain = chain;
            }
            if (setChain >= 0 && timer == 0 && holdEndChain < 0) {
                holdEndChain = chain;
            }
            prevTimer = timer;
        }

        Asserts.eq("ScreenTimer 在链内第 6 帧复位（task 6 DisplayIntermediate）",
                setChain, World.RELOAD_SCREEN_HOLD_START - World.RELOAD_SCREEN_ROUTINE_START);
        Asserts.eq("窗口内共减 7 格（7 -> 0）", decs, IntermediateScreen.SCREEN_TIMER_TICKS);
        Asserts.eq("每格间隔恒为 21 帧（间隔计时器）", maxGap, IntermediateScreen.FRAMES_PER_TICK);
        Asserts.that("首格延迟在 1..21 帧内", minGap >= 1 && minGap <= 21,
                "首格延迟越界：" + minGap);
        Asserts.that("窗口确实结束了（screenTimer 归零过）", holdEndChain > setChain,
                "setChain=" + setChain + " holdEndChain=" + holdEndChain);
        // 摆位帧 = 归零那一帧的 elapsed + 19；这是「窗口长度非常数」的可观察后果。
        Asserts.eq("摆位帧 = 窗口归零帧 + 19",
                w.reloadPlaceAt(),
                holdEndChain + World.RELOAD_SCREEN_ROUTINE_START + World.RELOAD_HOLD_END_TO_PLACE);
        Asserts.that("走过二级初始化阶段", sawSecondary, "没观察到 SECONDARY 阶段");
        Asserts.that("流水线已走完", !w.reloading(), "仍有 reloadPhase=" + w.reloadPhase());
        Asserts.eq("重进后玩家回到出生点 X", Fixed.px(w.player.x), 40);
        Asserts.eq("链外 reloadScreenFrames 读作 -1", w.reloadScreenFrames(), -1);
    }

    private static void demoScript() {
        System.out.println("[DemoEngine] 吸引力演示脚本");

        // ---- 数据本身：逐字节对照反汇编 ----
        Asserts.eq("DemoActionData 21 项", DemoEngine.ACTION_DATA.length, 21);
        Asserts.eq("DemoTimingData 22 项", DemoEngine.TIMING_DATA.length, 22);
        Asserts.eq("动作首项 $01（右）", DemoEngine.ACTION_DATA[0], 0x01);
        Asserts.eq("计时首项 $9b", DemoEngine.TIMING_DATA[0], 0x9b);
        Asserts.eq("动作末项 $00（空输入）", DemoEngine.ACTION_DATA[20], 0x00);
        Asserts.eq("计时末项 $ff", DemoEngine.TIMING_DATA[20], 0xff);
        Asserts.eq("结束哨兵（动作表里没有，只在计时表）", DemoEngine.TIMING_DATA[21], 0x00);
        Asserts.that("计时表除哨兵外都非零",
                java.util.Arrays.stream(DemoEngine.TIMING_DATA, 0, 21).allMatch(t -> t > 0),
                "零值会被状态机当成「演示结束」");

        // 总帧数 = 21 段计时之和 = $45f = 1119
        int sum = 0;
        for (int i = 0; i < 21; i++) {
            sum += DemoEngine.TIMING_DATA[i];
        }
        Asserts.eq("TOTAL_FRAMES = 1119", DemoEngine.TOTAL_FRAMES, 1119);
        Asserts.eq("TOTAL_FRAMES = 计时之和", DemoEngine.TOTAL_FRAMES, sum);

        // ---- 机制：逐帧吐出按键位，顺序与段长都要对 ----
        DemoEngine d = new DemoEngine();
        Asserts.eq("初值 frames", d.frames(), 0);
        Asserts.eq("初值 over", d.over() ? 1 : 0, 0);

        java.util.List<Integer> bits = new java.util.ArrayList<>();
        int guard = 0;
        while (guard++ < 10000) {
            int b = d.nextBits();
            if (d.over()) {
                // 原版 DemoOver 那一帧直接 rts（不进 DoAction），不产生动作帧
                break;
            }
            bits.add(b);
        }
        Asserts.eq("演示总帧数 = 1119", bits.size(), 1119);
        Asserts.eq("结束后 frames 不再涨", d.frames(), 1119);

        // 逐段核对：段 i 应当正好是 TIMING_DATA[i] 帧的 ACTION_DATA[i]
        int pos = 0;
        boolean aligned = true;
        StringBuilder bad = new StringBuilder();
        for (int seg = 0; seg < 21; seg++) {
            for (int k = 0; k < DemoEngine.TIMING_DATA[seg]; k++) {
                if (pos + k >= bits.size() || bits.get(pos + k) != DemoEngine.ACTION_DATA[seg]) {
                    aligned = false;
                    bad.append("段").append(seg).append("第").append(k).append("帧 ");
                    break;
                }
            }
            pos += DemoEngine.TIMING_DATA[seg];
        }
        Asserts.that("21 段动作与计时逐帧对齐", aligned, bad.toString());

        // 首段 155 帧全是「右」，第 156 帧换「A」——这正是原版演示的开场
        Asserts.eq("第 1 帧 = 右", bits.get(0), 0x01);
        Asserts.eq("第 155 帧仍是右", bits.get(154), 0x01);
        Asserts.eq("第 156 帧 = A", bits.get(155), 0x80);
        Asserts.eq("末段最后一帧 = 空输入", bits.get(1118), 0x00);

        // 演示结束后幂等：不再吐按键、帧数不涨（原版 carry 置位后不再 DoAction）
        Asserts.eq("结束后 nextBits=0", d.nextBits(), 0);
        Asserts.eq("结束后 frames 仍为 1119", d.frames(), 1119);

        // ---- 位 -> Input 映射（SMB1 的按键位定义在 asm:651-658） ----
        Input right = DemoEngine.toInput(0x01);
        Asserts.that("$01 = 右", right.right && !right.left && !right.jump && !right.run,
                "right=" + right.right + " left=" + right.left);
        Input left = DemoEngine.toInput(0x02);
        Asserts.that("$02 = 左", left.left && !left.right, "left=" + left.left + " right=" + left.right);
        Input up = DemoEngine.toInput(0x08);
        Asserts.that("$08 = 上", up.up && !up.down, "up=" + up.up);
        Input down = DemoEngine.toInput(0x04);
        Asserts.that("$04 = 下", down.down && !down.up, "down=" + down.down);
        Input a = DemoEngine.toInput(0x80);
        Asserts.that("$80 = 跳（A）", a.jump && !a.run, "jump=" + a.jump + " run=" + a.run);
        Input b = DemoEngine.toInput(0x40);
        Asserts.that("$40 = 跑（B）", b.run && !b.jump, "run=" + b.run + " jump=" + b.jump);
        Input runLeft = DemoEngine.toInput(0xc2);
        Asserts.that("$c2 = 跳+跑+左",
                runLeft.jump && runLeft.run && runLeft.left && !runLeft.right,
                "jump=" + runLeft.jump + " run=" + runLeft.run + " left=" + runLeft.left);
        Input none = DemoEngine.toInput(0x00);
        Asserts.that("$00 = 什么都不按",
                !none.left && !none.right && !none.up && !none.down && !none.run && !none.jump,
                "有键被误读成按下");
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
        // frameCount 排在 timers 之后：asm:806 `inc FrameCounter` 在计时器递减之后、
        // 伪随机/OperModeExecutionTree 之前。
        // enemyCollision 排在 enemies 之前：原版 RunNormalEnemies 是
        // 「算包围盒 → PlayerEnemyCollision(asm:9077) → EnemyMovementSubs(asm:9080)」，
        // 判玩家碰撞时敌人还没执行本帧移动。
        Asserts.eq("第 0 帧步骤顺序",
                String.join(">", w.order),
                "input>timers>frameCount>injuryBlink>player>camera>scroll>enemyCollision>enemies>"
                        + "items>entityCollision>events>exit>timer");

        w.order.clear();
        w.step(Input.NONE);
        Asserts.eq("第 1 帧帧计数=2", w.frame(), 2);
        // 玩家×敌人这条路径不再有隔帧门（原版那道 `lsr / bcs` 的相位靠 FrameCounter，
        // 原版会掉帧跳号，本作复现不出来；见 World.stepEnemyCollision 的说明），
        // 所以奇偶帧的步骤顺序现在完全相同。
        Asserts.eq("第 1 帧步骤顺序（与第 0 帧同序）",
                String.join(">", w.order),
                "input>timers>frameCount>injuryBlink>player>camera>scroll>enemyCollision>enemies>"
                        + "items>entityCollision>events>exit>timer");

        // 旗杆先于计时器（asm:5334 FlagpoleRoutine 在 5335 RunGameTimer 之前），Bug9 回归。
        int iExit = w.order.indexOf("exit");
        int iTimer = w.order.indexOf("timer");
        Asserts.that("通关判定排在关卡计时之前", iExit >= 0 && iTimer > iExit,
                "exit=" + iExit + " timer=" + iTimer);

        // 隔帧规律的静态判据仍在（敌人×敌人 asm:11547 / 火球×敌人 asm:11067 用），
        // 只是玩家×敌人那条路径改成靠帧序对齐，见 stepEnemyCollision 的说明。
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
        // 判据不能用「5 帧内 y 真的变大」：照 asm:5904 OnGroundStateSub，地面态当帧
        // 不积分垂直，走出悬崖的第一帧只由帧末 BG 碰撞（asm:11911 SetFallS）把状态
        // 降级成下落，下一帧才起步；而起步力 INIT_VERTICAL_FORCE_DOWN($28) 是亚像素量，
        // 从静止要 6 帧才走满 1/16 px。所以改判两件事：状态确实降级、再多跑几帧真的位移。
        Asserts.eq("空地图上玩家状态降级为下落", real.player.playerState, Player.STATE_FALL);
        for (int i = 0; i < 10; i++) {
            real.step(Input.NONE);
        }
        Asserts.that("空地图上玩家受重力真的下落", real.player.y > 0,
                "y(定点)=" + real.player.y + "，说明垂直物理没接进帧循环");

        // 滚动段（ScrollHandler）必须夹在「移动」与「背景碰撞」之间，不能等到帧末。
        // 判据用 ROM 实测值：1-1 右跑+周期跳（A 整体延后 1 帧，脚本见 probe.FrameTable），
        // 帧 198 相机 194、帧 199 撞墙当帧仍滚到 195。
        // 若把滚动挪到碰撞之后，帧 199 会被本帧刚置的 SideCollisionTimer 挡住 → 停在 194。
        World scroll = new World(LevelLoader.load(1, 1));
        for (int f = 1; f <= 199; f++) {
            int t = f - 1;
            boolean a = t > 0 && ((t - 1) % 60) < 12;   // 与 JUMP_PERIOD/JUMP_HOLD 同规则
            scroll.step(new Input(false, true, false, false, false, a));
            if (f == 198) {
                Asserts.eq("帧 198 相机 = 原版 194", scroll.camera.leftBound(), 194);
            }
        }
        Asserts.eq("帧 199 撞墙当帧仍滚动（原版 195）", scroll.camera.leftBound(), 195);
        Asserts.eq("撞墙计时器当帧已置 $10", scroll.player.sideCollisionTimer,
                Tuning.SIDE_COLLISION_TIMER);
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
        Asserts.eq("落地：不改碰撞位（原版 $0490 只清左右位）",
                p1.collisionBits, Tuning.COLLISION_BITS_FREE);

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
        // 瓦片号必须取「实心 metatile」（$10 起，判定见 asm:12359 CheckForSolidMTiles
        // 与 Tuning.SOLID_MTILE_UPPER_EXT）：原先这里写 1，那是可顶块，按 asm:11968
        // PlayerHeadCollision → asm:7316 BumpBlock 应写 vy=$00 而非 $01。
        TileMap ceiling = new TileMap(16, 13);
        ceiling.setTile(6, 5, 0x10, TileMap.Collision.SOLID);
        Player p3 = smallPlayer(100, 105);
        p3.vy = -2;
        p3.playerState = Player.STATE_JUMP;
        p3.resolveCollisions(ceiling);
        Asserts.eq("撞头：实心块把 vy 置为 HEAD_BUMP_SPEED", p3.vy, Tuning.HEAD_BUMP_SPEED);
        Asserts.eq("撞头：不改碰撞位（原版不清上下位，永远为 1）",
                p3.collisionBits, Tuning.COLLISION_BITS_FREE);
        // ---- 撞可顶块（砖块/问号块）：asm:7316 BumpBlock 写的是 vy=$00，不是 $01 ----
        TileMap brickCeil = new TileMap(16, 13);
        brickCeil.setTile(6, 5, 1, TileMap.Collision.SOLID);
        Player p3b = smallPlayer(100, 105);
        p3b.vy = -2;
        p3b.playerState = Player.STATE_JUMP;
        p3b.resolveCollisions(brickCeil);
        Asserts.eq("撞可顶块：vy 清为 0（与实心块的 $01 分档）", p3b.vy, 0);
        Asserts.that("撞可顶块：仍记录到被顶的块", p3b.headBumpTx == 6 && p3b.headBumpTy == 5,
                "tx=" + p3b.headBumpTx + " ty=" + p3b.headBumpTy);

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
        Asserts.that("撞墙：右侧碰撞位被清（asm:12350 是清位不是置位）",
                (p4.collisionBits & Player.COLLIDE_RIGHT) == 0,
                "collisionBits=$" + Integer.toHexString(p4.collisionBits));
        Asserts.that("撞墙：左侧位保持「畅通」",
                (p4.collisionBits & Player.COLLIDE_LEFT) != 0,
                "collisionBits=$" + Integer.toHexString(p4.collisionBits));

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
        // 两列的 metatile 必须不同：左列是「左半」、右列是「右半」（asm:3857 用
        // AreaObjectLength 作 VerticalPipeData 的下标，第一列 1、第二列 0）。
        Asserts.eq("x28 管道顶（装饰管左半）", m.tileAt(28, 9), 0x12);
        Asserts.eq("x28 管道身（左半）", m.tileAt(28, 10), 0x14);
        Asserts.eq("x28 管道上沿为空", m.tileAt(28, 8), 0);
        Asserts.eq("x29 管道第二列（装饰管右半）", m.tileAt(29, 9), 0x13);
        Asserts.eq("x29 管道身（右半）", m.tileAt(29, 10), 0x15);
        Asserts.eq("x30 管道只有两列宽", m.tileAt(30, 9), 0);
        Asserts.eq("x38 管道 3 格高", m.tileAt(38, 8), 0x12);
        Asserts.eq("x46 管道 4 格高", m.tileAt(46, 7), 0x12);
        Asserts.eq("x57 可进入管道顶（左半 $10）", m.tileAt(57, 7), 0x10);
        Asserts.eq("x58 可进入管道顶（右半 $11）", m.tileAt(58, 7), 0x11);
        Asserts.eq("x58 可进入管管身（右半 $15）", m.tileAt(58, 8), 0x15);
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
     * 开场横管 {@code IntroPipe}（行 13 对象，跳转表下标 34，asm:3786）。
     *
     * <p>为什么必须单测：这个对象号早先没有实现，{@code $29}（管道过场区，1-2/2-2/7-2 的
     * 入场区）一解码就抛「未实现的对象」。它不像别的对象那样只画两根管口——
     * 竖直段固定 8 行、管口固定在第 9/10 行（{@code ldy #$0a} → {@code dey dey} 得
     * {@code $05=8}、{@code x=$05+1}），且竖直段那两列要把行 0-6 无条件清空、
     * 行 7 写成竖管口，否则会跟「出口管」长得一模一样（asm:3792 的注释原话
     * "because otherwise it will look like exit pipe"）。
     */
    /**
     * 树台/蘑菇台台面的碰撞分类（{@code $16/$17/$18}、{@code $19/$1a/$1b}）。
     *
     * <p>为什么必须单测：{@code collisionOf} 早先没有这几个 metatile 的分支，
     * 全落进 {@code default → PASSABLE}，于是 1-3 开场第一个要跳的树台<b>能直接穿过去</b>
     * （玩家从台面上方落下，脚底一路穿过台面掉进坑）。台面上还坐着 1-3 首个敌人
     * Lakitu（worldX=144, id=$11），穿台后玩家根本站不上去。
     *
     * <p>原版判据 asm:12359 {@code CheckForSolidMTiles}：按 metatile 高 2 位分类取阈值
     * （{@code SolidMTileUpperExt: $10,$61,$88,$c4}）。台面三件套在 0x00-0x3f 档、
     * 阈值 {@code $10}，全部 {@code >= $10} → 实心；台下的树干 {@code $4c} / 菇柄
     * {@code $4f/$50} 在 0x40-0x7f 档、阈值 {@code $61}，均 {@code < $61} → 不实心。
     */
    private static void ledgeCollision() {
        System.out.println("[AreaDecoder] 树台/蘑菇台台面碰撞");

        TileMap m = LevelLoader.load(1, 3).tileMap();
        // 1-3 第一块树台：第 10 行 col 18..21 = $16 $17 $17 $18
        Asserts.eq("树台起始段 $16", m.tileAt(18, 10), 0x16);
        Asserts.eq("树台中段 $17", m.tileAt(19, 10), 0x17);
        Asserts.eq("树台末段 $18", m.tileAt(21, 10), 0x18);
        for (int c = 18; c <= 21; c++) {
            Asserts.that("树台台面可站 col=" + c,
                    m.collisionAt(c, 10) == TileMap.Collision.SOLID,
                    "tile=0x" + Integer.toHexString(m.tileAt(c, 10))
                            + " collision=" + m.collisionAt(c, 10));
        }
        Asserts.eq("台下树干 $4c 仍是装饰", m.tileAt(19, 11), 0x4c);
        Asserts.that("台下树干不挡人",
                m.collisionAt(19, 11) == TileMap.Collision.PASSABLE,
                "collision=" + m.collisionAt(19, 11));

        // 真跑一遍：从台面上方落下（台面顶像素 y = STATUS_BAR_HEIGHT + 10*16 = 192），
        // 修复前脚底会穿过 192 一路掉进坑，修复后应当停在 192。
        World w = new World(LevelLoader.load(1, 3));
        w.skipEntranceFrame();
        w.player.life = Player.Life.ALIVE;
        w.player.x = Fixed.of(304, 0);
        w.player.y = Fixed.of(150, 0);
        w.player.vy = 0;
        w.player.vyFraction = 0;
        w.camera.setLeftBound(240);
        for (int f = 0; f < 40; f++) {
            w.player.life = Player.Life.ALIVE;
            w.step(Input.NONE);
        }
        Asserts.eq("落到树台上后脚底停在台面顶", w.player.boxBottom(),
                Tuning.STATUS_BAR_HEIGHT + 10 * 16);
    }

    /**
     * 城堡吊桥 {@code $89}、已用块 {@code $c4}、非地面关道具砖 {@code $5a-$5e} 的碰撞分类。
     *
     * <p>为什么必须单测：这三组 metatile 早先都没有分支，全部落进
     * {@code collisionOf} 的 {@code default → PASSABLE}。后果按严重度排：
     * <ul>
     *   <li>{@code $89}：1-4 结尾吊桥（c128-c140, r8）变成空气，玩家走不到斧头 → <b>无法通关</b>；</li>
     *   <li>{@code $c4}：1-4 中段 11 处已用块变成空气，玩家会提前掉坑；</li>
     *   <li>{@code $5a-$5e}：1-2 的 6 处道具砖既站不上、也顶不出道具。</li>
     * </ul>
     *
     * <p>原版判据 asm:12359 {@code CheckForSolidMTiles}：按 metatile 高 2 位分档取阈值
     * （{@code SolidMTileUpperExt: $10,$61,$88,$c4}）。{@code $89} 在 0x80-0xbf 档、
     * 阈值 {@code $88} → {@code $89 >= $88} 实心；{@code $c4} 在 0xc0-0xff 档、
     * 阈值 {@code $c4} → {@code $c4 >= $c4} 实心。道具砖 {@code $5a-$5e} 原版
     * asm:7362-7365 注明与 {@code $55-$59}「functionally identical」，故同归可顶块。
     *
     * <p>另一条独立证据：{@code $c4} 是本作「顶过之后的已用块」——见本文件
     * {@code tileAt(...) == 0xc4} 的两处断言，它必须仍然是实心，否则顶过的问号块
     * 会变成可以穿过去的洞。
     */
    private static void castleBridgeUsedBlocks() {
        System.out.println("[AreaDecoder] 城堡吊桥 $89 / 已用块 $c4 / 道具砖 $5a-$5e 碰撞");

        // ── 1-4 结尾吊桥：c128..c140 的 r8 全是 $89，必须实心 ──
        TileMap castle = LevelLoader.load(1, 4).tileMap();
        for (int c = 128; c <= 140; c++) {
            Asserts.eq("1-4 吊桥 tile c" + c + " r8", castle.tileAt(c, 8), 0x89);
            Asserts.that("1-4 吊桥可站 c" + c + " r8",
                    castle.collisionAt(c, 8) == TileMap.Collision.SOLID,
                    "collision=" + castle.collisionAt(c, 8));
        }

        // ── 1-4 已用块 $c4：逐格扫，凡是 $c4 就必须 SOLID ──
        int usedBlocks = 0;
        for (int r = 0; r < castle.height(); r++) {
            for (int c = 0; c < castle.width(); c++) {
                if (castle.tileAt(c, r) == 0xc4) {
                    usedBlocks++;
                    Asserts.that("1-4 已用块实心 c" + c + " r" + r,
                            castle.collisionAt(c, r) == TileMap.Collision.SOLID,
                            "collision=" + castle.collisionAt(c, r));
                }
            }
        }
        Asserts.that("1-4 确实存在已用块（否则上面的扫描是空转）", usedBlocks > 0,
                "count=" + usedBlocks);

        // ── 1-2 道具砖 $5a-$5e：与 $55-$59 同族，必须是可顶块 ──
        TileMap under = LevelLoader.load(1, 2).tileMap();
        int propBricks = 0;
        for (int r = 0; r < under.height(); r++) {
            for (int c = 0; c < under.width(); c++) {
                int t = under.tileAt(c, r);
                if (t >= 0x5a && t <= 0x5e) {
                    propBricks++;
                    Asserts.that("1-2 道具砖 $5a-$5e 可顶 c" + c + " r" + r,
                            under.collisionAt(c, r) == TileMap.Collision.BREAKABLE,
                            "tile=0x" + Integer.toHexString(t)
                                    + " collision=" + under.collisionAt(c, r));
                }
            }
        }
        Asserts.that("1-2 确实存在道具砖 $5a-$5e（否则上面的扫描是空转）",
                propBricks > 0, "count=" + propBricks);

        // ── 真跑一遍：站到 1-4 吊桥上（桥面顶像素 y = STATUS_BAR_HEIGHT + 8*16 = 160）──
        // 修复前桥面是空气，玩家会一路坠到水域；修复后应停在 160。
        World w = new World(LevelLoader.load(1, 4));
        w.skipEntranceFrame();
        // 吊桥起点 c128 → 世界像素 x = 128*16 = 2048，放上方 30px 落下。
        w.player.x = Fixed.of(128 * 16, 0);
        w.player.y = Fixed.of(160 - 30, 0);
        w.player.vy = 0;
        w.player.vyFraction = 0;
        w.camera.setLeftBound(128 * 16 - 120);
        for (int f = 0; f < 40; f++) {
            w.player.life = Player.Life.ALIVE;
            w.step(Input.NONE);
        }
        Asserts.eq("落到 1-4 吊桥上后脚底停在桥面顶", w.player.boxBottom(),
                Tuning.STATUS_BAR_HEIGHT + 8 * 16);
    }

    private static void introPipeArea() {
        System.out.println("[AreaDecoder] 管道过场区 $29 与开场横管");

        // 只有世界 1/2/4/7 有该区（AreaAddrOffsets 里都指向 $29），四处的数据同源。
        int[] worlds = {1, 2, 4, 7};
        for (int w : worlds) {
            int ptr = AreaAddress.areaPointer(w - 1, 1);
            Asserts.eq(w + " 世界管道过场区 ptr", ptr, 0x29);
            AreaDecoder.Result r = AreaDecoder.decode(
                    AreaAddress.levelData(ptr), AreaAddress.areaType(ptr), true);
            Asserts.eq(w + " 过场区宽度", r.tileMap.width(), 32);
            Asserts.eq(w + " 过场区入场方式 = 7（管道开场）", r.playerEntrance, 7);
        }
        // 管道过场区不是关卡，(world, stage) 表必须跳过它。
        Asserts.that("1-2 落到地下关而不是过场区",
                LevelLoader.areaPointer(1, 2) == 0xc0, "");

        int ptr29 = AreaAddress.areaPointer(0, 1);
        TileMap m = AreaDecoder.decode(
                AreaAddress.levelData(ptr29), AreaAddress.areaType(ptr29), true).tileMap;

        // 管口 4 列（固定长度 3 + 起始列），行 9/10，与出口管同一批 metatile，
        // 只是行号由 $0a 而不是 b1 低半字节决定。
        Asserts.eq("管口首列上行 $1c", m.tileAt(10, 9), 0x1c);
        Asserts.eq("管口第二列上行 $1d", m.tileAt(11, 9), 0x1d);
        Asserts.eq("管口第三列上行 $1e", m.tileAt(12, 9), 0x1e);
        Asserts.eq("管口末列（开口）上行 $15", m.tileAt(13, 9), 0x15);
        Asserts.eq("管口首列下行 $1f", m.tileAt(10, 10), 0x1f);
        Asserts.eq("管口第二列下行 $20", m.tileAt(11, 10), 0x20);
        Asserts.eq("管口第三列下行 $21", m.tileAt(12, 10), 0x21);
        Asserts.eq("管口末列（开口）下行 $15", m.tileAt(13, 10), 0x15);

        // 竖直段只在前两列（SIDE_PIPE_SHAFT[$03]/[$02] 都是 0 → 不画），
        // 后两列铺完 8 行竖井后又被清空，只剩行 7 的竖管口。
        Asserts.eq("竖管口左列在行 7", m.tileAt(12, 7), 0x20);
        Asserts.eq("竖管口右列在行 7", m.tileAt(13, 7), 0x20);
        Asserts.eq("行 7 之外无竖管口", m.tileAt(11, 7), 0);
        Asserts.eq("竖井行 0 被清空", m.tileAt(12, 0), 0);
        Asserts.eq("竖井行 6 被清空", m.tileAt(12, 6), 0);
        Asserts.eq("行 8 不画管身", m.tileAt(12, 8), 0);

        // 地形本身照 GroundArea 铺满第 11/12 行。
        Asserts.eq("入场区地面第 11 行", m.tileAt(0, 11), 0x54);
        Asserts.eq("入场区地面第 12 行", m.tileAt(0, 12), 0x54);

        // 没有 $29 的世界不该被凭空造出该区（area 表本身就是证据）。
        Asserts.that("世界 3 没有管道过场区",
                LevelLoader.areaPointer(3, 2) != 0x29, "");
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
     * 背景配色控制 {@code BackgroundColorCtrl}（$0744）的两个来源：
     * 区域头低 3 位（asm:4404-4412）与行 14 对象（asm:3553-3565 {@code Alter2}）。
     *
     * <p>它决定天空色（{@code BackgroundColors}，asm:1427）与整体地面配色
     * （{@code GetBackgroundColor}，asm:1436-1442）：4 黑天、5 白天雪、6 夜天雪、7 城堡。
     * 32 关里实际用到的正是 SMB 那几关的特殊配色——World 3 夜色、5 与 7-1 雪地、6-3 白砖。
     */
    private static void backgroundColorCtrlTest() {
        System.out.println("[AreaDecoder] 背景配色控制（BackgroundColorCtrl）");

        // ---- 来源一：区域头低 3 位，>= 4 才是配色控制，否则当前景装饰 ----
        // 3-3 = GroundArea1，头 $94 → 低 3 位 4
        AreaDecoder.Result r33 = AreaDecoder.decode(LevelData.LEVELS[3].clone(), Levels.AREA_TYPE_GROUND);
        Asserts.eq("3-3 头部 $94 → ctrl=4（黑天）", r33.backgroundColorCtrl, 4);
        Asserts.eq("3-3 前景装饰被归零", r33.foregroundScenery, 0);

        // 5-1 = GroundArea11，头 $95 → 5（白天地面组）
        Asserts.eq("5-1 头部 $95 → ctrl=5（雪地）",
                AreaDecoder.decode(LevelData.LEVELS[13].clone(), Levels.AREA_TYPE_GROUND).backgroundColorCtrl, 5);

        // 6-3 = GroundArea14，头 $97 → 7（整表换城堡配色）
        Asserts.eq("6-3 头部 $97 → ctrl=7（城堡配色）",
                AreaDecoder.decode(LevelData.LEVELS[16].clone(), Levels.AREA_TYPE_GROUND).backgroundColorCtrl, 7);

        // 1-1 头 $50：低 3 位 0，不设控制
        Asserts.eq("1-1 不设配色控制", AreaDecoder.decode(Levels.L_GROUND_AREA6.clone(),
                Levels.AREA_TYPE_GROUND).backgroundColorCtrl, 0);
        Asserts.eq("1-1 前景装饰仍是 0", AreaDecoder.decode(Levels.L_GROUND_AREA6.clone(),
                Levels.AREA_TYPE_GROUND).foregroundScenery, 0);

        // ---- 来源二：行 14 对象里 d6 置位的那支（Alter2） ----
        // 3-1 = GroundArea5：头部不设，首屏对象 b1=$66（d6 置位、低 3 位 6）→ 夜色
        AreaDecoder.Result r31 = AreaDecoder.decode(LevelData.LEVELS[7].clone(), Levels.AREA_TYPE_GROUND);
        Asserts.eq("3-1 行 14 对象设 ctrl=6（夜色）", r31.backgroundColorCtrl, 6);

        // d6 置位但低 3 位 < 4：只改前景装饰，不动 ctrl（asm:3561-3564）。
        // 注：逐列生效的效果由 alteredScenery() 覆盖，这里只看头部字段没被改写。
        byte[] low3 = {0x00, 0x10, 0x0e, 0x02, (byte) 0xfd};
        AreaDecoder.Result low = AreaDecoder.decode(low3, Levels.AREA_TYPE_GROUND);
        Asserts.eq("低 3 位=2 不改 ctrl", low.backgroundColorCtrl, 0);
        Asserts.eq("低 3 位=2 前景装饰仍取头部值", low.foregroundScenery, 0);

        // d6 清零的行 14 对象走另一支（改地形控制/背景装饰，asm:3539-3551），低 3 位再多也不是 ctrl
        byte[] alter1 = {0x00, 0x10, 0x0e, 0x07, (byte) 0xfd};
        AreaDecoder.Result a1 = AreaDecoder.decode(alter1, Levels.AREA_TYPE_GROUND);
        Asserts.eq("d6=0 时低 3 位 7 不改 ctrl", a1.backgroundColorCtrl, 0);

        // 头部已有的 ctrl 不会被 d6=0 的对象清掉
        byte[] keep = {0x05, 0x10, 0x0e, 0x07, (byte) 0xfd};
        Asserts.eq("头部 5 不被 d6=0 对象覆盖",
                AreaDecoder.decode(keep, Levels.AREA_TYPE_GROUND).backgroundColorCtrl, 5);

        // d6 置位且低 3 位 >= 4 时，按对象流顺序「后者覆盖前者」
        byte[] twice = {0x00, 0x10, 0x0e, 0x66, 0x0e, 0x45, (byte) 0xfd};
        Asserts.eq("后出现的 ctrl 覆盖前面", AreaDecoder.decode(twice,
                Levels.AREA_TYPE_GROUND).backgroundColorCtrl, 5);

        // ---- Level 层：解码结果必须一路带到 LevelLoader ----
        Asserts.eq("LevelLoader 5-1 ctrl", LevelLoader.load(5, 1).backgroundColorCtrl(), 5);
        Asserts.eq("LevelLoader 3-3 ctrl", LevelLoader.load(3, 3).backgroundColorCtrl(), 4);
        Asserts.eq("LevelLoader 7-1 ctrl", LevelLoader.load(7, 1).backgroundColorCtrl(), 5);
        Asserts.eq("LevelLoader 6-3 ctrl", LevelLoader.load(6, 3).backgroundColorCtrl(), 7);
        Asserts.eq("LevelLoader 3-1 ctrl", LevelLoader.load(3, 1).backgroundColorCtrl(), 6);
        Asserts.eq("LevelLoader 1-1 ctrl", LevelLoader.load(1, 1).backgroundColorCtrl(), 0);
        // 手工构造的关卡默认 0
        Asserts.eq("手工关卡 ctrl=0", SelfTest.emptyLevel().backgroundColorCtrl(), 0);

        // 32 关全表：只有这 8 关有特殊配色，其余为 0（关号 → ctrl）
        int[][] special = {
                {3, 1, 6}, {3, 2, 6}, {3, 3, 4},
                {5, 1, 5}, {5, 2, 5},
                {6, 1, 4}, {6, 2, 4}, {6, 3, 7},
                {7, 1, 5},
        };
        int specialCount = 0;
        for (int w = 1; w <= 8; w++) {
            for (int s = 1; s <= 4; s++) {
                int want = 0;
                for (int[] sp : special) {
                    if (sp[0] == w && sp[1] == s) {
                        want = sp[2];
                    }
                }
                if (want != 0) {
                    specialCount++;
                }
                int got = LevelLoader.load(w, s).backgroundColorCtrl();
                Asserts.eq(w + "-" + s + " 配色控制", got, want);
            }
        }
        Asserts.eq("特殊配色关数", specialCount, 9);
    }

    /**
     * 行 14 对象对装饰的逐列改写（{@link AreaDecoder}，{@code smbdis.asm:3535-3565}）。
     *
     * <p>为什么必须单测：行 14 有两个分支——{@code Alter1}（b1 d6 清零）改
     * {@code TerrainControl} 与 {@code BackgroundScenery}（d5-d4）；
     * {@code Alter2}（d6 置位）改 {@code ForegroundScenery}，且低 3 位 &gt;= 4 时
     * <b>先把前景装饰清成 0</b> 再改 {@code BackgroundColorCtrl}。
     * 实现若只按头部值整关铺装饰，3-3 的后半段会凭空长出一片城堡内墙、
     * 8-1 的墙则会一直铺到关卡末尾。
     *
     * <p>生效列同样要锁死：原版的改写发生在 {@code AreaParserCore} 末尾
     * （asm:3266 {@code jsr ProcessAreaData}），本列装饰早已铺完，所以对象只影响
     * <b>下一列起</b>——差一列的 off-by-one 肉眼几乎看不出，只能靠这类逐格断言。
     */
    private static void alteredScenery() {
        System.out.println("[AreaDecoder] 行 14 对象改写装饰（Alter1/Alter2）");

        // ---- Alter1：b1 d6 清零，改背景装饰（d5-d4） ----
        // 头 $00 $10：前景 0、背景 1（云）、地形 0（不铺地板）；
        // 页 0 第 3 列放 $3e $20 → 背景装饰改成 2（山与灌木），地形仍是 0
        byte[] bgAlter = {0x00, 0x10, 0x3e, 0x20, (byte) 0xfd};
        AreaDecoder.Result ra = AreaDecoder.decode(bgAlter, Levels.AREA_TYPE_GROUND);
        TileMap bgm = ra.tileMap;
        Asserts.eq("Alter1 前：头部背景装饰=1", ra.backgroundScenery, 1);
        Asserts.eq("Alter1 生效列数（1 页）", bgm.width(), 16);
        Asserts.eq("Alter1 前第 3 列仍是云（云左）", bgm.tileAt(3, 1), 0x80);
        Asserts.eq("Alter1 前第 3 列第二行", bgm.tileAt(3, 2), 0x83);
        Asserts.eq("Alter1 前第 3 列没有山", bgm.tileAt(3, 10), 0);
        Asserts.eq("Alter1 生效首列即山（山右中行）", bgm.tileAt(4, 10), 0x08);
        Asserts.eq("Alter1 生效后不再是云", bgm.tileAt(4, 1), 0);
        Asserts.eq("Alter1 不碰前景装饰", bgm.tileAt(4, 5), 0);

        // ---- Alter2 低 3 位 < 4：只换前景装饰，不碰背景与 ctrl ----
        // 头 $00 $20：前景 0、背景 2（山）、地形 0；页 0 第 5 列 $5e $42 → 前景=2（城堡内墙）
        byte[] fgAlter = {0x00, 0x20, 0x5e, 0x42, (byte) 0xfd};
        AreaDecoder.Result rf = AreaDecoder.decode(fgAlter, Levels.AREA_TYPE_GROUND);
        TileMap fgm = rf.tileMap;
        Asserts.eq("Alter2 低 3 位=2 不改 ctrl", rf.backgroundColorCtrl, 0);
        Asserts.eq("Alter2 低 3 位=2 不改背景装饰", fgm.tileAt(6, 1), 0);
        Asserts.eq("Alter2 改前列里没有墙", fgm.tileAt(5, 5), 0);
        Asserts.eq("Alter2 生效首列顶部墙块", fgm.tileAt(6, 5), 0x45);
        Asserts.eq("Alter2 生效首列墙身", fgm.tileAt(6, 6), 0x47);
        Asserts.eq("Alter2 生效首列最底一行墙", fgm.tileAt(6, 10), 0x47);
        Asserts.eq("前景墙自第 5 行起（第 4 行仍空）", fgm.tileAt(6, 4), 0);
        Asserts.eq("前景墙到第 10 行止（第 11 行空）", fgm.tileAt(6, 11), 0);
        Asserts.that("前景墙不挡人", fgm.collisionAt(6, 6) == TileMap.Collision.PASSABLE,
                "collision=" + fgm.collisionAt(6, 6));

        // ---- Alter2 低 3 位 >= 4：把前景装饰清成 0，同时改 ctrl ----
        // 头 $02 $20：前景 2（城堡内墙）开局就有；页 0 第 5 列 $5e $44 → ctrl=4 且前景归零
        byte[] fgKill = {0x02, 0x20, 0x5e, 0x44, (byte) 0xfd};
        AreaDecoder.Result rk = AreaDecoder.decode(fgKill, Levels.AREA_TYPE_GROUND);
        TileMap killm = rk.tileMap;
        Asserts.eq("Alter2 低 3 位=4 → ctrl=4", rk.backgroundColorCtrl, 4);
        Asserts.eq("头部字段仍记初值（前景 2）", rk.foregroundScenery, 2);
        Asserts.eq("归零前列里已有墙", killm.tileAt(5, 5), 0x45);
        Asserts.eq("归零后墙体消失", killm.tileAt(6, 5), 0);
        Asserts.eq("归零后墙身也消失", killm.tileAt(6, 6), 0);

        // ---- 前景压远景：同格两者都非零时原版是前景胜出（asm:3198 → 3207） ----
        // 云第 9 列起于第 5 行（$51），前景墙也占第 5-10 行
        byte[] noFore = {0x00, 0x10, (byte) 0xfd};
        TileMap nuri = AreaDecoder.decode(noFore, Levels.AREA_TYPE_GROUND).tileMap;
        Asserts.eq("无前景时云可见（第 5 行）", nuri.tileAt(9, 5), 0x80);
        Asserts.eq("无前景时云可见（第 6 行）", nuri.tileAt(9, 6), 0x83);
        byte[] withFore = {0x02, 0x10, (byte) 0xfd};
        TileMap uri = AreaDecoder.decode(withFore, Levels.AREA_TYPE_GROUND).tileMap;
        Asserts.eq("前景压住远景（第 5 行变墙）", uri.tileAt(9, 5), 0x45);
        Asserts.eq("前景压住远景（第 6 行变墙）", uri.tileAt(9, 6), 0x47);
        Asserts.eq("远景被压处不再露云", uri.tileAt(9, 1), 0);

        // ---- 实关卡：3-3 后半段才上城堡内墙（$42 在页 9 第 9 列） ----
        TileMap m33 = LevelLoader.load(3, 3).tileMap();
        Asserts.eq("3-3 第 153 列仍是云", m33.tileAt(153, 5), 0x80);
        Asserts.eq("3-3 第 153 列第二行是云", m33.tileAt(153, 6), 0x83);
        Asserts.eq("3-3 第 154 列被前景墙覆盖", m33.tileAt(154, 5), 0x45);
        Asserts.eq("3-3 第 154 列第二行被前景墙覆盖", m33.tileAt(154, 6), 0x47);

        // ---- 实关卡：8-1 头部前景=2（墙），页 0 第 6 列 $40 把它清成 0 ----
        TileMap m81 = LevelLoader.load(8, 1).tileMap();
        Asserts.eq("8-1 第 6 列还有墙", m81.tileAt(6, 5), 0x45);
        Asserts.eq("8-1 第 7 列起墙没了", m81.tileAt(7, 5), 0);
        Asserts.eq("8-1 第 20 列仍无墙", m81.tileAt(20, 6), 0);

        // ---- 实关卡：6-1 的 $44 既设 ctrl=4 又把前景墙清掉 ----
        TileMap m61 = LevelLoader.load(6, 1).tileMap();
        Asserts.eq("6-1 第 6 列还有墙", m61.tileAt(6, 5), 0x45);
        Asserts.eq("6-1 第 7 列起墙没了", m61.tileAt(7, 5), 0);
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

    /**
     * asm:5829 / asm:5856-5863：累计金币（{@code CoinTallyFor1Ups}）达标，才让下一世界的
     * -1 长出隐藏 1-up 块；不达标连块都不该存在（asm:4173-4177）。
     */
    private static void hiddenOneUp() {
        System.out.println("[World] 隐藏 1-up 判定");

        // 表值逐字节对 asm:5829 dc.b $15,$23,$16,$1b,$17,$18,$23,$63
        int[] expect = {0x15, 0x23, 0x16, 0x1b, 0x17, 0x18, 0x23, 0x63};
        Asserts.eq("Hidden1UpCoinAmts 项数", World.HIDDEN_1UP_COIN_AMTS.length, expect.length);
        for (int i = 0; i < expect.length; i++) {
            Asserts.eq("Hidden1UpCoinAmts[" + i + "]", World.HIDDEN_1UP_COIN_AMTS[i], expect[i]);
        }

        // 标志为 0 时整块不落：1-1 数据里有该对象，解码后不该出现 metatile $60
        Asserts.eq("标志真→1-1 落下 1 块", countHidden1UpBlocks(LevelLoader.load(1, 1, true)), 1);
        Asserts.eq("标志假→1-1 一块都不落", countHidden1UpBlocks(LevelLoader.load(1, 1, false)), 0);
        Asserts.that("标志真→关卡记录含块", LevelLoader.load(1, 1, true).hasHidden1UpBlock(), "");
        Asserts.that("标志假→关卡记录不含块", !LevelLoader.load(1, 1, false).hasHidden1UpBlock(), "");

        // 块落下即吃掉标志（asm:4176-4177）；没有块可吃就保留
        Asserts.that("块落下后标志清零",
                !new World(LevelLoader.load(1, 1, true), true).hidden1UpFlag, "");
        Asserts.that("没有块可吃时标志保留",
                new World(LevelLoader.load(1, 1, false), true).hidden1UpFlag, "");

        // 进 -4 时结算：world 3 的门槛是 $16 = 22 枚，差一枚就不给
        Asserts.that("世界 3 累计 22 枚→进 3-4 置标志", entersStage4WithFlagSet(3, 0x16), "");
        Asserts.that("世界 3 累计 21 枚→进 3-4 不置标志", !entersStage4WithFlagSet(3, 0x15), "");
        // world 8 门槛 $63 = 99 枚，是全游戏最苛刻的一项
        Asserts.that("世界 8 累计 98 枚→不置标志", !entersStage4WithFlagSet(8, 0x62), "");
        Asserts.that("世界 8 累计 99 枚→置标志", entersStage4WithFlagSet(8, 0x63), "");

        // 两笔金币账不能混：HUD 的 coins 满 100 归零，这份累计不归零（否则门槛永远过不了）
        World w = new World(LevelLoader.load(1, 2));
        w.skipEntranceFrame();
        TileMap m = w.tileMap;
        int cx = 40;
        int cy = 10;
        w.tileMap.setTile(cx, cy, Player.COIN_TILE, TileMap.Collision.PASSABLE);
        w.coins = 99;
        w.coinTallyFor1Ups = 99;
        w.player.x = (cx * 16 - 2) * Fixed.PIXEL;
        w.player.y = (cy * 16 + 8) * Fixed.PIXEL;
        w.player.coinTx = -1;
        w.player.coinTy = -1;
        w.step(Input.NONE);
        Asserts.eq("HUD 金币满 100 归零", w.coins, 0);
        Asserts.eq("隐藏 1-up 累计不归零", w.coinTallyFor1Ups, 100);
    }

    /** 数关卡瓦片图里 metatile $60（Palette1 第 32 项 "hidden block (1-up)"）的格数。 */
    private static int countHidden1UpBlocks(Level level) {
        TileMap m = level.tileMap();
        int n = 0;
        for (int ty = 0; ty < m.height(); ty++) {
            for (int tx = 0; tx < m.width(); tx++) {
                if (m.tileAt(tx, ty) == 0x60) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 摆到某世界 -3，累计金币设成 {@code tally}，推到切关，返回「是否因此置起了隐藏 1-up 标志」。 */
    private static boolean entersStage4WithFlagSet(int world, int tally) {
        World w = new World(LevelLoader.load(world, 3));
        w.hidden1UpFlag = false;
        w.coinTallyFor1Ups = tally;
        w.exitPhase = World.ExitPhase.DONE;
        w.flagTask = World.FlagTask.NEXT_AREA;
        int guard = 0;
        while (!w.areaComplete && guard++ < 100) {
            w.flagTaskTick();
        }
        Asserts.eq("world " + world + " 的 -3 之后进 -4", w.nextStage, 4);
        return w.hidden1UpFlag;
    }

    /** asm:1193-1197：CurrentPlayer 非 0 时打 $0d，Renderer.java:119 已有该文案。 */
    private static void victoryLuigiMessage() {
        System.out.println("[World] 通关文案 Luigi 分支");
        Asserts.eq("Mario 打 $0c", firstMsgNo(triggerAxe(1, 4)), 0x0c);
        World lg = triggerAxe(1, 4);
        lg.currentPlayer = 1;
        Asserts.eq("Luigi 打 $0d", firstMsgNo(lg), 0x0d);
    }

    private static int firstMsgNo(World w) {
        int g = 0;
        while (g++ < 60000) {
            for (World.Event e : w.events) {
                if (e.type == World.Event.Type.HUD
                        && e.detail.startsWith("victoryMessage=")) {
                    return Integer.parseInt(e.detail.substring(15));
                }
            }
            if (w.victoryTask == World.VictoryTask.END_WORLD) break;
            w.step(Input.NONE);
        }
        return -1;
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
        normal.skipEntranceFrame();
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
        while (w.frame() % 2 != 1) {          // 对齐到「解算碰撞」的偶数帧
            w.step(Input.NONE);
        }
        w.player.y = Fixed.of(Fixed.px(w.player.y) - 40, 0);
        w.player.vy = 2;
        w.player.vyFraction = 0;
        w.enemies.clear();
        // 盒几何先钉死：原版 ctrl 9 行 UL(3,14) LR(13,20) 是相对 Enemy_Y_Position 的，
        // 而本作 Enemy.y 记的是精灵顶（比原版 $cf 低 8px），所以 y 方向要减 8。
        // 依据 tools/oracle_bbox.py --input stomp 实测：原版 Goomba $cf=184、盒 [198,204]；
        // 本作同一世界的同一只 y=192，故盒 = [y+6, y+12]。
        Goomba bbox = new Goomba(100 * Fixed.PIXEL, 192);
        Asserts.eq("Goomba 盒左 = x+3（asm:12777 ctrl 9 UL.x）", bbox.hitboxLeft(), 103);
        Asserts.eq("Goomba 盒右 = x+13（LR.x）", bbox.hitboxRight(), 113);
        Asserts.eq("Goomba 盒顶 = y+6（UL.y=14 减本作 y 与原版 $cf 的 8px 差）",
                bbox.hitboxTop(), 198);
        Asserts.eq("Goomba 盒底 = y+12（LR.y=20 减 8）", bbox.hitboxBottom(), 204);

        // 把 Goomba 摆到「整个盒都落在玩家盒内」：踩踏判定不看像素容差，
        // 只要两盒相交就算（玩家盒高 12、敌人盒高 6）。
        int goombaY = w.player.boxBottom() - Goomba.BOX_H;
        Goomba g = new Goomba(w.player.x, goombaY);
        w.enemies.add(g);
        int overlap = Math.min(w.player.boxBottom(), g.hitboxBottom())
                - Math.max(w.player.boxTop(), g.hitboxTop());
        Asserts.eq("前置：敌人盒整个落在玩家盒内", overlap, g.hitboxBottom() - g.hitboxTop());
        w.step(Input.NONE);
        Asserts.that("下落中深度重叠判踩踏", g.flattened(), "Goomba 未被踩扁");
        Asserts.eq("踩踏后玩家未受伤", w.player.life.name(), Player.Life.ALIVE.name());
        Asserts.eq("踩踏反弹速度 -4（asm:11512 SBnce，非 11478 的 -3）",
                w.player.vy, World.STOMP_BOUNCE_SPEED);
        Asserts.eq("STOMP_BOUNCE_SPEED 就是 -4", World.STOMP_BOUNCE_SPEED, -4);

        // 踩扁中的 Goomba 碰到玩家一律忽略（asm:11353-11356：state&7 >= 2 且 ID == Goomba → ExPEC）。
        // 缺这条时玩家从扁片上弹起会被反复判侧撞受伤——改用「玩家移动前的盒」判碰撞时
        // 正是这么暴露出来的（World.stepEnemyCollision）。
        while (w.frame() % 2 != 1) {
            w.step(Input.NONE);
        }
        w.player.y = Fixed.of(g.hitboxTop() - 18, 0);
        w.player.vy = -2;
        w.player.vyFraction = 0;
        Asserts.that("前置：玩家盒与扁片盒重叠",
                w.player.boxBottom() > g.hitboxTop() && w.player.boxTop() < g.hitboxBottom(),
                "pT=" + w.player.boxTop() + " pB=" + w.player.boxBottom()
                        + " gT=" + g.hitboxTop() + " gB=" + g.hitboxBottom());
        int flatBefore = g.timer();
        w.step(Input.NONE);
        Asserts.eq("扁片再碰玩家不受伤", w.player.life.name(), Player.Life.ALIVE.name());
        Asserts.that("扁片没有触发踩踏反弹（vy 不该被改写成 STOMP_BOUNCE_SPEED）",
                w.player.vy != World.STOMP_BOUNCE_SPEED, "vy=" + w.player.vy);
        Asserts.eq("扁片计时器只递减、没有被重复踩（stomp 会重置成满帧）",
                g.timer(), flatBefore - 1);

        // 反向：上升中同样重叠 → 受伤（asm:11379 bmi 分支）
        World w2 = new World(w11);
        for (int i = 0; i < 60; i++) {
            w2.step(Input.NONE);
        }
        while (w2.frame() % 2 != 1) {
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
        // frame 在 step 内先 +1（asm:806 inc FrameCounter），故预判 w.frame()+1
        while (!World.enemyCollisionOnFrame(w.frame() + 1)) {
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

        // 再碰一次：这次是踢壳，且玩家垂直速度为 0（不下落）也照样踢。
        // 玩家盒是 [y+20, y+32]，壳盒是 [y, y+16]（走 Player.boxTop 反解）：
        // 直接把玩家 y 设为 k.y() 会让玩家盒整体落在壳盒下方，两盒不相交，踢不到。
        // 隔帧门（asm:11295-11297）让碰撞解算只在偶数帧跑（见 World.stepEnemyCollision），
        // 故先对齐相位、再摆几何——对齐这一步本身会 step，会改玩家位置。
        while (!World.enemyCollisionOnFrame(w.frame() + 1)) {
            w.step(Input.NONE);
        }
        w.player.y = Fixed.of(Fixed.px(k.y()) - (w.player.boxTop() - Fixed.px(w.player.y)), 0);
        w.player.vy = 0;
        w.player.vyFraction = 0;
        int chainBefore = w.stompChainCounter;
        int floateyBefore = w.floateyNums.size();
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
        // frame 在 step 内先 +1（asm:806 inc FrameCounter），故预判 w.frame()+1
        while (!World.enemyCollisionOnFrame(w.frame() + 1)) {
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
     * 壳的复活计时器，即原版 {@code EnemyIntervalTimer}（{@code $0796}）。
     *
     * <p>三处证据各管一段，缺一条就会「缩壳后永远不醒」或「醒来太快」：
     * <ul>
     *   <li>asm:11497/11509-11511 {@code RevivalRateData: dc.b $10, $0b} 写入倒计时；</li>
     *   <li>asm:790-800 告诉它属于<b>区间计时器</b>段（{@code $0796 ≥ $0780+$15}），
     *       每 {@code $14 + 1 = 21} 帧才减 1，不能按帧减；</li>
     *   <li>asm:9339-9353 {@code ReviveStunned} 归零后状态清零、方向与速度取
     *       {@code FrameCounter} 的 d0（{@code RevivedXSpeed: $08/$f8}）。</li>
     * </ul>
     *
     * <p>顺带锁死 {@code KickedShellPtsData}：计时器减到 3 以下再踢，给分改按表
     * {@code $0a/$06/$04} 而不是 {@code StompChainCounter + 3}（asm:11370-11373）。
     */
    private static void shellReviveTimer() {
        System.out.println("[Enemy] 壳复活计时器（EnemyIntervalTimer）");

        // ---- ① 缩壳写入 $10，单位是区间计时器次 ----
        World w = podobooWorld();
        Koopa k = new Koopa(Fixed.of(160, 0), 100);
        w.enemies.add(k);
        k.stomp(w);
        Asserts.eq("缩壳写入复活倒计时（asm:11497 RevivalRateData[0]）",
                k.timer(), 0x10);
        Asserts.eq("常量 0x10 = 16 个区间次", Koopa.REVIVE_INTERVAL_TICKS, 0x10);
        Asserts.that("行走态没有复活计时器", new Koopa(Fixed.of(160, 0), 100).timer() == 0, "");

        // ---- ② 每 21 帧才减 1：20 帧内不动，第 21 帧减 1 ----
        int before = k.timer();
        for (int i = 0; i < 20; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("不足一个区间次（20 帧）时计时器不动", k.timer(), before);
        w.step(Input.NONE);
        Asserts.eq("第 21 帧减 1（区间计时器节奏）", k.timer(), before - 1);

        // ---- ③ 归零那一帧复活：状态回行走、速度查 RevivedXSpeed、盒高回 24 ----
        int yBeforeRevive = Fixed.px(k.y());
        int frames = 0;
        int reviveFrame = -1;
        while (k.state() == Koopa.State.SHELL && frames < 2000) {
            yBeforeRevive = Fixed.px(k.y());
            int tBefore = k.timer();
            w.step(Input.NONE);
            frames++;
            if (k.timer() == 0 && tBefore == 1) {
                reviveFrame = w.frame();
            }
        }
        Asserts.eq("壳在计时器归零时复活（状态回行走）", k.state().name(),
                Koopa.State.WALKING.name());
        Asserts.that("从第 21 帧起正好再数 15 次 = 第 336 帧复活（15×21+21）",
                frames == 15 * 21, "frames=" + frames);
        Asserts.that("复活发生在计时器 1→0 的那一帧", reviveFrame >= 0,
                "reviveFrame=" + reviveFrame);
        Asserts.eq("复活后速度 = RevivedXSpeed[FrameCounter&1]",
                k.vx(), (w.frame() & 1) == 0 ? 0x08 : -0x08);
        Asserts.eq("复活后盒高回站姿 24", k.boxHeight(), Koopa.BOX_H);
        Asserts.eq("复活时盒顶抬 8px（脚不动）", Fixed.px(k.y()), yBeforeRevive - 8);

        // ---- ④ 快复活（计时器 < 3）时踢壳按 KickedShellPtsData 查表给分 ----
        World w2 = podobooWorld();
        Koopa near = new Koopa(Fixed.of(160, 0), 100);
        w2.enemies.add(near);
        near.stomp(w2);
        // 数到剩余 1 个区间次（再过一个区间次它就自己醒了）
        int guard = 0;
        while (near.timer() > 1 && guard++ < 2000) {
            w2.step(Input.NONE);
        }
        Asserts.eq("前置：壳只剩 1 个区间次", near.timer(), 1);
        Asserts.eq("前置：此刻仍是静止的壳", near.state().name(), Koopa.State.SHELL.name());
        // 把玩家摆到壳上（水平对齐、盒底贴壳盒顶），垂直速度为 0 → 只会触发踢壳
        w2.player.x = near.x();
        w2.player.y = Fixed.of(Fixed.px(near.y()) - (w2.player.boxTop() - Fixed.px(w2.player.y)), 0);
        w2.player.vy = 0;
        w2.player.vyFraction = 0;
        int floateyBefore = w2.floateyNums.size();
        int chain = w2.stompChainCounter;
        w2.step(Input.NONE);
        Asserts.eq("踢出去变成滑行壳", near.state().name(), Koopa.State.SLIDING.name());
        Asserts.eq("计时器 < 3 → 用 KickedShellPtsData[1] = $06（2000 分）",
                w2.floateyNums.get(floateyBefore).control, 0x06);
        Asserts.that("…且不再走「连踩计数 + 3」",
                w2.floateyNums.get(floateyBefore).control != World.KICKED_SHELL_CTRL_BASE + chain,
                "control=" + w2.floateyNums.get(floateyBefore).control);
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
            // 隔帧解算：等到「本帧会判敌人碰撞」。注意 frame 在 step 内先 +1
            // （照 asm:806 inc FrameCounter），所以这里要预判 w.frame()+1。
            while (!World.enemyCollisionOnFrame(w.frame() + 1)) {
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

        // 2.5) 死亡弹起的重力恒为 $28，不随形态/跑动档走（asm:5948-5953）。
        //     变异注入：写回 verticalForce = verticalForceDown 时，这条会红。
        World wd = new World(LevelLoader.load(1, 1));
        Player pd = wd.player;
        pd.verticalForceDown = Tuning.FALL_M_FORCE[3];   // 0x90：跑动/大马里奥档
        wd.killPlayer();
        pd.stepDeathPhysics();
        Asserts.eq("DEATH_VERTICAL_FORCE 就是 asm 的 $28", Tuning.DEATH_VERTICAL_FORCE, 0x28);
        Asserts.eq("死亡重力恒为 $28，不取 FallMForceData 档",
                pd.verticalForce, Tuning.DEATH_VERTICAL_FORCE);

        // 2.6) 弹起顶点：从地面 y=$b0、vy=-4 起，最高点比起点高 53px。
        //     对照值来自 tools/oracle_frames.py 真跑 ROM 的逐帧导出：176 → 123。
        World wp = new World(LevelLoader.load(1, 1));
        Player pp = wp.player;
        pp.y = Fixed.of(0xb0, 0);
        pp.vy = 0;
        pp.vyFraction = 0;
        pp.yDummy = 0;
        wp.killPlayer();
        int peak = Fixed.px(pp.y);
        for (int i = 0; i < 80; i++) {
            wp.step(Input.NONE);
            if (pp.life != Player.Life.DYING) {
                break;
            }
            peak = Math.min(peak, Fixed.px(pp.y));
        }
        // 原版 ROM 逐帧实测（jumpright 段：y 176,172,169,165,161,158,155,152,149,146,
        // 143,141,139,137,135,133,131,130,128,127,126,125,124,124,124,123…）顶点 y=123，
        // 即弹起 53px。这里给了 ±1px 的容差：真实对局进场时 vy 小数余量（Player_YMF_Dummy）
        // 不是 0，合成用例从 0 起步会比原版多升 1px（122）。要卡死逐帧数值请用 --oracle，
        // 单测只保证「弹起是 53px 量级」而不是早先的 20px（力用到 $70/$90 时）。
        Asserts.that("死亡弹起顶点 ≈ 起点上方 53px（原版 176→123）",
                peak >= 122 && peak <= 124, "peak=" + peak);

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
        //
        // 判据不能用 collisionBits：那几位是「1 = 该方向畅通」，开局全 $ff，
        // (bits & 3) != 0 恒真 → 曾把「碰撞」判在第 0 帧、boundAtCollide 恒 0，
        // 于是断言退化成「900 帧后 bound > 32」，玩家被水管挡死后就会误报。
        // 真正的撞墙信号只有 ImpedePlayerMove 把 SideCollisionTimer 置 $10 的那个跳变。
        World run = new World(LevelLoader.load(1, 1));
        int collisions = 0;
        int bestAdvance = 0;
        int boundAtLastCollide = -1;
        int forceAfterHit = -1;
        for (int f = 0; f < 900; f++) {
            boolean jump = (f % 40) < 16;
            int timerBefore = run.player.sideCollisionTimer;
            run.step(new Input(false, true, false, false, true, jump));
            if (timerBefore == 0 && run.player.sideCollisionTimer != 0) {
                collisions++;
                boundAtLastCollide = run.camera.leftBound();
                if (forceAfterHit < 0) {
                    forceAfterHit = run.player.xMoveForce;
                }
            }
            if (boundAtLastCollide >= 0) {
                bestAdvance = Math.max(bestAdvance, run.camera.leftBound() - boundAtLastCollide);
            }
        }
        Asserts.that("过程中确实发生过侧面碰撞", collisions > 0, "collisions=" + collisions);
        Asserts.that("撞墙后摄像机继续滚动", bestAdvance > 32, "bestAdvance=" + bestAdvance);
        // asm:12337 `sty Player_X_Speed` 只清高字节；MoveForce（亚分数余量）原版留在原地。
        // 撞墙帧把它清 0 会让计时器走完后的第一帧晚 1px 出发（逐帧对照的帧 213 分叉）。
        // 不能拿「帧初 vs 帧末」比——中间隔着整个水平段（addFriction 会改写它）。
        // impedePlayerMove 是该帧最后一个写 xMoveForce 的地方，所以「帧末为 0」就等于被它清了。
        Asserts.that("撞墙不清 Player_X_MoveForce（asm:12337 只清 X_Speed）",
                forceAfterHit != 0, "forceAfterHit=" + forceAfterHit);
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

        // 走真实掉坑判死路径：先等扣命，再把死亡演出/重进流水线跑完。
        // 两个循环必须分开——respawn 事件在扣命之后 164 帧的摆位帧才发，
        // 只等扣命会把窗口卡在「还没复活」的那一帧上。
        w.player.y = Fixed.of(600, 0);
        w.player.life = Player.Life.ALIVE;
        int lives0 = w.lives;
        for (int i = 0; i < 900 && w.lives == lives0; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("已扣一命", w.lives, lives0 - 1);
        for (int i = 0; i < 400 && w.reloadPhase() != World.ReloadPhase.NONE; i++) {
            w.step(Input.NONE);
        }
        Asserts.eq("重进流水线已走完", w.reloadPhase().name(), World.ReloadPhase.NONE.name());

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
     * 让玩家摔死，并等到重生真的执行完（生命值先扣、再跑完死亡演出）。
     *
     * <p>两个循环必须分开：扣命与重生之间隔着整段死亡动画，只等扣命会读到
     * 还没重载的旧状态，测出来的是死亡瞬间的坐标而不是重生后的坐标。
     */
    private static void killAndWaitRespawn(World w) {
        w.player.y = Fixed.of(600, 0);
        w.player.life = Player.Life.ALIVE;
        int lives0 = w.lives;
        for (int i = 0; i < 900 && w.lives == lives0; i++) {
            w.step(Input.NONE);
        }
        for (int i = 0; i < 900 && w.player.life != Player.Life.ALIVE; i++) {
            w.step(Input.NONE);
        }
    }

    /**
     * 半程点：死亡后从本关半程页重来，照 asm:2897-2905 {@code HalfwayPageNybbles}
     * + asm:2920-2941 {@code PlayerLoseLife} + asm:2669-2675 {@code InitializeArea}
     * + asm:2705-2708 {@code CheckHalfway}。
     *
     * <p><b>回归的是「死一次就回关卡开头」</b>：修复前 {@code respawn()} 无条件调
     * {@code placePlayerAtStart}，8-1 这种长关死一次前半段全部作废。这不只是手感问题——
     * 实测 32 关探针因此只能走到每关宽度的 3%~26%，关卡后半段从未被执行过。
     *
     * <p>第二条断言（未到半程点仍从头开始）同样要害：少了它，玩家自杀一次就能跳过前半关。
     */
    private static void halfwayRespawn() {
        System.out.println("[World] 半程点重生");

        // ---- 查表值逐关核对（全部来自 asm:2897-2905 的 16 字节表） ----
        int[][] expect = {
            {1, 1, 5}, {1, 2, 6}, {1, 3, 4}, {1, 4, 0},
            {2, 1, 6}, {2, 2, 5}, {2, 3, 7}, {2, 4, 0},
            {3, 1, 6}, {3, 2, 6}, {3, 3, 4}, {3, 4, 0},
            {4, 1, 6}, {4, 2, 6}, {4, 3, 4}, {4, 4, 0},
            {5, 1, 6}, {5, 2, 6}, {5, 3, 4}, {5, 4, 0},
            {6, 1, 6}, {6, 2, 6}, {6, 3, 6}, {6, 4, 0},
            {7, 1, 6}, {7, 2, 5}, {7, 3, 7}, {7, 4, 0},
            {8, 1, 0}, {8, 2, 0}, {8, 3, 0}, {8, 4, 0},
        };
        for (int[] e : expect) {
            Asserts.eq(e[0] + "-" + e[1] + " 半程页", LevelLoader.halfwayPage(e[0], e[1]), e[2]);
        }

        // ---- 已越过半程点：从半程页重生 ----
        World w = new World(LevelLoader.load(1, 1));
        w.camera.setLeftBound(5 << 8);                 // 1-1 半程页 = 5，相机已在第 5 页
        killAndWaitRespawn(w);
        Asserts.eq("越过半程点：相机回到第 5 页", w.camera.leftBound(), 5 << 8);
        Asserts.eq("越过半程点：玩家 X = 页首 + $28", Fixed.px(w.player.x), (5 << 8) + 0x28);
        Asserts.eq("越过半程点：玩家 Y = $b0", Fixed.px(w.player.y), 0xb0);

        // ---- 未到半程点：仍从头开始 ----
        World w2 = new World(LevelLoader.load(1, 1));
        w2.camera.setLeftBound(2 << 8);                // 第 2 页 < 半程页 5
        killAndWaitRespawn(w2);
        Asserts.eq("未到半程点：相机回 0", w2.camera.leftBound(), 0);
        Asserts.eq("未到半程点：玩家回起点 X", Fixed.px(w2.player.x), 0x28);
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
        w.skipEntranceFrame();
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
        w2.skipEntranceFrame();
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
            world.skipEntranceFrame();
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

        // 5. 撞墙探点用「本帧移动前」的 X
        //    asm:9072-9080 RunNormalEnemies 里 EnemyToBGCollisionDet（内含 DoEnemySideCheck）
        //    排在 EnemyMovementSubs 之前，所以侧向探点看到的还是上一帧走完的位置；
        //    BlockBuffer_X_Adder 左探 +$00、右探 +$10（盒宽），撞墙后 EnemyTurnAround
        //    （asm:11683 → RXSpd）只把 X_Speed 取反，同一帧的 EnemyMovementSubs 立刻
        //    按新速度走完一步。ROM 实测 1-1 撞管那只 Goomba 像素 x 719→720→719：它进到
        //    720 那一帧才转身。若拿移动后的 X 去探，会在 719 就提前转身、永远走不出 720。
        {
            TileMap map = new TileMap(20, 16);
            for (int tx = 0; tx < 20; tx++) {
                map.setTile(tx, 12, 1, TileMap.Collision.SOLID);          // 地面行 12
            }
            for (int ty = 9; ty <= 11; ty++) {
                map.setTile(5, ty, 1, TileMap.Collision.SOLID);            // col 5 墙：x 80..95
            }
            World gw = new World(new Level(1, 1, Level.Background.OVERWORLD,
                    Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                    0, java.util.List.<byte[]>of(), map));
            int groundPy = Tuning.STATUS_BAR_HEIGHT + 12 * 16;
            Goomba wall = new Goomba(100 * Fixed.PIXEL, groundPy - Goomba.BOX_H);
            java.util.List<Integer> pxs = new java.util.ArrayList<>();
            int turnDx = 0;
            boolean turned = false;
            for (int f = 1; f <= 40 && !turned; f++) {
                int beforeX = wall.x();
                int beforeVx = wall.vx();
                pxs.add(Fixed.px(beforeX));
                wall.step(gw);
                if (wall.vx() != beforeVx) {
                    turned = true;
                    turnDx = wall.x() - beforeX;
                }
            }
            Asserts.that("撞墙前像素 x 已进到墙格 95（探点用移动前 X，不是移动后）",
                    pxs.contains(95), "pxs=" + pxs);
            Asserts.that("40 帧内撞墙转身", turned, "pxs=" + pxs);
            Asserts.eq("撞墙那一帧照新速度走满半步", turnDx, 8);
            Asserts.that("转身后改朝右", wall.vx() > 0, "vx=" + wall.vx());
        }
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
     * asm:597-622 的 {@code Enemy_ID} 全表 + 只以裸值出现在关卡数据里的号。
     *
     * <p>第二字节低 6 位落在 {@code $2e-$36} 是特殊对象（道具、旗、炮台…），不算敌人；
     * {@code $20-$2c} 大多是平台/升降台，也不算敌人（清单见 {@link #NON_ENEMY_OBJECT_IDS}），
     * 但其中的 {@code $26}/{@code $27} 大升降台已在原版本就走敌人槽位、本作亦已实现，故算敌人；
     * {@code $25}/{@code $28} 往复平台同理（asm:9158/9169 在同一跳表里，本作已实现）。
     *
     * <p><b>{@code $1b-$1f} 是敌人</b>：原版常量表里没有它们（数据流直接写裸值），
     * 但 asm:8101-8105 的初始化跳转表把它们指向 {@code InitShortFirebar}/{@code InitLongFirebar}。
     * 早年这份表漏了它们，加上 {@link #censusEnemyIds} 只统计「本表已知的号」，
     * 于是 $1b/$1d（合计 55 处，全在城堡关）被静默漏掉——见 {@link Firebar}。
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
        ENEMY_ID_NAMES.put(0x1b, "ShortFirebar1");
        ENEMY_ID_NAMES.put(0x1c, "ShortFirebar2");
        ENEMY_ID_NAMES.put(0x1d, "ShortFirebar3");
        ENEMY_ID_NAMES.put(0x1e, "ShortFirebar4");
        ENEMY_ID_NAMES.put(0x1f, "LongFirebar");
        ENEMY_ID_NAMES.put(0x26, "LargeLiftUp");
        ENEMY_ID_NAMES.put(0x27, "LargeLiftDown");
        ENEMY_ID_NAMES.put(0x2d, "Bowser");
    }

    /**
     * 敌人流里出现、但<b>不是敌人</b>的对象号：{@code $20-$2c} 是平衡台/升降台/移动台，
     * {@code $2e-$36} 是道具、藤、旗、弹簧、子弹炮、残兵。
     *
     * <p>依据 asm:8106-8123 的 {@code InitEnemyRoutines} 第三、四段跳转表
     * （{@code InitBalPlatform}/{@code InitVertPlatform}/{@code LargeLiftUp}… /
     * {@code PwrUpJmp}/{@code Setup_Vine}/{@code InitRetainerObj}）。
     * 例外是 {@code $2d}（库巴）、{@code $26}/{@code $27}（大升降台）、
     * {@code $25}（上下往复平台）与 {@code $28}（左右往复平台）：它们虽排在特殊对象区间里，
     * 但本作已实现为敌人对象，故<b>不</b>算「非敌人」。
     */
    private static final java.util.Set<Integer> NON_ENEMY_OBJECT_IDS = new java.util.TreeSet<>();

    static {
        for (int id = 0x20; id <= 0x36; id++) {
            // 库巴 $2d 夹在「特殊对象」区间里，但它是敌人；
            // $25/$26/$27/$28 平台同样在原版走敌人槽位（asm:9166-9169 指向
            // MoveLargeLiftPlat / XMovingPlatform），本作也已实现为 {@link Platform}，
            // 故不再算「非敌人」。
            if (id != 0x2d && id != 0x26 && id != 0x27 && id != 0x25 && id != 0x28) {
                NON_ENEMY_OBJECT_IDS.add(id);
            }
        }
    }

    /**
     * 纯词法遍历一条敌人对象流，统计「每个对象号出现几次」。
     *
     * <p><b>不做「已知号」过滤</b>：早先这里写的是
     * {@code else if (ENEMY_ID_NAMES.containsKey(id))}，于是任何没登记进名称表的号
     * （城堡关的 {@code $1b}/{@code $1d} 火焰棒）既不计数、也不进缺口清单，
     * 「32 关只缺 {@code $17}」这个结论就成了自证循环。<b>未知号一律计入</b>，
     * 让下游的 {@code missing} 差额把它们暴露出来。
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
            } else {
                out.merge(id, 1, Integer::sum);   // 未知号也计入，见方法注释
            }
            i += 2;
        }
        return out;
    }

    /**
     * 敌人对象号（asm:596-625）与侧向撞击（asm:11377-11522）。
     *
     * <p>此前 {@link Enemy} 接口没有 ID，{@code World.isStomp()} 只能写「当前敌人 ID 都小于
     * {@code $07}，第二条分支走不到」；而 Blooper({@code $07})、Lakitu({@code $11})、
     * Bowser({@code $2d}) 等补上之后，那些分支其实早已真实可达，只是判不出来。这里锁三件事：
     * <ol>
     *   <li>每个实现回报的对象号与 asm 表逐项一致；</li>
     *   <li>{@code EnemyTurnAround} 的例外表<b>顺序</b>：Spiny({@code $12}) 与绿跳龟
     *       ({@code $0e}) 虽然 {@code >= $07}，仍必须排在 {@code >= $07} 之前判定，
     *       否则会被错当成「大敌人」而不转身；</li>
     *   <li>「大敌人」宽容判定：玩家站着（{@code vy == 0}）时，只要
     *       {@code Player_Y + 12 < Enemy_Y} 就算踩——Goomba 在同样位置则仍是受伤。</li>
     * </ol>
     */
    private static void enemyIdsAndSideCollision() {
        System.out.println("[Enemy] 对象号与侧向撞击（asm:596-625、11377-11522）");

        // ---- ① 对象号逐项对表（asm:596-625） ----
        Asserts.eq("绿龟=$00", new Koopa(0, 100, Koopa.Kind.GREEN).id(), 0x00);
        Asserts.eq("铁头=$02", new Koopa(0, 100, Koopa.Kind.BUZZY).id(), 0x02);
        Asserts.eq("红龟=$03", new Koopa(0, 100, Koopa.Kind.RED).id(), 0x03);
        Asserts.eq("锤子兄弟=$05", new HammerBro(0, 100).id(), 0x05);
        Asserts.eq("Goomba=$06", new Goomba(0, 100).id(), 0x06);
        Asserts.eq("Blooper=$07", new Blooper(0, 100).id(), 0x07);
        Asserts.eq("Podoboo=$0c", new Podoboo(0, 100).id(), 0x0c);
        Asserts.eq("食人花=$0d", new PiranhaPlant(0, 100).id(), 0x0d);
        Asserts.eq("绿跳龟=$0e",
                new Paratroopa(0, 100, Paratroopa.Kind.GREEN_JUMP).id(), 0x0e);
        Asserts.eq("红飞龟=$0f",
                new Paratroopa(0, 100, Paratroopa.Kind.RED_FLY).id(), 0x0f);
        Asserts.eq("飞绿龟=$10",
                new Paratroopa(0, 100, Paratroopa.Kind.GREEN_FLY).id(), 0x10);
        Asserts.eq("Lakitu=$11", new Lakitu(0, 100).id(), 0x11);
        Asserts.eq("Spiny=$12", new Spiny(0, 100).id(), 0x12);
        Asserts.eq("短火棒=$1b", new Firebar(0, 100, 0x1b).id(), 0x1b);
        Asserts.eq("长火棒=$1f", new Firebar(0, 100, 0x1f).id(), 0x1f);
        Asserts.eq("Bowser=$2d", new Bowser(0, 100).id(), 0x2d);

        // ---- ② EnemyTurnAround 例外表（asm:11684-11708，顺序有意义） ----
        Asserts.that("食人花不转身", !new PiranhaPlant(0, 100).turnsAroundOnSideHit(), "");
        Asserts.that("Lakitu 不转身", !new Lakitu(0, 100).turnsAroundOnSideHit(), "");
        Asserts.that("锤子兄弟不转身", !new HammerBro(0, 100).turnsAroundOnSideHit(), "");
        Asserts.that("Spiny($12) 虽 >= $07 仍转身",
                new Spiny(0, 100).turnsAroundOnSideHit(), "");
        Asserts.that("绿跳龟($0e) 虽 >= $07 仍转身",
                new Paratroopa(0, 100, Paratroopa.Kind.GREEN_JUMP).turnsAroundOnSideHit(), "");
        Asserts.that("Blooper($07) 不转身", !new Blooper(0, 100).turnsAroundOnSideHit(), "");
        Asserts.that("Goomba($06) 转身", new Goomba(0, 100).turnsAroundOnSideHit(), "");

        // ---- ③ movingDir 由 vx 推导（正=右=$01、负=左=$02、零=无方向） ----
        // 注意 ENEMY_WALK_SPEED = -8（asm:8164 NormalXSpdData 的 $f8），敌人出生即朝左。
        Goomba dirProbe = new Goomba(0, 100);
        Asserts.eq("出生 vx=-8 → 朝左($02)", dirProbe.movingDir(), Enemy.MOVING_LEFT);
        dirProbe.turnAround();
        Asserts.eq("掉头后 vx>0 → 朝右($01)", dirProbe.movingDir(), Enemy.MOVING_RIGHT);
        Asserts.eq("原地不动的火棒无方向", new Firebar(0, 100, 0x1b).movingDir(), 0);

        // ---- ④ 大敌人宽容判定：站着（vy==0）也能踩 $07+ ----
        // 敌人放 +20（> 玩家 y+12）→ 算踩；Goomba 同样位置仍受伤。
        World wA = podobooWorld();
        int pyA = placeStandingPlayer(wA);
        Blooper stomped = new Blooper(Fixed.of(56, 0), pyA + 20);
        wA.enemies.add(stomped);
        wA.stepEnemyCollision();
        Asserts.that("玩家偏上 12px 内可踩 $07+", stomped.defeated(),
                "defeated=" + stomped.defeated() + " py=" + pyA + " ey=" + Fixed.px(stomped.y()));

        World wB = podobooWorld();
        int pyB = placeStandingPlayer(wB);
        Blooper notStomped = new Blooper(Fixed.of(56, 0), pyB + 10);
        wB.enemies.add(notStomped);
        wB.stepEnemyCollision();
        Asserts.that("玩家不在上方 12px 内则踩不到", !notStomped.defeated(),
                "defeated=" + notStomped.defeated());
        Asserts.that("踩不到就要受伤", wB.player.life != Player.Life.ALIVE,
                "life=" + wB.player.life);

        World wC = podobooWorld();
        int pyC = placeStandingPlayer(wC);
        Goomba goombaHigh = new Goomba(Fixed.of(56, 0), pyC + 20);
        wC.enemies.add(goombaHigh);
        wC.stepEnemyCollision();
        Asserts.that("Goomba($06) 落在同一位置仍不算踩", !goombaHigh.defeated(),
                "defeated=" + goombaHigh.defeated());
        Asserts.that("Goomba 侧撞让玩家受伤", wC.player.life != Player.Life.ALIVE,
                "life=" + wC.player.life);

        // ---- ⑤ 侧向撞击的转身判定（asm:11393-11400） ----
        // 敌人在玩家左侧、正朝左走（背对玩家）→ 掉头。
        World wD = podobooWorld();
        int pyD = placeStandingPlayer(wD);
        Goomba backToPlayer = new Goomba(Fixed.of(40, 0), pyD + 10);
        // 出生即朝左（vx=-8），玩家在右边 → 背离，无需再掉头
        wD.player.x = Fixed.of(48, 0);                   // 玩家在敌人右侧（盒子须重叠：51..63 vs 40..56）
        wD.enemies.add(backToPlayer);
        wD.stepEnemyCollision();
        Asserts.that("背对玩家的敌人会掉头", backToPlayer.vx() > 0,
                "vx=" + backToPlayer.vx());

        // 敌人在玩家右侧、正朝右走（仍然背对玩家）→ 也掉头。
        World wE = podobooWorld();
        int pyE = placeStandingPlayer(wE);
        Goomba backToPlayer2 = new Goomba(Fixed.of(56, 0), pyE + 10);
        backToPlayer2.turnAround();                      // 出生朝左=朝向玩家，先掉头成朝右（背离）
        wE.player.x = Fixed.of(48, 0);                   // 玩家在敌人左侧（盒子须重叠：51..61 vs 59..69）
        wE.enemies.add(backToPlayer2);
        wE.stepEnemyCollision();
        Asserts.that("朝远侧走的敌人会掉头", backToPlayer2.vx() < 0,
                "vx=" + backToPlayer2.vx());
    }

    /**
     * A5：踩踏音效 + 飞龟降级（asm:11440-11500）。
     *
     * <p>回答台账里挂着的两个疑问：
     * <ol>
     *   <li><b>飞龟落地会不会重长翅膀</b>——<b>不会</b>。原版只有 {@code ChkForDemoteKoopa}
     *       (asm:11482-11486) 这一条<b>单向</b>降级：{@code and #%00000001} 把 $0e/$0f/$10
     *       变成 $00/$01，之后没有任何代码路径把它改回去。</li>
     *   <li><b>踩踏音效</b>——asm:11444 {@code Sfx_EnemyStomp} 对<b>所有</b>可踩敌人都发。
     *       飞龟此前完全不发声，乌贼踩上去发的是火球的 {@code kick}，两者都错。</li>
     * </ol>
     */
    private static void stompSoundsAndParatroopaDemote() {
        System.out.println("[Enemy] 踩踏音效与飞龟降级（asm:11440-11500）");

        // ---- ① 踩飞龟：发踩踏音、就地降级成同色行走龟、400 分、朝玩家 ----
        World w1 = podobooWorld();
        Paratroopa fly = new Paratroopa(Fixed.of(80, 0), 100, Paratroopa.Kind.GREEN_FLY);
        w1.player.x = Fixed.of(60, 0);          // 玩家在龟左边
        w1.enemies.add(fly);
        fly.stomp(w1);
        Asserts.that("踩飞龟发 Sfx_EnemyStomp", hasSound(w1, "stomp"), "没有 stomp 音效");
        Asserts.that("飞龟本体消失", !fly.alive(), "alive=" + fly.alive());
        Asserts.eq("enemies 数量不变（是替换不是新增）", w1.enemies.size(), 1);
        Enemy landed = w1.enemies.get(0);
        Asserts.eq("降级成绿龟 $00（asm:11485 and #%00000001）",
                landed.id(), EnemySpawner.GREEN_KOOPA);
        Asserts.that("玩家在左 → 降级龟朝右（EnemyFacePlayer）",
                landed.vx() > 0, "vx=" + landed.vx());
        Asserts.eq("400 分控制码 $03（asm:11493）",
                w1.floateyNums.get(w1.floateyNums.size() - 1).control, 0x03);

        // ---- ② 红飞龟降级成红龟，且玩家在右时朝左 ----
        World w2 = podobooWorld();
        Paratroopa redFly = new Paratroopa(Fixed.of(80, 0), 100, Paratroopa.Kind.RED_FLY);
        w2.player.x = Fixed.of(200, 0);         // 玩家在龟右边
        w2.enemies.add(redFly);
        redFly.stomp(w2);
        Enemy landed2 = w2.enemies.get(0);
        Asserts.eq("红飞龟降级成红龟 $03", landed2.id(), EnemySpawner.RED_KOOPA);
        Asserts.that("玩家在右 → 降级龟朝左", landed2.vx() < 0, "vx=" + landed2.vx());

        // ---- ③ 翅膀不会长回来：跑满 120 帧再查 ID ----
        for (int i = 0; i < 120; i++) {
            w1.stepEnemies();
        }
        Asserts.that("降级 120 帧后仍是普通龟（原版无重长翅膀的路径）",
                landed.id() == EnemySpawner.GREEN_KOOPA, "id=" + landed.id());

        // ---- ④ 乌贼：踩踏发 stomp，火球打死仍发 kick ----
        World w3 = podobooWorld();
        Blooper squid = new Blooper(Fixed.of(80, 0), 100);
        w3.enemies.add(squid);
        squid.stomp(w3);
        Asserts.that("踩乌贼发 stomp", hasSound(w3, "stomp"), "没有 stomp 音效");
        Asserts.that("踩乌贼不再发 kick", !hasSound(w3, "kick"), "误发 kick");

        World w4 = podobooWorld();
        Blooper squid2 = new Blooper(Fixed.of(80, 0), 100);
        w4.enemies.add(squid2);
        squid2.kill(w4);
        Asserts.that("火球打死乌贼仍是 kick（两种音效不能合并）",
                hasSound(w4, "kick") && !hasSound(w4, "stomp"), "音效混了");
    }

    /** 事件流里是否有指定的音效名。 */
    private static boolean hasSound(World w, String detail) {
        for (World.Event e : w.events) {
            if (e.type == World.Event.Type.SOUND && detail.equals(e.detail)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 敌人×敌人碰撞，照 asm:11547-11685 {@code EnemiesCollision} / {@code ProcEnemyCollisions}。
     *
     * <p>这段最容易读反：判「谁是主动方」用的是 {@code Enemy_State >= $06}，而滑行壳的 state
     * 是 {@code $03 | d7 = $83}——正是那条 d7 把它推进了「主动方」一侧。若把 {@code $06}
     * 当成「缩壳」，就会得出「壳自己被撞死」的反向结论（静止壳是 {@code $02}，其实跨不过这条线），
     * 本条测试专门锁死这个方向。
     */
    private static void enemyVsEnemyCollision() {
        System.out.println("[Enemy] 敌人之间碰撞（asm:11547-11685）");

        // ---- ① 滑行壳撞死普通敌人，自己继续滑 ----
        World wA = podobooWorld();
        Koopa shell = new Koopa(Fixed.of(80, 0), 100);
        shell.stomp(wA);      // 行走 → 缩壳
        shell.stomp(wA);      // 缩壳 → 踢出（asm:11352 置 d7）
        Asserts.that("踢出的壳处于滑行态", shell.slidingShell(), "state=" + shell.state());
        Goomba hit = new Goomba(Fixed.of(88, 0), 100);    // 盒 88..104 与壳 80..96 重叠
        wA.enemies.add(shell);
        wA.enemies.add(hit);
        wA.stepEnemyVsEnemyCollision();
        Asserts.that("滑行壳撞死 Goomba", hit.defeated(), "defeated=" + hit.defeated());
        Asserts.eq("壳的连撞计数 +1（asm:11653，计数在壳自己槽里）", shell.shellChainCount(), 1);
        Asserts.that("壳自己没死、仍在滑", shell.alive() && shell.slidingShell(),
                "alive=" + shell.alive() + " state=" + shell.state());

        // ---- ② 两只普通敌人互撞 → 各掉头一次 ----
        World wB = podobooWorld();
        Goomba g1 = new Goomba(Fixed.of(80, 0), 100);
        Goomba g2 = new Goomba(Fixed.of(88, 0), 100);
        wB.enemies.add(g1);
        wB.enemies.add(g2);
        int v1 = g1.vx();
        int v2 = g2.vx();
        wB.stepEnemyVsEnemyCollision();
        Asserts.eq("互撞后第一只掉头", g1.vx(), -v1);
        Asserts.eq("互撞后第二只掉头", g2.vx(), -v2);

        // ---- ③ 仍叠着时不重复掉头（Enemy_CollisionBits 去抖，asm:11580-11598） ----
        int v1After = g1.vx();
        wB.stepEnemyVsEnemyCollision();
        Asserts.eq("同一对仍接触时不再掉头", g1.vx(), v1After);

        // ---- ④ 两只滑行壳对撞 → 同归于尽（asm:11636-11642） ----
        World wC = podobooWorld();
        Koopa s1 = new Koopa(Fixed.of(80, 0), 100);
        Koopa s2 = new Koopa(Fixed.of(88, 0), 100);
        s1.stomp(wC);
        s1.stomp(wC);
        s2.stomp(wC);
        s2.stomp(wC);
        wC.enemies.add(s1);
        wC.enemies.add(s2);
        wC.stepEnemyVsEnemyCollision();
        Asserts.that("两只滑行壳对撞都死", !s1.alive() && !s2.alive(),
                "s1=" + s1.alive() + " s2=" + s2.alive());

        // ---- ⑤ 食人花不参与敌人之间碰撞（asm:11562 入口过滤） ----
        World wD = podobooWorld();
        Koopa s3 = new Koopa(Fixed.of(80, 0), 100);
        s3.stomp(wD);
        s3.stomp(wD);
        PiranhaPlant plant = new PiranhaPlant(80, 100);   // x = (80+8)px，与 s3 的盒重叠
        wD.enemies.add(s3);
        wD.enemies.add(plant);
        wD.stepEnemyVsEnemyCollision();
        Asserts.that("食人花不被壳撞死", plant.alive(), "alive=" + plant.alive());
        Asserts.eq("也就没吃到连撞分", s3.shellChainCount(), 0);

        // ---- ⑥ 滑行壳撞「行走态」的龟 = 当场死，不是缩壳 ----
        // 这条锁 ShellOrBlockDefeat（asm:11173）与 kill() 的分野：原版这里无条件置 d5。
        World wE = podobooWorld();
        Koopa sliding = new Koopa(Fixed.of(80, 0), 100);
        sliding.stomp(wE);
        sliding.stomp(wE);
        Koopa walker = new Koopa(Fixed.of(88, 0), 100);
        Asserts.that("对照：被撞的龟此刻确实在行走态", walker.state() == Koopa.State.WALKING,
                "state=" + walker.state());
        wE.enemies.add(sliding);
        wE.enemies.add(walker);
        wE.stepEnemyVsEnemyCollision();
        Asserts.that("行走态的龟被壳撞也直接死（不缩壳）", !walker.alive(),
                "alive=" + walker.alive() + " state=" + walker.state());

        // ---- ⑦ 水下关整段不判（asm:11554 AreaType == 0） ----
        World wF = new World(LevelLoader.load(2, 2));
        Goomba wg1 = new Goomba(Fixed.of(80, 0), 100);
        Goomba wg2 = new Goomba(Fixed.of(88, 0), 100);
        wF.enemies.add(wg1);
        wF.enemies.add(wg2);
        int wv = wg1.vx();
        wF.stepEnemyVsEnemyCollision();
        Asserts.eq("水下关不判敌人间碰撞，谁都不掉头", wg1.vx(), wv);

        // ---- ⑧ 已被踩扁（flatTimer 中）的敌人不参与 ----
        World wG = podobooWorld();
        Goomba flat = new Goomba(Fixed.of(80, 0), 100);
        flat.stomp(wG);                                   // 进入「扁」倒计时，defeated 为真
        Goomba bystander = new Goomba(Fixed.of(88, 0), 100);
        wG.enemies.add(flat);
        wG.enemies.add(bystander);
        int bv = bystander.vx();
        wG.stepEnemyVsEnemyCollision();
        Asserts.eq("扁掉的 Goomba 不参与互撞", bystander.vx(), bv);

        // ---- ⑨ 离屏敌人不参与碰撞（EnemyOffscrBitsMasked，asm:11297/11566/11583） ----
        // 阈值推导见 World.offscreenForCollision 的注释：原版是 8 档渐变表，
        // 折算成「左缘 ≤ -8px / 右缘 ≥ 248px / y ≥ 224」三道硬阈。
        World wH = podobooWorld();                        // 相机 leftBound = 0
        Asserts.that("左缘出屏 7px 仍算在屏内（左缘档 8 起）",
                !World.offscreenForCollision(new Goomba(Fixed.of(-7, 0), 100), 0), "");
        Asserts.that("左缘出屏 8px 起屏蔽",
                World.offscreenForCollision(new Goomba(Fixed.of(-8, 0), 100), 0), "");
        Asserts.that("距右缘 7px 屏蔽（右缘档 0）",
                World.offscreenForCollision(new Goomba(Fixed.of(248, 0), 100), 0), "");
        Asserts.that("距右缘 8px 不屏蔽",
                !World.offscreenForCollision(new Goomba(Fixed.of(247, 0), 100), 0), "");
        Asserts.that("掉出屏幕下沿 8px 以上屏蔽",
                World.offscreenForCollision(new Goomba(Fixed.of(80, 0), 224), 0), "");
        Asserts.that("y=223 仍算在屏内",
                !World.offscreenForCollision(new Goomba(Fixed.of(80, 0), 223), 0), "");

        // 行为证据：离屏那只不被判，屏内伙伴不掉头
        World wI = podobooWorld();
        Goomba offLeft = new Goomba(Fixed.of(-8, 0), 100);   // sx = -8 → 屏蔽
        Goomba inb = new Goomba(Fixed.of(0, 0), 100);        // sx = 0  → 参与
        wI.enemies.add(offLeft);
        wI.enemies.add(inb);
        int inbv = inb.vx();
        wI.stepEnemyVsEnemyCollision();
        Asserts.eq("出屏 8px 的敌人不参与互撞（伙伴不掉头）", inb.vx(), inbv);

        World wJ = podobooWorld();
        placeStandingPlayer(wJ);                             // 玩家盒 56..72
        wJ.player.form = Player.Form.BIG;
        Goomba gh = new Goomba(Fixed.of(56, 0), 160);        // 与玩家盒重叠
        wJ.enemies.add(gh);
        wJ.camera.setLeftBound(64);                          // 敌人 sx = 56-64 = -8 → 屏蔽
        wJ.stepEnemyCollision();
        Asserts.eq("离屏敌人不让玩家受伤", wJ.player.injuryTimer, 0);
        wJ.camera.setLeftBound(0);                           // 对照：拉回屏内同一只必须撞上
        wJ.stepEnemyCollision();
        Asserts.that("屏内同一只照常撞人", wJ.player.injuryTimer != 0,
                "injuryTimer=" + wJ.player.injuryTimer);

        // ---- ⑩ 两颗滑行壳各记各的连撞计数（asm:11653 ShellChainCounter,x） ----
        // 原版的计数存在壳对象自己的槽里。早先本移植用 World 上一个全局计数，
        // 两颗壳共存期内的分数会串在一起（第二颗壳的首撞吃到 500 而不是 400）。
        World wK = podobooWorld();
        Koopa ka = new Koopa(Fixed.of(80, 0), 100);
        Koopa kb = new Koopa(Fixed.of(168, 0), 100);
        ka.stomp(wK);
        ka.stomp(wK);
        kb.stomp(wK);
        kb.stomp(wK);
        int floateyBefore = wK.floateyNums.size();
        wK.enemies.add(ka);
        wK.enemies.add(new Goomba(Fixed.of(88, 0), 100));
        wK.enemies.add(kb);
        wK.enemies.add(new Goomba(Fixed.of(176, 0), 100));
        wK.stepEnemyVsEnemyCollision();
        Asserts.eq("甲壳首撞计数 = 1", ka.shellChainCount(), 1);
        Asserts.eq("乙壳首撞计数也是 1（不跟甲壳串号）", kb.shellChainCount(), 1);
        // 每次都生成两朵：先是被撞死那只敌人自己的分（ShellOrBlockDefeat 里发的），
        // 再是壳的连撞分。所以两对碰撞共 4 朵。
        Asserts.eq("两对碰撞各出一朵连撞分（共 4 朵）",
                wK.floateyNums.size(), floateyBefore + 4);
        int ctrlA = wK.floateyNums.get(floateyBefore + 1).control;
        int ctrlB = wK.floateyNums.get(floateyBefore + 3).control;
        Asserts.eq("甲壳首撞点数控制码 = $04（400 分）",
                ctrlA, World.SHELL_CHAIN_POINT_BASE);
        Asserts.eq("乙壳首撞点数控制码同样是 $04，不是 $05",
                ctrlB, World.SHELL_CHAIN_POINT_BASE);
    }

    /**
     * 摆出「玩家站在地面、垂直速度为 0」的初始态，返回 {@code Player_Y_Position}（像素）。
     *
     * <p><b>不能靠 {@code step()} 跑物理落地</b>：{@code stepPlayer()} 每帧先加重力，
     * 到 {@code stepEnemyCollision()} 时 {@code vy} 往往已是正数，于是无条件走
     * 「下落 = 踩」（asm:11380），把「{@code vy} 为 0 时的 ID 分支」整段测没了。
     * 这里直接摆位、把 {@code vy} 归零，只调碰撞判定，才能锁住 asm:11381-11388。
     *
     * <p>y=160 是因为小 Mario 盒底 = {@code y+32} = 192，正好是 {@link #podobooWorld()}
     * 第 12 行地面的顶面。
     */
    private static int placeStandingPlayer(World w) {
        w.player.x = Fixed.of(56, 0);
        w.player.y = Fixed.of(160, 0);
        w.player.vy = 0;
        return Fixed.px(w.player.y);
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
                new java.util.TreeSet<>(java.util.List.of(
                        0x00, 0x02, 0x03, 0x05, 0x06, 0x07, 0x0a, 0x0b, 0x0c, 0x0e, 0x0f,
                        0x10, 0x11,
                        0x1b, 0x1c, 0x1d, 0x1e, 0x1f,        // 火焰棒：短 4 档 + 长
                        0x25,                                  // 上下往复平台：asm:9158 YMovingPlatform
                        0x26, 0x27,                            // 大升降台：上行/下行
                        0x28,                                  // 左右往复平台：asm:9169 XMovingPlatform
                        0x2d));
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
        //    单独处理的两类（$0d 食人花、$15 库巴火）＋「本来就不是敌人」的对象号
        //    （$20-$2c 平台、$2e-$36 道具/旗/炮台，见 NON_ENEMY_OBJECT_IDS；
        //     其中 $26/$27 大升降台已实现为敌人，不在该清单里）。
        java.util.Set<Integer> implementedAnywhere = new java.util.TreeSet<>(implemented);
        implementedAnywhere.addAll(handledOutsideCreateEnemy);
        java.util.Set<Integer> missing = new java.util.TreeSet<>(census.keySet());
        missing.removeAll(implementedAnywhere);
        missing.removeAll(NON_ENEMY_OBJECT_IDS);
        java.util.Set<Integer> knownMissing = new java.util.TreeSet<>(
                java.util.List.of(0x17));
        Asserts.that("32 关里出现的未实现敌人号 = 已知缺口清单（多一个少一个都要改这里）",
                missing.equals(knownMissing),
                "expected=" + hex(knownMissing) + " actual=" + hex(missing));

        // 3b. 「非敌人对象」清单不许与已实现敌人重叠：$2d 库巴就夹在 $20-$36 中间，
        //     一旦谁把库巴漏进来，第 3 步会把它当成「非敌人」而永远不报缺口。
        java.util.Set<Integer> overlap = new java.util.TreeSet<>(NON_ENEMY_OBJECT_IDS);
        overlap.retainAll(implementedAnywhere);
        Asserts.that("非敌人对象清单里没有已实现的敌人（$2d 库巴是唯一的例外）",
                overlap.isEmpty(), "重叠项=" + hex(overlap));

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
            if (NON_ENEMY_OBJECT_IDS.contains(e.getKey())) {
                continue;               // 平台/道具/旗…不算敌人，不进覆盖率分母
            }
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

        // 3. 世界号门（asm:10245-10247 字面）：World6/World8 是 0 起算的 5/7，
        //    于是世界 6、7 不吐火，世界 1-5 与世界 8 吐。库巴只在 8-4 出现，
        //    实际效果就是世界 8 吐火；这里把这条反直觉的真值表锁死。
        {
            for (int world = 1; world <= 8; world++) {
                boolean expect = world != 6 && world != 7;
                Asserts.that("firesInWorld(" + world + ") = " + expect,
                        Bowser.firesInWorld(world) == expect,
                        "实际 " + Bowser.firesInWorld(world));
            }
            for (int world : new int[] {6, 7}) {
                World w = bowserWorld(world);
                w.enemies.add(new Bowser(0x80 * Fixed.PIXEL, 0x80));
                for (int f = 0; f < 300; f++) {
                    w.step(Input.NONE);
                }
                Asserts.eq("世界 " + world + " 跑 300 帧不吐火", w.bowserFlames.size(), 0);
            }
        }

        // 4. 世界 8 吐火：首团火在 f=255（吐息计时器 $df=223 归零后翻嘴，
        //    再等 $20=32 帧闭嘴才吐），出生点是库巴 X-14 / Y+8，只往左飞
        //    （asm:10336-10342 每帧无条件 sbc #$01）。
        //    这里逐帧直接调 b.step(w) 而不跑 w.step()：玩家站在屏幕左侧，第二团火
        //    往左飞就会把他打死，而玩家死亡会把 TimerControl 置位、冻结所有敌人
        //    （World:1440-1452），后面的断言全会变成「没吐火」。不跑 w.step() 也让
        //    火团停在出生点，偏移量能按像素精确断言。
        {
            World w = bowserWorld(8);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 0x80);
            w.enemies.add(b);
            int spawnedAt = -1;
            int spawnDx = 0;
            int spawnDy = 0;
            for (int f = 1; f <= 260 && spawnedAt < 0; f++) {
                b.step(w);
                if (!w.bowserFlames.isEmpty()) {
                    spawnedAt = f;
                    spawnDx = Fixed.px(w.bowserFlames.get(0).x()) - Fixed.px(b.x());
                    spawnDy = Fixed.px(w.bowserFlames.get(0).y()) - Fixed.px(b.y());
                }
            }
            Asserts.eq("世界 8 首团火在第 255 帧（$df + $20）", spawnedAt, 255);
            if (spawnedAt > 0) {
                BowserFlame fl = w.bowserFlames.get(0);
                Asserts.eq("库巴火出生 x = 库巴 x - 14", spawnDx, -14);
                Asserts.eq("库巴火出生 y = 库巴 y + 8", spawnDy, 8);
                Asserts.that("库巴火只往左飞", fl.vx() < 0, "vx=" + fl.vx());
                int beforeX = fl.x();
                fl.step(w);
                Asserts.that("库巴火会水平移动", fl.x() != beforeX, "x 未变化：" + beforeX);
            }
        }

        // 4b. 吐息节奏：一轮「张嘴 32 帧 → 闭嘴并吐火」只吐一团，不是每 32 帧一团。
        {
            World w = bowserWorld(8);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 0x80);
            w.enemies.add(b);
            int firstAt = -1, secondAt = -1;
            int seen = 0;
            for (int f = 1; f <= 600; f++) {
                int before = w.bowserFlames.size();
                b.step(w);
                for (int i = before; i < w.bowserFlames.size(); i++) {
                    seen++;
                    if (seen == 1) {
                        firstAt = f;
                    } else if (seen == 2) {
                        secondAt = f;
                    }
                }
            }
            Asserts.that("600 帧内至少吐 2 团火", seen >= 2, "只吐了 " + seen + " 团");
            if (secondAt > 0) {
                // 第二团落在 FlameTimerData[0] = $bf 之后，远大于 $20。
                Asserts.eq("两团火间隔 = FlameTimerData[0]($bf) + $20", secondAt - firstAt, 0xbf + 0x20);
            }
        }

        // 6. 锤子（asm:10216-10225 HammerChk + asm:6874 SpawnHammerObj）：世界 ≥ 6
        //    （World6 = 索引 5）、每 4 帧一次、且只在竖向计时器归零那一帧才丢。
        {
            World w5 = bowserWorld(5);
            Bowser b5 = new Bowser(0x80 * Fixed.PIXEL, 200);
            w5.enemies.add(b5);
            for (int f = 0; f < 300; f++) {
                w5.step(Input.NONE);
            }
            Asserts.eq("世界 5 一把锤子都不丢（世界 6 起才有锤）", w5.hammers.size(), 0);

            World w = bowserWorld(6);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            int firstAt = -1;
            int dx = 0;
            int dy = 0;
            for (int f = 1; f <= 120 && firstAt < 0; f++) {
                b.step(w);              // 不跑 w.step：锤子一飞出生偏移就断言不到了
                if (!w.hammers.isEmpty()) {
                    firstAt = f;
                    Hammer h = w.hammers.get(0);
                    dx = Fixed.px(h.x()) - Fixed.px(b.x());
                    dy = Fixed.px(h.y()) - Fixed.px(b.y());
                    Asserts.that("锤子先在手上举着", h.holding(), "holding=false");
                }
            }
            Asserts.eq("首把锤子落在第 32 帧（竖向计时器 $20 归零的第一帧）", firstAt, 32);
            Asserts.eq("锤子出生 x = 库巴 x + 2", dx, 2);
            Asserts.eq("锤子出生 y = 库巴 y - 10", dy, -10);
            // 手上那把没落地前不会再出第二把：SpawnHammerObj 成功时给库巴
            // Enemy_State 置 d3，锤子进二级状态（飞出）才清（asm:6926-6929）。
            Asserts.eq("计时器窗口开着也只丢一把（d3 门）", w.hammers.size(), 1);

            // d3 门的直接判定：手动摆一把「还举在手上」的锤子，再把竖向计时器按到 0
            // （窗口开着、frame 也是 4 的倍数），此时再 step 一次不许再投。
            // 上面那条 600 帧的区间断言抓不住这个门（窗口几乎都被 4 帧门滤掉），
            // 所以另立一条只测这一段的用例——去掉 trySpawnHammer 里的 holding 检查
            // 会让它变成 2 把。
            World wd = bowserWorld(6);
            Bowser bd = new Bowser(0x80 * Fixed.PIXEL, 200);
            wd.enemies.add(bd);
            wd.spawnHammer(Fixed.px(bd.x()) + Tuning.HAMMER_DX,
                    Fixed.px(bd.y()) + Tuning.HAMMER_DY, 1, bd);
            bd.forceFrameTimer(0);
            bd.step(wd);                 // 不跑 wd.step：跑起来锤子就飞走了
            Asserts.eq("手上还举着一把时，窗口开着也不投第二把", wd.hammers.size(), 1);
            Asserts.that("没投出去时计时器照样重设（SetHmrTmr 在丢锤之后）",
                    bd.timer() != 0, "timer=0");
        }

        // 6b. 真跑世界：锤子会飞、会到期，扫全表看「手上 holding」的峰值与总数。
        //     丢锤子只在 frameTimer 归零的那一帧、且该帧还必须是 4 的倍数（两道门都在
        //     asm:10219-10225），两个周期不整除，所以大部分归零窗口都被 4 帧门滤掉——
        //     实测 600 帧只丢 4 把（第 32/228/360/572 帧），别照「每 4 帧一把」推算。
        {
            World w = bowserWorld(6);
            w.enemies.add(new Bowser(0x80 * Fixed.PIXEL, 200));
            int maxHolding = 0;
            int spawned = 0;
            int badFrame = 0;
            int last = 0;
            for (int f = 0; f < 600; f++) {
                w.step(Input.NONE);
                int holding = 0;
                for (Hammer h : w.hammers) {
                    if (h.holding()) {
                        holding++;
                    }
                }
                maxHolding = Math.max(maxHolding, holding);
                if (w.hammers.size() > last) {
                    spawned += w.hammers.size() - last;
                    if ((w.frame() & 3) != 0) {
                        badFrame++;      // 丢锤子也必须落在 4 的倍数帧上
                    }
                }
                last = w.hammers.size();
            }
            Asserts.that("手上同时最多一把锤子", maxHolding <= 1, "峰值 " + maxHolding);
            Asserts.eq("丢锤只发生在 4 的倍数帧", badFrame, 0);
            Asserts.that("600 帧丢出 2~8 把（归零窗口 ∩ 4 的倍数帧）",
                    spawned >= 2 && spawned <= 8, "实际 " + spawned);
        }

        // 7. 竖向计时器（asm:10216-10243）：每帧减 1；归 1 起跳（Y-1、竖直速度 -2）；
        //    归 0 那一帧只跑一帧重力，随后只要那一刻 Y ≥ $80 就重设成 PRandomRange 之一。
        {
            World w = bowserWorld(5);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            Asserts.eq("竖向计时器初值 $20（InitBowser）", b.timer(), 0x20);
            for (int f = 1; f <= 30; f++) {
                w.step(Input.NONE);
            }
            Asserts.eq("跑 30 帧 → 计时器 $20-30", b.timer(), 0x20 - 30);
            Asserts.eq("这 30 帧里库巴一动没动", Fixed.px(b.y()), 200);
            w.step(Input.NONE);                       // f=31：归 1 → 起跳
            Asserts.eq("f=31 计时器归 1", b.timer(), 1);
            Asserts.eq("起跳帧 Y-1", Fixed.px(b.y()), 199);
            Asserts.that("起跳竖直速度为负", b.vy() < 0, "vy=" + b.vy());
            w.step(Input.NONE);                       // f=32：归零窗口
            Asserts.eq("归零帧只跑一帧重力 → Y-2（$c5）", Fixed.px(b.y()), 197);
            boolean inTable = false;
            for (int v : Tuning.BOWSER_FRAME_TIMERS) {
                inTable |= v == b.timer();
            }
            Asserts.that("归零帧把计时器重设成 PRandomRange 之一",
                    inTable, "timer=" + b.timer());
        }

        // 7b. Y < $80 时窗口不关：计时器停在 0，重力每帧都加（自由落体）
        {
            World w = bowserWorld(5);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 60);
            w.enemies.add(b);
            for (int f = 0; f < 33; f++) {
                w.step(Input.NONE);
            }
            Asserts.eq("Y=$3c 归零后不重设", b.timer(), 0);
            int y0 = Fixed.px(b.y());
            w.step(Input.NONE);
            Asserts.that("窗口开着时每帧都在动", Fixed.px(b.y()) != y0, "y 停在 " + y0);
            Asserts.eq("计时器仍然停在 0", b.timer(), 0);
        }

        // 7c. 慢浮区间：从 Y=$80 起跑 400 帧，实测 y∈[93,129]
        {
            World w = bowserWorld(5);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 0x80);
            w.enemies.add(b);
            int minY = 999;
            int maxY = -999;
            for (int f = 0; f < 400; f++) {
                w.step(Input.NONE);
                minY = Math.min(minY, Fixed.px(b.y()));
                maxY = Math.max(maxY, Fixed.px(b.y()));
            }
            Asserts.that("上浮顶点到 $5d 附近（$30 上下）", minY >= 90 && minY <= 96, "minY=" + minY);
            Asserts.that("回落不越过 $80 太多", maxY >= 128 && maxY <= 132, "maxY=" + maxY);
        }

        // 8. 横移节奏（asm:10187-10189）：FrameCounter & %11 != 0 整段跳过，
        //    所以 X 只可能在 4 的倍数帧上变，且一帧最多一个 BowserMovementSpeed（≤2）。
        {
            World w = bowserWorld(5);
            Bowser b = new Bowser(0x80 * Fixed.PIXEL, 200);
            w.enemies.add(b);
            int changes = 0;
            int badFrame = 0;
            int bigStep = 0;
            int lastX = Fixed.px(b.x());
            for (int f = 0; f < 200; f++) {
                w.step(Input.NONE);
                int px = Fixed.px(b.x());
                if (px != lastX) {
                    changes++;
                    if ((w.frame() & 3) != 0) {
                        badFrame++;
                    }
                    if (Math.abs(px - lastX) > 2) {
                        bigStep++;
                    }
                    lastX = px;
                }
            }
            Asserts.that("200 帧里确实在横移", changes >= 20, "只动了 " + changes + " 次");
            Asserts.eq("横移只发生在 4 的倍数帧", badFrame, 0);
            Asserts.eq("单帧横移不超过 2 像素", bigStep, 0);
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
        World w = new World(lv);
        w.skipEntranceFrame();
        return w;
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
     * 水下关水面夹紧：玩家不许游出屏幕顶部（asm:5939-5944 与 asm:6124-6134）。
     *
     * <p>两处在移植里都缺过，症状是「2-2 连按 A 一路升到 y=-1426px」——地图上方
     * 没有瓦片，人在空白区里漂，看上去像碰撞失效。这里锁三件事：
     * <ol>
     *   <li>端到端：连按 A 也不会升到屏幕之上；</li>
     *   <li>门限之上按 A 拿不到上升速度，门限之下（深水）照常 −2；</li>
     *   <li>门限之上每帧吃的是水面重力 {@code $18}，不是下落力 {@code $0a}。</li>
     * </ol>
     */
    private static void waterSurfaceClamp() {
        System.out.println("[Level] 水下关水面夹紧（asm:5939-5944 / 6124-6134）");

        Asserts.eq("水面门限 = $14", Tuning.WATER_SURFACE_Y, 0x14);
        Asserts.eq("水面重力 = $18", Tuning.WATER_UP_FORCE, 0x18);

        // ① 端到端：2-2 连按 A（每 8 帧一个按下沿）1500 帧。
        World w = new World(LevelLoader.load(2, 2));
        int minY = Integer.MAX_VALUE;
        for (int i = 1; i <= 1500; i++) {
            w.step(new Input(false, true, false, false, true, (i / 8) % 2 == 0));
            minY = Math.min(minY, Fixed.px(w.player.y));
        }
        Asserts.that("水下关连按 A 不会升出屏幕顶部（缺夹紧时会到 -1426px）",
                minY >= -16, "minY=" + minY);

        // ② 按下沿起跳：门限之下的深水里正常拿到 PlayerYSpd[5] = -2。
        Player deep = new Player();
        deep.swimming = true;
        deep.playerState = Player.STATE_FALL;
        deep.y = 100 * Fixed.PIXEL;
        deep.playerPhysicsSub(new Input(false, false, false, false, false, true), Input.NONE);
        Asserts.eq("深水里按 A 正常上浮（vy = -2）", deep.vy, -2);

        // ③ 同一动作在门限之上（y=8 < $14）不给上升速度，只把速度清零。
        Player shallow = new Player();
        shallow.swimming = true;
        shallow.playerState = Player.STATE_FALL;
        shallow.y = 8 * Fixed.PIXEL;
        shallow.playerPhysicsSub(new Input(false, false, false, false, false, true), Input.NONE);
        Asserts.eq("水面附近按 A 不再获得上升速度（vy 清零）", shallow.vy, 0);

        // ④ 水面重力：同样 vy=0 起算，门限之上每帧涨 $18，门限之下涨下落力 $0a。
        Player atSurface = bareSwimmer();
        atSurface.y = 4 * Fixed.PIXEL;
        atSurface.updateVertical(Input.NONE, Input.NONE);
        Asserts.eq("水面附近每帧按 $18 加力", atSurface.vyFraction, Tuning.WATER_UP_FORCE);

        Player inDeep = bareSwimmer();
        inDeep.y = 100 * Fixed.PIXEL;
        inDeep.updateVertical(Input.NONE, Input.NONE);
        Asserts.eq("深水里用下落力 $0a", inDeep.vyFraction, Tuning.FALL_M_FORCE[5]);

        // ⑤ asm:6135-6139：站在水里（水关有瓦片可站）时 y=1 后直落 ChkRFast，
        //    再 iny 成 2 去查上限表；陆地同状态只到 1。此前这里读的字段从没被置 true，
        //    水关一直走陆地档，两档拉不开。
        Player onFloor = bareSwimmer();
        onFloor.playerState = Player.STATE_GROUND;
        onFloor.y = 180 * Fixed.PIXEL;
        onFloor.updateHorizontal(new Input(false, true, false, false, false, false));
        Asserts.eq("水里站在地面时上限取 MAX_RIGHT_SPEED[2]", onFloor.maxRightSpeed,
                Tuning.MAX_RIGHT_SPEED[2]);

        onFloor.swimming = false;
        onFloor.updateHorizontal(new Input(false, true, false, false, false, false));
        Asserts.eq("同一状态下陆地取 MAX_RIGHT_SPEED[1]", onFloor.maxRightSpeed,
                Tuning.MAX_RIGHT_SPEED[1]);
    }

    /** 一个不碰任何瓦片、悬在深水里的泳态玩家，供重力断言当夹具。 */
    private static Player bareSwimmer() {
        Player q = new Player();
        q.swimming = true;
        q.vy = 0;
        q.vyFraction = 0;
        q.yDummy = 0;
        q.verticalForce = Tuning.JUMP_M_FORCE[5];
        q.verticalForceDown = Tuning.FALL_M_FORCE[5];
        return q;
    }

    /**
     * 乌贼 Blooper（{@code $07}）的行为特征。
     *
     * <p>锁住三件事：<b>不受重力</b>（长时间上下往复而不是一路掉下去）、
     * <b>可被踩死</b>、<b>横向朝玩家漂</b>。数值常量本身不作为断言目标——
     * 真正要守的是「行为形状」，这样日后换了精确常量测试也不会误红。
     */
    /**
     * 火焰棒（{@code $1b-$1f}）：城堡关的主力敌人。
     *
     * <p>断言里的期望值全部按 asm 表手写，<b>不调用被测类的常量</b>，
     * 这样表抄错时测试会失败而不是自己证明自己。
     */
    private static void firebar() {
        System.out.println("[Enemy] 火焰棒（Firebar $1b-$1f）");

        World w = podobooWorld();

        // 1) 球数：asm:8381 起 short 的长度上限 $05、long 的 $0b，loop 走 part 0..上限-1。
        Asserts.eq("$1b 短棒 5 球", new Firebar(0, 0, 0x1b).ballCount(), 5);
        Asserts.eq("$1c 短棒 5 球", new Firebar(0, 0, 0x1c).ballCount(), 5);
        Asserts.eq("$1d 短棒 5 球", new Firebar(0, 0, 0x1d).ballCount(), 5);
        Asserts.eq("$1e 短棒 5 球", new Firebar(0, 0, 0x1e).ballCount(), 5);
        Asserts.eq("$1f 长棒 11 球", new Firebar(0, 0, 0x1f).ballCount(), 11);

        // 2) 出生点 X、Y 各 +4 像素（asm:8390-8404）。
        Firebar at = new Firebar(96 * Fixed.PIXEL, 100, 0x1b);
        Asserts.eq("出生点 x = 96+4", Fixed.px(at.x()), 100);
        Asserts.eq("出生点 y = 100+4", Fixed.px(at.y()), 104);

        // 3) 转速：asm:8370 FirebarSpinSpdData = $28,$38,$28,$38,$28。
        //    相位低字节每帧加转速（$1d/$1e 反向，见下一条），进位进高字节，
        //    故 n 帧后高字节 = (n*speed)/256，反向时是负数再按 32 取模。
        int[] speeds = {0x28, 0x38, 0x28, 0x38, 0x28};
        boolean[] reverse = {false, false, true, true, false};   // asm:8373 非 0 即反向
        for (int i = 0; i < speeds.length; i++) {
            int id = 0x1b + i;
            Firebar fb = new Firebar(0, 0, id);
            for (int f = 0; f < 40; f++) {
                fb.step(w);
            }
            int delta = reverse[i] ? -(40 * speeds[i]) : (40 * speeds[i]);
            int expected = (delta >> 8) & 0x1f;
            Asserts.eq("$" + Integer.toHexString(id) + " 转 40 帧后相位 = " + expected,
                    fb.timer(), expected);
        }

        // 4) 转向：asm:8373 FirebarSpinDirData 非 0 表示反向（$1d/$1e 是 $10）。
        //    反向时相位应当「先降到底再回卷」，用 1 帧就能看出加减方向。
        Firebar cw = new Firebar(0, 0, 0x1b);
        cw.step(w);
        Firebar ccw = new Firebar(0, 0, 0x1d);
        ccw.step(w);
        Asserts.eq("顺时针棒的相位低字节 = $28", cw.spinLow(), 0x28);
        Asserts.eq("逆时针棒的相位低字节 = -$28 回卷成 $d8",
                ccw.spinLow(), 0xd8);

        // 5) 相位 0 时第 0 颗球的位置：asm:9679 表首行首格 = 0，
        //    asm:9692 镜像 $01（横向加、纵向减），纵向低 4 位 +8 得 8 → 表首行末格 = 8。
        Firebar still = new Firebar(96 * Fixed.PIXEL, 100, 0x1b);
        Asserts.eq("相位 0 第 0 球 x = 枢轴 +0", still.ballPixelX(0), 100);
        Asserts.eq("相位 0 第 0 球 y = 枢轴 -8", still.ballPixelY(0), 96);

        // 6) 转一圈：四象限必须都被扫到（否则镜像/折返写反，火棒会塌成一条线）。
        int[][] quads = new int[2][2];
        Firebar spin = new Firebar(96 * Fixed.PIXEL, 100, 0x1b);
        int px0 = Fixed.px(spin.x());
        int py0 = Fixed.px(spin.y());
        for (int f = 0; f < 512; f++) {
            for (int part = 0; part < spin.ballCount(); part++) {
                quads[spin.ballPixelX(part) >= px0 ? 1 : 0][spin.ballPixelY(part) >= py0 ? 1 : 0]++;
            }
            spin.step(w);
        }
        Asserts.that("左上象限有球", quads[0][0] > 0, "计数=0");
        Asserts.that("右上象限有球", quads[1][0] > 0, "计数=0");
        Asserts.that("左下象限有球", quads[0][1] > 0, "计数=0");
        Asserts.that("右下象限有球", quads[1][1] > 0, "计数=0");

        // 7) 长棒的 $08/$18 补偿：asm:9652-9661 只对 ID >= $1f 生效。
        Firebar longBar = new Firebar(0, 0, 0x1f);
        boolean sawForbidden = false;
        for (int f = 0; f < 4096; f++) {
            longBar.step(w);
            int ph = longBar.timer();
            if (ph == 0x08 || ph == 0x18) {
                sawForbidden = true;
            }
        }
        Asserts.that("长棒永不落在 $08/$18 相位", !sawForbidden, "出现了");

        Firebar shortBar = new Firebar(0, 0, 0x1b);
        boolean shortSaw8 = false;
        for (int f = 0; f < 4096; f++) {
            shortBar.step(w);
            if (shortBar.timer() == 0x08) {
                shortSaw8 = true;
            }
        }
        Asserts.that("短棒会正常经过 $08（说明上一条不是恒真）", shortSaw8, "从未到 $08");

        // 8) TimerControl 期间冻结（asm:9648-9651）。
        Firebar frozen = new Firebar(0, 0, 0x1b);
        frozen.step(w);
        int before = frozen.spinLow();
        w.timerControl = 8;
        for (int f = 0; f < 8; f++) {
            frozen.step(w);
        }
        Asserts.eq("timerControl 期间相位不动", frozen.spinLow(), before);
        w.timerControl = 0;

        // 9) 不可踩、免疫火球；判定盒按「逐球 8×8」而不是整根大盒。
        Asserts.that("不可踩", !still.stompable(), "stompable=true");
        Asserts.that("免疫火球", still.fireballProof(), "fireballProof=false");

        int bx = still.ballPixelX(0);
        int by = still.ballPixelY(0);
        Asserts.that("玩家与第 0 球重合 → 命中",
                still.overlapsPlayer(bx, by, bx + 16, by + 16), "未命中");
        Asserts.that("玩家在枢轴正下方 48px（当帧空象限）→ 不命中",
                !still.overlapsPlayer(px0, py0 + 48, px0 + 16, py0 + 64), "误判命中");
        Asserts.that("玩家在枢轴正左 48px → 不命中",
                !still.overlapsPlayer(px0 - 64, py0 - 8, px0 - 48, py0 + 8), "误判命中");

        // 10) 接线：$1b-$1f 必须由 createEnemy 造出 Firebar。
        //     旧版这里落 default → null 被静默丢弃，才是城堡关「空无一敌」的根因。
        for (int id = 0x1b; id <= 0x1f; id++) {
            Enemy made = World.createEnemy(new EnemySpawner.Spawn(id, 96 * Fixed.PIXEL, 100));
            Asserts.that("createEnemy($" + Integer.toHexString(id) + ") 造出 Firebar",
                    made instanceof Firebar, "得到 " + made);
        }

        // 11) 端到端：World 的碰撞循环必须真的用 overlapsPlayer，
        //     而不是只按枢轴的单盒判交（否则火棒永远打不到人）。
        World hit = podobooWorld();
        for (int f = 0; f < 30; f++) {
            hit.step(Input.NONE);
        }
        hit.player.form = Player.Form.BIG;
        hit.enemies.clear();
        // 钉住玩家：podobooWorld 只有一层地面，玩家会一路下沉穿过它，
        // 位置随时间漂移会让这条「接线」断言变成帧相位抽奖。火棒逐球判定
        // 只需玩家盒固定不动，故每帧前把位置/速度复位。
        int pinY = hit.player.y;
        Firebar placed = new Firebar(hit.player.x, hit.player.boxTop() + 4, 0x1b);
        hit.enemies.add(placed);
        // 火棒整圈约 32 帧；判定隔帧生效，跑满一圈保证扫过玩家所在像素列
        for (int f = 0; f < 40 && hit.player.injuryTimer == 0; f++) {
            hit.player.y = pinY;
            hit.player.vy = 0;
            hit.player.vyFraction = 0;
            hit.step(Input.NONE);
        }
        Asserts.that("玩家贴着火焰棒转轴 → 会受伤", hit.player.injuryTimer > 0,
                "injuryTimer=0（枢轴盒 0×0，说明 World 没用 overlapsPlayer）");
    }

    /**
     * 乌贼（asm:9469 {@code MoveBloober}）。
     *
     * <p>本用例逐条钉住反汇编给出的三段状态机，而不是旧实现那种「每 32 帧准点翻转」的
     * 近似行为。注意其中几条断言<b>刻意不写死帧号</b>：原版 8 帧节流读的是
     * {@code FrameCounter} 的低位，测试从 {@code skipEntranceFrame()} 起步的相位
     * 跟真实开局不同，写死绝对帧会把「相位」也一起钉住，改任何一处步进顺序都会误红。
     */
    private static void blooper() {
        System.out.println("[Enemy] 乌贼（Blooper $07，asm:9469 MoveBloober）");

        Blooper probe = new Blooper(96 * Fixed.PIXEL, 100);
        Asserts.that("可被踩死", probe.stompable(), "stompable=false");
        Asserts.that("不免疫火球", !probe.fireballProof(), "fireballProof=true");
        Asserts.eq("碰撞盒宽 16", probe.boxWidth(), 16);
        Asserts.eq("碰撞盒高 16", probe.boxHeight(), 16);
        Asserts.eq("对象号 $07", probe.id(), EnemySpawner.BLOOPER);

        // asm:8207-8229 InitBloober：纵力、横速、计数器初值都是 0，即出生那一帧不动。
        Asserts.eq("初始段为 0", probe.timer(), 0);
        Asserts.eq("初始纵向力 0（asm:8228 InitVStf）", probe.moveForce(), 0);
        Asserts.eq("初始横向速度 0（asm:8208）", probe.vx(), 0);
        Asserts.eq("初始朝向左（asm:8227）", probe.movingDir(), Enemy.MOVING_LEFT);

        // ---- ① 每 8 帧才摆一次力（asm:9524-9529 的 and #$07 节流）----
        World w1 = underwaterWorld(100);
        Blooper b1 = new Blooper(96 * Fixed.PIXEL, 100);
        w1.enemies.add(b1);
        int f0 = b1.moveForce();
        // 从当前相位跑到下一个节流帧，中间这些帧力都不许变。
        int skipped = 0;
        while (b1.moveForce() == f0 && skipped < 8) {
            w1.step(Input.NONE);
            skipped++;
        }
        Asserts.that("存在力不变的帧（8 帧节流生效）", skipped >= 2,
                "第一帧就摆力，节流没接（skipped=" + skipped + "）");
        Asserts.that("力最终会摆起来", b1.moveForce() != f0, "跑 8 帧力仍是 " + f0);

        // ---- ② 三段状态机的转移序列与每段的力（asm:9531-9555）----
        // 记录「力」随时间的取值序列，原版应为 1…1,2…2,1…1,0…，
        // 且段号 0→1→2 各推进一次；旧实现是恒 0.5px/帧的对称锯齿，抓不到这个形状。
        World w2 = underwaterWorld(200);
        Blooper b2 = new Blooper(96 * Fixed.PIXEL, 200);
        w2.enemies.add(b2);
        java.util.List<Integer> forceSeq = new java.util.ArrayList<>();
        java.util.List<Integer> segSeq = new java.util.ArrayList<>();
        for (int f = 0; f < 40; f++) {
            forceSeq.add(b2.moveForce());
            segSeq.add(b2.timer());
            w2.step(Input.NONE);
        }
        Asserts.that("上浮段出现过力 2（asm:9538 cmp #$02）",
                forceSeq.contains(2), "力序列=" + forceSeq);
        Asserts.that("段号按 0→1→2 单向推进（asm:9540/9552 只有 inc）",
                segSeq.get(0) == 0 && segSeq.contains(1) && segSeq.contains(2)
                        && !increasesMoreThanOnce(segSeq), "段序列=" + segSeq);
        Asserts.that("进段 2 后力回 0（asm:9550 减到 0 才 inc）",
                b2.timer() == 2 && b2.moveForce() == 0,
                "段=" + b2.timer() + " 力=" + b2.moveForce());

        // ---- ③ 横向速度恒等于纵向力（asm:9534-9537 一个 sta 写两处）----
        // 这是「窜上来时斜着走、下沉时戳在原地不动」的出处，旧实现的恒速横移给不出来。
        //
        // 这里断的是<b>实际横移量</b>，期望值按 asm:9496-9516 的规则独立算出来
        // （{@code MovingDir==1 ? +force : -force}），不是拿 {@code vx()} 自比：
        // 只查 vx() 的话，step() 里把横移落地写错方向根本测不到
        // ——本次变异检验就是这样漏掉一例（把 step 的判定改成「非左即右」，
        // 全部断言仍绿，因为没人看 x 的真实增量）。
        World w3 = underwaterWorld(200);
        Blooper b3 = new Blooper(96 * Fixed.PIXEL, 200);
        w3.enemies.add(b3);
        boolean forceMatched = true;
        boolean landingMatched = true;
        int badDelta = 0;
        int badExpected = 0;
        for (int f = 0; f < 120; f++) {
            int xBefore = Fixed.px(b3.x());
            w3.step(Input.NONE);
            if (Math.abs(b3.vx()) != b3.moveForce() * Fixed.PIXEL) {
                forceMatched = false;
                break;
            }
            int expected = (b3.movingDir() == Enemy.MOVING_RIGHT
                    ? b3.moveForce() : -b3.moveForce());
            if (Fixed.px(b3.x()) - xBefore != expected) {
                landingMatched = false;
                badDelta = Fixed.px(b3.x()) - xBefore;
                badExpected = expected;
                break;
            }
        }
        Asserts.that("横移量恒等于纵向力（|vx| == force，asm:9534-9537）", forceMatched,
                "某帧 |vx|=" + Math.abs(b3.vx()) + " 力=" + b3.moveForce());
        Asserts.that("横移按 asm 规则真的落到坐标上（Δx == ±force）", landingMatched,
                "f 段 Δx=" + badDelta + " 期望=" + badExpected
                        + " 朝向=" + b3.movingDir() + " 力=" + b3.moveForce());
        Asserts.that("段 2 下沉时横向停住（力归 0 → vx 0）",
                b3.timer() == 2 && b3.vx() == 0, "段=" + b3.timer() + " vx=" + b3.vx());

        // ---- ④ 段 2 每 2 帧下移 1px（asm:9561-9565 lsr / bcs）----
        World w4 = underwaterWorld(200);
        Blooper b4 = new Blooper(96 * Fixed.PIXEL, 200);
        w4.enemies.add(b4);
        int sunkFrames = 0;
        int movedFrames = 0;
        int prevY = Fixed.px(b4.y());
        int sinkStartPx = -1;
        for (int f = 0; f < 200; f++) {
            w4.step(Input.NONE);
            if (b4.timer() != 2) {
                prevY = Fixed.px(b4.y());
                continue;
            }
            if (sinkStartPx < 0) {
                sinkStartPx = prevY;
            }
            sunkFrames++;
            if (Fixed.px(b4.y()) > prevY) {
                movedFrames++;
            }
            prevY = Fixed.px(b4.y());
        }
        Asserts.that("段 2 确实在往下沉", sunkFrames > 20 && movedFrames > 5,
                "段2帧数=" + sunkFrames + " 下移帧数=" + movedFrames);
        Asserts.that("下沉是隔帧而非逐帧（每 2 帧 1px）",
                movedFrames * 2 <= sunkFrames + 2,
                "下移 " + movedFrames + " 帧 / 段2 " + sunkFrames + " 帧，太快");
        // 玩家在水下（屏幕下方，y 更大）时，原版 bcc Floatdown 会一路沉下去，
        // 不会自作主张地「往复」。旧实现把它做成了对称往复，这条专门拦住。
        Asserts.that("玩家在下方 → 持续下沉不回头（asm:9571 bcc Floatdown）",
                Fixed.px(b4.y()) > sinkStartPx + 20,
                "只沉了 " + (Fixed.px(b4.y()) - sinkStartPx) + "px，疑似自造往复");

        // ---- ⑤ 玩家在上方时计数器归零、重新开始上浮（asm:9574-9576）----
        World w5 = underwaterWorld(200);
        Blooper b5 = new Blooper(96 * Fixed.PIXEL, 200);
        w5.enemies.add(b5);
        for (int f = 0; f < 60 && b5.timer() != 2; f++) {
            w5.step(Input.NONE);
        }
        Asserts.that("先确实进了段 2", b5.timer() == 2, "段=" + b5.timer());
        w5.player.y = Fixed.of(Fixed.px(b5.y()) - 4, 0);   // 玩家抬到乌贼之上
        int backToUp = 0;
        for (int f = 0; f < 80; f++) {
            w5.step(Input.NONE);
            if (b5.timer() == 0) {
                backToUp = f + 1;
                break;
            }
        }
        Asserts.that("乌贼沉到玩家之上后回到段 0（不是永远沉底）", backToUp > 0,
                "跑 80 帧仍未归零");
        for (int f = 0; f < 20; f++) {
            w5.step(Input.NONE);
        }
        Asserts.that("回到段 0 后重新开始上浮（力再次非 0）",
                Fixed.px(b5.y()) < 200, "y=" + Fixed.px(b5.y()));

        // ---- ⑥ 顶到状态栏下沿就不更新纵坐标（asm:9494-9495 cmp #$20 / bcc SwimX）----
        // 基准写成字面量 0x20，<b>不用 Blooper.TOP_CLAMP_PX</b>：拿实现常量当基准，
        // 把常量改成 0 断言会跟着一起放宽，等于没测（变异检验里 M17 就是这样漏掉的）。
        World w6 = underwaterWorld(40);
        Blooper b6 = new Blooper(96 * Fixed.PIXEL, 40);
        w6.enemies.add(b6);
        int minY = Fixed.px(b6.y());
        for (int f = 0; f < 120; f++) {
            w6.step(Input.NONE);
            minY = Math.min(minY, Fixed.px(b6.y()));
        }
        // 出生 y=40、一个上浮周期 32px（asm:9531-9555 的 8×1+8×2+8×1），
        // 不加钳位本应冲到 40-32=8 < $20，所以这条断言是真的在拦东西。
        Asserts.that("出生位置确实可能顶到钳位线（否则本条测不到分支）",
                40 - 32 < 0x20, "越线余量不足");
        Asserts.that("上浮不越过状态栏下沿 $20（asm:9494 的字面量）",
                minY >= 0x20, "最小 y=" + minY);
        Asserts.that("确实被钳住过（不是离得远所以没碰线）", minY <= 0x20 + 1,
                "最小 y=" + minY + "，从未接近 $20，钳位分支没跑到");

        // ---- ⑦ 朝向：只有伪随机掩码命中才重算（asm:9471-9476）----
        // 偶数槽比坐标（asm:9482-9485），奇数槽抄玩家（asm:9479-9481）。
        //
        // 命中与否<b>只能在这一帧跑完之后读 LSFR</b>：{@code stepPseudoRandom()} 在
        // {@code stepEnemies()} 之前（World.java:1147 与 1191），敌人看到的是移位<b>后</b>
        // 的值；在本帧开头读会早一帧，把命中判成未命中。同理玩家坐标要取跑完之后的
        // （{@code stepPlayer} 也在敌人之前），而乌贼自己的 x 取跑之前的
        // （{@code MoveBloober} 先定朝向、后横移）。
        World w7 = underwaterWorld(120);
        Blooper evenB = new Blooper(60 * Fixed.PIXEL, 120);    // 槽 0
        Blooper oddB = new Blooper(140 * Fixed.PIXEL, 120);    // 槽 1
        w7.enemies.add(evenB);
        w7.enemies.add(oddB);
        int evenRetargets = 0;
        int heldFrames = 0;
        int maxHoldStreak = 0;
        int holdStreak = 0;
        w7.player.movingDir = Enemy.MOVING_RIGHT;
        for (int f = 0; f < 400; f++) {
            int evenXBefore = Fixed.px(evenB.x());             // retarget 用的就是跑前的 x
            int evenBefore = evenB.movingDir();
            int oddBefore = oddB.movingDir();
            w7.step(Input.NONE);
            boolean evenHit = (w7.pseudoRandomByte(1) & Blooper.BITMASK_NORMAL) == 0;
            boolean oddHit = (w7.pseudoRandomByte(2) & Blooper.BITMASK_NORMAL) == 0;
            // asm:9482-9485：差值非负（敌人在玩家右侧）保持默认左，为负才 dey 成右。
            if (evenHit) {
                int want = evenXBefore - Fixed.px(w7.player.x) >= 0
                        ? Enemy.MOVING_LEFT : Enemy.MOVING_RIGHT;
                Asserts.eq("命中帧偶数槽按坐标差定朝向（asm:9482-9485）",
                        evenB.movingDir(), want);
                evenRetargets++;
            } else if (evenB.movingDir() != evenBefore) {
                Asserts.that("未命中帧不许改朝向（asm:9476 bne）", false,
                        "f=" + f + " LSFR=" + Integer.toHexString(w7.pseudoRandomByte(1)));
            }
            // asm:9479-9481：奇数槽抄 Player_MovingDir。
            if (oddHit) {
                Asserts.eq("命中帧奇数槽抄玩家朝向（asm:9479-9481）",
                        oddB.movingDir(), w7.player.movingDir);
            } else if (oddB.movingDir() != oddBefore) {
                Asserts.that("奇数槽未命中时也不许改朝向", false, "f=" + f);
            }
            holdStreak = oddHit ? 0 : holdStreak + 1;
            maxHoldStreak = Math.max(maxHoldStreak, holdStreak);
            if (!oddHit) {
                heldFrames++;
            }
        }
        Asserts.that("确实跑到了未命中的帧（否则掩码形同虚设）", heldFrames > 20,
                "heldFrames=" + heldFrames);
        Asserts.that("确实跑到了命中的帧（否则重算分支从没执行过）", evenRetargets > 0,
                "400 帧内一次都没重算");
        Asserts.that("朝向不是每帧都重算（原版约 1/64 概率）", evenRetargets < 400 / 8,
                "重算 " + evenRetargets + " 次 / 400 帧，太频繁");
        Asserts.that("存在较长的同向段", maxHoldStreak >= 16, "最长同向段=" + maxHoldStreak);

        // ---- ⑧ 奇数槽抄到 0 时按朝左处理（asm:9497 dey / bne LeftSwim 只认 1 为右）----
        //
        // 必须等<b>力非 0 的那些命中帧</b>再判，且判的是<b>实际 Δx</b>：
        // 力为 0 时「Δx <= 0」「vx() <= 0」都恒真，方向判定写反也测不出
        // （变异检验里 M9「落地改成非左即右」、M11「vx() 改成非左即右」就是这样漏掉的）。
        // 原版 dey/bne 只把 1 当右，0 与 2 都落 LeftSwim，故 dir==0 的帧应朝左移。
        World w8 = underwaterWorld(120);
        Blooper odd0 = new Blooper(140 * Fixed.PIXEL, 120);
        w8.enemies.add(new Blooper(60 * Fixed.PIXEL, 120));    // 占槽 0
        w8.enemies.add(odd0);                                  // 槽 1 → 抄玩家
        w8.player.movingDir = 0;
        int zeroDirForceFrames = 0;    // dir==0 且力非 0 的帧数
        int wrongSignFrames = 0;       // 这些帧里没朝左走的
        boolean sawZeroCopy = false;
        for (int f = 0; f < 600; f++) {
            int xBefore = Fixed.px(odd0.x());
            w8.step(Input.NONE);
            if ((w8.pseudoRandomByte(2) & Blooper.BITMASK_NORMAL) == 0) {
                Asserts.eq("抄到 0 时朝向存 0（不是被改写成 2）", odd0.movingDir(), 0);
                sawZeroCopy = true;
            }
            if (odd0.movingDir() == 0 && odd0.moveForce() != 0) {
                zeroDirForceFrames++;
                if (Fixed.px(odd0.x()) - xBefore >= 0) {
                    wrongSignFrames++;
                }
            }
        }
        Asserts.that("命中过奇数槽抄 0 的帧", sawZeroCopy, "600 帧内掩码从未命中");
        Asserts.that("抄到 0 之后有力非 0 的帧可判方向（否则本条空转）",
                zeroDirForceFrames > 3, "可判帧=" + zeroDirForceFrames);
        Asserts.that("dir==0 真的朝左走位（asm:9497 dey 后非 1 即左）",
                wrongSignFrames == 0, zeroDirForceFrames + " 个可判帧里 "
                        + wrongSignFrames + " 帧没朝左，被当成了朝右");

        // 踩死即消失 + 音效区分（asm:11444 踩踏统一 Sfx_EnemyStomp）。
        probe.stomp(w1);
        Asserts.that("被踩后不再是存活态", !probe.alive(), "alive=true");
        Asserts.that("被踩后判定为已消灭", probe.defeated(), "defeated=false");
    }

    /** 段序列是否「多次跳回」——用于拦住状态机被写成来回抖的实现。 */
    private static boolean increasesMoreThanOnce(java.util.List<Integer> segs) {
        int jumps = 0;
        for (int i = 1; i < segs.size(); i++) {
            if (segs.get(i) > segs.get(i - 1)) {
                jumps++;
            }
        }
        return jumps > 2;
    }

    /**
     * 只放乌贼、不带生成器的空世界，并把玩家摆在指定纵向位置。
     *
     * <p>不复用 {@link #podobooWorld()} 的默认站位：乌贼段 2 的「继续沉还是归零」直接
     * 比玩家纵坐标（asm:9568-9573），而本作的玩家会受重力一路落到地面，站位就成了
     * 随帧数变化的量——测出来的行为取决于跑了多少帧，不是乌贼自己的行为。
     * 所以这里连同 {@link #pinPlayerY} 一起用，把玩家钉死。
     */
    private static World underwaterWorld(int playerPy) {
        World w = podobooWorld();
        pinPlayerY(w, playerPy);
        return w;
    }

    /** 把玩家钉在指定屏幕纵坐标（水下关不做纵向滚动，世界 y 即屏幕 y）。 */
    private static void pinPlayerY(World w, int py) {
        w.player.y = Fixed.of(py, 0);
        w.player.vy = 0;
        w.player.vyFraction = 0;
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

    /**
     * 青鱼（CheepCheep $0a/$0b/$14）。
     *
     * <p>锁三件在 asm 里查得到的事：游泳形态恒定左移且只有在出生点 ±15px 之间往复；
     * 判定盒是 {@code BoundBoxCtrl $09} 的 (3,14)-(13,20)、<b>不是</b> 10×16；
     * 飞鱼从画面下沿下方以 −5px/帧起跳、按 0x0d/帧的小数累加器逐级减速。
     */
    private static void cheepCheep() {
        System.out.println("[Enemy] 青鱼（CheepCheep $0a/$0b/$14）");

        Asserts.eq("灰青鱼=$0a", new CheepCheep(0, 100, CheepCheep.Kind.GREY).id(), 0x0a);
        Asserts.eq("红青鱼=$0b", new CheepCheep(0, 100, CheepCheep.Kind.RED).id(), 0x0b);

        World w = podobooWorld();
        CheepCheep grey = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.GREY, 0);
        Asserts.eq("判定盒宽=10（$09 的 $03…$0d）", grey.boxWidth(), 10);
        Asserts.eq("判定盒高=6（$09 的 $0e…$14）", grey.boxHeight(), 6);
        Asserts.that("可被踩死", grey.stompable(), "stompable=false");
        Asserts.that("不免疫火球", !grey.fireballProof(), "fireballProof=true");

        // 游泳形态：灰青鱼 0.25px/帧，8 帧退 2px；红青鱼 0.5px/帧。
        w.enemies.add(grey);
        int x0 = Fixed.px(grey.x());
        for (int f = 0; f < 8; f++) {
            grey.step(w);
        }
        Asserts.eq("灰青鱼 8 帧左移 2px", Fixed.px(grey.x()), x0 - 2);
        Asserts.that("灰青鱼横速为负", grey.vx() < 0, "vx=" + grey.vx());

        CheepCheep red = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.RED, 0);
        w.enemies.add(red);
        int rx0 = Fixed.px(red.x());
        for (int f = 0; f < 8; f++) {
            red.step(w);
        }
        Asserts.eq("红青鱼 8 帧左移 4px", Fixed.px(red.x()), rx0 - 4);

        // 槽位 0/1（asm:9620）不摆动，第 3 条起才上下浮动，且幅度不超过 15px。
        CheepCheep still = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.GREY, 0);
        World w2 = podobooWorld();
        w2.enemies.add(still);                      // 列表首位 = 槽位 0
        int sy0 = Fixed.px(still.y());
        for (int f = 0; f < 200; f++) {
            still.step(w2);
        }
        Asserts.eq("槽位 0 不摆动", Fixed.px(still.y()), sy0);

        World w3 = podobooWorld();
        w3.enemies.add(new CheepCheep(0, 100, CheepCheep.Kind.GREY, 0));   // 占位槽 0
        w3.enemies.add(new CheepCheep(0, 100, CheepCheep.Kind.GREY, 0));   // 占位槽 1
        CheepCheep bob = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.GREY, 0);
        w3.enemies.add(bob);                        // 槽位 2 → 会摆动
        int by0 = Fixed.px(bob.y());
        int minD = 0;
        int maxD = 0;
        for (int f = 0; f < 400; f++) {
            bob.step(w3);
            minD = Math.min(minD, Fixed.px(bob.y()) - by0);
            maxD = Math.max(maxD, Fixed.px(bob.y()) - by0);
        }
        Asserts.that("槽位 2 会上下摆动", minD < 0 && maxD > 0, "min=" + minD + " max=" + maxD);
        Asserts.that("摆动幅度不超过 15px", minD >= -16 && maxD <= 16,
                "min=" + minD + " max=" + maxD);

        // 飞鱼：从 y=$f8（画面下沿之下）起跳，垂直速度 −5px/帧，重力 0x0d/帧。
        CheepCheep fly = new CheepCheep(0, CheepCheep.FLY_SPAWN_Y, 0);
        Asserts.eq("飞鱼初始 y=248", Fixed.px(fly.y()), CheepCheep.FLY_SPAWN_Y);
        Asserts.eq("飞鱼初始 vy=-5px/帧", fly.vy(), -5 * Fixed.PIXEL);
        World w4 = podobooWorld();
        for (int f = 0; f < 20; f++) {
            fly.step(w4);
        }
        // 20 帧里小数累加器 overflow 一次 → 速度升到 −4px/帧。
        Asserts.eq("飞鱼 20 帧后 vy=-4px/帧", fly.vy(), -4 * Fixed.PIXEL);
        Asserts.that("飞鱼已升到画面内（y<240）", Fixed.px(fly.y()) < 240,
                "y=" + Fixed.px(fly.y()));

        // 生成器：槽位满（≥3 个敌人在列表里）时不再投放。
        World w5 = podobooWorld();
        for (int i = 0; i < CheepCheep.FLY_MAX_ONSCREEN; i++) {
            w5.enemies.add(new CheepCheep(0, 100, CheepCheep.Kind.GREY));
        }
        Asserts.that("槽位满了飞鱼不再投放", CheepCheep.flying(w5) == null, "返回了非 null");

        // 踩踏与击杀。
        CheepCheep stomped = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.GREY);
        stomped.stomp(w);
        Asserts.that("被踩后消失", !stomped.alive(), "alive=true");

        CheepCheep killed = new CheepCheep(96 * Fixed.PIXEL, 100, CheepCheep.Kind.RED);
        killed.kill(w);
        Asserts.that("被火球击碎后消失", !killed.alive(), "alive=true");
    }

    /**
     * 大升降台（{@code $26} LargeLiftUp / {@code $27} LargeLiftDown）。
     *
     * <p>它是**敌人对象**（asm:9166-9167 都指向 {@code MoveLargeLiftPlat}），本作放在
     * {@code enemies} 里走对象流、占 {@code MAX_SLOTS} 槽位。这段行为几乎没有原始测试，
     * 于是漏过一个只有真玩才暴露的 bug：**站在台上按 A 跳不起来**。
     *
     * <p>根因：跳跃判定读的是 {@code Player_State} 而不是 {@code phys}
     * （{@code Player.java:497} {@code if (playerState != STATE_GROUND) return}），
     * 而平台不是瓦片、{@code checkFeet} 永远不会为它调 {@code land()}，所以玩家在台上
     * 时状态一直停在 {@code STATE_FALL}；只写 {@code phys = GROUND} 不足以让 A 键生效。
     * 修法是 {@link World#stepPlatformStand()} 里同时置 {@code playerState = STATE_GROUND}。
     */
    /**
     * 起跳必须发 SOUND 事件，且按形态分档（小 {@code smalljump} / 大 {@code bigjump}）。
     *
     * <p>这是「玩家跳没有声音」的回归闸门。原版在 {@code PJumpSnd}（asm:6135-6139）
     * 按 {@code PlayerSize} 选音效写方波1 队列；本作 {@code Player} 只算物理、不碰音频，
     * 所以事件由 {@code World} 读 {@link Player#jumpedThisFrame} 发出。
     * 早先这里两端都没接，跳跃完全没有声音，而自测里也没有任何一条断言覆盖它。
     */
    private static void jumpSound() {
        System.out.println("[Player] 跳跃音效事件（asm:6135 PJumpSnd）");

        Asserts.that("小形态起跳发 smalljump",
                "smalljump".equals(jumpSfxDetail(Player.Form.SMALL)),
                "实际发出：" + jumpSfxDetail(Player.Form.SMALL));
        Asserts.that("大形态起跳发 bigjump",
                "bigjump".equals(jumpSfxDetail(Player.Form.BIG)),
                "实际发出：" + jumpSfxDetail(Player.Form.BIG));

        // 反向：不按跳的那一帧不能凭空出 jump 声（防「每帧都发」）。
        World w = new World(LevelLoader.load(1, 1));
        w.skipEntranceFrame();
        Input none = new Input(false, false, false, false, false, false);
        for (int f = 0; f < 5; f++) {
            w.player.life = Player.Life.ALIVE;
            w.step(none);
        }
        w.events.clear();
        w.player.life = Player.Life.ALIVE;
        w.step(none);
        Asserts.that("站着不动不发跳跃音效",
                !"smalljump".equals(jumpSfxDetailIn(w)) && !"bigjump".equals(jumpSfxDetailIn(w)),
                "没按跳也发了 jump 声");

        // 反向：落地那一段也不能重复发（起跳是一次性边沿）。
        World w2 = new World(LevelLoader.load(1, 1));
        w2.skipEntranceFrame();
        for (int f = 0; f < 5; f++) {
            w2.player.life = Player.Life.ALIVE;
            w2.step(none);
        }
        Input jump = new Input(false, false, false, false, false, true);
        w2.player.life = Player.Life.ALIVE;
        w2.step(jump);
        w2.events.clear();
        // 按住 A 持续 30 帧，不该再发第二次起跳音效
        boolean again = false;
        for (int f = 0; f < 30; f++) {
            w2.player.life = Player.Life.ALIVE;
            w2.step(jump);
            if ("smalljump".equals(jumpSfxDetailIn(w2)) || "bigjump".equals(jumpSfxDetailIn(w2))) {
                again = true;
            }
            w2.events.clear();
        }
        Asserts.that("按住 A 不会重复发跳跃音效", !again, "空中又发了一次 jump 声");
    }

    /** 让指定形态的玩家在 1-1 起跳一帧，返回该帧发出的 jump 音效名（没有则 null）。 */
    private static String jumpSfxDetail(Player.Form form) {
        World w = new World(LevelLoader.load(1, 1));
        w.skipEntranceFrame();
        w.player.form = form;
        Input none = new Input(false, false, false, false, false, false);
        for (int f = 0; f < 5; f++) {
            w.player.life = Player.Life.ALIVE;
            w.step(none);
        }
        w.events.clear();
        Input jump = new Input(false, false, false, false, false, true);
        w.player.life = Player.Life.ALIVE;
        w.step(jump);
        return jumpSfxDetailIn(w);
    }

    /** 从 {@code w.events} 里挑出 jump 音效名。 */
    private static String jumpSfxDetailIn(World w) {
        for (World.Event e : w.events) {
            if (e.type == World.Event.Type.SOUND && e.detail.endsWith("jump")) {
                return e.detail;
            }
        }
        return null;
    }

    private static void platform() {
        System.out.println("[Enemy] 大升降台（$26/$27 LargeLift）");

        // ① 对象号与战斗属性：$26 上行 / $27 下行，不伤人、踩不得。
        Platform up = new Platform(0, 100, true);
        Platform down = new Platform(0, 100, false);
        Asserts.eq("$26 上行台的 id", up.id(), EnemySpawner.LARGE_LIFT_UP);
        Asserts.eq("$27 下行台的 id", down.id(), EnemySpawner.LARGE_LIFT_DOWN);
        Asserts.that("台子踩不得（踩上去是站住，不是压扁）", !up.stompable(), "stompable=true");
        Asserts.that("台子不伤人（overlapsPlayer 恒 false）",
                !up.overlapsPlayer(0, 0, 16, 32), "返回了 true");

        // ② 竖直移动照 asm:10983-10994：dummy 进位决定本帧是否多走 1px，
        //    Y 是 8 位存回，所以 mod 256 回绕——台子永远在屏内循环，不会「飞走不回来」。
        World w = podobooWorld();
        Platform lift = new Platform(0x08 * Fixed.PIXEL, 200, true);
        w.enemies.clear();
        w.enemies.add(lift);
        int y0 = lift.topY();
        for (int f = 0; f < 16; f++) {
            lift.step(w);
        }
        // 上行台 16 帧净走 15px（MoveForce=$10 的进位每 16 帧才补 1px）。
        Asserts.eq("上行台 16 帧净减 15px（$10 进位）", y0 - lift.topY(), 15);

        // 一口气跑 300 帧：Y 必须始终落在 0..255 且真的回绕过（不能是单向增长）。
        int minY = 999;
        int maxY = -1;
        boolean wrapped = false;
        int prevY = lift.topY();
        for (int f = 0; f < 300; f++) {
            lift.step(w);
            int y = lift.topY();
            if (y < 0 || y > 255) {
                wrapped = false;
                break;
            }
            if (prevY < 128 && y > 128) {
                wrapped = true;                 // 升出屏顶（0 再减 1 → 8 位回绕到 255）
            }
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            prevY = y;
        }
        Asserts.that("台子 Y 始终落在 0..255（8 位 sta 的后果）",
                minY >= 0 && maxY <= 255, "minY=" + minY + " maxY=" + maxY);
        Asserts.that("台子升出屏顶后从底部回绕（不会飞走不回来）", wrapped, "300 帧内没回绕");

        // ②-bis 上行台的逐帧进位明细：$10 的进位 16 帧才来一次，所以 16 帧里
        //        恰好 1 帧走 0px、15 帧走 -1px（asm:10986-10994 的 adc 只有一个 C）。
        World wu = podobooWorld();
        Platform upDetail = new Platform(0x08 * Fixed.PIXEL, 200, true);
        wu.enemies.clear();
        wu.enemies.add(upDetail);
        int upZero = 0;
        int upMinusOne = 0;
        int upPrev = upDetail.topY();
        for (int f = 0; f < 16; f++) {
            upDetail.step(wu);
            int dy = upDetail.topY() - upPrev;
            if (dy == 0) {
                upZero++;
            } else if (dy == -1) {
                upMinusOne++;
            }
            upPrev = upDetail.topY();
        }
        Asserts.eq("上行台 16 帧里 1 帧走 0px（$10 第 16 帧才进位）", upZero, 1);
        Asserts.eq("上行台 16 帧里 15 帧走 -1px", upMinusOne, 15);

        // ②-ter 下行台 $27 的对拍：初值 MoveForce=$f0 / YSpeed=$00（asm:8966-8969），
        //       与上行台是两组不同的字节，必须各自成立——$f0 首帧就不进位，
        //       所以「1 帧 0px」出现在第 1 帧而不是第 16 帧，净效果是 +15px/16 帧。
        World wd = podobooWorld();
        Platform downDetail = new Platform(0x08 * Fixed.PIXEL, 100, false);
        wd.enemies.clear();
        wd.enemies.add(downDetail);
        int dY0 = downDetail.topY();
        int downZero = 0;
        int downPlusOne = 0;
        int firstDelta = -999;
        int dPrev = downDetail.topY();
        for (int f = 0; f < 16; f++) {
            downDetail.step(wd);
            int dy = downDetail.topY() - dPrev;
            if (firstDelta == -999) {
                firstDelta = dy;
            }
            if (dy == 0) {
                downZero++;
            } else if (dy == 1) {
                downPlusOne++;
            }
            dPrev = downDetail.topY();
        }
        Asserts.eq("下行台 16 帧净增 15px（$f0 进位）", downDetail.topY() - dY0, 15);
        Asserts.eq("下行台第 1 帧走 0px（$f0 首帧不进位，与上行台的 $10 相位相反）",
                firstDelta, 0);
        Asserts.eq("下行台 16 帧里 1 帧走 0px", downZero, 1);
        Asserts.eq("下行台 16 帧里 15 帧走 +1px", downPlusOne, 15);

        // 下行台从屏底回绕到屏顶：asm:10986 的 sta 只有 8 位，255 + 1 → 0，
        // 所以下降台同样永不停止，1-2 那两块 $27 不会掉出屏底就消失。
        Platform downWrap = new Platform(0x08 * Fixed.PIXEL, 0xf8, false);
        wd.enemies.clear();
        wd.enemies.add(downWrap);
        boolean downWrapped = false;
        int dLast = downWrap.topY();
        for (int f = 0; f < 64; f++) {
            downWrap.step(wd);
            int y = downWrap.topY();
            if (y < 0 || y > 255) {
                break;
            }
            if (dLast > 128 && y < 128) {
                downWrapped = true;                 // 降到屏底再从顶部回来
            }
            dLast = y;
        }
        Asserts.that("下行台降到屏底后从顶部回绕（不会掉出屏幕就不回来）",
                downWrapped, "64 帧内没回绕");

        // ②-quater 碰撞：站上 $27 后被带着**下行**（asm:10976-10977 ChkYPCollision →
        //           asm:10742 PositionPlayerOnVPlat），脚底每帧贴住台面不脱离。
        World wr = podobooWorld();
        wr.enemies.clear();
        Platform rideDown = new Platform(Fixed.of(128, 0), 100, false);
        wr.enemies.add(rideDown);
        wr.player.y = 0;
        int rideH = wr.player.boxBottom();
        wr.player.x = Fixed.of(136, 0);
        wr.player.y = Fixed.of(rideDown.topY() - rideH, 0);
        wr.player.vy = 0;
        wr.player.vyFraction = 0;
        wr.player.phys = Player.Phys.FALL;
        int rideStartY = wr.player.boxBottom();
        int maxGap = 0;
        for (int f = 0; f < 60; f++) {
            wr.player.life = Player.Life.ALIVE;
            wr.step(Input.NONE);
            maxGap = Math.max(maxGap, Math.abs(wr.player.boxBottom() - rideDown.topY()));
        }
        Asserts.that("站在下行台上脚底始终贴住台面（容差 2px）", maxGap <= 2,
                "最大缝隙=" + maxGap);
        Asserts.that("下行台把玩家带着往下走（不是原地不动）",
                wr.player.boxBottom() > rideStartY + 40,
                "脚底 " + rideStartY + " -> " + wr.player.boxBottom());

        // ③ timerControl 非零时整帧冻结（asm:10984 `bne ExLiftP`）。
        World wf = podobooWorld();
        Platform frozen = new Platform(0x08 * Fixed.PIXEL, 150, true);
        wf.enemies.clear();
        wf.enemies.add(frozen);
        wf.timerControl = 1;
        int beforeFreeze = frozen.topY();
        for (int f = 0; f < 20; f++) {
            frozen.step(wf);
        }
        Asserts.eq("timerControl!=0 时台子冻结", frozen.topY(), beforeFreeze);
        wf.timerControl = 0;

        // ④ 玩家能站上台面：脚底对齐台面、进入地面态（单向吸附）。
        World ws = podobooWorld();
        ws.enemies.clear();
        Platform stand = new Platform(Fixed.of(128, 0), 150, true);   // 第 8 列的台面
        ws.enemies.add(stand);
        ws.player.y = 0;
        int playerH = ws.player.boxBottom();
        ws.player.x = Fixed.of(136, 0);
        // 脚底摆到台面上方 4px、正在下落
        ws.player.y = Fixed.of(stand.topY() - 4 - playerH, 0);
        ws.player.vy = 1;
        ws.player.vyFraction = 0;
        ws.player.phys = Player.Phys.FALL;
        for (int f = 0; f < 30; f++) {
            ws.player.life = Player.Life.ALIVE;
            ws.step(Input.NONE);
        }
        Asserts.that("玩家脚底贴住台面（容差 2px）",
                Math.abs(ws.player.boxBottom() - stand.topY()) <= 2,
                "脚底=" + ws.player.boxBottom() + " 台面=" + stand.topY());
        Asserts.eq("站台后进入地面态 Player_State", ws.player.playerState, Player.STATE_GROUND);

        // ⑤ **站在台上按 A 必须能跳**（这个 bug 的回归闸门）。
        //    判定不能只看 y 变小——上行台本身就在带人上升，会掩盖「根本没起跳」。
        //    必须看 vy<0 与状态切到跳跃态。
        Input jumpIn = new Input(false, false, false, false, false, true);
        ws.player.life = Player.Life.ALIVE;
        int vyBefore = ws.player.vy;
        ws.step(jumpIn);
        Asserts.eq("台上起跳前 vy=0", vyBefore, 0);
        Asserts.that("台上按 A 真的起跳（vy<0）", ws.player.vy < 0,
                "vy=" + ws.player.vy + "（0 说明玩家物理段把起跳拦掉了）");
        Asserts.eq("台上起跳切到跳跃态 Player_State", ws.player.playerState, Player.STATE_JUMP);

        // 持跳数帧后脚底应真的离开台面（不是被平台一直顶着往上走）。
        boolean separated = false;
        for (int f = 0; f < 8; f++) {
            ws.player.life = Player.Life.ALIVE;
            ws.step(jumpIn);
            if (ws.player.boxBottom() < stand.topY() - 3) {
                separated = true;
            }
        }
        Asserts.that("持跳后脚底离开台面（真跳起来而不是被顶着）", separated,
                "脚底=" + ws.player.boxBottom() + " 台面=" + stand.topY());

        // ⑥ 走出台面边缘必须正常下落（不能被 STATE_GROUND 粘在台上）。
        World ww = podobooWorld();
        ww.enemies.clear();
        Platform edge = new Platform(0x08 * Fixed.PIXEL, 150, true);
        ww.enemies.add(edge);
        ww.player.y = 0;
        int h2 = ww.player.boxBottom();
        ww.player.x = Fixed.of(0x08 * 16 - 4, 0);
        ww.player.y = Fixed.of(edge.topY() - h2, 0);
        ww.player.vy = 0;
        ww.player.phys = Player.Phys.FALL;
        for (int f = 0; f < 10; f++) {
            ww.player.life = Player.Life.ALIVE;
            ww.step(Input.NONE);
        }
        Input walkRight = new Input(false, true, false, false, false, false);
        boolean fellOff = false;
        for (int f = 0; f < 120; f++) {
            ww.player.life = Player.Life.ALIVE;
            ww.step(walkRight);
            if (ww.player.boxBottom() > edge.topY() + 8) {
                fellOff = true;
                break;
            }
        }
        Asserts.that("走出台面边缘后正常下落（没被地面态粘住）", fellOff,
                "脚底=" + ww.player.boxBottom() + " 台面=" + edge.topY());

        // ⑦ 出屏回收（asm:11007 OffscreenBoundsCheck → EraseEnemyObject）。
        //    缺了它，出屏敌人永久占槽，对象流会彻底停摆——1-2 流末的 4 块台子就永远不投放。
        World we = podobooWorld();
        we.enemies.clear();
        int leftBound = we.camera.leftBound();
        Platform inside = new Platform((leftBound + 40) * Fixed.PIXEL, 100, true);
        Platform farLeft = new Platform((leftBound - 200) * Fixed.PIXEL, 100, true);
        Platform farRight = new Platform((leftBound + 400) * Fixed.PIXEL, 100, true);
        we.enemies.add(inside);
        we.enemies.add(farLeft);
        we.enemies.add(farRight);
        we.eraseOffscreenEnemies();
        Asserts.that("屏内台子保留", we.enemies.contains(inside), "被误擦");
        Asserts.that("太靠左的台子被擦掉（释放槽位）", !we.enemies.contains(farLeft), "没擦");
        Asserts.that("太靠右的台子被擦掉（释放槽位）", !we.enemies.contains(farRight), "没擦");

        // 飞青鱼是唯一整条豁免的（asm:11010-11011）。
        // 用同一个「屏外」判据做对照：同位置的游泳青鱼会被擦，飞鱼不会。
        World wc = podobooWorld();
        wc.enemies.clear();
        CheepCheep swim = new CheepCheep(Fixed.of(136, 0), 100, CheepCheep.Kind.GREY, 0);
        CheepCheep fly = CheepCheep.flying(wc);
        Asserts.that("飞青鱼能生成（对照组前提）", fly != null, "flying() 返回 null");
        if (fly != null) {
            Asserts.that("同屏外位置的游泳青鱼会被擦",
                    wc.shouldEraseOffscreen(swim, 0, 0, 72, 16), "游泳鱼没被擦");
            Asserts.that("飞青鱼出屏不擦（asm:11010 整条跳过）",
                    !wc.shouldEraseOffscreen(fly, 0, 0, 72, 16), "被误擦");
        }

        // ⑧ $25 竖向摆动台（asm:10897 YMovingPlatform → asm:7674/7678 MovePlatformDown/Up）：
        //    不是单向循环，而是围绕中心位（初始 Y + $40）靠重力来回摆。1-3 的 worldX=880 就是它。
        World w25 = podobooWorld();
        EnemySpawner.Spawn sp25 = new EnemySpawner.Spawn(0x25, 880, 0x60);
        Enemy e25 = World.createEnemy(sp25);
        Asserts.that("$25 能生成（1-3 worldX=880 有它，此前被 default->null 丢弃）",
                e25 instanceof Platform, "createEnemy 返回 " + e25);
        if (e25 instanceof Platform swing) {
            Asserts.eq("$25 的 id", swing.id(), EnemySpawner.Y_MOVING_PLATFORM);
            // 上面那台在 worldX=880、相机还在 0，World.step 会把它做出屏回收；
            // 运动测试另造一台放在屏内（x=200），只测摆动本身。
            Platform swingInView = new Platform(Fixed.of(200, 0), 0x60,
                    EnemySpawner.Y_MOVING_PLATFORM);
            w25.enemies.clear();
            w25.enemies.add(swingInView);
            int yStart = swingInView.topY();
            int lo = 9999;
            int hi = -1;
            int turnDown = -1;                  // 先升后降的转折帧
            int turnUp = -1;                     // 先降后升的转折帧
            int prev = yStart;
            int dir = 0;                         // +1 降(y 增) / -1 升(y 减)
            for (int f = 1; f <= 400; f++) {
                w25.player.life = Player.Life.ALIVE;
                w25.step(Input.NONE);
                int y = swingInView.topY();
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                int d = y - prev;
                if (d != 0) {
                    int nd = d > 0 ? 1 : -1;
                    if (dir != 0 && nd != dir) {
                        if (dir > 0 && turnDown < 0) {
                            turnDown = f;
                        }
                        if (dir < 0 && turnUp < 0) {
                            turnUp = f;
                        }
                    }
                    dir = nd;
                }
                prev = y;
            }
            Asserts.that("$25 围绕中心位来回摆（400 帧内先降后升，也先升后降）",
                    turnDown > 0 && turnUp > 0,
                    "turnDown=" + turnDown + " turnUp=" + turnUp + " range[" + lo + "," + hi + "]");
            // 中心位 = 初始Y + $40 = 96 + 64 = 160（asm:8922-8927）。
            int center = 0x60 + 0x40;
            Asserts.that("$25 摆动中心落在初始Y+$40 附近（±16px）",
                    Math.abs((lo + hi) / 2 - center) <= 16,
                    "实测中心=" + ((lo + hi) / 2) + " 期望≈" + center + " range[" + lo + "," + hi + "]");
            Asserts.that("$25 摆幅超过 32px（不是原地不动）", hi - lo >= 32, "摆幅=" + (hi - lo));
        }

        // ⑨ $28 横向往返台（asm:10928 XMovingPlatform + asm:9424 XMoveCntr_Platform /
        //    asm:9444 MoveWithXMCntrs）：1-3 的 1376/1504/2096 三台都是它。
        Enemy e28 = World.createEnemy(new EnemySpawner.Spawn(0x28, 1376, 0x80));
        Asserts.that("$28 能生成（1-3 三台，此前被 default->null 丢弃）",
                e28 instanceof Platform, "createEnemy 返回 " + e28);
        if (e28 instanceof Platform slide) {
            Asserts.eq("$28 的 id", slide.id(), EnemySpawner.X_MOVING_PLATFORM);
            // 1376 那台在相机 0 时屏外，World.step 会回收；运动测试用屏内一台。
            Platform slideInView = new Platform(Fixed.of(200, 0), 0x80,
                    EnemySpawner.X_MOVING_PLATFORM);
            World w28 = podobooWorld();
            w28.enemies.clear();
            w28.enemies.add(slideInView);
            int xs = Fixed.px(slideInView.x());
            int minX = xs;
            int maxX = xs;
            boolean rightOk = false;
            boolean leftOk = false;
            int prevX = xs;
            for (int f = 1; f <= 1200; f++) {
                w28.player.life = Player.Life.ALIVE;
                w28.step(Input.NONE);
                int x = Fixed.px(slideInView.x());
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                if (x > prevX) {
                    rightOk = true;
                }
                if (x < prevX) {
                    leftOk = true;
                }
                prevX = x;
            }
            Asserts.that("$28 确实会向右移", rightOk, "1200 帧内没向右");
            Asserts.that("$28 确实会向左移（不是单向跑出屏）", leftOk, "1200 帧内没向左");
            Asserts.that("$28 往返幅度过 32px", maxX - minX >= 32,
                    "range[" + minX + "," + maxX + "]");
            Asserts.that("$28 始终在初始点附近往返（没跑远）",
                    maxX - xs <= 128 && xs - minX <= 128,
                    "xs=" + xs + " range[" + minX + "," + maxX + "]");

            // 玩家站上 $28 后必须被水平带动（asm:10940 PositionPlayerOnHPlat）。
            World wst = podobooWorld();
            wst.enemies.clear();
            Platform ride = (Platform) World.createEnemy(new EnemySpawner.Spawn(0x28, 200, 100));
            wst.enemies.add(ride);
            wst.player.y = 0;
            int ph = wst.player.boxBottom();
            wst.player.x = Fixed.of(220, 0);
            wst.player.y = Fixed.of(ride.topY() - ph, 0);
            wst.player.vy = 0;
            wst.player.vyFraction = 0;
            wst.player.phys = Player.Phys.FALL;
            int pPrev = Fixed.px(wst.player.x);
            int pMin = pPrev;
            int pMax = pPrev;
            int carried = 0;
            int standFrames = 0;
            for (int f = 0; f < 600; f++) {
                wst.player.life = Player.Life.ALIVE;
                wst.step(Input.NONE);
                int px = Fixed.px(wst.player.x);
                if (Math.abs(wst.player.boxBottom() - ride.topY()) <= 2) {
                    standFrames++;
                    if (px != pPrev) {
                        carried++;
                    }
                }
                pMin = Math.min(pMin, px);
                pMax = Math.max(pMax, px);
                pPrev = px;
            }
            Asserts.that("玩家能站在 $28 台面上", standFrames > 500,
                    "站立帧=" + standFrames);
            Asserts.that("玩家被 $28 水平带动（不止上下吸附）", carried > 50,
                    "被搬动帧=" + carried + " 玩家x范围[" + pMin + "," + pMax + "]");
        }
    }

    /**
     * 疯狂子系统（{@code $14} 飞鱼 / {@code $17} 大炮弹或游泳青鱼 / {@code $18} 停止）。
     *
     * <p>行 13 的这三项不占对象流字节，走 {@code EnemyFrenzyQueue} 另开的通道，
     * 所以「何时入队、何时被消费、何时被取消」都得单独锁住。断言对着 asm：
     * 入队 asm:3608 {@code AreaFrenzy}、消费 asm:7873 {@code ChkEnemyFrenzy}、
     * {@code $14} 初始化 asm:8420 {@code InitFlyingCheepCheep}、
     * {@code $17} 陆地分支 asm:8741 {@code DoBulletBills}。
     */
    private static void frenzy() {
        System.out.println("[Enemy] 疯狂子系统（$14/$17/$18）");

        // ① 屏幕右缘还没压到调度列：不入队、不投放。
        //    相机在 0 时右缘是 255，所以调度列取 400（第 25 列）。
        World w0 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(400, EnemySpawner.FRENZY_FLYING_CHEEP)));
        w0.step(Input.NONE);
        Asserts.eq("右缘未到列时不入队", w0.frenzy().queue(), Frenzy.EMPTY);
        Asserts.eq("右缘未到列时不投放", w0.enemies.size(), 0);
        Asserts.eq("未越过的调度项仍然挂着", w0.level.frenzySchedule().size(), 1);

        // ② $14：右缘压线（右缘 == 列）当帧就投一条飞鱼，从画面下沿之外起跳。
        World w1 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_FLYING_CHEEP)));
        w1.step(Input.NONE);
        Asserts.eq("$14 压线当帧投放", flyingCount(w1), 1);
        CheepCheep fc = firstFlying(w1);
        Asserts.that("$14 投放的是飞鱼形态", fc != null, "场上没有飞鱼");
        if (fc != null) {
            Asserts.that("飞鱼从画面下沿之外进场（y≥240）", Fixed.px(fc.y()) >= 240,
                    "y=" + Fixed.px(fc.y()));
        }
        Asserts.that("$14 投放后回填 FrenzyEnemyTimer", w1.frenzy().timer() > 0,
                "timer=" + w1.frenzy().timer());
        Asserts.eq("消费后队列立即清空", w1.frenzy().queue(), Frenzy.EMPTY);

        // ③ 计时器未归零时再触发：原版是「白取一次」——队列被清掉但鱼不生成。
        //    这里直接驱动 Frenzy（不走 World 的 alreadyPresent 取消），才隔离得开计时器门控：
        //    若经 World，场上那条飞鱼会让第二条在入队时就被取消，看不出计时器有没有生效。
        World w2 = frenzyWorld(Level.Background.OVERWORLD, java.util.List.of());
        Frenzy f2 = new Frenzy(java.util.List.of(
                new Frenzy.Entry(300, EnemySpawner.FRENZY_FLYING_CHEEP),
                new Frenzy.Entry(301, EnemySpawner.FRENZY_FLYING_CHEEP)));
        f2.update(w2, 300);
        Asserts.that("右缘越过调度列即入队", f2.occupied(), "队列为空");
        Enemy first2 = f2.poll(w2);
        Asserts.that("$14 首投成功", first2 instanceof CheepCheep c2
                && c2.kind() == CheepCheep.Kind.FLYING, "first=" + first2);
        Asserts.that("首投后回填计时器", f2.timer() > 0, "timer=" + f2.timer());
        f2.update(w2, 301);
        Asserts.that("第二条照样入队", f2.occupied(), "队列为空");
        Enemy second2 = f2.poll(w2);
        Asserts.that("计时器未归零时白取一次（不投放）", second2 == null, "返回了 " + second2);
        Asserts.eq("白取一次后队列也清空", f2.queue(), Frenzy.EMPTY);

        // ④ $17（陆地）：投大炮弹，出生 X = 屏幕右缘 + 32（asm:8584 adc #$20）。
        World w3 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_BILL_OR_CHEEP)));
        w3.step(Input.NONE);
        BulletBill bill = firstBill(w3);
        Asserts.that("$17 陆地分支投出大炮弹", bill != null, "场上没有大炮弹");
        if (bill != null) {
            int bx = Fixed.px(bill.x());
            // 投放当帧它自己也走了一步（−1.5px/帧），所以留 2px 容差。
            Asserts.that("大炮弹出生在屏幕右缘外 32px", Math.abs(bx - (255 + 32)) <= 2,
                    "x=" + bx);
        }
        Asserts.eq("$17 投放后回填 32 帧节流", w3.frenzy().timer(), Frenzy.TIMER_17);

        // ⑤ $17（水下）：同一项投游泳青鱼，不是飞鱼。
        World w4 = frenzyWorld(Level.Background.UNDERWATER,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_BILL_OR_CHEEP)));
        w4.step(Input.NONE);
        Asserts.eq("$17 水下分支不投大炮弹", w4.enemies.size() - swimCount(w4), 0);
        Asserts.eq("$17 水下分支投游泳青鱼", swimCount(w4), 1);

        // ⑥ $18：清队收手，什么都不投。
        World w5 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_STOP)));
        w5.step(Input.NONE);
        Asserts.eq("$18 不投任何敌人", w5.enemies.size(), 0);
        Asserts.eq("$18 消费后队列清空", w5.frenzy().queue(), Frenzy.EMPTY);

        // ⑦ asm:3608-3618：入队时场上已有同号敌人 → 队列写 0（取消），本条作废。
        World w6 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_FLYING_CHEEP)));
        w6.enemies.add(new CheepCheep(120 * Fixed.PIXEL, 100, 0));   // 手工放一条飞鱼
        int before6 = w6.enemies.size();
        w6.step(Input.NONE);
        Asserts.eq("已有同号敌人时本条取消（不新增）", w6.enemies.size(), before6);
        Asserts.eq("取消时不回填计时器", w6.frenzy().timer(), 0);

        // ⑧ 槽位号 >= 3（asm:8433 cpx $00 / bcs）：不投放，但计时器照填
        //    —— asm:8424-8428 的 sta FrenzyEnemyTimer 在槽位检查之前。
        World w7 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_FLYING_CHEEP)));
        for (int i = 0; i < CheepCheep.FLY_MAX_ONSCREEN; i++) {
            w7.enemies.add(new CheepCheep((100 + i * 10) * Fixed.PIXEL, 100,
                    CheepCheep.Kind.GREY, 0));
        }
        w7.step(Input.NONE);
        Asserts.eq("槽位号到上限时不投放", flyingCount(w7), 0);
        Asserts.that("被槽位拦下时计时器照样回填", w7.frenzy().timer() > 0,
                "timer=" + w7.frenzy().timer());

        // ⑨ 回归：屏幕外的敌人不占槽位。8-4 这种关卡场上长期挂着十几只敌人，
        //    若拿 enemies.size() 当槽位号，$14 飞鱼一次也投不出来（Frenzy#slotsInUse）。
        World w8 = frenzyWorld(Level.Background.OVERWORLD,
                java.util.List.of(new Frenzy.Entry(200, EnemySpawner.FRENZY_FLYING_CHEEP)));
        for (int i = 0; i < 8; i++) {
            w8.enemies.add(new CheepCheep(3000 * Fixed.PIXEL, 100, CheepCheep.Kind.GREY, 0));
        }
        w8.step(Input.NONE);
        Asserts.eq("远处敌人不占槽位，$14 照投", flyingCount(w8), 1);
    }

    /**
     * 藤蔓（{@code $2f}）与攀爬态：出藤 → 生长 → 写可攀瓦片 → 抓藤 → 上下爬 → 左右换向。
     *
     * <p>断言全部对着 smbdis.asm 的算术走，不引用本工程的中间常量：
     * 生长节奏取 {@code FrameCounter} bit1、可攀瓦片只在藤高 ≥32 后写、
     * 爬升 8 帧应上移 7 像素（-1 像素/帧 + 每 8 帧 1 像素进位）、
     * 下行 8 帧应下移 15 像素（+1 像素/帧 + 几乎每帧 1 像素进位）。
     */
    private static void vine() {
        System.out.println("[Object] 藤蔓 $2f / 攀爬态 3");

        // ① 顶到藤砖就出一根藤，位置 = 砖的那一列 / 砖顶。
        World w0 = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        w0.player.headBumpTx = 4;
        w0.player.headBumpTy = 3;
        w0.stepBlockBump();
        Asserts.eq("顶 $56 出一根藤", w0.vines.size(), 1);
        Vine v0 = w0.vines.isEmpty() ? null : w0.vines.get(0);
        Asserts.that("藤落在砖那一列", v0 != null && v0.column == 4, "v=" + v0);
        Asserts.that("藤根 = 砖顶 y=80", v0 != null && v0.baseY == 3 * 16 + Tuning.STATUS_BAR_HEIGHT,
                "v=" + v0);

        // ② 再顶一次同一块：原版 {@code VineBlock}（asm:7352）只 {@code jsr Setup_Vine}
        //    就 rts，既不换 metatile 也不记「已用过」，而 {@code Setup_Vine}（asm:6681）
        //    本身没有去重——它只是拿 {@code VineFlagOffset} 自增当槽位号。
        //    所以同一块连顶两次会得到两根叠在一起的藤，这是原版行为，不是本工程的 bug。
        w0.player.headBumpTx = 4;
        w0.player.headBumpTy = 3;
        w0.stepBlockBump();
        Asserts.eq("同一块再顶一次 → 第二根藤（原版无去重）", w0.vines.size(), 2);

        // ③ 非藤砖（$c0 普通块）不出藤，只出金币 —— 反证 ①④ 不是「顶什么都出藤」。
        World w1 = vineWorld(0xc0);
        w1.player.headBumpTx = 4;
        w1.player.headBumpTy = 3;
        w1.stepBlockBump();
        Asserts.eq("普通块 $c0 不出藤", w1.vines.size(), 0);

        // ④ $5b（非地面关的藤砖）同样出藤。
        World w2 = vineWorld(Tuning.VINE_BRICK_METATILE_OTHER);
        w2.player.headBumpTx = 4;
        w2.player.headBumpTy = 3;
        w2.stepBlockBump();
        Asserts.eq("顶 $5b 也出一根藤", w2.vines.size(), 1);

        // ⑤ 生长节奏：FrameCounter 的 bit1 置位那两帧长 1 像素 → 96 帧长满 48。
        Vine grow = new Vine(4, 80, Tuning.VINE_MAX_HEIGHTS[0]);
        int grew = 0;
        for (int f = 0; f < 96; f++) {
            if (grow.step(f)) {
                grew++;
            }
        }
        Asserts.eq("96 帧内长高次数 = 48", grew, Tuning.VINE_MAX_HEIGHTS[0]);
        Asserts.eq("长满后高度 = $30", grow.height(), Tuning.VINE_MAX_HEIGHTS[0]);
        Asserts.that("长满后不再生长", !grow.step(96) && grow.height() == Tuning.VINE_MAX_HEIGHTS[0],
                "h=" + grow.height());
        // bit1 为 0 的帧（FrameCounter 的 $0/$1 两种取值）不长。
        Vine odd = new Vine(4, 80, Tuning.VINE_MAX_HEIGHTS[0]);
        Asserts.that("bit1=0 的帧不长（$0）", !odd.step(0), "h=" + odd.height());
        Asserts.that("bit1=0 的帧不长（$4）", !odd.step(4), "h=" + odd.height());
        Asserts.that("bit1=1 的帧长 1 像素（$2）", odd.step(2) && odd.height() == 1,
                "h=" + odd.height());

        // ⑤.5 世界层节奏：藤每帧只能长一次。早先 {@code World#step} 里
        //    {@code stepVines()} 被写了两处，藤就以两倍速生长（日志里看不出异常）。
        World w55 = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        w55.player.headBumpTx = 4;
        w55.player.headBumpTy = 3;
        w55.stepBlockBump();
        for (int f = 0; f < 20; f++) {
            w55.step(Input.NONE);
        }
        int h55 = w55.vines.get(0).height();
        Asserts.that("20 帧只长 9~11 像素（每 2 帧 1 像素）", h55 >= 9 && h55 <= 11, "h=" + h55);

        // ⑥ 可攀瓦片：藤高 <32 时一格都不写；到 32 后每帧写「藤尖 +16」那一行。
        //    这里不用「跑固定帧数」来判，因为生长节奏本身是上一条的结论——
        //    改成每帧看一次藤高，只要还在 <32 的区间就不许出现 $26，避免循环论证。
        World w3 = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        w3.player.headBumpTx = 4;
        w3.player.headBumpTy = 3;
        w3.stepBlockBump();
        Vine v3 = w3.vines.get(0);
        boolean wroteEarly = false;
        for (int f = 0; f < 400 && !v3.grown(); f++) {
            if (v3.height() < Tuning.VINE_CLIMBABLE_HEIGHT) {
                for (int row = 0; row < 3; row++) {
                    if (w3.tileMap.tileAt(4, row) == Tuning.VINE_TILE) {
                        wroteEarly = true;
                    }
                }
            }
            w3.step(Input.NONE);
        }
        Asserts.that("藤高 <32 时不写可攀瓦片", !wroteEarly, "藤高未到 32 就出现了 $26");
        Asserts.that("藤最终长满", v3.grown(), "h=" + v3.height());
        Asserts.eq("长满后砖上一格是 $26", w3.tileMap.tileAt(4, 2), Tuning.VINE_TILE);
        Asserts.eq("长满后再上一格也是 $26（瓦片不回收）", w3.tileMap.tileAt(4, 1), Tuning.VINE_TILE);
        Asserts.that("$26 可穿透（不挡人）",
                w3.tileMap.collisionAt(4, 1) == TileMap.Collision.PASSABLE,
                "col=" + w3.tileMap.collisionAt(4, 1));
        Asserts.that("既有地形不被覆盖：出藤那块砖仍是 $56",
                w3.tileMap.tileAt(4, 3) == Tuning.VINE_BRICK_METATILE_GROUND,
                "tile=" + Integer.toHexString(w3.tileMap.tileAt(4, 3)));

        // ⑥.5 A12 藤高度表：asm:6704 VineHeightData = { $30, $60 }，下标 = VineFlagOffset-1。
        //    第一根 48px、第二根 96px；原版表只有 2 项且越界读，本作夹到表尾。
        World wv = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        Asserts.eq("表项 1 = $30（48px）", Tuning.VINE_MAX_HEIGHTS[0], 0x30);
        Asserts.eq("表项 2 = $60（96px）", Tuning.VINE_MAX_HEIGHTS[1], 0x60);
        wv.player.headBumpTx = 4;
        wv.player.headBumpTy = 3;
        wv.stepBlockBump();
        Asserts.eq("第 1 根藤上限 $30", wv.vines.get(0).maxHeight, 0x30);
        wv.player.headBumpTx = 4;
        wv.player.headBumpTy = 3;
        wv.stepBlockBump();
        Asserts.eq("第 2 根藤上限 $60", wv.vines.get(1).maxHeight, 0x60);
        wv.player.headBumpTx = 4;
        wv.player.headBumpTy = 3;
        wv.stepBlockBump();
        Asserts.eq("第 3 根藤夹到表尾 $60（原版越界读不是行为）",
                wv.vines.get(2).maxHeight, 0x60);
        // 第二根真的能长过 48：直接驱动 Vine（跑世界会被玩家掉坑的死亡分支
        // 提前 return，frame 不再自增，长高次数就停住了 —— 不是藤的问题）。
        Vine tall = new Vine(4, 80, Tuning.VINE_MAX_HEIGHTS[1]);
        for (int f = 0; f < 240; f++) {
            tall.step(f);
        }
        Asserts.eq("$60 上限的藤能长到 96px", tall.height(), 0x60);
        Asserts.that("96px 确实超过第一根的 48px 上限", tall.height() > Tuning.VINE_MAX_HEIGHTS[0],
                "h=" + tall.height());

        // ⑦ 抓藤：右缘探点落在藤那一列、且横向余数在 $6..$9 才抓；
        //    抓上后左边缘吸附到「藤列×16 - 7」。
        World w4 = vineWorld(0);                     // 只要一张干净的图，藤瓦片手工摆
        w4.tileMap.setTile(4, 3, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        w4.tileMap.setTile(4, 4, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        Player p4 = w4.player;
        p4.x = 60 * Fixed.PIXEL;                     // 右缘探点 px = 73 → 列 4、余数 9
        p4.y = 72 * Fixed.PIXEL;
        p4.facingDir = 1;
        p4.playerState = Player.STATE_GROUND;
        p4.vy = 0;
        p4.vyFraction = 0;
        p4.resolveCollisions(w4.tileMap);
        Asserts.eq("右缘压线抓到藤 → 状态 3", p4.playerState, Player.STATE_CLIMB);
        Asserts.eq("朝右抓藤吸附到 列×16-7", Fixed.px(p4.x), 4 * 16 - 7);
        Asserts.eq("抓藤清掉水平速度", p4.vx, 0);

        // ⑧ 朝左抓：左缘探点命中，吸附到「藤列×16 + 7」。
        World w5 = vineWorld(0);
        w5.tileMap.setTile(4, 3, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        w5.tileMap.setTile(4, 4, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        Player p5 = w5.player;
        p5.x = 68 * Fixed.PIXEL;                     // 左缘探点 px = 70 → 列 4、余数 6
        p5.y = 72 * Fixed.PIXEL;
        p5.facingDir = 2;
        p5.playerState = Player.STATE_GROUND;
        p5.vy = 0;
        p5.vyFraction = 0;
        p5.resolveCollisions(w5.tileMap);
        Asserts.eq("朝左抓藤 → 状态 3", p5.playerState, Player.STATE_CLIMB);
        Asserts.eq("朝左抓藤吸附到 列×16+7", Fixed.px(p5.x), 4 * 16 + 7);

        // ⑨ 窗口外不抓：余数 $5 与 $a 都落在 asm:12152-12157 的 $6..$9 之外。
        for (int px : new int[] {69, 74}) {
            World wx = vineWorld(0);
            wx.tileMap.setTile(4, 3, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
            wx.tileMap.setTile(4, 4, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
            wx.player.x = (px - 13) * Fixed.PIXEL;   // 让右缘探点正好落在 px
            wx.player.y = 72 * Fixed.PIXEL;
            wx.player.facingDir = 1;
            wx.player.playerState = Player.STATE_GROUND;
            wx.player.vy = 0;
            wx.player.vyFraction = 0;
            wx.player.resolveCollisions(wx.tileMap);
            Asserts.that("探点余数 " + (px & 0xf) + " 不在 $6..$9，不抓",
                    wx.player.playerState != Player.STATE_CLIMB,
                    "state=" + wx.player.playerState);
        }

        // ⑩ 头顶探点碰到 $26 不该粘住（只有侧面探点才抓藤）。
        World w6 = vineWorld(0);
        w6.tileMap.setTile(4, 3, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        Player p6 = w6.player;
        p6.x = 57 * Fixed.PIXEL;                     // 头顶探点 px = 65 → 列 4
        p6.y = 72 * Fixed.PIXEL;                     // 头顶探点 py = 90 → 第 3 行
        p6.playerState = Player.STATE_GROUND;
        p6.vy = 0;
        p6.vyFraction = 0;
        p6.resolveCollisions(w6.tileMap);
        Asserts.that("头顶探点碰到 $26 不进入攀爬", p6.playerState != Player.STATE_CLIMB,
                "state=" + p6.playerState);

        // ⑪ 爬升速率：按住上 8 帧应上移 7 像素（-1/帧，第 8 帧被 $20 的进位抵掉）。
        World w7 = vineWorld(0);
        w7.tileMap.setTile(4, 3, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        w7.tileMap.setTile(4, 4, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
        Player p7 = w7.player;
        p7.x = 60 * Fixed.PIXEL;
        p7.y = 72 * Fixed.PIXEL;                     // 侧面探点 py=96 → 第 4 行（$26 所在）
        p7.facingDir = 1;
        p7.playerState = Player.STATE_GROUND;
        p7.vy = 0;
        p7.vyFraction = 0;
        p7.resolveCollisions(w7.tileMap);            // 借藤瓦片进入状态 3
        Asserts.eq("爬前状态 3", p7.playerState, Player.STATE_CLIMB);
        int y0 = Fixed.px(p7.y);
        Input up = new Input(false, false, true, false, false, false);
        for (int f = 0; f < 8; f++) {
            p7.step(up, up, w7);
        }
        Asserts.eq("按住上 8 帧上移 7 像素", y0 - Fixed.px(p7.y), 7);

        // ⑫ 下行速率：按住下 8 帧应下移 15 像素（+1/帧，$ff 的力几乎每帧带进位）。
        int y1 = Fixed.px(p7.y);
        Input down = new Input(false, false, false, true, false, false);
        for (int f = 0; f < 8; f++) {
            p7.step(down, down, w7);
        }
        Asserts.eq("按住下 8 帧下移 15 像素", Fixed.px(p7.y) - y1, 15);

        // ⑬ 左右换向：朝右时按右 → +14 像素且朝向翻成左，冷却置 $18。
        int y2 = Fixed.px(p7.y);
        Asserts.eq("换向前朝向为右", p7.facingDir, 1);
        int x2 = Fixed.px(p7.x);
        Input right = new Input(false, true, false, false, false, false);
        p7.step(right, right, w7);
        Asserts.eq("朝右按右横移 14 像素", Fixed.px(p7.x) - x2, 14);
        Asserts.eq("按右后朝向翻成左", p7.facingDir, 2);
        Asserts.eq("换向冷却置 $18", p7.climbSideTimer, Tuning.CLIMB_SIDE_TIMER);
        // 冷却未到期时再按右：不再横移（原版 ClimbingSub 一进来就 decrement 到 $17）。
        int x3 = Fixed.px(p7.x);
        p7.step(right, right, w7);
        Asserts.eq("冷却期内再按右不横移", Fixed.px(p7.x), x3);
        Asserts.eq("冷却每帧自减", p7.climbSideTimer, Tuning.CLIMB_SIDE_TIMER - 1);

        // ⑭ asm:5983 的 `and Player_CollisionBits`：贴着右侧墙按右不该换向。
        //    注意碰撞位在本工程是「位为 1 = 该方向空」，所以撞墙是把位置 0。
        p7.climbSideTimer = 0;
        p7.collisionBits = Tuning.COLLISION_BITS_FREE & ~Player.COLLIDE_RIGHT;
        int x4 = Fixed.px(p7.x);
        int dir4 = p7.facingDir;
        p7.step(right, right, w7);
        Asserts.eq("右侧被墙挡住时按右不横移", Fixed.px(p7.x), x4);
        Asserts.eq("右侧被墙挡住时朝向不变", p7.facingDir, dir4);
        Asserts.that("被挡住的按键不算换向，冷却被清零", p7.climbSideTimer == 0,
                "timer=" + p7.climbSideTimer);

        // ⑮ A12：藤走独立列表，不占敌人槽位（asm:8004 CheckFrenzyBuffer 的模型等价性）。
        //    原版 VineBlock 用 ldx #$05 硬编码末槽（asm:7353），FindEmptyEnemySlot 又只扫
        //    槽 0-4（asm:3903 cpx #$05），故藤与普通敌人调用域不相交。本作验证两点：
        //    ①顶出藤后 enemies 列表个数不变；②同一块砖连顶 3 次得到 3 个独立 Vine 对象。
        World wv2 = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        int enemiesBefore = wv2.enemies.size();
        for (int i = 0; i < 3; i++) {
            wv2.player.headBumpTx = 4;
            wv2.player.headBumpTy = 3;
            wv2.stepBlockBump();
        }
        Asserts.eq("顶出 3 根藤后敌人列表个数不变（藤不占敌人槽）",
                wv2.enemies.size(), enemiesBefore);
        Asserts.eq("3 次顶块得到 3 个独立 Vine 对象", wv2.vines.size(), 3);

        // ⑯ KillVine 回收（asm:6736-6741）：掩码 %00001100 只看 X 离屏位的高两位，
        //    折算成几何判定就是「屏幕左缘 ≤ 0 或 ≥ 248」。左缘比敌人碰撞用的
        //    %0100（8 像素）更早，藤一贴边就回收。
        Asserts.that("屏幕 X = 0 → 判离屏", World.offscreenForVine(4, 4 * 16), "sx=0");
        Asserts.that("屏幕 X = 248 → 判离屏", World.offscreenForVine(4, 4 * 16 - 248), "sx=248");
        Asserts.that("屏幕 X = -16（左出画）→ 判离屏",
                World.offscreenForVine(4, 4 * 16 + 16), "sx=-16");
        Asserts.that("屏幕 X = 8 不算离屏", !World.offscreenForVine(4, 4 * 16 - 8), "sx=8");
        Asserts.that("屏幕 X = 240 不算离屏", !World.offscreenForVine(4, 4 * 16 - 240), "sx=240");

        // ⑯a 高度门：asm:6721-6723 藤高 <8 时整段 rts，连离屏位都不算，
        //     所以一根刚冒头 1 像素的藤不会被回收。
        World wk = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        wk.player.headBumpTx = 4;
        wk.player.headBumpTy = 3;
        wk.stepBlockBump();
        wk.camera.setLeftBound(4 * 16);               // 屏幕 X = 0 → 过得了离屏门
        wk.step(Input.NONE);
        Asserts.eq("藤高 <8 时离屏也不回收", wk.vines.size(), 1);

        // ⑯b 端到端：长满 48px 后把镜头推到它脸上 → 整片清掉，且已写的 $26 瓦片留着
        //     （原版写的是名字表，KillVine 只清对象、不清瓦片）。
        World wg = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        wg.player.headBumpTx = 4;
        wg.player.headBumpTy = 3;
        wg.stepBlockBump();
        for (int f = 0; f < 120 && !wg.vines.get(0).grown(); f++) {
            wg.step(Input.NONE);
        }
        Asserts.that("回收前藤已长满", wg.vines.get(0).grown(),
                "h=" + wg.vines.get(0).height());
        Asserts.eq("回收前砖上一格写着 $26", wg.tileMap.tileAt(4, 2), Tuning.VINE_TILE);
        wg.camera.setLeftBound(4 * 16);
        wg.step(Input.NONE);
        Asserts.eq("贴到屏幕左缘后藤整片回收", wg.vines.size(), 0);
        Asserts.eq("KillVine 不擦瓦片，$26 留在地图里", wg.tileMap.tileAt(4, 2), Tuning.VINE_TILE);

        // ⑰ 死亡重进要清藤：原版藤占敌人槽 5（asm:7353 ldx #$05），整区重建时一起消失；
        //    本作的藤高表下标取 vines.size()，残留一根会让新局第一根藤变成「第二根」。
        World wr = vineWorld(Tuning.VINE_BRICK_METATILE_GROUND);
        wr.player.headBumpTx = 4;
        wr.player.headBumpTy = 3;
        wr.stepBlockBump();
        wr.player.headBumpTx = 4;
        wr.player.headBumpTy = 3;
        wr.stepBlockBump();
        Asserts.eq("重进前有 2 根藤", wr.vines.size(), 2);
        wr.respawn();
        Asserts.eq("死亡重进后藤列表清空", wr.vines.size(), 0);
        wr.player.headBumpTx = 4;
        wr.player.headBumpTy = 3;
        wr.stepBlockBump();
        Asserts.eq("重进后新局第一根藤回到 $30 档",
                wr.vines.get(0).maxHeight, Tuning.VINE_MAX_HEIGHTS[0]);
    }

    /**
     * 传输区入口（A11）：对象索引 39 的 {@code ScrollLockObject_Warp}（asm:3567-3580）。
     *
     * <p>它比 40/41 多出两件事：定 {@code WarpZoneControl}（世界 1 → 4；
     * 世界 &gt; 1 → 5；世界 &gt; 1 且地面关 → 6），以及杀掉槽 0-4 里的全部食人花。
     * 触发条件是「该列页号 &lt;= 相机右缘页」，每处只触发一次。
     */
    private static void warpZone() {
        System.out.println("[World] 传输区入口（A11）");

        // ① 数据：32 关里只有 1-2 有 39 号对象，且在列 198；它同时也在滚动锁列里。
        int totalWarp = 0;
        int totalLock = 0;
        for (int w = 1; w <= 8; w++) {
            for (int s = 1; s <= 4; s++) {
                Level lv = LevelLoader.load(w, s);
                totalWarp += lv.warpZoneColumns().size();
                totalLock += lv.scrollLockColumns().size();
            }
        }
        Asserts.eq("32 关共 2 个传输区入口对象（1-2 与 4-2）", totalWarp, 2);
        Asserts.that("传输区列是滚动锁列的子集（39 也翻转 ScrollLock）",
                totalWarp <= totalLock, "warp=" + totalWarp + " lock=" + totalLock);

        Level w12 = LevelLoader.load(1, 2);
        Asserts.eq("1-2 有 1 个传输区入口", w12.warpZoneColumns().size(), 1);
        Asserts.eq("1-2 传输区入口在列 198", w12.warpZoneColumns().get(0), 198);
        Asserts.eq("1-2 是地下关（AreaType=2）", w12.areaType(), 2);

        Level w42 = LevelLoader.load(4, 2);
        Asserts.eq("4-2 有 1 个传输区入口", w42.warpZoneColumns().size(), 1);
        Asserts.eq("4-2 传输区入口在列 230", w42.warpZoneColumns().get(0), 230);

        // ② 未越过该列时不得触发：相机停在第 11 页（列 198 在第 12 页）。
        World w = new World(w12);
        World w2 = new World(w12);
        int piranhasBefore = 0;
        for (Enemy e : w2.enemies) {
            if (e instanceof PiranhaPlant) {
                piranhasBefore++;
            }
        }
        Asserts.that("1-2 开局场上有食人花（作为被杀的对象）", piranhasBefore > 0,
                "piranhas=" + piranhasBefore);
        Asserts.eq("刚开局 WarpZoneControl 为 0", w.warpZoneControl(), 0);

        w.camera.setLeftBound(11 << 8);                 // 右缘页 = 11 < 12：不该触发
        w.stepWarpZones();
        Asserts.eq("相机未到该列时 WarpZoneControl 仍为 0", w.warpZoneControl(), 0);
        Asserts.eq("相机未到该列时食人花一只未死", countPiranhas(w), piranhasBefore);

        // ③ 越过该列后：世界 1 → WarpZoneControl = 4，食人花全灭。
        w.camera.setLeftBound(12 << 8);
        w.stepWarpZones();
        Asserts.eq("1-2 越过传输区入口后 WarpZoneControl = 4", w.warpZoneControl(), 4);
        Asserts.eq("传输区入口杀掉全部食人花", countPiranhas(w), 0);

        // ④ 只触发一次：再推一次不该改编号（也不会越界）。
        w.stepWarpZones();
        Asserts.eq("重复推进不会再次触发", w.warpZoneControl(), 4);

        // ⑤ 4-2（世界 4、地下关）触发后应为 5。
        World w4 = new World(w42);
        int pir4 = countPiranhas(w4);
        Asserts.that("4-2 开局场上有食人花", pir4 > 0, "piranhas=" + pir4);
        w4.camera.setLeftBound(15 << 8);
        w4.stepWarpZones();
        Asserts.eq("4-2 越过传输区入口后 WarpZoneControl = 5", w4.warpZoneControl(), 5);
        Asserts.eq("4-2 传输区入口同样杀光食人花", countPiranhas(w4), 0);

        // ⑥ 编号三档的另一档（世界 > 1 且地面关 → 6）真实关卡里没有，
        //    用合成关卡覆盖；原版表里 $08,$07,$06 这一组是数据残留，正常玩法不可达。
        Asserts.eq("世界>1 非地面关 → 5", warpZoneControlFor(5, 2, 4), 5);
        Asserts.eq("世界>1 地面关 → 6（原版 8-7-6 档，实际不可达）",
                warpZoneControlFor(5, 1, 4), 6);
        Asserts.eq("世界 1 一律 → 4（不论地面/地下）",
                warpZoneControlFor(1, 1, 4), 4);

        // ⑦ 真跳关（asm:12285-12327 WarpZoneObject）：传输区里站管口按 ↓，
        //    按玩家 X 选左/中/右管 → 查 WarpZoneNumbers（asm:12308）得目标世界 →
        //    再取该世界第 1 区（asm:12312-12317 FindAreaPointer(world, 0)）。
        //
        //    这条链路此前只验到「WarpZoneControl 被置位」为止，跳关目标一个断言都没有。
        World.AreaChange wLeft = warpJump(4, 3).pendingAreaChange;
        World.AreaChange wMid = warpJump(4, 8).pendingAreaChange;
        World.AreaChange wRight = warpJump(4, 12).pendingAreaChange;
        Asserts.that("左管跳关请求存在", wLeft != null, "pendingAreaChange=null");
        Asserts.that("中管跳关请求存在", wMid != null, "pendingAreaChange=null");
        Asserts.that("右管跳关请求存在", wRight != null, "pendingAreaChange=null");
        if (wLeft != null) {
            // WarpZoneNumbers 第一行是 $04,$03,$02（asm:12306 的索引），1-2 的左管去 4-1。
            Asserts.eq("左管（X<$60）→ 世界 4", wLeft.world, 4);
            Asserts.eq("左管目标区 = 4-1 的 $22", wLeft.areaPointer, 0x22);
            Asserts.eq("跳关落在目标世界的第 1 关", wLeft.stage, 1);
            Asserts.eq("跳关入口页为 0", wLeft.entrancePage, 0);
            Asserts.eq("跳关不带替代进入方式（mode 0）", wLeft.altEntranceControl, 0);
            Asserts.that("跳关强制置 Hidden1UpFlag（asm:12322 inc）",
                    wLeft.hidden1UpFlag, "flag=false");
        }
        if (wMid != null) {
            Asserts.eq("中管（$60≤X<$a0）→ 世界 3", wMid.world, 3);
            Asserts.eq("中管目标区 = 3-1 的 $24", wMid.areaPointer, 0x24);
        }
        if (wRight != null) {
            Asserts.eq("右管（X≥$a0）→ 世界 2", wRight.world, 2);
            Asserts.eq("右管目标区 = 2-1 的 $28", wRight.areaPointer, 0x28);
        }

        // 4-2 的传输区（control=5）表项是 $24,$05,$24：左右两根取到的世界号 = $24，
        // 那是原版 minus world 的数据残留，本工程世界号只有 1-8，故当这根管不通。
        World minus = warpJump(5, 3);
        Asserts.that("minus world（$24）当作管不通", minus.pendingAreaChange == null,
                "竟然跳到 " + minus.pendingAreaChange);
        Asserts.eq("管不通之后交还常规控制", minus.gameEngineSubroutine, World.SUB_PLAYER_CTRL);
        World.AreaChange fourTwoMid = warpJump(5, 8).pendingAreaChange;
        Asserts.that("4-2 中管照常通", fourTwoMid != null, "pendingAreaChange=null");
        if (fourTwoMid != null) {
            Asserts.eq("4-2 中管目标 = 世界 5（表项 $05）", fourTwoMid.world, 5);
        }

        // ⑧ 选管必须按<b>屏幕坐标</b>，不能按世界坐标（asm:12298 读 Player_X_Position）。
        //    真实 1-2 的三根管在 col 178/182/186，相机推到 12 页左端（leftBound 2817），
        //    屏幕内 X = 39/103/167 正好分三档。若误用世界坐标（2856/2920/2984），
        //    三根管全部 ≥ $a0 → 全部跳右管目标世界 2，左/中管永远进不去。
        int bound = 12 << 8;          // 12 页 = 3072
        bound -= 255;                 // 页左端 2817；屏幕 X 才落在 39/103/167
        World screenLeft = warpJump(4, 178, bound);
        World screenMid = warpJump(4, 182, bound);
        World screenRight = warpJump(4, 186, bound);
        Asserts.that("屏幕 X=39 的管有跳关请求", screenLeft.pendingAreaChange != null,
                "pending=null（多看一层：是否误判成右管？" + screenRight.pendingAreaChange + "）");
        if (screenLeft.pendingAreaChange != null) {
            Asserts.eq("屏幕 X=39（世界坐标 2856）按左管选 → 世界 4",
                    screenLeft.pendingAreaChange.world, 4);
            Asserts.eq("屏幕 X=39 的目标区 = 4-1 的 $22",
                    screenLeft.pendingAreaChange.areaPointer, 0x22);
        }
        if (screenMid.pendingAreaChange != null) {
            Asserts.eq("屏幕 X=103（世界坐标 2920）按中管选 → 世界 3",
                    screenMid.pendingAreaChange.world, 3);
        }
        if (screenRight.pendingAreaChange != null) {
            Asserts.eq("屏幕 X=167（世界坐标 2984）按右管选 → 世界 2",
                    screenRight.pendingAreaChange.world, 2);
        }
        // 同一根管（世界坐标 2920 不变），仅把相机左边界再右移 40px，屏幕 X 103→63，
        // 就该从中管掉回左管档。
        World shifted = warpJump(4, 182, bound + 40);
        if (shifted.pendingAreaChange != null) {
            Asserts.eq("相机右移 40px 后同一根管改按左管算（屏幕 X 103→63）",
                    shifted.pendingAreaChange.world, 4);
        }
    }

    /**
     * 造一个「传输区里的可进入竖管」关卡，并把玩家落到管口上站稳。
     *
     * <p>管口 metatile 直接写进瓦片图而不走 {@link AreaDecoder.PipeSpot}：合成关卡没有
     * 对象流，{@code PipeSpot} 只是给食人花定位用的元数据，不生成瓦片。写进去的就是
     * asm:12276-12283 认的那一对值——左脚 {@link World#PIPE_METATILE_LEFT}。
     *
     * @param control 预先置好的 {@code WarpZoneControl}（决定 WarpZoneNumbers 取哪一行）
     * @param col     管的左列；落点取 {@code col*16+8}，让两只脚各占半格
     */
    private static World warpPipeWorld(int control, int col) {
        return warpPipeWorld(control, col, 0);
    }

    /**
     * 同上，但把相机左边界钉到 {@code cameraBound}，用来验证「选管按屏幕坐标、不按世界坐标」。
     *
     * <p>合成关卡的管都在首屏（{@code col*16+8} ≤ 300），世界坐标与屏幕坐标同值，单靠它
     * 抓不到「拿世界坐标比 {@code $60/$a0}」这类错误——真实 1-2 的管在 col 178-186、
     * 相机已推到两千多像素，两者差一个 leftBound。所以这里显式拉开偏移。
     */
    private static World warpPipeWorld(int control, int col, int cameraBound) {
        // 宽度要能容纳真实 1-2 传输区那三根管（col 178/182/186），否则 setTile 越界静默失效。
        TileMap map = new TileMap(Math.max(64, col + 8), 13);
        for (int c = 0; c < map.width(); c++) {
            map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
        }
        map.setTile(col, 12, World.PIPE_METATILE_LEFT, TileMap.Collision.SOLID);
        map.setTile(col + 1, 12, World.PIPE_METATILE_RIGHT, TileMap.Collision.SOLID);
        Level lv = new Level(1, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                400, 0, java.util.List.<byte[]>of(), map,
                java.util.List.<AreaDecoder.PipeSpot>of(),
                java.util.List.<Integer>of(), false, 0,
                java.util.List.<Frenzy.Entry>of());
        World w = new World(lv);
        w.warpZoneControl = control;
        if (cameraBound != 0) {
            w.camera.setLeftBound(cameraBound);
        }
        w.player.x = Fixed.of(col * 16 + 8, 0);
        w.player.y = Fixed.of(120, 0);
        // 固定帧数落地，照 pipeAreaChange ③ 的写法：playerState 初值就是 STATE_GROUND，
        // 拿它当「还在下落」的判据会让循环第一帧就退出，玩家停在半空、脚下一片空。
        for (int i = 0; i < 40; i++) {
            w.step(Input.NONE);
        }
        return w;
    }

    /** 在传输区管口按 ↓，等换区计时器走完（或判定管不通）后返回世界，供断言取结果。 */
    private static World warpJump(int control, int col) {
        return warpJump(control, col, 0);
    }

    /** 同上，相机左边界钉到 {@code cameraBound}（验证按屏幕坐标选管）。 */
    private static World warpJump(int control, int col, int cameraBound) {
        World w = warpPipeWorld(control, col, cameraBound);
        w.step(DOWN);
        for (int i = 0; i < 80 && w.pendingAreaChange == null
                && w.gameEngineSubroutine != World.SUB_PLAYER_CTRL; i++) {
            w.step(DOWN);
        }
        return w;
    }

    /**
     * 循环命令（A9）：对象索引 45 的 {@code ProcLoopCommand}（asm:7827-7866）与
     * {@code ExecGameLoopback}（asm:7797-7825）。
     *
     * <p>关键取证结论（详见 {@link LoopCommand} 类注释）：45 号在跳转表里只指向一个
     * {@code rts} 空桩（asm:3455），解到它只是挂一个 {@code LoopCommand} 标志；真正判定
     * 发生在「渲染器站到新一页第 0 列」那次，要拿<b>表里的页号</b>（不等于对象自身页号）
     * 去比，并且玩家 Y 必须<b>精确命中</b>且站在地上。
     */
    private static void loopCommand() {
        System.out.println("[World] 循环命令（45 号对象）");

        // ① 数据：45 号只出现在 4-4 / 7-4 / 8-4，共 11 处（各 2 / 6 / 3）。
        int total = 0;
        java.util.List<String> withLoop = new java.util.ArrayList<>();
        for (int w = 1; w <= 8; w++) {
            for (int s = 1; s <= 4; s++) {
                int n = LevelLoader.load(w, s).loopColumns().size();
                total += n;
                if (n > 0) {
                    withLoop.add(w + "-" + s + "×" + n);
                }
            }
        }
        Asserts.eq("32 关共 11 个循环命令对象", total, 11);
        Asserts.eq("只有三个关卡带循环命令", withLoop.size(), 3);
        Asserts.eq("循环命令只出现在 4-4 / 7-4 / 8-4", String.join(",", withLoop),
                "4-4×2,7-4×6,8-4×3");

        Level l44 = LevelLoader.load(4, 4);
        Asserts.eq("4-4 第 1 个循环命令在列 76（页 4）", l44.loopColumns().get(0), 76);
        Asserts.eq("4-4 第 2 个循环命令在列 140（页 8）", l44.loopColumns().get(1), 140);
        Asserts.eq("1-1 没有循环命令", LevelLoader.load(1, 1).loopColumns().size(), 0);

        // ② 三张表逐字节锁定（asm:7788/7791/7794）+ 回卷偏移表（asm:4352）。
        Asserts.eq("LoopCmdWorldNumber 11 项", LoopCommand.WORLD_NUMBER.length, 11);
        Asserts.eq("LoopCmdPageNumber 11 项", LoopCommand.PAGE.length, 11);
        Asserts.eq("LoopCmdYPosition 11 项", LoopCommand.PLAYER_Y.length, 11);
        Asserts.eq("世界号表第 0 项 = $03（4-x）", LoopCommand.WORLD_NUMBER[0], 0x03);
        Asserts.eq("世界号表第 2 项 = $06（7-x）", LoopCommand.WORLD_NUMBER[2], 0x06);
        Asserts.eq("世界号表第 10 项 = $07（8-x）", LoopCommand.WORLD_NUMBER[10], 0x07);
        Asserts.eq("4-4 第 1 道门控页 = 5", LoopCommand.PAGE[0], 5);
        Asserts.eq("4-4 第 2 道门控页 = 9", LoopCommand.PAGE[1], 9);
        Asserts.eq("4-4 第 1 道门控 Y = $40", LoopCommand.PLAYER_Y[0], 0x40);
        Asserts.eq("8-4 三道门控 Y 全是 $f0（正常玩法站不出来）",
                LoopCommand.PLAYER_Y[8] + LoopCommand.PLAYER_Y[9] + LoopCommand.PLAYER_Y[10],
                0xf0 * 3);
        Asserts.eq("AreaDataOfsLoopback 11 项", LoopCommand.BACK_OFFSET.length, 11);
        Asserts.eq("回卷偏移第 0 项 = $12", LoopCommand.BACK_OFFSET[0], 0x12);
        Asserts.eq("回卷偏移第 10 项 = $40", LoopCommand.BACK_OFFSET[10], 0x40);

        // ③ 标志没挂起时什么都不判（原版 if LoopCommand == 0 → 跳过）。
        LoopCommand lc = new LoopCommand();
        LoopCommand.Result r = lc.evaluate(4, 5, true, 0x40, true);
        Asserts.eq("未解析到 45 号对象时不判定", r.verdict.name(), "NONE");

        // ④ 标志挂起但渲染器没站在新页第 0 列 → 不判定，标志仍在。
        lc.noteParsed();
        r = lc.evaluate(4, 5, false, 0x40, true);
        Asserts.eq("没到页首时不判定", r.verdict.name(), "NONE");
        Asserts.that("没到页首时标志仍挂起", lc.pending(), "pending=false");

        // ⑤ 4-4：页 5 + Y=$40 + 站立 → 放行，标志清除。
        r = lc.evaluate(4, 5, true, 0x40, true);
        Asserts.eq("4-4 页 5 站对 → PASS", r.verdict.name(), "PASS");
        Asserts.that("放行后标志清除", !lc.pending(), "pending=true");

        // ⑥ 4-4：页 5 但 Y 差 1 像素 → 回卷（精确相等，不是区间）。
        lc = new LoopCommand();
        lc.noteParsed();
        r = lc.evaluate(4, 5, true, 0x41, true);
        Asserts.eq("Y 差 1 像素也算站错 → LOOPBACK", r.verdict.name(), "LOOPBACK");
        Asserts.eq("回卷取 AreaDataOfsLoopback[0] = $12", r.backOffset, 0x12);
        Asserts.that("回卷后标志清除", !lc.pending(), "pending=true");

        // ⑦ 不在门控页上：标志挂着不结算（原版跳到 ChkEnemyFrenzy，标志不清）。
        lc = new LoopCommand();
        lc.noteParsed();
        r = lc.evaluate(4, 4, true, 0x40, true);
        Asserts.eq("页号不命中时不判定", r.verdict.name(), "NONE");
        Asserts.that("页号不命中时标志仍挂起（留到下一页再试）", lc.pending(), "pending=false");

        // ⑧ 站对了但没站在地上（Player_State != 0）也算站错。
        lc = new LoopCommand();
        lc.noteParsed();
        r = lc.evaluate(4, 5, true, 0x40, false);
        Asserts.eq("Y 对但不在站立态 → LOOPBACK", r.verdict.name(), "LOOPBACK");

        // ⑨ 世界 7 的双计数器：三次「经过」里必须三次都站对才放行。
        lc = new LoopCommand();
        lc.noteParsed();
        Asserts.eq("世界 7 第 1 段站对：先不清标志、只累计",
                lc.evaluate(7, 4, true, 0xb0, true).verdict.name(), "NONE");
        Asserts.eq("第 1 段后经过计数 = 1", lc.passCounter(), 1);
        Asserts.eq("第 1 段后站对计数 = 1", lc.correctCounter(), 1);
        Asserts.that("第 1 段后标志已清（InitLCmd 只清标志）", !lc.pending(), "pending=true");
        lc.noteParsed();
        Asserts.eq("世界 7 第 2 段站对：仍未放行",
                lc.evaluate(7, 5, true, 0x80, true).verdict.name(), "NONE");
        Asserts.eq("第 2 段后经过计数 = 2", lc.passCounter(), 2);
        lc.noteParsed();
        Asserts.eq("世界 7 第 3 段也站对 → PASS",
                lc.evaluate(7, 6, true, 0x40, true).verdict.name(), "PASS");
        Asserts.eq("放行后计数器归零", lc.passCounter() + lc.correctCounter(), 0);

        // ⑩ 世界 7 三段里错一段：满三次后照样回卷。
        lc = new LoopCommand();
        lc.noteParsed();
        lc.evaluate(7, 4, true, 0xb0, true);
        lc.noteParsed();
        lc.evaluate(7, 5, true, 0x81, true);            // ← 站错
        Asserts.eq("站错但还没凑满三段：继续累计", lc.passCounter(), 2);
        Asserts.eq("站错那次不计入站对计数", lc.correctCounter(), 1);
        lc.noteParsed();
        r = lc.evaluate(7, 6, true, 0x40, true);
        Asserts.eq("三段里错一段 → 满三次后回卷", r.verdict.name(), "LOOPBACK");
        Asserts.eq("回卷目标取最后命中项（页 6 是表项 4 → $0e）", r.backOffset, 0x0e);
        Asserts.eq("回卷后计数器归零", lc.passCounter() + lc.correctCounter(), 0);

        // ⑪ World 集成：4-4 页 9（第 2 道门控，Y=$b0）站对 → 不回卷、不动位置。
        //     相机摆位按实测的解析器领先量：page = (camX + 374) >>> 8、列 = (camX+374)&255>>4，
        //     所以「页 9 第 0 列」的相机左缘是 9*256 - 374 = 1930，而不是相机页边界 9*256。
        World w = new World(l44);
        Asserts.eq("解析器领先量 = 374（ROM 实测）", World.PARSER_LEAD_PX, 374);
        w.player.x = Fixed.of(300 * 16, 0);
        w.player.y = Fixed.of(0xb0, 0);
        w.player.playerState = Player.STATE_GROUND;
        w.camera.setLeftBound(1930);                    // 解析器页 = 9，列 = 0
        Asserts.eq("相机 1930 → 解析器页 9", w.parserPage(), 9);
        Asserts.eq("相机 1930 → 解析器列 0", w.parserColumn(), 0);
        w.stepLoopCommand();
        Asserts.eq("4-4 页 9 站对 → 不回卷", w.loopBacks(), 0);
        Asserts.that("放行后标志清除", !w.loopCommand().pending(), "pending=true");
        Asserts.eq("放行不动玩家 x", Fixed.px(w.player.x), 300 * 16);

        // ⑫ 同一门控页但列号非 0 → 这一帧不看表；相机滚过页边界后门控页早已过去。
        //    （1930+16=1946 → 解析器 2320 → 页 9、列 1；2304 = 相机页边界 → 页 10）
        World wb = new World(l44);
        wb.player.x = Fixed.of(300 * 16, 0);
        wb.player.y = Fixed.of(0xb0, 0);
        wb.player.playerState = Player.STATE_GROUND;
        wb.camera.setLeftBound(1946);
        Asserts.eq("相机 1946 → 解析器页仍是 9", wb.parserPage(), 9);
        Asserts.eq("相机 1946 → 列 1", wb.parserColumn(), 1);
        wb.stepLoopCommand();
        Asserts.eq("列号非 0 → 这一帧不判定", wb.loopBacks(), 0);
        Asserts.that("标志仍然挂着，等窗口回来", wb.loopCommand().pending(), "pending=false");
        wb.camera.setLeftBound(9 << 8);                 // 2304：相机刚跨进第 9 页
        Asserts.eq("相机页边界处解析器已到第 10 页", wb.parserPage(), 10);
        Asserts.eq("此时列号 7", wb.parserColumn(), 7);
        wb.stepLoopCommand();
        Asserts.eq("门控页 9 的窗口已过 → 不判定", wb.loopBacks(), 0);

        // ⑬ World 集成：同一位置 Y 差 1 像素 → 回卷四页 + 敌人流从头重解。
        World w2 = new World(l44);
        w2.player.x = Fixed.of(300 * 16, 0);
        w2.player.y = Fixed.of(0xb0 + 1, 0);
        w2.player.playerState = Player.STATE_GROUND;
        w2.camera.setLeftBound(1930);
        w2.stepLoopCommand();
        Asserts.eq("4-4 页 9 站错 → 回卷一次", w2.loopBacks(), 1);
        Asserts.eq("回卷取 AreaDataOfsLoopback[1] = $36", w2.loopBackOffset(), 0x36);
        Asserts.eq("相机退 4 页", w2.camera.leftBound(), 1930 - 1024);
        Asserts.eq("玩家退 4 页（1024px）", Fixed.px(w2.player.x), 300 * 16 - 1024);
        Asserts.eq("敌人流从头重解（offset 归零）", w2.enemySpawner().offset(), 0);
        Asserts.that("回卷清空敌人后按管位补种", w2.enemies.size() == countPiranhas(w2),
                "enemies=" + w2.enemies.size() + " piranhas=" + countPiranhas(w2));

        // ⑭ 回卷后相机退到 906（= 5*256-374），仍在第 0 列窗口内；但标志已被清，
        //    所以再判一次不会二次回卷（原版 InitLCmd 在回卷后清 LoopCommand）。
        Asserts.eq("回卷后解析器页 5、列 0", w2.parserPage() * 16 + w2.parserColumn(), 5 * 16);
        w2.player.y = Fixed.of(0xb1, 0);
        w2.stepLoopCommand();
        Asserts.eq("标志已清 → 同一窗口内不重复回卷", w2.loopBacks(), 1);

        // ⑮ 解析器位置口径本身：实测 ROM 里 CurrentPageLoc 在 camX=138 由 1 跳到 2、
        //    在 camX=395 由 2 跳到 3（tools/oracle_parser_page.py 跑 1-1 6000 帧的结论）。
        //    注意 camX=394 是那 6000 帧里唯一的拟合反例（ROM 给 2、模型给 3，因解析器
        //    落后一列后自纠），故边界点取 137/138 与 395 而非 394。
        World wp = new World(l44);
        int[][] pageMap = {{0, 1}, {137, 1}, {138, 2}, {393, 2}, {395, 3}};
        for (int[] pair : pageMap) {
            wp.camera.setLeftBound(pair[0]);
            Asserts.eq("camX=" + pair[0] + " → 解析器页", wp.parserPage(), pair[1]);
        }
        wp.camera.setLeftBound(138);
        Asserts.eq("camX=138 → 列 0", wp.parserColumn(), 0);
        wp.camera.setLeftBound(154);
        Asserts.eq("camX=154 → 列 1", wp.parserColumn(), 1);
        wp.camera.setLeftBound(1024);
        Asserts.eq("相机落在页内 118 像素处 → 列 7", wp.parserColumn(), 7);

        // ⑯ 端到端：让门控走**正常 step() 帧管线**（不直接调 stepLoopCommand），
        //    证明它不是只有合成调用才响的死代码。摆位用实测口径「页 9 第 0 列 = 相机 1930」。
        //    站对：y=$b0 正是表项 1（世界 3 / 页 9 / Y=$b0）→ 放行，什么都不动。
        World wk = new World(l44);
        wk.player.x = Fixed.of(1930 + 100, 0);
        wk.player.y = Fixed.of(0xb0, 0);
        wk.player.playerState = Player.STATE_GROUND;
        wk.camera.setLeftBound(1930);
        wk.step(Input.NONE);
        Asserts.eq("step() 管线：站对门控 → 不回卷", wk.loopBacks(), 0);
        Asserts.eq("step() 管线：放行后玩家 x 不动", Fixed.px(wk.player.x), 1930 + 100);
        Asserts.that("step() 管线：放行后标志清除", !wk.loopCommand().pending(), "pending=true");

        //    站错：同一页同一列，只把 Y 换成 $40（表项 0 的 Y，不属于页 9）→ 回卷四页。
        //    这是「走完整帧管线」比「直接调 stepLoopCommand」多覆盖的部分：回卷之后玩家与
        //    相机要一起退 1024px，且同一帧内不会因为退完又落回门控窗口而重复触发。
        World wj = new World(l44);
        wj.player.x = Fixed.of(1930 + 100, 0);
        wj.player.y = Fixed.of(0x40, 0);
        wj.player.playerState = Player.STATE_GROUND;
        wj.camera.setLeftBound(1930);
        Asserts.eq("摆位时解析器页 9、列 0", wj.parserPage() + "/" + wj.parserColumn(), "9/0");
        wj.step(Input.NONE);
        Asserts.eq("step() 管线：站错门控 → 回卷一次", wj.loopBacks(), 1);
        Asserts.eq("step() 管线：回卷把玩家退 4 页（1024px）",
                Fixed.px(wj.player.x), 1930 + 100 - 1024);
        Asserts.eq("step() 管线：回卷把相机退 4 页", wj.camera.leftBound(), 1930 - 1024);
        Asserts.eq("step() 管线：回卷后解析器落到第 5 页", wj.parserPage(), 5);

        //    列号非 0（相机 1946 → 列 1）→ 这一帧根本不判，哪怕 Y 站错也不回卷。
        World wc2 = new World(l44);
        wc2.player.x = Fixed.of(1946 + 100, 0);
        wc2.player.y = Fixed.of(0x40, 0);
        wc2.player.playerState = Player.STATE_GROUND;
        wc2.camera.setLeftBound(1946);
        wc2.step(Input.NONE);
        Asserts.eq("step() 管线：列号非 0 → 不判定", wc2.loopBacks(), 0);
        Asserts.that("step() 管线：不判定时标志仍挂着",
                wc2.loopCommand().pending(), "pending=false");
    }

    /** 数场上还活着的食人花（A11 杀食人花断言用）。 */
    private static int countPiranhas(World w) {
        int n = 0;
        for (Enemy e : w.enemies) {
            if (e instanceof PiranhaPlant) {
                n++;
            }
        }
        return n;
    }

    /**
     * 造一个带传输区入口的简化世界并返回触发后的 {@code WarpZoneControl}。
     *
     * <p>不依赖真实关卡数据：手工摆一个 39 号入口列，就能覆盖「世界/区域类型 → 编号」
     * 三档规则，真实数据只有「世界 1 + 地下」那一档（1-2）。
     */
    private static int warpZoneControlFor(int world, int areaType, int col) {
        Level lv = new Level(world, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false, 400, 0,
                java.util.List.<byte[]>of(), new TileMap(64, 16),
                java.util.List.<AreaDecoder.PipeSpot>of(), java.util.List.<Integer>of(),
                false, 0, java.util.List.<Frenzy.Entry>of(),
                java.util.List.of(col), areaType);
        World wo = new World(lv);
        wo.camera.setLeftBound(col << 4);
        wo.stepWarpZones();
        return wo.warpZoneControl();
    }

    /**
     * 管道换区（A13）：竖管下钻 → 奖励区 → 横管出管 → 回到主区，以及传输区竖管跳关。
     *
     * <p><b>这条链完全由关卡数据驱动，不是本工程编的</b>：
     * <ol>
     *   <li>1-1 的敌人/对象流（{@code E_GroundArea6}，asm:4612）首三字节
     *       {@code 1e c2 00} 是一条行 $0e，把 {@code AreaPointer} 改成 {@code $c2}、
     *       {@code EntrancePage} 改成 0（asm:8013-8035 ParseRow0e）；</li>
     *   <li>{@code $c2} 落到 {@code L_UndergroundArea3}（asm:5228，表头注释原文
     *       "underground bonus rooms area used in many levels"），它自己的流首三字节是
     *       {@code 1e a5 0a} → 世界 1 的出管指针 {@code $a5}、页号 10；</li>
     *   <li>{@code $a5} 与 1-1 自己的 {@code $25} 只差 d7/d5，落到的都是
     *       {@code AreaDataHOffsets[1] + 5 = 8}——「从哪进来，回哪去」靠的就是这个别名。</li>
     * </ol>
     */
    private static void pipeAreaChange() {
        System.out.println("[World] 管道换区：竖管下钻 / 奖励区 / 横管出管 / 传输区");

        // ① 指针别名：$c2 → 地下第 3 区；$a5 与 $25 同指一份关卡数据
        Asserts.eq("$c2 落到地下第 3 区（levelIndex 27）", AreaAddress.levelIndex(0xc2), 27);
        Asserts.eq("回程 $a5 与 1-1 的 $25 同区",
                AreaAddress.levelIndex(0xa5), AreaAddress.levelIndex(0x25));

        // ② 1-1 载入后行 $0e 生效（世界号必须是 0 基，否则 $1e 这条永远匹配不上）
        World w11 = new World(LevelLoader.load(1, 1, false), false);
        for (int i = 0; i < 3; i++) {
            w11.step(Input.NONE);
        }
        Asserts.eq("1-1 行 $0e 把 AreaPointer 改成 $c2", w11.areaPointer, 0xc2);
        Asserts.eq("1-1 行 $0e 把 EntrancePage 改成 0", w11.entrancePage, 0);

        // ③ 站到 col 57 的管口上按 ↓（双脚 metatile 必须正好是 $10/$11）
        World down = new World(LevelLoader.load(1, 1, false), false);
        down.player.x = Fixed.of(916, 0);                 // 左脚落 col 57、右脚落 col 58
        down.player.y = Fixed.of(60, 0);
        for (int i = 0; i < 40; i++) {
            down.step(Input.NONE);
        }
        Asserts.eq("管口左脚 metatile $10", down.player.footLeftTile, 0x10);
        Asserts.eq("管口右脚 metatile $11", down.player.footRightTile, 0x11);
        int yBefore = Fixed.px(down.player.y);
        down.step(DOWN);
        Asserts.eq("按 ↓ 进竖管子程序 $03", down.gameEngineSubroutine,
                World.SUB_VERTICAL_PIPE_ENTRY);
        Asserts.eq("竖管计时器 $30", down.changeAreaTimer, 0x30);
        // asm:12100 EnterVerticalPipe 只置计时器与子程序，本帧的位移已经走完；
        // 下沉从下一帧的 VerticalPipeEntry（asm:5684）开始，每帧 1px。
        Asserts.eq("进管当帧不移动", Fixed.px(down.player.y), yBefore);
        down.step(DOWN);
        Asserts.eq("过场里每帧下沉 1px", Fixed.px(down.player.y), yBefore + 1);
        Asserts.eq("计时器每帧减 1", down.changeAreaTimer, 0x2f);
        Asserts.eq("过场里不走常规物理（不下落加速）", down.player.vy, 0);
        for (int i = 0; i < 60 && down.pendingAreaChange == null; i++) {
            down.step(DOWN);
        }
        Asserts.that("钻完 48 帧挂上换区请求", down.pendingAreaChange != null,
                "pending=" + down.pendingAreaChange);
        Asserts.eq("目标指针 $c2", down.pendingAreaChange.areaPointer, 0xc2);
        Asserts.eq("目标页号 0", down.pendingAreaChange.entrancePage, 0);
        Asserts.eq("竖管进入方式 alt=1", down.pendingAreaChange.altEntranceControl, 1);
        Asserts.eq("目标世界沿用 1", down.pendingAreaChange.world, 1);

        // ④ 装饰管（管口 $12/$13）按 ↓ 不换区：1-1 的 col 28 是装饰管
        World deco = new World(LevelLoader.load(1, 1, false), false);
        deco.player.x = Fixed.of(28 * 16 + 4, 0);
        deco.player.y = Fixed.of(60, 0);
        for (int i = 0; i < 40; i++) {
            deco.step(Input.NONE);
        }
        Asserts.eq("装饰管管口 metatile $12/$13", deco.player.footLeftTile, 0x12);
        deco.step(DOWN);
        Asserts.eq("装饰管按 ↓ 不进管子程序", deco.gameEngineSubroutine, World.SUB_PLAYER_CTRL);
        Asserts.eq("装饰管不设计时器", deco.changeAreaTimer, 0);

        // ⑤ 换区落地：alt=1 在当帧就交还常规控制，玩家从屏顶 $20 掉进奖励区
        World bonus = new World(LevelLoader.loadByPointer(0, 0xc2, 1, false), false, 1, 0);
        Asserts.eq("奖励区起始屏 = EntrancePage", bonus.camera.leftBound(), 0);
        Asserts.eq("竖管进入的出生 X = $18", Fixed.px(bonus.player.x), 0x18);
        Asserts.eq("竖管进入的出生 Y = $20", Fixed.px(bonus.player.y), 0x20);
        Asserts.eq("换区后先进 PlayerEntrance", bonus.gameEngineSubroutine,
                World.SUB_PLAYER_ENTRANCE);
        bonus.step(Input.NONE);
        Asserts.eq("alt=1 当帧交还控制（asm:5497-5505）", bonus.gameEngineSubroutine,
                World.SUB_PLAYER_CTRL);
        for (int i = 0; i < 120; i++) {
            bonus.step(Input.NONE);
        }
        Asserts.eq("掉到奖励区地面 y=176", Fixed.px(bonus.player.y), 176);
        Asserts.eq("奖励区解析出自己的回程指针 $a5", bonus.areaPointer, 0xa5);
        Asserts.eq("回程页号 10", bonus.entrancePage, 10);
        Asserts.that("奖励区里没被误判掉坑", bonus.player.life == Player.Life.ALIVE,
                "life=" + bonus.player.life);

        // ⑥ 走到横管口（$1f/$6c）换区：相机在首屏 → 计时器取 $a0 那一档
        World side = new World(LevelLoader.loadByPointer(0, 0xc2, 1, false), false, 1, 0);
        side.player.x = Fixed.of(176, 0);                  // 站在平台右边空地上（列 11）
        side.player.y = Fixed.of(176, 0);
        for (int i = 0; i < 20; i++) {
            side.step(Input.NONE);
        }
        int f = 0;
        while (side.gameEngineSubroutine != World.SUB_SIDE_PIPE_ENTRY && f < 200) {
            side.step(RIGHT);
            f++;
        }
        Asserts.eq("撞到横管口进子程序 $02", side.gameEngineSubroutine,
                World.SUB_SIDE_PIPE_ENTRY);
        Asserts.eq("相机停在首屏 → 换区计时器 $a0", side.changeAreaTimer, 0xa0);
        while (side.pendingAreaChange == null && f < 400) {
            side.step(RIGHT);
            f++;
        }
        Asserts.that("横管换区请求", side.pendingAreaChange != null,
                "pending=" + side.pendingAreaChange);
        Asserts.eq("横管进入方式 alt=2", side.pendingAreaChange.altEntranceControl, 2);
        Asserts.eq("横管目标 = 1-1 的数据（$a5）", side.pendingAreaChange.areaPointer, 0xa5);
        Asserts.eq("横管目标页 10", side.pendingAreaChange.entrancePage, 10);

        // ⑦ 回到 1-1：相机落在第 10 屏，从 $f0 一帧 1px 升到 $90 再交还控制
        World.AreaChange ch = side.pendingAreaChange;
        World back = new World(
                LevelLoader.loadByPointer(ch.world - 1, ch.areaPointer, ch.stage, ch.hidden1UpFlag),
                ch.hidden1UpFlag, ch.altEntranceControl, ch.entrancePage);
        Asserts.eq("回程世界 1", ch.world, 1);
        Asserts.eq("回程相机落在第 10 屏", back.camera.leftBound(), 10 << 8);
        Asserts.eq("横管出来的出生 X = 页 10 + $38", Fixed.px(back.player.x), (10 << 8) + 0x38);
        Asserts.eq("横管出来的出生 Y = $f0", Fixed.px(back.player.y), 0xf0);
        int rise = 0;
        while (back.gameEngineSubroutine == World.SUB_PLAYER_ENTRANCE && rise < 300) {
            back.step(Input.NONE);
            rise++;
        }
        Asserts.eq("升起帧数 = $f0 - $90", rise, 0x60);
        Asserts.eq("升到 $90 交还控制", Fixed.px(back.player.y), 0x90);
        Asserts.that("升起期间不判掉坑", back.player.life == Player.Life.ALIVE,
                "life=" + back.player.life);
        // 落点就在 1-1 第 10 屏那根横管口里（col 163 的 $05/$06 是管口）
        Asserts.eq("回程落点站在管口 metatile 上",
                back.tileMap.tileAt((Fixed.px(back.player.x) >> 4), 9), 0x12);

        // ⑧ 传输区竖管：WarpZoneControl≠0 时不换区，直接跳到目标世界第 1 关
        World warp = new World(LevelLoader.load(1, 1, false), false);
        warp.player.x = Fixed.of(916, 0);
        warp.player.y = Fixed.of(60, 0);
        for (int i = 0; i < 40; i++) {
            warp.step(Input.NONE);
        }
        warp.warpZoneControl = 0x04;                       // 1-2 的传输区
        warp.step(DOWN);
        Asserts.eq("传输区竖管仍走子程序 $03", warp.gameEngineSubroutine,
                World.SUB_VERTICAL_PIPE_ENTRY);
        for (int i = 0; i < 60 && warp.pendingAreaChange == null; i++) {
            warp.step(DOWN);
        }
        Asserts.that("传输区换区请求", warp.pendingAreaChange != null,
                "pending=" + warp.pendingAreaChange);
        Asserts.eq("右侧管 → 世界 2（WarpZoneNumbers 世界 1 行第 3 个）",
                warp.pendingAreaChange.world, 2);
        Asserts.eq("跳到目标世界第 1 关", warp.pendingAreaChange.stage, 1);
        Asserts.eq("传输区用常规进入 alt=0", warp.pendingAreaChange.altEntranceControl, 0);
        Asserts.eq("传输区目标指针 = 目标关自己的", warp.pendingAreaChange.areaPointer,
                LevelLoader.areaPointer(2, 1));
        Asserts.that("传输区强制置 Hidden1UpFlag（asm:12322）",
                warp.pendingAreaChange.hidden1UpFlag, "flag=" + warp.pendingAreaChange.hidden1UpFlag);
    }

    private static final Input DOWN =
            new Input(false, false, false, true, false, false);
    private static final Input RIGHT =
            new Input(false, true, false, false, false, false);

    /**
     * 造一个「藤砖在图里 + 空对象流」的世界：第 4 列第 3 行放指定 metatile。
     *
     * <p>时间给 400 而不是 0：{@code timeLimit=0} 的关卡在第 23 帧左右就会
     * {@code killPlayer()}（{@code stepGameTimer}），跑帧的用例会被误判成「玩家莫名死亡」。
     */
    private static World vineWorld(int metatile) {
        TileMap map = new TileMap(16, 16);
        if (metatile != 0) {
            map.setTile(4, 3, metatile, TileMap.Collision.BREAKABLE);
        }
        Level lv = new Level(1, 1, Level.Background.OVERWORLD, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 400, 0, java.util.List.<byte[]>of(), map,
                java.util.List.<AreaDecoder.PipeSpot>of(), java.util.List.<Integer>of(),
                false, 0, java.util.List.<Frenzy.Entry>of());
        return new World(lv);
    }

    private static World frenzyWorld(Level.Background bg, java.util.List<Frenzy.Entry> schedule) {
        TileMap map = new TileMap(32, 13);
        for (int c = 0; c < map.width(); c++) {
            map.setTile(c, 12, 0x25, TileMap.Collision.SOLID);
        }
        Level lv = new Level(3, 4, bg, Camera.ScrollLock.NONE, Level.Exit.AXE, false,
                400, 0, java.util.List.<byte[]>of(), map,
                java.util.List.<AreaDecoder.PipeSpot>of(), java.util.List.<Integer>of(),
                false, 0, schedule);
        World w = new World(lv);
        w.player.x = 128 * Fixed.PIXEL;                 // 别让出生点贴左缘，否则飞鱼一出场就被回收
        return w;
    }

    private static int flyingCount(World w) {
        int n = 0;
        for (Enemy e : w.enemies) {
            if (e instanceof CheepCheep c && c.kind() == CheepCheep.Kind.FLYING) {
                n++;
            }
        }
        return n;
    }

    private static CheepCheep firstFlying(World w) {
        for (Enemy e : w.enemies) {
            if (e instanceof CheepCheep c && c.kind() == CheepCheep.Kind.FLYING) {
                return c;
            }
        }
        return null;
    }

    private static BulletBill firstBill(World w) {
        for (Enemy e : w.enemies) {
            if (e instanceof BulletBill b) {
                return b;
            }
        }
        return null;
    }

    /**
     * 存档：编码/解析的宽容性 + 落盘往返。
     *
     * <p>这里的断言都盯着「坏数据不许把游戏搞崩」这一条：存档是锦上添花的功能，
     * 一个手改坏的文件、一个只读目录，都必须降级成「没有存档」而不是抛异常。
     */
    private static void saveData() {
        System.out.println("[Save] 编码与解码");

        SaveData d = new SaveData(4, 3, 12345);
        Asserts.eq("encode 单行", d.encode(), "world=4;stage=3;topScore=12345\n");
        Asserts.eq("往返 world", SaveData.decode(d.encode()).continueWorld, 4);
        Asserts.eq("往返 stage", SaveData.decode(d.encode()).continueStage, 3);
        Asserts.eq("往返 topScore", SaveData.decode(d.encode()).topScore, 12345);

        // fresh：无进度，hasContinue 为 false
        Asserts.that("fresh 没有可续进度", !SaveData.fresh().hasContinue(), "fresh 不该有进度");
        Asserts.eq("fresh 关卡号是第 1 关", SaveData.fresh().continueStage, SaveData.FIRST_STAGE);
        Asserts.eq("fresh 最高分 0", SaveData.fresh().topScore, 0);
        Asserts.eq("NO_CONTINUE 为 0", SaveData.NO_CONTINUE, 0);

        // 关卡号上限必须与关卡表一致：改了 LevelLoader.STAGES 忘了改这里，
        // 夹紧就会静默截掉最后一个关卡的续关点（表现为「在 1-4 死光、续关回到 1-3」）。
        Asserts.eq("MAX_STAGE 与关卡表一致",
                SaveData.MAX_STAGE, model.LevelLoader.STAGES);

        // 只升不降：withTopScore 取大值，且不许把续关点弄丢
        Asserts.eq("最高分只升", d.withTopScore(999).topScore, 12345);
        Asserts.eq("最高分可升", d.withTopScore(20000).topScore, 20000);
        Asserts.eq("取大最高分不丢关卡号", d.withTopScore(20000).continueStage, 3);
        Asserts.eq("取大最高分不丢世界号", d.withTopScore(20000).continueWorld, 4);

        // 续关点：withContinuePoint 同时改 world+stage
        Asserts.eq("续关点带关卡号",
                SaveData.fresh().withContinuePoint(2, 4).continueStage, 4);
        Asserts.eq("续关点带世界号",
                SaveData.fresh().withContinuePoint(2, 4).continueWorld, 2);
        // 旧签名只给世界号 → 关卡号退回第 1 关（等价原版 GoContinue 的 AreaNumber=0）
        Asserts.eq("withContinueWorld 关卡号归 1",
                d.withContinueWorld(6).continueStage, SaveData.FIRST_STAGE);

        // 越界夹紧：世界号 0-8、关卡号 1-4
        Asserts.eq("world 99 夹到 8", SaveData.decode("world=99").continueWorld, 8);
        Asserts.eq("world -3 夹到 0", SaveData.decode("world=-3").continueWorld, 0);
        Asserts.eq("stage 99 夹到 4", SaveData.decode("stage=99").continueStage, SaveData.MAX_STAGE);
        Asserts.eq("stage 0 夹到 1", SaveData.decode("stage=0").continueStage, SaveData.FIRST_STAGE);
        Asserts.eq("stage -5 夹到 1", SaveData.decode("stage=-5").continueStage, SaveData.FIRST_STAGE);
        Asserts.eq("topScore 负数夹到 0", SaveData.decode("topScore=-7").topScore, 0);

        // 宽容策略：坏字段跳过、缺字段用默认、完全读不懂 → fresh
        Asserts.eq("缺 world 用 0", SaveData.decode("topScore=50").continueWorld, 0);
        // 旧版存档（没有 stage 字段）必须照样能读，且续到第 1 关
        Asserts.eq("旧格式缺 stage 用 1",
                SaveData.decode("world=3;topScore=99\n").continueStage, SaveData.FIRST_STAGE);
        Asserts.eq("旧格式其余字段不受影响",
                SaveData.decode("world=3;topScore=99\n").continueWorld, 3);
        Asserts.eq("坏字段跳过，好字段生效",
                SaveData.decode("world=abc;topScore=77").topScore, 77);
        Asserts.eq("stage 坏值不影响 world",
                SaveData.decode("world=5;stage=xyz").continueWorld, 5);
        Asserts.eq("null → fresh", SaveData.decode(null).continueWorld, SaveData.NO_CONTINUE);
        Asserts.eq("空串 → fresh", SaveData.decode("").topScore, 0);
        Asserts.eq("乱码 → fresh", SaveData.decode("###").topScore, 0);
        Asserts.eq("只有换行的多行也认",
                SaveData.decode("world=3\nstage=2\ntopScore=9\n").topScore, 9);
        Asserts.eq("多行也认 stage",
                SaveData.decode("world=3\nstage=2\ntopScore=9\n").continueStage, 2);
        // 键顺序无关，且未知键忽略（将来加字段不破坏旧程序）
        Asserts.eq("键顺序无关",
                SaveData.decode("topScore=1;stage=4;world=8;foo=9").continueStage, 4);

        System.out.println("[Save] 落盘往返");

        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("smb-save-test");
            java.nio.file.Path file = dir.resolve("save.txt");

            // 不存在的文件 → fresh（第一次启动就是这个状态）
            Asserts.eq("无文件 → fresh",
                    SaveStore.load(file).continueWorld, SaveData.NO_CONTINUE);

            Asserts.that("写入成功", SaveStore.save(file, new SaveData(5, 3, 4242)),
                    "临时目录应可写");
            SaveData back = SaveStore.load(file);
            Asserts.eq("读回 world", back.continueWorld, 5);
            Asserts.eq("读回 stage", back.continueStage, 3);
            Asserts.eq("读回 topScore", back.topScore, 4242);

            // 覆盖写：旧值 5 必须被 3 取代（不是追加）
            SaveStore.save(file, new SaveData(3, 4242));
            Asserts.eq("覆盖写生效", SaveStore.load(file).continueWorld, 3);
            // 两参构造的 stage 是 1，读回应把上一轮的 3 顶掉——证明覆盖写没把旧行留着
            Asserts.eq("覆盖写也换掉关卡号",
                    SaveStore.load(file).continueStage, SaveData.FIRST_STAGE);
            Asserts.eq("文件仍是单行",
                    java.nio.file.Files.readString(file).trim().indexOf('\n'), -1);

            // 临时文件不该留下
            Asserts.that(".tmp 已清理",
                    !java.nio.file.Files.exists(dir.resolve("save.txt.tmp")),
                    "原子替换后临时文件应消失");

            // 坏文件 → fresh，且不抛
            java.nio.file.Files.writeString(file, "garbage\u0000binary");
            Asserts.eq("坏文件 → fresh",
                    SaveStore.load(file).continueWorld, SaveData.NO_CONTINUE);

            // 目标是目录而不是文件 → 读成 fresh、写返回 false，都不抛
            java.nio.file.Path asDir = dir.resolve("adir");
            java.nio.file.Files.createDirectory(asDir);
            Asserts.eq("目录当存档 → fresh",
                    SaveStore.load(asDir).continueWorld, SaveData.NO_CONTINUE);
            Asserts.that("写不进去返回 false", !SaveStore.save(asDir, new SaveData(2, 1)),
                    "目录不可写应降级为 false");
        } catch (java.io.IOException e) {
            Asserts.that("存档测试自身不该踩 IO 异常", false, e.toString());
        } finally {
            if (dir != null) {
                try (var walk = java.nio.file.Files.walk(dir)) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                        try {
                            java.nio.file.Files.deleteIfExists(p);
                        } catch (java.io.IOException ignored) {
                            // 清理失败不影响断言结果
                        }
                    });
                } catch (java.io.IOException ignored) {
                    // 同上
                }
            }
        }

        // -Dsmb.save 覆盖优先级（不落盘，只看路径解析）
        String old = System.getProperty(SaveStore.PATH_PROPERTY);
        try {
            System.setProperty(SaveStore.PATH_PROPERTY, "/tmp/x-save");
            Asserts.eq("PATH_PROPERTY 生效",
                    SaveStore.defaultPath().toString(), "/tmp/x-save");
            System.setProperty(SaveStore.PATH_PROPERTY, "  ");
            Asserts.that("空白属性退回 HOME",
                    SaveStore.defaultPath().toString()
                            .endsWith(".mario-java-save"),
                    "预期 $HOME/.mario-java-save，实际 " + SaveStore.defaultPath());
        } finally {
            if (old == null) {
                System.clearProperty(SaveStore.PATH_PROPERTY);
            } else {
                System.setProperty(SaveStore.PATH_PROPERTY, old);
            }
        }
    }

    private static int swimCount(World w) {
        int n = 0;
        for (Enemy e : w.enemies) {
            if (e instanceof CheepCheep c && c.kind() != CheepCheep.Kind.FLYING) {
                n++;
            }
        }
        return n;
    }

}
