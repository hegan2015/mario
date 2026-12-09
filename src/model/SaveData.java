package model;

/**
 * 续关存档的内容：<b>可续关的世界号 + 关卡号，以及一个最高分</b>。
 *
 * <h2>为什么字段这么少</h2>
 * 原版的「秘技续关」只保存一样东西：{@code ContinueWorld}（asm:224 {@code $07fd}）。
 * 它在 Game Over 且无人可接手时写入当前世界号（asm:2982-2983
 * {@code lda WorldNumber / sta ContinueWorld}），之后在标题画面按
 * <b>A + Start</b> 才会被读走（asm:1039-1041 {@code lda ContinueWorld / jsr GoContinue}），
 * {@code GoContinue} 只做两件事：{@code WorldNumber = ContinueWorld}、
 * {@code AreaNumber = 0}（asm:1057-1060）。
 *
 * <p>所以续关<b>不保留</b>分数、金币、命数、玩家形态——{@code ChkContinue} 后面紧跟的
 * {@code InitScores}（asm:1053-1055）把 {@code ScoreAndCoinDisplay} 全部清零，命数由
 * {@code InitializeGame} 重新给 3 条（asm:2723）。照抄这一点很重要：把分数也存下来
 * 会让「续关」变成「无敌重开」，与原版的取舍相反。
 *
 * <p>唯一多做的一件事是把 {@code TopScoreDisplay}（最高分）一起落盘。理由是它本来就在
 * 上电初值里被清成 0（原版 {@code InitializeGame} 清内存），而本作是文件存档而非卡带 RAM，
 * 「断电就丢最高分」在这里没有任何硬件理由，纯属缺陷。
 *
 * <h2>本作偏离：额外保存关卡号</h2>
 * 原版 {@code GoContinue} 会把 {@code AreaNumber} 强制清成 0（asm:1057-1060），也就是
 * <b>只续到「那个世界的第一关」</b>。本作额外把 Game Over 那一刻所在的关卡号也存下来，
 * 续关回到 {@code world-stage} 本身。取舍理由：在本作里换世界要经过 3 个 -1/-2/-3 关
 * 才能到第 4 关，只存世界号等于把玩家踢回一整段已经打过的内容；而关卡号是同一时刻
 * 已知的数据，多存一个字段不额外增加任何落盘次数。
 * <b>落盘时机仍与原版一致：只有 Game Over 写 world+stage</b>（asm:2982-2983），
 * 中途关窗不更新续关点，见 {@code MarioGame#onWindowClosing}。
 *
 * <h2>格式</h2>
 * 单行 {@code world=<0-8>;stage=<1-4>;topScore=<非负整数>}，只含 ASCII，便于人眼看懂与手改。
 * 旧版没有 {@code stage} 字段的文件照样能读（缺字段按第 1 关处理）。
 * 解析失败一律返回 {@link #fresh()}（等于「没有存档」），绝不让坏文件把游戏卡在启动阶段。
 */
public final class SaveData {

    /** 没有存档时的世界号。原版 {@code ContinueWorld} 上电初值是 0，而世界号从 1 起。 */
    public static final int NO_CONTINUE = 0;

    /** 世界号上限：SMB 只有 8 个世界。 */
    public static final int MAX_WORLD = 8;

    /**
     * 关卡号上限，与 {@code LevelLoader.STAGES} 同值。
     *
     * <p>这里<b>不</b>直接引用 {@code LevelLoader.STAGES}：那会让一个纯数据类依赖关卡表，
     * 存档解析（在任何关卡加载之前就要跑）被拖上加载器。两处都写 4 的话，改关卡数时
     * 必须同步，靠下面的断言用例来兜住「夹紧边界与关卡表一致」。
     */
    public static final int MAX_STAGE = 4;

    /** 没有存档时的关卡号。原版 {@code AreaNumber} 从 0 起，本作按 1 起的习惯存 1。 */
    public static final int FIRST_STAGE = 1;

    /** 续关起点所在的世界号，{@link #NO_CONTINUE} = 没有可续的进度。 */
    public final int continueWorld;

    /** 续关起点所在的关卡号，只在 {@link #continueWorld} 有意义时起作用。 */
    public final int continueStage;

    /** 历史最高分，对应原版 {@code TopScoreDisplay}。 */
    public final int topScore;

    public SaveData(int continueWorld, int continueStage, int topScore) {
        this.continueWorld = clampWorld(continueWorld);
        this.continueStage = clampStage(continueStage);
        this.topScore = Math.max(0, topScore);
    }

    /** 不关心关卡号的场合（旧代码与用例）：起点按第 1 关。 */
    public SaveData(int continueWorld, int topScore) {
        this(continueWorld, FIRST_STAGE, topScore);
    }

    /** 空存档：从 1-1 起步、最高分 0。 */
    public static SaveData fresh() {
        return new SaveData(NO_CONTINUE, FIRST_STAGE, 0);
    }

    /** 是否有可续的进度。 */
    public boolean hasContinue() {
        return continueWorld != NO_CONTINUE;
    }

    /** 记下最高分（只升不降），续关点保持不变。 */
    public SaveData withTopScore(int score) {
        return new SaveData(continueWorld, continueStage, Math.max(topScore, score));
    }

    /**
     * 记下续关点：世界号 + 当前关卡号。没有可续进度（world=0）时关卡号仍按原样存着，
     * 由 {@link #hasContinue()} 决定它是否被用到。
     */
    public SaveData withContinuePoint(int world, int stage) {
        return new SaveData(world, stage, topScore);
    }

    /** 只改世界号、关卡号退回第 1 关（等价于原版 {@code GoContinue} 的 AreaNumber=0）。 */
    public SaveData withContinueWorld(int world) {
        return new SaveData(world, FIRST_STAGE, topScore);
    }

    /** 序列化成一行文本，结尾带换行。 */
    public String encode() {
        return "world=" + continueWorld + ";stage=" + continueStage
                + ";topScore=" + topScore + "\n";
    }

    /**
     * 解析 {@link #encode()} 的产物。
     *
     * <p>宽容策略：缺字段按默认值、数值越界夹紧、完全读不懂返回 {@link #fresh()}。
     * 存档是「锦上添花」的功能，任何情况下都不该让游戏起不来。
     */
    public static SaveData decode(String text) {
        if (text == null) {
            return fresh();
        }
        int world = NO_CONTINUE;
        int stage = FIRST_STAGE;
        int top = 0;
        for (String field : text.trim().split("[;\\n]")) {
            int eq = field.indexOf('=');
            if (eq < 0) {
                continue;
            }
            String key = field.substring(0, eq).trim();
            String value = field.substring(eq + 1).trim();
            int n;
            try {
                n = Integer.parseInt(value);
            } catch (NumberFormatException e) {
                continue;                       // 坏字段跳过，不影响其它字段
            }
            switch (key) {
                case "world" -> world = clampWorld(n);
                case "stage" -> stage = clampStage(n);
                case "topScore" -> top = Math.max(0, n);
                default -> { }                  // 未知键忽略，兼容以后加字段
            }
        }
        return new SaveData(world, stage, top);
    }

    private static int clampWorld(int w) {
        return Math.min(MAX_WORLD, Math.max(NO_CONTINUE, w));
    }

    private static int clampStage(int s) {
        return Math.min(MAX_STAGE, Math.max(FIRST_STAGE, s));
    }

    @Override
    public String toString() {
        return "SaveData{world=" + continueWorld + " stage=" + continueStage
                + " topScore=" + topScore + "}";
    }
}
