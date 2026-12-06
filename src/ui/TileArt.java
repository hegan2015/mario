package ui;

/**
 * 手绘图块点阵：把 CHR tile 号映射成一块可辨认的 8×8 图案。
 *
 * <p><b>为什么需要这一层</b>：真实点阵在 CHR ROM 里，{@code smbdis.asm} 全文没有
 * 图块点阵（只有 tile 号映射 {@link MetatileGraphics}）。在没有合法 ROM 的前提下，
 * 原来的占位实现只能用「棋盘格 / 全色填充」填充，结果整关地面、砖块、水管、金币
 * 在画面上几乎无法区分，看起来就是一片噪声。
 *
 * <p>本类按 {@link MetatileGraphics} 各条目自带的语义注释（那些注释是原版 ROM 的
 * 原始注释的转录）把 tile 号归类，再按类别手绘规则图形：砖块画砖缝、地面画石块、
 * 水管画管身与高光、金币画椭圆。这是<b>自绘</b>，不是从 ROM 复制点阵。
 *
 * <p><b>覆盖范围</b>：四张 metatile 表（{@code Palette0_MTiles} 39 项、
 * {@code Palette1_MTiles} 46 项、{@code Palette2_MTiles} 10 项、
 * {@code Palette3_MTiles} 6 项）里出现的全部 tile 号都有专门图案，只有真正
 * 未知的 tile 才落到 {@link Family#GENERIC}。{@code scratch/CoverProbe.java}
 * 可以复核这个性质。
 *
 * <p><b>调色板约束</b>：NES 硬件只把<b>索引 0</b> 强制成通用背景色
 * （{@link NesPalette#color} 里 {@code slot == 0} 走 {@code $3F00}），索引 3 是
 * 一个正常颜色。地面/地下/城堡关的地形子调色板里 3 号位恰好都是深色
 * （{@link NesPalette#GROUND} 前四组均为 {@code $0f} 黑），所以图案用
 * 索引 3 画砖缝与描边、1/2 画主体与高光，0 留作透明。
 *
 * <p><b>为什么要知道象限</b>：一个 metatile 是 2×2 个 8×8 tile，砖缝的错位、
 * 金币的椭圆、水管的管口都要跨 tile 才画得对。{@link ChrSheet#drawMetatile}
 * 会把 0..3 传给本类（0=左上、1=左下、2=右上、3=右下）。
 */
public final class TileArt {

    private TileArt() {}

    /** 图块类别。分类依据是 {@link MetatileGraphics} 表内各条目的语义注释。 */
    private enum Family {
        /** {@code $24/$35} 空白 tile，原版用于隐藏块、被顶掉后留空的砖块、云的挖空角。 */
        BLANK,
        /** {@code $26} 天空/水/岩浆填充，管身右半的上半格等。 */
        SKY,
        /** {@code $27} 纯黑实心，城堡窗洞、入口内部。 */
        DARK,
        /** {@code $45/$47} 可打碎砖块。 */
        BRICK,
        /** {@code $b4-$b7} 地面石块；{@code $82-$85} 水下关的绿岩石块。 */
        ROCK,
        /** {@code $ab-$ae/$5d/$5e/$b0-$b3} 立体实心块（阶梯、白墙、云上关地形）。 */
        BLOCK3D,
        /** {@code $53-$56} 问号块（内含金币 / 道具）。 */
        QUESTION,
        /** {@code $57-$5a} 已被顶过的空块。 */
        EMPTY_BLOCK,
        /** {@code $a5-$a8} 金币；{@code $c2-$c5} 水下金币。 */
        COIN,
        /** {@code $60/$61/$64/$65} 纵向水管管口的左半。 */
        PIPE_RIM_L,
        /** {@code $62/$63/$66/$67} 纵向水管管口的右半。 */
        PIPE_RIM_R,
        /** {@code $68/$69} 纵向水管管身的左半。 */
        PIPE_SHAFT_L,
        /** {@code $6a} 纵向水管管身的右半。 */
        PIPE_SHAFT_R,
        /** {@code $86/$87/$8a/$8b} 横向水管管口的上排。 */
        PIPE_H_RIM_TOP,
        /** {@code $8e/$8f/$91/$92} 横向水管管口的下排。 */
        PIPE_H_RIM_BOTTOM,
        /** {@code $88/$8c} 横向水管管身的上排。 */
        PIPE_H_SHAFT_TOP,
        /** {@code $93} 横向水管管身的下排。 */
        PIPE_H_SHAFT_BOTTOM,
        /** {@code $89/$8d} 横向水管与纵向管接头处的上排。 */
        PIPE_H_JOINT_TOP,
        /** {@code $90/$94} 横向水管与纵向管接头处的下排。 */
        PIPE_H_JOINT_BOTTOM,
        /** {@code $b8/$b9} 树冠上缘。 */
        TREE_TOP,
        /** {@code $ba-$bd} 树冠下缘 / 矮树的实心部分。 */
        TREE_BOTTOM,
        /** {@code $4b-$51} 树干式平台（左缘、中段、右缘）。 */
        LEDGE,
        /** {@code $6b-$6f/$75/$76/$2c} 蘑菇平台的上缘。 */
        MUSHROOM_TOP,
        /** {@code $70-$74/$2d} 蘑菇平台的下缘与茎。 */
        MUSHROOM_BOTTOM,
        /** {@code $be/$bf} 树干。 */
        TRUNK,
        /** {@code $9d/$9e/$a9/$aa} 城堡顶部（带垛口）。 */
        CASTLE_TOP,
        /** {@code $9b/$9c} 城堡门洞上缘。 */
        CASTLE_ENTRANCE,
        /** {@code $25/$36-$38} 云与灌木的主体（同一批点阵，靠调色板区分）。 */
        FOLIAGE,
        /** {@code $39-$3c} 云的下沿：倒置半椭圆，越往下越窄。 */
        FOLIAGE_BOTTOM,
        /** {@code $41} 水面 / 岩浆顶。 */
        WATER,
        /** {@code $99} 横绳。 */
        ROPE,
        /** {@code $a2/$a3} 旗杆杆身与竖绳。 */
        POLE,
        /** {@code $3e/$3f/$5b/$5c} 绳子上的滑轮。 */
        PULLEY,
        /** {@code $c0} 桥护栏、{@code $c1} 桥面、{@code $77/$79} 库巴桥。 */
        BRIDGE,
        /** {@code $80/$81/$a0/$a1} 栅栏。 */
        FENCE,
        /** {@code $c6-$cd} 子弹炮的炮管与炮口、{@code $2a/$40} 底座。 */
        CANNON,
        /** {@code $a4/$e9-$eb} 海草。 */
        SEAPLANT,
        /** {@code $7b-$7e} 斧头（城堡关出口）。 */
        AXE,
        /** {@code $52} 绿色矮桩。 */
        STUMP,
        /** {@code $7f} 链条。 */
        CHAIN,
        /** {@code $2f/$3d} 旗杆顶球。 */
        BALL,
        /**
         * {@code $30-$34} 背景里的山。
         *
         * <p>32 关的 tilemap 里不出现这几个 tile（山是 {@link Renderer#drawBackground}
         * 单独画的装饰），这里补全只是为了「四张表里每个 tile 都有图案」这条性质成立。
         */
        MOUNTAIN,
        /** 未收录的 tile，画通用带边框方块。 */
        GENERIC,
    }

