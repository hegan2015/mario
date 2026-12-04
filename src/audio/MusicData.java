package audio;

/**
 * SMB1 音乐数据，逐字节抄自 smbdis.asm。
 *
 * <p><b>数据格式</b>（asm:15142 {@code Dump_Freq_Regs} 反推验证）：
 * <ul>
 *   <li>音乐流每个字节：bit7 置位 = <b>长度字节</b>，清位 = <b>音符</b>；</li>
 *   <li>音符值 N 直接作为 {@link #FREQ} 的偏移：高字节 = {@code FREQ[N]}，
 *       低字节 = {@code FREQ[N+1]}；周期 = ((高 &amp; 7) &lt;&lt; 8) | 低；</li>
 *   <li>低字节为 0 → 静音（asm:15145 {@code beq NoTone}）；高字节为 0 → 休止；</li>
 *   <li>长度 = {@code LEN[(lenByte & 7) + headerLenOfs]}，头偏移见 {@link Track}。</li>
 * </ul>
 *
 * <p><b>验算样例</b>：1-1 旋律首音 {@code $22=34} → 高 {@code FREQ[34]=$01}、
 * 低 {@code FREQ[35]=$1d} → 周期 285 → 1789773/(16*286) ≈ 391Hz ≈ G4。
 * （注意低字节是 {@code $1d} 不是 {@code $0d}：{@code $0d} 属于音符 36。）
 */
public final class MusicData {

    private MusicData() {}

    /** NES CPU 时钟（NTSC）。 */
    public static final int CPU_HZ = 1789773;
    /** 输出采样率。 */
    public static final int SAMPLE_RATE = 44100;
    /** 原版音乐按帧推进，NTSC 60.0988Hz，这里取整 60。 */
    public static final int FRAMES_PER_SEC = 60;

    /** 频率表，asm:16302 {@code FreqRegLookupTbl}，102 字节原样。 */
    public static final int[] FREQ = {
        0x00, 0x88, 0x00, 0x2f, 0x00, 0x00,
        0x02, 0xa6, 0x02, 0x80, 0x02, 0x5c, 0x02, 0x3a,
        0x02, 0x1a, 0x01, 0xdf, 0x01, 0xc4, 0x01, 0xab,
        0x01, 0x93, 0x01, 0x7c, 0x01, 0x67, 0x01, 0x53,
        0x01, 0x40, 0x01, 0x2e, 0x01, 0x1d, 0x01, 0x0d,
        0x00, 0xfe, 0x00, 0xef, 0x00, 0xe2, 0x00, 0xd5,
        0x00, 0xc9, 0x00, 0xbe, 0x00, 0xb3, 0x00, 0xa9,
        0x00, 0xa0, 0x00, 0x97, 0x00, 0x8e, 0x00, 0x86,
        0x00, 0x77, 0x00, 0x7e, 0x00, 0x71, 0x00, 0x54,
        0x00, 0x64, 0x00, 0x5f, 0x00, 0x59, 0x00, 0x50,
        0x00, 0x47, 0x00, 0x43, 0x00, 0x3b, 0x00, 0x35,
        0x00, 0x2a, 0x00, 0x23, 0x04, 0x75, 0x03, 0x57,
        0x02, 0xf9, 0x02, 0xcf, 0x01, 0xfc, 0x00, 0x6a,
    };

    /** 长度表，asm:16317 {@code MusicLengthLookupTbl}，48 字节原样。 */
    public static final int[] LEN = {
        0x05, 0x0a, 0x14, 0x28, 0x50, 0x1e, 0x3c, 0x02,
        0x04, 0x08, 0x10, 0x20, 0x40, 0x18, 0x30, 0x0c,
        0x03, 0x06, 0x0c, 0x18, 0x30, 0x12, 0x24, 0x08,
        0x36, 0x03, 0x09, 0x06, 0x12, 0x1b, 0x24, 0x0c,
        0x24, 0x02, 0x06, 0x04, 0x0c, 0x12, 0x18, 0x08,
        0x12, 0x01, 0x03, 0x02, 0x06, 0x09, 0x0c, 0x04,
    };

    /** 地面关主旋律音量包络，asm:16326 {@code AreaMusicEnvData}。 */
    public static final int[] AREA_ENV = {0x90, 0x94, 0x94, 0x95, 0x95, 0x96, 0x97, 0x98};

    /**
     * 地面关主旋律字节池，取自 {@link SongData#POOL} 的 {@code [73, 492)} 切片，
     * 即 asm:16067 {@code GroundM_P1Data} 到 {@code CastleMusData} 之前。
     *
     * <p>为什么拼成一个大数组：各段 header 的通道偏移虽是「相对本段起点」，但三角波/
     * 噪声数据常落在后续段里（原版就靠这种跨段读取共享 noise 块）。拼成一块基址后，
     * 全部偏移都折算成绝对下标，播放器按 {@code GROUND_MUSIC[ofs + pos]} 取数即可，
     * 不必模拟 16 位指针。
     *
     * <p>段起点（相对本数组）：P1=0 P2A=72 P2B=116 P2C=156 P3A=193 P3B=218
     * LdIn=248 P4A=292 P4B=330 Death=369 P4C=371。被共享的 noise 块落在
     * 184/281/414。与 {@link SongData} 的绝对偏移差一个基址 73（即
     * {@code GroundLevelPart1Hdr} 的 sq2 偏移），切片末尾 492 正好是
     * {@code CastleMusData} 起点。
     */
    public static final int[] GROUND_MUSIC = java.util.Arrays.copyOfRange(
            SongData.POOL, SongData.GROUNDLEVELPART1.sq2(), SongData.CASTLEMUSDATA);

