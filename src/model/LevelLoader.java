package model;

import java.util.List;

/**
 * 32 关加载：把 {@code (world, stage)} 解析成 area 编号，再用 {@link AreaAddress}
 * 找到关卡/敌人对象流并解码。
 *
 * <p>源出 {@code smbdis.asm:5484} 起的关卡推进与 {@code smbdis.asm:4369}
 * {@code FindAreaPointer}。
 */
public final class LevelLoader {

    public static final int WORLDS = 8;
    public static final int STAGES = 4;

    /**
     * 半程点页号表，照 asm:2897-2905 {@code HalfwayPageNybbles}（16 字节＝8 世界 ×2）。
     *
     * <p>每个世界两个字节，前一字节管区 -1/-2，后一字节管区 -3/-4；
     * 区内再看奇偶取高/低半字节（asm:2927-2936）。世界 8 全为 {@code $00}，
     * 即原版世界 8 没有半程点，死亡一律从头开始。
     */
    private static final int[] HALFWAY_PAGE_NYBBLES = {
        0x56, 0x40,   // 世界 1：1-1=5, 1-2=6 | 1-3=4, 1-4=0
        0x65, 0x70,   // 世界 2：2-1=6, 2-2=5 | 2-3=7, 2-4=0
        0x66, 0x40,   // 世界 3：6,6 | 4,0
        0x66, 0x40,   // 世界 4
        0x66, 0x40,   // 世界 5
        0x66, 0x60,   // 世界 6：6,6 | 6,0
        0x65, 0x70,   // 世界 7：6,5 | 7,0
        0x00, 0x00,   // 世界 8：无半程点
    };

    private LevelLoader() {}

    /**
     * 某关的半程点页号（原版 {@code HalfwayPageNybbles} 查表结果），0 表示无半程点。
     *
     * <p>移植自 asm:2920-2941 {@code PlayerLoseLife} 的查表段：
     * <pre>
     * 偏移 = WorldNumber*2 + (LevelNumber &amp; 2 ? 1 : 0)   // 两者都是 0 基
     * 字节 = 表[偏移]
     * 区号为偶（-2/-4）取低半字节，为奇（-1/-3）取高半字节
     * </pre>
     *
     * <p>注意这里<b>只算表值</b>，不代表本次死亡真的从半程点重生——还要比当前相机页，
     * 见 {@link World#respawn()}。
     */
    public static int halfwayPage(int world, int stage) {
        int worldIdx = world - 1;                 // asm:630 World1 = 0
        int levelIdx = stage - 1;                 // asm:638 Level1 = 0
        int offset = worldIdx * 2 + ((levelIdx & 2) != 0 ? 1 : 0);
        int b = HALFWAY_PAGE_NYBBLES[offset];
        return ((levelIdx & 1) != 0) ? (b & 0x0f) : ((b >>> 4) & 0x0f);
    }

    /**
     * 某世界有几个 area（含 bonus）。
     *
     * <p>世界 1/2/4/7 是 5 个：index 1 为 pipe intro（{@code $29}），关卡落在 0/2/3/4；
     * 世界 3/5/6/8 是 4 个，与关卡 1:1 对应。
     */
    public static int areaCount(int world) {
        return AreaAddress.areaCount(world - 1);
    }

    /** (world, stage)（均 1 起）→ 世界内 area 序号。 */
    public static int areaNumber(int world, int stage) {
        if (world < 1 || world > WORLDS || stage < 1 || stage > STAGES) {
            throw new IllegalArgumentException("关卡越界：" + world + "-" + stage);
        }
        if (areaCount(world) == 5) {
            // index 1 是 pipe intro，不是关卡
            return stage == 1 ? 0 : stage;
        }
        return stage - 1;
    }

    /** (world, stage) → area 编号（含类型位与低 5 位偏移）。 */
    public static int areaPointer(int world, int stage) {
        return AreaAddress.areaPointer(world - 1, areaNumber(world, stage));
    }