    /** 按 tile 号归类。范围全部出自 {@link MetatileGraphics} 的四张表。 */
    private static Family familyOf(int tile) {
        return switch (tile) {
            // ── 空白与背景 ────────────────────────────────────────────
            case 0x24 -> Family.BLANK;
            // $35 只出现在 cloud left / bush left 的右下格，是云与灌木左下角的
            // 实心像素，不是空白；归进植被族才能让云的左端有形状。
            case 0x35 -> Family.FOLIAGE;
            case 0x26 -> Family.SKY;
            case 0x27 -> Family.DARK;

            // ── 砖 / 石块 / 方块 ──────────────────────────────────────
            case 0x45, 0x47 -> Family.BRICK;
            case 0xb4, 0xb5, 0xb6, 0xb7 -> Family.ROCK;      // cracked rock terrain
            case 0x82, 0x83, 0x84, 0x85 -> Family.ROCK;      // water level green rock
            case 0xab, 0xac, 0xad, 0xae,
                 0x5d, 0x5e -> Family.BLOCK3D;               // 3-d block / white wall
            case 0xb0, 0xb1, 0xb2, 0xb3 -> Family.BLOCK3D;   // cloud level terrain
            case 0x53, 0x54, 0x55, 0x56 -> Family.QUESTION;  // question block
            case 0x57, 0x58, 0x59, 0x5a -> Family.EMPTY_BLOCK;
            case 0xa5, 0xa6, 0xa7, 0xa8,
                 0xc2, 0xc3, 0xc4, 0xc5 -> Family.COIN;      // coin / underwater coin

            // ── 纵向水管 ──────────────────────────────────────────────
            case 0x60, 0x61, 0x64, 0x65 -> Family.PIPE_RIM_L;
            case 0x62, 0x63, 0x66, 0x67 -> Family.PIPE_RIM_R;
            case 0x68, 0x69 -> Family.PIPE_SHAFT_L;
            case 0x6a -> Family.PIPE_SHAFT_R;

            // ── 横向水管（水下关、1-2 的侧向管道）─────────────────────
            case 0x86, 0x87, 0x8a, 0x8b -> Family.PIPE_H_RIM_TOP;
            case 0x8e, 0x8f, 0x91, 0x92 -> Family.PIPE_H_RIM_BOTTOM;
            case 0x88, 0x8c -> Family.PIPE_H_SHAFT_TOP;
            case 0x93 -> Family.PIPE_H_SHAFT_BOTTOM;
            case 0x89, 0x8d -> Family.PIPE_H_JOINT_TOP;
            case 0x90, 0x94 -> Family.PIPE_H_JOINT_BOTTOM;

            // ── 树 / 蘑菇平台 / 树干 ──────────────────────────────────
            case 0xb8, 0xb9 -> Family.TREE_TOP;
            case 0xba, 0xbb, 0xbc, 0xbd -> Family.TREE_BOTTOM;
            case 0x4b, 0x4c, 0x4d, 0x4e, 0x4f, 0x50, 0x51 -> Family.LEDGE;
            case 0x6b, 0x6c, 0x6d, 0x6e, 0x6f,
                 0x75, 0x76, 0x2c -> Family.MUSHROOM_TOP;
            case 0x70, 0x71, 0x72, 0x73, 0x74, 0x2d -> Family.MUSHROOM_BOTTOM;
            case 0xbe, 0xbf -> Family.TRUNK;

            // ── 城堡 ──────────────────────────────────────────────────
            case 0x9d, 0x9e, 0xa9, 0xaa -> Family.CASTLE_TOP;
            case 0x9b, 0x9c -> Family.CASTLE_ENTRANCE;

            // ── 云 / 灌木 / 水 / 绳 / 滑轮 ────────────────────────────
            case 0x25, 0x36, 0x37, 0x38 -> Family.FOLIAGE;
            case 0x39, 0x3a, 0x3b, 0x3c -> Family.FOLIAGE_BOTTOM;
            case 0x41 -> Family.WATER;
            case 0x99 -> Family.ROPE;
            case 0xa2, 0xa3 -> Family.POLE;
            case 0x3e, 0x3f, 0x5b, 0x5c -> Family.PULLEY;

            // ── 桥 / 栅栏 / 炮 / 海草 ─────────────────────────────────
            case 0xc0, 0xc1, 0x77, 0x79 -> Family.BRIDGE;
            case 0x80, 0x81, 0xa0, 0xa1 -> Family.FENCE;
            case 0x2a, 0x40,
                 0xc6, 0xc7, 0xc8, 0xc9,
                 0xca, 0xcb, 0xcc, 0xcd -> Family.CANNON;
            case 0xa4, 0xe9, 0xea, 0xeb -> Family.SEAPLANT;

            // ── 斧头 / 绿桩 / 链条 / 旗杆顶球 ─────────────────────────
            case 0x7b, 0x7c, 0x7d, 0x7e -> Family.AXE;
            case 0x52 -> Family.STUMP;
            case 0x7f -> Family.CHAIN;
            case 0x2f, 0x3d -> Family.BALL;
            case 0x30, 0x31, 0x32, 0x33, 0x34 -> Family.MOUNTAIN;

            default -> Family.GENERIC;
        };
    }

