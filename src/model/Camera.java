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
        throw new UnsupportedOperationException("P1 实现：摄像机跟随与锁屏");
    }

    /** 仅用于测试与关卡加载。 */
    void setLeftBound(int px) {
        this.leftBound = px;
    }
}
