package ui;

import java.awt.image.BufferedImage;

/**
 * 按 tile 号从 {@link ChrSheet} 取字形的字体实现，CHR ROM 到位后启用。
 *
 * <p><b>为什么现在就要有这个类</b>：原版字形在 CHR ROM 里（需求 R7.1 未放行），
 * 现在只能用 {@link BitmapFont} 的点阵占位。但 {@code Hud} 的布局代码不应该
 * 关心字形从哪来——等到 ROM 可用时，只需把 {@code Hud} 用的 Font 实例换成
 * 本类，布局一行都不用改。这就是缺口 4 的全部目的。
 *
 * <p>与 {@link BitmapFont} 的差别只有一处：字形不是写死的点阵，而是直接读
 * {@link ChrSheet} 的 tile 数据，因此能逐像素还原原版。
 */
public final class ChrFont implements Font {

    private final ChrSheet sheet;

    public ChrFont(ChrSheet sheet) {
        if (sheet == null) {
            throw new IllegalArgumentException("ChrSheet 不能为 null");
        }
        this.sheet = sheet;
    }

    @Override
    public boolean hasTile(int tile) {
        return tile >= 0 && tile < sheet.tileCount();
    }

    @Override
    public void drawTile(BufferedImage img, int tile, int px, int py, int ink) {
        if (!hasTile(tile)) {
            return;
        }
        // ChrSheet 自带调色板映射，ink 参数在此实现里不参与——原版状态栏
        // 本来就固定用同一套 palette，没有逐字改色的需求。
        sheet.drawTile(img, tile, px, py);
    }

    @Override
    public String name() {
        return "ChrFont";
    }

    /** 底层图块表，供调试与自测用。 */
    public ChrSheet sheet() {
        return sheet;
    }
}
