package model;

import java.util.ArrayList;
import java.util.List;

/**
 * SMB1 关卡对象流解码器：把压缩的对象字节流展开成 {@link TileMap}。
 *
 * <p>逐段照搬 smbdis.asm 的 {@code ProcessAreaData}(3300) / {@code DecodeAreaData}(3326) /
 * {@code RenderUnderPart}(4249) / {@code AreaParserCore}(3155)。原版是「渲染器逐列驱动、
 * 三段缓冲轮转」的流式解析，本类只求**最终瓦片布局一致**，因此按对象顺序一次性铺满整关：
 * 关卡是静态数据，除了「何时生成敌人」之外，两种做法结果等价
 * （敌人生成时机依赖流式推进，由 {@link Level#rawObjectTable()} 另行处理）。
 *
 * <h2>对象流格式（每对象 2 字节）</h2>
 * <pre>
 *   b0 = (页内列号 &lt;&lt; 4) | 类别
 *        b0 低半字节 = 类别：0x00-0x0b 普通对象（数值即所在行号，0 为最上行）
 *                      0x0c/0x0d/0x0e/0x0f = 特殊行 12/13/14/15
 *        b0 高半字节 = 页内列号 0-15，绝对列 = 页号*16 + 列号
 *   b1 = 页选择位 | 子类 | 长度
 *        d7     = 1 表示本对象开始新的一页（AreaObjectPageSel 每对象只认一次）
 *        d6-d4  = 子类
 *        d3     = 竖管用途控制位（仅子类 7 有意义：1=可进入的管，0=装饰管）
 *        d3-d0  = 长度/高度；对「小对象」而言低 4 位是对象编号
 *   0xfd = 对象流结束
 * </pre>
 *
 * <h2>长度语义</h2>
 * 原版把 b1 低 4 位存进 {@code AreaObjectLength}，每渲染一列减 1，减到负值才换下一个对象，
 * 所以实际占用 {@code 长度+1} 列/行。{@link #span} 里按 +1 处理。
 *
 * <p>出处：smbdis.asm:2830（GameTimerData）、3134（TerrainMetatiles）、
 * 3155（AreaParserCore）、3300（ProcessAreaData）、3469-3502（跳转表）、
 * 4055（SolidBlockMetatiles）、4058（BrickMetatiles）、4015（CoinMetatileData）、
 * 7362（BrickQBlockMetatiles）、3838（VerticalPipeData）、4249（RenderUnderPart）、
 * 4133（StaircaseHeightData/RowData）、4296（BlockBuffLowBounds）。
 */
public final class AreaDecoder {

    /** 可视区行数：状态栏之下 13 行（208px）。原版 MetatileBuffer 同为 13 项。 */
    public static final int ROWS = 13;

    /** 对象流结束标记。 */
    private static final int END_OF_AREA = 0xfd;

    // ---- 跳转表下标（smbdis.asm:3469 起 dc.w 序列，从 0 数起） ----
    private static final int IDX_PIPE_WARP = 0;
    /** 大对象、子类 1：按 {@code AreaStyle} 分身成树台/蘑菇台/子弹炮。asm:3475 */
    private static final int IDX_AREA_STYLE = 1;
    private static final int IDX_ROW_BRICKS = 2;
    private static final int IDX_ROW_SOLID = 3;
    private static final int IDX_ROW_COINS = 4;
    private static final int IDX_COL_BRICKS = 5;
    private static final int IDX_COL_SOLID = 6;
    private static final int IDX_PIPE_DECO = 7;
    private static final int IDX_HOLE_EMPTY = 8;
    private static final int IDX_PULLEY_ROPE = 9;
    private static final int IDX_BRIDGE_HIGH = 10;
    private static final int IDX_BRIDGE_MIDDLE = 11;
    private static final int IDX_BRIDGE_LOW = 12;
    private static final int IDX_HOLE_WATER = 13;
    private static final int IDX_QB_ROW_HIGH = 14;
    private static final int IDX_QB_ROW_LOW = 15;
    /** 从天到地的绳子。asm:3985 {@code EndlessRope} */
    private static final int IDX_ENDLESS_ROPE = 16;
    /** 平衡平台的绳（先清干净再铺绳）。asm:3988 {@code BalancePlatRope} */
    private static final int IDX_BALANCE_PLAT_ROPE = 17;
    private static final int IDX_CASTLE = 18;
    private static final int IDX_STAIRCASE = 19;
    /** 侧向出口管。asm:3811 */
    private static final int IDX_EXIT_PIPE = 20;
    /** 空块（$c4），只画一格。asm:4045 */
    private static final int IDX_EMPTY_BLOCK = 32;
    /** 滚动锁三项（含 warp 版）：只写 ScrollLock 状态，不画瓦片。asm:3521-3525 */
    private static final int IDX_SCROLL_LOCK_WARP = 39;
    private static final int IDX_SCROLL_LOCK = 40;
    /** 第三项与 {@link #IDX_SCROLL_LOCK} 同码（asm:3523 两个 dc.w 都指 ScrollLockObject）。 */
    private static final int IDX_SCROLL_LOCK_LAST = 41;
    /** 疯狂模式三项（飞鱼 / 大炮弹 / 停止）：只写 EnemyFrenzyQueue，不画瓦片。asm:3526-3528 */
    private static final int IDX_AREA_FRENZY = 42;
    /** asm:3606 {@code FrenzyIDData}：三项疯狂对象对应的模式号（不是 42/43/44）。 */
    private static final int[] FRENZY_MODES = {
        EnemySpawner.FRENZY_FLYING_CHEEP,
        EnemySpawner.FRENZY_BILL_OR_CHEEP,
        EnemySpawner.FRENZY_STOP,
    };
    /** 循环命令终点：解析到此即回卷，不画瓦片。asm:3529 */
    private static final int IDX_LOOP_CMD = 45;
    /** 小对象入口：下标 0x16 + 对象编号(0-11)。 */
    private static final int IDX_SMALL = 0x16;
    /** 小对象里的弹簧：下标 0x16 + 0x0b。asm:4169 */
    private static final int IDX_JUMP_SPRING = IDX_SMALL + 0x0b;
    /** 小对象里的水管（水下关那种）：下标 0x16 + 0x09。asm:3771 */
    private static final int IDX_WATER_PIPE = IDX_SMALL + 0x09;
    /**
     * 小对象里的隐藏 1-up 块：下标 0x16 + 0x03。asm:3505 {@code dc.w Hidden1UpBlock}
     *
     * <p>与同表前面几个不同，它<b>不是无条件出现的</b>：asm:4173-4177 先查
     * {@code Hidden1UpFlag}，标志为 0 就 {@code beq ExitDecBlock} 直接离开——
     * 连瓦片都不写，块根本不存在（既看不见也撞不到）。见 {@link #decode(byte[], int, boolean)}。
     */
    private static final int IDX_HIDDEN_1UP = IDX_SMALL + 0x03;
    /** 特殊行 13 入口：下标 0x22 + (b1 &amp; 0x3f)。 */
    private static final int IDX_ROW13 = 0x22;
    /**
     * 开场横管（1-2 开局那根，玩家从里面走出来）。asm:3786 {@code IntroPipe}
     *
     * <p>它与 {@link #IDX_EXIT_PIPE} 共用 {@code RenderSidewaysPipe}，差别只有两处：
     * 长度<b>固定 3</b>（不看 b1 低 4 位，asm:3788 {@code ChkLrgObjFixedLength}），
     * 以及竖直段管口在第 9/10 行而不是紧贴竖井底。见 {@link #renderIntroPipe}。
     */
    private static final int IDX_INTRO_PIPE = IDX_ROW13;
    private static final int IDX_FLAGPOLE = IDX_ROW13 + 1;
    /**
     * 战争斧 / 铁链 / 城堡吊桥。asm:4023 {@code C_ObjectRow} 表用 {@code $00} 当偏移，
     * 而 {@code $00} 此时仍是<b>子类号</b>（0-4），故三者分别落在子类 2/3/4。asm:4031-4036
     */
    private static final int IDX_AXE = IDX_ROW13 + 2;
    private static final int IDX_CHAIN = IDX_ROW13 + 3;
    private static final int IDX_CASTLE_BRIDGE = IDX_ROW13 + 4;
    /**
     * 特殊行 14 入口。asm:3449 把 A 直接装 {@code $2e}，跳转表末尾才给出实现
     *（asm:3529 {@code AlterAreaAttributes}），因此它是表内<b>最后一个</b>下标。
     */
    private static final int IDX_ALTER_ATTRIBUTES = 0x2e;

