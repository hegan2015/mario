package model;

/**
 * 标题画面的吸引力演示（attract demo）：脚本化按键序列，逐字节照抄 asm:1085-1110。
 *
 * <h2>原版怎么跑</h2>
 * <p>{@code GameMenuRoutine}（asm:986-991）里，{@code DemoTimer} 归零后不再等玩家按键，
 * 而是每帧 {@code jsr DemoEngine} 取一串「本帧的手柄位」写进 {@code SavedJoypad1Bits}，
 * 再 {@code jmp RunDemo → GameCoreRoutine} 让<b>完整的游戏引擎</b>照常跑一帧
 * （asm:1025-1027）。所以演示不是预制动画，是拿真实 1-1 关卡 + 真实物理跑出来的。
 *
 * <h2>数据（两张表，长度不等是有意的）</h2>
 * <ul>
 *   <li>{@link #ACTION_DATA}：21 项，每项一帧的按键位串，位定义见 asm:651-658
 *       （{@code A=$80}、{@code B=$40}、{@code Select=$20}、{@code Start=$10}、
 *       {@code Up=$08}、{@code Down=$04}、{@code Left=$02}、{@code Right=$01}）；</li>
 *   <li>{@link #TIMING_DATA}：22 项，第 {@code n} 项是第 {@code n} 项动作持续的帧数，
 *       末尾那个 {@code $00} 是「演示结束」哨兵——它<b>只</b>在计时表里出现，
 *       所以两张表相差一项（asm:1103 {@code lda DemoTimingData-1,x / beq DemoOver}
 *       读到 0 就直接 {@code rts}，不碰动作表）。</li>
 * </ul>
 *
 * <p>下标口径照抄原版：{@code DemoAction} 是 <b>1 基</b>游标，{@code ldx DemoAction} 后
 * 用 {@code DemoActionData-1,x} 取值，即 {@code data[DemoAction-1]}。上电时内存被清零，
 * {@code DemoAction=0}，第一帧走到「计时器为 0」分支先自增到 1 再取值——所以第一项的
 * 155 帧一次不少。
 *
 * <h2>帧数账</h2>
 * <p>某段计时值为 {@code t} 时，该动作恰好生效 {@code t} 帧：装载那一帧已经
 * {@code dec} 过一次（asm:1107），此后 {@code t-1} 帧走「计时器非 0」分支。全部 21 段
 * 合计 {@link #TOTAL_FRAMES} 帧（= 1119 ≈ 18.7 秒），第 1120 帧读到哨兵，
 * 原版置进位 → {@code ResetTitle}（asm:1028-1033）回标题画面。
 *
 * <p>本类是纯模型：不含渲染、不含关卡、不碰音乐。演示期间原版是<b>静音</b>的——
 * {@code GetAreaMusic} 一进门就判 {@code lda OperMode / beq ExitGetM}（asm:2793-2795）
 * 直接返回，标题模式不排曲。这条由调用方（{@code MarioGame}）负责：演示帧不消费
 * World 的声音事件。
 *
 * <p><b>偏离登记</b>：原版演示期间玩家的按键完全无效（{@code GameMenuRoutine} 不再被调用，
 * 且 {@code SavedJoypad1Bits} 每帧被脚本覆盖）。本作允许 Start 中断演示直接开局、
 * Select 中断演示回标题——否则按回车后最长要等 18 秒才有反应，是真机可用性问题。
 * 中断路径见 {@code MarioGame#stepTitleScreen}。
 */
public final class DemoEngine {

    /** 每段动作的按键位串，asm:1085-1088 {@code DemoActionData}。 */
    public static final int[] ACTION_DATA = {
            0x01, 0x80, 0x02, 0x81, 0x41, 0x80, 0x01,
            0x42, 0xc2, 0x02, 0x80, 0x41, 0xc1, 0x41, 0xc1,
            0x01, 0xc1, 0x01, 0x02, 0x80, 0x00
    };

