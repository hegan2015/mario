package model;

/**
 * 全部可调数值的<b>唯一</b>出处（02-architecture.md §2、04-detailed-design.md 开篇铁律）。
 *
 * <p><b>本类的当前状态：结构已建，数值全部未填。</b>
 * 阶段 P0 只做骨架，按需求 R7.3「没有 ROM 就填数值等于编造」，
 * 所有物理常量保持占位值 {@link #PENDING}，并附 {@code 【待 ROM 核准】} 标记。
 *
 * <p><b>防误用保护：</b>未核准时调用 {@link #requireApproved()} 会抛异常。
 * 这样即使有人写了物理代码，跑起来也会立刻炸掉，而不是拿 0 当真实值
 * 跑出一条看似正常、实则全错的轨迹。
 *
 * <p>核准流程（拿到 ROM 后）：
 * <ol>
 *   <li>对 ROM 做 SHA-1，写入 {@code tools/rom.sha1}，同时回填 {@link #ROM_SHA1}；</li>
 *   <li>逐个常量从反汇编核准，填入值，把注释里的地址补全；</li>
 *   <li>全部填完后把 {@link #ROM_APPROVED} 置 true —— 这是唯一放行开关。</li>
 * </ol>
 */
public final class Tuning {

    private Tuning() {}

    // ==================== 元信息 ====================

    /**
     * 是否已从 ROM 核准全部数值。P0 阶段恒为 false。
     * <p>这是防线：false 时任何物理运算都不许进行。
     */
    public static final boolean ROM_APPROVED = false;

    /** 基线 ROM（NES PRG0）的 SHA-1。【待 ROM 核准】填 40 位十六进制。 */
    public static final String ROM_SHA1 = "";

    /** 未核准时使用的占位值。用极小负数而非 0，便于在日志里一眼认出「这没填」。 */
    public static final int PENDING = Integer.MIN_VALUE;

    /** 逻辑帧率。由 NES NTSC 制式决定，非待核准项（需求 R2.1：逻辑步长恒 1/60）。 */
    public static final int FPS = 60;

    /** 未核准时抛异常。物理代码的第一步就该调它。 */
    public static void requireApproved() {
        if (!ROM_APPROVED) {
            throw new IllegalStateException(
                    "Tuning 数值尚未从 ROM 核准（ROM_APPROVED=false）。"
                            + "按需求 R7.3，不得用占位值运行物理逻辑。");
        }
    }

    // ==================== 玩家水平运动 ====================
    // 出处：04-detailed-design.md §2.2（地面/空中 × 走/跑 四组加速度 + 摩擦 + 反向惩罚）
    // 全部【待 ROM 核准】

    /** 地面按住走时每帧加速度（定点/帧²）。【待 ROM 核准】 */
    public static final int ACC_GROUND_WALK = PENDING;

    /** 地面按住跑时每帧加速度（定点/帧²）。【待 ROM 核准】 */
    public static final int ACC_GROUND_RUN = PENDING;

    /** 空中按住走时每帧加速度（定点/帧²）。【待 ROM 核准】 */
    public static final int ACC_AIR_WALK = PENDING;

    /** 空中按住跑时每帧加速度（定点/帧²）。【待 ROM 核准】 */
    public static final int ACC_AIR_RUN = PENDING;

    /** 走路最大速度（定点/帧）。【待 ROM 核准】 */
    public static final int MAX_WALK = PENDING;

    /** 跑动最大速度（定点/帧）。【待 ROM 核准】 */
    public static final int MAX_RUN = PENDING;

    /** 松手后的摩擦减速度（定点/帧²）。【待 ROM 核准】 */
    public static final int FRICTION = PENDING;

    /** 反向（SKID）时的减速度，比普通摩擦更强（定点/帧²）。【待 ROM 核准】 */
    public static final int SKID_DECEL = PENDING;

    /** 超过最大速度后每秒回拉的减速度（原版有轻微超速余量）。【待 ROM 核准】 */
    public static final int OVERSPEED_DECEL = PENDING;

