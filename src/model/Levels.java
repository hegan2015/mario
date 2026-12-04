package model;

import java.util.List;

/**
 * 真实关卡数据（从 {@code tools/ref/smbdis.asm} 反汇编直接抄录，不含 ROM 文件）。
 *
 * <p>数据来源与指针链（均已逐条核对行号）：
 * <ol>
 *   <li>{@code smbdis.asm:4513} {@code World1Areas: dc.b $25, $29, $c0, $26, $60}，
 *       第一项 {@code $25} 即 1-1 的 {@code AreaPointer}。</li>
 *   <li>{@code smbdis.asm:4360} {@code GetAreaType}：{@code $25 & $60 = $20}，再
 *       {@code asl/rol/rol/rol} → {@code AreaType = 1}（Ground/Overworld）。</li>
 *   <li>{@code smbdis.asm:4381} 低 5 位 {@code $25 & $1f = 5} 作为 {@code AreaAddrsLOffset}。</li>
 *   <li>关卡：{@code AreaDataHOffsets[1] (= 3) + 5 = 8} →
 *       {@code AreaDataAddrLow[8] = <L_GroundArea6}（{@code smbdis.asm:4507}）。</li>
 *   <li>敌人：{@code EnemyAddrHOffsets[1] (= 6) + 5 = 11} →
 *       {@code EnemyDataAddrLow[11] = <E_GroundArea6}（{@code smbdis.asm:4488}）。</li>
 * </ol>
 *
 * <p>1-1 的 {@code AreaType = 1}，因此所有 {@code xxxMetatiles[AreaType]} 取下标 1。
 */
public final class Levels {

    private Levels() {}

    /** {@code smbdis.asm:4360} 由 {@code AreaPointer} 解出的关卡类型（1 = 地面）。 */
    public static final int AREA_TYPE_GROUND = 1;

    /**
     * {@code smbdis.asm:4956} {@code L_GroundArea6}（1-1 关卡对象流，含 2 字节头部）。
     *
     * <p>头部 {@code $50, $21}：timer=1（400 秒）、entrance=2、TerrainControl=1（地面，填 11/12 行）、
     * 背景=2、AreaStyle=0。尾部 {@code $fd} 为终止符。
     */
    public static final byte[] L_GROUND_AREA6 = {
        (byte) 0x50, (byte) 0x21,
        (byte) 0x07, (byte) 0x81, (byte) 0x47, (byte) 0x24, (byte) 0x57, (byte) 0x00,
        (byte) 0x63, (byte) 0x01, (byte) 0x77, (byte) 0x01, (byte) 0xc9, (byte) 0x71,
        (byte) 0x68, (byte) 0xf2, (byte) 0xe7, (byte) 0x73, (byte) 0x97, (byte) 0xfb,
        (byte) 0x06, (byte) 0x83, (byte) 0x5c, (byte) 0x01, (byte) 0xd7, (byte) 0x22,
        (byte) 0xe7, (byte) 0x00, (byte) 0x03, (byte) 0xa7, (byte) 0x6c, (byte) 0x02,
        (byte) 0xb3, (byte) 0x22, (byte) 0xe3, (byte) 0x01, (byte) 0xe7, (byte) 0x07,
        (byte) 0x47, (byte) 0xa0, (byte) 0x57, (byte) 0x06, (byte) 0xa7, (byte) 0x01,
        (byte) 0xd3, (byte) 0x00, (byte) 0xd7, (byte) 0x01, (byte) 0x07, (byte) 0x81,
        (byte) 0x67, (byte) 0x20, (byte) 0x93, (byte) 0x22, (byte) 0x03, (byte) 0xa3,
        (byte) 0x1c, (byte) 0x61, (byte) 0x17, (byte) 0x21, (byte) 0x6f, (byte) 0x33,
        (byte) 0xc7, (byte) 0x63, (byte) 0xd8, (byte) 0x62, (byte) 0xe9, (byte) 0x61,
        (byte) 0xfa, (byte) 0x60, (byte) 0x4f, (byte) 0xb3, (byte) 0x87, (byte) 0x63,
        (byte) 0x9c, (byte) 0x01, (byte) 0xb7, (byte) 0x63, (byte) 0xc8, (byte) 0x62,
        (byte) 0xd9, (byte) 0x61, (byte) 0xea, (byte) 0x60, (byte) 0x39, (byte) 0xf1,
        (byte) 0x87, (byte) 0x21, (byte) 0xa7, (byte) 0x01, (byte) 0xb7, (byte) 0x20,
        (byte) 0x39, (byte) 0xf1, (byte) 0x5f, (byte) 0x38, (byte) 0x6d, (byte) 0xc1,
        (byte) 0xaf, (byte) 0x26,
        (byte) 0xfd,
    };

