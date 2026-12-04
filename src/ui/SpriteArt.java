package ui;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import model.PlayerSprite;

/**
 * 玩家精灵的 CHR 图块号 → 8×8 点阵查表。
 *
 * <h2>为什么是「图块号」而不是「精灵整体」</h2>
 * 原版把一个姿势画成 4 行 × 每行 2 列共 8 个 8×8 图块，
 * {@code DrawOneSpriteRow}（asm:15001-15037）逐块把图块号写进 OAM。
 * 因此渲染层唯一该问的问题是「这个图块号长什么样」，
 * 帧的组合关系由 {@link PlayerSprite#rowTiles} 从 {@code PlayerGraphicsTable}
 * 给出。本类就是把「图块号 → 64 个调色板索引」补齐的那一层。
 *
 * <h2>点阵是自绘的，不是 ROM 提取</h2>
 * 真实精灵点阵在 CHR ROM 里，{@code smbdis.asm} 只有图块号，没有像素。
 * 仓库不含任何版权像素，所以这里的 8×8 图案全部是按经典轮廓<b>手绘的占位图</b>。
 * 字符含义：{@code .} 透明、{@code R} 红（帽/衫/裤）、{@code S} 皮肤、
 * {@code B} 深色（头发/鞋/描边）；对应精灵子调色板索引 0/1/2/3。
 * 小/大用子调色板 4，火 Mario 用 6（见 {@link NesPalette#GROUND}）。
 *
 * <h2>登记方式是表驱动的</h2>
 * 每个姿势帧先按 16 宽 × 32 高（4 行 × 2 列）拼好字符画，再按
 * {@link PlayerSprite#rowTiles(int, int)} 给出的图块号把每个 8×8 块登记进去。
 * 同一个图块号若被两帧引用，登记时必须完全一致——原版 CHR 里一个图块号
 * 本来就只有一个图案，不一致说明我们手绘时把共用块画岔了，构造期直接抛异常，
 * 而不是让它静默画出错帧。
 *
 * <h2>哪些是复用、哪些是精确的（诚实声明）</h2>
 * <ul>
 *   <li>站立、走路 1/2/3、滑行、跳跃、蹲下、爬杆 1/2、死亡：各有独立手绘点阵。</li>
 *   <li><b>游泳 3 帧</b>：原版脚部图块由 {@code SwimKickTileNum} 在运行期改写
 *       （asm:14465-14472），本仓库没有对应点阵。这里的 3 帧用走路/跳跃的
 *       躯干与腿部块拼成，<b>是占位复用，不是精确还原</b>。</li>
 *   <li><b>投掷帧</b>：同理，用跳跃上肢 + 走路躯干拼成，<b>占位复用</b>。</li>
 *   <li><b>生长中间帧</b>：原版是两个体型之间的过渡图，这里用站立躯干 + 短腿近似。</li>
 * </ul>
 * 接入用户自备的真实 CHR 后这些占位会被真实点阵取代（见 {@link ChrSheet#load}），
 * 但玩家精灵目前走本类，不读 CHR——这是本仓库已知的差距，不隐瞒。
 */
public final class SpriteArt {

    private SpriteArt() {}

    /** 单个 CHR 图块边长。 */
    public static final int TILE = 8;

    /** 姿势帧宽度：2 列 × 8 = 16，正好两个 CHR 图块。 */
    public static final int FRAME_W = TILE * 2;

    /** 姿势帧高度：4 行 × 8 = 32，大玩家满高；小玩家上面两行为 $fc 自然留空。 */
    public static final int FRAME_H = TILE * 4;

    /** 图块号 → 64 个调色板索引（行优先）。未登记的图块号不在表里。 */
    private static final Map<Integer, int[]> PATTERNS = new HashMap<>();

