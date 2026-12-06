package ui;

import model.Level;

/**
 * NES 2C02 的 64 色主调色板，以及 SMB1 各关型使用的 4 色子调色板。
 *
 * <p><b>为什么这里可以做到逐位精确</b>：NES 的输出调色板是<b>硬件固定规格</b>
 * （$3F00-$3F1F），全世界所有 2C02 的走线都一样，因此它的 RGB 值是硬件参数
 * 而非游戏资产。SMB1 在哪个位置放哪个索引，也完整写在反汇编里：
 * asm:2251 {@code GroundPaletteData} 起，每关型一段，格式为
 * {@code $3f, $00, $20} + 32 字节（8 组 × 4 色）。
 *
 * <p>交叉验证：Mario Wiki 的 1-1 全程地图底色统计为 {@code #9290ff}，
 * 恰为本表索引 {@code $22} —— 说明公开的关卡地图也是用标准 NES 调色板渲染的，
 * 与本表一致。
 *
 * <p><b>调色板编号约定</b>：NES 背景有 4 个子调色板（0-3），精灵有 4 个（4-7），
 * 每个 4 色；索引 0（$3F00、$3F04…）被硬件替换成通用背景色 {@code $3F00}，
 * 所以每组第 0 色实际显示的都是调色板第 0 项，这里 {@link #color} 已按此处理。
 */
public final class NesPalette {

    private NesPalette() {
    }

    /**
     * NES 64 色（NTSC 2C02）标准 RGB。
     *
     * <p>索引即 {@code $3F00-$3F3F}。其中 {@code $0D/$0E/$0F}、{@code $1D/$1E/$1F}、
     * {@code $2D/$2E/$2F}、{@code $3D/$3E/$3F} 在真实硬件上是「黑」的若干档，这里统一给
     * {@code 0x000000}，与多数模拟器的呈现一致。
     */
    public static final int[] NES = {
        0x666666, 0x002A88, 0x1412A7, 0x3B00A4, 0x5C007E, 0x6E0040, 0x6C0600, 0x561D00,
        0x333500, 0x0B4800, 0x005200, 0x004F08, 0x00404D, 0x000000, 0x000000, 0x000000,
        0xADADAD, 0x155FD9, 0x4240FF, 0x7527FE, 0xA01AC0, 0xB71D6F, 0xB53115, 0x9D5B00,
        0x6D7C00, 0x2D9300, 0x009E00, 0x009C30, 0x00857C, 0x000000, 0x000000, 0x000000,
        0xFFFFFF, 0x64B0FF, 0x9290FF, 0xCA6AFF, 0xF33CFF, 0xFF3E9B, 0xFF5A3C, 0xF58A16,
        0xC3B800, 0x86D000, 0x4CDB00, 0x1EDA30, 0x00CE72, 0x000000, 0x000000, 0x000000,
        0xFFFFFF, 0xBED9FF, 0xCDC6FF, 0xE7BBFF, 0xFCA9FF, 0xFFA9D1, 0xFFB5A9, 0xFFC98E,
        0xEEDB80, 0xD2E980, 0xBCEB80, 0xA3EB8F, 0x8BE5B6, 0x000000, 0x000000, 0x000000,
    };

    /** 取 NES 索引对应的 RGB（不含 alpha），越界按黑处理。 */
    public static int rgb(int nesIndex) {
        if (nesIndex < 0 || nesIndex >= NES.length) {
            return 0x000000;
        }
        return NES[nesIndex];
    }

    /**
     * 地面关调色板，asm:2251 {@code GroundPaletteData} 的 32 字节，逐字节原样。
     *
     * <p>行优先：{@code [子调色板 0..7][颜色 0..3]}。前 4 个子调色板（0-3）是背景，
     * 后 4 个（4-7）是精灵。
     */
    public static final int[][] GROUND = {
        {0x0f, 0x29, 0x1a, 0x0f},
        {0x0f, 0x36, 0x17, 0x0f},
        {0x0f, 0x30, 0x21, 0x0f},
        {0x0f, 0x27, 0x17, 0x0f},
        {0x0f, 0x16, 0x27, 0x18},
        {0x0f, 0x1a, 0x30, 0x27},
        {0x0f, 0x16, 0x30, 0x27},
        {0x0f, 0x0f, 0x36, 0x17},
    };

    /** 地下关调色板，asm:2263 {@code UndergroundPaletteData}。 */
    public static final int[][] UNDERGROUND = {
        {0x0f, 0x29, 0x1a, 0x09},
        {0x0f, 0x3c, 0x1c, 0x0f},
        {0x0f, 0x30, 0x21, 0x1c},
        {0x0f, 0x27, 0x17, 0x1c},
        {0x0f, 0x16, 0x27, 0x18},
        {0x0f, 0x1c, 0x36, 0x17},
        {0x0f, 0x16, 0x30, 0x27},
        {0x0f, 0x0c, 0x3c, 0x1c},
    };

    /** 城堡关调色板，asm:2275 {@code CastlePaletteData}。 */
    public static final int[][] CASTLE = {
        {0x0f, 0x30, 0x10, 0x00},
        {0x0f, 0x30, 0x10, 0x00},
        {0x0f, 0x30, 0x16, 0x00},
        {0x0f, 0x27, 0x17, 0x00},
        {0x0f, 0x16, 0x27, 0x18},
        {0x0f, 0x1c, 0x36, 0x17},
        {0x0f, 0x16, 0x30, 0x27},
        {0x0f, 0x00, 0x30, 0x10},
    };

