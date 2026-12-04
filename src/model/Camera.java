package model;

/**
 * 摄像机与锁屏（02-architecture.md §4.5、04-detailed-design.md §3）。
 *
 * <p>原版摄像机不是简单的「跟随玩家」：常规关只允许向右滚动，
 * 锁屏规则有 8 种、各关不同，地下/城堡关行为特殊。
 *
 * <p><b>锁屏类型必须逐关显式记录</b>（见 {@link Level#scrollLockType()}），
 * 不能全局统一——这是「32 关完全一致」的主要差异来源之一。
 */
public final class Camera {

    /** 锁屏规则类型（04-detailed-design.md §3.2 列的四种，实际共 8 种，待 ROM 枚举完整）。 */
    public enum ScrollLock {
        /** 自由跟随（仅向右）。 */
        NONE,
        /** 滚动到关卡数据记录的某个 x 后停止。 */
        BOUNDARY,
        /** 玩家越过屏宽 N 倍后停。 */
        SCREEN_MULTIPLE,
        /** 某些区域完全锁定（如城堡关）。 */
        FORCED
    }

    /** 当前左边界（像素）。原点为关卡左端。 */
    private int leftBound;

    /** 本关的锁屏类型，由关卡数据决定。 */
    private final ScrollLock scrollLockType;

    /** 边界锁的停止位置（像素），仅 {@link ScrollLock#BOUNDARY} 有意义。【待 ROM 核准】 */
    private int boundaryStop;

    public Camera(ScrollLock scrollLockType) {
        this.scrollLockType = scrollLockType;
    }

    public int leftBound() { return leftBound; }

    public ScrollLock scrollLockType() { return scrollLockType; }

    /**
     * 每帧跟随与锁屏。
     *
     * <p>算法结构（04-detailed-design.md §3.1）：
     * <pre>
     * 若 player.x - camera.left > 阈值: camera.left = player.x - 阈值
     * camera.left = max(camera.left, 新值)   // 永不回退
     * </pre>
     *
     * <p>P0 只有结构，阈值等数值待核准。
     */
    public void update(Player p, TileMap map, int frame) {
        Tuning.requireApproved();
        if (scrollLockType == ScrollLock.FORCED) {
            return;                                   // asm:5385 ScrollLock 非零，全程禁滚
        }
        int screenX = Fixed.px(p.x) - leftBound;
        int amount = scrollAmount(p, screenX);
        if (amount <= 0) {
            return;
        }
        int next = leftBound + amount;
        if (scrollLockType == ScrollLock.BOUNDARY) {
            next = Math.min(next, boundaryStop);      // 滚到关卡记录的位置就停
        }
        if (next > leftBound) {
            leftBound = next;                         // asm:5411 摄像机永不回退
        }
    }

    /**
     * asm:5388-5403 算本帧滚动量，0 表示不滚。
     *
     * <p>顺序要害：先判「玩家在屏幕哪一侧」，再按位移量递减——
     * 位移 $01 时原样用，$02 及以上才减 1（{@code dey / iny / cpy #$02 / bcc}）。
     */
    private int scrollAmount(Player p, int screenX) {
        if (screenX < Tuning.SCROLL_NEAR_LEFT) {
            return 0;                                 // 玩家还在屏幕左侧，不滚
        }
        if (p.sideCollisionTimer != 0) {
            return 0;                                 // 顶墙计时器未到期，防抖动
        }
        int raw = p.xScroll;
        if (raw <= 0) {
            return 0;                                 // 向左或零位移，不滚
        }
        int amount = raw == 1 ? 1 : raw - 1;
        return screenX >= Tuning.SCROLL_MID ? raw : amount;
    }

    /** 仅用于测试与关卡加载。 */
    /** 设定 BOUNDARY 锁的停止位置（由关卡数据填入）。 */
    void setBoundaryStop(int px) {
        this.boundaryStop = px;
    }

    void setLeftBound(int px) {
        this.leftBound = px;
    }
}
