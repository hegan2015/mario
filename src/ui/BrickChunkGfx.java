package ui;

/**
 * 顶碎砖块飞出的碎砖片图块编排，逐字节照抄 {@code smbdis.asm}。
 *
 * <h2>一块砖 4 片、但只有两张精灵</h2>
 * asm:14163 {@code DrawBrickChunks}：
 * <pre>
 * 14164  lda #$02 / sta $00     ;先按「关底演出」预设 palette=2
 * 14167  ldy GameEngineSubroutine
 * 14168  cpy #$05 / beq DChunks ;关卡结束例程里直接用上面那组
 * 14170  lda #$03 / sta $00     ;否则改成 palette=3
 * 14172  lda #$84               ;碎砖图块号
 * </pre>
 * 也就是碎砖<b>只有一种 8×8 图块</b>{@code $84}，4 片是靠
 * 「两个 block object × 每个画左右镜像两份」拼出来的（见 {@link model.BrickChunk}），
 * 不是 4 张不同的图。
 *
 * <h2>翻滚感来自属性字节，不是换图</h2>
 * asm:14176-14182：
 * <pre>
 *   lda FrameCounter / asl / asl / asl / asl   ;低半字节挪到高半字节
 *   and #$c0                                   ;取原 d3-d2 → 属性 d7-d6
 *   ora $00                                    ;加 palette 位
 * </pre>
 * 4 次 {@code ASL} 后原 bit2 落到 bit6、原 bit3 落到 bit7，而 OAM 属性
 * bit6 = 水平翻转、bit7 = 垂直翻转，所以：
 * <ul>
 *   <li>每 4 帧换一次水平/垂直翻转组合；</li>
 *   <li>16 帧走完 <b>0°/横翻/竖翻/180°</b> 四种，看起来像在翻滚。</li>
 * </ul>
 *
 * <h2>调色板</h2>
 * asm:14170 的 {@code $03} 是 OAM 属性低 2 位，本项目 {@code ChrSheet} 的子调色板
 * 下标按「0-3 背景、4-7 精灵」（见 {@link NesPalette#GROUND}），故下标 = {@code 4 + 3 = 7}。
 * 注意别写成 3：3 是背景第 3 组，碎砖会染成水管绿。
 *
 * <h2>本类不含像素</h2>
 * 只有图块号、翻转与调色板；像素一律从 ROM 的 CHR 取（{@link ChrSheet#spriteIndices}）。
 * 无 CHR 时 {@link Renderer} 退回 8×8 纯色块，那是占位表现，不是原版形状。
 *
 * <h2>未建模的分支</h2>
 * {@code GameEngineSubroutine == $05}（关底）时同一段绘制改用 tile {@code $75}、
 * palette {@code $02}，画的是塌桥掉下去的碎块。本移植的塌桥只逐块移除瓦片
 * （见 {@code World.stepBridgeCollapse}），还没有掉块对象，故这条分支不接线。
 */
public final class BrickChunkGfx {

    /** 碎砖图块号，asm:14172 {@code lda #$84}。 */
    public static final int TILE = 0x84;

    /** asm:14170 {@code lda #$03} 写入 OAM 属性低 2 位的值。 */
    public static final int ATTR = 0x03;

    /** 精灵子调色板下标 = 4 + 属性低 2 位。 */
    public static final int PALETTE = 4 + ATTR;

    /** 翻转节拍：属性只取 FrameCounter 的 bit2/bit3，故 16 帧走完 4 种翻转组合。 */
    public static final int FLIP_PERIOD = 16;

    private BrickChunkGfx() {
    }

    /**
     * 该帧碎砖是否水平翻转：{@code (FrameCounter>>2)&1}。
     *
     * @param frameCounter 世界帧计数（{@code World.frame()}）
     */
    public static boolean flipH(int frameCounter) {
        return ((frameCounter >> 2) & 1) != 0;
    }

    /**
     * 该帧碎砖是否垂直翻转：{@code (FrameCounter>>3)&1}。
     *
     * @param frameCounter 世界帧计数（{@code World.frame()}）
     */
    public static boolean flipV(int frameCounter) {
        return ((frameCounter >> 3) & 1) != 0;
    }
}
