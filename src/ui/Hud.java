package ui;

import java.awt.image.BufferedImage;

import model.Level;
import model.World;

/**
 * 状态栏（HUD）渲染，布局逐项照 smbdis.asm 搬。
 *
 * <p><b>布局出处</b>：asm:1638 {@code TopStatusBarLine} 给出固定文案与 VRAM 地址，
 * asm:2520 {@code StatusBarData} 给出三个数字字段的 VRAM 地址与位数。
 * VRAM 地址 {@code $20xx} 的 xx 即「行 × 32 + 列」：
 * <pre>
 *   $2043 → 第 2 行第 3 列  "MARIO"          (asm:1639)
 *   $2052 → 第 2 行第 18 列 "WORLD  TIME"    (asm:1640-1641)
 *   $2062 → 第 3 行第 2 列  分数 6 位        (asm:2524)
 *   $2068 → 第 3 行第 8 列  金币图标与 ×     (asm:1642)
 *   $206d → 第 3 行第 13 列 金币 2 位        (asm:2526)
 *   $207a → 第 3 行第 26 列 计时 3 位        (asm:2528)
 * </pre>
 *
 * <p><b>字形来源已抽象成 {@link Font}</b>：本类只负责「在第几列第几行画什么 tile」，
 * 具体字形由 {@link Font} 提供。默认用 {@link BitmapFont}（内置点阵占位，<b>非原版字形</b>）；
 * CHR 到位后只需把 {@link Renderer} 传入的字体换成 {@link ChrFont}，本文件一行不用改。
 *
 * <p>字符 → tile 号的换算在 {@link GlyphTiles}，那张表出自 asm:1638 的文案字节，是原版的。
 */
public final class Hud {

    private Hud() {
    }

    /** 一个字符格 8 像素，与 CHR tile 同尺寸。 */
    private static final int TILE = 8;

    /** 文案行：asm:1638 TopStatusBarLine 写在第 2 行。 */
    private static final int LABEL_ROW = 2;

    /** 数字行：asm:2520 StatusBarData 全部落在第 3 行。 */
    private static final int VALUE_ROW = 3;

    private static final int MARIO_COL = 3;      // asm:1639 $2043
    private static final int WORLD_COL = 18;     // asm:1640 $2052
    private static final int TIME_COL = 25;      // "WORLD  TIME" 中 T 的位置
    private static final int SCORE_COL = 2;      // asm:2524 $2062
    private static final int SCORE_DIGITS = 6;   // asm:2524 长度 $06
    private static final int COIN_ICON_COL = 11; // asm:1642 $2068 段内 $2e
    private static final int COIN_TIMES_COL = 12;// asm:1642 段内 $29
    private static final int COINS_COL = 13;     // asm:2526 $206d
    private static final int COINS_DIGITS = 2;   // asm:2526 长度 $02
    private static final int LEVEL_COL = 18;     // "WORLD" 正下方
    private static final int TIMER_COL = 26;     // asm:2528 $207a
    private static final int TIMER_DIGITS = 3;   // asm:2528 长度 $03

    /** 字色：NES 调色板的白色。原版状态栏就是单色白字。 */
    private static final int INK = 0xFFFFFFFF;

    /** 默认字体：内置点阵。CHR 到位后由调用方换掉。 */
    private static final Font DEFAULT_FONT = new BitmapFont();

    /** 当前默认字体，供自测与调用方核对。CHR 到位后改这里即可全局换字体。 */
    public static Font defaultFont() {
        return DEFAULT_FONT;
    }

    /** 画整个状态栏。只读 World，不改任何逻辑状态。 */
    public static void draw(BufferedImage img, World world) {
        draw(img, world, DEFAULT_FONT);
    }

    /** 指定字体画状态栏。布局与字体解耦，换字体不动布局。 */
    public static void draw(BufferedImage img, World world, Font font) {
        Level lv = world.level;
        draw(img, font, world.score, world.coins, lv.world() + "-" + lv.stage(), world.timeLeft);
    }

    /**
     * 只靠数值画状态栏（不依赖 {@link World}）。
     *
     * <p>标题画面也要显示同一套状态栏（原版 ScreenRoutines 在执行到
     * {@code DrawTitleScreen} 之前已经跑过 {@code WriteTopStatusLine} 与
     * {@code WriteBottomStatusLine}，asm:1366-1373、asm:1588），但那时还没有
     * 真正的局面可读——分数、金币、计时都是 0，关卡号是 1-1。
     */
    public static void draw(BufferedImage img, Font font, int score, int coins,
                            String level, int timeLeft) {
        text(img, font, "MARIO", MARIO_COL, LABEL_ROW);
        text(img, font, "WORLD", WORLD_COL, LABEL_ROW);
        text(img, font, "TIME", TIME_COL, LABEL_ROW);

        digits(img, font, score, SCORE_DIGITS, SCORE_COL, VALUE_ROW, true);

        // 金币图标：asm:1642 段内 $2e 那枚金币 tile
        font.drawTile(img, GlyphTiles.COIN_ICON, COIN_ICON_COL * TILE, VALUE_ROW * TILE, INK);
        text(img, font, "\u00d7", COIN_TIMES_COL, VALUE_ROW);
        digits(img, font, coins, COINS_DIGITS, COINS_COL, VALUE_ROW, false);

        text(img, font, level, LEVEL_COL, VALUE_ROW);

        digits(img, font, timeLeft, TIMER_DIGITS, TIMER_COL, VALUE_ROW, false);
    }

    /**
     * 画按位数右对齐的数字。
     *
     * <p>{@code suppressTop} 照 asm:7117-7120 {@code UpdateNumber}：分数最高位为 0 时
     * 改写成空格（{@code lda #$24}，$24 是空格 tile）。原版只对分数做这一位抑制，
     * 金币与计时不抑制。
     */
    static void digits(BufferedImage img, Font font, int value, int count, int col,
                       int row, boolean suppressTop) {
        String s = Integer.toString(Math.max(0, value));
        if (s.length() > count) {
            s = s.substring(s.length() - count);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < count; i++) {
            sb.append('0');
        }
        sb.append(s);

        for (int i = 0; i < count; i++) {
            char c = sb.charAt(i);
            if (suppressTop && i == 0 && c == '0') {
                continue;   // 最高位 0 → 留空，照 asm:7117-7120
            }
            glyph(img, font, c, col + i, row);
        }
    }

    /** 逐字画一串字符，列坐标是 tile 列。 */
    private static void text(BufferedImage img, Font font, String s, int col, int row) {
        for (int i = 0; i < s.length(); i++) {
            glyph(img, font, s.charAt(i), col + i, row);
        }
    }

    private static void glyph(BufferedImage img, Font font, char c, int col, int row) {
        font.draw(img, c, col * TILE, row * TILE, INK);
    }
}
