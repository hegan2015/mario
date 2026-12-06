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

    private LevelLoader() {}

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

    /** 加载指定关卡。 */
    public static Level load(int world, int stage) {
        int ptr = areaPointer(world, stage);
        int type = AreaAddress.areaType(ptr);
        byte[] area = LevelData.LEVELS[AreaAddress.levelIndex(ptr)].clone();
        byte[] enemy = LevelData.ENEMY[AreaAddress.enemyIndex(ptr)].clone();

        AreaDecoder.Result r = AreaDecoder.decode(area, type);
        return new Level(world, stage, backgroundOf(type),
                Camera.ScrollLock.NONE,
                type == 3 ? Level.Exit.AXE : Level.Exit.FLAGPOLE,
                false,
                timeLimitSeconds(r.timerSetting),
                r.playerEntrance,
                List.of(area, enemy),
                r.tileMap,
                r.pipes,
                r.scrollLockColumns);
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
