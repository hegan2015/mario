package ui;

import java.awt.image.BufferedImage;

/**
 * CHR 图块表（02-architecture.md §4.6、04-detailed-design.md）。
 *
 * <p>NES 的图形数据以 8×8 图块（tile）为单位存在 CHR ROM / CHR RAM 里。
 * 每个图块是 2bpp 平面格式：16 字节 = 两张 8 字节位平面。
 *
 * <p><b>P0 阶段无 CHR 数据</b>（需求 R7.2：图块需从 ROM 提取，无 ROM 不可得）。
 * 因此本类只实现「给定索引 → 返回占位图案」的结构骨架，
 * 真实的 2bpp 解码留到 P1，由 {@code tools/extract_chr.py} 产出数据后填充。
 *
 * <p>为什么现在就要有 CHR 解码的骨架：渲染管线若等到有图块才搭，
 * 版面/HUD/滚动这些与图块无关的部分就无法提前对齐，会拖慢后续所有验证。
 */
public final class ChrSheet {

    /** 图块边长（NES 固定 8×8）。这不是待核准物理常量，是硬件规格。 */
    public static final int TILE_SIZE = 8;

    /** 一个图块的字节数（2bpp × 8 行）。 */
    public static final int TILE_BYTES = 16;

    /** 每行 8 像素的调色板索引缓存，避免每次绘制重复解码。 */
    private final int[][] paletteIndices;

    /**
     * 按象限缓存的点阵：{@code [quad][tile]}，quad 0..3 = 左上/左下/右上/右下。
     *
     * <p>砖缝错位、金币椭圆、水管管口都要跨 4 个 tile 才画得对，所以按象限分别
     * 生成并缓存；{@link #tileIndices(int)} 那个不带象限的缓存仍保留给
     * 「只画单个 8×8 图案」的调用方（<code>ChrFont</code> 等）。
     */
    private final int[][][] quadIndices = new int[4][][];

    /**
     * 关卡子调色板表（8 组 × 4 色），决定 tile 里 4 个调色板索引各自的 RGB。
     *
     * <p>数据来自 smbdis.asm 的 {@code GroundPaletteData} 等（见 {@link NesPalette}），
     * 不是自创配色。默认地面关。
     */
    private int[][] paletteTable = NesPalette.GROUND;

    /** 是否已加载真实 CHR 数据。false 时绘制占位棋盘格，便于肉眼分辨「没有图块」。 */
    private final boolean loaded;

    private ChrSheet(int tileCount, boolean loaded) {
        this.paletteIndices = new int[tileCount][];
        for (int q = 0; q < 4; q++) {
            this.quadIndices[q] = new int[tileCount][];
        }
        this.loaded = loaded;
    }

    /**
     * 指定该图块表使用的关卡子调色板。
     *
     * <p>地道关/城堡关的同一 tile 号颜色不同，必须按关卡传入对应表，
     * 否则地下关会用地面关的配色画（原版不会）。
     */
    public ChrSheet withPalette(int[][] table) {
        this.paletteTable = table;
        return this;
    }

    /** 当前使用的关卡子调色板表，供渲染器统一取色（如精灵配色）。 */
    public int[][] paletteTable() {
        return paletteTable;
    }

    /**
     * 创建占位图块表（无 ROM 时使用）。
     *
     * @param tileCount 图块数量，占位用 256（一个 pattern table）
     */
    public static ChrSheet placeholder(int tileCount) {
        return new ChrSheet(tileCount, false);
    }

    public boolean isLoaded() {
        return loaded;
    }

    public int tileCount() {
        return paletteIndices.length;
    }

    /**
     * 取一个图块的 64 个调色板索引（行优先），不带象限（视作左上）。
     *
     * <p>无 ROM 时走 {@link TileArt} 的手绘图案：砖块画砖缝、地面画石块、水管画
     * 管身高光、金币画椭圆——原来的占位实现是棋盘格/纯色，导致各类图块在画面上
     * 无法区分。真实 CHR 到位后改 {@link #load} 即可，本层不再参与。
     */
    public int[] tileIndices(int index) {
        return tileIndices(index, 0);
    }