    // ---- 瓦片表（metatile 编号，smbdis.asm） ----
    /** 地形填充块，按 areaType 取。asm:3134 */
    private static final int[] TERRAIN_METATILES = {0x69, 0x54, 0x52, 0x62};
    /** 地形渲染位：{天花板 8 行, 地板 5 行}，按 TerrainControl 取。asm:3137 */
    private static final int[][] TERRAIN_RENDER_BITS = {
        {0x00, 0x00}, // 0 水下：无
        {0x00, 0x18}, // 1 地面：无天花板，地板 2 行
        {0x01, 0x18}, // 2 天花板 1，地板 2
        {0x07, 0x18}, // 3
        {0x0f, 0x18}, // 4
        {0xff, 0x18}, // 5
        {0x01, 0x1f}, // 6
        {0x07, 0x1f}, // 7
        {0x0f, 0x1f}, // 8
        {0x81, 0x1f}, // 9
        {0x01, 0x00}, // 10
        {0x8f, 0x1f}, // 11
        {0xf1, 0x1f}, // 12
        {0xf9, 0x18}, // 13
        {0xf1, 0x18}, // 14
        {0xff, 0x1f}, // 15 上下全实心
    };
    /** 实心块，按 areaType 取。asm:4055 */
    private static final int[] SOLID_BLOCK_METATILES = {0x69, 0x61, 0x61, 0x62};
    /** 砖块，按 areaType 取（第 5 项 $88 只给「一排砖」用）。asm:4058 */
    private static final int[] BRICK_METATILES = {0x22, 0x51, 0x52, 0x52, 0x88};
    /** 金币，按 areaType 取。asm:4015 */
    private static final int[] COIN_METATILES = {0xc3, 0xc2, 0xc2, 0xc2};
    /** 问号块/可顶砖的 metatile。asm:7362 */
    private static final int[] BRICK_QBLOCK_METATILES = {
        0xc1, 0xc0, 0x5f, 0x60, // 0-3：问号块(道具/金币/隐藏金币) + 隐藏 1-up
        0x55, 0x56, 0x57, 0x58, 0x59, // 4-8：地面关的道具砖（vine/star/coins/1-up）
        0x5a, 0x5b, 0x5c, 0x5d, 0x5e, // 9-13：其它关型的道具砖
    };
    /** 竖管上下段。asm:3838 */
    private static final int[] VERTICAL_PIPE_DATA = {0x11, 0x10, 0x15, 0x14, 0x13, 0x12, 0x15, 0x14};
    /** 空洞 metatile，按 areaType 取（地面关为 $00，即挖空）。asm:3909 附近 */
    private static final int[] HOLE_METATILES = {0x87, 0x00, 0x00, 0x00};
    /** 楼梯每级高度（需 +1 才是实际行数）。asm:4133 */
    private static final int[] STAIRCASE_HEIGHT = {7, 7, 6, 5, 4, 3, 2, 1, 0};
    /** 楼梯每级起始行。asm:4136 */
    private static final int[] STAIRCASE_ROW = {3, 3, 4, 5, 6, 7, 8, 9, 10};

    /**
     * 城堡图形，11 行 × 5 列 metatile。逐字节照抄 asm:3700 {@code CastleMetatiles}。
     *
     * <p>表是<b>水平镜像</b>存的：$46/$48 在 Palette1_MTiles（asm:2174-2186）里分别是
     * castle window left / right，而表第 2 行写的是 {@code $00,$48,$47,$46,$00}——
     * 「左」位置放的是 right 窗。只有镜像后才两窗归位，故渲染时列序要反过来。
     */
    private static final int[] CASTLE_METATILES = {
        0x00, 0x45, 0x45, 0x45, 0x00,
        0x00, 0x48, 0x47, 0x46, 0x00,
        0x45, 0x49, 0x49, 0x49, 0x45,
        0x47, 0x47, 0x4a, 0x47, 0x47,
        0x47, 0x47, 0x4b, 0x47, 0x47,
        0x49, 0x49, 0x49, 0x49, 0x49,
        0x47, 0x4a, 0x47, 0x4a, 0x47,
        0x47, 0x4b, 0x47, 0x4b, 0x47,
        0x47, 0x47, 0x47, 0x47, 0x47,
        0x4a, 0x47, 0x4a, 0x47, 0x4a,
        0x4b, 0x47, 0x4b, 0x47, 0x4b,
    };
    /** 城堡宽 5 列：原版把长度固定为 4（asm:3716 {@code ldy #$04}），长度 4→0 共 5 列。 */
    private static final int CASTLE_COLUMNS = 5;
    /** 城堡最末行 + 1：原版 $06 载入 $0b（asm:3722），画到第 10 行即止（asm:3735）。 */
    private static final int CASTLE_ROW_LIMIT = 11;
    /** 原版在城堡倒数第二列的第 10 行补一块砖挡住玩家（asm:3765-3766）。 */
    public static final int CASTLE_STOP_BRICK_COL = 3;
    /** 挡砖所在行；World 的通关演出也按它定位城堡门口。 */
    public static final int CASTLE_STOP_BRICK_ROW = 10;
    /** 挡砖 metatile 值；World 的通关演出按它扫出城堡门口那一列。 */
    public static final int CASTLE_STOP_BRICK_METATILE = 0x52;
    /** 低于该值的 metatile 不写进块缓冲，按 mt 的 bit7（$00-$7f / $80-$ff）取。asm:3295 */
    private static final int[] BLOCK_BUFF_LOW_BOUNDS = {0x10, 0x51, 0x88, 0xc0};

    /** 竖管水平宽度：原版把管对象长度固定为 1，即 2 列。asm:3845 */
    private static final int PIPE_COLUMNS = 2;
    /** 空洞从第 9 行开始向下挖到第 13 行末尾。asm:3916 */
    private static final int HOLE_FIRST_ROW = 8;
    /** 旗杆：顶端球在第 0 行、杆身 9 段、底座实心块在第 10 行。asm:3967 */
    private static final int FLAGPOLE_BALL = 0x24;
    private static final int FLAGPOLE_SHAFT = 0x25;
    private static final int FLAGPOLE_SHAFT_ROWS = 9;
    private static final int FLAGPOLE_BASE_ROW = 10;
    /** 楼梯每级用的实心块，原版硬编码 $61（不随 areaType 变）。asm:4157 */
    private static final int STAIRCASE_METATILE = 0x61;
    /** 问号块行：High 在第 3 行，Low 在第 7 行。asm:3920 */
    private static final int QB_ROW_HIGH = 3;
    private static final int QB_ROW_LOW = 7;
    private static final int QB_METATILE = 0xc0;

    /** 树台：起始段 / 中段 / 末段，中段下方铺树干。asm:3637-3654 {@code TreeLedge} */
    private static final int TREE_LEDGE_START = 0x16;
    private static final int TREE_LEDGE_MIDDLE = 0x17;
    private static final int TREE_LEDGE_END = 0x18;
    private static final int TREE_LEDGE_UNDER = 0x4c;
    /** 蘑菇台：起始段 / 中段 / 末段，中心处补菇柄顶与柄身。asm:3660-3690 {@code MushroomLedge} */
    private static final int MUSHROOM_START = 0x19;
    private static final int MUSHROOM_MIDDLE = 0x1a;
    private static final int MUSHROOM_END = 0x1b;
    private static final int MUSHROOM_STEM_TOP = 0x4f;
    private static final int MUSHROOM_STEM = 0x50;
    /** 子弹炮：顶 / 中 / 底。asm:4096-4110 {@code BulletBillCannon} */
    private static final int CANNON_TOP = 0x64;
    private static final int CANNON_MIDDLE = 0x65;
    private static final int CANNON_BOTTOM = 0x66;
    /** 弹簧：上下两格。asm:4164 */
    private static final int JUMP_SPRING_TOP = 0x67;
    private static final int JUMP_SPRING_BOTTOM = 0x68;
    /** 水下关的水管：上下两格，只占 1 列。asm:3771 */
    private static final int WATER_PIPE_TOP = 0x6b;
    private static final int WATER_PIPE_BOTTOM = 0x6c;
    /** 滑轮/绳索：左滑轮 / 绳 / 右滑轮，都画在第 0 行。asm:3682 */
    private static final int[] PULLEY_ROPE_METATILES = {0x42, 0x41, 0x43};
    /** 桥：栏杆 + 桥面。asm:3936-3952 */
    private static final int BRIDGE_RAILING = 0x0b;
    private static final int BRIDGE_DECK = 0x63;
    /** 水面空洞（水下关的坑）：第 10 行浪花，第 11-12 行水。asm:3909 */
    private static final int WATER_HOLE_WAVE_ROW = 10;
    private static final int WATER_HOLE_WAVE = 0x86;
    private static final int WATER_HOLE_WATER_ROW = 11;
    private static final int WATER_HOLE_WATER = 0x87;
    /** 空块 metatile。asm:4045 */
    private static final int EMPTY_BLOCK_METATILE = 0xc4;
    /** 绳子 / 平衡平台下方的空白。asm:3985-4000 */
    private static final int ROPE = 0x40;
    private static final int ROPE_BLANK = 0x44;
    /** 战争斧 / 铁链 / 城堡吊桥：行号与 metatile 取自 asm:4023 {@code C_ObjectRow/C_ObjectMetatile} */
    private static final int AXE_ROW = 6;
    private static final int AXE_METATILE = 0xc5;
    private static final int CHAIN_ROW = 7;
    private static final int CHAIN_METATILE = 0x0c;
    private static final int CASTLE_BRIDGE_ROW = 8;
    private static final int CASTLE_BRIDGE_METATILE = 0x89;
    /** 吊桥长度被原版固定为 12（asm:4032 {@code ldy #$0c}），共 13 列。 */
    private static final int CASTLE_BRIDGE_COLUMNS = 13;

    // ---- 背景 / 前景装饰（asm:3082-3226 {@code RenderSceneryTerrain}） ----

    /** 远景装饰最多写到第 10 行：原版 {@code cpy #$0b} 即停（asm:3203）。 */
    private static final int SCENERY_ROW_LIMIT = 11;
    /** 每种远景占 48 字节：3 页 × 16 列，页号按 {@code 页 % 3} 循环。asm:3082 {@code BSceneDataOffsets} */
    private static final int[] B_SCENE_DATA_OFFSETS = {0x00, 0x30, 0x60};

