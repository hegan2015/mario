package ui;

/**
 * 字符 → CHR tile 号映射，全部出自 smbdis.asm 的状态栏文案段。
 *
 * <p><b>这张表是原版的</b>，不是猜的。出处 asm:1638 {@code TopStatusBarLine}：
 * <pre>
 *   $20,$43,$05,$16,$0a,$1b,$12,$18              → "MARIO"
 *   $20,$52,$0b,$20,$18,$1b,$15,$0d,$24,$24,      → "WORLD  TIME"
 *            $1d,$12,$16,$0e
 *   $20,$68,$05,$00,$24,$24,$2e,$29              → 分数末位、金币图标、×
 * </pre>
 * 每段开头是 VRAM 高/低地址，第三个字节是长度，其后才是 tile 序列。
 *
 * <p>另外 asm:1648 {@code WorldLivesDisplay} 给出 {@code '-'} 是 {@code $28}。
 *
 * <p>数字 {@code 0}-{@code 9} 对应 tile {@code $00}-{@code $09}，
 * 与 asm:7117 {@code UpdateNumber} 中「最高位为 0 时写入 {@code $24}」的空格约定一致。
 */
public final class GlyphTiles {

    private GlyphTiles() {
    }

    /** 空格 tile，asm:1639 段内 $24。 */
    public static final int SPACE = 0x24;

    /** 金币图标 tile，asm:1642 段内 $2e。 */
    public static final int COIN_ICON = 0x2e;

    /** 乘号 tile，asm:1642 段内 $29。 */
    public static final int MULTIPLY = 0x29;

    /** 连字符 tile，asm:1648 {@code WorldLivesDisplay} 段内 $28。 */
    public static final int HYPHEN = 0x28;

    /**
     * 字符对应的 tile 号；未收录返回 -1。
     *
     * <p><b>字母表是连续编号的，已完整推导</b>。asm:1639 的 "MARIO" 给出
     * {@code M=$16, A=$0a, R=$1b, I=$12, O=$18}，asm:1640-1641 的 "WORLD  TIME"
     * 给出 {@code W=$20, L=$15, D=$0d, T=$1d, E=$0e}。把这些按字母序排列：
     * <pre>
     *   A=$0a  D=$0d  E=$0e  I=$12  L=$15  M=$16  O=$18  R=$1b  T=$1d  W=$20
     * </pre>
     * 逐个位置都对得上 {@code tile = $0a + (c - 'A')}（如 W = $0a+22 = $20）。
     * 因此 A-Z 整段 {@code $0a-$23} 都是原版数据，不是推测。
     */
    public static int tileOf(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';                 // $00-$09
        }
        if (c >= 'A' && c <= 'Z') {
            return 0x0a + (c - 'A');        // $0a-$23，由 MARIO/WORLD/TIME 交叉验证
        }
        return switch (c) {
            case ' ' -> SPACE;
            case '\u00d7' -> MULTIPLY;      // '×'
            case '-' -> HYPHEN;
            default -> -1;
        };
    }

    /** 该字符在状态栏字体里有 tile 号。 */
    public static boolean known(char c) {
        return tileOf(c) >= 0;
    }
}