    /** 该 tile 是否有专门手绘的图案（否则走通用方块）。 */
    public static boolean hasArt(int tile) {
        return familyOf(tile) != Family.GENERIC;
    }

    /**
     * 取一个 tile 的点阵，64 个调色板索引，行优先。
     *
     * @param tile CHR tile 号
     * @param quad 该 tile 在 metatile 里的位置：0=左上 1=左下 2=右上 3=右下
     */
    public static int[] pattern(int tile, int quad) {
        int[] out = new int[ChrSheet.TILE_SIZE * ChrSheet.TILE_SIZE];
        Family f = familyOf(tile);
        for (int y = 0; y < ChrSheet.TILE_SIZE; y++) {
            for (int x = 0; x < ChrSheet.TILE_SIZE; x++) {
                // 折算成 16×16 metatile 内的大坐标，跨 tile 的图案才能对齐
                int gx = ((quad & 2) != 0 ? 8 : 0) + x;
                int gy = ((quad & 1) != 0 ? 8 : 0) + y;
                out[y * ChrSheet.TILE_SIZE + x] = shade(f, tile, gx, gy);
            }
        }
        return out;
    }

    /** 叶簇 / 菌盖的错位条纹纹理：每隔 4 行一道亮纹，横向斜着错开。 */
    private static int leaf(int gx, int gy) {
        return (gy + gx / 3) % 4 == 0 ? 2 : 1;
    }

    // ---------------------------------------------------------------- 云 / 灌木
    //
    // 云和灌木在 ROM 里就是同一批 tile（$25、$35-$3c），只靠调色板组分开：
    //   Palette2 组 = 白云（索引 1 白、2 浅蓝），Palette0 组 = 绿灌木（1 绿、2 深绿）。
    // 所以形状只能写一份。一朵云占 3×2 个 metatile，实心区落在云内的
    // x 8..39、y 0..23；灌木用的就是它的上半（y 0..15），下半正好落在草地里。

    /** tile 在整朵云里的横向偏移。gx 已含象限的 +8，这里只补 metatile 的起点。 */
    private static int foliageOriginX(int tile) {
        return switch (tile) {
            case 0x35, 0x39 -> 0;      // 左格
            case 0x38, 0x3c -> 32;     // 右格
            default -> 16;             // $25/$36/$37/$3a/$3b 都在中格
        };
    }

    /** tile 在整朵云里的纵向偏移：云底那一行（$39-$3c）落在 metatile 上半，要补 16。 */
    private static int foliageOriginY(int tile) {
        return switch (tile) {
            case 0x39, 0x3a, 0x3b, 0x3c -> 16;
            default -> 0;
        };
    }

