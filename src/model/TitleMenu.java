package model;

/**
 * 标题画面菜单（原版 {@code GameMenuRoutine}，asm:973-1060）。
 *
 * <p>只搬「菜单交互」这一段：演示本身（{@code DemoActionData}/{@code DemoTimingData}
 * 脚本在 1-1 里跑）是另一个子系统，见 {@link DemoEngine}；本类只忠实维护它的<b>触发器</b>
 * 与「到期后按键语义反转」这两件事：
 * <ul>
 *   <li>{@code DemoTimer} 归零 → {@link #demoExpired()} 为真，调用方开始播演示
 *       （asm:987-991）；</li>
 *   <li>到期期间按 Start/Select 不再是「开局/切人数」，而是 <b>重放标题画面</b>
 *       （{@link Action#RESET_TITLE}，asm:1035-1037 与 asm:1000-1002 两处
 *       {@code beq ResetTitle}）。</li>
 * </ul>
 *
 * <h2>时序出处</h2>
 * <ul>
 *   <li>{@code DemoTimer}（$07a2）初值 {@code $18}，asm:2657-2658；</li>
 *   <li>它不在每帧递减的帧计时器里，而在 <b>间隔计时器</b> 区段（{@code Timers} 的
 *       {@code $14}-{@code $23}，即 $0794-$07a3，asm:790-800）：每 21 帧减一次
 *       （{@code IntervalTimerControl} 从 {@code $14} 数到 0 才减下一轮）。
 *       所以标题画面停留时间是 {@code $18 × 21 = 504} 帧 ≈ 8.4 秒；</li>
 *   <li>{@code SelectTimer}（$0780）初值 {@code $10}，asm:998-1001；它属于帧计时器区段
 *       （{@code Timers} 的 0-{@code $14}），<b>每帧</b>递减。</li>
 * </ul>
 *
 * <p>偏离登记（两处，都是把「手柄位串」简化成「按键沿」）：
 * <ol>
 *   <li>原版判 {@code SavedJoypad1Bits == $10}（<b>只有</b> Start 一个键按着）才开局；
 *       这里用 Start 的按下沿。差别只在「Start 与方向键同按」这一瞬，且不改变可玩性；</li>
 *   <li>原版 {@code Select} 与 {@code B}（世界选择开关打开时）共用一条逻辑；本作不提供
 *       世界选择（{@code WorldSelectEnableFlag} 恒 0），故只听 Select。</li>
 * </ol>
 */
public final class TitleMenu {

    /** {@code DemoTimer} 初值，asm:2657-2658 {@code lda #$18 / sta DemoTimer}。 */
    public static final int DEMO_TIMER_INIT = 0x18;

    /** {@code SelectTimer} 初值，asm:998-1001 {@code lda #$10 / sta SelectTimer}。 */
    public static final int SELECT_TIMER_INIT = 0x10;

    /**
     * 间隔计时器的周期：{@code IntervalTimerControl} 初值 {@code $14}（asm:794-795）
     * 数到 0 共 21 帧，届时才连带递减 $0794-$07a3 一段。{@code DemoTimer} 就在这一段里。
     */
    public static final int INTERVAL_FRAMES = 0x14 + 1;

    /** 本帧的菜单动作。 */
    public enum Action {
        /** 什么都不做，继续停在标题画面。 */
        NONE,
        /** 开始新游戏（原版 {@code ChkContinue → OperMode=1}，asm:1043-1050）。 */
        START_GAME,
        /**
         * 重放标题画面（原版 {@code ResetTitle}，asm:1029-1034）。
         *
         * <p>原版只把 {@code OperMode}/{@code OperMode_Task}/{@code Sprite0HitDetectFlag}
         * 清 0 并置 {@code DisableScreenFlag}，真正的重来发生在下一帧
         * {@code OperMode_Task=0 → InitializeGame}（asm:2650-2658）：清内存、
         * {@code DemoTimer} 重设为 {@code $18}、{@code ScreenRoutines} 重画整屏。
         * 本作把这两步合成一步，等价于「换一个全新的标题状态」。
         */
        RESET_TITLE,
        /**
         * 秘技续关（原版 {@code A + Start}，asm:1039-1041）。
         *
         * <p>原版判据是「Start 按着 <b>且</b> {@code A_ButtonState} 非 0」，两者同时成立才读
         * {@code ContinueWorld}；{@code ContinueWorld} 为 0 时退回普通开局（{@code InitPlay}）。
         * 本类不知道存档存在与否，所以只报「玩家请求续关」，由调用方查存档决定落到哪个世界。
         */
        CONTINUE_GAME
    }

    /** 0 = 单人，1 = 双人。原版 {@code NumberOfPlayers} 就是这么记的（asm:1005-1007）。 */
    private int numberOfPlayers;

