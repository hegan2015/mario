package ui;

import java.awt.image.BufferedImage;

/**
 * 字形来源，把「画哪个字符/tile」与「字形从哪来」解耦。
 *
 * <p><b>为什么以 tile 号为主接口</b>：原版状态栏根本就是直接往 VRAM 写 tile 号
 * （asm:1638 {@code TopStatusBarLine} 的 {@code $16 $0a $1b…}），字符只是人读的便利。
 * 所以接口以 {@link #drawTile} 为准，{@link #draw} 用 {@link GlyphTiles} 换成 tile 号再调。
 *
 * <p><b>为什么需要这层</b>：原版字形在 CHR ROM 里，本项目尚无 ROM（需求 R7.1 未放行），
 * 只能先用内置点阵代替。但点阵不是原版字形，将来拿到 CHR 必须换掉。
 * 与其到时候满业务代码找字模，不如现在把「取字形」收成一个接口：
 * 业务代码只管说「在第几列第几行画 'M'」，换字体不动一行布局代码。
 *
 * <p>实现：
 * <ul>
 *   <li>{@link BitmapFont}：内置 8×8 点阵，无 ROM 时的默认实现（<b>非原版字形</b>）；</li>
 *   <li>{@link ChrFont}：按 tile 号从 {@link ChrSheet} 取模，CHR 到位后启用。</li>
 * </ul>
 */
public interface Font {

    /** 字符格的边长，与 NES 一个 tile 相同，8 像素。 */
    int GLYPH_SIZE = 8;

    /** 该 tile 号是否有字形。没有则调用方按空白处理。 */
    boolean hasTile(int tile);

    /**
     * 把 tile 画到像素坐标 {@code (px, py)}，左上角对齐。
     *
     * <p>实现必须自行裁掉画布外的像素，且<b>只画前景点</b>，不填背景色——
     * 状态栏下面还有游戏画面，填底色会把场景糊掉。
     *
     * @param ink 前景色（ARGB 整数）
     */
    void drawTile(BufferedImage img, int tile, int px, int py, int ink);

    /** 便利：该字符在本字体里是否可画。 */
    default boolean has(char c) {
        int t = GlyphTiles.tileOf(c);
        return t >= 0 && hasTile(t);
    }

    /** 便利：按字符画，内部经 {@link GlyphTiles} 换成 tile 号。未收录字符静默跳过。 */
    default void draw(BufferedImage img, char c, int px, int py, int ink) {
        int t = GlyphTiles.tileOf(c);
        if (t >= 0) {
            drawTile(img, t, px, py, ink);
        }
    }

    /** 便于自测与调试的说明名。 */
    String name();
}