    /**
     * 云 / 灌木的逐行左右边界：{@code CLOUD_ROWS[y] = {lo, hi}}，坐标是整朵云内的像素坐标
     * （0..47 × 0..23）。这张表<b>就是</b>最终剪影，不再由椭圆并集间接算出来。
     *
     * <p>这张表<b>只能</b>在掩码给的窗口里画：{@code y0..7} 只有 {@code x16..31}、
     * {@code y8..23} 才放开到 {@code x8..39}。所以 {@code y7 → y8} 是整朵云唯一的
     * 「放开」关节点——上面 8 行再怎么张也顶到 16 像素宽为止，下面才可能到 31 像素。
     *
     * <p>三团鼓包靠宽度节奏读出来，不画任何分界线：
     * <pre>
     *   y0..6  中团张开 6 → 15
     *   y7     收口到 12   ← 中团下沿的凹口
     *   y8..13 掩码放开后往两边张 17 → 27
     *   y14..15 右团先收
     *   y16..19 底座斜裙摆张开到最宽 31
     *   y20..23 圆收
     * </pre>
     *
     * <p>不碰掩码边界：{@code y0..7} 最宽只到 {@code x17..30}、下面最宽 {@code x9..38}，
     * 各留 1 像素。顶到边界的话，那几行会有一段不是由剪影收边、而是被掩码硬切成直线的侧壁。
     */
    private static final int[][] CLOUD_ROWS = {
        {21, 26}, {20, 28}, {18, 29}, {17, 30},              // y0..3   中团张开
        {17, 30}, {18, 30}, {18, 29}, {18, 29},              // y4..7   顶窗口只剩 16 宽，缓收
        {16, 32}, {15, 34}, {14, 35}, {13, 36},              // y8..11  掩码放开，两侧往外张
        {12, 37}, {11, 38}, {10, 38}, {9, 38},               // y12..15 张到最宽 30（肩部 3 行）
        {10, 37}, {11, 36}, {12, 35}, {13, 34},              // y16..19 逐行收 1
        {14, 33}, {15, 32}, {17, 30}, {19, 28},              // y20..23 底边圆收
    };

    /**
     * 预计算的下方阴影掩码：{@code CLOUD_SHADE[y][x]} 为 true 的像素取浅蓝（索引 2）。
     *
     * <p>不写死「最后两行是阴影」的横带：横带在底边收口以后会在左右两角留下
     * 一条比剪影还宽的黑蓝块。这里对每一列量出最下方那一行 {@code bot}，
     * 把 {@code bot-1..bot} 都算阴影，阴影于是沿着底边轮廓走——中间平、两侧斜。
     *
     * <p>只压两行：早先压三行，在底边收得快的地方整个底边连着三行都是浅蓝，
     * 云的白色主体被挤成一小块，读起来像顶盖在蓝底座上的一坨，不像云。
     */
    private static final boolean[][] CLOUD_SHADE = buildCloudShade();

    private static boolean[][] buildCloudShade() {
        boolean[][] m = new boolean[CLOUD_ROWS.length][48];
        for (int x = 0; x < 48; x++) {
            int bot = -1;
            for (int y = 0; y < CLOUD_ROWS.length; y++) {
                if (cloudSolid(x, y)) {
                    bot = y;
                }
            }
            if (bot < 0) {
                continue;
            }
            for (int y = bot - 1; y <= bot; y++) {
                if (y >= 0 && cloudSolid(x, y)) {
                    m[y][x] = true;
                }
            }
        }
        return m;
    }

    /**
     * 云 / 灌木的实心判定：落在该行的左右边界内，且不在 tile 掩码外。
     *
     * <p>掩码外（y0..7 的 x16..31 以外、y8..23 的 x8..39 以外、y24 及以下）一律算云外：
     * 那里没有 tile 可画，若还判成实心，贴边那一列就判不出轮廓，云的侧边会豁口子。
     */
    private static boolean cloudSolid(int x, int y) {
        if (y < 0 || y > 23) {
            return false;                      // 云只占 y0..23，再往下不是云的延续
        }
        if (y < 8 ? (x < 16 || x > 31) : (x < 8 || x > 39)) {
            return false;
        }
        int[] row = CLOUD_ROWS[y];
        return x >= row[0] && x <= row[1];
    }

    /**
     * 云 / 灌木一个像素：外面透明，轮廓描黑，内部主体色，靠底边两行压浅蓝阴影。
     *
     * <p>描边只认「四邻里有一个在云外」。云是一整团白，所以不画内部的分界线——
     * 画上反而像切开的馒头。云的层次全靠剪影和底部阴影：上下收口、左右不贴掩码边界、
     * 鼓包之间有凹口。
     *
     * <p>阴影查 {@link #CLOUD_SHADE}，跟着底边轮廓走，不是一条横贯整宽的带子。
     */
    private static int cloudPixel(int tile, int gx, int gy) {
        int x = foliageOriginX(tile) + gx;
        int y = foliageOriginY(tile) + gy;
        if (!cloudSolid(x, y)) {
            return 0;
        }
        if (!cloudSolid(x - 1, y) || !cloudSolid(x + 1, y)
                || !cloudSolid(x, y - 1) || !cloudSolid(x, y + 1)) {
            return 3;                             // 外轮廓
        }
        return CLOUD_SHADE[y][x] ? 2 : 1;
    }

    // ------------------------------------------------------------------- 树冠
    //
    // 树冠只有一列 metatile 宽（$b8-$bd 走 Palette0 绿色组），按 tile 号分三段：
    //   $b8/$b9 = 上缘（圆顶）    $ba/$bb = 中段（叶冠）    $bc/$bd = 下部（收口 + 树干）
    // 高树的第二格是 [$ba,$bc,$bb,$bd]、矮树是 [$b8,$bc,$b9,$bd]，所以 $bc/$bd
    // 在两种树里都落在最底部，可以稳定地当「树干」画。

    /** 0=上缘 1=中段 2=下部。 */
    private static int treeBand(int tile) {
        if (tile == 0xb8 || tile == 0xb9) {
            return 0;
        }
        if (tile == 0xba || tile == 0xbb) {
            return 1;
        }
        return 2;
    }

