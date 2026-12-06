package ui;

/**
 * 敌人精灵的图块编排表，逐字节照抄 {@code smbdis.asm:13552 EnemyGraphicsTable}。
 *
 * <h2>为什么是「一张连续表 + 偏移」而不是按敌人分类</h2>
 * 原版就是一张 258 字节的表，每种敌人的每个动画帧占 6 字节：
 * 3 行 × 2 列 = 16×24 的精灵，行优先（{@code [上左,上右, 中左,中右, 下左,下右]}）。
 * {@code EnemyGfxTableOffsets}（asm:13597）把敌人对象号映射成这张表里的起始偏移。
 * 本项目只实现其中一部分敌人，因此只搬运用得到的偏移，不做整表映射。
 *
 * <h2>对齐规则（本类的关键约定）</h2>
 * 原版敌人精灵固定画 3 行 24 像素，但不同敌人的判定盒高度不同（Goomba 16、
 * Koopa 24）。要让脚底与判定盒底边对齐，精灵顶必须画在
 * {@code 盒底 - 24}：盒高 24 的正好贴盒顶，盒高 16 的要上移 8 像素。
 * 这条由调用方（{@link Renderer}）计算，本表只提供图块号。
 *
 * <h2>不是 ROM 像素</h2>
 * 这里只有<b>图块号</b>（0-255 的整数），没有任何点阵数据。点阵在 CHR ROM 里，
 * 由 {@link ChrSheet#spriteIndices} 按精灵 pattern table（PT0）解码。
 */
public final class EnemyGfx {

    private EnemyGfx() {
    }

    // ---- 本游戏用得到的帧偏移（asm:13552 的字节偏移） ----

    /** 铁头/乌龟行走第 1 帧起（4 帧连排：铁头 $00/$06，绿龟 $0c/$12）。 */
    public static final int BUZZY_F1 = 0x00;
    /** 绿龟行走第 1 帧（{@code fc a5 a6 a7 a8 a9}）。 */
    public static final int KOOPA_F1 = 0x0c;
    /** 飞龟第 1 帧（{@code 69 a5 6a a7 a8 a9}）。 */
    public static final int PARA_F1 = 0x18;
    /**
     * 刺猬 Spiny 第 1 帧（{@code fc fc 96 97 98 99}，asm:13566）。
     *
     * <p>偏移取自 {@code EnemyGfxTableOffsets} 第 {@code $12} 项 = {@code $24}（asm:13600）。
     * 本项目的 Spiny 只由云龟投放，但对象号 {@code $12} 在原版关卡数据里也可能直接出现。
     */
    public static final int SPINY_F1 = 0x24;
    /** Goomba（单帧，{@code fc fc 70 71 72 73}）。 */
    public static final int GOOMBA = 0x54;
    /** 龟壳（正立）第 1 帧（{@code fc fc 6f 6f 6e 6e}）。 */
    public static final int SHELL_UP_F1 = 0x66;
    /** 铁头壳（正立）第 1 帧（{@code fc fc f4 f4 f5 f5}）。 */
    public static final int BUZZY_SHELL_UP_F1 = 0x72;
    /** 被踩扁的 Goomba（{@code fc fc fc fc ef ef}，只占最下一行）。 */
    public static final int GOOMBA_FLAT = 0x8a;
    /**
     * 云龟 Lakitu 第 1 帧（{@code b9 b8 bb ba bc bc}，asm:13588）。
     *
     * <p>偏移取自 {@code EnemyGfxTableOffsets} 第 {@code $11} 项 = {@code $90}（asm:13601）。
     * 第 2 帧在 {@code +$06}（{@code fc fc bd bd bc bc}）——两帧只差上排两格，
     * 正是原版云龟摆动云朵的那点动画。
     */
    public static final int LAKITU_F1 = 0x90;
    /**
     * 锤子兄弟 Hammer Bro 第 1 帧（{@code 7d 7c d1 8c d3 d2}，asm:13592）。
     *
     * <p>偏移取自 {@code EnemyGfxTableOffsets} 第 {@code $05} 项 = {@code $a8}（asm:13599）。
     * 原版有 4 帧（走路 + 举手投锤），本项目按 {@code phase} 只用前 2 帧，够表现行走。
     */
    public static final int HAMMER_BRO_F1 = 0xa8;
    /** 岩浆泡（{@code fc fc d0 d0 d7 d7}）。 */
    public static final int PODOBOO = 0xcc;

