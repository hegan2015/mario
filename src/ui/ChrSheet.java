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

    /** NES 4 色调色板（索引 0..3）。P0 用灰度占位，真实调色板由关卡背景类型决定。 */
    private final int[] rgb;

    /** 是否已加载真实 CHR 数据。false 时绘制占位棋盘格，便于肉眼分辨「没有图块」。 */
    private final boolean loaded;

    private ChrSheet(int tileCount, boolean loaded) {
        this.paletteIndices = new int[tileCount][];
        this.loaded = loaded;
        this.rgb = new int[]{0xFF000000, 0xFF555555, 0xFFAAAAAA, 0xFFFFFFFF};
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
     * 取一个图块的 64 个调色板索引（行优先）。
     *
     * <p>P0 占位实现：生成可肉眼识别的棋盘格，且随索引变化，
     * 这样渲染自测能验证「不同索引确实画出不同图案」。
     */
    public int[] tileIndices(int index) {
        int[] cached = paletteIndices[index];
        if (cached != null) {
            return cached;
        }
        int[] px = new int[TILE_SIZE * TILE_SIZE];
        for (int y = 0; y < TILE_SIZE; y++) {
            for (int x = 0; x < TILE_SIZE; x++) {
                // 棋盘格 + 用索引低位扰动，保证不同索引图案不同
                px[y * TILE_SIZE + x] = ((x ^ y) & 1) == 0
                        ? (1 + (index & 1))
                        : (2 + ((index >> 1) & 1));
            }
        }
        paletteIndices[index] = px;
        return px;
    }

    /** 调色板颜色（ARGB）。 */
    public int color(int paletteIndex) {
        return rgb[paletteIndex & 0x3];
    }

    /** 把一个图块画到目标图像左上角 (dx, dy)，尺寸为 CHR pattern 尺寸（8×8）。 */
    public void drawTile(BufferedImage dst, int index, int dx, int dy) {
        drawTileAt(dst, index, dx, dy, TILE_SIZE);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像。
     *
     * <p>为什么需要放大：CHR pattern 固定 8×8，而 SMB 的<b>逻辑瓦片</b>是 16×16
     * （4 个 pattern 拼成）。P0 用占位图案，因此直接最近邻放大，不做四联拼接。
     *
     * @param size 目标边长（像素），必须是 8 的整数倍以便整块放大
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size) {
        if (size <= 0 || size % TILE_SIZE != 0) {
            throw new IllegalArgumentException(
                    "瓦片边长必须是 " + TILE_SIZE + " 的正整数倍，实际=" + size);
        }
        int scale = size / TILE_SIZE;
        int[] px = tileIndices(index);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int tx = dx + x;
                int ty = dy + y;
                if (tx < 0 || ty < 0 || tx >= dst.getWidth() || ty >= dst.getHeight()) {
                    continue;
                }
                int srcIndex = px[(y / scale) * TILE_SIZE + (x / scale)];
                dst.setRGB(tx, ty, color(srcIndex));
            }
        }
    }
}
