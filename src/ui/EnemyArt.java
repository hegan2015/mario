package ui;

/**
 * 敌人精灵的点阵查表：Goomba / Koopa 的行走帧、扁帧、壳帧。
 *
 * <h2>为什么单独一个类，而不是并进 {@link SpriteArt}</h2>
 * {@code SpriteArt} 是按「CHR 图块号」组织的——玩家精灵由 {@code PlayerGraphicsTable}
 * 拆成 8×8 图块，渲染层只问「这个图块号长什么样」。敌人这边暂时没有对应的
 * 图块号表可用（{@code smbdis.asm} 只有对象号与行为，没有各敌人的 tile 编排），
 * 所以这里退一步，按「整只 16×N 的画面」组织。
 *
 * <h2>点阵是自绘占位，不是 ROM 提取</h2>
 * 真实敌人点阵在 CHR ROM 里，仓库不含任何版权像素。这里的图案是按经典轮廓
 * 手绘的占位图，字符直接写<b>精灵子调色板的颜色位</b>：
 * <ul>
 *   <li>{@code .} = 0 透明</li>
 *   <li>{@code 1} = 1 号位（地面关子调色板 5 的 {@code $1a} 绿）</li>
 *   <li>{@code 2} = 2 号位（{@code $30} 白）</li>
 *   <li>{@code 3} = 3 号位（{@code $27} 棕）</li>
 * </ul>
 *
 * <h2>坐标约定</h2>
 * 每只精灵的<b>左上角</b>画在 {@code (x, y)}，其中 {@code y} 是敌人判定盒顶边
 * （{@link model.Enemy#y()} 的语义，见 {@code Goomba.footPy = y + BOX_H}）。
 * 因此 Goomba（盒 16×16）画 16×16，行走中的 Koopa（盒 16×24）画 16×24，
 * 缩壳后的 Koopa（盒 16×16）画 16×16。尺寸必须与判定盒一致，否则玩家会觉得
 * 「明明没碰到却死了」。
 */
public final class EnemyArt {

    private EnemyArt() {}

    /** 所有敌人精灵的宽度（像素）：与原版敌人都是两格宽一致。 */
    public static final int W = 16;

    /** Goomba 高度：判定盒 {@code Goomba.BOX_H} = 16。 */
    public static final int GOOMBA_H = 16;

    /** 被踩扁的 Goomba 高度：原版扁帧只占下半身。 */
    public static final int GOOMBA_FLAT_H = 8;

    /** 行走中 Koopa 高度：判定盒 {@code Koopa.BOX_H} = 24（含头）。 */
    public static final int KOOPA_H = 24;

    /** 缩壳后 Koopa 高度：判定盒 {@code Koopa.SHELL_H} = 16。 */
    public static final int SHELL_H = 16;

    /** 铁头（Buzzy Beetle）站立高度，与判定盒 {@code Koopa.BUZZY_BOX_H} 一致。 */
    public static final int BUZZY_H = 16;

    /** 岩浆泡（Podoboo）高度，与判定盒 {@code Podoboo.BOX_H} 一致。 */
    public static final int PODOBOO_H = 16;

    /**
     * 敌人使用的精灵子调色板号。依据 {@link NesPalette#GROUND}：
     *
     * <ul>
     *   <li>子调色板 5 = {@code $0f,$1a,$30,$27}（黑/绿/白/棕）——绿壳 Koopa 用它。</li>
     *   <li>子调色板 6 = {@code $0f,$16,$30,$27}（黑/红/白/棕）——Goomba 用它。
     *       原版 Goomba 走子调色板 4（{@code $0f,$16,$27,$18}，红/橙棕），但那一组没有白色，
     *       画不出眼白；第 6 组同属红系且带白，眼睛才有「白眼球 + 深色瞳孔」的层次。
     *       同一子调色板被多个精灵共用是合法的（火焰 Mario 也用第 6 组）。</li>
     * </ul>
     */
    public static final int KOOPA_PALETTE = 5;
    public static final int GOOMBA_PALETTE = 6;

    /**
     * 红龟用子调色板 6（{@code $0f,$16,$30,$27} = 黑/红/白/棕）：
     * 同一套龟点阵换调色板就得到红壳白腹的观感，1 号位由绿变红。
     */
    public static final int KOOPA_RED_PALETTE = 6;

    /**
     * 铁头用子调色板 7（{@code $0f,$0f,$36,$27}→ 地面关实际是黑/黑/蓝/棕）。
     * 1 号位在天空背景上读作深色甲壳，2 号位偏蓝当眼睛高光。
     */
    public static final int BUZZY_PALETTE = 7;

