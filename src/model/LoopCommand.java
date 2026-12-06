package model;

/**
 * 循环命令（对象索引 45 / {@code $4b}）：4-4 / 7-4 / 8-4 三个城堡关的「走错就退回四页」。
 *
 * <h2>它不是对象自己的动作</h2>
 * 跳转表第 45 项指向 {@code LoopCmdE}，而 {@code LoopCmdE} 本体只有 {@code rts}
 * （asm:3455）——<b>空桩</b>。真正发生的事在解析器里：asm:3400-3404 判出
 * {@code b1 & $7f == $4b}（行 13 且 d6 置位）后 {@code inc LoopCommand}，
 * 只是挂起一个标志。所以「解到这个对象」<b>不等于</b>「立刻回卷」。
 *
 * <h2>结算在 ProcLoopCommand（asm:7827-7866）</h2>
 * <pre>
 * 若 LoopCommand == 0            → 跳过（标志没挂起）
 * 若 CurrentColumnPos != 0       → 跳过（渲染器没站在新一页的第 0 列）
 * 从高到低扫 11 条表项 y：
 *   世界号不符 → 下一条
 *   页号不符   → 下一条
 *   玩家 Y 精确相等且 Player_State == 0 → 站对
 *   （世界号是 6，即 7-x）站错也算「经过一次」
 * 站对且不是世界 7 → 直接清标志放行
 * 站对且是世界 7   → 正确计数 +1，经过计数 +1；经过满 3 次后要求正确也满 3 次，否则回卷
 * 站错且不是世界 7 → 回卷
 * 全部表项都不符   → 跳到 ChkEnemyFrenzy，**标志不清**，留到下一个页号再试
 * </pre>
 *
 * 最后一条是最容易读错的地方：<b>表里的页号不是对象自己的页号</b>。实测三关的偏移
 * 各不相同（4-4、7-4 为「对象页 + 1」，8-4 为 +3/+4/+2），正说明标志会一直挂着、
 * 等到真正要判的那一页才结算。所以实现里绝不能拿对象所在页当门控页去比。
 *
 * <h2>回卷（asm:7797-7825 ExecGameLoopback）</h2>
 * 玩家 / 渲染器 / 屏幕左缘 / 屏幕右缘 / 对象页<b>各减 4 页</b>，然后把
 * {@code EnemyDataOffset}、{@code EnemyObjectPageSel}、{@code AreaObjectPageSel} 清零
 * ——等于让敌人对象流从头上重新解一遍；{@code AreaDataOffset} 则改成
 * {@link #BACK_OFFSET} 里对应的字节偏移（重画关卡用，本工程整关预解码，只需记住它
 * 用于差分核对）。随后调用方 {@code jsr KillAllEnemies} 清空敌人。
 *
 * <p>本类的职责只有「判定」：它不认识世界与相机，只吃标量、吐出结论，
 * 这样 {@code SelfTest} 能直接驱动状态机做确定性断言，不必真的把玩家摆到 4-4 的迷宫点位上。
 */
public final class LoopCommand {

    /**
     * asm:7788 {@code LoopCmdWorldNumber}。注意是 {@code WorldNumber}——从 0 起算，
     * 所以 {@code $03} 是 4-x、{@code $06} 是 7-x、{@code $07} 是 8-x。
     */
    static final int[] WORLD_NUMBER = {0x03, 0x03, 0x06, 0x06, 0x06, 0x06, 0x06, 0x06, 0x07, 0x07, 0x07};

    /** asm:7791 {@code LoopCmdPageNumber}：门控页号（渲染器当前页，不是对象页）。 */
    static final int[] PAGE = {0x05, 0x09, 0x04, 0x05, 0x06, 0x08, 0x09, 0x0a, 0x06, 0x0b, 0x10};

    /** asm:7794 {@code LoopCmdYPosition}：玩家 Y 必须<b>精确等于</b>这些值。 */
    static final int[] PLAYER_Y = {0x40, 0xb0, 0xb0, 0x80, 0x40, 0x40, 0x80, 0x40, 0xf0, 0xf0, 0xf0};

    /**
     * asm:4352 {@code AreaDataOfsLoopback}：回卷后 {@code AreaDataOffset} 要落到的
     * 字节偏移，下标是命中的表项序号（不是对象序号）。
     */
    static final int[] BACK_OFFSET = {0x12, 0x36, 0x0e, 0x0e, 0x0e, 0x32, 0x32, 0x32, 0x0a, 0x26, 0x40};

    /** 世界 7 的那个「双计数器」分支；asm:636 {@code World7 = 6}（即 WorldNumber 口径的 7-x）。 */
    private static final int WORLD_7_NUMBER = 6;

    /** 世界 7 要连过 3 个门控、且 3 个都站对才放行（asm:7852-7859 比较 {@code #$03}）。 */
    private static final int WORLD_7_PARTS = 3;

    /** 判定结论。 */
    public enum Verdict {
        /** 没有可判的东西（标志没挂起 / 渲染器没到页首 / 页号全不命中）。 */
        NONE,
        /** 命中且站对，放行；标志已清。 */
        PASS,
        /** 命中但站错（或世界 7 累计错够次数），要回卷。 */
        LOOPBACK,
    }