    // ------------------------------------------------------------------
    // 共用部件：每个 8×8，8 行 × 8 列。左右块分开写，因为原版同一个图块号
    // 只可能有一个图案，共用关系（如 0x08/0x09 同时用于走路/爬杆/蹲下/投掷）
    // 必须靠这些部件常量保证一致。
    // ------------------------------------------------------------------

    // ---- 大玩家：头 ----
    private static final String[] HAT_L = {
        "........",
        ".....RRR",
        "....RRRR",
        "....BBBS",
        "...BSBSS",
        "...BSBBS",
        "...BBSSS",
        "....SSSS",
    };
    private static final String[] HAT_R = {
        "........",
        "RRR.....",
        "RRRR....",
        "SSSS....",
        "SSSSS...",
        "SSSSS...",
        "SSSSS...",
        "SSS.....",
    };

    // ---- 大玩家：躯干上/中 ----
    private static final String[] TORSO_L = {
        "....RRRR",
        "...RRRRR",
        "...RRRRR",
        "...RRRRR",
        "...SRRRR",
        "...SSRRR",
        "...SSSRR",
        "....SSRR",
    };
    private static final String[] TORSO_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRR...",
        "RRRRR...",
        "RRRRS...",
        "RRRSS...",
        "RRSSS...",
        "RRSS....",
    };
    private static final String[] WAIST_L = {
        "...SSRRR",
        "...SSRRR",
        "....RRRR",
        "....RRRR",
        "....RRRR",
        "....RRRR",
        "....RRR.",
        "....RRR.",
    };
    private static final String[] WAIST_R = {
        "RRRSS...",
        "RRRSS...",
        "RRRRR...",
        "RRRRR...",
        "RRRRR...",
        "RRRR....",
        ".RRR....",
        ".RRR....",
    };

    // ---- 大玩家：走路腿（三种相位）----
    private static final String[] LEGA_L = {
        "....RRR.",
        "...RRRR.",
        "...RRRR.",
        "..BBBB..",
        ".BBBB...",
        "BBBB....",
        "........",
        "........",
    };
    private static final String[] LEGA_R = {
        ".RRR....",
        ".RRRR...",
        ".RRRR...",
        "..BBBB..",
        "...BBBB.",
        "....BBBB",
        "........",
        "........",
    };
    private static final String[] LEG2_L = {
        "...RRR..",
        "...RRR..",
        "..RRRR..",
        "..RRRR..",
        ".BBBB...",
        ".BBBB...",
        "BBBBB...",
        "........",
    };
    private static final String[] LEG2_R = {
        "RRR.....",
        "RRR.....",
        "RRRR....",
        "RRRR....",
        ".BBBB...",
        ".BBBB...",
        ".BBBBB..",
        "........",
    };
    private static final String[] LEGB_L = {
        "...RRR..",
        "..RRRR..",
        "..RRRR..",
        ".BBBB...",
        "BBBB....",
        "........",
        "........",
        "........",
    };
    private static final String[] LEGB_R = {
        "RRR.....",
        "RRRR....",
        "RRRR....",
        ".BBBB...",
        "..BBBB..",
        "........",
        "........",
        "........",
    };

    // ---- 大玩家：游泳上肢（同时也是爬杆第一帧中段、投掷中段）----
    private static final String[] SWU_L = {
        "....RRRR",
        "...RRRRR",
        "...SRRRR",
        "...SSRRR",
        "...SSSRR",
        "....SSRR",
        ".....RRR",
        ".....RRR",
    };
    private static final String[] SWU_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRS...",
        "RRRSS...",
        "RRSSS...",
        "RRSS....",
        "RRR.....",
        "RRR.....",
    };
    private static final String[] SWM_L = {
        "....RRRR",
        "....RRRR",
        "....RRRR",
        "....RRR.",
        "....RRR.",
        "...RRRR.",
        "...RRRR.",
        "........",
    };
    private static final String[] SWM_R = {
        "RRRR....",
        "RRRR....",
        "RRRR....",
        ".RRR....",
        ".RRR....",
        ".RRRR...",
        ".RRRR...",
        "........",
    };
    private static final String[] SWL_L = {
        "...RRR..",
        "...RRR..",
        "..BBBB..",
        "..BBBB..",
        ".BBBB...",
        "........",
        "........",
        "........",
    };
    private static final String[] SWL_R = {
        "RRR.....",
        "RRR.....",
        "BBBB....",
        "BBBB....",
        ".BBBB...",
        "........",
        "........",
        "........",
    };
    // 游泳第 2/3 帧的躯干右块（0x30 / 0x2e,0x2f），只是摆臂相位不同
    private static final String[] SW2_R = {
        "RRRR....",
        "RRRR....",
        "RRRR....",
        "RRR.....",
        "RRR.....",
        "RRRR....",
        "R.R.....",
        "........",
    };
    private static final String[] SW3_L = {
        "....RRRR",
        "....RRRR",
        "....RRR.",
        "....RRR.",
        "...RRRR.",
        "...RRR..",
        "...RRR..",
        "........",
    };
    private static final String[] SW3_R = {
        "RRRR....",
        "RRRR....",
        ".RRR....",
        ".RRR....",
        ".RRRR...",
        "..RRR...",
        "..RRR...",
        "........",
    };

    // ---- 大玩家：爬杆腿 ----
    private static final String[] CL1_L = {
        "..BBRRRR",
        "..BBRRR.",
        "..BBRRR.",
        "...RRRR.",
        "...RRRR.",
        "....BBB.",
        "...BBBB.",
        "........",
    };
    private static final String[] CL1_R = {
        "RRRR.BB.",
        "RRR..BB.",
        "RRRR....",
        ".RRRR...",
        ".RRRR...",
        ".BBB....",
        "BBBB....",
        "........",
    };
    private static final String[] CL2_L = {
        "...RRR..",
        "...RRRR.",
        "..RRRR..",
        "..RRRR..",
        ".BBBB...",
        ".BBBB...",
        "BBBB....",
        "........",
    };
    private static final String[] CL2_R = {
        ".RRR....",
        ".RRRR...",
        "..RRRR..",
        "..RRRR..",
        "...BBBB.",
        "...BBBB.",
        "....BBBB",
        "........",
    };

    // ---- 大玩家：蹲下（第三、四行）----
    private static final String[] CR3_L = {
        "....RRRR",
        "...RRRRR",
        "...SRRRR",
        "...SSRRR",
        "....RRRR",
        "....RRRR",
        "...RRRR.",
        "...RRRR.",
    };
    private static final String[] CR3_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRS...",
        "RRRSS...",
        "RRRR....",
        "RRRR....",
        ".RRRR...",
        ".RRRR...",
    };
    /** 蹲下最后一行：0x5a 一个图块号画左右两格，所以必须左右对称。 */
    private static final String[] CR4 = {
        "........",
        "..RRRR..",
        "..RRRR..",
        "..BBBB..",
        "..BBBB..",
        "........",
        "........",
        "........",
    };

    // ---- 大玩家：站立（0xc8）与生长中间帧（0xc0）----
    private static final String[] BST2_L = {
        "....RRRR",
        "...RRRRR",
        "...RRRRR",
        "...RRRRR",
        "...SRRRR",
        "...SSRRR",
        "...SSSRR",
        "....SSRR",
    };
    private static final String[] BST2_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRR...",
        "RRRRR...",
        "RRRRS...",
        "RRRSS...",
        "RRSSS...",
        "RRSS....",
    };
    /** 站立第三行：0x4a 一个图块号画左右两格，左右对称。 */
    private static final String[] BST3 = {
        "........",
        "..RRRR..",
        "..RRRR..",
        "..RRRR..",
        "..RRRR..",
        "..SSSS..",
        "..SSSS..",
        "........",
    };
    /** 站立第四行：0x4b 一个图块号画左右两格，左右对称。 */
    private static final String[] BST4 = {
        "........",
        "........",
        "..RRRR..",
        "..RRRR..",
        "..BBBB..",
        "..BBBB..",
        "........",
        "........",
    };
    /** 生长中间帧第四行：0x4e 一个图块号画左右两格。 */
    private static final String[] GRW = {
        "........",
        "..SSSS..",
        "..RRRR..",
        "..RRRR..",
        "..RRRR..",
        "..BBBB..",
        "..BBBB..",
        "........",
    };

    // ---- 大玩家：滑行（skid）----
    private static final String[] SK1_L = {
        "........",
        "....RRRR",
        "...RRRRR",
        "...BBBSS",
        "..BSBSSS",
        "..BSBBSS",
        "..BBSSSS",
        "...SSSSS",
    };
    private static final String[] SK1_R = {
        "RRRR....",
        "RRRRR...",
        "SSSSS...",
        "SSSSSS..",
        "SSSSSS..",
        "SSSSSS..",
        "SSSSS...",
        "SSS.....",
    };
    private static final String[] SK2_L = {
        "...RRRRR",
        "..RRRRRR",
        "..RRRRRR",
        "..RRRRRR",
        "..SRRRRR",
        "..SSRRRR",
        "...SSRRR",
        "....SRRR",
    };
    private static final String[] SK2_R = {
        "RRRRR...",
        "RRRRRR..",
        "RRRRRR..",
        "RRRRRR..",
        "RRRRRS..",
        "RRRRSS..",
        "RRRSS...",
        "RRRS....",
    };
    private static final String[] SK3_L = {
        "...RRRRR",
        "...RRRRR",
        "....RRRR",
        "....RRRR",
        "....RRR.",
        "...RRRR.",
        "...RRRR.",
        "........",
    };
    private static final String[] SK3_R = {
        "RRRRR...",
        "RRRRR...",
        "RRRR....",
        "RRRR....",
        ".RRR....",
        ".RRRR...",
        ".RRRR...",
        "........",
    };
    private static final String[] SK4_L = {
        "..RRRR..",
        ".RRRR...",
        ".RRRR...",
        ".BBBB...",
        "BBBB....",
        "........",
        "........",
        "........",
    };
    private static final String[] SK4_R = {
        "RRRR....",
        ".RRRR...",
        ".RRRR...",
        "..BBBB..",
        "...BBBB.",
        "........",
        "........",
        "........",
    };

    // ---- 大玩家：跳跃 ----
    private static final String[] JP2_L = {
        "..S.RRRR",
        ".SSRRRRR",
        ".SSRRRRR",
        "...RRRRR",
        "...RRRRR",
        "...SRRRR",
        "...SSRRR",
        "....SSRR",
    };
    private static final String[] JP2_R = {
        "RRRR.S..",
        "RRRRRSS.",
        "RRRRRSS.",
        "RRRRR...",
        "RRRRR...",
        "RRRRS...",
        "RRRSS...",
        "RRSS....",
    };
    private static final String[] JP3_L = {
        "...RRRRR",
        "...RRRRR",
        "....RRRR",
        "....RRRR",
        "....RRRR",
        "....RRR.",
        "....RRR.",
        "....RRR.",
    };
    private static final String[] JP3_R = {
        "RRRRR...",
        "RRRRR...",
        "RRRR....",
        "RRRR....",
        "RRRR....",
        ".RRR....",
        ".RRR....",
        ".RRR....",
    };
    private static final String[] JP4_L = {
        "...RRR..",
        "..RRRR..",
        "..BBBB..",
        ".BBBB...",
        "........",
        "........",
        "........",
        "........",
    };
    private static final String[] JP4_R = {
        "...RRR..",
        "..RRRR..",
        "..BBBB..",
        "...BBBB.",
        "........",
        "........",
        "........",
        "........",
    };

    // ---- 小玩家：头（三个相位共用部分）----
    private static final String[] S_H1_L = {
        "........",
        ".....RRR",
        "....RRRR",
        "....BBBS",
        "...BSBSS",
        "...BSBBS",
        "...BBSSS",
        "....SSSS",
    };
    private static final String[] S_H1_R = {
        "........",
        "RRR.....",
        "RRRR....",
        "SSSS....",
        "SSSSS...",
        "SSSSS...",
        "SSSSS...",
        "SSS.....",
    };
    private static final String[] S_H2_L = {
        "........",
        ".....RRR",
        "....RRRR",
        "....BBBS",
        "...BSBSS",
        "..BSBBS.",
        "..BBSSS.",
        "...SSSS.",
    };
    /** 0x37：走路第 2/3 帧、站立、爬杆第 2 帧共用同一块头右。 */
    private static final String[] S_H2_R = {
        "........",
        "RRR.....",
        "RRRR....",
        "SSSS....",
        "SSSS....",
        "SSSSS...",
        "SSSSS...",
        ".SSS....",
    };
    private static final String[] S_H3_L = {
        "........",
        ".....RRR",
        "....RRRR",
        "....BBBS",
        "...BSBSS",
        "...BSBBS",
        "...BBSSS",
        "....SSSS",
    };
    /** 0x41：跳起时手臂抬起。 */
    private static final String[] S_HJ_R = {
        "........",
        "RRR.....",
        "RRRR....",
        "SSSS....",
        "SSSS.S..",
        "SSSSSS..",
        "SSSSS...",
        ".SSS....",
    };

    // ---- 小玩家：腿（走路三相位 + 站立）----
    private static final String[] S_L1_L = {
        "....RRRR",
        "...RRRRR",
        "...RRRRR",
        "...RRR..",
        "..RRRR..",
        "..BBBB..",
        ".BBBB...",
        "........",
    };
    private static final String[] S_L1_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRR...",
        ".RRR....",
        ".RRRR...",
        ".BBBB...",
        "..BBBB..",
        "........",
    };
    private static final String[] S_L2_L = {
        "....RRRR",
        "...RRRRR",
        "...RRRRR",
        "..RRR...",
        "..RRR...",
        "..BBBB..",
        ".BBBB...",
        "........",
    };
    private static final String[] S_L2_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRR...",
        "..RRR...",
        "..RRRR..",
        "..BBBB..",
        ".BBBB...",
        "........",
    };
    private static final String[] S_L3_L = {
        "....RRRR",
        "...RRRRR",
        "...RRRRR",
        "...RRR..",
        "..RRRR..",
        "...BBBB.",
        "..BBBB..",
        "........",
    };
    private static final String[] S_L3_R = {
        "RRRR....",
        "RRRRR...",
        "RRRRR...",
        ".RRR....",
        "RRRR....",
        "BBBB....",
        ".BBB....",
        "........",
    };
    /** 站立腿：0x4f 一个图块号画左右两格，左右对称。 */
    private static final String[] S_STAND = {
        "........",
        "..RRRR..",
        "..RRRR..",
        "..RRRR..",
        "..BBBB..",
        "..BBBB..",
        "........",
        "........",
    };

    // ---- 小玩家：滑行 ----
    private static final String[] S_SK1_L = {
        ".....RRR",
        "....RRRR",
        "....BBBS",
        "...BSBSS",
        "...BSBBS",
        "...BBSSS",
        "....SSSS",
        "....RRRR",
    };
    private static final String[] S_SK1_R = {
        "RRR.....",
        "RRRR....",
        "SSSS....",
        "SSSSS...",
        "SSSSS...",
        "SSSSS...",
        "SSS.....",
        "RRRRR...",
    };
    private static final String[] S_SK2_L = {
        "...RRRRR",
        "...RRRRR",
        "..RRRR..",
        "..BBBB..",
        "..BBBB..",
        ".BBBB...",
        "BBBB....",
        "........",
    };
    private static final String[] S_SK2_R = {
        "RRRRR...",
        "RRRRR...",
        ".RRRR...",
        ".BBBB...",
        ".BBBB...",
        "..BBBB..",
        "..BBBB..",
        "........",
    };

    // ---- 小玩家：跳跃 / 游泳 / 爬杆 / 死亡的下半身 ----
    private static final String[] S_JP_L = {
        "...RRRRR",
        "..RRRRR.",
        "..RRRR..",
        "..BBBB..",
        ".BBBB...",
        "........",
        "........",
        "........",
    };
    private static final String[] S_JP_R = {
        "RRRRR...",
        ".RRRRR..",
        "..RRRR..",
        "..BBBB..",
        "...BBBB.",
        "........",
        "........",
        "........",
    };
    private static final String[] S_SW1_L = {
        "...RRRRR",
        "..RRRRR.",
        "..RRRR..",
        "..BBBB..",
        ".BBBB...",
        "........",
        "........",
        "........",
    };
    private static final String[] S_SW1_R = {
        "RRRRR...",
        ".RRRRR..",
        "..RRRR..",
        "..BBBB..",
        "...BBBB.",
        "........",
        "........",
        "........",
    };
    private static final String[] S_SW2_R = {
        "RRRRR...",
        ".RRRR...",
        "..RRR...",
        "..BBBB..",
        "...BBB..",
        "........",
        "........",
        "........",
    };
    private static final String[] S_SW3_L = {
        "....RRRR",
        "...RRRR.",
        "...RRRR.",
        "..BBBB..",
        "..BBB...",
        "........",
        "........",
        "........",
    };
    private static final String[] S_SW3_R = {
        "RRRR....",
        ".RRRR...",
        ".RRRR...",
        "..BBBB..",
        "...BBB..",
        "........",
        "........",
        "........",
    };
    private static final String[] S_CL1_L = {
        "..BBRRRR",
        "..BBRRR.",
        "..BBRRR.",
        "...RRRR.",
        "...RRRR.",
        "....BBB.",
        "...BBBB.",
        "........",
    };
    private static final String[] S_CL1_R = {
        "RRRR.BB.",
        "RRR..BB.",
        "RRRR....",
        ".RRRR...",
        ".RRRR...",
        ".BBB....",
        "BBBB....",
        "........",
    };
    private static final String[] S_CL2_L = {
        "...RRRR.",
        "...RRRR.",
        "..RRRR..",
        "..RRRR..",
        ".BBBB...",
        ".BBBB...",
        "BBBB....",
        "........",
    };
    private static final String[] S_CL2_R = {
        ".RRRR...",
        ".RRRR...",
        "..RRRR..",
        "..RRRR..",
        "...BBBB.",
        "...BBBB.",
        "....BBBB",
        "........",
    };
    /** 死亡帧上半身：0x9e 一个图块号画左右两格，所以左右对称。 */
    private static final String[] S_K3 = {
        ".BB.....",
        "BRRB....",
        "BRRB....",
        ".BB.....",
        "........",
        "........",
        "........",
        "........",
    };
    /** 死亡帧下半身：0x9f 一个图块号画左右两格，左右对称。 */
    private static final String[] S_K4 = {
        "........",
        "........",
        "........",
        ".BB.....",
        "BRRB....",
        "BRRB....",
        ".BB.....",
        "........",
    };

    /** 全透明块：小玩家上面两行、以及帧里未使用的格。 */
    private static final String[] EMPTY = {
        "........", "........", "........", "........",
        "........", "........", "........", "........",
    };

    static {
        // 大玩家：走路 1/2/3（0x00 / 0x08 / 0x10）
        register(0x00, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, WAIST_L, WAIST_R, LEGA_L, LEGA_R));
        register(0x08, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, WAIST_L, WAIST_R, LEG2_L, LEG2_R));
        register(0x10, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, WAIST_L, WAIST_R, LEGB_L, LEGB_R));
        // 大玩家：滑行（0x18）
        register(0x18, frame(SK1_L, SK1_R, SK2_L, SK2_R, SK3_L, SK3_R, SK4_L, SK4_R));
        // 大玩家：跳跃（0x20）
        register(0x20, frame(HAT_L, HAT_R, JP2_L, JP2_R, JP3_L, JP3_R, JP4_L, JP4_R));
        // 大玩家：游泳 3 帧（0x28 / 0x30 / 0x38）—— 占位复用走路/跳跃部件
        register(0x28, frame(HAT_L, HAT_R, SWU_L, SWU_R, SWM_L, SWM_R, SWL_L, SWL_R));
        register(0x30, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, WAIST_L, SW2_R, SWL_L, SWL_R));
        register(0x38, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, SW3_L, SW3_R, SWL_L, SWL_R));
        // 大玩家：爬杆 1/2（0x40 / 0x48）
        register(0x40, frame(HAT_L, HAT_R, SWU_L, SWU_R, SWM_L, SWM_R, CL1_L, CL1_R));
        register(0x48, frame(HAT_L, HAT_R, TORSO_L, TORSO_R, WAIST_L, WAIST_R, CL2_L, CL2_R));
        // 大玩家：蹲下（0x50）
        register(0x50, frame(EMPTY, EMPTY, HAT_L, HAT_R, CR3_L, CR3_R, CR4, CR4));
        // 大玩家：投掷（0x58）—— 占位复用跳跃上肢 + 走路腿
        register(0x58, frame(HAT_L, HAT_R, SWU_L, SWU_R, SWM_L, SWM_R, LEG2_L, LEG2_R));
        // 大玩家：站立（0xc8）
        register(0xc8, frame(HAT_L, HAT_R, BST2_L, BST2_R, BST3, BST3, BST4, BST4));
        // 生长中间帧（0xc0）
        register(0xc0, frame(EMPTY, EMPTY, HAT_L, HAT_R, BST2_L, BST2_R, GRW, GRW));

        // 小玩家：走路 1/2/3（0x60 / 0x68 / 0x70）
        register(0x60, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_H1_R, S_L1_L, S_L1_R));
        register(0x68, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H2_L, S_H2_R, S_L2_L, S_L2_R));
        register(0x70, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H3_L, S_H2_R, S_L3_L, S_L3_R));
        // 小玩家：滑行（0x78）
        register(0x78, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_SK1_L, S_SK1_R, S_SK2_L, S_SK2_R));
        // 小玩家：跳跃（0x80）
        register(0x80, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_HJ_R, S_JP_L, S_JP_R));
        // 小玩家：游泳 3 帧（0x88 / 0x90 / 0x98）—— 占位复用
        register(0x88, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_H1_R, S_SW1_L, S_SW1_R));
        register(0x90, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_H1_R, S_SW1_L, S_SW2_R));
        register(0x98, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_H1_R, S_SW3_L, S_SW3_R));
        // 小玩家：爬杆 1/2（0xa0 / 0xa8）
        register(0xa0, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H1_L, S_H1_R, S_CL1_L, S_CL1_R));
        register(0xa8, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H3_L, S_H2_R, S_CL2_L, S_CL2_R));
        // 小玩家：死亡（0xb0）
        register(0xb0, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_K3, S_K3, S_K4, S_K4));
        // 小玩家：站立（0xb8）—— 小玩家蹲/投掷也落到这里（GFX_TBL[14]/[15] 原版如此）
        register(0xb8, frame(EMPTY, EMPTY, EMPTY, EMPTY, S_H3_L, S_H2_R, S_STAND, S_STAND));
    }

    /**
     * 把 8 个 8×8 部件拼成一帧 16 宽 × 32 高的字符画（4 行 × 2 列）。
     *
     * <p>顺序与 {@link PlayerSprite#rowTiles} 一致：先第 0 行左、右，再第 1 行……
     */
    private static String[] frame(String[] b0, String[] b1, String[] b2, String[] b3,
                                  String[] b4, String[] b5, String[] b6, String[] b7) {
        String[][] blocks = {b0, b1, b2, b3, b4, b5, b6, b7};
        String[] out = new String[FRAME_H];
        for (int row = 0; row < 4; row++) {
            String[] left = blocks[row * 2];
            String[] right = blocks[row * 2 + 1];
            for (int y = 0; y < TILE; y++) {
                if (left[y].length() != TILE || right[y].length() != TILE) {
                    throw new IllegalStateException("精灵块每行必须是 " + TILE + " 字符："
                            + left[y] + " / " + right[y]);
                }
                out[row * TILE + y] = left[y] + right[y];
            }
        }
        return out;
    }

    /**
     * 按 {@link PlayerSprite#rowTiles} 的图块号，把一帧切成 8 个 8×8 块登记。
     *
     * <p>同一个图块号被多帧引用时必须完全一致（原版 CHR 一个号只有一个图案）。
     * 不一致说明手绘的共用部件画岔了，直接抛异常——这比画出错帧好定位得多。
     */
    private static void register(int gfxOffset, String[] frame) {
        if (frame.length != FRAME_H) {
            throw new IllegalStateException("帧高必须是 " + FRAME_H);
        }
        for (int row = 0; row < 4; row++) {
            int[] tiles = PlayerSprite.rowTiles(gfxOffset, row);
            for (int col = 0; col < 2; col++) {
                int tile = tiles[col];
                if (PlayerSprite.isEmpty(tile)) {
                    continue;
                }
                int[] pat = new int[TILE * TILE];
                for (int y = 0; y < TILE; y++) {
                    String line = frame[row * TILE + y];
                    if (line.length() != FRAME_W) {
                        throw new IllegalStateException("帧宽必须是 " + FRAME_W
                                + "，实际=" + line.length() + " 帧 0x"
                                + Integer.toHexString(gfxOffset));
                    }
                    for (int x = 0; x < TILE; x++) {
                        pat[y * TILE + x] = indexOf(line.charAt(col * TILE + x));
                    }
                }
                int[] prev = PATTERNS.putIfAbsent(tile, pat);
                if (prev != null && !Arrays.equals(prev, pat)) {
                    throw new IllegalStateException(String.format(
                            "图块 $%02x 在两帧里点阵不一致（后登记帧 0x%02x）",
                            tile, gfxOffset));
                }
            }
        }
    }

    /**
     * 取一个 CHR 图块号的 8×8 点阵，64 个调色板索引，行优先。
     *
     * @return 未登记的图块号返回 {@code null}，调用方应跳过（不能画成黑色方块）
     */
    public static int[] pattern(int tileNumber) {
        return PATTERNS.get(tileNumber);
    }

    /** 是否登记过该图块号。 */
    public static boolean hasPattern(int tileNumber) {
        return PATTERNS.containsKey(tileNumber);
    }

    /** 已登记的图块数量（自测用）。 */
    public static int registeredCount() {
        return PATTERNS.size();
    }

    /** 姿势帧宽度（像素）：16 = 2 列 × 8。 */
    public static int frameWidth() {
        return FRAME_W;
    }

    /** 姿势帧高度（像素）：32 = 4 行 × 8。 */
    public static int frameHeight() {
        return FRAME_H;
    }

    /**
     * 把字符转成精灵子调色板索引：{@code .}→0、{@code R}→1、{@code S}→2、{@code B}→3。
     *
     * <p>号码顺序按实际调色板定：地面关精灵子调色板 4 是 {@code $0f,$16,$27,$18}，
     * 即 1 号位红 {@code #b53115}（帽/背带裤）、2 号位橙 {@code #f58a16}（脸/手）、
     * 3 号位橄榄绿 {@code #6d7c00}（头发/鞋）。
     */
    public static int indexOf(char c) {
        return switch (c) {
            case 'R' -> 1;
            case 'S' -> 2;
            case 'B' -> 3;
            default -> 0;
        };
    }
}