    /**
     * 青鱼第 1 帧（{@code fc fc b2 b3 b4 b5}），第 2 帧为 {@code $4e}（{@code +6}）。
     *
     * <p>三种形态共用这一张点阵：{@code EnemyGfxTableOffsets} 里 {@code $0a}（灰）、
     * {@code $0b}（红）、{@code $14}（飞鱼）全是 {@code $48}（asm:13599-13600），
     * 差别只在调色板与移动代码。第 1 行两格是空块 {@code $fc}，鱼身占第 2、3 行——
     * 这正是判定盒 {@code $09}（{@code y+14..y+20}）落在鱼身内部的原因。
     */
    public static final int CHEEP_F1 = 0x48;

    /**
     * 子弹比尔（{@code fc fc e8 e7 ea e9}），asm:13590 {@code EnemyGraphicsTable}。
     *
     * <p>{@code EnemyGfxTableOffsets} 第 {@code $08} 项 = {@code $ea}（asm:13598 首行末位）。
     * 只有一帧、没有动画；与青鱼同理，第 1 行两格是空块 {@code $fc}，弹体占第 2、3 行——
     * 所以精灵顶要画在盒顶，见 {@code Renderer} 里 {@code instanceof BulletBill} 的分支。
     */
    public static final int BULLET_BILL = 0xea;