    /** {@link #evaluate} 的完整结果：结论 + 命中的表项序号（回卷时用来取字节偏移）。 */
    public static final class Result {
        public final Verdict verdict;
        /** 命中的表项序号（0-10）；{@link Verdict#NONE} 时为 -1。 */
        public final int entry;
        /** 回卷目标（{@code AreaDataOfsLoopback[entry]}）；非回卷时为 -1。 */
        public final int backOffset;

        Result(Verdict verdict, int entry) {
            this.verdict = verdict;
            this.entry = entry;
            this.backOffset = (verdict == Verdict.LOOPBACK && entry >= 0) ? BACK_OFFSET[entry] : -1;
        }

        static final Result NONE = new Result(Verdict.NONE, -1);

        @Override
        public String toString() {
            return verdict + (entry >= 0 ? "(entry=" + entry + ", back=0x"
                    + Integer.toHexString(backOffset) + ")" : "");
        }
    }

    /** 原版 {@code LoopCommand}（$0745）：是否已解到循环命令对象。 */
    private boolean pending;

    /** 原版 {@code MultiLoopPassCntr}（$06da）：世界 7 的「经过次数」。 */
    private int passCounter;

    /** 原版 {@code MultiLoopCorrectCntr}（$06d9）：世界 7 的「站对次数」。 */
    private int correctCounter;

    /** 是否已挂起标志。 */
    public boolean pending() { return pending; }

    /** 世界 7 的经过次数（差分 / 自测用）。 */
    public int passCounter() { return passCounter; }

    /** 世界 7 的站对次数（差分 / 自测用）。 */
    public int correctCounter() { return correctCounter; }

    /**
     * 解到一个循环命令对象时调用（原版 asm:3404 {@code inc LoopCommand}）。
     *
     * <p>原版是 {@code inc} 而不是置 1，但因为标志在每次结算后都会被清，
     * 实际不可能同时挂起两个，这里用 boolean 等价表达。
     */
    public void noteParsed() {
        pending = true;
    }

    /** 清标志与两个计数器（原版 {@code InitMLp} / {@code InitLCmd}）。 */
    private void reset() {
        pending = false;
        passCounter = 0;
        correctCounter = 0;
    }

    /**
     * 结算一次。
     *
     * @param worldNumber  1 起的关卡世界号（{@code World.world()}），内部换算成 {@code WorldNumber}
     * @param parserPage   渲染器当前页（原版 {@code CurrentPageLoc}）；见 {@link World#parserPage}
     * @param columnZero   渲染器是否正站在该页的第 0 列（原版 {@code CurrentColumnPos == 0}）
     * @param playerY      玩家 Y 像素（原版 {@code Player_Y_Position}，按<b>精确相等</b>比较）
     * @param standing     是否站在地面上（原版 {@code Player_State == 0}）
     */
    public Result evaluate(int worldNumber, int parserPage, boolean columnZero,
                           int playerY, boolean standing) {
        if (!pending || !columnZero) {
            return Result.NONE;
        }
        int wn = worldNumber - 1;
        for (int i = WORLD_NUMBER.length - 1; i >= 0; i--) {
            // 原版从表尾往前扫（ldy #$0b / FindLoop: dey）。同一世界内页号互不相同，
            // 顺序不影响结论，但照原样保留以便逐条对照反汇编。
            if (WORLD_NUMBER[i] != wn || PAGE[i] != parserPage) {
                continue;
            }
            boolean exact = playerY == PLAYER_Y[i] && standing;
            if (!exact) {
                if (wn == WORLD_7_NUMBER) {
                    // asm:7859-7862 WrongChk：世界 7 站错也算「经过一次」，
                    // 三次里只要有一次不对，最终就回卷。
                    return world7Count(false, i);
                }
                reset();
                return new Result(Verdict.LOOPBACK, i);
            }
            if (wn != WORLD_7_NUMBER) {
                reset();
                return new Result(Verdict.PASS, i);
            }
            return world7Count(true, i);
        }
        // 页号全不命中：跳到 ChkEnemyFrenzy，标志**不清**（asm:7830-7832）。
        return Result.NONE;
    }

    /**
     * 世界 7 的分段计数（asm:7849-7866）。
     *
     * @param entry 命中的表项序号；回卷时 {@code y} 寄存器仍指着它，
     *              {@code ExecGameLoopback} 正是用这个下标去取 {@code AreaDataOfsLoopback}
     */
    private Result world7Count(boolean correct, int entry) {
        if (correct) {
            correctCounter++;
        }
        passCounter++;
        if (passCounter < WORLD_7_PARTS) {
            // 还没凑满三段：清标志（InitLCmd 只清标志，**不清计数器**），等下一个门控。
            pending = false;
            return Result.NONE;
        }
        boolean allCorrect = correctCounter == WORLD_7_PARTS;
        reset();
        return allCorrect ? new Result(Verdict.PASS, entry) : new Result(Verdict.LOOPBACK, entry);
    }
}