    /**
     * 岩浆泡（Podoboo）用子调色板 4：{@code $0f,$16,$27,$18} = 黑/红/橙/浅黄。
     *
     * <p>这组就是「火焰」配色（火焰 Mario 的火球也走这一组），岩浆泡只有城堡关出现，
     * 而城堡关 {@link NesPalette#CASTLE} 的第 4 组同样是这四色，故直接取 4 号位。
     */
    public static final int PODOBOO_PALETTE = 4;

    /** 库巴占位点阵宽（像素）：原版前后两半各 16px，合起来 32px。 */
    public static final int BOWSER_W = 32;

    /** 库巴占位点阵高（像素）。 */
    public static final int BOWSER_H = 24;

    /** 库巴用子调色板 4（与岩浆泡/火焰同组，城堡关配色里最接近库巴的橙绿组合）。 */
    public static final int BOWSER_PALETTE = 4;

    /** 库巴火占位点阵边长（像素）。 */
    public static final int FLAME_W = 8;

    /** 库巴火用子调色板 4（与岩浆泡、火球同一组火焰配色）。 */
    public static final int FLAME_PALETTE = 4;

    /** 乌贼占位点阵（16×16，与碰撞盒同尺寸）。 */
    public static final int BLOOPER_PALETTE = 4;

    /** 大升降台台面（原版 $26/$27 LargeLift）尺寸，asm:12774 包围盒 $30 x $0d。 */
    public static final int PLATFORM_W = 0x30;
    public static final int PLATFORM_H = 0x0d;
    /** 台面配色：与敌人体同用精灵子调色板 4。 */
    public static final int PLATFORM_PALETTE = 4;

    /**
     * 灰青鱼 {@code $0a} 的子调色板：asm:13605 {@code EnemyAttributeData} 该位是 {@code $01}，
     * 精灵子调色板 = 4 + 1 = 5（与绿龟同组的灰/白/深灰）。
     */
    public static final int CHEEP_PALETTE = 5;

    /** 红青鱼 {@code $0b} 与飞鱼 {@code $14}：属性都是 {@code $02}，子调色板 6（红系）。 */
    public static final int CHEEP_RED_PALETTE = 6;

    /**
     * 子弹比尔 {@code $08} 的子调色板：asm:13603 {@code EnemyAttributeData} 第 {@code $08} 项
     * 是 {@code $03}，子调色板 = 4 + 3 = 7（与铁头龟同组的黑/白/橙）。
     */
    public static final int BULLET_PALETTE = 7;

    /** 锤子兄弟占位点阵（16×24，与碰撞盒同尺寸）。 */
    public static final int HAMMER_BRO_H = 24;

    /**
     * 锤子兄弟用子调色板 5：asm:13603 {@code EnemyAttributeData} 第 {@code $05} 项是 {@code $01}，
     * 精灵子调色板 = 4 + 1 = 5（{@code $0f,$1a,$30,$27} 黑/绿/白/棕）——绿壳头盔 + 白手套
     * 正对应这组。早先写 4 是猜的，无 asm 依据。
     */
    public static final int HAMMER_BRO_PALETTE = 5;

    /** 锤子投射物占位点阵（8×8）。 */
    public static final int HAMMER_W = 8;

    /** 锤子投射物同用子调色板 4。 */
    public static final int HAMMER_PALETTE = 4;

    /**
     * 云龟占位点阵（16×16，与碰撞盒同尺寸）。
     *
     * <p>子调色板 5 有 asm 依据：{@code EnemyAttributeData} 第 {@code $11} 项 = {@code $01}
     * （asm:13604），精灵子调色板 = 4 + 1 = 5，正是绿壳 + 白肚这组。
     */
    public static final int LAKITU_PALETTE = 5;

    /**
     * 刺猬（Spiny）占位点阵（16×16，与碰撞盒同尺寸）。
     *
     * <p>子调色板 6 有 asm 依据：{@code EnemyAttributeData} 第 {@code $12} 项 = {@code $02}
     * （asm:13604），精灵子调色板 = 4 + 2 = 6（{@code $0f,$16,$30,$27}）——红壳刺猬正对该组。
     * 早先写 5 是照抄云龟的猜值，无 asm 依据。
     */
    public static final int SPINY_PALETTE = 6;


    // ------------------------------------------------------------------
    // Goomba：16×16，两帧走路（脚一开一合）+ 一帧扁
    // ------------------------------------------------------------------

    private static final String[] GOOMBA_A = {
        "................",
        ".....111111.....",
        "...1111111111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1112221111222111",
        "1112211111122111",
        "1112211111122111",
        "1111111111111111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "..3333....3333..",
        "..3333....3333..",
        "..3333....3333..",
    };