    /**
     * {@code smbdis.asm:4612} {@code E_GroundArea6}（1-1 敌人对象流），尾部 {@code $ff}。
     *
     * <p>解析由 {@link EnemySpawner} 完成（移植自 {@code smbdis.asm:7887} {@code ProcessEnemyData}）。
     * 敌人<b>不能</b>在关卡装载时一次解成静态列表：成组敌人（{@code $37-$3e}）的坐标取
     * 「生成当帧的屏幕右边界」，必须边滚动边生成。
     */
    public static final byte[] E_GROUND_AREA6 = {
        (byte) 0x1e, (byte) 0xc2, (byte) 0x00, (byte) 0x6b, (byte) 0x06, (byte) 0x8b,
        (byte) 0x86, (byte) 0x63, (byte) 0xb7, (byte) 0x0f, (byte) 0x05, (byte) 0x03,
        (byte) 0x06, (byte) 0x23, (byte) 0x06, (byte) 0x4b, (byte) 0xb7, (byte) 0xbb,
        (byte) 0x00, (byte) 0x5b, (byte) 0xb7, (byte) 0xfb, (byte) 0x37, (byte) 0x3b,
        (byte) 0xb7, (byte) 0x0f, (byte) 0x0b, (byte) 0x1b, (byte) 0x37,
        (byte) 0xff,
    };

    /**
     * 1-1：{@code Level} 实例，瓦片图由 {@link AreaDecoder} 从原始对象流现场展开。
     *
     * <p>同时保留原始对象表 —— 瓦片展开后无法还原「何时生成敌人」等信息（04-detailed-design §5.2）。
     */
    public static Level world11() {
        byte[] area = L_GROUND_AREA6.clone();
        AreaDecoder.Result r = AreaDecoder.decode(area, AREA_TYPE_GROUND);
        return new Level(1, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                timeLimitSeconds(r.timerSetting),
                r.playerEntrance,
                List.of(area, E_GROUND_AREA6.clone()),
                r.tileMap);
    }

    /**
     * 倒计时初值，照 {@code smbdis.asm:2830} {@code GameTimerData: dc.b $20, $04, $03, $02}。
     *
     * <p>{@code GameTimerSetting = 0} 表示「不覆盖」（{@code smbdis.asm:2866} {@code beq ChkOverR}），
     * 故有效值只有 1/2/3 → 400/300/200 秒。1-1 头部 {@code $50} 的 d6-d7 = 1 → 400。
     *
     * <p>【待核准】ROM 还会把最低位数字置 1（{@code smbdis.asm:2871-2874}），
     * 组合出的三位数字语义（4/0/1）需在实现 HUD 倒计时时逐帧核对，此处只记上限秒数。
     */
    static int timeLimitSeconds(int gameTimerSetting) {
        return switch (gameTimerSetting & 0x03) {
            case 1 -> 400;
            case 2 -> 300;
            case 3 -> 200;
            default -> throw new IllegalArgumentException(
                    "GameTimerSetting=0 表示沿用上一关的计时，本关数据不应如此");
        };
    }
}