    // ==================== 玩家跳跃 ====================
    // 出处：04-detailed-design.md §2.3（初速与水平速度相关 + 按住加成 + 非对称重力）
    // 全部【待 ROM 核准】

    /** 起跳纵向初速的基准值。【待 ROM 核准】 */
    public static final int JUMP_INIT = PENDING;

    /** 起跳初速随水平速度增加的比例系数。【待 ROM 核准】 */
    public static final int JUMP_INIT_VX_FACTOR = PENDING;

    /** 按住 A 时每帧额外的上升加成。【待 ROM 核准】 */
    public static final int JUMP_HOLD_BONUS = PENDING;

    /** 上升阶段重力。【待 ROM 核准】 */
    public static final int GRAVITY_RISE = PENDING;

    /** 下落阶段重力（大于上升阶段）。【待 ROM 核准】 */
    public static final int GRAVITY_FALL = PENDING;

    /** 下落终端速度（上限）。【待 ROM 核准】 */
    public static final int MAX_FALL = PENDING;

    // ==================== 碰撞与尺寸 ====================
    // 全部【待 ROM 核准】

    /** 小 Mario 碰撞盒宽（像素）。【待 ROM 核准】 */
    public static final int BOX_SMALL_W = PENDING;

    /** 小 Mario 碰撞盒高（像素）。【待 ROM 核准】 */
    public static final int BOX_SMALL_H = PENDING;

    /** 大/火 Mario 碰撞盒宽（像素）。【待 ROM 核准】 */
    public static final int BOX_BIG_W = PENDING;

    /** 大/火 Mario 碰撞盒高（像素）。【待 ROM 核准】 */
    public static final int BOX_BIG_H = PENDING;

    // ==================== 摄像机 ====================
    // 出处：04-detailed-design.md §3（只向右滚动 + 多种锁屏）
    // 全部【待 ROM 核准】

    /** 玩家 x 距屏幕左缘超过此阈值才推动摄像机（定点）。【待 ROM 核准】 */
    public static final int CAMERA_FOLLOW_MARGIN = PENDING;

    /** 一屏宽度（像素）。值来自需求 P-02「渲染 256×240 逻辑分辨率」，非待核准项：NES 分辨率为公开硬件规格。 */
    public static final int SCREEN_W = 256;

    /** 屏幕高度（像素）。值来自需求 P-02，同 {@link #SCREEN_W}。 */
    public static final int SCREEN_H = 240;

    /**
     * 逻辑瓦片边长（像素）。256/16 = 16 列、240/16 = 15 行，与 NES 版面吻合。
     *
     * <p><b>注意区分两级尺寸</b>：{@code ChrSheet.TILE_SIZE}=8 是图形 pattern（CHR）尺寸，
     * 本常量 16 是<b>逻辑瓦片</b>尺寸（由 4 个 8×8 pattern 拼成）。
     * 把两者混用会让版面整体缩成 1/4，是常见错误。
     *
     * <p>该值是版面几何推导（P-02 分辨率 ÷ 16 列），非物理手感常量；仍标待核准是因为
     * 原版对象表的格子尺寸需与 ROM 提取结果交叉核对。
     */
    public static final int TILE = 16;

    /** 瓦片缓冲屏数（当前屏 + 邻接屏，必须与原版一致）。【待 ROM 核准】 */
    public static final int TILE_BUFFER_SCREENS = PENDING;

    // ==================== 周期与延迟 ====================
    // 全部【待 ROM 核准】

    /** 变身冻结帧数。【待 ROM 核准】 */
    public static final int TRANSFORM_FREEZE_FRAMES = PENDING;

    /** 受伤后无敌帧数。【待 ROM 核准】 */
    public static final int INVULNERABLE_FRAMES = PENDING;

    /** 死亡动画帧数。【待 ROM 核准】 */
    public static final int DEATH_ANIM_FRAMES = PENDING;
}