    /** 第二帧只改最底一行：双脚外撇，走起来才有脚步感。 */
    private static final String[] GOOMBA_B = {
        "................",
        ".....111111.....",
        "...1111111111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1112221111222111",
        "1112211111122111",
        "1112211111122111",
        "1111111111111111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "..3333....3333..",
        "..3333....3333..",
        ".3333......3333.",
    };

    /** 踩扁帧：帽压成一道，两只脚摊在两侧。 */
    private static final String[] GOOMBA_FLAT = {
        "................",
        "...1111111111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111111111111111",
        "..333311113333..",
        ".33331111113333.",
    };

    /**
     * Koopa 走路帧 A（朝左，16×24）。
     *
     * <p>调色板 {@code GROUND[5]} 只有三个可见色：绿（1）、白（2）、橙（3），
     * <b>没有黑色可以描边</b>（{@code NesPalette.java:63}）。既然画不出轮廓线，
     * 头/壳的分界就只能靠形状和白色分层来做：
     * <ol>
     *   <li><b>宽度对比</b>：头最宽 8px（{@code x4..11}），脖子收到 6px（{@code x4..9}），
     *       壳放到满宽 16px。旧版头 8 宽、身子 12 宽，两者几乎一样粗，远看只有一团。</li>
     *   <li><b>白色壳口</b>：{@code y8} 在脖子正下方铺一条白（{@code x4..9}），
     *       把绿头和绿壳从视觉上切断——龟壳开口处本来就是浅色的。</li>
     *   <li><b>壳的圆顶</b>：{@code y9} 12 宽 → {@code y10} 14 宽 → {@code y11} 满宽，
     *       逐行张开，不是一上来就贴满 16px 的方箱。</li>
     * </ol>
     *
     * <p>壳底 {@code y18..19} 两行白是裙边；{@code y12..15} 竖向白线是甲片分界。
     * 旧版把白线横铺在腹部只有 3 行、下面还留 5 行纯绿空白，读起来像腰上绑了条白带。
     */
    private static final String[] KOOPA_A = {
        "................",
        ".....111111.....",
        "....11111111....",
        "....12221111....",
        "...312121111....",
        "..3311111111....",
        "..33111111......",
        "....111111......",
        "...1222222111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111111111111111",
        ".11111111111111.",
        "2222222222222222",
        ".22222222222222.",
        "..3333....3333..",
        ".3333......3333.",
        ".3333......3333.",
        ".3333......3333.",
    };

    /** 第二帧：只动脚，{@code y22..23} 双脚向外撇开一格，上半身逐像素不动。 */
    private static final String[] KOOPA_B = {
        "................",
        ".....111111.....",
        "....11111111....",
        "....12221111....",
        "...312121111....",
        "..3311111111....",
        "..33111111......",
        "....111111......",
        "...1222222111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111111111111111",
        ".11111111111111.",
        "2222222222222222",
        ".22222222222222.",
        "..3333....3333..",
        ".3333......3333.",
        "3333........3333",
        "3333........3333",
    };


    /**
     * 缩壳（16×16）：圆顶 + 甲片竖线 + 底部白色裙边。
     *
     * <p>裙边放在最底下 {@code y13..15}，和地面接触的那一行是白边而非虚空——
     * 早先的白边在 {@code y14..15} 且逐行收窄，看着像壳底破了个洞。
     */
    private static final String[] SHELL = {
        "................",
        ".....111111.....",
        "...1111111111...",
        "..111111111111..",
        ".11111111111111.",
        "1111121111211111",
        "1111121111211111",
        "1111111111111111",
        "1111111111111111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        ".11111111111111.",
        "2222222222222222",
        "2222222222222222",
        ".22222222222222.",
    };

    /**
     * 青鱼占位点阵（16×16，两帧交替游动）。
     *
     * <p><b>为什么要单独画</b>：真 CHR 模式下青鱼走 {@code EnemyGfx.CHEEP_F1}（{@code $48}）
     * 的两帧 {@code b2 b3 / b4 b5}；没有 ROM 时若不给它自己的占位图，{@code Renderer}
     * 的 {@code instanceof} 分支会落到 Goomba 的默认路径——云龟/刺猬/锤子兄弟都栽过这个坑
     * （{@code Renderer.java} 里那段注释），画面"有东西"所以不会报错。
     *
     * <p>朝向：<b>朝右</b>。{@code Renderer} 对 {@code vx<0} 的敌人置水平镜像位，
     * 而游动青鱼恒向左漂，所以镜像后正好朝左；飞鱼向右飞则不镜像，朝右。两张图一样的道理。
     *
     * <p>纵向位置不是随手放的：{@code $09} 判定盒落在精灵顶 +14…+20
     * （{@code asm:12777} 的 {@code $03,$0e,$0d,$14}），CHR 里鱼身只占 3 行中的后 2 行，
     * 所以把鱼身压在 16 行的下半部，盒子才会落在鱼身里而不是空处。
     */
    private static final String[] CHEEP_A = {
        "................",
        "................",
        "................",
        "................",
        "......111111....",
        "1...1111111111..",
        "11.111111111111.",
        "1111111111122111",
        "1111111111112111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "....11111111....",
        ".....333333.....",
        "................",
    };