    /**
     * 每段动作持续的帧数，asm:1090-1093 {@code DemoTimingData}。
     *
     * <p>末项 {@code $00} 是结束哨兵，与 {@link #ACTION_DATA} 相差一项（见类注释）。
     */
    public static final int[] TIMING_DATA = {
            0x9b, 0x10, 0x18, 0x05, 0x2c, 0x20, 0x24,
            0x15, 0x5a, 0x10, 0x20, 0x28, 0x30, 0x20, 0x10,
            0x80, 0x20, 0x30, 0x30, 0x01, 0xff, 0x00
    };

    /** 手柄位：A（跳），asm:651。 */
    public static final int A_BUTTON = 0x80;
    /** 手柄位：B（跑／火球），asm:652。 */
    public static final int B_BUTTON = 0x40;
    /** 手柄位：Select，asm:653。 */
    public static final int SELECT_BUTTON = 0x20;
    /** 手柄位：Start，asm:654。 */
    public static final int START_BUTTON = 0x10;
    /** 手柄位：上，asm:655。 */
    public static final int UP_DIR = 0x08;
    /** 手柄位：下，asm:656。 */
    public static final int DOWN_DIR = 0x04;
    /** 手柄位：左，asm:657。 */
    public static final int LEFT_DIR = 0x02;
    /** 手柄位：右，asm:658。 */
    public static final int RIGHT_DIR = 0x01;

    /** 整段演示的帧数：{@link #TIMING_DATA} 里前 21 项之和（哨兵不计）。 */
    public static final int TOTAL_FRAMES = sumTimings();

    private static int sumTimings() {
        int sum = 0;
        for (int i = 0; i < TIMING_DATA.length - 1; i++) {
            sum += TIMING_DATA[i];
        }
        return sum;
    }

    /** 原版 {@code DemoAction}（$0717）：1 基游标，0 表示还没开始。 */
    private int action;

    /** 原版 {@code DemoActionTimer}（$0718）。 */
    private int timer;

    /** 是否已经播完（原版「置进位」那一支，asm:1100/1109）。 */
    private boolean over;

    /** 已播帧数（自测用，正常路径上等于 {@link #TOTAL_FRAMES} 之后停住）。 */
    private int frames;

    public int action() {
        return action;
    }

    public int timer() {
        return timer;
    }

    public boolean over() {
        return over;
    }

    public int frames() {
        return frames;
    }

    /**
     * 推进一帧演示，返回本帧的按键位串（原版写进 {@code SavedJoypad1Bits} 的那个字节）。
     *
     * <p>播完之后返回 {@code 0}（放开的空输入）；调用方应当先看 {@link #over()}，
     * 因为原版在 {@code DemoOver} 那一帧直接 {@code rts} 进位，<b>不</b>再跑游戏引擎。
     */
    public int nextBits() {
        if (over) {
            return 0;
        }
        int idx = action;
        if (timer == 0) {
            // asm:1101-1104：本段计时到期（或首帧），推进到下一段并装载它的计时值。
            idx++;
            action = idx;
            timer = TIMING_DATA[idx - 1];
            if (timer == 0) {
                // asm:1104 beq DemoOver：计时表读到哨兵 → 演示结束，本帧不产生按键。
                over = true;
                return 0;
            }
        }
        // asm:1105-1108：写下本段按键位并让计时器递减一。
        int bits = ACTION_DATA[idx - 1];
        timer--;
        frames++;
        return bits;
    }

    /**
     * 把原版手柄位串翻成 {@link Input}。
     *
     * <p>位映射逐条来自 asm:651-658：{@code A→jump}、{@code B→run}（原版 B 是跑与火球）、
     * 四个方向位一一对应。{@code Start}/{@code Select} 不进 {@link Input}——它们不参与物理，
     * 由 UI 层的确认/选择键单独处理。
     */
    public static Input toInput(int bits) {
        return new Input(
                (bits & LEFT_DIR) != 0,
                (bits & RIGHT_DIR) != 0,
                (bits & UP_DIR) != 0,
                (bits & DOWN_DIR) != 0,
                (bits & B_BUTTON) != 0,
                (bits & A_BUTTON) != 0);
    }
}
