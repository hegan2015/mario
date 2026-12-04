package model;

/**
 * 关卡寻址：{@code (world, areaNumber)} → area 编号 → 数据表下标。
 *
 * <p>严格移植 {@code smbdis.asm:4369 FindAreaPointer} 与 {@code smbdis.asm:4361 GetAreaType}：
 * <pre>
 *   AreaPointer = AreaAddrOffsets[WorldAddrOffsets[world] + AreaNumber]
 *   AreaType    = (AreaPointer &amp; $60) &gt;&gt; 5
 *   levelIndex  = AreaDataHOffsets[AreaType]  + (AreaPointer &amp; $1f)
 *   enemyIndex  = EnemyAddrHOffsets[AreaType] + (AreaPointer &amp; $1f)
 * </pre>
 *
 * <p><b>AreaType 不是「关卡视觉风格」</b>。它只是 area 编号的高 2 位，用于在四段地址表里
 * 选基址；视觉风格另有 {@code AreaStyle}（关卡头部低 3 位，见 {@code AreaDecoder}）。
 * 两者数值恰好同域（0-3），但来源与语义不同，不可混用。
 *
 * <p>四段的含义由 {@code AreaDataHOffsets} 的基址反推（{@code smbdis.asm:4504}）：
 * <ol>
 *   <li>0 —— 水下（基址 0 → WaterArea1）</li>
 *   <li>1 —— 地面/地上（基址 3 → GroundArea1）</li>
 *   <li>2 —— 地下（基址 25 → UndergroundArea1）</li>
 *   <li>3 —— 城堡（基址 28 → CastleArea1）</li>
 * </ol>
 */
final class AreaAddress {

    private AreaAddress() {}

    /** {@code smbdis.asm:4461}：每个 world 的 area 表在各表内的起始偏移。 */
    private static final int[] WORLD_ADDR_OFFSETS = {
            0, 5, 10, 14, 19, 23, 27, 32,
    };

    /** {@code smbdis.asm:4467}：36 项 = 32 关 + 4 个 bonus 区。 */
    private static final int[] AREA_ADDR_OFFSETS = {
            0x25, 0x29, 0xc0, 0x26, 0x60, // World 1
            0x28, 0x29, 0x01, 0x27, 0x62, // World 2
            0x24, 0x35, 0x20, 0x63,       // World 3
            0x22, 0x29, 0x41, 0x2c, 0x61, // World 4
            0x2a, 0x31, 0x26, 0x62,       // World 5
            0x2e, 0x23, 0x2d, 0x60,       // World 6
            0x33, 0x29, 0x01, 0x27, 0x64, // World 7
            0x30, 0x32, 0x21, 0x65,       // World 8
    };

    /** {@code smbdis.asm:4504} {@code AreaDataHOffsets: dc.b $00, $03, $19, $1c}。 */
    private static final int[] AREA_DATA_H_OFFSETS = {0x00, 0x03, 0x19, 0x1c};

    /** {@code smbdis.asm:4485} {@code EnemyAddrHOffsets: dc.b $1f, $06, $1c, $00}。 */
    private static final int[] ENEMY_ADDR_H_OFFSETS = {0x1f, 0x06, 0x1c, 0x00};

    /** area 类型：水下。 */
    static final int TYPE_WATER = 0;
    /** area 类型：地面/地上。 */
    static final int TYPE_GROUND = 1;
    /** area 类型：地下。 */
    static final int TYPE_UNDERGROUND = 2;
    /** area 类型：城堡。 */
    static final int TYPE_CASTLE = 3;

    /**
     * {@code FindAreaPointer}：取 area 编号。
     *
     * @param worldNumber 0 基（1-1 传 0）
     * @param areaNumber  0 基，可超过「关卡数」——原版 bonus 区也占槽位
     */
    static int areaPointer(int worldNumber, int areaNumber) {
        if (worldNumber < 0 || worldNumber >= WORLD_ADDR_OFFSETS.length) {
            throw new IllegalArgumentException("worldNumber 越界: " + worldNumber);
        }
        int count = areaCount(worldNumber);
        if (areaNumber < 0 || areaNumber >= count) {
            throw new IllegalArgumentException(
                    "areaNumber 越界: " + areaNumber + "（world " + (worldNumber + 1)
                            + " 共 " + count + " 个 area）");
        }
        return AREA_ADDR_OFFSETS[WORLD_ADDR_OFFSETS[worldNumber] + areaNumber] & 0xff;
    }

    /** 该 world 在 {@code AreaAddrOffsets} 里占几项（含 bonus 区槽位）。 */
    static int areaCount(int worldNumber) {
        int end = (worldNumber == WORLD_ADDR_OFFSETS.length - 1)
                ? AREA_ADDR_OFFSETS.length
                : WORLD_ADDR_OFFSETS[worldNumber + 1];
        return end - WORLD_ADDR_OFFSETS[worldNumber];
    }

    /** {@code GetAreaType}：{@code (ptr & $60) >> 5}。 */
    static int areaType(int areaPointer) {
        return (areaPointer & 0x60) >> 5;
    }

    /** area 编号 → {@link LevelData#LEVELS} 下标。 */
    static int levelIndex(int areaPointer) {
        return AREA_DATA_H_OFFSETS[areaType(areaPointer)] + (areaPointer & 0x1f);
    }

    /** area 编号 → {@link LevelData#ENEMY} 下标。 */
    static int enemyIndex(int areaPointer) {
        return ENEMY_ADDR_H_OFFSETS[areaType(areaPointer)] + (areaPointer & 0x1f);
    }

    /** 取关卡对象流（防御性拷贝，避免调用方改动静态数据）。 */
    static byte[] levelData(int areaPointer) {
        return LevelData.LEVELS[levelIndex(areaPointer)].clone();
    }

    /** 取敌人对象流。 */
    static byte[] enemyData(int areaPointer) {
        return LevelData.ENEMY[enemyIndex(areaPointer)].clone();
    }
}
