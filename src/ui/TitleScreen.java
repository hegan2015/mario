package ui;

/**
 * 标题画面的静态版面，直接从 CHR ROM 尾部那段「VRAM 缓冲脚本」解出来。
 *
 * <h2>数据出处（不是手抄的版面）</h2>
 * <p>asm:645 {@code TitleScreenDataOffset = $1ec0}；asm:1588-1612 {@code DrawTitleScreen}
 * 用 {@code PPU_ADDRESS}/{@code PPU_DATA} 从 CHR 读 <b>314</b> 字节（{@code $13a}：
 * 先拷满 {@code $0300} 一页 256 字节，再拷到 {@code $033a}）进 {@code VRAM_Buffer1}，
 * 然后把缓冲交给通用写屏例程 {@code WriteBufferToScreen}（asm:2458）。
 *
 * <h2>脚本格式</h2>
 * <p>与 {@code GameText}（过关文案、传输区横幅）同一套格式，每组三段：
 * <pre>
 *   [VRAM 高字节] [VRAM 低字节] [控制字节] [数据…]
 * </pre>
 * 控制字节（asm:2468-2485 的移位顺序，逐位核对）：
 * <ul>
 *   <li><b>d7</b>：1 = 地址按 1 递增（<b>竖着写</b>，PPU 控制字 bit2 清零）；
 *       0 = 按 32 递增（横着写）；</li>
 *   <li><b>d6</b>：1 = <b>重复写同一个字节</b> {@code len} 次；0 = 依次取 {@code len} 个字节；</li>
 *   <li><b>d5-d0</b>：长度 {@code len}（1..63）。</li>
 * </ul>
 * 单个 {@code $00} 高字节是整段的结束符。
 *
 * <p>地址落在 {@code $20xx-$23xx}：低 10 位即名表内偏移（{@code $03C0} 起是属性表）。
 *
 * <h2>为什么值得从 ROM 解而不是写死版面</h2>
 * <p>解出来的版面能自动跟 ROM 走。实测本仓库用户自备的《超级玛莉》卡带（小霸王合集
 * 里的改版）把标题大 Logo 那一片（第 4-14 行）整片擦成空格，只留三行文字——
 * 手抄版面就会凭空画出原版才有的 Logo，与手上的卡带不符。
 */
public final class TitleScreen {

    /** 脚本在 PPU 空间的起始地址，asm:645。 */
    public static final int SCRIPT_ADDR = 0x1ec0;

    /** 脚本长度（字节），asm:1604-1612 的拷贝循环上限 {@code $13a}。 */
    public static final int SCRIPT_LEN = 0x13a;

    /** 名表列数、行数（256×240 像素 / 8）。 */
    public static final int COLS = 32;
    public static final int ROWS = 30;

    /** 空格 tile，asm:1639 段内的 {@code $24}。整页擦除用的就是它。 */
    public static final int BLANK = GlyphTiles.SPACE;

    /** 蘑菇菜单图标 tile，asm:1066 {@code MushroomIconData} 里的 {@code $ce}。 */
    public static final int MUSHROOM_TILE = 0xce;

    /** 图标所在列，asm:1066 段内地址 {@code $2249} → 第 18 行第 9 列。 */
    public static final int ICON_COL = 9;

    /** 单人游戏时图标所在行，asm:1066 {@code $2249} → 第 18 行（"1 PLAYER GAME" 那行）。 */
    public static final int ICON_ROW_1P = 18;

    /** 双人游戏时图标所在行，asm:1079-1082 往 {@code VRAM_Buffer1+5} 写 {@code $ce}
     *  → 竖着写三格的第 3 格，即第 20 行（"2 PLAYER GAME" 那行）。 */
    public static final int ICON_ROW_2P = 20;

    /** 最高分位置，asm:2521 {@code StatusBarData} 首项 {@code $f0,$06}：
     *  偏移 {@code $f0} → {@code $20f0} = 第 23 行第 16 列，6 位。 */
    public static final int TOP_SCORE_COL = 16;
    public static final int TOP_SCORE_ROW = 23;
    public static final int TOP_SCORE_DIGITS = 6;

    /** 续关提示行（本作自创 UI，非 ROM 版面内容；23 行以下在版面上是空的）。 */
    public static final int CONTINUE_HINT_ROW = 26;

    /**
     * 续关提示文案。只用字模表收录的字符 —— {@link Font#draw} 碰到未收录字符是静默
     * 跳过（{@code Font.java:50} 的 {@code if (t >= 0)} 才落笔），少画一笔不会报错，
     * 只会让两个词挤成一坨。这条约束由 {@code UiSelfTest} 的字形断言守住。
     */
    public static final String CONTINUE_HINT = "PRESS A AND START TO CONTINUE";

