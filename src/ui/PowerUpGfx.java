package ui;

/**
 * 道具精灵的图块编排表，逐字节照抄 {@code smbdis.asm:13476 PowerUpGfxTable}。
 *
 * <h2>表结构</h2>
 * 四种道具 × 4 字节，顺序是<b>上左、上右、下左、下右</b>（2 行 × 2 列 = 16×16）：
 * <pre>
 *   蘑菇    $76 $77 / $78 $79
 *   火焰花  $d6 $d6 / $d9 $d9
 *   星星    $8d $8d / $e4 $e4
 *   1UP蘑菇 $76 $77 / $78 $79
 * </pre>
 * 注意火焰花和星星的左右两格<b>是同一个 tile 号</b>，原版靠给右列加
 * {@code $40}（OAM 水平翻转位）把左右拼成完整图形——见
 * {@code smbdis.asm:13531 FlipPUpRightSide}。少了这一步会画成两个相同的左半边，
 * 和玩家精灵 {@link model.PlayerSprite} 里 {@code $4f,$4f} 那个坑是同一个道理。
 *
 * <h2>调色板</h2>
 * {@code smbdis.asm:13481 PowerUpAttributes} = {@code $02,$01,$02,$01}，即
 * OAM 属性字节的低 2 位；本项目 {@code ChrSheet} 的子调色板下标按
 * {@code 4 + 属性低2位} 口径（背景占 0-3），所以正好是
 * {@link ItemArt#PALETTE_MUSHROOM} 等既有常量，不另行定义。
 *
 * <h2>不是 ROM 像素</h2>
 * 本类只有图块号和编排关系，不含任何像素；像素一律从 ROM 的 CHR 取。
 */
public final class PowerUpGfx {

    /** 蘑菇（普通）在表内的字节偏移。 */
    public static final int MUSHROOM = 0x00;
    /** 火焰花。 */
    public static final int FLOWER = 0x04;
    /** 星星。 */
    public static final int STAR = 0x08;
    /** 1UP 蘑菇。 */
    public static final int ONE_UP = 0x0c;

    /**
     * 整张表 16 字节，顺序与 asm:13476-13480 完全一致。
     */
    private static final byte[] TABLE = {
        // $00 regular mushroom
        (byte) 0x76, (byte) 0x77, (byte) 0x78, (byte) 0x79,
        // $04 fire flower
        (byte) 0xd6, (byte) 0xd6, (byte) 0xd9, (byte) 0xd9,
        // $08 star
        (byte) 0x8d, (byte) 0x8d, (byte) 0xe4, (byte) 0xe4,
        // $0c 1-up mushroom
        (byte) 0x76, (byte) 0x77, (byte) 0x78, (byte) 0x79,
    };

    private PowerUpGfx() {
    }

    /**
     * 取某道具某一行（0=上、1=下）的左右图块号。
     *
     * @param offset 表内偏移，取本类的 {@code MUSHROOM}/{@code FLOWER}/... 常量
     * @param row    0 或 1
     * @return {@code {左, 右}}；调用方按 {@link #rightMirrored(int)} 决定右格是否镜像
     */
    public static int[] rowTiles(int offset, int row) {
        if (row < 0 || row >= 2) {
            throw new IllegalArgumentException("道具精灵只有 2 行: " + row);
        }
        int base = offset + row * 2;
        return new int[]{TABLE[base] & 0xff, TABLE[base + 1] & 0xff};
    }

    /**
     * 该道具的右列是否要镜像。
     *
     * <p>asm:13531-13538 {@code FlipPUpRightSide}：只有火焰花（类型 1）和星星（类型 2）
     * 走到这里，给右上/右下两格置 {@code $40}。蘑菇和 1UP 蘑菇的左右本来就是
     * 不同 tile，不镜像。
     *
     * @param offset 表内偏移
     */
    public static boolean rightMirrored(int offset) {
        return offset == FLOWER || offset == STAR;
    }

    /** 供自测核对：表长必须是 16 字节。 */
    public static int tableLength() {
        return TABLE.length;
    }
}
