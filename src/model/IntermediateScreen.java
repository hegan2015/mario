package model;

/**
 * 每关开场的过渡黑屏：先黑场，再显示「WORLD x-y」与命数，然后才进关卡。
 *
 * <p>原版这段是 {@code OperMode_Task = 1} 的 {@code ScreenRoutines} 链
 * （asm:1366-1378 的 15 项跳转表，asm:5296 派发），在它跑完之前
 * {@code OperMode_Task} 还是 1，{@code GameCoreRoutine}（asm:5302）根本不执行——
 * 也就是说<b>黑屏期间关卡逻辑是冻住的</b>，玩家、敌人、计时器都不动。
 * 音乐也要等这一串走完：区域曲由 {@code SecondaryGameSetup}（asm:2743，
 * 即 {@code OperMode_Task = 2}）才 {@code jsr GetAreaMusic} 排进队列。
 *
 * <h2>时序</h2>
 * <p>跳转表里真正产生「停留」的只有第 5、7 两项 {@code ResetSpritesAndScreenTimer}
 * （asm:1780），其余都是单帧即过的 VRAM 写入任务。它把 {@code ScreenTimer}
 * 复位成 {@code #$07}（asm:1787），而 {@code ScreenTimer}（{@code $07a0}）是
 * <b>间隔计时器</b>：{@code Timers} 起点 {@code $0780}，所以它的下标是
 * {@code $07a0 - $0780 = $20 = 32}；{@code DecTimers}（asm:790-799）平时只递减
 * 下标 0-20 的帧计时器，每 21 帧才递减一次 21-35 的间隔计时器。
 * 于是每次等待是 {@code 7 × 21 = 147} 帧（约 2.45 秒，NTSC 60Hz）。
 *
 * <p>本类只复刻<b>可观测的两个阶段</b>：
 * <ol>
 *   <li>{@link #textVisible()} 为假：黑场 + 状态栏，还没有 WORLD 文字；</li>
 *   <li>为真：「WORLD x-y」、命数、玩家图标出现，再保持 147 帧。</li>
 * </ol>
 * 原版中间那些「单帧写 VRAM」的任务（{@code WriteTopStatusLine} asm:1493、
 * {@code InitScreen} asm:1384、{@code AreaParserTaskControl} 等）在本移植里
 * 由 {@code Renderer} 直接按结果合成一帧，不逐帧模拟 VRAM 缓冲的写入顺序。
 *
 * <h2>什么时候不显示</h2>
 * <p>asm:1541-1558 {@code DisplayIntermediate} 的跳过条件：
 * <ul>
 *   <li>{@code AltEntranceControl != 0}（走管道/横管换区进来）——asm:1546；</li>
 *   <li>{@code DisableIntermediate} 被置位（asm:5515，城堡关后段等回填路径）；</li>
 *   <li>游戏结束（{@code GameOverMode}）走另一条 {@code GameOverInter} 文案，
 *       不在本类范围内。</li>
 * </ul>
 */
public final class IntermediateScreen {

    /**
     * {@code ScreenTimer} 复位值，asm:1787 {@code lda #$07 / sta ScreenTimer}。
     */
    public static final int SCREEN_TIMER_TICKS = 7;

    /**
     * 间隔计时器每多少帧走一格：{@code IntervalTimerControl} 从 {@code $14 = 20}
     * 递减到借位（asm:790-795），第 21 帧才轮到间隔计时器。
     */
    public static final int FRAMES_PER_TICK = 21;

    /** 单个阶段停留的帧数：{@code 7 × 21 = 147}。 */
    public static final int HOLD_FRAMES = SCREEN_TIMER_TICKS * FRAMES_PER_TICK;

    /** 显示的关卡号（1 基，与 {@link Level#world()} 同口径）。 */
    public final int worldNumber;
    /** 显示的关卡序号（1 基，与 {@link Level#stage()} 同口径）。 */
    public final int levelNumber;
    /**
     * 命数，口径同 {@link World#lives}＝原版 {@code NumberofLives}。
     *
     * <p>显示值要 {@code +1}：原版 {@code WorldLivesDisplay} 写的是
     * {@code VRAM_Buffer1+8}，而 {@code WriteGameText}（asm:1700 附近）先对
     * {@code NumberofLives} 做 {@code +1} 再写。也就是说「还剩 2 条」在屏幕上
     * 显示成 3（含当前这条）。照抄这个 +1，别在别处补。
     */
    public final int lives;

    /** 当前阶段：0 = 黑场无文字，1 = 文字已出现；两阶段都已过则为 2（结束）。 */
    private int phase;

    /** {@code ScreenTimer} 剩余刻度。 */
    private int timer;

    /** 当前刻度内已过的帧数，用于模拟 21 帧一格。 */
    private int framesInTick;

    public IntermediateScreen(int worldNumber, int levelNumber, int lives) {
        this.worldNumber = worldNumber;
        this.levelNumber = levelNumber;
        this.lives = lives;
        this.phase = 0;
        this.timer = SCREEN_TIMER_TICKS;
        this.framesInTick = 0;
    }

    /**
     * 「WORLD x-y」与命数是否已经画出来了。
     *
     * <p>第一个 147 帧是纯黑场，黑场结束后 {@code ScreenRoutineTask} 走到第 6 项
     * {@code DisplayIntermediate}，文字才出现。
     */
    public boolean textVisible() {
        return phase >= 1;
    }

    /** 过渡是否已走完（走完才轮到关卡真正开始跑）。 */
    public boolean done() {
        return phase >= 2;
    }

    /** 显示用的命数：原版显示值是 {@code NumberofLives + 1}，见 {@link #lives}。 */
    public int displayedLives() {
        return lives + 1;
    }

    /**
     * 推进一帧。到达最终阶段后继续调用是安全的空操作。
     *
     * @return 本帧之后是否已经走完（等价于 {@link #done()}）
     */
    public boolean step() {
        if (phase >= 2) {
            return true;
        }
        framesInTick++;
        if (framesInTick < FRAMES_PER_TICK) {
            return false;                    // 间隔计时器还没到点
        }
        framesInTick = 0;
        timer--;
        if (timer > 0) {
            return false;
        }
        // 本次等待结束：黑场 → 出文字（再等一轮），文字阶段结束 → 走完。
        phase++;
        timer = SCREEN_TIMER_TICKS;
        return phase >= 2;
    }

    /**
     * 这个关卡该不该显示过渡。
     *
     * <p>照 asm:1541-1558：{@code AltEntranceControl != 0}（管道/横管换区进来）
     * 时直接跳到 {@code NoInter}，不显示——玩家刚从管子里钻出来，再给一次黑屏
     * 会很突兀，原版就是这么处理的。
     */
    public static boolean shouldShow(World world) {
        return world.altEntranceControl == 0 && !world.gameOver;
    }
}