    /** 远景数据：低 4 位是图案编号（1-12，从 1 起算），高 4 位是起始行；0 表示本列无装饰。asm:3085 */
    private static final int[] BACK_SCENERY_DATA = {
            // 云：页 0
            0x93, 0x00, 0x00, 0x11, 0x12, 0x12, 0x13, 0x00,
            0x00, 0x51, 0x52, 0x53, 0x00, 0x00, 0x00, 0x00,
            // 云：页 1
            0x00, 0x00, 0x01, 0x02, 0x02, 0x03, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x91, 0x92, 0x93, 0x00,
            // 云：页 2
            0x00, 0x00, 0x00, 0x51, 0x52, 0x53, 0x41, 0x42,
            0x43, 0x00, 0x00, 0x00, 0x00, 0x00, 0x91, 0x92,
            // 山与灌木：页 0
            0x97, 0x87, 0x88, 0x89, 0x99, 0x00, 0x00, 0x00,
            0x11, 0x12, 0x13, 0xa4, 0xa5, 0xa5, 0xa5, 0xa6,
            // 山与灌木：页 1
            0x97, 0x98, 0x99, 0x01, 0x02, 0x03, 0x00, 0xa4,
            0xa5, 0xa6, 0x00, 0x11, 0x12, 0x12, 0x12, 0x13,
            // 山与灌木：页 2
            0x00, 0x00, 0x00, 0x00, 0x01, 0x02, 0x02, 0x03,
            0x00, 0xa4, 0xa5, 0xa5, 0xa6, 0x00, 0x00, 0x00,
            // 树与栅栏：页 0
            0x11, 0x12, 0x12, 0x13, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x9c, 0x00, 0x8b, 0xaa, 0xaa,
            // 树与栅栏：页 1
            0xaa, 0xaa, 0x11, 0x12, 0x13, 0x8b, 0x00, 0x9c,
            0x9c, 0x00, 0x00, 0x01, 0x02, 0x03, 0x11, 0x12,
            // 树与栅栏：页 2
            0x12, 0x13, 0x00, 0x00, 0x00, 0x00, 0xaa, 0xaa,
            0x9c, 0xaa, 0x00, 0x8b, 0x00, 0x01, 0x02, 0x03
    };

    /**
     * 图案编号 → 自上而下 3 行的 metatile。asm:3107 {@code BackSceneryMetatiles}
     *
     * <p>表里大量 0：原版照样写进刚清空的缓冲，等价于「这行不写」。
     */
    private static final int[] BACK_SCENERY_METATILES = {
            0x80, 0x83, 0x00, // 云 左
            0x81, 0x84, 0x00, // 云 中
            0x82, 0x85, 0x00, // 云 右
            0x02, 0x00, 0x00, // 灌木 左
            0x03, 0x00, 0x00, // 灌木 中
            0x04, 0x00, 0x00, // 灌木 右
            0x00, 0x05, 0x06, // 山 左
            0x07, 0x06, 0x0a, // 山 中
            0x00, 0x08, 0x09, // 山 右
            0x4d, 0x00, 0x00, // 栅栏
            0x0d, 0x0f, 0x4e, // 高树
            0x0e, 0x4e, 0x4e  // 矮树
    };

    /** 三种前景各自的表基址，每种 13 字节（整列写满）。asm:3121 {@code FSceneDataOffsets} */
    private static final int[] F_SCENE_DATA_OFFSETS = {0x00, 0x0d, 0x1a};

    /** 前景装饰：按行 0-12 整列写，0 表示该行不写。asm:3124 {@code ForeSceneryData} */
    private static final int[] FORE_SCENERY_DATA = {
            // 水中
            0x86, 0x87, 0x87, 0x87, 0x87, 0x87, 0x87,
            0x87, 0x87, 0x87, 0x87, 0x69, 0x69,
            // 城堡内墙
            0x00, 0x00, 0x00, 0x00, 0x00, 0x45, 0x47,
            0x47, 0x47, 0x47, 0x47, 0x00, 0x00,
            // 水面之上
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x86, 0x87
    };

    /** 城堡吊桥在第几行（供 {@link World} 的塌桥推进读取）。 */
    static int castleBridgeRow() {
        return CASTLE_BRIDGE_ROW;
    }

    /** 城堡吊桥的 metatile 值（供 {@link World} 的塌桥推进读取）。 */
    static int castleBridgeMetatile() {
        return CASTLE_BRIDGE_METATILE;
    }
    /** 侧向管的四种横截面：竖井 / 上半 / 下半。asm:3795-3808 */
    private static final int[] SIDE_PIPE_SHAFT = {0x15, 0x14, 0x00, 0x00};
    private static final int[] SIDE_PIPE_TOP = {0x15, 0x1e, 0x1d, 0x1c};
    private static final int[] SIDE_PIPE_BOTTOM = {0x15, 0x21, 0x20, 0x1f};
    /** 出口管长度被原版固定为 3（asm:3812 {@code ldy #$03}），长度 3→0 共 4 列。 */
    private static final int EXIT_PIPE_COLUMNS = 4;
    /** 开场横管同样被固定成 3（asm:3788），4 列。 */
    private static final int INTRO_PIPE_COLUMNS = 4;
    /**
     * 开场横管的管口行：asm:3789 {@code ldy #$0a} → {@code RenderSidewaysPipe} 里
     * {@code dey dey} 得 {@code $05 = 8}，再 {@code inx} 得缓冲下标 9，管口占第 9/10 行。
     */
    private static final int INTRO_PIPE_MOUTH_ROW = 9;
    /**
     * 开场横管竖直段的口子 metatile（asm:3797 {@code lda VerticalPipeData,y}，y 越界为 8，
     * 读到紧跟表后的 {@code VerticalPipe} 首字节 {@code $20}）。详见 {@link #renderIntroPipe}。
     */
    private static final int INTRO_PIPE_SHAFT_END = 0x20;
    /** 云上关（{@code CloudTypeOverride}）的地形块。asm:3229 */
    private static final int CLOUD_TERRAIN = 0x88;
    /**
     * 地下关第 11、12 行的地形改用地面块。asm:3253-3262
     *
     * <p>原版在 {@code x == $0b} 处把地形变量 {@code $07} 改写成 {@code $54}，
     * 该变量不再回读，所以从第 11 行一路到屏底都用 {@code $54}。
     */
    private static final int UNDERGROUND_FLOOR_METATILE = 0x54;
    private static final int UNDERGROUND_FLOOR_FIRST_ROW = 11;

    private AreaDecoder() {}

    /** 解码结果：展开后的瓦片图 + 头部字段。 */
    public static final class Result {
        public final TileMap tileMap;
        /** 关卡宽度（瓦片列数），按对象流用到的最大页号取整页。 */
        public final int widthTiles;
        /** 头部 d7-d6：时间控制值（GameTimerSetting，1/2/3 → 400/300/200）。 */
        public final int timerSetting;
        /** 头部 d5-d3：玩家进入方式控制。 */
        public final int playerEntrance;
        /** 头部第二字节低 4 位：地形控制（决定地板/天花板行数）。 */
        public final int terrainControl;
        /**
         * 头部第二字节 d5-d4：背景装饰类型（1 云 / 2 山与灌木 / 3 树与栅栏 / 0 无）。
         *
         * <p>这是<b>初值</b>：行 14 且 b1 d6 清零的对象（asm:3539-3551 {@code Alter1}，
         * 取 b1 的 d5-d4）会从中途某列起改写它。逐列生效后的结果不在此字段里，
         * 而是已经落到 {@link #tileMap} 的装饰瓦片上。
         */
        public final int backgroundScenery;
        /**
         * 头部第一字节 d2-d0：前景装饰类型（1 水中 / 2 城堡内墙 / 3 水面之上 / 0 无）。
         *
         * <p>同样是<b>初值</b>：行 14 且 b1 d6 置位的对象（asm:3553-3565 {@code Alter2}）
         * 会改写或清零它——低 3 位 &lt; 4 时前景装饰取该值，&gt;= 4 时前景装饰归零。
         */
        public final int foregroundScenery;
        /**
         * 背景配色控制（原版 {@code BackgroundColorCtrl}，$0744）。0 表示「按 AreaType 取色」，
         * 4-7 表示改用 {@code BackgroundColors}（asm:1427-1429）的后 4 项。
         *
         * <p>两处来源，后者覆盖前者：
         * <ol>
         *   <li>区域头第一字节低 3 位 &gt;= 4（asm:4404-4412）</li>
         *   <li>对象流里特殊行 14 且 b1 d6 置位（asm:3553-3565 {@code Alter2}）</li>
         * </ol>
         * 它不是「风格」而是配色：4 = 黑天空地面关（3-3、6-2）、5 = 白天地面组（5-1、5-2）、
         * 6 = 夜天地面组（3-1、3-2）、7 = 城堡组（6-3）。见 {@code NesPalette#applyBackgroundColorCtrl}。
         */
        public final int backgroundColorCtrl;
        /** 头部第二字节 d7-d6：区域样式（3 表示云上关）。 */
        public final int areaStyle;
        /** 旗杆所在列，没有旗杆时为 -1。 */
        public final int flagpoleColumn;
        /** 可进入竖管的位置，供食人花生成用（asm:3844 {@code VerticalPipe}）。 */
        public final List<PipeSpot> pipes;

        /**
         * 滚动锁翻转列（对象索引 39/40/41 的列号，按对象流顺序）。
         *
         * <p>原版 {@code ScrollLockObject}（asm:3582-3585）只做
         * {@code ScrollLock = ScrollLock eor #%00000001}，即每遇到一个就翻转一次；
         * 39/40/41 三个跳转表槽都指向它（asm:3521-3523），其中 39 兼做传输区入口
         * （asm:3567-3580，另设 {@code WarpZoneControl} 并杀食人花，见 {@link World#stepWarpZones}）。
         * 触发时机见 asm:3343-3347 {@code CheckRear}：对象的页号到达渲染器当前页才执行，
         * 因此相机按「右缘页 &gt;= 该列所在页」判定，见 {@link Camera#update}。
         */
        public final List<Integer> scrollLockColumns;