    /** 取一个图块在指定象限的点阵，quad 0=左上 1=左下 2=右上 3=右下。 */
    public int[] tileIndices(int index, int quad) {
        int[] cached = quadIndices[quad][index];
        if (cached != null) {
            return cached;
        }
        int[] px = TileArt.pattern(index, quad);
        quadIndices[quad][index] = px;
        if (quad == 0) {
            paletteIndices[index] = px;          // 兼容「只取一块图案」的旧调用
        }
        return px;
    }

    /**
     * 调色板颜色（ARGB），用子调色板 0。
     *
     * <p>颜色 0 统一显示为通用背景色，由 {@link NesPalette#color} 按硬件行为处理。
     */
    public int color(int slot) {
        return NesPalette.color(paletteTable, 0, slot);
    }

    /** 指定子调色板（0-3）与颜色号（0-3）取 ARGB。 */
    public int color(int subPalette, int slot) {
        return NesPalette.color(paletteTable, subPalette, slot);
    }

    /** 把一个图块画到目标图像左上角 (dx, dy)，尺寸为 CHR pattern 尺寸（8×8）。 */
    public void drawTile(BufferedImage dst, int index, int dx, int dy) {
        drawTileAt(dst, index, dx, dy, TILE_SIZE);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，用子调色板 0。
     *
     * <p>为什么需要放大：CHR pattern 固定 8×8，而 SMB 的<b>逻辑瓦片</b>是 16×16
     * （4 个 pattern 拼成）。P0 用占位图案，因此直接最近邻放大，不做四联拼接。
     *
     * @param size 目标边长（像素），必须是 8 的整数倍以便整块放大
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size) {
        drawTileAt(dst, index, dx, dy, size, 0);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，指定子调色板。
     *
     * @param size       目标边长（像素），必须是 8 的整数倍以便整块放大
     * @param subPalette 子调色板号 0-3，来自 metatile 的高 2 位（asm:1817-1819）
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size, int subPalette) {
        drawTileAt(dst, index, dx, dy, size, subPalette, 0);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，指定子调色板与象限。
     *
     * @param quad 该 tile 在所属 metatile 里的位置：0=左上 1=左下 2=右上 3=右下。
     *             跨 tile 的图案（砖缝错位、金币椭圆、水管管口）依赖它才能对齐。
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size,
                           int subPalette, int quad) {
        if (size <= 0 || size % TILE_SIZE != 0) {
            throw new IllegalArgumentException(
                    "瓦片边长必须是 " + TILE_SIZE + " 的正整数倍，实际=" + size);
        }
        int scale = size / TILE_SIZE;
        int[] px = tileIndices(index, quad);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int tx = dx + x;
                int ty = dy + y;
                if (tx < 0 || ty < 0 || tx >= dst.getWidth() || ty >= dst.getHeight()) {
                    continue;
                }
                int srcIndex = px[(y / scale) * TILE_SIZE + (x / scale)];
                dst.setRGB(tx, ty, color(subPalette, srcIndex));
            }
        }
    }

    /**
     * 画一个 metatile：2×2 个 8×8 tile，拼成 16×16。
     *
     * <p>tile 号与调色板组都来自 asm（{@link MetatileGraphics}），
     * 前者由 metatile 的低 6 位查表，后者由高 2 位决定。
     *
     * @param mt   metatile 号（关卡数据里存的就是它）
     * @param size 目标边长，应为 16（逻辑瓦片）
     */
    public void drawMetatile(BufferedImage dst, int mt, int dx, int dy, int size) {
        int[] t = MetatileGraphics.tiles(mt);
        int group = MetatileGraphics.paletteGroup(mt);
        int half = size / 2;
        // 象限编号与 MetatileGraphics 的 4 项顺序一致：0=左上 1=左下 2=右上 3=右下
        drawTileAt(dst, t[0], dx, dy, half, group, 0);                 // 左上
        drawTileAt(dst, t[1], dx, dy + half, half, group, 1);          // 左下
        drawTileAt(dst, t[2], dx + half, dy, half, group, 2);          // 右上
        drawTileAt(dst, t[3], dx + half, dy + half, half, group, 3);   // 右下
    }
}
