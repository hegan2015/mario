package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 一局游戏的世界状态与<b>帧循环</b>（02-architecture.md §3）。
 *
 * <p>逻辑步长恒为 1/60，与显示器刷新率无关；{@link #step(Input)} <b>不接受 dt</b>
 * ——这是本项目与 cannon-bee 的刻意不同（04-detailed-design.md §1.3）。
 *
 * <p><b>10 个步骤的顺序即语义，不可随意调整</b>：原版中「先移动再判定」与
 * 「先判定再移动」在某些边界帧结果不同，差分测试会暴露这类偏差。
 *
 * <p>P0 阶段：流程骨架完整可跑，涉及未核准数值的步骤内部抛
 * {@link UnsupportedOperationException}。为让「帧循环顺序」本身可自测，
 * 各步骤都是可覆写方法（见 {@code SelfTest#frameOrder}）。
 */
public class World {

    /** 帧内产生的事件（音效、计分、HUD 变更），由渲染/音频层消费后清空。 */
    public static final class Event {
        public enum Type { SOUND, SCORE, HUD }

        public final Type type;
        public final String detail;

        public Event(Type type, String detail) {
            this.type = type;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return type + ":" + detail;
        }
    }

    public final Player player;
    public final Camera camera;
    public final TileMap tileMap;
    public final Level level;

    /** 敌人列表，顺序即导出顺序（差分测试按固定顺序比对，见 04 §9.2）。 */
    public final List<Enemy> enemies = new ArrayList<>();

    /** 本帧入队的事件。渲染层消费后应清空。 */
    public final List<Event> events = new ArrayList<>();

    /** 帧计数器。从 0 开始，每帧 +1。 */
    private int frame;

    /** 上一帧输入，用于算「按下沿」。 */
    private Input prevInput = Input.NONE;

    /** 本帧输入。 */
    private Input currentInput = Input.NONE;

    public World(Level level) {
        this.level = level;
        this.tileMap = level.tileMap();
        this.camera = new Camera(level.scrollLockType());
        this.player = new Player();
    }

    public int frame() { return frame; }

    public Input currentInput() { return currentInput; }

    public Input prevInput() { return prevInput; }

    /**
     * 单帧推进。顺序严格按 02-architecture.md §3 的 10 步。
     *
     * @param in 本帧输入，本帧内不可变
     */
    public void step(Input in) {
        // 1. 读输入
        stepInput(in);
        // 2. 玩家状态机推进（物理积分 → 碰撞解算 → 状态转移）
        stepPlayer();
        // 3. 摄像机跟随与锁屏
        stepCamera();
        // 4. 瓦片地图滚动（按摄像机边界裁切）
        stepScroll();
        // 5. 敌人逐只推进（各自计时器）
        stepEnemies();
        // 6. 敌人碰撞判定 —— 隔帧生效（需求 R3.2）
        if (shouldResolveEnemyCollision()) {
            stepEnemyCollision();
        }
        // 7. 道具/特效推进
        stepItems();
        // 8. 实体间碰撞（玩家×敌人、玩家×道具、火球×敌人）
        stepEntityCollision();
        // 9. 事件入队（音效、计分、HUD 变更）
        stepEvents();
        // 10. 帧计数 +1
        stepFrameCount();
    }

    // ---- 以下各步骤拆开，便于自测验证「顺序」，也便于后续按需覆写 ----

    protected void stepInput(Input in) {
        prevInput = currentInput;
        currentInput = in == null ? Input.NONE : in;
    }

    protected void stepPlayer() {
        // 未核准时 Player.step 内部会先抛 IllegalStateException
        player.step(currentInput, prevInput, this);
    }

    protected void stepCamera() {
        camera.update(player, tileMap, frame);
    }

    protected void stepScroll() {
        Tuning.requireApproved();
        // 本移植的 TileMap 持有**整关**瓦片数组（见 TileMap 构造），碰撞按世界坐标直接查表，
        // 因此没有原版 Block_Buffer_1/2 那种「有限缓冲需要逐列填装」的动作。
        // 原版缓冲滚动只影响「哪些列已载入」，不影响物理结果；
        // 若后续要做逐字节 RAM 级差分，这里才需要复刻缓冲填装（需 ROM 真值，见 docs/05 §7）。
        // 当前职责：确认物理已放行，避免静默跳过本步骤。
    }

    protected void stepEnemies() {
        for (Enemy e : enemies) {
            if (e.alive()) {
                e.step(this);
            }
        }
    }

    /**
     * 敌人碰撞是否在本帧判定。
     *
     * <p>原版<b>隔帧生效</b>（04-detailed-design.md §4.3）。做成每帧判定会让玩家
     * 在某些帧「意外」受伤或「意外」踩到——这看起来像 bug，但它是原版真实行为。
     */
    protected boolean shouldResolveEnemyCollision() {
        return enemyCollisionOnFrame(frame);
    }

    /** 隔帧规则本体，抽成静态函数作为唯一判定入口，便于自测与后续按关调整。 */
    public static boolean enemyCollisionOnFrame(int frame) {
        return (frame % 2) == 0;
    }

    protected void stepEnemyCollision() {
        // 【待 ROM 核准】P1 实现：玩家×敌人的隔帧判定
    }

    protected void stepItems() {
        // 【待 ROM 核准】P1 实现：道具/特效推进
    }

    protected void stepEntityCollision() {
        // 【待 ROM 核准】P1 实现：玩家×道具、火球×敌人
    }

    protected void stepEvents() {
        // 事件由各步骤直接 events.add(...)，此处留作集中处理（如需排序/去重）
    }

    protected void stepFrameCount() {
        frame++;
    }

    /** 入队一条事件。 */
    public void emit(Event.Type type, String detail) {
        events.add(new Event(type, detail));
    }
}
