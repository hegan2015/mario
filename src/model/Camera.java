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

    /**
     * 边界锁的停止位置（像素），仅 {@link ScrollLock#BOUNDARY} 有意义。
     *
     * <p><b>实际是死路径</b>：原版没有「滚到某个 x 就停」这种静态表——锁屏全部由
     * {@code ScrollLockObject}（对象 39/40/41）沿对象流翻转 {@code ScrollLock} 位实现
     * （asm:3582-3585），本作对应 {@link #lockedByData()}。32 关实测下来
     * {@code ScrollLock.BOUNDARY} 一次也用不到，{@link #setBoundaryStop} 除自测外无调用者。
     * 留着是为 04 文档 §3.2 的四种锁类型留接口，不要误当成「原版有这张表」。
     */
    private int boundaryStop;

    /**
     * 滚动锁翻转列（对象 39/40/41 的列号，按对象流原序）。
     *
     * <p>原版没有「某关锁在哪个 x」这种静态表：{@code ScrollLockObject} 只是
     * {@code ScrollLock = ScrollLock eor #%00000001}（asm:3582-3585），
     * 沿关卡对象流一路翻转。所以锁状态 = 已经过的翻转点个数取奇偶。
     */
    private final java.util.List<Integer> scrollLockColumns;

    public Camera(ScrollLock scrollLockType) {
        this(scrollLockType, java.util.List.of());
    }

    public Camera(ScrollLock scrollLockType, java.util.List<Integer> scrollLockColumns) {
        this.scrollLockType = scrollLockType;
        this.scrollLockColumns = java.util.List.copyOf(scrollLockColumns);
    }

    public int leftBound() { return leftBound; }

    public ScrollLock scrollLockType() { return scrollLockType; }

    public boolean lockedByData() {
        return lockedAtRightEdge();
    }

    /**
     * 本帧是否处于滚动锁定态，照 asm:3343-3347 {@code CheckRear} +
     * asm:3582-3585 {@code ScrollLockObject}。
     *
     * <p>对象在其页号到达渲染器当前页时才执行（{@code AreaObjectPageLoc >= CurrentPageLoc}），
     * 而渲染器当前页就是屏幕右缘所在页，故判定阈值为 {@code (leftBound+255) >>> 8}。
     */
    private boolean lockedAtRightEdge() {
        if (scrollLockColumns.isEmpty()) {
            return false;
        }
        int rightPage = (leftBound + 255) >>> 8;
        boolean on = false;
        for (int column : scrollLockColumns) {
            if ((column >>> 4) <= rightPage) {
                on = !on;                             // eor #%00000001
            }
        }
        return on;
    }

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
        if (lockedAtRightEdge()) {
            return;                                   // asm:5383-5384 锁定态直接跳过整个滚动段
        }
        int screenX = Fixed.px(p.x) - leftBound;
        // 门限判定用上一帧帧末的屏幕相对位置（Player_Pos_ForScroll 的时序，见字段注释）
        int judgeX = prevScreenX >= 0 ? prevScreenX : screenX;
        int amount = scrollAmount(p, judgeX);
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
     *
     * @param judgeX 玩家的屏幕相对位置，取<b>上一帧帧末</b>的值（{@code Player_Pos_ForScroll}）
     */
    private int scrollAmount(Player p, int judgeX) {
        if (judgeX < Tuning.SCROLL_NEAR_LEFT) {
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
        return judgeX >= Tuning.SCROLL_MID ? raw : amount;
    }

    /**
     * 上一帧帧末的玩家屏幕相对位置（像素）。
     *
     * <p>对应原版 {@code Player_Pos_ForScroll}（$0755）：它由 `RenderPlayerSub`
     * （asm:14566 `sta Player_Pos_ForScroll`）在**渲染玩家时**写入，而 `ScrollHandler`
     * （asm:5386/5398 两处 `lda Player_Pos_ForScroll`）跑在这之前，所以滚动判定
     * 用的是**上一帧**的屏幕相对位置，不是本帧移动后的实时值。
     *
     * <p>差这 1 帧会让摄像机整段提前 1 像素起滚（实测 1-1 从静止按右，原版第 48 帧
     * 相机仍为 0、第 49 帧才滚 1；用实时值本作第 48 帧就滚了）。
     *
     * <p>{@code -1} 表示「还没记录过」，此时退化为用实时值（只影响第一帧）。
     */
    private int prevScreenX = -1;

    /** 每帧末记录玩家的屏幕相对位置，供下一帧的滚动判定使用（见 {@link #prevScreenX}）。 */
    void recordPlayerScreenX(Player p) {
        prevScreenX = Fixed.px(p.x) - leftBound;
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