        /**
         * 传输区入口列（对象索引 39 的列号，按对象流顺序）。{@link #scrollLockColumns}
         * 的子集：39 除了像 40/41 一样翻转 {@code ScrollLock}，还额外做两件事。
         *
         * <p>照 asm:3567-3580 {@code ScrollLockObject_Warp}：
         * <ol>
         *   <li>按 {@code WorldNumber} 与 {@code AreaType} 定 {@code WarpZoneControl}
         *       （世界 1 → 4；世界 &gt; 1 → 5；世界 &gt; 1 且 {@code AreaType == 1} → 6）；</li>
         *   <li>{@code jsr KillEnemies} 传 {@code $0d}，把敌人槽 0-4 里的食人花全部置为不活动。</li>
         * </ol>
         * 原版这两件事发生在「该对象的页号到达当前页」那一帧，本工程由
         * {@link World} 在相机越过该列时触发。游戏文本（{@code WriteGameText}）本工程无文本系统，未做。
         */
        public final List<Integer> warpZoneColumns;

        /**
         * 循环命令列（对象索引 45 / {@code $4b} 的列号，按对象流顺序；只在 4-4 / 7-4 / 8-4）。
         *
         * <p>45 在跳转表里指向 {@code LoopCmdE: rts}（asm:3455）——<b>它是个空桩</b>。
         * 真正的动作发生在解析器里：asm:3400-3404 判出 {@code b1 & $7f == $4b} 后
         * {@code inc LoopCommand}，只是挂起一个标志；结算在 {@code ProcLoopCommand}
         * （asm:7827），需渲染器 {@code CurrentColumnPos == 0} 且世界号 / 页号 / 玩家 Y
         * 精确命中三张表，见 {@link LoopCommand}。本工程整关预解码，因此这里只收集列号，
         * 由 {@link World#stepLoopCommand} 按「渲染器当前页」逐帧触发。
         */
        public final List<Integer> loopColumns;

        /**
         * 行 13 的疯狂生成器（对象索引 {@link #IDX_AREA_FRENZY} 起的 3 项），
         * 按对象流原序记下「列 → 模式号」，供 {@link Frenzy} 在相机越过该列时入队。
         * asm:3608 {@code AreaFrenzy} 原本就在解码该列时写 {@code EnemyFrenzyQueue}，
         * 本工程的解码是整关一次跑完，所以只收集、由世界逐帧触发。
         */
        public final List<Frenzy.Entry> frenzySchedule;

        /** 本关实际落下的隐藏 1-up 块个数（对象索引 {@link #IDX_HIDDEN_1UP}）。 */
        public final int hidden1UpBlocks;

        Result(TileMap tileMap, int widthTiles, int timerSetting, int playerEntrance,
               int terrainControl, int backgroundScenery, int foregroundScenery,
               int backgroundColorCtrl,
               int areaStyle, int flagpoleColumn, List<PipeSpot> pipes,
               List<Integer> scrollLockColumns, List<Integer> warpZoneColumns,
               List<Integer> loopColumns,
               List<Frenzy.Entry> frenzySchedule,
               int hidden1UpBlocks) {
            this.hidden1UpBlocks = hidden1UpBlocks;
            this.tileMap = tileMap;
            this.widthTiles = widthTiles;
            this.timerSetting = timerSetting;
            this.playerEntrance = playerEntrance;
            this.terrainControl = terrainControl;
            this.backgroundScenery = backgroundScenery;
            this.foregroundScenery = foregroundScenery;
            this.backgroundColorCtrl = backgroundColorCtrl;
            this.areaStyle = areaStyle;
            this.flagpoleColumn = flagpoleColumn;
            this.pipes = pipes;
            this.scrollLockColumns = scrollLockColumns;
            this.warpZoneColumns = warpZoneColumns;
            this.loopColumns = loopColumns;
            this.frenzySchedule = frenzySchedule;
        }
    }

    /**
     * 一根竖管的位置。<b>只记可进入的管</b>（{@code IDX_PIPE_WARP}）。
     *
     * <p>依据 asm:3849-3861：食人花是在 {@code VerticalPipe} 里画管时顺带生成的，
     * 位置在 2 列宽管的第一列；X 取该列 ×16 再 {@code +8} 居中、Y 取管口行 ×16
     * 再加状态栏 32px（asm:4302 {@code GetAreaObjXPosition} / asm:4312
     * {@code GetAreaObjYPosition}）。装饰管（{@code IDX_PIPE_DECO}）不长食人花。
     */
    public static final class PipeSpot {
        /** 管的左列（2 列宽管的第一列）。 */
        public final int column;
        /** 管口所在瓦片行（{@code VerticalPipeData} 顶端那行）。 */
        public final int row;

        public PipeSpot(int column, int row) {
            this.column = column;
            this.row = row;
        }
    }

    /**
     * @param areaData 关卡数据，前 2 字节是头部，其后是对象流，以 $fd 结尾
     * @param areaType 区域类型 0-3（水面/地面/地下/城堡），来自 AreaPointer 的 d6-d5
     */
    public static Result decode(byte[] areaData, int areaType) {
        return decode(areaData, areaType, true);
    }

    /**
     * @param hidden1Up 是否落下隐藏 1-up 块（原版 {@code Hidden1UpFlag} 非零）。
     *                 传 {@code false} 时该对象整块不写瓦片，等价于原版
     *                 asm:4174-4175 {@code lda Hidden1UpFlag / beq ExitDecBlock}。
     */
    public static Result decode(byte[] areaData, int areaType, boolean hidden1Up) {
        if (areaData == null || areaData.length < 3) {
            throw new IllegalArgumentException("关卡数据过短：" + (areaData == null ? "null" : areaData.length + " 字节"));
        }
        if (areaType < 0 || areaType > 3) {
            throw new IllegalArgumentException("areaType 必须是 0-3：" + areaType);
        }

        int h0 = areaData[0] & 0xff;
        int h1 = areaData[1] & 0xff;
        int timerSetting = (h0 & 0xc0) >> 6;
        int playerEntrance = (h0 & 0x38) >> 3;
        // asm:4404-4412：低 3 位 < 4 才是前景装饰，>= 4 归 BackgroundColorCtrl
        int foregroundScenery = 0;
        int backgroundColorCtrl = 0;
        if ((h0 & 0x07) >= 4) {
            backgroundColorCtrl = h0 & 0x07;
        } else {
            foregroundScenery = h0 & 0x07;
        }
        int terrainControl = h1 & 0x0f;
        int backgroundScenery = (h1 & 0x30) >> 4;
        int areaStyle = (h1 & 0xc0) >> 6;
        // asm:4442-4449：d7-d6 == 3 不算样式，而是「云上关」覆盖标记，样式同时归零
        boolean cloudOverride = areaStyle == 3;
        if (cloudOverride) {
            areaStyle = 0;
        }

        List<Obj> objects = parse(areaData);
        // 行 14 且 d6 置位的对象走 asm:3553-3565 Alter2 分支：低 3 位 >= 4 时改写
        // BackgroundColorCtrl 并把 ForegroundScenery 归零（< 4 时只改 ForegroundScenery）。
        // 按对象流顺序累积——原版就是逐个解析覆盖，后面出现的值说了算。
        // ctrl 影响整关的 $3F00 与调色板，原版也只在入场 palette 阶段写一次，故取最终值；
        // 前景/背景装饰是逐列铺进瓦片缓冲的，走 sceneryPerColumn 逐列追踪。
        for (Obj o : objects) {
            if (o.index == IDX_ALTER_ATTRIBUTES && (o.arg & 0x40) != 0 && (o.arg & 0x07) >= 4) {
                backgroundColorCtrl = o.arg & 0x07;
            }
        }
        int maxPage = 0;
        for (Obj o : objects) {
            maxPage = Math.max(maxPage, o.page);
        }
        int width = (maxPage + 1) * 16;

        // 地形先铺满再按对象覆盖；与 AreaParserCore 每列「先地形后对象」等价，
        // 但 TerrainControl 会被行 14 对象中途改写，所以必须逐列取当时的值。
        int[][] buf = new int[ROWS][width];
        renderTerrain(buf, areaType, cloudOverride, terrainControlPerColumn(objects, terrainControl, width));

        int flagpole = -1;
        int hidden1UpBlocks = 0;
        for (Obj o : objects) {
            if (o.index == IDX_FLAGPOLE) {
                flagpole = o.column;
            }
            if (o.index == IDX_HIDDEN_1UP && hidden1Up) {
                hidden1UpBlocks++;
            }
            render(buf, o, areaType, areaStyle, hidden1Up);
        }

        TileMap map = new TileMap(width, ROWS);
        for (int ty = 0; ty < ROWS; ty++) {
            for (int tx = 0; tx < width; tx++) {
                int mt = buf[ty][tx];
                // 块缓冲落盘前的下限过滤。asm:3268-3282 ChkMTLow：mt 先 and #%11000000，
                // 再 asl/rol —— bit6 被移到 bit7 由 asl 送进 C，然后 rol 把 C 送回 bit0，
                // 所以查表下标就是原来的 bit7（只有 0/1，表后两项 $88/$c0 是死数据）。
                // 按调色板号索引会把 $40-$7f 段（城堡 $45-$4b、绳索、栅栏）误当空块清掉。
                if (mt < BLOCK_BUFF_LOW_BOUNDS[(mt & 0x80) >> 7]) {
                    mt = 0;
                }
                if (mt == 0) {
                    continue;
                }
                map.setTile(tx, ty, mt, collisionOf(mt));
            }
        }
        // 装饰最后写、只填仍空着的格：等价于原版每列「远景 → 前景 → 地形 → 对象」里
        // 地形与对象压住装饰的那一半（远景让位前景那一半在 renderScenery 内部处理）。
        int[][] scenery = sceneryPerColumn(objects, backgroundScenery, foregroundScenery, width);
        renderScenery(map, scenery[0], scenery[1]);
        // 可进入的竖管：食人花的生成位就在这些管子上（asm:3849-3861）。
        List<PipeSpot> pipes = new ArrayList<>();
        for (Obj o : objects) {
            if (o.index == IDX_PIPE_WARP) {
                pipes.add(new PipeSpot(o.column, o.row));
            }
        }
        // 滚动锁翻转列：39/40/41 共用 ScrollLockObject，每处各翻转一次（asm:3582-3585）。
        // 顺序必须照对象流原序——翻转是累积的，顺序错了开关就对调。
        List<Integer> scrollLocks = new ArrayList<>();
        for (Obj o : objects) {
            if (o.index >= IDX_SCROLL_LOCK_WARP && o.index <= IDX_SCROLL_LOCK_LAST) {
                scrollLocks.add(o.column);
            }
        }
        // 传输区入口：39 号除翻转滚动锁外，还设 WarpZoneControl 并杀掉全部食人花
        // （asm:3567-3580 ScrollLockObject_Warp）。单独收集以便触发时区分。
        List<Integer> warpZones = new ArrayList<>();
        for (Obj o : objects) {
            if (o.index == IDX_SCROLL_LOCK_WARP) {
                warpZones.add(o.column);
            }
        }
        // 循环命令（45 / $4b）：对象本身是空桩，只挂 LoopCommand 标志，见 LoopCommand 类注释。
        List<Integer> loops = new ArrayList<>();
        for (Obj o : objects) {
            if (o.index == IDX_LOOP_CMD) {
                loops.add(o.column);
            }
        }
        // 疯狂生成器：42/43/44 三项共用 AreaFrenzy，模式号按 asm:3606 FrenzyIDData 取表。
        // 与滚动锁一样必须保持对象流原序，否则多条生成器的先后会乱。
        List<Frenzy.Entry> frenzies = new ArrayList<>();
        for (Obj o : objects) {
            if (o.index >= IDX_AREA_FRENZY && o.index <= IDX_AREA_FRENZY + 2) {
                frenzies.add(new Frenzy.Entry(o.column << 4, FRENZY_MODES[o.index - IDX_AREA_FRENZY]));
            }
        }
        return new Result(map, width, timerSetting, playerEntrance,
                terrainControl, backgroundScenery, foregroundScenery, backgroundColorCtrl,
                areaStyle, flagpole,
                List.copyOf(pipes), List.copyOf(scrollLocks), List.copyOf(warpZones),
                List.copyOf(loops),
                List.copyOf(frenzies),
                hidden1UpBlocks);
    }