    /**
     * 整棵树的逐行左右边界：{@code TREE_ROWS[y] = {lo, hi}}，坐标是整棵树内的像素坐标
     * （0..15 × 0..23），三段各占 8 行：{@code y0..7} 上缘、{@code y8..15} 中段、
     * {@code y16..23} 下部 + 树干。
     *
     * <p>为什么整棵树只写一张表、而不是每段各写一份（早先是三份）：矮树把上缘和下段
     * 直接拼在一起，高树在上缘和中段之间再插一次中段，三份各自的收口逻辑互不通气，
     * 拼出来的接缝只能靠「段边一律当实心」糊过去。一张表就没有接缝可言。
     *
     * <p><b>中段第 0 行和第 7 行必须等宽</b>：中段这个 tile 在高树里连着画两遍，
     * 画第二遍时纸面上紧挨着的是第 7 行的像素、往下却是第 0 行，两行不一样宽的话
     * 接缝上会凭空多出一道横向台阶。
     *
     * <p>早先中段的设计在每行宽度的 1/3、2/3 处各画一条深色竖线当「叶瓣分界」，
     * 中段一重复，整棵树就成了四条从头贯到尾的竖条纹——16 像素宽的树冠读起来
     * 是根带条纹的绿柱子，不像树。现在<strong>不画任何纵向分界线</strong>：
     * 树冠的层次交给剪影和底边的深色阴影，树干靠本色区分。
     *
     * <p>剪影的形状是「一个圆顶球 + 一根细树干」，中间<b>不再收腰</b>：早先每 8 行
     * 收一次腰（{@code x2..13}），而中段这个 tile 在高树里连画两遍，于是树上出现
     * 两道一模一样的深腰，读起来是三个叠起来的球，不是一棵树。现在中段只在两侧
     * 各缩 1 像素，当叶缘的毛边，宽度节奏是单调往外张再单调收回。
     *
     * <p>最后三行收到 {@code x5..10}（6 宽）是<b>必须</b>的：树下面是 {@code $4e}
     * 树干 metatile，那里就是 6 宽（见 {@code TRUNK}）。早先这里收到 6 宽又裂开成
     * {@code x4..11} 当「根部外张」，而 {@code $4e} 画的是一条 16 宽的实心木板，
     * 于是树的下半截突然粗了一倍多——一棵树长在了一块木板戳上。
     */
    private static final int[][] TREE_ROWS = {
        {6, 9}, {5, 10}, {4, 11}, {3, 12},                   // y0..3   圆顶收出 4 宽的顶尖
        {2, 13}, {1, 14}, {0, 15}, {0, 15},                  // y4..7   张开到整宽
        {0, 15}, {0, 15}, {1, 14}, {1, 14},                  // y8..11  中段：两侧各缩 1 像素的叶缘
        {0, 15}, {0, 15}, {0, 15}, {0, 15},                  // y12..15 回到整宽（y15 必须等于 y8）
        {0, 15}, {1, 14}, {2, 13}, {3, 12},                  // y16..19 叶冠下沿往树干收
        {4, 11},                                             // y20
        {5, 10}, {5, 10}, {5, 10},                           // y21..23 树干 6 宽，与 $4e 的 6 宽对齐
    };

    /** 树干从这一行（树内坐标）开始，整段用深色画，和叶冠分开。 */
    private static final int TREE_TRUNK_FROM = 21;

    /**
     * 预计算的底边阴影掩码：{@code TREE_SHADE[y][x]} 为 true 的像素取深绿（索引 2）。
     *
     * <p>和云同理，沿最下方那一行往上数两行，阴影就跟着叶冠底边和树干的轮廓走；
     * 写成固定几行的话，叶冠收口成树干那几行会横着切一道直线。
     */
    private static final boolean[][] TREE_SHADE = buildTreeShade();

    private static boolean[][] buildTreeShade() {
        boolean[][] m = new boolean[TREE_ROWS.length][16];
        for (int x = 0; x < 16; x++) {
            int bot = -1;
            for (int y = 0; y < TREE_ROWS.length; y++) {
                if (treeSolid(x, y)) {
                    bot = y;
                }
            }
            if (bot < 0) {
                continue;
            }
            for (int y = bot - 2; y <= bot; y++) {
                if (y >= 0 && treeSolid(x, y)) {
                    m[y][x] = true;
                }
            }
        }
        return m;
    }

    /** 树内坐标 {@code (gx, y)} 是否实心；越界一律算「外面」，贴边那列才描得出轮廓。 */
    private static boolean treeSolid(int gx, int y) {
        if (gx < 0 || gx > 15 || y < 0 || y >= TREE_ROWS.length) {
            return false;
        }
        int[] r = TREE_ROWS[y];
        return gx >= r[0] && gx <= r[1];
    }

