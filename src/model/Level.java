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

    /** 原始对象表（未展开），关卡数据的一手形态。 */
    private final List<byte[]> rawObjectTable;

    private final TileMap tileMap;

    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, List<byte[]> rawObjectTable, TileMap tileMap) {
        this.world = world;
        this.stage = stage;
        this.background = background;
        this.scrollLockType = scrollLockType;
        this.exit = exit;
        this.forceScroll = forceScroll;
        this.timeLimit = timeLimit;
        this.rawObjectTable = List.copyOf(rawObjectTable);
        this.tileMap = tileMap;
    }

    public int world() { return world; }

    public int stage() { return stage; }

    public Background background() { return background; }

    public Camera.ScrollLock scrollLockType() { return scrollLockType; }

    public Exit exit() { return exit; }

    public boolean forceScroll() { return forceScroll; }

    public int timeLimit() { return timeLimit; }

    public List<byte[]> rawObjectTable() { return rawObjectTable; }

    public TileMap tileMap() { return tileMap; }

    /** 形如 "1-1"。 */
    public String id() {
        return world + "-" + stage;
    }
}