    /**
     * 一段音乐的四个通道入口。
     *
     * <p>全部偏移都是 {@link #GROUND_MUSIC} 的<b>绝对下标</b>（已由段起点 + header
     * 偏移折算），不再是相对本段起点。
     */
    public record Track(int sq2, int squ1, int tri, int noise, int lenOfs) {}

    /** 地面关各段，偏移见 {@link #GROUND_MUSIC} 的类注释。 */
    public static final Track P1 = new Track(0, 28, 45, 184, 0x18);
    public static final Track P2A = new Track(72, 90, 104, 184, 0x18);
    public static final Track P2B = new Track(116, 132, 143, 184, 0x18);
    public static final Track P2C = new Track(156, 166, 173, 184, 0x18);
    public static final Track P3A = new Track(193, 209, 238, 281, 0x18);
    public static final Track P3B = new Track(218, 231, 238, 281, 0x18);
    public static final Track LDIN = new Track(248, 261, 269, 281, 0x18);
    public static final Track P4A = new Track(292, 308, 316, 414, 0x18);
    public static final Track P4B = new Track(330, 345, 355, 414, 0x18);
    public static final Track P4C = new Track(371, 389, 401, 414, 0x18);

    /**
     * 地面关音乐的整段播放序列，asm:15984-15993 的 33 行 {@code dc.b} 原样。
     *
     * <p>原版循环控制见 asm:15642-15653：进入时索引置 {@code $10}，每次播放后
     * {@code inc}，到 {@code $32} 时回到 {@code $11}。把 {@code $11..$31}（33 个）
     * 逐个对照 MusicHeaderData 即得下面这张表——所以它是原版数据，不是编排。
     */
    public static final Track[] GROUND_SEQUENCE = {
        LDIN,
        P1, P1,
        P2A, P2B, P2A, P2C,
        P2A, P2B, P2A, P2C,
        P3A, P3B, P3A, LDIN,
        P1, P1,
        P4A, P4B, P4A, P4C,
        P4A, P4B, P4A, P4C,
        P3A, P3B, P3A, LDIN,
        P4A, P4B, P4A, P4C,
    };

    /** 地面关 BGM 的第一段（用于兼容旧调用与自测基线）。 */
    public static final Track OVERWORLD = P1;

    /**
     * 音符字节 → NES 11 位周期；返回 -1 表示该字节不是可发音符（低字节 0）。
     */
    public static int periodOf(int note) {
        if (note < 0 || note + 1 >= FREQ.length) {
            return -1;
        }
        int high = FREQ[note];
        int low = FREQ[note + 1];
        if (low == 0) {
            return -1;                                  // asm:15145 beq NoTone
        }
        return ((high & 0x07) << 8) | low;
    }

    /** 周期 → 频率（Hz）。方波/噪声通道用 16 分频。 */
    public static double freqOf(int period) {
        return (double) CPU_HZ / (16.0 * (period + 1));
    }

    /** 周期 → 频率（Hz），三角波用 32 分频（低一个八度）。 */
    public static double triFreqOf(int period) {
        return (double) CPU_HZ / (32.0 * (period + 1));
    }

    /**
     * 长度字节 → 持续帧数，方波2 / 三角波用这条路径。
     *
     * <p>asm:15919 {@code ProcessLengthData}：索引 = {@code (字节 & 7) + $f0}，
     * 其中 {@code $f0} 就是 header 首字节（地面关为 {@code $18}）。
     */
    public static int lengthOf(int lenByte, int lenOfs) {
        return lenAt((lenByte & 0x07) + lenOfs);
    }

    /**
     * 长度字节 → 持续帧数，方波1 / 噪声用这条路径。
     *
     * <p>asm:15910 {@code AlternateLengthHandler} 先做三次循环移位，把
     * {@code xx00000x} 变成 {@code 00000xxx}，位序是 <b>d0、d7、d6</b>
     * （asm:16040 注释原话）。所以索引 = d0&lt;&lt;2 | d7&lt;&lt;1 | d6，和
     * {@link #lengthOf} 的 {@code &amp; 7} 完全不同，不能混用。
     */
    public static int lengthOfAlt(int b, int lenOfs) {
        int idx = ((b & 0x01) << 2) | ((b & 0x80) >> 6) | ((b & 0x40) >> 6);
        return lenAt(idx + lenOfs);
    }

    private static int lenAt(int idx) {
        if (idx < 0 || idx >= LEN.length) {
            return 1;
        }
        return LEN[idx];
    }
}