    /**
     * 树一个像素。
     *
     * <p>$b8/$b9 落在 metatile 上半格（gy 0..7）、$bc/$bd 落在下半格（gy 8..15），
     * 所以先折成 0..7 的段内行号，再加段号 × 8 换算成整棵树内的行号——直接用 gy
     * 的话，下半格的收口几行永远命中不到。
     *
     * <p>上下方向只在段内判（{@code localY 0/7} 不判）：中段这个 tile 在高树里
     * 连画两遍，第二遍的上一行在表里是第 7 行、在画面上下方却是第 0 行，
     * 跨段去查表会让接缝凭空裂出一道横线。
     */
    private static int treePixel(int tile, int gx, int gy) {
        int localY = gy & 7;
        int y = treeBand(tile) * 8 + localY;
        if (!treeSolid(gx, y)) {
            return 0;
        }
        boolean up = localY > 0 && !treeSolid(gx, y - 1);
        boolean down = localY < 7 && !treeSolid(gx, y + 1);
        if (up || down || !treeSolid(gx - 1, y) || !treeSolid(gx + 1, y)) {
            return 3;                              // 外轮廓
        }
        if (y >= TREE_TRUNK_FROM) {
            return 2;                              // 树干与根用深绿，和叶冠分开
        }
        // 叶冠内部：每 8 行一道斜纹当叶簇，不画纵向分界线（中段 tile 会重复，
        // 竖线一重复就成了从头贯到尾的条纹柱）。斜纹用 gx/3 错位，读起来是叶簇
        // 而不是横向的梯子；密度再高就会糊成花纹布。
        return TREE_SHADE[y][gx] ? 2 : ((y + gx / 3) % 8 == 0 ? 2 : 1);
    }

    /** 单个像素的调色板索引。gx/gy 是 16×16 metatile 内的坐标。 */
    private static int shade(Family f, int tile, int gx, int gy) {
        return switch (f) {
            case BLANK, SKY -> 0;

            case DARK -> 1;

            // 砖缝：每 4 行一道横缝，竖缝隔层错位（奇数层在 x%8==3，偶数层在 x%8==7）
            case BRICK -> {
                if (gy % 4 == 0) {
                    yield 3;
                }
                boolean oddLayer = (gy / 4) % 2 == 1;
                int vMortar = oddLayer ? 3 : 7;
                if (gx % 8 == vMortar) {
                    yield 3;
                }
                yield gy % 4 == 1 ? 1 : 2;
            }

            // 地面石块：8px 网格的砖缝（索引 3 = 深色缝），块内左上打亮，其余为主体色
            case ROCK -> {
                if (gy % 8 == 0 || gx % 8 == 7) {
                    yield 3;
                }
                yield (gy % 8 == 1 || gx % 8 == 1) ? 1 : 2;
            }

            // 立体实心块：整块一个 16×16，四周深色描边；上/左一条高光形成斜面
            case BLOCK3D -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 3;                     // 描边
                }
                yield (gy <= 1 || gx <= 1) ? 1 : 2;
            }