    /** 第二帧：整体下移一行，两只胸鳍错开，读起来像摆尾。 */
    private static final String[] CHEEP_B = {
        "................",
        "................",
        "................",
        "................",
        "................",
        "......111111....",
        "1...1111111111..",
        "11.111111111111.",
        "1111111111122111",
        "1111111111112111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "...1111111111...",
        "....11111111....",
        ".....333333.....",
    };

    private static final int[] P_PLATFORM = buildPlatform();
    private static final int[] P_GOOMBA_A = decode(GOOMBA_A, W, GOOMBA_H, "Goomba 帧 A");
    private static final int[] P_GOOMBA_B = decode(GOOMBA_B, W, GOOMBA_H, "Goomba 帧 B");
    private static final int[] P_CHEEP_A = decode(CHEEP_A, W, 16, "青鱼 帧 A");
    private static final int[] P_CHEEP_B = decode(CHEEP_B, W, 16, "青鱼 帧 B");
    private static final int[] P_GOOMBA_FLAT =
            decode(GOOMBA_FLAT, W, GOOMBA_FLAT_H, "Goomba 扁帧");
    private static final int[] P_KOOPA_A = decode(KOOPA_A, W, KOOPA_H, "Koopa 帧 A");
    private static final int[] P_KOOPA_B = decode(KOOPA_B, W, KOOPA_H, "Koopa 帧 B");
    private static final int[] P_SHELL = decode(SHELL, W, SHELL_H, "Koopa 壳");

    /**
     * 铁头（Buzzy Beetle）行走帧。{@code 1} = 深色甲壳，{@code 2} = 眼睛，
     * {@code 3} = 脚。高 16px——铁头比龟矮一头，判定盒也照原版用 16
     * （{@code Koopa.BUZZY_BOX_H}），这是它与绿/红龟唯一的形状差异。
     */
    private static final String[] BUZZY_A = {
        "................",
        "......1111......",
        "....11111111....",
        "...1111111111...",
        "..111111111111..",
        ".11221111112211.",
        ".11221111112211.",
        "1111111111111111",
        "1111111111111111",
        "1133111111113311",
        "1111111111111111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "..33..3333..33..",
        "..33..3333..33..",
    };

    /** 铁头第二行走帧：只换脚位。 */
    private static final String[] BUZZY_B = {
        "................",
        "......1111......",
        "....11111111....",
        "...1111111111...",
        "..111111111111..",
        ".11221111112211.",
        ".11221111112211.",
        "1111111111111111",
        "1111111111111111",
        "1133111111113311",
        "1111111111111111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "..3333....3333..",
        "..3333....3333..",
    };

    /** 铁头缩壳后的壳（同 {@link #SHELL_H} 高，图案换成纯深色甲壳）。 */
    private static final String[] BUZZY_SHELL = {
        "................",
        "......1111......",
        "....11111111....",
        "...1111111111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111111111111111",
        "1111111111111111",
        "1111111111111111",
        "1111111111111111",
        ".11111111111111.",
        "..111111111111..",
        "..222222222222..",
        ".22222222222222.",
        "................",
    };

    private static final int[] P_BUZZY_A = decode(BUZZY_A, W, BUZZY_H, "铁头帧 A");
    private static final int[] P_BUZZY_B = decode(BUZZY_B, W, BUZZY_H, "铁头帧 B");
    private static final int[] P_BUZZY_SHELL =
            decode(BUZZY_SHELL, W, SHELL_H, "铁头壳");