    private int demoTimer = DEMO_TIMER_INIT;
    private int selectTimer;

    /** 间隔计时器内的相位，0 表示「下一帧该减一次」。 */
    private int intervalPhase = INTERVAL_FRAMES - 1;

    private boolean started;

    public int numberOfPlayers() {
        return numberOfPlayers;
    }

    public boolean twoPlayers() {
        return numberOfPlayers != 0;
    }

    /** 剩余演示计时器（原版 {@code DemoTimer}），0 表示演示该开演了。 */
    public int demoTimer() {
        return demoTimer;
    }

    /** 剩余 Select 去抖计时器（原版 {@code SelectTimer}）。 */
    public int selectTimer() {
        return selectTimer;
    }

    /** 是否已经开局（开局后本类不再处理菜单）。 */
    public boolean started() {
        return started;
    }

    /**
     * 演示计时器是否已到期：到期表示该播吸引力演示了（原版 asm:986-991）。
     *
     * <p>原版判据就是 {@code ldx DemoTimer / bne ...}，即「为 0」；开局后本类不再被调用，
     * 所以这里额外要求 {@code !started}。
     */
    public boolean demoExpired() {
        return !started && demoTimer == 0;
    }

    /**
     * 回到上电初值（原版 {@code ResetTitle → InitializeGame} 的那一套清内存 + 重设计时器）。
     *
     * <p>之所以不换新对象：{@link model.World} 之外的调用方（UI 层、自测）可能持有本类引用，
     * 就地复位语义最稳。字段与构造时的初始值逐项对齐，见字段声明旁的 asm 出处。
     */
    public void reset() {
        numberOfPlayers = 0;            // InitializeArea 清 $0700-$074b
        demoTimer = DEMO_TIMER_INIT;    // asm:2657-2658
        selectTimer = 0;                // asm:2662-2663 ClrTimersLoop 清 $0780-$07a1
        intervalPhase = INTERVAL_FRAMES - 1;
        started = false;
    }

    /**
     * 推进一帧菜单。
     *
     * @param startPressed  本帧是否按下 Start（调用方给「按下沿」，见类注释的偏离登记）
     * @param selectPressed 本帧是否按下 Select（同上）
     */
    public Action step(boolean startPressed, boolean selectPressed) {
        return step(startPressed, selectPressed, false);
    }

    /**
     * 推进一帧菜单，带「A 键是否按着」的信息（原版 {@code A_ButtonState}）。
     *
     * @param aHeld 本帧 A（跑/跳）键是否按着；与 Start 同帧成立即秘技续关，
     *              见 {@link Action#CONTINUE_GAME}
     */
    public Action step(boolean startPressed, boolean selectPressed, boolean aHeld) {
        if (started) {
            return Action.NONE;
        }
        tickInterval();

        if (startPressed) {
            // asm:1035-1037 ChkContinue：演示计时器已到期则 ResetTitle，不开局。
            // 这不是笔误——原版就是这么写的，所以「演示刚要开演」那一帧按 Start
            // 只会重放标题画面（下一帧 DemoTimer 已是 $18，再按就正常开局）。
            if (demoTimer == 0) {
                return Action.RESET_TITLE;
            }
            // asm:1039-1041：Start 与 A 同按读到 ContinueWorld 就走 GoContinue；
            // 存档里没有可续进度时由调用方退回普通开局（原版 ContinueWorld==0 → InitPlay）。
            if (aHeld) {
                started = true;
                demoTimer = 0;
                return Action.CONTINUE_GAME;
            }
            started = true;
            demoTimer = 0;
            return Action.START_GAME;
        }

        if (selectPressed && selectTimer == 0) {
            // asm:1000-1002 SelectBLogic：演示计时器已经到期时按 Select 同样是 ResetTitle，
            // 不切人数。
            if (demoTimer == 0) {
                return Action.RESET_TITLE;
            }
            // asm:1005-1008：切换人数并重画图标；asm:1003-1004 重置两个计时器。
            numberOfPlayers ^= 1;
            demoTimer = DEMO_TIMER_INIT;
            selectTimer = SELECT_TIMER_INIT;
        }
        tickFrameTimers();
        return Action.NONE;
    }

    /** 帧计时器区段（{@code Timers} 0-$14）：每帧递减，到 0 停住。 */
    private void tickFrameTimers() {
        if (selectTimer > 0) {
            selectTimer--;
        }
    }

    /** 间隔计时器区段（{@code Timers} $14-$23）：每 21 帧递减一次，到 0 停住。 */
    private void tickInterval() {
        if (++intervalPhase < INTERVAL_FRAMES) {
            return;
        }
        intervalPhase = 0;
        if (demoTimer > 0) {
            demoTimer--;
        }
    }
}
