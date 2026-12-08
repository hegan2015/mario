package model;

/**
 * 续关存档的内容：<b>只有一个世界号和一个最高分</b>。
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
 * <h2>格式</h2>
 * 单行 {@code world=<0-8>;topScore=<非负整数>}，只含 ASCII，便于人眼看懂与手改。
 * 解析失败一律返回 {@link #fresh()}（等于「没有存档」），绝不让坏文件把游戏卡在启动阶段。
 */
public final class SaveData {

    /** 没有存档时的世界号。原版 {@code ContinueWorld} 上电初值是 0，而世界号从 1 起。 */
    public static final int NO_CONTINUE = 0;

    /** 世界号上限：SMB 只有 8 个世界。 */
    public static final int MAX_WORLD = 8;

    /** 续关起点所在的世界号，{@link #NO_CONTINUE} = 没有可续的进度。 */
    public final int continueWorld;

    /** 历史最高分，对应原版 {@code TopScoreDisplay}。 */
    public final int topScore;

    public SaveData(int continueWorld, int topScore) {
        this.continueWorld = clampWorld(continueWorld);
        this.topScore = Math.max(0, topScore);
    }

    /** 空存档：从 1-1 起步、最高分 0。 */
    public static SaveData fresh() {
        return new SaveData(NO_CONTINUE, 0);
    }

    /** 是否有可续的进度。 */
    public boolean hasContinue() {
        return continueWorld != NO_CONTINUE;
    }

    /** 记下最高分（只升不降）。 */
    public SaveData withTopScore(int score) {
        return new SaveData(continueWorld, Math.max(topScore, score));
    }

    /** 记下续关世界号。 */
    public SaveData withContinueWorld(int world) {
        return new SaveData(world, topScore);
    }

    /** 序列化成一行文本，结尾带换行。 */
    public String encode() {
        return "world=" + continueWorld + ";topScore=" + topScore + "\n";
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
                case "topScore" -> top = Math.max(0, n);
                default -> { }                  // 未知键忽略，兼容以后加字段
            }
        }
        return new SaveData(world, top);
    }

    private static int clampWorld(int w) {
        return Math.min(MAX_WORLD, Math.max(NO_CONTINUE, w));
    }

    @Override
    public String toString() {
        return "SaveData{world=" + continueWorld + " topScore=" + topScore + "}";
    }
}