    /**
     * 飞龟（Paratroopa）帧 A：龟身同 {@link #KOOPA_A}，两侧多出白色翅膀（{@code 2}）。
     *
     * <p><b>为什么翅膀必须是白色</b>：龟身的绿（1）与壳顶同色，翅膀若也用绿就和壳糊成一块，
     * 远看只是一只胖龟。子调色板 {@code GROUND[5]} 的 2 号位是白（{@code NesPalette.java:63}），
     * 与绿壳的明度差最大，且原版飞龟的翅膀本来就是浅色羽翼。
     *
     * <p>翅膀占 {@code y0..y3}：{@code y0} 只尖端两点（{@code x2}/{@code x13}），
     * 向下逐行外展到 {@code y3} 的 {@code x0..x1}，形成上扬的三角翼。
     * {@code y4} 起让位给龟身，因此<b>不会盖住</b>头部的眼睛（{@code y3} 的 {@code x5,x6} 白眼）。
     */
    private static final String[] PARATROOPA_A = {
        "..2..........2..",
        "..22.111111.22..",
        ".22211111111222.",
        "22..12221111..22",
        "...312121111....",
        "..3311111111....",
        "..33111111......",
        "....111111......",
        "...1222222111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111111111111111",
        ".11111111111111.",
        "2222222222222222",
        ".22222222222222.",
        "..3333....3333..",
        ".3333......3333.",
        ".3333......3333.",
        ".3333......3333.",
    };

    /**
     * 飞龟帧 B：翅膀整体下压到 {@code y3..y6}，与 A 帧形成扑翼。
     *
     * <p>只动翅膀、龟身（{@code y7} 以下）逐像素不动——原版飞龟扑翼时身体不跟着上下抖。
     * 两帧白点数相同（各 27），但<b>位置</b>差三行：A 帧翅尖在画布顶端 {@code y0}，
     * B 帧翅尖在 {@code y3}。只比对白点个数无法区分扑翼，必须比对整行。
     */
    private static final String[] PARATROOPA_B = {
        "................",
        ".....111111.....",
        "....11111111....",
        "..2.12221111.2..",
        "222312121111.222",
        "223311111111..22",
        "2233111111....22",
        "....111111......",
        "...1222222111...",
        "..111111111111..",
        ".11111111111111.",
        "1111111111111111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111121111211111",
        "1111111111111111",
        ".11111111111111.",
        "2222222222222222",
        ".22222222222222.",
        "..3333....3333..",
        ".3333......3333.",
        ".3333......3333.",
        ".3333......3333.",
    };

    private static final int[] P_PARATROOPA_A =
            decode(PARATROOPA_A, W, KOOPA_H, "飞龟帧 A");
    private static final int[] P_PARATROOPA_B =
            decode(PARATROOPA_B, W, KOOPA_H, "飞龟帧 B");

    // ------------------------------------------------------------------
    // 岩浆泡：16×16，单帧 + 上下翻转
    // ------------------------------------------------------------------

    /**
     * 岩浆泡点阵。原版只有这一帧（asm:13838 的 {@code CheckToAnimateEnemy} 对
     * {@code #Podoboo} 直接跳走、不换帧），唯一的「动画」是 asm:14054 起的
     * {@code VerticalFlipFlag}：纵向速度为负（上升）时按原样画，非负（下落）时上下翻转，
     * 看上去像火球拖着尾巴翻转。所以这里也只画一帧，翻转交给 {@link #podoboo(boolean)}。
     */
    private static final String[] PODOBOO = {
        "................",
        ".......11.......",
        ".....111111.....",
        "....11111111....",
        "...1111111111...",
        "..111111111111..",
        "..111222222111..",
        ".11122222222111.",
        "1111222332222111",
        ".11122222222111.",
        "..111222222111..",
        "..111122221111..",
        "...1111111111...",
        "....11111111....",
        ".....111111.....",
        "................",
    };

    private static final int[] P_PODOBOO = decode(PODOBOO, W, PODOBOO_H, "岩浆泡");
    private static final int[] P_PODOBOO_FLIP = flipVertical(P_PODOBOO, W, PODOBOO_H);

    /** Goomba 走路帧，{@code frame} 取 0/1（其余按奇偶归一）。 */
    public static int[] goomba(int frame) {
        return (frame & 1) == 0 ? P_GOOMBA_A : P_GOOMBA_B;
    }

    /** 被踩扁的 Goomba（{@code Goomba.flattened()} 为真时画这个）。 */
    public static int[] goombaFlat() {
        return P_GOOMBA_FLAT;
    }

    /** Koopa 走路帧，{@code frame} 取 0/1。 */
    public static int[] koopa(int frame) {
        return (frame & 1) == 0 ? P_KOOPA_A : P_KOOPA_B;
    }

    /** 缩壳后的 Koopa。 */
    public static int[] shell() {
        return P_SHELL;
    }

    /** 铁头走路帧，{@code frame} 取 0/1。 */
    public static int[] buzzy(int frame) {
        return (frame & 1) == 0 ? P_BUZZY_A : P_BUZZY_B;
    }

    /** 缩壳后的铁头。 */
    public static int[] buzzyShell() {
        return P_BUZZY_SHELL;
    }