    /**
     * 背景/前景装饰。asm:3160-3226 {@code RenderSceneryTerrain}
     *
     * <p>原版每列都重清 {@code MetatileBuffer} 再依次写远景、前景、地形，
     * 所以装饰只出现在地形与对象没占到的地方；这里最后统一补一遍即可等价。
     * 装饰不参与原版的块缓冲下限过滤（asm:3268），它只影响画面、不影响碰撞，
     * 因此直接落到 {@link TileMap} 上，碰撞取 {@link #collisionOf} 的结果（多数是 PASSABLE）。
     *
     * <p><b>前景压远景</b>：原版先写远景（asm:3198-3206 {@code SceLoop1}），再写前景
     * （asm:3207 起 {@code RendFore} / {@code SceLoop2}），两段都直接写
     * {@code MetatileBuffer}，所以同格冲突时<b>前景胜出</b>。因此这里先攒一列的
     * 12 行小缓冲、前景覆盖后，再整体落到（只填空格）。
     * 实例：3-3（{@code GroundArea1}）第 153 列的远景是云 {@code $80/$83}（第 5-6 行），
     * 第 154 列起前景城堡内墙上场，同两行变成 {@code $45/$47}——实测结果正是如此。
     * 若不这样分层（先落远景、再让前景只填空格），远景会反压前景，3-3、8-3 等 4 关画面会错。
     *
     * @param background 逐列的 {@code BackgroundScenery}（见 {@link #sceneryPerColumn}）
     * @param foreground 逐列的 {@code ForegroundScenery}
     */
    private static void renderScenery(TileMap map, int[] background, int[] foreground) {
        int[] column = new int[ROWS];
        for (int col = 0; col < map.width(); col++) {
            java.util.Arrays.fill(column, 0);
            int backgroundScenery = background[col];
            if (backgroundScenery > 0 && backgroundScenery <= B_SCENE_DATA_OFFSETS.length) {
                int base = B_SCENE_DATA_OFFSETS[backgroundScenery - 1];
                // 原版只记住当前页号与页内列号：远景表按「页 % 3」每 16 列一段循环
                int index = base + (col / 16 % 3) * 16 + col % 16;
                int cell = BACK_SCENERY_DATA[index];
                if (cell != 0) {
                    int offset = ((cell & 0x0f) - 1) * 3;
                    int row = cell >> 4;
                    // 原版从 (低 4 位 - 1) * 3 起连写 3 个字节，写满 3 格或写到第 11 行就停（asm:3199-3206）
                    for (int i = 0; i < 3 && row < SCENERY_ROW_LIMIT; i++, row++, offset++) {
                        column[row] = BACK_SCENERY_METATILES[offset];
                    }
                }
            }
            int foregroundScenery = foreground[col];
            if (foregroundScenery > 0 && foregroundScenery <= F_SCENE_DATA_OFFSETS.length) {
                int offset = F_SCENE_DATA_OFFSETS[foregroundScenery - 1];
                for (int row = 0; row < ROWS; row++) {
                    int metatile = FORE_SCENERY_DATA[offset + row];
                    if (metatile != 0) {
                        column[row] = metatile; // 前景后写：同格覆盖远景（asm:3207-3212）
                    }
                }
            }
            for (int row = 0; row < ROWS; row++) {
                putScenery(map, col, row, column[row]);
            }
        }
    }

    private static void putScenery(TileMap map, int col, int row, int metatile) {
        if (metatile == 0 || map.tileAt(col, row) != 0) {
            return;
        }
        map.setTile(col, row, metatile, collisionOf(metatile));
    }

    // ------------------------------------------------------------------
    // 对象流解析
    // ------------------------------------------------------------------

    private static final class Obj {
        /** 绝对列号（页号*16 + 页内列号）。 */
        final int column;
        /** 所在页号。 */
        final int page;
        /** 行号 = b0 低半字节，对特殊行对象是 12/13/14/15。 */
        final int row;
        /** 跳转表下标，决定渲染例程。 */
        final int index;
        /** b1 低 4 位：长度/高度，或小对象编号。 */
        final int length;
        /** b1 原值，个别例程要用 d3 位。 */
        final int arg;

        Obj(int column, int page, int row, int index, int length, int arg) {
            this.column = column;
            this.page = page;
            this.row = row;
            this.index = index;
            this.length = length;
            this.arg = arg;
        }
    }

