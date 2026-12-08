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

    /** 时间限制（倒计时初值）。值来自 {@code GameTimerData}（smbdis.asm:2830），见 {@code LevelLoader.timeLimitSeconds}。 */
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
    /** 传输区入口列（对象 39 的子集），见 {@link AreaDecoder.Result#warpZoneColumns}。 */
    private final List<Integer> warpZoneColumns;
    /** 循环命令列（对象 45），见 {@link AreaDecoder.Result#loopColumns}。 */
    private final List<Integer> loopColumns;
    /**
     * 区域类型 0-3（水面/地面/地下/城堡），来自 AreaPointer 的 d6-d5。
     * 定 {@code WarpZoneControl} 时要用（asm:3571-3575 判 {@code AreaType == 1}）。
     * 手工构造的关卡默认 1（地面）。
     */
    private final int areaType;
    /**
     * 本区编号（原版 {@code AreaPointer}，$06d5）：d6-d5 是区域类型、低 5 位是区序号。
     *
     * <p>管道进入 / 换区要拿它当加载目标（asm:5711-5717 {@code ChgAreaMode} 之后
     * {@code GetAreaDataAddrs} 用的就是这一字节）。-1 表示未知——手工构造的测试关卡
     * 没有这个字节，{@link World} 会退回 {@link LevelLoader#areaPointer(int, int)} 推算。
     */
    private final int areaPointer;
    /** 行 13 疯狂生成器的调度表，见 {@link AreaDecoder.Result#frenzySchedule}。 */
    private final List<Frenzy.Entry> frenzySchedule;

    /** 本关是否<b>真的落下</b>了隐藏 1-up 块（即解码时 {@code Hidden1UpFlag} 非零且数据里有该对象）。 */
    private final boolean hidden1UpBlock;

    /**
     * 背景配色控制（原版 {@code BackgroundColorCtrl}，$0744）。0 = 按背景类型取色；
     * 4-7 = 改用 {@code BackgroundColors} 的后 4 项（asm:1427-1429）。
     *
     * <p>用途见 {@link AreaDecoder.Result#backgroundColorCtrl}：它决定天空色，
     * 还会外加一套地面组配色（5 白天地面组 / 6 夜天地面组 / 7 城堡组）。
     * 手工构造的关卡为 0。
     */
    private final int backgroundColorCtrl;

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
        this.warpZoneColumns = List.of();
        this.loopColumns = List.of();
        this.areaType = 1;
        this.frenzySchedule = List.of();
        this.hidden1UpBlock = false;
        this.backgroundColorCtrl = 0;
        this.areaPointer = -1;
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
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns, false);
    }

    /**
     * @param hidden1UpBlock 本关是否<b>真的落下</b>了隐藏 1-up 块。落不落由
     *                       {@code Hidden1UpFlag} 决定，见
     *                       {@link AreaDecoder#decode(byte[], int, boolean)}；
     *                       原版块渲染后会把标志清零（asm:4176-4177），
     *                       所以它是「标志是否已被本关吃掉」的判据。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock) {
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns,
                hidden1UpBlock, 0);
    }

    /**
     * @param backgroundColorCtrl 原版 {@code BackgroundColorCtrl}：0 = 按背景类型取色，
     *                            4-7 = 用 {@code BackgroundColors} 后 4 项。见
     *                            {@link AreaDecoder.Result#backgroundColorCtrl}。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock, int backgroundColorCtrl) {
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns,
                hidden1UpBlock, backgroundColorCtrl, List.of());
    }

    /**
     * @param frenzySchedule 行 13 疯狂生成器（{@code $14/$17/$18}）的调度表，
     *                       见 {@link AreaDecoder.Result#frenzySchedule}。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock, int backgroundColorCtrl,
                 List<Frenzy.Entry> frenzySchedule) {
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns,
                hidden1UpBlock, backgroundColorCtrl, frenzySchedule, List.of(), List.of(), 1);
    }

    /**
     * 不带循环命令列的旧签名，保留给自测里手工造关卡的场景（默认无 45 号对象）。
     *
     * @param warpZoneColumns 传输区入口列（对象 39），见 {@link AreaDecoder.Result#warpZoneColumns}。
     * @param areaType        区域类型 0-3，来自 AreaPointer 的 d6-d5。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock, int backgroundColorCtrl,
                 List<Frenzy.Entry> frenzySchedule,
                 List<Integer> warpZoneColumns, int areaType) {
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns,
                hidden1UpBlock, backgroundColorCtrl, frenzySchedule,
                warpZoneColumns, List.of(), areaType);
    }

    /**
     * @param warpZoneColumns 传输区入口列（对象 39），见 {@link AreaDecoder.Result#warpZoneColumns}。
     * @param loopColumns     循环命令列（对象 45），见 {@link AreaDecoder.Result#loopColumns}。
     * @param areaType        区域类型 0-3，来自 AreaPointer 的 d6-d5。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock, int backgroundColorCtrl,
                 List<Frenzy.Entry> frenzySchedule,
                 List<Integer> warpZoneColumns, List<Integer> loopColumns, int areaType) {
        this(world, stage, background, scrollLockType, exit, forceScroll, timeLimit,
                playerEntrance, rawObjectTable, tileMap, pipes, scrollLockColumns,
                hidden1UpBlock, backgroundColorCtrl, frenzySchedule,
                warpZoneColumns, loopColumns, areaType, -1);
    }

    /**
     * @param areaPointer 本区编号（原版 {@code AreaPointer}），见 {@link #areaPointer()}。
     *                    管道换区拿它当加载目标；手工构造的关卡传 -1，由 {@link World} 推算。
     */
    public Level(int world, int stage, Background background,
                 Camera.ScrollLock scrollLockType, Exit exit, boolean forceScroll,
                 int timeLimit, int playerEntrance,
                 List<byte[]> rawObjectTable, TileMap tileMap,
                 List<AreaDecoder.PipeSpot> pipes, List<Integer> scrollLockColumns,
                 boolean hidden1UpBlock, int backgroundColorCtrl,
                 List<Frenzy.Entry> frenzySchedule,
                 List<Integer> warpZoneColumns, List<Integer> loopColumns, int areaType,
                 int areaPointer) {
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
        this.warpZoneColumns = List.copyOf(warpZoneColumns);
        this.loopColumns = List.copyOf(loopColumns);
        this.areaType = areaType;
        this.frenzySchedule = List.copyOf(frenzySchedule);
        this.hidden1UpBlock = hidden1UpBlock;
        this.backgroundColorCtrl = backgroundColorCtrl;
        this.areaPointer = areaPointer;
    }

    public int world() { return world; }

    public int stage() { return stage; }

    public Background background() { return background; }

    /** 背景配色控制（原版 {@code BackgroundColorCtrl}）：0 = 按背景类型取色，4-7 = 另用一套。 */
    public int backgroundColorCtrl() { return backgroundColorCtrl; }

    public Camera.ScrollLock scrollLockType() { return scrollLockType; }

    public Exit exit() { return exit; }

    public boolean forceScroll() { return forceScroll; }

    public int timeLimit() { return timeLimit; }

    /** 玩家进入方式控制（原版 {@code PlayerEntranceCtrl}），决定出生高度。 */
    public int playerEntrance() { return playerEntrance; }

    public List<byte[]> rawObjectTable() { return rawObjectTable; }

    /**
     * 本关是否<b>真的落下</b>了隐藏 1-up 块（asm:3505 {@code Hidden1UpBlock}）。
     *
     * <p>它同时是「{@code Hidden1UpFlag} 是否已被本关吃掉」的判据：原版块渲染时就把
     * 标志清零（asm:4176-4177），标志为 0 时则连瓦片都不写。
     */
    public boolean hasHidden1UpBlock() { return hidden1UpBlock; }

    public TileMap tileMap() { return tileMap; }

    /**
     * 按本区原始数据<b>重新铺一遍瓦片</b>，照原版「关卡重进由 AreaParser 重建关卡数据」
     * 的效果（asm:4531 {@code InitializeArea} 的链内任务 4）。
     *
     * <p>为什么必须有：原版死亡重进会把整个区重新解析一遍，于是<b>顶碎的砖、顶过的
     * 问号块、吃掉的金币全部复原</b>；本作的 {@link World#respawn()} 早先只把玩家摆回
     * 出生点、瓦片留着上一局的残状态。实测后果（1-1 jumpright 第 2 段）：段首问号块已是
     * 「已用」实心块，玩家跳到顶点用头顶它时本作走实心分支把 vy 弹成 {@code $01}，
     * 原版走可顶块分支置 {@code $00} → 顶点少停一帧 → 从那帧起逐帧分叉。
     *
     * <p>手工构造的测试关卡（{@code rawObjectTable} 为空）直接返回 {@code false}，
     * 其瓦片由测试自己填，不该被覆盖。
     *
     * @return 是否真的重建了（手工关卡返回 false）
     */
    public boolean resetTerrain() {
        if (rawObjectTable.isEmpty()) {
            return false;
        }
        AreaDecoder.Result r = AreaDecoder.decode(rawObjectTable.get(0), areaType, hidden1UpBlock);
        tileMap.copyFrom(r.tileMap);
        return true;
    }

    /** 可进入竖管的位置，供 {@code PiranhaPlant} 生成（asm:3849-3861）。 */
    public List<AreaDecoder.PipeSpot> pipes() { return pipes; }

    /** 滚动锁翻转列（对象 39/40/41 的列号），空表表示全程自由滚动。 */
    public List<Integer> scrollLockColumns() { return scrollLockColumns; }
    /** 传输区入口列（对象 39 的子集）。 */
    public List<Integer> warpZoneColumns() { return warpZoneColumns; }

    /** 循环命令列（对象 45），只出现在 4-4 / 7-4 / 8-4。{@link World#stepLoopCommand} */
    public List<Integer> loopColumns() { return loopColumns; }
    /** 区域类型 0-3（水面/地面/地下/城堡）。 */
    public int areaType() { return areaType; }

    /** 本区编号（原版 {@code AreaPointer}，$06d5）；-1 = 未知（手工构造的关卡）。 */
    public int areaPointer() { return areaPointer; }

    /** 行 13 疯狂生成器的调度表（{@code $14/$17/$18}），见 {@link Frenzy}。 */
    public List<Frenzy.Entry> frenzySchedule() { return frenzySchedule; }

    /** 形如 "1-1"。 */
    public String id() {
        return world + "-" + stage;
    }
}