    /**
     * 飞龟（Paratroopa）点阵，{@code frame} 取 0/1。
     *
     * <p>三种飞龟共用这一套：跳绿龟 / 飞绿龟用 {@link #KOOPA_PALETTE}（绿），
     * 红飞龟用 {@link #KOOPA_RED_PALETTE}（红）。壳的形状与绿龟同源，
     * 差别只在两侧多出的白翅。
     */
    public static int[] paratroopa(int frame) {
        return (frame & 1) == 0 ? P_PARATROOPA_A : P_PARATROOPA_B;
    }

    /**
     * 岩浆泡（Podoboo）点阵。
     *
     * @param flipped 下落相位为 {@code true}——原版靠 {@code VerticalFlipFlag}
     *                对同一帧做上下翻转（asm:14054 起），这里把它做成两份预解码数组
     */
    public static int[] podoboo(boolean flipped) {
        return flipped ? P_PODOBOO_FLIP : P_PODOBOO;
    }

    /** 把已解码的点阵上下翻转一份（第 0 行换到最后一行）。 */
    private static int[] flipVertical(int[] src, int w, int h) {
        int[] out = new int[src.length];
        for (int y = 0; y < h; y++) {
            System.arraycopy(src, (h - 1 - y) * w, out, y * w, w);
        }
        return out;
    }