    private static List<Obj> parse(byte[] d) {
        List<Obj> out = new ArrayList<>();
        int page = 0;
        int i = 2; // 跳过 2 字节头部
        while (i + 1 < d.length) {
            int b0 = d[i] & 0xff;
            if (b0 == END_OF_AREA) {
                break;
            }
            int b1 = d[i + 1] & 0xff;
            int row = b0 & 0x0f;
            int colInPage = b0 >> 4;

            // d7 = 页选择：每个对象只认一次（原版靠 AreaObjectPageSel 保证）
            if ((b1 & 0x80) != 0) {
                page++;
            }

            // 特殊行 13 且 d6 清零 = 纯翻页对象，直接改页号后跳过
            if (row == 0x0d && (b1 & 0x40) == 0) {
                page = b1 & 0x1f;
                i += 2;
                continue;
            }

            int sub = (b1 & 0x70) >> 4;
            int index;
            switch (row) {
                case 0x0e: // 特殊行 14：改区域属性
                    index = 0x2e;
                    break;
                case 0x0d: // 特殊行 13：旗杆一类
                    index = IDX_ROW13 + (b1 & 0x3f);
                    break;
                case 0x0c: // 特殊行 12：空洞/桥/问号块行
                    index = 8 + sub;
                    break;
                case 0x0f: // 特殊行 15：城堡/楼梯/出口管
                    index = 16 + sub;
                    break;
                default: // 普通行 0-11
                    if (sub == 0) {
                        index = IDX_SMALL + (b1 & 0x0f);
                    } else if (sub == 7 && (b1 & 0x08) != 0) {
                        index = IDX_PIPE_WARP; // d3 置位：可进入的管
                    } else {
                        index = sub;
                    }
                    break;
            }
            out.add(new Obj(page * 16 + colInPage, page, row, index, b1 & 0x0f, b1));
            i += 2;
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 渲染
    // ------------------------------------------------------------------

    /**
     * 逐列的地形控制值。
     *
     * <p>行 14 对象（{@link #IDX_ALTER_ATTRIBUTES}，b1 的 d6 清零）会改写 {@code TerrainControl}
     * （asm:3546-3552）。原版「先把本列地形铺进缓冲、再解析对象」（asm:3155 起
     * {@code AreaParserCore} → 末尾才 {@code jsr ProcessAreaData}），所以改写只影响
     * <b>下一列起</b>，本列仍用旧值。
     */
    private static int[] terrainControlPerColumn(List<Obj> objects, int initial, int width) {
        int[] perColumn = new int[width];
        java.util.Arrays.fill(perColumn, initial);
        int current = initial;
        for (Obj o : objects) {
            if (o.index == IDX_ALTER_ATTRIBUTES && (o.arg & 0x40) == 0) {
                current = o.arg & 0x0f;
                for (int col = o.column + 1; col < width; col++) {
                    perColumn[col] = current;
                }
            }
        }
        return perColumn;
    }

    /**
     * 逐列的背景装饰与前景装饰值。返回 {@code [0] = BackgroundScenery, [1] = ForegroundScenery}。
     *
     * <p>行 14 对象的两个分支（{@code tools/ref/smbdis.asm:3535-3565}）：
     * <ul>
     *   <li>{@code Alter1}（b1 d6 清零，asm:3539-3551）：{@code TerrainControl = b1 & $0f}、
     *       {@code BackgroundScenery = (b1 & $30) >> 4}，<b>不碰</b>前景装饰。</li>
     *   <li>{@code Alter2}（b1 d6 置位，asm:3553-3565）：{@code A = b1 & $07}；
     *       {@code A >= 4} 时先 {@code BackgroundColorCtrl = A} 再把 A 归零，
     *       随后统一 {@code ForegroundScenery = A}——即「低 3 位 &lt; 4 只换前景装饰，
     *       &gt;= 4 则前景装饰被清空」，两种情形都<b>不碰</b>背景装饰。</li>
     * </ul>
     *
     * <p>生效列与 {@link #terrainControlPerColumn} 同理：原版对象要等
     * {@code CurrentPageLoc} 相符、且 b0 高半字节等于 {@code CurrentColumnPos} 才解码
     * （asm:3455-3464 的 {@code BackColC} 分支），而解码发生在
     * {@code AreaParserCore} 末尾的 {@code jsr ProcessAreaData}（asm:3266）——
     * 此列装饰早已铺进缓冲，故改写自<b>下一列起</b>生效。
     */
    private static int[][] sceneryPerColumn(List<Obj> objects, int initialBackground,
                                           int initialForeground, int width) {
        int[] background = new int[width];
        int[] foreground = new int[width];
        java.util.Arrays.fill(background, initialBackground);
        java.util.Arrays.fill(foreground, initialForeground);
        int bg = initialBackground;
        int fg = initialForeground;
        for (Obj o : objects) {
            if (o.index != IDX_ALTER_ATTRIBUTES) {
                continue;
            }
            if ((o.arg & 0x40) != 0) {
                int low = o.arg & 0x07;
                // 低 3 位 >= 4 时原版把 A 清成 0 再写 ForegroundScenery（asm:3558-3564）
                fg = low >= 4 ? 0 : low;
            } else {
                bg = (o.arg & 0x30) >> 4;
            }
            for (int col = o.column + 1; col < width; col++) {
                background[col] = bg;
                foreground[col] = fg;
            }
        }
        return new int[][] {background, foreground};
    }

    private static void renderTerrain(int[][] buf, int areaType, boolean cloudOverride, int[] controlPerColumn) {
        int width = buf[0].length;
        int terrainMetatile = cloudOverride ? CLOUD_TERRAIN : TERRAIN_METATILES[areaType];
        for (int col = 0; col < width; col++) {
            int[] bits = TERRAIN_RENDER_BITS[controlPerColumn[col] & 0x0f];
            for (int half = 0; half < 2; half++) {
                int pattern = bits[half];
                if (cloudOverride && half != 0) {
                    pattern &= 0x08; // asm:3238-3244：云上关地板只认 d3 一位
                }
                for (int bit = 0; bit < 8; bit++) {
                    int ty = half * 8 + bit;
                    if (ty >= ROWS) {
                        break;
                    }
                    // 位掩码低位对最上行（asm:8677 Bitmasks 表是 %00000001 起的）
                    if ((pattern & (1 << bit)) != 0) {
                        buf[ty][col] = (areaType == AreaAddress.TYPE_UNDERGROUND
                                && ty >= UNDERGROUND_FLOOR_FIRST_ROW)
                                ? UNDERGROUND_FLOOR_METATILE
                                : terrainMetatile;
                    }
                }
            }
        }
    }

    /** 对象实际占用的列数/行数：原版长度减到负值才换对象，故为 b1 低 4 位 + 1。 */
    private static int span(Obj o) {
        return o.length + 1;
    }

    private static void render(int[][] buf, Obj o, int areaType, int areaStyle, boolean hidden1Up) {
        if (o.index == IDX_HIDDEN_1UP && !hidden1Up) {
            // asm:4174 Hidden1UpFlag 为 0：不渲染、不占格。asm:4173 Hidden1UpBlock
            return;
        }
        if (o.index >= IDX_SCROLL_LOCK_WARP && o.index <= IDX_LOOP_CMD) {
            // 39-45：只改滚动锁 / 敌人队列 / 循环命令，不往瓦片缓冲写东西。asm:3521-3529
            // 45（循环命令）的「挂标志」在解码这一步就落到 Result.loopColumns，
            // 门控与回卷由 World.stepLoopCommand() 逐帧处理（见 LoopCommand）。
            return;
        }
        switch (o.index) {
            case IDX_ALTER_ATTRIBUTES:
                // 只改区域属性（地形控制 / 背景 / 前景），不往瓦片缓冲写东西。asm:3539
                return;
            case IDX_AREA_STYLE:
                renderAreaStyleObject(buf, o, areaStyle);
                return;
            case IDX_JUMP_SPRING:
                put(buf, o.row, o.column, JUMP_SPRING_TOP);
                put(buf, o.row + 1, o.column, JUMP_SPRING_BOTTOM);
                return;
            case IDX_WATER_PIPE:
                put(buf, o.row, o.column, WATER_PIPE_TOP);
                put(buf, o.row + 1, o.column, WATER_PIPE_BOTTOM);
                return;
            case IDX_PIPE_WARP:
            case IDX_PIPE_DECO:
                renderPipe(buf, o);
                return;
            case IDX_PULLEY_ROPE:
                renderPulleyRope(buf, o);
                return;
            case IDX_BRIDGE_HIGH:
                renderBridge(buf, o, 6);
                return;
            case IDX_BRIDGE_MIDDLE:
                renderBridge(buf, o, 7);
                return;
            case IDX_BRIDGE_LOW:
                renderBridge(buf, o, 9);
                return;
            case IDX_HOLE_WATER:
                renderWaterHole(buf, o);
                return;
            case IDX_EXIT_PIPE:
                renderExitPipe(buf, o);
                return;
            case IDX_INTRO_PIPE:
                renderIntroPipe(buf, o);
                return;
            case IDX_EMPTY_BLOCK:
                put(buf, o.row, o.column, EMPTY_BLOCK_METATILE);
                return;
            case IDX_ROW_BRICKS:
                fillRow(buf, o.row, o.column, span(o), BRICK_METATILES[areaType]);
                return;
            case IDX_ROW_SOLID:
                fillRow(buf, o.row, o.column, span(o), SOLID_BLOCK_METATILES[areaType]);
                return;
            case IDX_ROW_COINS:
                fillRow(buf, o.row, o.column, span(o), COIN_METATILES[areaType]);
                return;
            case IDX_COL_BRICKS:
                renderUnder(buf, o.row, o.column, BRICK_METATILES[areaType], span(o));
                return;
            case IDX_COL_SOLID:
                renderUnder(buf, o.row, o.column, SOLID_BLOCK_METATILES[areaType], span(o));
                return;
            case IDX_HOLE_EMPTY:
                for (int i = 0; i < span(o); i++) {
                    renderUnder(buf, HOLE_FIRST_ROW, o.column + i, HOLE_METATILES[areaType], ROWS);
                }
                return;
            case IDX_QB_ROW_HIGH:
                fillRow(buf, QB_ROW_HIGH, o.column, span(o), QB_METATILE);
                return;
            case IDX_QB_ROW_LOW:
                fillRow(buf, QB_ROW_LOW, o.column, span(o), QB_METATILE);
                return;
            case IDX_CASTLE:
                renderCastle(buf, o);
                return;
            case IDX_STAIRCASE:
                renderStaircase(buf, o);
                return;
            case IDX_FLAGPOLE:
                put(buf, 0, o.column, FLAGPOLE_BALL);
                renderUnder(buf, 1, o.column, FLAGPOLE_SHAFT, FLAGPOLE_SHAFT_ROWS);
                put(buf, FLAGPOLE_BASE_ROW, o.column, STAIRCASE_METATILE);
                return;
            case IDX_ENDLESS_ROPE:
            case IDX_BALANCE_PLAT_ROPE:
                renderRope(buf, o);
                return;
            case IDX_AXE:
                renderUnder(buf, AXE_ROW, o.column, AXE_METATILE, 1);
                return;
            case IDX_CHAIN:
                renderUnder(buf, CHAIN_ROW, o.column, CHAIN_METATILE, 1);
                return;
            case IDX_CASTLE_BRIDGE:
                for (int i = 0; i < CASTLE_BRIDGE_COLUMNS; i++) {
                    renderUnder(buf, CASTLE_BRIDGE_ROW, o.column + i, CASTLE_BRIDGE_METATILE, 1);
                }
                return;
            default:
                break;
        }
        if (o.index >= IDX_SMALL && o.index < IDX_SMALL + 9) {
            renderSmallObject(buf, o, areaType);
            return;
        }
        throw new UnsupportedOperationException(
                "未实现的对象：跳转表下标 " + o.index
                + "（列 " + o.column + "，行/类别 " + o.row + "，b1=$" + Integer.toHexString(o.arg) + "）"
                + "；照 smbdis.asm:3469 的跳转表对照。");
    }

    /** 小对象：问号块（含隐藏）与可顶砖，metatile 由对象编号决定。asm:4180、4203 */
    private static void renderSmallObject(int[][] buf, Obj o, int areaType) {
        int id = o.index - IDX_SMALL; // 0-8
        int tableIndex = id;
        if (id >= 4) {
            // 砖块系列的 metatile 分两套：地面关用 0-4 偏移，其它关型加 5
            tableIndex = id + (areaType == 1 ? 0 : 5);
        }
        put(buf, o.row, o.column, BRICK_QBLOCK_METATILES[tableIndex]);
    }

    /**
     * 大对象子类 1：按 {@code AreaStyle} 分派。asm:3622 {@code AreaStyleObject}
     *
     * <p>{@code AreaStyle} 只有 0/1/2 三个有效值（3 已被「云上关」占用，见 decode）。
     */
    private static void renderAreaStyleObject(int[][] buf, Obj o, int areaStyle) {
        switch (areaStyle) {
            case 0:
                renderTreeLedge(buf, o);
                return;
            case 1:
                renderMushroomLedge(buf, o);
                return;
            case 2:
                renderBulletBillCannon(buf, o);
                return;
            default:
                throw new IllegalArgumentException("AreaStyle 越界：" + areaStyle);
        }
    }

    /**
     * 树台。asm:3630 {@code TreeLedge}
     *
     * <p>逐列：首列画起始段 {@code $16}，中间列画中段 {@code $17} 且其下铺树干 {@code $4c}，
     * 末列画末段 {@code $18}。唯一例外是关卡<b>最左端</b>（页 0 列 0）——原版在那里不画起始段
     * （asm:3641 {@code CurrentPageLoc|CurrentColumnPos} 为零即跳过），直接画中段，让台面延伸出屏。
     */
    private static void renderTreeLedge(int[][] buf, Obj o) {
        for (int i = 0; i <= o.length; i++) {
            int col = o.column + i;
            if (i == o.length) {
                put(buf, o.row, col, TREE_LEDGE_END);
            } else if (i == 0 && o.column != 0) {
                put(buf, o.row, col, TREE_LEDGE_START);
            } else {
                put(buf, o.row, col, TREE_LEDGE_MIDDLE);
                renderUnder(buf, o.row + 1, col, TREE_LEDGE_UNDER, ROWS);
            }
        }
    }

    /**
     * 蘑菇台。asm:3658 {@code MushroomLedge}
     *
     * <p>首列 {@code $19}、末列 {@code $1b}、中间 {@code $1a}；中段恰好走到长度一半时，
     * 在下一行补菇柄顶 {@code $4f}，再往下铺柄身 {@code $50}。
     */
    private static void renderMushroomLedge(int[][] buf, Obj o) {
        int half = o.length / 2;
        for (int i = 0; i <= o.length; i++) {
            int col = o.column + i;
            int remaining = o.length - i;
            if (i == 0) {
                put(buf, o.row, col, MUSHROOM_START);
            } else if (remaining == 0) {
                put(buf, o.row, col, MUSHROOM_END);
            } else {
                put(buf, o.row, col, MUSHROOM_MIDDLE);
                if (remaining == half) {
                    put(buf, o.row + 1, col, MUSHROOM_STEM_TOP);
                    renderUnder(buf, o.row + 2, col, MUSHROOM_STEM, ROWS);
                }
            }
        }
    }

    /**
     * 子弹炮。asm:4096 {@code BulletBillCannon}
     *
     * <p>只有 1 列宽，b1 低 4 位在这里当<b>高度</b>用：顶 {@code $64}、中 {@code $65}、
     * 其余向下铺 {@code $66}。
     */
    private static void renderBulletBillCannon(int[][] buf, Obj o) {
        put(buf, o.row, o.column, CANNON_TOP);
        if (o.length < 1) {
            return;
        }
        put(buf, o.row + 1, o.column, CANNON_MIDDLE);
        if (o.length < 2) {
            return;
        }
        renderUnder(buf, o.row + 2, o.column, CANNON_BOTTOM, o.length - 1);
    }

    /**
     * 滑轮 / 绳索。asm:3687 {@code PulleyRopeObject}：首列左滑轮、中间绳索、末列右滑轮，
     * 都固定画在第 0 行（原版直接写 {@code MetatileBuffer}）。
     */
    private static void renderPulleyRope(int[][] buf, Obj o) {
        for (int i = 0; i <= o.length; i++) {
            int mt;
            if (i == 0) {
                mt = PULLEY_ROPE_METATILES[0];
            } else if (i == o.length) {
                mt = PULLEY_ROPE_METATILES[2];
            } else {
                mt = PULLEY_ROPE_METATILES[1];
            }
            put(buf, 0, o.column + i, mt);
        }
    }

    /** 桥。asm:3936 {@code Bridge_High/Middle/Low}：栏杆一行 + 桥面一行，逐列铺开。 */
    private static void renderBridge(int[][] buf, Obj o, int row) {
        for (int i = 0; i < span(o); i++) {
            int col = o.column + i;
            put(buf, row, col, BRIDGE_RAILING);
            renderUnder(buf, row + 1, col, BRIDGE_DECK, 1);
        }
    }

    /**
     * 水面坑。asm:3909 {@code Hole_Water}：第 10 行浪花（直接写缓冲），第 11-12 行是水。
     *
     * <p>行号是原版写死的，与 b1 低 4 位无关；低 4 位只决定横跨几列。
     */
    private static void renderWaterHole(int[][] buf, Obj o) {
        for (int i = 0; i < span(o); i++) {
            int col = o.column + i;
            put(buf, WATER_HOLE_WAVE_ROW, col, WATER_HOLE_WAVE);
            renderUnder(buf, WATER_HOLE_WATER_ROW, col, WATER_HOLE_WATER,
                    ROWS - WATER_HOLE_WATER_ROW);
        }
    }

    /**
     * 开场横管。asm:3786 {@code IntroPipe} → asm:3819 {@code RenderSidewaysPipe}
     *
     * <p>逐句照抄：
     * <pre>
     * ldy #$03 ; 固定长度 3（共 4 列）
     * ldy #$0a ; jsr RenderSidewaysPipe
     *          ;   dey dey → $05 = 8，x = $05+1 = 9 → 竖井 8 行、管口在第 9/10 行
     * bcs NoBlankP   ; SidePipeShaftData[y] == 0 时不清空（此时 carry 仍为 1）
     * ldx #$06       ; 否则把第 0-6 行刷成空
     * lda VerticalPipeData,y → MetatileBuffer+7   ; 竖井口
     * </pre>
     *
     * <p><b>{@code VerticalPipeData} 那一格是越界读</b>：此刻 y 已被 {@code RenderSidewaysPipe}
     * 写成 {@code $05 = 8}，而该表只有 8 项（0-7）。紧跟表后面的是
     * {@code VerticalPipe: jsr GetPipeHeight} 的操作码 {@code $20}，所以落到格子上就是 {@code $20}
     * （横管下段左列，视觉上正好是管口）。这里写成常量 {@link #INTRO_PIPE_SHAFT_END} 而不是
     * 照抄越界下标，避免读表越界异常，也保留可核对性。
     */
    private static void renderIntroPipe(int[][] buf, Obj o) {
        final int columns = INTRO_PIPE_COLUMNS;   // 固定长度 3 + 起始列
        final int mouthRow = INTRO_PIPE_MOUTH_ROW; // $05 + 1 = 9
        for (int c = 0; c < columns; c++) {
            int remaining = columns - 1 - c;      // AreaObjectLength：3→0
            int col = o.column + c;
            int shaft = SIDE_PIPE_SHAFT[remaining];
            if (shaft != 0) {
                // 竖井：从第 0 行往下 8 行（行 0-7），遇既有瓦片不覆盖
                renderUnder(buf, 0, col, shaft, mouthRow - 1);
                // 返回后 carry 未置位 → 无条件刷空第 0-6 行
                for (int r = 0; r < mouthRow - 2; r++) {
                    buf[r][col] = 0;
                }
                // 第 7 行写竖管口（越界读到的 $20）
                buf[mouthRow - 2][col] = INTRO_PIPE_SHAFT_END;
            }
            put(buf, mouthRow, col, SIDE_PIPE_TOP[remaining]);
            put(buf, mouthRow + 1, col, SIDE_PIPE_BOTTOM[remaining]);
        }
    }

    /**
     * 侧向出口管。asm:3811 {@code ExitPipe} → asm:3819 {@code RenderSidewaysPipe}
     *
     * <p>长度被原版固定成 3（共 4 列），b1 低 4 位在这里当<b>竖井高度</b>用。逐列看
     * {@code AreaObjectLength}（3→0）：为 3/2 只剩管口；为 1/0 才从第 0 行起铺竖井
     * {@code $14}/{@code $15}，管口两段紧贴在竖井正下方。
     */
    private static void renderExitPipe(int[][] buf, Obj o) {
        int shaftRows = o.length - 1; // $05 + 1：竖井行数，同时也是管口所在行
        if (shaftRows < 0) {
            return;
        }
        for (int c = 0; c < EXIT_PIPE_COLUMNS; c++) {
            int remaining = EXIT_PIPE_COLUMNS - 1 - c; // AreaObjectLength
            int col = o.column + c;
            int shaft = SIDE_PIPE_SHAFT[remaining];
            if (shaft != 0) {
                renderUnder(buf, 0, col, shaft, shaftRows);
            }
            put(buf, shaftRows, col, SIDE_PIPE_TOP[remaining]);
            put(buf, shaftRows + 1, col, SIDE_PIPE_BOTTOM[remaining]);
        }
    }

    /**
     * 绳子。asm:3985 {@code EndlessRope} / asm:3988 {@code BalancePlatRope}
     *
     * <p>都是 1 列宽。平衡平台版先用 {@code $44} 把第 1 行到底刷空，再按 b1 低 4 位铺绳。
     */
    private static void renderRope(int[][] buf, Obj o) {
        if (o.index == IDX_BALANCE_PLAT_ROPE) {
            renderUnder(buf, 1, o.column, ROPE_BLANK, ROWS - 1);
            renderUnder(buf, 1, o.column, ROPE, o.length + 1);
        } else {
            renderUnder(buf, 0, o.column, ROPE, ROWS);
        }
    }

    private static void renderPipe(int[][] buf, Obj o) {
        // asm:3844-3884 VerticalPipe：表项下标是 `base + AreaObjectLength,x`，
        // 而 AreaObjectLength 是「本列还剩几列」——第一列（左）为 1、第二列（右）为 0。
        // 表 VerticalPipeData 每 2 项一组（管口、管身），所以两列的 metatile 必须不同：
        //   可进入管 base=0：左列 $10/$14（管口左半、管身左半），右列 $11/$15；
        //   装饰管   base=4：左列 $12/$14，右列 $13/$15。
        // 早先这里两列都取 base=1（即右列的 $10/$14 那一档），于是纵向管的右半
        // 永远画成左半——管口右沿与管身高光整条缺失，而且 metatile $11/$15 从不出现，
        // 管顶也就凑不出 asm:12276-12283 要的「左脚 $10、右脚 $11」这一对。
        int base = (o.index == IDX_PIPE_WARP) ? 0 : 4;
        int height = (o.length & 0x07) + 1; // 管总行数
        for (int i = 0; i < PIPE_COLUMNS; i++) {
            int col = o.column + i;
            // 左列 AreaObjectLength = 1，右列 = 0（asm:3857 `ldy AreaObjectLength,x`）
            int idx = base + (PIPE_COLUMNS - 1 - i);
            int top = VERTICAL_PIPE_DATA[idx];
            int body = VERTICAL_PIPE_DATA[idx + 2];
            // 顶端两行原版直接写缓冲，不走覆盖保护
            put(buf, o.row, col, top);
            put(buf, o.row + 1, col, body);
            renderUnder(buf, o.row + 2, col, body, height - 2);
        }
    }

    private static void renderStaircase(int[][] buf, Obj o) {
        int count = span(o);
        int control = 9; // smbdis.asm:4145 先把 StaircaseControl 置 9，每列先减再取
        for (int i = 0; i < count; i++) {
            control--;
            if (control < 0) {
                break;
            }
            int row = STAIRCASE_ROW[control];
            int rows = STAIRCASE_HEIGHT[control] + 1;
            renderUnder(buf, row, o.column + i, STAIRCASE_METATILE, rows);
        }
    }

    private static void fillRow(int[][] buf, int row, int col, int count, int metatile) {
        for (int i = 0; i < count; i++) {
            renderUnder(buf, row, col + i, metatile, 1);
        }
    }

    /**
     * 向下铺 {@code count} 行，照 {@code RenderUnderPart}(asm:4249)：
     * 遇到需要保留的既有瓦片就不覆盖。
     */
    /**
     * 城堡。照 asm:3713 {@code CastleObject}。
     *
     * <p>原版逐列画：屏幕列每前进一格，{@code AreaObjectLength} 就从 4 递减到 0
     *（asm:3720 用它当表内列偏移，asm:3353 每列 dec），所以第一列取的是表列 4。
     * 纵向自 {@code $07}（b1 低半字节 = 起始行）画到第 10 行，每行表偏移 +5。
     */
    private static void renderCastle(int[][] buf, Obj o) {
        int startRow = o.length; // b1 & 0x0f；1-1 为 6，即城堡房身 5 行(6..10)
        int rows = CASTLE_ROW_LIMIT - startRow;
        for (int i = 0; i < rows; i++) {
            for (int col = 0; col < CASTLE_COLUMNS; col++) {
                int tableCol = CASTLE_COLUMNS - 1 - col; // 表是镜像的，列序反过来
                put(buf, startRow + i, o.column + col,
                        CASTLE_METATILES[i * CASTLE_COLUMNS + tableCol]);
            }
        }
        put(buf, CASTLE_STOP_BRICK_ROW, o.column + CASTLE_STOP_BRICK_COL,
                CASTLE_STOP_BRICK_METATILE);
    }

    private static void renderUnder(int[][] buf, int row, int col, int metatile, int count) {
        for (int i = 0; i < count; i++) {
            int ty = row + i;
            if (ty >= ROWS) {
                return;
            }
            if (keepExisting(buf[ty][col], metatile)) {
                continue;
            }
            put(buf, ty, col, metatile);
        }
    }

    /** asm:4251-4264 的覆盖保护。 */
    private static boolean keepExisting(int existing, int metatile) {
        if (existing == 0x17 || existing == 0x1a) {
            return true; // 树台/蘑菇台中间段：留给下一行
        }
        if (existing == 0xc0) {
            return false; // 带金币的问号块可覆盖
        }
        if (existing >= 0xc0) {
            return true;
        }
        if (existing != 0x54) {
            return false; // 非地面块一律覆盖
        }
        return metatile == 0x50; // 地面块上不铺蘑菇柄顶端
    }

    private static void put(int[][] buf, int row, int col, int metatile) {
        if (row < 0 || row >= ROWS || col < 0 || col >= buf[0].length) {
            return;
        }
        buf[row][col] = metatile;
    }

    /** metatile → 碰撞属性。照需求 L-03 的四分类，具体归类待 P1 按碰撞例程核准。 */
    static TileMap.Collision collisionOf(int metatile) {
        switch (metatile) {
            // 砖块系：可破坏。
            //
            // $52 是地下关/城堡关的砖（BrickMetatiles 第 3、4 项，asm:4058），
            // 原版明确归「可破坏砖」：asm:2049-2050 那段
            //   cmp #$51 / beq  ;breakable brick w/ line
            //   cmp #$52 / beq  ;breakable brick w/o line
            // 只说 $51 带横线、$52 不带横线，两者都是 breakable。
            // 此前把 $52 归 SOLID（注释写「地形与砖共用此 metatile，暂按实心」）是错的：
            // 地下关地形确实也用 $52（TerrainMetatiles 第 3 项，asm:3134），但原版判定
            // 只看 metatile，地形填充出来的同一格照样能顶碎——玩家顶不到脚下的地板，
            // 所以看不出差别。归 SOLID 的后果是 1-2 那 584 块砖一块都顶不碎、连上弹都没有。
            //
            // $88 是云上关的砖（asm:4059 注明「used only by row of bricks object」），
            // 此前落在 default 里成了 PASSABLE，玩家能直接穿过去。
            case 0x51: case 0x52: case 0x22: case 0x88:
            case 0x55: case 0x56: case 0x57: case 0x58: case 0x59:
            // 道具砖 $5a-$5e：原版 asm:7362-7367 的 BrickQBlockMetatiles 表里，
            // $55-$59（地面关用）与 $5a-$5e（其他关型用）被同一行注释点明
            // 「these two sets are functionally identical, but look different」。
            // 此前漏分支落进 default → PASSABLE，既站不上也顶不出道具。
            // 与 $55-$59 同归 BREAKABLE。
            case 0x5a: case 0x5b: case 0x5c: case 0x5d: case 0x5e:
                return TileMap.Collision.BREAKABLE;
            // 金币：不挡
            case 0xc2: case 0xc3:
                return TileMap.Collision.PASSABLE;
            // 树台/蘑菇台的台面：站立面，原版判为实心。
            //
            // 树台三件套 $16(起始)/$17(中段)/$18(末段) 由 TreeLedge（asm:3630）铺出，
            // 蘑菇台首发 $19/$1a/$1b 同理（MushroomLedge，asm:3658）。此前 collisionOf
            // 没有这几个分支，落进 default → PASSABLE，于是 1-3 的树台<b>能直接穿过去</b>：
            // 实测玩家从台面上方落下，脚底穿过台面顶（像素 y=192）一路坠到 332，
            // 站不上「刚出来第一个要跳上去的台子」（那台上还坐着 Lakitu，1-3 首个敌人
            // worldX=144）。
            //
            // 原版判据 asm:12359 CheckForSolidMTiles：按 metatile 高 2 位分类取阈值
            // （SolidMTileUpperExt: $10,$61,$88,$c4）比较。$16/$17/$18/$19/$1a/$1b 都在
            // 0x00-0x3f 档，阈值 $10，全部 >= $10 → 实心。台面下方的树干 $4c / 菇柄
            // $4f/$50 属 0x40-0x7f 档，阈值 $61，均 < $61 → 不实心（装饰，维持可穿过）。
            case 0x16: case 0x17: case 0x18: case 0x19: case 0x1a: case 0x1b:
            // 地形、实心块、竖管、问号块、隐藏块、楼梯、城堡门口挡路砖：六面都挡
            case 0x54: case 0x62: case 0x69: case 0x61:
            case 0x10: case 0x11: case 0x12: case 0x13: case 0x14: case 0x15:
            case 0xc0: case 0xc1: case 0x5f: case 0x60:
                // 横管下口 $1f/$20/$21 也实心：原版侧面碰撞只有下口两格例外
                // （asm:12088-12092 的 $6c/$1f 走 PipeDwnS，绕开 ImpedePlayerMove），
                // 上口 $1c-$1e 则在 asm:12040-12041 被显式放行，故这里<b>不</b>含上口，
                // 否则玩家从管口走进来时上半身会被挡住。
                case 0x1f: case 0x20: case 0x21:
            // 城堡吊桥 $89 与空块/已用块 $c4：同属 CheckForSolidMTiles 的阈值比较
            // （SolidMTileUpperExt = $10,$61,$88,$c4）。$89 属 0x80-0xbf 档，阈值 $88，
            // $89 >= $88 → 实心；$c4 属 0xc0-0xff 档，阈值 $c4，$c4 >= $c4 → 实心。
            // 此前两者都落进 default → PASSABLE：1-4 结尾吊桥可穿，玩家走不过去就
            // 拿不到斧头，无法通关；1-4 中段空块可穿，会提前掉坑。
            case 0x89: case 0xc4:
                return TileMap.Collision.SOLID;
            // 其余（城堡 $45-$4b 装饰、旗杆、水面等）不挡；旗杆待抓杆逻辑接管
            default:
                return TileMap.Collision.PASSABLE;
        }
    }
}