    /**
     * 整张表的字节序列，顺序与 asm:13552-13590 完全一致，长度 {@code $f0}（240）字节。
     *
     * <p><b>为什么必须一整段连续抄</b>：{@link #tileAt} 直接按绝对偏移下标取字节，
     * 表里一旦缺了中间的帧，后面所有偏移都会错位。所以虽然本项目还没有调用方用到
     * {@code $d2} 起的库巴 4 帧，也必须照原样补进来，才有位置放 {@code $ea} 的子弹比尔。
     *
     * <p>已经包含：刺猬 {@code $24}、云龟 {@code $90}、锤子兄弟 {@code $a8}、
     * 岩浆泡 {@code $cc}、子弹比尔 {@code $ea}；公主 {@code $9c} 与食人花 {@code $c0}
     * 在区间内但尚无调用方（它们走各自的绘制路径）。弹簧 {@code $f0} 起未搬运。
     */
    private static final byte[] TABLE = {
        // $00 buzzy beetle frame 1
        (byte) 0xfc, (byte) 0xfc, (byte) 0xaa, (byte) 0xab, (byte) 0xac, (byte) 0xad,
        // $06 buzzy beetle frame 2
        (byte) 0xfc, (byte) 0xfc, (byte) 0xae, (byte) 0xaf, (byte) 0xb0, (byte) 0xb1,
        // $0c koopa troopa frame 1
        (byte) 0xfc, (byte) 0xa5, (byte) 0xa6, (byte) 0xa7, (byte) 0xa8, (byte) 0xa9,
        // $12 koopa troopa frame 2
        (byte) 0xfc, (byte) 0xa0, (byte) 0xa1, (byte) 0xa2, (byte) 0xa3, (byte) 0xa4,
        // $18 koopa paratroopa frame 1
        (byte) 0x69, (byte) 0xa5, (byte) 0x6a, (byte) 0xa7, (byte) 0xa8, (byte) 0xa9,
        // $1e koopa paratroopa frame 2
        (byte) 0x6b, (byte) 0xa0, (byte) 0x6c, (byte) 0xa2, (byte) 0xa3, (byte) 0xa4,
        // $24 spiny frame 1
        (byte) 0xfc, (byte) 0xfc, (byte) 0x96, (byte) 0x97, (byte) 0x98, (byte) 0x99,
        // $2a spiny frame 2
        (byte) 0xfc, (byte) 0xfc, (byte) 0x9a, (byte) 0x9b, (byte) 0x9c, (byte) 0x9d,
        // $30 spiny's egg frame 1
        (byte) 0xfc, (byte) 0xfc, (byte) 0x8f, (byte) 0x8e, (byte) 0x8e, (byte) 0x8f,
        // $36 spiny's egg frame 2
        (byte) 0xfc, (byte) 0xfc, (byte) 0x95, (byte) 0x94, (byte) 0x94, (byte) 0x95,
        // $3c bloober frame 1
        (byte) 0xfc, (byte) 0xfc, (byte) 0xdc, (byte) 0xdc, (byte) 0xdf, (byte) 0xdf,
        // $42 bloober frame 2
        (byte) 0xdc, (byte) 0xdc, (byte) 0xdd, (byte) 0xdd, (byte) 0xde, (byte) 0xde,
        // $48 cheep-cheep frame 1
        (byte) 0xfc, (byte) 0xfc, (byte) 0xb2, (byte) 0xb3, (byte) 0xb4, (byte) 0xb5,
        // $4e cheep-cheep frame 2
        (byte) 0xfc, (byte) 0xfc, (byte) 0xb6, (byte) 0xb3, (byte) 0xb7, (byte) 0xb5,
        // $54 goomba
        (byte) 0xfc, (byte) 0xfc, (byte) 0x70, (byte) 0x71, (byte) 0x72, (byte) 0x73,
        // $5a koopa shell frame 1 (upside-down)
        (byte) 0xfc, (byte) 0xfc, (byte) 0x6e, (byte) 0x6e, (byte) 0x6f, (byte) 0x6f,
        // $60 koopa shell frame 2 (upside-down)
        (byte) 0xfc, (byte) 0xfc, (byte) 0x6d, (byte) 0x6d, (byte) 0x6f, (byte) 0x6f,
        // $66 koopa shell frame 1 (rightsideup)
        (byte) 0xfc, (byte) 0xfc, (byte) 0x6f, (byte) 0x6f, (byte) 0x6e, (byte) 0x6e,
        // $6c koopa shell frame 2 (rightsideup)
        (byte) 0xfc, (byte) 0xfc, (byte) 0x6f, (byte) 0x6f, (byte) 0x6d, (byte) 0x6d,
        // $72 buzzy beetle shell frame 1 (rightsideup)
        (byte) 0xfc, (byte) 0xfc, (byte) 0xf4, (byte) 0xf4, (byte) 0xf5, (byte) 0xf5,
        // $78 buzzy beetle shell frame 2 (rightsideup)
        (byte) 0xfc, (byte) 0xfc, (byte) 0xf4, (byte) 0xf4, (byte) 0xf5, (byte) 0xf5,
        // $7e buzzy beetle shell frame 1 (upside-down)
        (byte) 0xfc, (byte) 0xfc, (byte) 0xf5, (byte) 0xf5, (byte) 0xf4, (byte) 0xf4,
        // $84 buzzy beetle shell frame 2 (upside-down)
        (byte) 0xfc, (byte) 0xfc, (byte) 0xf5, (byte) 0xf5, (byte) 0xf4, (byte) 0xf4,
        // $8a defeated goomba
        (byte) 0xfc, (byte) 0xfc, (byte) 0xfc, (byte) 0xfc, (byte) 0xef, (byte) 0xef,
        // $90 lakitu frame 1
        (byte) 0xb9, (byte) 0xb8, (byte) 0xbb, (byte) 0xba, (byte) 0xbc, (byte) 0xbc,
        // $96 lakitu frame 2
        (byte) 0xfc, (byte) 0xfc, (byte) 0xbd, (byte) 0xbd, (byte) 0xbc, (byte) 0xbc,
        // $9c princess
        (byte) 0x7a, (byte) 0x7b, (byte) 0xda, (byte) 0xdb, (byte) 0xd8, (byte) 0xd8,
        // $a2 mushroom retainer
        (byte) 0xcd, (byte) 0xcd, (byte) 0xce, (byte) 0xce, (byte) 0xcf, (byte) 0xcf,
        // $a8 hammer bro frame 1
        (byte) 0x7d, (byte) 0x7c, (byte) 0xd1, (byte) 0x8c, (byte) 0xd3, (byte) 0xd2,
        // $ae hammer bro frame 2
        (byte) 0x7d, (byte) 0x7c, (byte) 0x89, (byte) 0x88, (byte) 0x8b, (byte) 0x8a,
        // $b4 hammer bro frame 3
        (byte) 0xd5, (byte) 0xd4, (byte) 0xe3, (byte) 0xe2, (byte) 0xd3, (byte) 0xd2,
        // $ba hammer bro frame 4
        (byte) 0xd5, (byte) 0xd4, (byte) 0xe3, (byte) 0xe2, (byte) 0x8b, (byte) 0x8a,
        // $c0 piranha plant frame 1
        (byte) 0xe5, (byte) 0xe5, (byte) 0xe6, (byte) 0xe6, (byte) 0xeb, (byte) 0xeb,
        // $c6 piranha plant frame 2
        (byte) 0xec, (byte) 0xec, (byte) 0xed, (byte) 0xed, (byte) 0xee, (byte) 0xee,
        // $cc podoboo
        (byte) 0xfc, (byte) 0xfc, (byte) 0xd0, (byte) 0xd0, (byte) 0xd7, (byte) 0xd7,
        // $d2 bowser front frame 1（本工程库巴走 EnemyArt 占位点阵，这 4 帧只为对齐偏移）
        (byte) 0xbf, (byte) 0xbe, (byte) 0xc1, (byte) 0xc0, (byte) 0xc2, (byte) 0xfc,
        // $d8 bowser rear frame 1
        (byte) 0xc4, (byte) 0xc3, (byte) 0xc6, (byte) 0xc5, (byte) 0xc8, (byte) 0xc7,
        // $de bowser front frame 2
        (byte) 0xbf, (byte) 0xbe, (byte) 0xca, (byte) 0xc9, (byte) 0xc2, (byte) 0xfc,
        // $e4 bowser rear frame 2
        (byte) 0xc4, (byte) 0xc3, (byte) 0xc6, (byte) 0xc5, (byte) 0xcc, (byte) 0xcb,
        // $ea bullet bill
        (byte) 0xfc, (byte) 0xfc, (byte) 0xe8, (byte) 0xe7, (byte) 0xea, (byte) 0xe9,
    };

    /** 一帧占的字节数：3 行 × 2 列。 */
    public static final int FRAME_BYTES = 6;

    /** 一帧的像素高度：3 行 × 8。精灵顶 = 盒底 - 24。 */
    public static final int FRAME_H = 24;

    /**
     * 取 {@code offset} 处那一帧的第 {@code i} 个图块号（0..5，行优先）。
     *
     * @throws IllegalArgumentException offset 不在本表覆盖范围内
     */
    public static int tileAt(int offset, int i) {
        int idx = offset + i;
        if (offset < 0 || idx >= TABLE.length) {
            throw new IllegalArgumentException(
                    "敌人帧偏移 $" + Integer.toHexString(offset) + " +" + i + " 越出表范围（表长 " + TABLE.length + "）");
        }
        return TABLE[idx] & 0xFF;
    }

    /** 表覆盖到的最后一帧起点的后一个字节，供自测核对长度。 */
    public static int tableLength() {
        return TABLE.length;
    }
}