    /** 关卡面的背景类型，取自 area 编号的高 2 位。 */
    public static Level.Background backgroundOf(int areaType) {
        return switch (areaType) {
            case 0 -> Level.Background.UNDERWATER;
            case 2 -> Level.Background.UNDERGROUND;
            case 3 -> Level.Background.CASTLE;
            default -> Level.Background.OVERWORLD;
        };
    }

    /** 加载指定关卡。默认按「隐藏 1-up 标志为真」解码（开局状态，asm:1042）。 */
    public static Level load(int world, int stage) {
        return load(world, stage, true);
    }

    /**
     * @param hidden1Up 原版 {@code Hidden1UpFlag} 是否非零。为假时关卡数据里的隐藏 1-up 块
     *                  对象整块不落下（asm:4173-4177），玩家既看不见也撞不到。
     */
    public static Level load(int world, int stage, boolean hidden1Up) {
        return loadByPointer(world - 1, areaPointer(world, stage), stage, hidden1Up);
    }

    /**
     * 按原版 {@code AreaPointer} 加载一个区，供管道换区使用。
     *
     * <p>出处 asm:5711-5717 {@code ChgAreaMode}：换区时只是把
     * {@code AltEntranceControl} 置成进入方式、然后让主循环按<b>当前</b>
     * {@code AreaPointer} 重新解压关卡——那一字节由对象流的行 $0e 改写（asm:8022-8040）。
     * 所以奖励区「从哪来回哪去」不是特例代码，而是奖励区自己的对象流里写着回主区的指针。
     *
     * @param worldNumber 0 基世界号（原版 {@code WorldNumber}）
     * @param areaPointer 目标区编号：d6-d5 区域类型，低 5 位区序号
     * @param stage       这个 Level 记成第几关：奖励区沿用来源关的 stage，
     *                    这样半程点表、命数显示、区域配乐都与原版同源
     * @param hidden1Up   原版 {@code Hidden1UpFlag} 是否非零
     */
    public static Level loadByPointer(int worldNumber, int areaPointer, int stage,
                                      boolean hidden1Up) {
        int type = AreaAddress.areaType(areaPointer);
        byte[] area = LevelData.LEVELS[AreaAddress.levelIndex(areaPointer)].clone();
        byte[] enemy = LevelData.ENEMY[AreaAddress.enemyIndex(areaPointer)].clone();

        AreaDecoder.Result r = AreaDecoder.decode(area, type, hidden1Up);
        return new Level(worldNumber + 1, stage, backgroundOf(type),
                Camera.ScrollLock.NONE,
                type == 3 ? Level.Exit.AXE : Level.Exit.FLAGPOLE,
                false,
                timeLimitSeconds(r.timerSetting),
                r.playerEntrance,
                List.of(area, enemy),
                r.tileMap,
                r.pipes,
                r.scrollLockColumns,
                r.hidden1UpBlocks > 0,
                r.backgroundColorCtrl,
                r.frenzySchedule,
                r.warpZoneColumns,
                r.loopColumns,
                type,
                areaPointer);
    }

    /** 全部 32 关。 */
    public static List<Level> all() {
        List<Level> out = new java.util.ArrayList<>(WORLDS * STAGES);
        for (int w = 1; w <= WORLDS; w++) {
            for (int s = 1; s <= STAGES; s++) {
                out.add(load(w, s));
            }
        }
        return out;
    }

    /**
     * 倒计时初值，照 {@code smbdis.asm:2830} {@code GameTimerData}。
     *
     * <p>{@code 0} 表示不覆盖（{@code smbdis.asm:2866}），有效值 1/2/3 → 400/300/200。
     */
    static int timeLimitSeconds(int gameTimerSetting) {
        return switch (gameTimerSetting & 0x03) {
            case 1 -> 400;
            case 2 -> 300;
            case 3 -> 200;
            default -> 400;
        };
    }
}