            // 问号块：外框 + 左上高光 + 中间一个「?」（用索引 3 的深色挖出笔画；
            // 这里不能写 0：0 是透明，会在块中央透出天空）
            case QUESTION -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 3;
                }
                if (gy == 1 || gx == 1) {
                    yield 2;
                }
                boolean hook =
                        (gy == 4 && gx >= 6 && gx <= 9)
                        || ((gy == 5 || gy == 6) && (gx == 9 || gx == 10))
                        || (gy == 7 && gx >= 7 && gx <= 9)
                        || ((gy == 8 || gy == 9) && gx == 7)
                        || (gy == 11 && gx == 7);
                yield hook ? 3 : 1;      // 「?」用调色板里的黑，不能写 0（0 是透明，会透出天空）
            }

            // 用过的问号块：外框 + 一道十字凹槽，和问号块在画面上能分开
            case EMPTY_BLOCK -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 3;
                }
                boolean notch = ((gy == 5 || gy == 6) && gx >= 4 && gx <= 11)
                        || (gx == 7 && gy >= 5 && gy <= 10);
                yield notch ? 3 : 1;
            }

            // 金币：16×16 内的椭圆，中间留一道竖向暗槽
            case COIN -> {
                double dx = (gx - 7.5) / 5.0;
                double dy = (gy - 7.5) / 7.0;
                if (dx * dx + dy * dy > 1.0) {
                    yield 0;
                }
                yield Math.abs(gx - 7.5) < 1.5 ? 2 : 1;
            }

            // 纵向管口左半：上 3 行是管口的粗边，gy==3 是分界；管身从 gx=2 起，
            // gx 0/1 在分界以下让出背景（管口比管身宽 2px）。
            case PIPE_RIM_L -> {
                if (gy == 3) {
                    yield 3;                     // 管口与管身的分界
                }
                if (gx <= 1) {
                    yield gy < 3 ? 3 : 0;         // 粗边外沿 / 管身左侧让位
                }
                if (gy >= 4 && gx == 2) {
                    yield 3;                     // 管身左描边
                }
                if (gx >= 3 && gx <= 5) {
                    yield 2;                     // 竖向高光
                }
                yield 1;
            }

            // 纵向管口右半：整个图案左右镜像
            case PIPE_RIM_R -> {
                if (gy == 3) {
                    yield 3;
                }
                if (gx >= 14) {
                    yield gy < 3 ? 3 : 0;
                }
                if (gy >= 4 && gx == 13) {
                    yield 3;
                }
                if (gx >= 10 && gx <= 12) {
                    yield 2;
                }
                yield 1;
            }

            case PIPE_SHAFT_L -> {
                if (gx <= 1) {
                    yield 0;
                }
                if (gx == 2) {
                    yield 3;
                }
                if (gx >= 3 && gx <= 5) {
                    yield 2;
                }
                yield 1;
            }

            case PIPE_SHAFT_R -> {
                if (gx >= 14) {
                    yield 0;
                }
                if (gx == 13) {
                    yield 3;
                }
                if (gx >= 10 && gx <= 12) {
                    yield 2;
                }
                yield 1;
            }

            // 横向管口上排：顶部 3 行是粗边，左右端面描边，下面用水平条纹表现环形纹
            case PIPE_H_RIM_TOP -> {
                if (gy == 0 || gx == 0 || gx == 15) {
                    yield 3;
                }
                if (gy <= 2) {
                    yield 2;
                }
                if (gy == 3) {
                    yield 3;
                }
                yield gy % 4 == 0 ? 2 : 1;
            }

            // 横向管口下排：上下镜像
            case PIPE_H_RIM_BOTTOM -> {
                if (gy == 15 || gx == 0 || gx == 15) {
                    yield 3;
                }
                if (gy >= 13) {
                    yield 2;
                }
                if (gy == 12) {
                    yield 3;
                }
                yield gy % 4 == 0 ? 2 : 1;
            }

            // 横向管身上排：管身比管口窄，上 4 行让出背景；左右与相邻 metatile
            // 连续，不能描边（否则管道每 16px 冒出一道竖线）
            case PIPE_H_SHAFT_TOP -> {
                if (gy < 4) {
                    yield 0;
                }
                if (gy == 4) {
                    yield 3;
                }
                if (gy <= 6) {
                    yield 2;
                }
                yield 1;
            }

            // 横向管身下排：镜像
            case PIPE_H_SHAFT_BOTTOM -> {
                if (gy > 11) {
                    yield 0;
                }
                if (gy == 11) {
                    yield 3;
                }
                if (gy >= 9) {
                    yield 2;
                }
                yield 1;
            }

            // 横纵管接头：换成竖向条纹，和管口的水平条纹区分开
            case PIPE_H_JOINT_TOP -> {
                if (gy == 0 || gx == 15) {
                    yield 3;
                }
                if (gy <= 2) {
                    yield 2;
                }
                if (gy == 3) {
                    yield 3;
                }
                yield gx % 4 == 0 ? 2 : 1;
            }

            case PIPE_H_JOINT_BOTTOM -> {
                if (gy == 15 || gx == 15) {
                    yield 3;
                }
                if (gy >= 13) {
                    yield 2;
                }
                if (gy == 12) {
                    yield 3;
                }
                yield gx % 4 == 0 ? 2 : 1;
            }

            // 树冠：$b8/$b9 顶上两团叶球，$ba/$bb 中段整宽，$bc/$bd 收圆角
            case TREE_TOP, TREE_BOTTOM -> treePixel(tile, gx, gy);

            // 树干平台：左/右端由 tile 号决定要不要描边；上半主体色、下半亮色
            case LEDGE -> {
                boolean leftEnd = tile == 0x4b || tile == 0x4c;
                boolean rightEnd = tile == 0x50 || tile == 0x51;
                if (gy == 0) {
                    yield 3;
                }
                if (leftEnd && gx <= 1) {
                    yield 3;
                }
                if (rightEnd && gx >= 14) {
                    yield 3;
                }
                yield gy >= 9 ? 2 : 1;
            }

            // 蘑菇平台上缘：同样用半椭圆（$6b-$6f/$75/$76 都在 metatile 上半格）
            case MUSHROOM_TOP -> {
                double dx = (gx - 7.5) / 8.0;
                double dy = (gy - 16.0) / 14.0;
                yield dx * dx + dy * dy > 1.0 ? 0 : leaf(gx, gy);
            }

            // 蘑菇平台下缘：帽檐两侧收进，底边压深色
            case MUSHROOM_BOTTOM -> {
                if (gy >= 13 && (gx <= 2 || gx >= 13)) {
                    yield 0;
                }
                if (gy == 15) {
                    yield 3;
                }
                yield leaf(gx, gy);
            }

            // 树干（$4e）：一根 6 像素宽的柱子，落在 x5..10，两侧真透明。
            //
            // 这个 tile 是整棵树的「树干那几格」——高树和矮树的 metatile 第 3 行都是 $4e
            // （矮树第 2、3 行都是）。早先这里画成整 16 像素宽、不透明的木板，于是树冠
            // 下面接的不是树干而是一块和树冠一样粗的板子。宽度和描边位置要跟
            // TREE_ROWS 的最后三行（x5..10）严格对齐，树的上下半截才是同一根柱子。
            case TRUNK -> {
                if (gx < 5 || gx > 10) {
                    yield 0;                       // 树干两侧是天空
                }
                if (gx == 5 || gx == 10) {
                    yield 3;                       // 左右描边
                }
                // 木纹：每 4 行一道，在中间两个内部像素之间交替，不贴到两侧描边
                if (gy % 4 == 2 && gx == ((gy / 4) % 2 == 0 ? 7 : 8)) {
                    yield 3;
                }
                yield 2;
            }

            // 城堡顶部：上 4 行是垛口（隔 4px 一个缺口），下面接墙
            case CASTLE_TOP -> {
                if (gy < 4) {
                    yield (gx % 8) < 4 ? 1 : 0;
                }
                if (gy == 4) {
                    yield 3;
                }
                // $a9/$aa 是带砖纹的版本，砖缝让它在画面上和 $9d/$9e 分得开
                if (tile == 0xa9 || tile == 0xaa) {
                    if (gy % 4 == 0) {
                        yield 3;
                    }
                    yield gy % 4 == 1 ? 2 : 1;
                }
                yield 1;
            }

            // 城堡门洞上缘：中间一个半圆拱挖空，两侧是砖墙
            case CASTLE_ENTRANCE -> {
                double dx = gx - 7.5;
                double dy = gy - 8.0;
                yield dx * dx + dy * dy <= 56.0 ? 1 : 3;   // 拱内纯黑，拱外砖墙
            }

            // 云与灌木：$25/$35-$38 是主干那两格，$39-$3c 是云底那两格
            case FOLIAGE, FOLIAGE_BOTTOM -> cloudPixel(tile, gx, gy);

            // 水面 / 岩浆顶：顶上一道深色，下面三层波浪高光
            case WATER -> {
                if (gy == 0) {
                    yield 3;
                }
                yield gy <= 3 ? 2 : 1;
            }

            // 横绳：正中一根 2px 粗的绳
            case ROPE -> (gy == 3 || gy == 4) ? 1 : 0;

            // 旗杆杆身 / 竖绳：正中一根 2px 宽的杆
            case POLE -> (gx == 7 || gx == 8) ? 1 : 0;

            // 滑轮：$3e/$3f 画在右半格，$5b/$5c 画在左半格，圆心跟着半边定
            case PULLEY -> {
                double cx = (tile == 0x3e || tile == 0x3f) ? 11.5 : 3.5;
                double dx = gx - cx;
                double dy = gy - 7.5;
                double r = dx * dx + dy * dy;
                if (r > 42.25) {
                    yield 0;                     // 半径 6.5 之外是背景
                }
                yield r > 16.0 ? 1 : 3;          // 轮圈 / 轮心
            }

            // 桥：$c0 是护栏（竖栏杆），其余是桥面（上亮下深）
            case BRIDGE -> {
                if (tile == 0xc0) {
                    yield gx % 4 == 1 ? 1 : 0;
                }
                if (gy >= 12) {
                    yield 3;
                }
                yield gy <= 2 ? 2 : 1;
            }

            // 栅栏：立柱 + 上下两道横杆，中间镂空
            case FENCE -> {
                if (gx % 4 == 0) {
                    yield 1;
                }
                yield (gy == 3 || gy == 11) ? 2 : 0;
            }

            // 子弹炮：$2a/$40 是底座，$ca-$cd 是炮口，$c6-$c9 是炮管
            case CANNON -> {
                if (tile == 0x2a || tile == 0x40) {
                    if (gy >= 12) {
                        yield 3;
                    }
                    yield gy >= 8 ? 2 : 1;
                }
                if (gy == 0 || gy == 15) {
                    yield 3;                     // 炮身上下描边
                }
                if (gy <= 2) {
                    yield 2;                     // 顶部高光
                }
                yield gx % 6 == 0 ? 3 : 1;       // 炮管分段竖纹
            }

            // 海草：一根左右摆动的水草，根部压深色
            case SEAPLANT -> {
                if (gy == 15) {
                    yield 3;
                }
                double swing = Math.sin((gy + gx) * 0.5) * 1.5;
                yield Math.abs(gx - 7.5 + swing) > 3.5 ? 0 : leaf(gx, gy);
            }

            // 斧头：左边木柄，右边半圆斧刃
            case AXE -> {
                if (gx <= 6) {
                    yield (gy >= 7 && gy <= 9) ? 1 : 0;
                }
                double dx = gx - 6.0;
                double dy = gy - 8.0;
                yield dx * dx + dy * dy <= 36.0 ? 2 : 0;
            }

            // 绿色矮桩：稀疏的横向木纹，两侧描边
            case STUMP -> {
                if (gx <= 1 || gx >= 14) {
                    yield 3;
                }
                yield (gy == 0 || gy == 7 || gy == 15) ? 3 : 1;
            }

            // 链条：一串竖向环
            case CHAIN -> (gx >= 5 && gx <= 10 && gy % 6 < 4) ? 1 : 0;

            // 旗杆顶球：球心在 (7.5, 11.5)、半径 4.5 的圆
            case BALL -> {
                double dx = gx - 7.5;
                double dy = gy - 11.5;
                yield dx * dx + dy * dy <= 20.25 ? 1 : 0;
            }

            // 背景里的山：斜坡向内的实心区域，斜边压一道亮色。
            // 同一个 $30 会同时出现在 metatile 的左下格与右上格，所以斜坡必须用
            // 对角线（gy + gx）切，用 gy - gx 会让右上格整片落空。
            case MOUNTAIN -> {
                int d = switch (tile) {
                    case 0x33 -> gy - gx;            // 山的右坡：右下三角
                    case 0x34 -> 1;                  // 山脚：整块实心
                    default -> gy + gx - 16;         // $30/$31/$32：左下三角
                };
                yield d > 0 ? (d == 1 ? 2 : 1) : 0;
            }

            // 通用方块：带边框，并按 tile 号在不同位置打一个缺口，保证不同 tile 可区分
            case GENERIC -> {
                if (gy == 0 || gx == 0 || gy == 15 || gx == 15) {
                    yield 2;
                }
                int mx = 2 + (tile & 3) * 3;
                int my = 2 + ((tile >> 2) & 3) * 3;
                yield (gx / 2 == mx / 2 && gy / 2 == my / 2) ? 3 : 1;
            }
        };
    }
}
