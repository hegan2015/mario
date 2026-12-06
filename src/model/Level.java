package model;

import java.util.List;

/**
 * 一关的元数据与数据（04-detailed-design.md §5）。
 *
 * <p>SMB1 关卡不是手绘瓦片图，而是<b>压缩的对象表</b>（每屏 16 字节，
 * 每字节描述「对象类型 + x/y 坐标」），运行时解压为瓦片。
 *
 * <p><b>必须同时保留原始对象表</b>：瓦片展开后无法还原「何时生成敌人」这类信息，
 * 而这对帧级一致至关重要（§5.2）。
 *
 * <p>P0 阶段只建数据结构，数据由 {@code tools/extract_levels.py} 从 ROM 提取后填入。
 * 在此之前 {@link Level} 实例为空，不可用于运行。
 */
public final class Level {

    /** 背景类型（影响调色板、敌人种类、物理）。 */
    public enum Background {
        OVERWORLD, UNDERGROUND, UNDERWATER, CASTLE
    }

    /** 通关出口类型。 */
    public enum Exit {
        FLAGPOLE, AXE
    }

    private final int world;
    private final int stage;

    private final Background background;
    private final Camera.ScrollLock scrollLockType;
    private final Exit exit;
    private final boolean forceScroll;

    /** 时间限制（倒计时初值）。【待 ROM 核准】 */
    private final int timeLimit;

    /**
     * 玩家进入方式控制 = 原版 {@code PlayerEntranceCtrl}（$0710），取自关卡头第 0 字节 d5-d3
     * （asm:4411-4417 {@code and #%00111000 / lsr ×3}）。它决定出生高度，见
     * {@code PlayerStarting_Y_Pos}（asm:2823-2825）与 asm:2851-2860 的查表逻辑。
     */
    private final int playerEntrance;

    /** 原始对象表（未展开），关卡数据的一手形态。 */
    private final List<byte[]> rawObjectTable;

    private final TileMap tileMap;

    /** 可进入竖管的位置（食人花生成位）。手工构造的关卡为空表。 */
    private final List<AreaDecoder.PipeSpot> pipes;

    /** 滚动锁翻转列（对象 39/40/41），见 {@link AreaDecoder.Result#scrollLockColumns}。 */
    private final List<Integer> scrollLockColumns;

    /** 兼容旧调用：进入方式取 0。仅用于手工构造的测试关卡，真实关卡走下面带 playerEntrance 的重载。 */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, List<byte[]> rawObjectTable, TileMap tileMap) {
        this(world, stage, background, scrollLockType, exit, forceScroll,
                timeLimit, 0, rawObjectTable, tileMap);
    }

    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap) {
        this.world = world;
        this.stage = stage;
        this.background = background;
        this.scrollLockType = scrollLockType;
        this.exit = exit;
        this.forceScroll = forceScroll;
        this.timeLimit = timeLimit;
        this.playerEntrance = playerEntrance;
        this.rawObjectTable = List.copyOf(rawObjectTable);
        this.tileMap = tileMap;
        this.pipes = List.of();
        this.scrollLockColumns = List.of();
    }

    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes) {
        this(world, stage, background, scrollLockType, exit, forceScroll,
                timeLimit, playerEntrance, rawObjectTable, tileMap, pipes, List.of());
    }

    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns) {
        this.world = world;
        this.stage = stage;
        this.background = background;
        this.scrollLockType = scrollLockType;
        this.exit = exit;
        this.forceScroll = forceScroll;
        this.timeLimit = timeLimit;
        this.playerEntrance = playerEntrance;
        this.rawObjectTable = List.copyOf(rawObjectTable);
        this.tileMap = tileMap;
        this.pipes = List.copyOf(pipes);
        this.scrollLockColumns = List.copyOf(scrollLockColumns);
    }

    public int world() { return world; }

    public int stage() { return stage; }

    public Background background() { return background; }

    public Camera.ScrollLock scrollLockType() { return scrollLockType; }

    public Exit exit() { return exit; }

    public boolean forceScroll() { return forceScroll; }

    public int timeLimit() { return timeLimit; }

    /** 玩家进入方式控制（原版 {@code PlayerEntranceCtrl}），决定出生高度。 */
    public int playerEntrance() { return playerEntrance; }

    public List<byte[]> rawObjectTable() { return rawObjectTable; }

    public TileMap tileMap() { return tileMap; }

    /** 可进入竖管的位置，供 {@code PiranhaPlant} 生成（asm:3849-3861）。 */
    public List<AreaDecoder.PipeSpot> pipes() { return pipes; }

    /** 滚动锁翻转列（对象 39/40/41 的列号），空表表示全程自由滚动。 */
    public List<Integer> scrollLockColumns() { return scrollLockColumns; }

    /** 形如 "1-1"。 */
    public String id() {
        return world + "-" + stage;
    }
}
