package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 一局游戏的世界状态与<b>帧循环</b>（02-architecture.md §3）。
 *
 * <p>逻辑步长恒为 1/60，与显示器刷新率无关；{@link #step(Input)} <b>不接受 dt</b>
 * ——这是本项目与 cannon-bee 的刻意不同（04-detailed-design.md §1.3）。
 *
 * <p><b>10 个步骤的顺序即语义，不可随意调整</b>：原版中「先移动再判定」与
 * 「先判定再移动」在某些边界帧结果不同，差分测试会暴露这类偏差。
 *
 * <p>P0 阶段：流程骨架完整可跑，涉及未核准数值的步骤内部抛
 * {@link UnsupportedOperationException}。为让「帧循环顺序」本身可自测，
 * 各步骤都是可覆写方法（见 {@code SelfTest#frameOrder}）。
 */
public class World {

    /** 帧内产生的事件（音效、计分、HUD 变更），由渲染/音频层消费后清空。 */
    public static final class Event {
        public enum Type { SOUND, SCORE, HUD }

        public final Type type;
        public final String detail;

        public Event(Type type, String detail) {
            this.type = type;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return type + ":" + detail;
        }
    }

    public final Player player;
    public final Camera camera;
    public final TileMap tileMap;
    public final Level level;

    /** 敌人列表，顺序即导出顺序（差分测试按固定顺序比对，见 04 §9.2）。 */
    public final List<Enemy> enemies = new ArrayList<>();

    /** 浮空数字（踩敌得分提示），对应原版 6 槽位的 {@code FloateyNum_*}（asm:1284）。 */
    public final List<FloateyNum> floateyNums = new ArrayList<>();

    /** 关卡剩余时间（游戏内单位）。初值取自关卡头部 GameTimerSetting。 */
    public int timeLeft;

    /** 金币计数（HUD，需求 S-02）。 */
    public int coins;

    /** 分数（HUD，需求 S-02）。 */
    public int score;

    /** 剩余命数（HUD，需求 S-03）。 */
    public int lives = 3;

    /**
     * 连踩计数 = 原版 {@code StompChainCounter}（{@code $0484}）。
     * 每踩一个 +1（asm:11503），玩家落地即清零（asm:12021）。
     */
    public int stompChainCounter;

    /** 是否已通关（旗杆演出走完，或触到斧头）。 */
    public boolean levelComplete;

    /**
     * 游戏引擎子程序号，照 asm:5470 {@code GameRoutines} 表。
     *
     * <p>原版用这一个字节决定「这一帧跑哪段玩家控制逻辑」。它同时是两处门控的依据：
     * <ul>
     *   <li>asm:6441 {@code RunGameTimer}：子程序号 &lt; {@link #SUB_CTRL_THRESHOLD} 时
     *       计时器<b>完全不递减</b>（过关演出期间时间冻住）；</li>
     *   <li>asm:11897 {@code PlayerCtrlRoutine} 是常规物理的入口。</li>
     * </ul>
     */
    public static final int SUB_CTRL_THRESHOLD = 8;

    /** 常规玩家控制，asm:5470 表下标 8 {@code PlayerCtrlRoutine}。 */
    public static final int SUB_PLAYER_CTRL = 8;

    /** 旗杆下滑，asm:5470 表下标 4 {@code FlagpoleSlide}。 */
    public static final int SUB_FLAGPOLE_SLIDE = 4;

    /** 走向城堡，asm:5470 表下标 5 {@code PlayerEndLevel}。 */
    public static final int SUB_PLAYER_END_LEVEL = 5;

    /** 受伤闪烁，asm:5470 表下标 $0a {@code PlayerInjuryBlink}。 */
    public static final int SUB_PLAYER_INJURY_BLINK = 0x0a;

    /**
     * 受伤无敌计时初值，asm:11410-11411 {@code lda #$08 / sta InjuryTimer}。
     *
     * <p>单位不是帧：它属区间计时器，每 21 帧才减 1，故 8 个单位约 168 帧（≈2.8 秒）。
     */
    public static final int INJURY_TIMER_INIT = 8;

    /** 主计时控制初值，asm:11419-11420 {@code ldy #$ff / sty TimerControl}。 */
    static final int TIMER_CONTROL_INIT = 0xff;

    /** 闪烁前段的冻结上界，asm:5747 {@code cmp #$f0}：主计时控制 ≥ 此值时玩家操作被冻结。 */
    static final int BLINK_FREEZE_BOUND = 0xf0;

    /** 闪烁收尾的精确时刻，asm:5749 {@code cmp #$c8}。 */
    static final int BLINK_END = 0xc8;

    /** 区间计时器重置值，asm:793 {@code lda #$14}。 */
    static final int INTERVAL_TIMER_CTRL = 0x14;

    /**
     * 点数控制码 → 实际分值。
     *
     * <p>原版不直接存分，存的是「往第几位加几」（asm:1279 {@code ScoreUpdateData}），
     * 高位是分数位、低位是加数；再配合 asm:1263 {@code FloateyNumTileData} 的显示文本，
     * 可逐项对出这张表。第 {@code $0b} 档不是分数而是 1UP（asm:1299-1303），故不在此表。
     */
    static final int[] FLOATEY_POINTS = {0, 100, 200, 400, 500, 800, 1000, 2000, 4000, 5000, 8000};

    /** 当前子程序号，初值即常规控制。 */
    public int gameEngineSubroutine = SUB_PLAYER_CTRL;

    /**
     * 通关演出阶段，照 asm:5811 {@code FlagpoleSlide} / asm:5826 {@code PlayerEndLevel}。
     *
     * <p>{@code NONE} 走常规物理；{@code SLIDE} 挂杆下滑；{@code WALK} 强制右行走向城堡；
     * {@code DONE} 已通关。
     */
    public enum ExitPhase { NONE, SLIDE, WALK, DONE }

    public ExitPhase exitPhase = ExitPhase.NONE;

    /** 旗杆所在列（tile 坐标），无旗杆关卡为 -1。惰性扫描一次。 */
    private int flagpoleColumn = -1;
    private boolean flagpoleScanned;

    /** 城堡关斧头所在列，无斧头为 -1。斧头固定在第 {@link #AXE_ROW} 行。惰性扫描一次。 */
    private static final int AXE_ROW = 6;
    private int axeCol = -1;
    private boolean axeScanned;

    /** 计时控制：每 {@link Tuning#GAME_TIMER_CTRL} 帧减 1 个游戏内时间单位。 */
    private int gameTimerCtrl = Tuning.GAME_TIMER_CTRL;

    /**
     * 主计时控制，asm:79 {@code TimerControl = $0747}。
     *
     * <p>非 0 时<b>所有</b>计时器停摆，本值每帧自减（asm:786-789）。受伤闪烁与死亡动画
     * 都靠它冻结时间：受伤时置 {@link #TIMER_CONTROL_INIT}，减到 {@link #BLINK_END}
     * 时由 {@code PlayerInjuryBlink} 收尾归零（asm:5749-5777）。
     */
    public int timerControl;

    /**
     * 区间计时器控制，asm:80 {@code IntervalTimerControl = $077f}。
     *
     * <p>减到负数时，下标超过 {@code $14} 的「区间计时器」才递减一次，随后重置为 {@code $14}
     * （asm:790-795），周期 21 帧。玩家的 {@link Player#injuryTimer} 就是区间计时器。
     */
    int intervalTimerControl = INTERVAL_TIMER_CTRL;

    /**
     * 连踩容错计时 = 原版 {@code StompTimer}（{@code $0791}）。
     *
     * <p>它是<b>帧计时器</b>（{@code $0791 - $0780 = $11}，下标 ≤ {@code $14}），每帧减 1。
     * 两个作用：踩敌时与连踩计数相加得出点数控制码（asm:11504-11507）；
     * 非零时即使玩家没在下落也允许踩（asm:11389-11390）。
     */
    public int stompTimer;

    /** 本帧入队的事件。渲染层消费后应清空。 */
    public final List<Event> events = new ArrayList<>();

    /** 敌人对象流解析器，逐帧按「进入屏幕右边界」投放敌人（照 asm:7887 ProcessEnemyData）。 */
    private final EnemySpawner enemySpawner;

    /** 帧计数器。从 0 开始，每帧 +1。 */
    private int frame;

    /** 上一帧输入，用于算「按下沿」。 */
    private Input prevInput = Input.NONE;

    /** 本帧输入。 */
    private Input currentInput = Input.NONE;

    /**
     * 玩家出生横坐标表，asm:2816-2818 {@code PlayerStarting_X_Pos}。
     * 原版按 {@code AltEntranceControl} 取下标（asm:2851-2857）；本项目尚未实现
     * 管道/垂直进入等替代入口，恒取 0 → $28（40px）。
     */
    private static final int[] PLAYER_START_X = {0x28, 0x18, 0x38, 0x28};

    /**
     * 玩家出生纵坐标表，asm:2823-2826 {@code PlayerStarting_Y_Pos}。
     * 原版按 {@code PlayerEntranceCtrl} 取下标（asm:2851-2860）。
     * 1-1 的头字节是 $50（asm:4957），d5-d3 = 2 → $b0，即站在地面上沿。
     */
    private static final int[] PLAYER_START_Y = {0x00, 0x20, 0xb0, 0x50, 0x00, 0x00, 0xb0, 0xb0, 0xf0};

    public World(Level level) {
        this.level = level;
        this.tileMap = level.tileMap();
        this.camera = new Camera(level.scrollLockType());
        this.player = new Player();
        placePlayerAtStart(level.playerEntrance());
        this.enemySpawner = new EnemySpawner(enemyData(level), level.world());
        this.timeLeft = level.timeLimit();
    }

    /**
     * 按关卡头的进入方式放置玩家，照 asm:2851-2860。
     *
     * <p>缺了这一步，{@link Player} 的 x/y 停在默认值 0，玩家会被画在屏幕左上角、
     * 并且卡在天空里落不下来——这一条是「画面完全不像原版」的直接原因之一。
     */
    private void placePlayerAtStart(int entranceCtrl) {
        int col = PLAYER_START_X[0];
        int row = (entranceCtrl >= 0 && entranceCtrl < PLAYER_START_Y.length)
                ? PLAYER_START_Y[entranceCtrl]
                : PLAYER_START_Y[0];
        player.x = Fixed.of(col, 0);
        player.y = Fixed.of(row, 0);
    }

    /** 取关卡携带的敌人对象流；缺数据时返回空流（不抛异常，便于无敌人关卡自理）。 */
    private static byte[] enemyData(Level level) {
        List<byte[]> raw = level.rawObjectTable();
        if (raw.size() < 2) {
            return new byte[] {(byte) EnemySpawner.TERMINATOR};
        }
        return raw.get(1);
    }

    public int frame() { return frame; }

    public Input currentInput() { return currentInput; }

    public Input prevInput() { return prevInput; }

    /**
     * 单帧推进。顺序以 02-architecture.md §3 的 10 步为骨架，
     * 另按反汇编补入两处被省略的时序：逐帧计时器（asm:786-800）与受伤闪烁子程序（asm:5745）。
     *
     * @param in 本帧输入，本帧内不可变
     */
    public void step(Input in) {
        // 1. 读输入
        stepInput(in);
        // 1.5 计时器递减（主计时控制 + 区间计时器，asm:786-800）
        stepTimers();
        // 1.6 受伤闪烁子程序（asm:5745 PlayerInjuryBlink）
        stepInjuryBlink();
        // 2. 玩家状态机推进（物理积分 → 碰撞解算 → 状态转移）
        stepPlayer();
        // 3. 摄像机跟随与锁屏
        stepCamera();
        // 4. 瓦片地图滚动（按摄像机边界裁切）
        stepScroll();
        // 5. 敌人逐只推进（各自计时器）
        stepEnemies();
        // 6. 敌人碰撞判定 —— 隔帧生效（需求 R3.2）
        if (shouldResolveEnemyCollision()) {
            stepEnemyCollision();
        }
        // 6.2 浮空数字推进（踩敌得分在 5 帧后才真正落账，asm:1284）
        stepFloateyNums();
        // 6.5 顶块反应（砖块击碎 / 问号块出物 / 金币）
        stepBlockBump();
        // 7. 道具/特效推进
        stepItems();
        // 8. 实体间碰撞（玩家×敌人、玩家×道具、火球×敌人）
        stepEntityCollision();
        // 9. 事件入队（音效、计分、HUD 变更）
        stepEvents();
        // 10. 通关判定（旗杆 / 城堡斧头，需求 L-06）
        //     必须排在计时器之前：原版 asm:5334 FlagpoleRoutine 先于 asm:5335 RunGameTimer，
        //     抓杆后子程序号被改成 4，计时器这一帧就直接冻结、不再递减。
        stepLevelExit();
        // 11. 关卡计时递减
        stepTimer();
        // 12. 帧计数 +1
        stepFrameCount();
    }

    // ---- 以下各步骤拆开，便于自测验证「顺序」，也便于后续按需覆写 ----

    protected void stepInput(Input in) {
        prevInput = currentInput;
        currentInput = in == null ? Input.NONE : in;
    }

    /**
     * 计时器递减，照 asm:783-800。
     *
     * <pre>
     * 主计时控制非 0 → 自减，结果仍非 0 则本帧所有计时器都停摆；
     * 结果归 0 时这一帧照常递减。
     * 区间计时器控制自减到负数 → 区间计时器（含 InjuryTimer）递减一次，控制重置为 $14。
     * </pre>
     *
     * <p>因此普通计时器每帧减 1，受伤无敌计时每 21 帧减 1。
     */
    protected void stepTimers() {
        if (timerControl != 0) {
            timerControl--;
            if (timerControl != 0) {
                return;
            }
        }
        intervalTimerControl--;
        if (intervalTimerControl < 0) {
            intervalTimerControl = INTERVAL_TIMER_CTRL;
            if (player.injuryTimer > 0) {
                player.injuryTimer--;
            }
        }
        // 帧计时器（下标 ≤ $14）：asm:796-799 遇到 0 就跳过，不下溢。
        if (stompTimer > 0) {
            stompTimer--;
        }
    }

    /**
     * 受伤闪烁子程序，照 asm:5745 {@code PlayerInjuryBlink}。
     *
     * <p>主计时控制 ≥ {@code $f0} 的前 16 帧冻结玩家操作（asm:5748 {@code ExitBlink}）；
     * 恰好减到 {@code $c8} 时收尾：主计时控制归零、子程序号回到常规控制
     * （asm:5773 {@code DonePlayerTask}）；其余帧照常跑玩家控制。
     */
    protected void stepInjuryBlink() {
        if (gameEngineSubroutine != SUB_PLAYER_INJURY_BLINK) {
            return;
        }
        if (timerControl == BLINK_END) {
            timerControl = 0;
            gameEngineSubroutine = SUB_PLAYER_CTRL;
        }
    }

    /** 受伤闪烁前段是否处于操作冻结（asm:5747-5748）。 */
    public boolean blinkFreezesControl() {
        return gameEngineSubroutine == SUB_PLAYER_INJURY_BLINK
                && timerControl >= BLINK_FREEZE_BOUND;
    }

    protected void stepPlayer() {
        if (exitPhase == ExitPhase.SLIDE) {
            // 滑杆期间位置由 stepLevelExit 逐帧驱动（asm:5811 FlagpoleSlide），
            // 这一帧不跑常规物理，否则下坠与重力会互相打断。
            return;
        }
        if (blinkFreezesControl()) {
            // 受伤闪烁前 16 帧：原版直接离开，不跑 PlayerCtrlRoutine（asm:5748）。
            return;
        }
        // 通关演出期间强制右行，等价原版 AutoControlPlayer 写入 #$01（asm:5835）。
        // 上一帧输入同样给演出输入，避免真实的按下沿在这里触发跳跃/暂停。
        Input in = exitPhase == ExitPhase.WALK ? EXIT_WALK_INPUT : currentInput;
        Input prev = exitPhase == ExitPhase.WALK ? EXIT_WALK_INPUT : prevInput;
        // 未核准时 Player.step 内部会先抛 IllegalStateException
        player.step(in, prev, this);
        if (player.landedThisFrame) {
            // asm:12021 LandPlyr：落地即清零连踩计数，连击链断掉。
            stompChainCounter = 0;
        }
    }

    protected void stepCamera() {
        camera.update(player, tileMap, frame);
    }

    protected void stepScroll() {
        Tuning.requireApproved();
        // 本移植的 TileMap 持有**整关**瓦片数组（见 TileMap 构造），碰撞按世界坐标直接查表，
        // 因此没有原版 Block_Buffer_1/2 那种「有限缓冲需要逐列填装」的动作。
        // 原版缓冲滚动只影响「哪些列已载入」，不影响物理结果；
        // 若后续要做逐字节 RAM 级差分，这里才需要复刻缓冲填装（需 ROM 真值，见 docs/05 §7）。
        // 当前职责：确认物理已放行，避免静默跳过本步骤。
    }

    protected void stepEnemies() {
        spawnDueEnemies();
        for (Enemy e : enemies) {
            if (e.alive()) {
                e.step(this);
            }
        }
        enemies.removeIf(e -> !e.alive());
    }

    /**
     * 按屏幕右边界投放敌人，照 asm:7887 {@code ProcessEnemyData} 的槽位语义。
     *
     * <p>原版每帧只在有空槽时解析一个对象；{@link EnemySpawner#next} 返回空列表
     * 且 {@code offset()} 未前进表示「对象还在屏幕外」，本帧不消费。
     */
    private void spawnDueEnemies() {
        if (enemySpawner.exhausted()) {
            return;
        }
        int slotsUsed = enemies.size();
        int rightEdgePx = camera.leftBound() + 256;   // 屏幕宽 256px
        int rightPage = rightEdgePx >>> 8;
        int rightX = rightEdgePx & 0xff;
        for (EnemySpawner.Spawn s : enemySpawner.next(slotsUsed, rightPage, rightX, false, false)) {
            Enemy e = createEnemy(s);
            if (e != null) {
                enemies.add(e);
            }
        }
    }

    /** 把 {@link EnemySpawner.Spawn} 映射成具体敌人实现。未支持的对象返回 null（静默跳过）。 */
    private static Enemy createEnemy(EnemySpawner.Spawn s) {
        int px = s.worldX * Fixed.PIXEL;
        return switch (s.id) {
            case EnemySpawner.GOOMBA -> new Goomba(px, s.y);
            case EnemySpawner.GREEN_KOOPA -> new Koopa(px, s.y);
            default -> null;
        };
    }

    /**
     * 敌人碰撞是否在本帧判定。
     *
     * <p>原版<b>隔帧生效</b>（04-detailed-design.md §4.3）。做成每帧判定会让玩家
     * 在某些帧「意外」受伤或「意外」踩到——这看起来像 bug，但它是原版真实行为。
     */
    protected boolean shouldResolveEnemyCollision() {
        return enemyCollisionOnFrame(frame);
    }

    /** 隔帧规则本体，抽成静态函数作为唯一判定入口，便于自测与后续按关调整。 */
    public static boolean enemyCollisionOnFrame(int frame) {
        return (frame % 2) == 0;
    }

    /**
     * 玩家×敌人碰撞，照 asm:11294 {@code PlayerEnemyCollision}。
     *
     * <p>判定顺序即语义（<b>顺序不能换</b>）：
     * <ol>
     *   <li>包围盒不相交 → 跳过；</li>
     *   <li>踢壳（asm:11347-11374 {@code HandlePECollisions}）：静止的壳被碰到就是踢出去，
     *       给分后<b>直接返回</b>，根本不进踩踏/受伤判定——所以踢壳与玩家是否在下落无关；</li>
     *   <li>踩踏判定（asm:11377 {@code ChkForPlayerInjury}）；</li>
     *   <li>否则 → 玩家受伤。</li>
     * </ol>
     *
     * <p>踩踏后的反弹速度取 asm:11512 {@code SBnce: lda #$fc} → vy = -4
     * （Goomba/Koopa 的 ID 都 &lt; {@code $09}，走 {@code HandleStompedShellE} 分支）。
     *
     * <p><b>踩踏只看「是否在下落」，没有像素容差</b>——原版 asm:11379-11380 是
     * {@code lda Player_Y_Speed / bmi ChkInj / bne EnemyStomped}：只要垂直速度为正就踩，
     * 位置根本不参与。原先这里自创了「脚底超出敌人头顶 8px 以内」的容差，
     * 导致下落中撞进敌人身体的情形被误判成受伤，已删除。
     */
    protected void stepEnemyCollision() {
        Tuning.requireApproved();
        if (player.life != Player.Life.ALIVE) {
            return;
        }
        // asm:11301-11303：只有子程序号等于 $08（PlayerCtrlRoutine）时才判碰撞。
        // 换言之受伤闪烁、升旗等演出期间，玩家免疫一切敌人。
        if (gameEngineSubroutine != SUB_PLAYER_CTRL) {
            return;
        }
        // asm:11391：无敌计时未归零时整段跳过，玩家碰到敌人也不掉血。
        if (player.injuryTimer != 0) {
            return;
        }
        int pL = Fixed.px(player.x);
        int pT = Fixed.px(player.y);
        int pR = pL + player.boxWidth();
        int pB = pT + player.boxHeight();

        for (Enemy e : enemies) {
            if (!e.alive()) {
                continue;
            }
            int eL = Fixed.px(e.x());
            int eT = Fixed.px(e.y());
            int eR = eL + e.boxWidth();
            int eB = eT + e.boxHeight();
            if (pR <= eL || pL >= eR || pB <= eT || pT >= eB) {
                continue;
            }

            // 1) 踢壳，asm:11347-11374。必须在踩踏判定之前：原版这段走 ExPEC 直接返回，
            //    既不给 -4 反弹，也不进 ChkForPlayerInjury。
            if (e.stompKicksShell()) {
                e.stomp(this);
                awardKickedShell(eL, eT);
                continue;
            }

            if (isStomp() && e.stompable()) {
                e.stomp(this);
                awardStompedEnemy(eL, eT);
                player.vy = STOMP_BOUNCE_SPEED;
                player.vyFraction = 0;
            } else {
                hurtPlayer();
                return;      // 一帧只处理一次受伤，避免重复扣血
            }
        }
    }

    /**
     * 踢壳给分基数，asm:11367 {@code lda #$03 / adc StompChainCounter}。
     *
     * <p>注意踢壳<b>不增加</b>连踩计数、也<b>不增加</b>连踩计时（asm:11374 之后即
     * {@code ExPEC}/{@code rts}），跟踩死敌人（asm:11503-11508）是两条不同的路。
     */
    static final int KICKED_SHELL_CTRL_BASE = 3;

    /**
     * 踢壳计分，照 asm:11367-11374。
     *
     * <p>原版点数控制码的正常来源是 {@code #$03 + StompChainCounter}（即 400 分起），
     * 但若壳的复活计时器 {@code EnemyIntervalTimer}（{@code $0796}）已经减到
     * {@code $03} 以下，改用 {@code KickedShellPtsData: $0a, $06, $04} 按计时器查表
     * （asm:11326-11327、11370-11373）。
     *
     * <p><b>本移植只实现「+3」这一档</b>：壳的复活计时器还没做（{@link Koopa#timer()}
     * 恒返回 0），若照搬查表逻辑，恒 0 的计时器会落进 {@code KickedShellPtsData[0] = $0a}
     * ——那是 8000 分，明显不是原版意图（原版壳刚被踩出来时计时器是 {@code $10}，
     * 只有快复活时才会小于 3）。所以这里显式走 +3 分支，等复活计时器落地后再补查表。
     */
    private void awardKickedShell(int x, int y) {
        makeFloateyNum(KICKED_SHELL_CTRL_BASE + stompChainCounter, x, y);
    }

    /** 能踩踏的敌人里 ID 最小的「非常规」一档，asm:602 {@code Bloober = $07}。 */
    static final int BLOOBER_ID = 0x07;

    /**
     * 踩踏判定，照 asm:11377-11388。
     *
     * <pre>
     * 垂直速度 &gt; 0（下落）        → 踩踏（asm:11380，无条件）
     * 垂直速度 &lt; 0（上升）或 = 0    → 看 ID：
     *      ID &lt; $07（Goomba/Koopa 等） → 不踩
     *      ID ≥ $07（Bloober 及以后）   → 玩家 y+12 &lt; 敌人 y 才踩（asm:11384-11388）
     * </pre>
     *
     * <p>当前实现的敌人只有 GreenKoopa({@code $00}) 与 Goomba({@code $06})，都 &lt; {@code $07}，
     * 所以第二条分支暂时走不到，{@link Enemy} 也还没有 ID 字段——等补上水生/飞行敌人时
     * 再给接口加 ID，这里同步补分支。
     * asm:11393 起的侧向判定（背向踢回 vs 受伤）尚未实现，当前一律按受伤处理。
     */
    private boolean isStomp() {
        // asm:11380：下落中，无条件算踩踏。
        if (player.vy > 0) {
            return true;
        }
        // asm:11389-11390：非下落时，连踩计时未归零也允许算踩踏（这是连踩能接上的原因）。
        return stompTimer != 0;
    }

    /**
     * 踩死一只敌人的结算，照 asm:11500-11511 {@code HandleStompedShellE}。
     *
     * <pre>
     * StompChainCounter++            连踩计数 +1
     * 点数控制码 = 计数 + 连踩计时    asm:11504-11506
     * StompTimer++                   连踩计时 +1（之后每帧自动减 1）
     * </pre>
     *
     * <p>连踩计数在玩家落地时清零（asm:12021），所以同一串空中连踩才会计数累加，
     * 于是分值按 100/200/400/500/800/1000/… 递增。
     */
    private void awardStompedEnemy(int x, int y) {
        stompChainCounter++;
        makeFloateyNum(stompChainCounter + stompTimer, x, y);
        stompTimer++;
    }

    /** 生成一个浮空数字，照 asm:11534 {@code SetupFloateyNumber}（越界控制码压到 $0b）。 */
    void makeFloateyNum(int control, int x, int y) {
        floateyNums.add(new FloateyNum(control, x, y));
    }

    /**
     * 浮空数字推进，照 asm:1284-1313 {@code FloateyNumbersRoutine}。
     *
     * <p>计时归零则控制码清零（数字消失）；自减前的值正好是 {@link FloateyNum#AWARD_AT}
     * 的那一帧才真正加分——注意原版 {@code dec} 之后 {@code cmp} 比的是自减前的 A，
     * 所以是「值等于 $2b 时结算」，不是「减完等于 $2b」。
     */
    protected void stepFloateyNums() {
        for (int i = floateyNums.size() - 1; i >= 0; i--) {
            FloateyNum f = floateyNums.get(i);
            if (!f.visible()) {
                floateyNums.remove(i);
                continue;
            }
            if (f.timer == 0) {
                f.control = 0;          // asm:1292-1295
                continue;
            }
            int before = f.timer;
            f.timer = before - 1;
            if (before != FloateyNum.AWARD_AT) {
                continue;
            }
            if (f.control == FloateyNum.CONTROL_ONE_UP) {
                lives++;                // asm:1299-1303
                emit(Event.Type.SOUND, "oneup");
            } else {
                score += FLOATEY_POINTS[f.control];   // asm:1304-1313
                emit(Event.Type.HUD, "score=" + score);
            }
        }
    }

    /**
     * 踩踏反弹速度，asm:11512 {@code SBnce: lda #$fc} → -4。
     *
     * <p><b>别照抄 asm:11478 的 {@code lda #$fd}（-3）</b>：那是
     * {@code EnemyStompedPts} 分支，只服务 cheep-cheep / bullet bill / podoboo /
     * hammer bro / lakitu / bloober 这类特殊敌人。Goomba({@code $06}) 与
     * GreenKoopa({@code $00}) 的 ID 都 &lt; {@code $09}，走
     * {@code ChkForDemoteKoopa}(asm:11482) → {@code HandleStompedShellE}(asm:11500)
     * → {@code SBnce}，取的是 {@code $fc}。
     */
    static final int STOMP_BOUNCE_SPEED = -4;

    /**
     * 玩家受伤，照 asm:11406 {@code ForceInjury}。
     *
     * <p>小 Mario 直接进入死亡（asm:11408 {@code KillPlayer}）；大/火 Mario 降为小形态并
     * 进入无敌缓冲（asm:11409-11411）：置 {@link Player#injuryTimer} 为
     * {@link #INJURY_TIMER_INIT}、主计时控制为 {@link #TIMER_CONTROL_INIT}（冻结所有计时器）、
     * 子程序号切到 {@link #SUB_PLAYER_INJURY_BLINK}、玩家状态置「上升」
     * （asm:11415-11418 → {@code Player_State = $01}）。
     *
     * <p>无敌计时归零前不再受伤（asm:11403），归零后恢复正常碰撞——这正是原先
     * 「置标志但永不递减」造成的永久无敌坑。
     */
    private void hurtPlayer() {
        if (player.injuryTimer != 0) {
            return;      // asm:11403-11404
        }
        if (player.form == Player.Form.SMALL) {
            player.life = Player.Life.DYING;
            emit(Event.Type.SOUND, "die");
        } else {
            player.form = Player.Form.SMALL;
            player.injuryTimer = INJURY_TIMER_INIT;
            timerControl = TIMER_CONTROL_INIT;
            gameEngineSubroutine = SUB_PLAYER_INJURY_BLINK;
            player.playerState = Player.STATE_JUMP;
            emit(Event.Type.SOUND, "shrink");
        }
    }

    /**
     * 顶块反应：照 asm:4180 {@code QuestionBlock} 与 asm:12200 附近的块缓冲语义。
     *
     * <p>问号块 {@code $c0/$c1} 出物后变空块 {@code $c4}；隐藏金币 {@code $5f} 同理；
     * 砖块（{@code BREAKABLE}）大 Mario 顶碎、小 Mario 只弹。金币满 100 加一命。
     */
    protected void stepBlockBump() {
        int tx = player.headBumpTx;
        int ty = player.headBumpTy;
        if (tx < 0 || ty < 0) {
            return;
        }
        player.headBumpTx = -1;
        player.headBumpTy = -1;

        int tile = tileMap.tileAt(tx, ty);
        switch (tile) {
            case 0xc0, 0xc1, 0x5f -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                addCoin();
                emit(Event.Type.SOUND, "coin");
            }
            case 0x60 -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                lives++;
                emit(Event.Type.SOUND, "oneup");
            }
            default -> {
                if (tileMap.collisionAt(tx, ty) == TileMap.Collision.BREAKABLE) {
                    if (player.form == Player.Form.SMALL) {
                        emit(Event.Type.SOUND, "bump");
                    } else {
                        tileMap.setTile(tx, ty, 0, TileMap.Collision.PASSABLE);
                        score += 50;
                        emit(Event.Type.SOUND, "breakblock");
                    }
                }
            }
        }
    }

    /** 拾取一枚金币：计数 +1，满 100 清零并加一命（asm:12230 附近语义）。 */
    private void addCoin() {
        coins++;
        score += 200;
        if (coins >= 100) {
            coins -= 100;
            lives++;
            emit(Event.Type.SOUND, "oneup");
        }
        emit(Event.Type.HUD, "coins=" + coins);
    }

    /**
     * 玩家是否已掉出屏幕下沿，照 asm:6447 {@code lda Player_Y_HighPos / cmp #$02}。
     *
     * <p>原版 y 由 8 位低位 {@code Player_Y_Position} 与高位 {@code Player_Y_HighPos}
     * 拼成，高位到 2 即 y ≥ 512 像素。这里直接按定点像素比较。
     */
    private boolean playerBelowScreen() {
        return Fixed.px(player.y) >= Player.Y_HIGH_POS_LIMIT;
    }

    protected void stepItems() {
        // 【待 ROM 核准】P1 实现：道具/特效推进
    }

    /**
     * 关卡计时递减，照 asm:6439 {@code RunGameTimer}。
     *
     * <p>控制值每帧减 1，归零时重置为 {@link Tuning#GAME_TIMER_CTRL} 并让游戏内时间
     * 减 1；时间归零即「时间到」（asm:6468 {@code TimeUpOn}），玩家死亡。
     *
     * <p>三道门控，缺一不可：
     * <ul>
     *   <li>asm:6441：子程序号 &lt; 8 时不递减——<b>过关演出期间时间是冻住的</b>。
     *       {@code FlagpoleSlide}=4、{@code PlayerEndLevel}=5 都落在这区间；</li>
     *   <li>asm:6444：死亡动画期间不递减；</li>
     *   <li>asm:6447：玩家掉出屏幕下沿时不递减。</li>
     * </ul>
     *
     * <p>注意别和 {@code AwardGameTimerPoints}(asm:10522) 混淆：那是升旗流程里
     * 把剩余时间换成分数的逻辑，方向相反，且发生在演出之后。
     *
     * <p><b>调用顺序有语义</b>：原版 asm:5334 {@code FlagpoleRoutine} 先于
     * asm:5335 {@code RunGameTimer}，所以本方法必须排在 {@link #stepLevelExit()} 之后。
     * 若反了，抓杆那一帧会先扣一格时间，甚至在同一帧把时间扣到 0 而判死，
     * 白吞掉一次通关。
     */
    protected void stepTimer() {
        // asm:786-789：主计时控制非 0 时所有计时器停摆（受伤闪烁、死亡动画期间时间冻结）。
        if (timerControl != 0) {
            return;
        }
        if (gameEngineSubroutine < SUB_CTRL_THRESHOLD) {
            return;
        }
        if (player.life != Player.Life.ALIVE) {
            return;
        }
        if (playerBelowScreen()) {
            return;
        }
        gameTimerCtrl--;
        if (gameTimerCtrl > 0) {
            return;
        }
        gameTimerCtrl = Tuning.GAME_TIMER_CTRL;
        // asm:6452-6460：倒计时正好到 100 时播「时间快到了」，此后不再播。
        if (timeLeft == 100) {
            emit(Event.Type.SOUND, "timewarn");
        }
        if (timeLeft > 0) {
            timeLeft--;
        }
        if (timeLeft == 0) {
            // 时间到：无论大小形态一律致死（原版经 ForceInjury 处理）
            player.life = Player.Life.DYING;
            emit(Event.Type.SOUND, "timeup");
        }
    }

    protected void stepEntityCollision() {
        // 【待 ROM 核准】P1 实现：玩家×道具、火球×敌人
    }

    /**
     * 通关判定：旗杆关看旗杆列，城堡关看斧头（需求 L-06）。
     *
     * <p>旗杆：玩家右边界越过旗杆列即挂杆（asm:12168 {@code FlagpoleCollision}），
     * 随后进入通关演出 {@code exitPhase}（下滑 → 右行进城堡）。
     * 城堡：玩家碰到斧头瓦片 {@code $c5} 即通关（asm:4023 {@code CastleBridgeObj} 的链式拆除入口）。
     *
     * <p><b>未做的部分不掩饰</b>：滑杆演出之后的升旗/计分结算/切下一关
     * （{@code EndOfLevel}）、斧头砍断吊桥的连锁动画都还没搬。
     */
    protected void stepLevelExit() {
        // 演出途中死亡就中止，别让尸体继续滑杆/前行。
        if (player.life != Player.Life.ALIVE) {
            exitPhase = ExitPhase.NONE;
            gameEngineSubroutine = SUB_PLAYER_CTRL;
            return;
        }
        // 已进入通关演出则先推进演出，不再做碰撞检测。
        if (advanceExitSequence()) {
            return;
        }
        if (levelComplete) {
            return;
        }
        if (level.exit() == Level.Exit.AXE) {
            if (touchesAxe()) {
                levelComplete = true;
                emit(Event.Type.SCORE, "axe");
                emit(Event.Type.SOUND, "axe");
            }
            return;
        }
        int col = flagpoleColumn();
        if (col < 0) {
            return;
        }
        if (Fixed.px(player.x) + player.boxWidth() >= col << 4) {
            // 分值取决于触碰瞬间的高度（asm:6612 GiveFPScr）。
            score += flagpoleScore(Fixed.px(player.y));
            emit(Event.Type.SCORE, "flagpole");
            emit(Event.Type.SOUND, "flagpole");
            // 抓住旗杆：切到爬杆态并开始下滑（asm:12168 FlagpoleCollision
            // 设 Player_State = 爬杆，随后 GameEngineSubroutine = FlagpoleSlide）。
            player.playerState = Player.STATE_CLIMB;
            snapToPole(col);
            exitPhase = ExitPhase.SLIDE;
            gameEngineSubroutine = SUB_FLAGPOLE_SLIDE;
        }
    }

    // ---- 通关演出：挂杆下滑 → 强制右行走向城堡（asm:5811 FlagpoleSlide / asm:5826 PlayerEndLevel）----

    /** 旗杆下滑结束高度，asm:5819 {@code cpy #$9e}。 */
    private static final int SLIDE_END_Y = 0x9e;

    /**
     * 下滑速度，单位像素/帧。出处 asm:6037
     * {@code Climb_Y_SpeedData: dc.b $00, $ff, $20} 一族的「下」档：
     * 原版 ClimbSub 里向下按的 Y 速度就是 1 像素/帧。
     */
    private static final int SLIDE_SPEED = 1;

    /** 强制右行输入，对应 asm:5835 {@code AutoControlPlayer} 写入的 #$01。 */
    private static final Input EXIT_WALK_INPUT = new Input(false, true, false, false, true, false);

    /** 城堡「挡砖」列，惰性扫描；-1 表示本关没有（如非城堡结尾）。 */
    private int castleStopColumn = -1;
    private boolean castleStopScanned;

    /** 把玩家吸附到旗杆这一列（左边缘贴杆，照原版挂杆位置）。 */
    private void snapToPole(int col) {
        int poleX = col << 4;
        int left = poleX - player.boxWidth() / 2;
        player.x = Fixed.of(left, 0);
        player.vx = 0;
        player.xSubPixel = 0;
        player.xMoveForce = 0;
        player.vy = 0;
        player.yDummy = 0;
    }

    /**
     * 推进通关演出。返回 true 表示本帧已由演出接管。
     *
     * <p>原版流程（asm:5811 起）：
     * ① 挂杆下滑到 Y = {@code $9e}；
     * ② 之后 AutoControlPlayer 强制右行，玩家走进城堡门口的挡砖；
     * ③ 原版接着播升旗、计分结算、切换下一关（{@code EndOfLevel}）。
     * <b>第 ③ 步还没搬</b>：这里只把 levelComplete 置起，交给上层决定。
     */
    private boolean advanceExitSequence() {
        switch (exitPhase) {
            case SLIDE:
                stepSlideDown();
                return true;
            case WALK:
                stepWalkToCastle();
                return true;
            default:
                return false;
        }
    }

    /** 下滑到 asm:5819 的 {@code $9e} 就停，然后转右行。 */
    private void stepSlideDown() {
        int y = Fixed.px(player.y);
        if (y >= SLIDE_END_Y) {
            exitPhase = ExitPhase.WALK;
            gameEngineSubroutine = SUB_PLAYER_END_LEVEL;
            player.playerState = Player.STATE_GROUND;
            return;
        }
        player.y = Fixed.of(Math.min(y + SLIDE_SPEED, SLIDE_END_Y), 0);
        player.vy = 0;
    }

    /**
     * 右行到城堡即通关。
     *
     * <p>照 asm:5826 {@code PlayerEndLevel}：强制右行，直到玩家被城堡挡住/走到门口。
     * 判定用两条，都不靠凭空的距离常量：
     * <ul>
     *   <li>玩家右边界越过城堡挡砖 {@code $52}（asm:3765-3766 {@code CastleObject} 补的那块）；</li>
     *   <li>右行停滞 {@link #WALK_STALL_FRAMES} 帧——玩家撞上城堡墙体，原版此时即进城堡。</li>
     * </ul>
     * 实测 1-1：墙体先挡住玩家（右边界差挡砖中心几像素），所以真正生效的是停滞判定。
     */
    private void stepWalkToCastle() {
        int x = Fixed.px(player.x);
        int stop = castleStopColumn();
        boolean passed = stop >= 0 && x + player.boxWidth() >= stop << 4;
        if (x > walkLastX) {
            walkLastX = x;
            walkStallFrames = 0;
        } else {
            walkStallFrames++;
        }
        if (passed || walkStallFrames >= WALK_STALL_FRAMES) {
            exitPhase = ExitPhase.DONE;
            levelComplete = true;
            emit(Event.Type.SOUND, "levelComplete");
        }
    }

    /** 右行停滞多久判定为「已走进城堡」。1 秒 = 60 帧，取半秒留余量。 */
    private static final int WALK_STALL_FRAMES = 30;

    private int walkLastX;
    private int walkStallFrames;

    /** 惰性扫描城堡挡砖列；从旗杆列往右找，避免误命中左边的同名瓦片。 */
    private int castleStopColumn() {
        if (!castleStopScanned) {
            castleStopScanned = true;
            int from = Math.max(0, flagpoleColumn());
            for (int tx = from; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, AreaDecoder.CASTLE_STOP_BRICK_ROW)
                        == AreaDecoder.CASTLE_STOP_BRICK_METATILE) {
                    castleStopColumn = tx;
                    break;
                }
            }
        }
        return castleStopColumn;
    }

    /**
     * 旗杆分档阈值，从顶端到低端。出处 asm:12152
     * {@code FlagpoleYPosData: dc.b $18, $22, $50, $68, $90}。
     *
     * <p>原版 {@code ChkFlagpoleYPosLoop}(asm:12189) 从 x=4 倒着比，取第一个
     * {@code player_Y >= data[x]} 的档位；全都够不到时用最后一档（顶端）。
     */
    private static final int[] FLAGPOLE_Y_BANDS = {0x18, 0x22, 0x50, 0x68, 0x90};

    /**
     * 各档分值。由 asm:6574 {@code FlagpoleScoreMods: dc.b $05,$02,$08,$04,$01}
     * 配 asm:6577 {@code FlagpoleScoreDigits: dc.b $03,$03,$04,$04,$04} 经
     * {@code DigitModifier}/十万位布局换算而来：5×1000 / 2×1000 / 8×100 / 4×100 / 1×100。
     */
    private static final int[] FLAGPOLE_SCORES = {5000, 2000, 800, 400, 100};

    /** 按触碰高度返回旗杆分。 */
    private int flagpoleScore(int playerY) {
        for (int i = FLAGPOLE_Y_BANDS.length - 1; i >= 1; i--) {
            if (playerY >= FLAGPOLE_Y_BANDS[i]) {
                return FLAGPOLE_SCORES[i];
            }
        }
        return FLAGPOLE_SCORES[0];
    }

    /**
     * 玩家包围盒是否触到斧头瓦片。
     *
     * <p>斧头固定写在城堡关第 6 行（{@code AreaDecoder.AXE_ROW}）、瓦片值 {@code $c5}
     * （{@code AreaDecoder.AXE_METATILE}），见 AreaDecoder.java:584-586。每个城堡关只有一把，
     * 故惰性扫一次列号后缓存，避免每帧全图扫描。
     */
    private boolean touchesAxe() {
        int col = axeColumn();
        if (col < 0) {
            return false;
        }
        int aL = col << 4;
        int aT = AXE_ROW << 4;
        int pL = Fixed.px(player.x);
        int pT = Fixed.px(player.y);
        return pL + player.boxWidth() > aL && pL < aL + 16
                && pT + player.boxHeight() > aT && pT < aT + 16;
    }

    /** 惰性扫描斧头列：第 {@link #AXE_ROW} 行的瓦片 {@code $c5}。 */
    private int axeColumn() {
        if (!axeScanned) {
            axeScanned = true;
            for (int tx = 0; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, AXE_ROW) == 0xc5) {
                    axeCol = tx;
                    break;
                }
            }
        }
        return axeCol;
    }

    /** 惰性扫描旗杆列：第 0 行的旗杆顶球瓦片 {@code $24}。 */
    private int flagpoleColumn() {
        if (!flagpoleScanned) {
            flagpoleScanned = true;
            for (int tx = 0; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, 0) == 0x24) {
                    flagpoleColumn = tx;
                    break;
                }
            }
        }
        return flagpoleColumn;
    }

    protected void stepEvents() {
        // 事件由各步骤直接 events.add(...)，此处留作集中处理（如需排序/去重）
    }

    protected void stepFrameCount() {
        frame++;
    }

    /** 入队一条事件。 */
    public void emit(Event.Type type, String detail) {
        events.add(new Event(type, detail));
    }
}