    /**
     * 把字符画解码成调色板索引数组（行优先）。
     *
     * <p>宽高必须严格等于调用方声明值，否则抛异常——手绘点阵最容易多写或少写一格，
     * 静默容忍会让整只精灵错位，比直接失败更难查。
     */
    static int[] decode(String[] rows, int w, int h, String what) {
        if (rows.length != h) {
            throw new IllegalStateException(what + " 高度必须是 " + h + "，实际=" + rows.length);
        }
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            String line = rows[y];
            if (line.length() != w) {
                throw new IllegalStateException(what + " 第 " + y + " 行宽度必须是 " + w
                        + "，实际=" + line.length() + "（" + line + "）");
            }
            for (int x = 0; x < w; x++) {
                char c = line.charAt(x);
                out[y * w + x] = switch (c) {
                    case '.' -> 0;
                    case '1' -> 1;
                    case '2' -> 2;
                    case '3' -> 3;
                    default -> throw new IllegalStateException(
                            what + " 第 " + y + " 行第 " + x + " 列有未知字符 '" + c + "'");
                };
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 库巴（$2d）与库巴火（$15）的占位点阵
    //
    // 【为什么仍是占位】
    // 反汇编在本地（tools/ref/smbdis.asm），图形表也可查：EnemyGraphicsTable
    // 在 asm:13552（bowser front/rear 两个动画帧在 asm:13588-13591），
    // EnemyGfxTableOffsets 在 asm:13597。但那张偏移表只有 27 项（索引 $00-$1a），
    // 库巴号 $2d 越界——它由 EnemyGfxHandler 里的库巴专用分支绘制，与
    // EnemyGfxTableOffsets 无关。本作尚未接这套专用分支，库巴火的 $9c 偏移
    // （asm:13600，索引 $15）也未接线，故这里只提供能辨认的占位形状。
    // 注意：偏移虽然可查，但逐字节接线前不要硬填——填错画出的图块完全不对，
    // 比占位更糟且难以发现。
    //
    // 【为什么程序化构造，不用字符画】
    // decode() 对宽高做严格校验，手写 24 行 × 32 列极易数错一格而抛异常；
    // 用矩形填充生成形状没有这个风险，且形状一目了然。
    // ------------------------------------------------------------------

    /** 库巴占位点阵：绿色主体 + 角 + 眼睛 + 嘴 + 壳刺 + 双脚。 */
    private static final int[] P_BOWSER = buildBowser();

    /** 库巴火占位点阵：一个小火团。 */
    private static final int[] P_FLAME = buildFlame();

    /** 乌贼占位点阵：圆顶头 + 四根触手。 */
    private static final int[] P_BLOOPER = buildBlooper();

    /** 锤子兄弟占位点阵（16×24）：头盔 + 身体 + 腿。 */
    private static final int[] P_HAMMER_BRO = buildHammerBro();

    /** 锤子投射物占位点阵（8×8）。 */
    private static final int[] P_HAMMER = buildHammer();

    /** 云龟占位点阵（16×16）。 */
    private static final int[] P_LAKITU = buildLakitu();

    /** 刺猬占位点阵（16×16）。 */
    private static final int[] P_SPINY = buildSpiny();

    /** 子弹比尔占位点阵（16×16）。 */
    private static final int[] P_BULLET = buildBullet();


    /** 库巴占位点阵（32×24）。 */
    public static int[] bowser() {
        return P_BOWSER;
    }

    /** 库巴火占位点阵（8×8）。 */
    public static int[] flame() {
        return P_FLAME;
    }

    /** 乌贼占位点阵（16×16）。 */
    public static int[] blooper() {
        return P_BLOOPER;
    }

    /** 锤子兄弟占位点阵（16×24）。 */
    public static int[] hammerBro() {
        return P_HAMMER_BRO;
    }

    /** 锤子投射物占位点阵（8×8）。 */
    public static int[] hammer() {
        return P_HAMMER;
    }

    /** 云龟占位点阵（16×16）。 */
    public static int[] lakitu() {
        return P_LAKITU;
    }

    /** 青鱼占位点阵（16×16）：帧 A/B 整体上下错 1px，用来表现摆尾游动。 */
    public static int[] cheepCheep(int phase) {
        return (phase & 1) == 0 ? P_CHEEP_A : P_CHEEP_B;
    }

    /** 刺猬占位点阵（16×16）。 */
    public static int[] spiny() {
        return P_SPINY;
    }

    /**
     * 子弹比尔占位点阵（16×16，朝右）。
     *
     * <p>与青鱼同理必须单列：真 CHR 模式下它走 {@code EnemyGfx.BULLET_BILL}（{@code $ea}），
     * 没有 ROM 时若不给自己的占位图，{@code Renderer} 的 {@code instanceof} 分支会落到
     * Goomba 默认路径——"画面有东西"所以不报错，只是画错了对象。
     *
     * <p>纵向同样压在 16 行的下半部：{@code $09} 判定盒落在精灵顶 +14…+20，
     * CHR 里弹体也只占 3 行中的后 2 行。
     */
    public static int[] bulletBill() {
        return P_BULLET;
    }

    /** 大升降台台面（{@code $26}/{@code $27}）：48x13 的一整块平台。 */
    public static int[] platform() {
        return P_PLATFORM.clone();
    }

    private static int[] buildHammerBro() {
        int w = W;
        int h = HAMMER_BRO_H;
        int[] px = new int[w * h];
        // 头盔（1=主色，2=亮面）
        rect(px, w, 4, 0, 8, 6, 1);
        rect(px, w, 5, 1, 6, 4, 2);
        // 身体
        rect(px, w, 3, 6, 10, 10, 1);
        rect(px, w, 4, 8, 8, 6, 2);
        // 腿
        rect(px, w, 4, 16, 3, 8, 1);
        rect(px, w, 9, 16, 3, 8, 1);
        return px;
    }

    private static int[] buildHammer() {
        int w = HAMMER_W;
        int h = HAMMER_W;
        int[] px = new int[w * h];
        // 锤头
        rect(px, w, 1, 1, 6, 4, 1);
        rect(px, w, 2, 2, 4, 2, 2);
        // 锤柄
        rect(px, w, 3, 5, 2, 3, 1);
        return px;
    }

    private static int[] buildLakitu() {
        int w = W;
        int h = 16;
        int[] px = new int[w * h];
        // 云朵（横向三瓣，1=主色白，2=亮面）
        rect(px, w, 1, 5, 14, 5, 1);
        rect(px, w, 3, 3, 4, 3, 1);
        rect(px, w, 9, 3, 4, 3, 1);
        rect(px, w, 2, 6, 12, 3, 2);
        // 云龟本体（云下方的头和眼镜）
        rect(px, w, 5, 10, 6, 5, 3);       // 头
        rect(px, w, 6, 11, 1, 2, 2);       // 左眼
        rect(px, w, 9, 11, 1, 2, 2);       // 右眼
        rect(px, w, 4, 10, 1, 3, 3);       // 左臂
        rect(px, w, 11, 10, 1, 3, 3);      // 右臂
        return px;
    }

    private static int[] buildSpiny() {
        int w = W;
        int h = 16;
        int[] px = new int[w * h];
        // 背刺（3=深色，沿背部一排尖角）
        rect(px, w, 2, 1, 1, 3, 3);
        rect(px, w, 5, 0, 1, 4, 3);
        rect(px, w, 8, 0, 1, 4, 3);
        rect(px, w, 11, 0, 1, 4, 3);
        rect(px, w, 14, 1, 1, 3, 3);
        // 壳与身体
        rect(px, w, 2, 4, 12, 7, 1);
        rect(px, w, 3, 5, 10, 3, 2);
        // 头
        rect(px, w, 3, 11, 6, 3, 3);
        rect(px, w, 4, 12, 1, 1, 2);       // 眼
        // 脚
        rect(px, w, 3, 14, 3, 2, 3);
        rect(px, w, 10, 14, 3, 2, 3);
        return px;
    }

    /**
     * 子弹比尔占位点阵（16×16）。
     *
     * <p>与青鱼同理，子弹只占 16 行里的下半部（对应 CHR 帧 {@code fc fc e8 e7 ea e9}
     * 第 1 行为空块），这样判定盒 {@code y+8..y+16} 会落在弹身上。弹尖朝右画，
     * {@code Renderer} 遇 {@code vx<0} 会置镜像位，镜像后正好朝左——与青鱼一致的做法。
     */
    private static int[] buildBullet() {
        int w = W;
        int h = 16;
        int[] px = new int[w * h];
        // 弹尖（朝右）：右侧收成锥形
        rect(px, w, 10, 8, 3, 8, 1);
        rect(px, w, 12, 10, 2, 4, 1);
        // 弹身
        rect(px, w, 3, 8, 8, 8, 1);
        rect(px, w, 3, 9, 8, 1, 2);        // 上高光
        rect(px, w, 3, 14, 8, 1, 3);       // 下阴影
        // 尾焰
        rect(px, w, 1, 10, 2, 4, 2);
        return px;
    }

    private static int[] buildBlooper() {
        int w = W;
        int h = 16;
        int[] px = new int[w * h];

        // 圆顶头部 + 两条长触手，整体是「蘑菇形」的乌贼剪影
        rect(px, w, 4, 1, 8, 1, 1);        // 顶
        rect(px, w, 2, 2, 12, 6, 1);       // 头
        rect(px, w, 4, 4, 2, 2, 2);        // 左眼
        rect(px, w, 10, 4, 2, 2, 2);       // 右眼
        rect(px, w, 2, 8, 12, 2, 3);       // 头底
        rect(px, w, 3, 10, 2, 5, 1);       // 左触手
        rect(px, w, 7, 10, 2, 5, 1);       // 中左触手
        rect(px, w, 11, 10, 2, 5, 1);      // 中右触手
        rect(px, w, 13, 10, 1, 3, 1);      // 右侧短须
        return px;
    }

    private static int[] buildBowser() {
        int w = BOWSER_W;
        int h = BOWSER_H;
        int[] px = new int[w * h];

        // 头部（0..13 行）与身体（14..23 行）合成一个整体轮廓
        rect(px, w, 2, 3, 28, 11, 1);      // 头
        rect(px, w, 4, 0, 4, 4, 3);        // 左角
        rect(px, w, 24, 0, 4, 4, 3);       // 右角
        rect(px, w, 6, 5, 5, 3, 2);        // 左眼
        rect(px, w, 21, 5, 5, 3, 2);       // 右眼
        rect(px, w, 4, 9, 24, 2, 3);       // 嘴缝
        rect(px, w, 4, 11, 3, 2, 3);       // 左獠牙
        rect(px, w, 25, 11, 3, 2, 3);      // 右獠牙

        rect(px, w, 2, 14, 28, 8, 1);      // 躯干
        rect(px, w, 2, 14, 3, 2, 3);       // 左肩刺
        rect(px, w, 27, 14, 3, 2, 3);      // 右肩刺
        rect(px, w, 8, 17, 5, 3, 2);       // 左腹纹
        rect(px, w, 19, 17, 5, 3, 2);      // 右腹纹

        rect(px, w, 5, 22, 5, 2, 3);       // 左脚
        rect(px, w, 22, 22, 5, 2, 3);      // 右脚
        return px;
    }

    private static int[] buildFlame() {
        int w = FLAME_W;
        int h = FLAME_W;
        int[] px = new int[w * h];
        rect(px, w, 2, 1, 4, 2, 2);        // 焰心
        rect(px, w, 1, 3, 6, 3, 1);        // 焰身
        rect(px, w, 2, 6, 4, 1, 3);        // 焰尾
        return px;
    }

    private static int[] buildPlatform() {
        int w = PLATFORM_W;
        int h = PLATFORM_H;
        int[] px = new int[w * h];
        rect(px, w, 0, 0, w, 1, 2);            // 顶面高光
        rect(px, w, 0, 1, w, h - 3, 1);        // 台身
        rect(px, w, 0, h - 2, w, 2, 3);        // 底面阴影
        return px;
    }

    /** 在点阵上填充一个矩形（坐标越界自动裁剪）。 */
    private static void rect(int[] px, int w, int x0, int y0, int rw, int rh, int color) {
        int h = px.length / w;
        for (int y = y0; y < y0 + rh; y++) {
            if (y < 0 || y >= h) {
                continue;
            }
            for (int x = x0; x < x0 + rw; x++) {
                if (x >= 0 && x < w) {
                    px[y * w + x] = color;
                }
            }
        }
    }
}