    /**
     * 水面关调色板，asm:2239 {@code WaterPaletteData} 的 32 字节，逐字节原样。
     *
     * <p>注意第 5 组（精灵子调色板 4）首色是 {@code $22} 蓝而不是 {@code $0f}，
     * 这是水下关特有的：马里奥在水里整体泛蓝。照抄，不要顺手改成 {@code $0f}。
     */
    public static final int[][] WATER = {
        {0x0f, 0x15, 0x12, 0x25},
        {0x0f, 0x3a, 0x1a, 0x0f},
        {0x0f, 0x30, 0x12, 0x0f},
        {0x0f, 0x27, 0x12, 0x0f},
        {0x22, 0x16, 0x27, 0x18},
        {0x0f, 0x10, 0x30, 0x27},
        {0x0f, 0x16, 0x30, 0x27},
        {0x0f, 0x0f, 0x30, 0x10},
    };

    /**
     * 背景色控制表，asm:1427 {@code BackgroundColors}。
     *
     * <p>前 4 项按 AreaType 索引（0 水面 $22 / 1 地面 $22 / 2 地下 $0f / 3 城堡 $0f），
     * 后 4 项按 {@code BackgroundColorCtrl} 4-7 索引（$0f / $22 / $0f / $0f）。
     * 写的是 {@code $3F00} 通用背景色（原版经 {@code $3F10} 镜像写入，见 asm:1461-1470）。
     */
    private static final int[] BG_COLORS = {
        0x22, 0x22, 0x0f, 0x0f,   // AreaType：水 / 地面 / 地下 / 城堡
        0x0f, 0x22, 0x0f, 0x0f,   // BackgroundColorCtrl 4 / 5 / 6 / 7
    };

    /** asm:2287 {@code DaySnowPaletteData}：覆盖 $3F00-$3F03 的四个字节（白天地面组）。 */
    public static final int[] DAY_SNOW_GROUP0 = {0x22, 0x30, 0x00, 0x10};

    /** asm:2292 {@code NightSnowPaletteData}：覆盖 $3F00-$3F03 的四个字节（夜天地面组）。 */
    public static final int[] NIGHT_SNOW_GROUP0 = {0x0f, 0x30, 0x00, 0x10};

    /** 背景类型 → AreaType 下标（0 水面 / 1 地面 / 2 地下 / 3 城堡），即 asm:4461 的地址基址分段。 */
    public static int areaTypeIndex(Level.Background bg) {
        return switch (bg) {
            case UNDERWATER -> 0;
            case OVERWORLD -> 1;
            case UNDERGROUND -> 2;
            case CASTLE -> 3;
        };
    }

    /**
     * 通用背景色 {@code $3F00} 的 NES 索引，asm:1427 {@code BackgroundColors} + asm:1461-1470。
     *
     * <p>{@code BackgroundColorCtrl} 非零时用它当下标（4-7），否则退回 AreaType（0-3）。
     * 这就是「3-3 黑天空、5-1 蓝天」的来源，不是可随手改的风格偏好。
     */
    public static int backgroundNesIndex(Level.Background bg, int backgroundColorCtrl) {
        int idx = backgroundColorCtrl != 0 ? backgroundColorCtrl : areaTypeIndex(bg);
        return BG_COLORS[idx & 0x07];
    }

    /**
     * 按 {@code BackgroundColorCtrl} 叠加配色，asm:1436-1442 {@code GetBackgroundColor}。
     *
     * <p>整套配色先由 AreaType 选（{@code GetAreaPalette} 加载 32 字节），再按 ctrl 覆盖：
     * <ul>
     *   <li>0 / 4 —— 不动（ctrl=4 时 {@code BGColorCtrl_Addr} 取到 $00，等于不写额外 buffer）；</li>
     *   <li>5 / 6 —— 只覆盖 {@code $3F00-$3F03}（子调色板 0 的四个颜色）；</li>
     *   <li>7 —— 整表换成 {@code CastlePaletteData}（32 字节全覆）。</li>
     * </ul>
     * 前两组对应原版 {@code DaySnowPaletteData} / {@code NightSnowPaletteData}：
     * 5-1、5-2 的白色砖墙（组 0 变白），3-1、3-2 的夜间白砖。
     */
    public static int[][] applyBackgroundColorCtrl(int[][] base, int backgroundColorCtrl) {
        if (backgroundColorCtrl == 7) {
            return CASTLE;
        }
        if (backgroundColorCtrl == 5 || backgroundColorCtrl == 6) {
            int[][] t = new int[base.length][];
            for (int i = 0; i < base.length; i++) {
                t[i] = base[i].clone();
            }
            t[0] = (backgroundColorCtrl == 5 ? DAY_SNOW_GROUP0 : NIGHT_SNOW_GROUP0).clone();
            return t;
        }
        return base;
    }

    /**
     * 按「子调色板 + 颜色位」取 ARGB。
     *
     * <p>NES 硬件规定：任何子调色板的颜色 0 都显示为通用背景色
     * （{@code $3F00}，即子调色板 0 的颜色 0）。这里照硬件行为处理，
     * 否则背景会多出原版没有的杂色。
     *
     * @param table 8 组 × 4 色的调色板表（见 {@link #GROUND}）
     * @param palette 子调色板号 0..7
     * @param slot 组内颜色号 0..3
     */
    public static int color(int[][] table, int palette, int slot) {
        int p = palette & 0x07;
        int s = slot & 0x03;
        int nesIndex = (s == 0) ? table[0][0] : table[p][s];   // 颜色 0 统一走 $3F00
        return 0xFF000000 | rgb(nesIndex);
    }

    /** 直接返回某个 NES 索引的 ARGB。 */
    public static int argb(int nesIndex) {
        return 0xFF000000 | rgb(nesIndex);
    }
}