    /** 名表 tile 号，行优先 {@code row * COLS + col}。 */
    private final int[] tiles = new int[ROWS * COLS];

    /** 属性表 64 字节（{@code $23C0-$23FF}），每字节管 4×4 个 tile。 */
    private final int[] attrs = new int[64];

    /** 版面是否来自真实 CHR。false = 内置占位版面（无 ROM 时）。 */
    private final boolean fromChr;

    private TitleScreen(boolean fromChr) {
        this.fromChr = fromChr;
        java.util.Arrays.fill(tiles, BLANK);
    }

    public boolean fromChr() {
        return fromChr;
    }

    /** 取某行某列的 tile 号；越界返回 {@link #BLANK}。 */
    public int tileAt(int col, int row) {
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) {
            return BLANK;
        }
        return tiles[row * COLS + col];
    }

    /** 取某行某列所属的属性字节值（0..255）；越界返回 0。 */
    public int attrAt(int col, int row) {
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) {
            return 0;
        }
        return attrs[(row / 4) * 8 + (col / 4)];
    }

    /** 非空格 tile 的个数，供自测判断版面是否真的解出了内容。 */
    public int paintedTiles() {
        int n = 0;
        for (int t : tiles) {
            if (t != BLANK) {
                n++;
            }
        }
        return n;
    }

    /**
     * 从 CHR 取标题画面版面；没有真实 CHR（或 CHR 太小放不下这段数据）时退回内置占位版面。
     *
     * <p>占位版面只复刻「三行文字」的相对位置（{@link #fallback()}），不是原版版面。
     */
    public static TitleScreen of(ChrSheet chr) {
        if (chr == null || !chr.isLoaded() || chr.rawLength() < 0x1000) {
            return fallback();
        }
        int[] script = new int[SCRIPT_LEN];
        for (int i = 0; i < SCRIPT_LEN; i++) {
            int b = chr.ppuByte(SCRIPT_ADDR + i);
            if (b < 0) {
                return fallback();          // CHR 被截断，宁可退回占位也不画半屏乱码
            }
            script[i] = b;
        }
        return decode(script);
    }

    /**
     * 解一段 VRAM 缓冲脚本。
     *
     * <p>包内可见供自测直接喂合成脚本，不必带上 ROM。
     */
    static TitleScreen decode(int[] script) {
        TitleScreen t = new TitleScreen(true);
        int i = 0;
        while (i < script.length) {
            int hi = script[i++] & 0xFF;
            if (hi == 0) {
                break;                      // 结束符，asm:2502
            }
            if (i + 1 >= script.length) {
                break;
            }
            int lo = script[i++] & 0xFF;
            int ctl = script[i++] & 0xFF;
            boolean vertical = (ctl & 0x80) != 0;
            boolean repeat = (ctl & 0x40) != 0;
            int len = ctl & 0x3F;
            int addr = ((hi << 8) | lo) & 0x1FFF;
            int base = addr & 0x3FF;        // 名表内偏移（$03C0 起为属性表）
            int step = vertical ? 32 : 1;

            int data = 0;
            for (int k = 0; k < len; k++) {
                if (!repeat || k == 0) {
                    if (i >= script.length) {
                        return t;
                    }
                    data = script[i++] & 0xFF;
                }
                int at = (base + step * k) & 0x3FF;
                if (at >= 0x3C0) {
                    t.attrs[at - 0x3C0] = data;
                } else {
                    t.tiles[at] = data;
                }
            }
        }
        return t;
    }

    /**
     * 无 ROM 时的占位版面。
     *
     * <p>行号与列号取自本仓库实测的卡带脚本（同一个改版 ROM 解出来的位置），
     * 字符本身走 {@link GlyphTiles} 的原版 tile 号，因此 CHR 一到位就逐像素一致；
     * 没有 CHR 时由 {@link BitmapFont} 画手绘点阵。
     */
    static TitleScreen fallback() {
        TitleScreen t = new TitleScreen(false);
        t.put("1 PLAYER GAME", 11, ICON_ROW_1P);
        t.put("2 PLAYER GAME", 11, ICON_ROW_2P);
        t.put("TOP-", 12, TOP_SCORE_ROW);
        return t;
    }

    private void put(String s, int col, int row) {
        for (int i = 0; i < s.length(); i++) {
            int tile = GlyphTiles.tileOf(s.charAt(i));
            if (tile >= 0) {
                tiles[row * COLS + col + i] = tile;
            }
        }
    }
}
