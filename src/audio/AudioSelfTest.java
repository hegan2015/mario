package audio;

import model.Asserts;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 音乐层无头自测。
 *
 * <p>用法：{@code ./run.sh --test}，退出码 0 表示全绿。
 *
 * <p>断言只写能对照 asm 原文核对的事实：表内容、字节解码结果、段落推进顺序、
 * 包络衰减序列。不写「听感如何」这类无法验证的东西。
 */
public final class AudioSelfTest {

    private AudioSelfTest() {}

    public static void main(String[] args) {
        Asserts.resetCounters();

        tables();
        songCatalog();
        noteDecoding();
        lengthDecoding();
        beatDecoding();
        drumDurationMatchesHardware();
        envelopeDecay();
        singleTrackPlayback();
        groundLoop();
        areaMusicLoops();
        everySongPlayable();
        areaSongsDiffer();
        switchingSongsHasNoResidue();
        sfxSharesChannelsWithMusic();
        romSfxTables();
        pauseCueAndMusicFreeze();
        jumpSfx();

        System.exit(Asserts.summary());
    }

    /** 三张表必须与 asm:16302-16329 逐字节一致（抽查首尾与关键项）。 */
    private static void tables() {
        System.out.println("[Audio] 频率表 / 长度表 / 包络表");
        Asserts.eq("FREQ 长度 102", MusicData.FREQ.length, 102);
        Asserts.eq("FREQ[0]", MusicData.FREQ[0], 0x00);
        Asserts.eq("FREQ[1]", MusicData.FREQ[1], 0x88);
        Asserts.eq("FREQ[100]", MusicData.FREQ[100], 0x00);
        Asserts.eq("FREQ[101]", MusicData.FREQ[101], 0x6a);

        Asserts.eq("LEN 长度 48", MusicData.LEN.length, 48);
        Asserts.eq("LEN[0]", MusicData.LEN[0], 0x05);
        Asserts.eq("LEN[47]", MusicData.LEN[47], 0x04);

        // AreaMusicEnvData 低 4 位就是音量：索引 7→8，索引 0→0，单调递减
        Asserts.eq("AREA_ENV 长度 8", MusicData.AREA_ENV.length, 8);
        Asserts.eq("AREA_ENV[0] 音量", MusicData.AREA_ENV[0] & 0x0f, 0);
        Asserts.eq("AREA_ENV[7] 音量", MusicData.AREA_ENV[7] & 0x0f, 8);
        // 包络按索引递减播放（7→0），所以音量随索引降低而不增
        boolean nonIncreasing = true;
        for (int i = MusicData.AREA_ENV.length - 1; i > 0; i--) {
            if ((MusicData.AREA_ENV[i - 1] & 0x0f) > (MusicData.AREA_ENV[i] & 0x0f)) {
                nonIncreasing = false;
            }
        }
        Asserts.that("AREA_ENV 逆序音量单调不增", nonIncreasing, "包络表从索引 7 递减播放，音量应随之衰减");

        // GROUND_MUSIC 与 asm:16065-16288 逐字节一致（419 字节，已用脚本比对 0 处差异）
        Asserts.eq("GROUND_MUSIC 长度 419", MusicData.GROUND_MUSIC.length, 419);
        Asserts.eq("GROUND_MUSIC[0]", MusicData.GROUND_MUSIC[0], 0x85);
        Asserts.eq("GROUND_MUSIC[1]", MusicData.GROUND_MUSIC[1], 0x2c);
        Asserts.eq("GROUND_MUSIC 末尾终止符", MusicData.GROUND_MUSIC[418], 0x00);
    }

    /**
     * 全曲库 {@link SongData} 与播放器数据 {@link MusicData} 必须同源。
     *
     * <p>SongData 由 {@code tools/gen_songs.py} 从 asm:15965-16297 生成（池 1349
     * 字节逐字节照抄）；MusicData.GROUND_MUSIC 是它的 {@code [73, 492)} 切片。这里
     * 交叉核对：切片边界、手写 {@code GROUND_SEQUENCE} 与 asm 的 33 段表是否一致、
     * 每首曲的通道偏移是否落在池内。
     */
    private static void songCatalog() {
        System.out.println("[Audio] 全曲库与播放器数据同源核对");

        Asserts.eq("POOL 长度 1349", SongData.POOL.length, SongData.POOL_SIZE);
        Asserts.eq("曲目 header 数 20", SongData.ALL.length, 20);
        Asserts.eq("事件曲索引 8 项", SongData.EVENT_INDEX.length, 8);
        Asserts.eq("区域曲索引 8 项", SongData.AREA_INDEX.length, 8);
        Asserts.eq("地面关布局 33 段", SongData.GROUND_LAYOUT.length, 33);

        // 切片边界：起点是 GroundLevelPart1Hdr 的 sq2，终点是 CastleMusData
        int base = SongData.GROUNDLEVELPART1.sq2();
        Asserts.eq("地面关基址 73", base, 73);
        Asserts.eq("基址 + 419 = CastleMusData 起点", base + MusicData.GROUND_MUSIC.length,
                SongData.CASTLEMUSDATA);
        int diff = 0;
        for (int i = 0; i < MusicData.GROUND_MUSIC.length; i++) {
            if (MusicData.GROUND_MUSIC[i] != SongData.POOL[base + i]) {
                diff++;
            }
        }
        Asserts.eq("GROUND_MUSIC 逐字节 == POOL[73,492)", diff, 0);

        // 手写的 33 段序列必须是 asm 表的逐项翻译（偏移差一个基址）
        boolean seqMatches = MusicData.GROUND_SEQUENCE.length == SongData.GROUND_LAYOUT.length;
        for (int i = 0; seqMatches && i < SongData.GROUND_LAYOUT.length; i++) {
            SongData.Song s = SongData.GROUND_LAYOUT[i];
            MusicData.Track t = MusicData.GROUND_SEQUENCE[i];
            seqMatches = t.sq2() == s.sq2() - base
                    && t.squ1() == s.sq1() - base
                    && t.tri() == s.tri() - base
                    && t.noise() == s.noise() - base
                    && t.lenOfs() == s.lenOfs();
        }
        Asserts.that("GROUND_SEQUENCE 与 asm 33 段表逐项一致", seqMatches,
                "偏移差一个基址 73，长度表偏移必须相同");

        // 每首曲的通道偏移都要落在池内；lenOfs 与索引相加后不能越过 LEN 表
        List<String> outOfRange = new ArrayList<>();
        for (SongData.Song s : SongData.ALL) {
            for (int ofs : new int[] {s.sq2(), s.sq1(), s.tri(), s.noise()}) {
                if (ofs >= 0 && ofs >= SongData.POOL.length) {
                    outOfRange.add(s.name());
                    break;
                }
            }
            if (s.lenOfs() + 7 >= MusicData.LEN.length) {
                outOfRange.add(s.name() + ":lenOfs");
            }
        }
        Asserts.that("全部通道偏移落在池内且长度表偏移可用", outOfRange.isEmpty(),
                outOfRange.toString());

        // SILENCE 的三个通道必须都指向 SilenceData 本体（池内偏移 100，内容只有 $00）。
        // 回归防护：这里曾被写成 27——落在另一条曲目的数据中间，播放器会读到别人的
        // 音符而非静音。SILENCEDATA 常量与 SILENCE 声明必须自洽。
        Asserts.eq("SILENCEDATA 常量 = 100", SongData.SILENCEDATA, 100);
        Asserts.eq("SILENCE.sq2 指向 SilenceData", SongData.SILENCE.sq2(),
                SongData.SILENCEDATA);
        Asserts.eq("SILENCE.tri 指向 SilenceData", SongData.SILENCE.tri(),
                SongData.SILENCEDATA);
        Asserts.eq("SILENCE.noise 指向 SilenceData", SongData.SILENCE.noise(),
                SongData.SILENCEDATA);
        Asserts.eq("SilenceData 内容为 $00", SongData.POOL[SongData.SILENCEDATA], 0x00);
        Asserts.eq("SILENCE 无 sq1（偏移 $00 表示跳过）", SongData.SILENCE.sq1(), -1);
    }

    /** 音符字节 → 11 位周期 → 频率，照 asm:15142 Dump_Freq_Regs。 */
    private static void noteDecoding() {
        System.out.println("[Audio] 音符 → 周期 → 频率");
        Asserts.eq("periodOf($22)=285", MusicData.periodOf(0x22), 0x11d);
        Asserts.eq("fn($22)≈391Hz(G4)", Math.round(MusicData.freqOf(285)), 391);
        Asserts.eq("periodOf($04)=休止", MusicData.periodOf(0x04), -1);
        Asserts.eq("triFreq 是方波一半", Math.round(MusicData.triFreqOf(285) * 2),
                Math.round(MusicData.freqOf(285)));

        // 音符必须是偶数索引（asm:16032「must be even」），只校验偶数项
        boolean inRange = true;
        for (int note = 0; note + 1 < MusicData.FREQ.length; note += 2) {
            int p = MusicData.periodOf(note);
            if (p >= 0 && (p < 8 || p > 0x7ff)) {
                inRange = false;
            }
        }
        Asserts.that("偶数音符周期落在 11 位范围", inRange, "周期必须是 $4002/$4003 可表达的 11 位值");
    }

    /** 方波2/三角波走 {@code &7}，方波1/噪声走 d0,d7,d6 —— 两条路径必须不同。 */
    private static void lengthDecoding() {
        System.out.println("[Audio] 长度字节两条解码路径");
        Asserts.eq("lengthOf($85)→27", MusicData.lengthOf(0x85, 0x18), 27);
        Asserts.eq("lengthOfAlt($85)→36", MusicData.lengthOfAlt(0x85, 0x18), 36);
        Asserts.that("两条路径结果不同", MusicData.lengthOf(0x85, 0x18) != MusicData.lengthOfAlt(0x85, 0x18),
                "方波1/噪声的位序是 d0,d7,d6，不能套用 &7");

        // 方波1 首字节 $5d：音高 $5d&$3e=$1c → FREQ[28]/[29] → 周期 $153；长度索引 4|0|1=5 → LEN[29]=27
        Asserts.eq("方波1 $5d 音高", MusicData.periodOf(0x5d & 0x3e), 0x153);
        Asserts.eq("方波1 $5d 长度", MusicData.lengthOfAlt(0x5d, 0x18), 27);

        // 噪声首字节 $21：音高 $21&$3e=$20，长度 LEN[28]=18
        Asserts.eq("噪声 $21 长度", MusicData.lengthOfAlt(0x21, 0x18), 18);
    }

    /** 鼓三档分类，照 asm:15873-15905。 */
    private static void beatDecoding() {
        System.out.println("[Audio] 鼓点分类");
        Asserts.eq("$21 是强鼓", MusicPlayer.classifyBeat(0x21).name(), "STRONG");
        Asserts.eq("$31 是长鼓", MusicPlayer.classifyBeat(0x31).name(), "LONG");
        Asserts.eq("$d0 是短鼓", MusicPlayer.classifyBeat(0xd0).name(), "SHORT");
        Asserts.eq("$90 是短鼓", MusicPlayer.classifyBeat(0x90).name(), "SHORT");
        Asserts.eq("$c4 是静音", MusicPlayer.classifyBeat(0xc4).name(), "SILENT");

        Asserts.eq("短鼓周期索引 $03", MusicPlayer.beatPeriodIndex(MusicPlayer.Beat.SHORT), 0x03);
        Asserts.eq("强鼓周期索引 $0c", MusicPlayer.beatPeriodIndex(MusicPlayer.Beat.STRONG), 0x0c);
        Asserts.eq("长鼓周期索引 $03", MusicPlayer.beatPeriodIndex(MusicPlayer.Beat.LONG), 0x03);

        // $400F 装载值经 NES 长度表换算：$58→10 半帧，$18→2 半帧
        Asserts.eq("长鼓 $58→10 半帧", MusicPlayer.lengthFrames(MusicPlayer.beatLengthLoad(MusicPlayer.Beat.LONG)), 10);
        Asserts.eq("强鼓 $18→2 半帧", MusicPlayer.lengthFrames(MusicPlayer.beatLengthLoad(MusicPlayer.Beat.STRONG)), 2);

        // 半帧 → 60Hz 帧：长度为 120Hz 半帧时钟，故 2 个半帧 = 1 帧（类注释 asm:15870-15905）
        int longLoad = MusicPlayer.beatLengthLoad(MusicPlayer.Beat.LONG);
        int shortLoad = MusicPlayer.beatLengthLoad(MusicPlayer.Beat.SHORT);
        Asserts.eq("长鼓 10 半帧 = 5 帧", MusicPlayer.soundingFrames(longLoad), 5);
        Asserts.eq("短鼓 2 半帧 = 1 帧", MusicPlayer.soundingFrames(shortLoad), 1);
    }

    /**
     * 鼓的<b>实际发声长度</b>必须等于硬件换算值。
     *
     * <p>为什么必须单测：长度计数器由帧序列器的半帧时钟（≈120Hz）递减，
     * 一个 60Hz 帧要消耗 <b>2</b> 个半帧。早先实现写成「每两帧减一」
     * （0.5 半帧/帧），把 120Hz 当 60Hz 用，所有鼓声比硬件长 4 倍：
     * 长鼓实测连响 21 帧（应 5），地面关一圈有 50% 的帧在响，鼓点糊成一片。
     *
     * <p>这条断言只看播放器输出的连续发声段长度，不看代码怎么算——
     * 递减口径再写错，这里立刻红。
     */
    private static void drumDurationMatchesHardware() {
        System.out.println("[Audio] 鼓的实际发声长度");
        int wantLong = MusicPlayer.soundingFrames(
                MusicPlayer.beatLengthLoad(MusicPlayer.Beat.LONG));
        int wantShort = MusicPlayer.soundingFrames(
                MusicPlayer.beatLengthLoad(MusicPlayer.Beat.SHORT));

        MusicPlayer p = MusicPlayer.groundLoop();
        java.util.Map<Integer, Integer> hist = new java.util.TreeMap<>();
        int run = 0;
        for (int i = 0; i < 12000; i++) {
            p.tickFrame();
            if (p.drumActive()) {
                run++;
            } else if (run > 0) {
                hist.merge(run, 1, Integer::sum);
                run = 0;
            }
        }

        Asserts.that("观测到鼓声", !hist.isEmpty(), "12000 帧内鼓通道从未发声");
        Set<Integer> unexpected = new LinkedHashSet<>(hist.keySet());
        unexpected.remove(wantShort);
        unexpected.remove(wantLong);
        Asserts.that("每段发声长度都等于硬件换算值（" + wantShort + "/" + wantLong + " 帧）",
                unexpected.isEmpty(), "出现非预期长度 " + unexpected + "，完整分布 " + hist);
        Asserts.that("短鼓与长鼓都出现过",
                hist.containsKey(wantShort) && hist.containsKey(wantLong),
                "实测分布 " + hist);
        System.out.println("  连续发声段长度分布 " + hist);
    }

    /** 包络必须逐帧查表递减：8,7,6,6,5,5,4,0 后保持 0。 */
    private static void envelopeDecay() {
        System.out.println("[Audio] 音量包络衰减");
        MusicPlayer p = new MusicPlayer(MusicData.P1);
        // 跑到第一个音符出现
        int guard = 0;
        while (p.melodyPeriod() < 0 && guard++ < 200) {
            p.tickFrame();
        }
        Asserts.that("首帧即出音符", p.melodyPeriod() >= 0, "P1 首字节 $85 是长度字节，应紧跟音符");
        Asserts.eq("音符起始包络计数器 7", p.melodyEnvCtrl(), 7);
        Asserts.eq("音符起始音量 8", p.melodyVolume(), 8);

        // 索引 7→0 对应 AREA_ENV 低 4 位 8,7,6,5,5,4,4,0
        int[] expect = {7, 6, 5, 5, 4, 4, 0, 0};
        StringBuilder seq = new StringBuilder();
        boolean match = true;
        for (int v : expect) {
            p.tickFrame();
            int actual = p.melodyVolume();
            seq.append(actual).append(',');
            if (actual != v) {
                match = false;
            }
        }
        Asserts.that("8 帧内衰减到 0", match, "实际序列 " + seq + " 期望 " + java.util.Arrays.toString(expect));
        Asserts.eq("衰减后保持静音", p.melodyVolume(), 0);
    }

    /** 单段播放：每段都必须能自然终止，且期间真的发出了音符。 */
    private static void singleTrackPlayback() {
        System.out.println("[Audio] 单段播放");
        for (int i = 0; i < MusicData.GROUND_SEQUENCE.length; i++) {
            MusicData.Track t = MusicData.GROUND_SEQUENCE[i];
            MusicPlayer p = new MusicPlayer(t);
            int frames = 0;
            int sounding = 0;
            while (!p.finished() && frames < 20000) {
                p.tickFrame();
                if (p.melodyPeriod() >= 0 && !p.finished()) {
                    sounding++;
                }
                frames++;
            }
            String tag = "段 " + i + " (sq2@" + t.sq2() + ")";
            Asserts.that(tag + " 正常终止", p.finished(), "跑了 " + frames + " 帧仍未遇到 $00 终止符");
            Asserts.that(tag + " 有音符", sounding > 10, "发声帧数 " + sounding + " 过少");
        }
    }

    /** 33 段循环：顺序必须与 GROUND_SEQUENCE 一致，且一圈能跑完。 */
    private static void groundLoop() {
        System.out.println("[Audio] 地面关 33 段循环");
        Asserts.eq("序列长度 33", MusicData.GROUND_SEQUENCE.length, 33);
        Asserts.that("首段是前奏", MusicData.GROUND_SEQUENCE[0] == MusicData.LDIN, "序列首段应为 LeadIn");

        MusicPlayer p = MusicPlayer.groundLoop();
        List<Integer> order = new ArrayList<>();
        Set<Integer> seen = new LinkedHashSet<>();
        int frames = 0;
        int drumFrames = 0;
        int last = -1;
        boolean terminated = false;
        while (frames < 40000) {
            p.tickFrame();
            frames++;
            int seg = p.segmentIndex();
            if (seg != last) {
                order.add(seg);
                seen.add(seg);
                last = seg;
            }
            if (p.drumActive()) {
                drumFrames++;
            }
            if (seen.size() == MusicData.GROUND_SEQUENCE.length && order.size() >= MusicData.GROUND_SEQUENCE.length) {
                terminated = true;
                break;
            }
        }
        Asserts.that("一圈内出现全部 33 段", terminated,
                "跑了 " + frames + " 帧只见到 " + seen.size() + " 段");
        Asserts.eq("段序列不乱序", order.toString(), ints(MusicData.GROUND_SEQUENCE.length));
        Asserts.that("循环有鼓点", drumFrames > 0, "鼓通道全程未发声");
        System.out.println("  一圈 " + frames + " 帧（约 " + (frames / 60) + " 秒），鼓点 " + drumFrames + " 帧");
    }

    /**
     * 区域曲必须循环、事件曲必须播完即停，照 asm:15706-15731。
     *
     * <p>回归的是这个 bug：{@link MusicPlayer#forSong(MusicPlayer.Song)} 曾只让
     * {@code AREA_GROUND} 走 33 段循环，其余区域曲一律按「事件曲」播一次就
     * {@code finish()}。于是进 1-2（地下）听完 756 帧（约 12.6 秒）就彻底静音，
     * 而且 {@code finished} 之后没有任何路径会把它接回来——表现出来正是
     * 「第二关背景音乐突然没有了」。水下曲（1536 帧）、城堡曲（480 帧）同理。
     *
     * <p>{@code asm:15715-15716} 是铁证：{@code lda AreaMusicBuffer / and #%01011111 /
     * bne MusicLoopBack}——只要缓冲区里还有任何区域曲就重头再来。掩码把 bit5
     * （进关小前奏）排除在外，所以小前奏与全部事件曲仍然是播一次。
     */
    private static void areaMusicLoops() {
        System.out.println("[Audio] 区域曲循环 / 事件曲播一次");

        MusicPlayer.Song[] area = {
            MusicPlayer.Song.AREA_GROUND,
            MusicPlayer.Song.AREA_WATER,
            MusicPlayer.Song.AREA_UNDERGROUND,
            MusicPlayer.Song.AREA_CASTLE,
            MusicPlayer.Song.AREA_STAR,
        };
        // 单圈最长的是水下曲（1536 帧），取 1600 帧为一个观察窗，跑满 3 个窗。
        final int lapLen = 1600;
        final int laps = 3;
        for (MusicPlayer.Song song : area) {
            Asserts.that(song + " 按区域曲循环", MusicPlayer.loopsAsAreaMusic(song),
                    "被判成播一次即停");
            MusicPlayer p = MusicPlayer.forSong(song);
            int[] lapSound = new int[laps];
            for (int f = 0; f < lapLen * laps; f++) {
                p.tickFrame();
                if (!p.finished() && p.melodyPeriod() >= 0) {
                    lapSound[Math.min(laps - 1, f / lapLen)]++;
                }
            }
            Asserts.that(song + " 跑了 " + (lapLen * laps) + " 帧仍未停", !p.finished(),
                    "中途已 finished，进关后会永久静音");
            for (int i = 0; i < laps; i++) {
                Asserts.that(song + " 第 " + (i + 1) + " 个窗口有声", lapSound[i] > 100,
                        "该窗口只响了 " + lapSound[i] + " 帧");
            }
        }

        // 事件曲绝不能循环：死亡曲一旦循环就会盖住复活后的区域 BGM。
        MusicPlayer.Song[] events = {
            MusicPlayer.Song.DIE,
            MusicPlayer.Song.LEVEL_COMPLETE,
            MusicPlayer.Song.TIME_UP,
            MusicPlayer.Song.GAME_OVER,
            MusicPlayer.Song.WIN_CASTLE,
        };
        for (MusicPlayer.Song song : events) {
            Asserts.that(song + " 不按区域曲循环", !MusicPlayer.loopsAsAreaMusic(song),
                    "被误判成区域曲");
            MusicPlayer p = MusicPlayer.forSong(song);
            int f = 0;
            while (!p.finished() && f < 20000) {
                p.tickFrame();
                f++;
            }
            Asserts.that(song + " 播完即停", p.finished(), "跑了 " + f + " 帧仍未遇到终止符");
        }

        // 进关小前奏是唯一不循环的区域曲（被掩码 %01011111 排除）。
        MusicPlayer lead = MusicPlayer.forSong(MusicPlayer.Song.AREA_PIPE_LEADIN);
        Asserts.that("小前奏不算区域曲循环", !MusicPlayer.loopsAsAreaMusic(MusicPlayer.Song.AREA_PIPE_LEADIN),
                "被误判成循环");
        int leadFrames = 0;
        while (!lead.finished() && leadFrames < 20000) {
            lead.tickFrame();
            leadFrames++;
        }
        Asserts.that("小前奏播完即停", lead.finished(), "跑了 " + leadFrames + " 帧仍未停");
    }

    /**
     * 每一首曲目都要能被取到并播得起来：三通道偏移不越出本曲窗口，
     * 且不会读到别人的音符（历史上 SILENCE 的偏移写成 27 就踩过这个坑）。
     */
    private static void everySongPlayable() {
        System.out.println("[Audio] 全部曲目可取可播");
        int playable = 0;
        List<String> bad = new ArrayList<>();
        for (MusicPlayer.Song song : MusicPlayer.Song.values()) {
            SongData.Song src = song.source();
            if (src == null) {
                bad.add(song + "(无 header)");
                continue;
            }
            // 四通道偏移都必须落在字节池内；squ1 = -1 是「该通道不存在」的哨兵
            // （见 load()：负偏移让通道首字节即结束），不是越界。
            // lenOfs 是长度表的页基址，实际索引 = (lenByte & 7) + lenOfs，需保证 +7 不越表。
            int adder = song == MusicPlayer.Song.TIME_UP ? 0x08 : 0x00;
            boolean ok = src.sq2() >= 0 && src.sq2() < SongData.POOL_SIZE
                    && src.tri() >= 0 && src.tri() < SongData.POOL_SIZE
                    && src.noise() >= 0 && src.noise() < SongData.POOL_SIZE
                    && src.sq1() >= -1 && src.sq1() < SongData.POOL_SIZE
                    && src.lenOfs() >= 0
                    && src.lenOfs() + adder + 7 < MusicData.LEN.length;
            if (!ok) {
                bad.add(song + "(偏移越界)");
                continue;
            }
            MusicPlayer p = MusicPlayer.forSong(song);
            // 能连续跑若干帧不抛异常、且段数至少 1，即视为可播
            for (int i = 0; i < 30; i++) {
                p.tickFrame();
            }
            if (p.segmentCount() < 1) {
                bad.add(song + "(无段)");
                continue;
            }
            playable++;
        }
        Asserts.that("每首曲目都能取到 header 且能播", bad.isEmpty(), "有问题: " + bad);
        Asserts.that("可播曲目数 equals 枚举数量", playable == MusicPlayer.Song.values().length,
                "playable=" + playable + " 枚举=" + MusicPlayer.Song.values().length);
    }

    /** 地下 / 城堡 / 水下三首区域曲必须是三份不同的数据，不能都指向同一段。 */
    private static void areaSongsDiffer() {
        System.out.println("[Audio] 三首区域曲互不相同");
        SongData.Song water = MusicPlayer.Song.AREA_WATER.source();
        SongData.Song under = MusicPlayer.Song.AREA_UNDERGROUND.source();
        SongData.Song castle = MusicPlayer.Song.AREA_CASTLE.source();

        Asserts.that("水下 ≠ 地下", !sameHeader(water, under), "两首 header 完全一致");
        Asserts.that("地下 ≠ 城堡", !sameHeader(under, castle), "两首 header 完全一致");
        Asserts.that("水下 ≠ 城堡", !sameHeader(water, castle), "两首 header 完全一致");

        // 首音字节可能巧合相同（都是 0x82 这类「长度+音高」），
        // 所以要比一段音符序列，不能只比第一个字节。
        Asserts.that("水下与地下音符序列不同",
                !sameRun(water.sq2(), under.sq2(), 16),
                "前 16 字节完全相同，起点 " + water.sq2() + " / " + under.sq2());
        Asserts.that("地下与城堡音符序列不同",
                !sameRun(under.sq2(), castle.sq2(), 16),
                "前 16 字节完全相同，起点 " + under.sq2() + " / " + castle.sq2());

        // 区域曲表里 0 号是地面关，三首不能误标成地面关
        Asserts.that("三首区域曲都不是地面关 BGM",
                water != SongData.GROUNDLEVELPART1
                        && under != SongData.GROUNDLEVELPART1
                        && castle != SongData.GROUNDLEVELPART1, "有曲目被错标为地面关");
    }

    private static boolean sameHeader(SongData.Song a, SongData.Song b) {
        return a.sq2() == b.sq2() && a.sq1() == b.sq1()
                && a.tri() == b.tri() && a.noise() == b.noise()
                && a.lenOfs() == b.lenOfs();
    }

    /** 从两个起点各取 n 字节，判断是否逐字节相同。 */
    private static boolean sameRun(int a, int b, int n) {
        for (int i = 0; i < n; i++) {
            int ia = a + i;
            int ib = b + i;
            if (ia >= SongData.POOL_SIZE || ib >= SongData.POOL_SIZE) {
                return false;               // 超出池子就无从比较，视为不同
            }
            if (SongData.POOL[ia] != SongData.POOL[ib]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 换曲不能带残留：把同一个实例从 A 曲切到 B 曲后，读到的音符必须落在 B 曲窗口内，
     * 不能还停在 A 曲的偏移上。这是「SILENCE 偏移写错会读出别人音符」那类 bug 的护栏。
     */
    private static void switchingSongsHasNoResidue() {
        System.out.println("[Audio] 换曲无残留");
        MusicPlayer p = MusicPlayer.forSong(MusicPlayer.Song.AREA_UNDERGROUND);
        for (int i = 0; i < 20; i++) {
            p.tickFrame();
        }
        int underPos = p.sq2Pos();

        p.play(MusicPlayer.Song.AREA_CASTLE);
        int afterSwitch = p.sq2Pos();
        Asserts.that("换曲后方波2 位置重置到新曲起点",
                afterSwitch != underPos, "换曲后位置仍为 " + afterSwitch);

        for (int i = 0; i < 20; i++) {
            p.tickFrame();
        }
        SongData.Song castle = MusicPlayer.Song.AREA_CASTLE.source();
        int pos = p.sq2Pos();
        Asserts.that("换曲后位置落在城堡曲内",
                pos >= castle.sq2() && pos < castle.sq2() + 64,
                "pos=" + pos + " 城堡曲起点=" + castle.sq2());

        // 切到静音曲：数据只有 $00，应立即播完而不是读到后面的音符
        p.play(MusicPlayer.Song.SILENCE);
        for (int i = 0; i < 10; i++) {
            p.tickFrame();
        }
        Asserts.that("静音曲播完即停", p.finished(), "静音曲未在 10 帧内结束");
    }

    /** 单独起一个实例问「这条音效占哪条通道」，避免其他音效残留干扰。 */
    private static int channelOf(String name) {
        Sfx s = new Sfx();
        s.play(name);
        return s.channel();
    }

    /**
     * 音效与配乐共用通道：归属、时效、混音路径、播完收拾。
     *
     * <p>「听得到」不加主观判断，直接看混音输出：整首静音后只放音效，采样必须
     * 非零；掐掉音效必须回零。这样测的是真实混音路径，不是内部计数器自说自话。
     */
    private static void sfxSharesChannelsWithMusic() {
        System.out.println("[Audio] 音效与配乐共用通道");

        // 归属逐个对照 asm 里 sta ...SoundQueue 的落点。
        // 每条用独立实例：不同音效可以同时占不同通道，共用实例会互相遮挡。
        Asserts.eq("bump 走方波1", channelOf("bump"), Sfx.CH_SQ1);
        Asserts.eq("火球走方波1", channelOf("fireball"), Sfx.CH_SQ1);
        Asserts.eq("踩敌走方波1", channelOf("stomp"), Sfx.CH_SQ1);
        Asserts.eq("侧撞走方波1", channelOf("kick"), Sfx.CH_SQ1);
        Asserts.eq("金币走方波2", channelOf("coin"), Sfx.CH_SQ2);
        Asserts.eq("道具出现走方波2", channelOf("growpowerup"), Sfx.CH_SQ2);
        Asserts.eq("1-up 走方波2（asm:1302）", channelOf("oneup"), Sfx.CH_SQ2);
        Asserts.eq("计时走方波2", channelOf("timertick"), Sfx.CH_SQ2);
        Asserts.eq("碎砖走噪声", channelOf("breakblock"), Sfx.CH_NOISE);
        Asserts.eq("未知音效无通道", channelOf("nonsense"), Sfx.CH_NONE);

        // 三条通道各有独立槽位：同时能响两个音效（asm:10115-10118 塌桥就是两个）
        Sfx dual = new Sfx();
        dual.play("axe");
        Asserts.that("塌桥同时占方波2 与噪声",
                dual.playing(Sfx.CH_SQ2) && dual.playing(Sfx.CH_NOISE),
                "塌桥只占了一条通道");

        // 1-up 不被方波2 的其他音效打断（asm:15433-15434）
        Sfx keep = new Sfx();
        keep.play("oneup");
        keep.play("coin");
        keep.tick();
        Asserts.eq("1-up 期间金币打断不了它",
                keep.framesLeft(Sfx.CH_SQ2), 48 - 1);

        // 每条都会自行播完并释放通道，不留挂起状态
        String[] names = {"bump", "fireball", "stomp", "kick", "breakblock", "blast",
                "fireworks", "axe", "coin", "growpowerup", "powerup", "shrink",
                "timertick", "timewarn", "flagpole", "oneup", "growvine"};
        for (String n : names) {
            Sfx s = new Sfx();
            s.play(n);
            Asserts.that("音效 " + n + " 起播即占通道",
                    s.playing() && s.channel() != Sfx.CH_NONE, n + " 未占通道");
            int guard = 0;
            while (s.playing() && guard++ < 200) {
                s.tick();
            }
            Asserts.that("音效 " + n + " 能播完", !s.playing(), n + " 200 帧内未结束");
            Asserts.eq("音效 " + n + " 播完释放通道", s.channel(), Sfx.CH_NONE);
        }

        // 队列只有一格：新音效直接顶掉旧的，不排队
        Sfx q = new Sfx();
        q.play("coin");
        q.play("bump");
        Asserts.eq("新音效顶掉旧音效", q.channel(), Sfx.CH_SQ1);

        // 不认识的名字应当被忽略，不能凭空占住一条通道
        Sfx u = new Sfx();
        u.play("nonsense");
        Asserts.that("未知音效名不占通道", !u.playing(), "未知名字仍占着通道");

        // 混音路径：音乐静音时，音效必须自己发出非零采样
        MusicPlayer p = MusicPlayer.forSong(MusicPlayer.Song.SILENCE);
        for (int i = 0; i < 10; i++) {
            p.tickFrame();
        }
        Asserts.that("静音曲先静下来", p.finished(), "静音曲 10 帧内未播完");
        short[] buf = new short[64];
        p.render(buf, buf.length);
        Asserts.that("无音效时输出为零", allZero(buf), "静音状态下仍有输出");

        p.sfx().play("coin");
        p.render(buf, buf.length);
        Asserts.that("音效在静音背景上仍有输出", !allZero(buf), "金币音效没有进入混音");

        p.sfx().stop();
        p.render(buf, buf.length);
        Asserts.that("掐掉音效后回到静音", allZero(buf), "stop 后仍有输出");
    }

    /**
     * 音效的频率表与时长必须是 ROM 真值，不是拍脑袋的近似。
     *
     * <p>表的字节逐个对照 asm 原文；时长按各音效的 {@code *SfxLenCounter} 初值
     * 与换音节奏推出，用「一直 tick 到停」实测，防止把节奏写错（例如把「每 8 帧
     * 换音」写成「每帧换音」时，总时长不变但听感全错——所以两者都要测）。
     */
    private static void romSfxTables() {
        System.out.println("[Audio] 音效 ROM 数据表");

        // asm:15345 ExtraLifeFreqData
        Asserts.eq("ExtraLifeFreqData 长度", Sfx.EXTRA_LIFE_FREQ.length, 6);
        Asserts.eq("ExtraLifeFreqData[0]", Sfx.EXTRA_LIFE_FREQ[0], 0x58);
        Asserts.eq("ExtraLifeFreqData[5]", Sfx.EXTRA_LIFE_FREQ[5], 0x44);
        // asm:15348 PowerUpGrabFreqData：27 字节，随后 3 字节是注释里明说的残留数据
        Asserts.eq("PowerUpGrabFreqData 长度", Sfx.POWERUP_GRAB_FREQ.length, 27);
        Asserts.eq("PowerUpGrabFreqData[0]", Sfx.POWERUP_GRAB_FREQ[0], 0x4c);
        Asserts.eq("PowerUpGrabFreqData[26]", Sfx.POWERUP_GRAB_FREQ[26], 0x2c);
        // asm:15356 PUp_VGrow_FreqData
        Asserts.eq("PUp_VGrow_FreqData 长度", Sfx.PUP_VGROW_FREQ.length, 32);
        Asserts.eq("PUp_VGrow_FreqData[0]", Sfx.PUP_VGROW_FREQ[0], 0x14);
        Asserts.eq("PUp_VGrow_FreqData[31]", Sfx.PUP_VGROW_FREQ[31], 0x32);
        // asm:15545 BrickShatterFreqData / asm:16344 BrickShatterEnvData
        Asserts.eq("BrickShatterFreqData 长度", Sfx.BRICK_SHATTER_FREQ.length, 16);
        Asserts.eq("BrickShatterEnvData 长度", Sfx.BRICK_SHATTER_ENV.length, 16);
        Asserts.eq("BrickShatterFreqData[0]", Sfx.BRICK_SHATTER_FREQ[0], 0x01);
        Asserts.eq("BrickShatterEnvData[0]", Sfx.BRICK_SHATTER_ENV[0], 0x15);

        // 时长 = 各 *SfxLenCounter 初值推出来的帧数
        String[][] expect = {
            {"oneup", "48"}, {"coin", "53"}, {"timertick", "6"}, {"blast", "32"},
            {"fireworks", "32"}, {"powerup", "54"}, {"breakblock", "32"},
            {"bump", "10"}, {"fireball", "5"}, {"stomp", "14"}, {"kick", "14"},
            {"flagpole", "64"}, {"shrink", "47"},
            // 暂停提示音：asm:15073 Squ1_SfxLenCounter=$2a → 42 帧
            {"pause", "42"},
            // grow 系列由 Sfx_SecondaryCounter 驱动：停止那一帧只比较不写音，
            // 所以 handler 执行次数是 lenCounter*2，发声帧数少 1
            {"growpowerup", "32"}, {"growvine", "64"},
        };
        for (String[] row : expect) {
            Sfx s = new Sfx();
            s.play(row[0]);
            int ticks = 0;
            while (s.playing() && ticks < 500) {
                s.tick();
                ticks++;
            }
            Asserts.eq("音效 " + row[0] + " 时长（帧）", ticks, Integer.parseInt(row[1]));
        }
        // 换音节奏：1-up 每 8 帧一个音，8 帧内频率不应变
        Sfx s = new Sfx();
        s.play("oneup");
        int first = Sfx.EXTRA_LIFE_FREQ[(0x30 >> 3) - 1];
        Asserts.eq("1-up 首音取表尾 $44", first, 0x44);
        // 前 7 帧仍在首音；第 8 帧换到下一个音（$4e）
        for (int i = 0; i < 7; i++) {
            s.tick();
        }
        Asserts.eq("1-up 前 7 帧仍占通道", s.framesLeft(), 48 - 7);
        s.tick();
        Asserts.eq("1-up 第 8 帧后还剩 40 帧", s.framesLeft(), 40);
    }

    /**
     * 暂停（需求 S-07）的音频面：提示音走方波1、双音交替；暂停期间音乐是「冻住」
     * 而不是「播完」或「重置」。
     *
     * <p>对照 asm:15055-15098：进/出暂停各排一发暂停提示音，两段音高是周期
     * {@code $44} 与 {@code $64}，每 6 帧换一次；同时 {@code SND_MASTERCTRL_REG} 清 0
     * 关掉全部通道，唯独提示音自己（确实在方波1 上）再把声音打开。
     * 音乐指针不动这一点很关键：用 {@code silence()} 实现暂停会把曲目 reset 掉，
     * 取消暂停后听起来「从头开始」，与硬件不符。
     */
    /**
     * 跳跃音效接线：小形态 {@code Sfx_SmallJump}、大形态 {@code Sfx_BigJump}。
     *
     * <p>此前跳跃<b>完全没有声音</b>：原版起跳处（asm:6135 {@code PJumpSnd}）按
     * {@code PlayerSize} 选好音效后写 {@code Square1SoundQueue}，而本作
     * {@code Player} 既不发声、也没有对应的音效名——{@link #channelOf} 对未知名返回
     * {@code CH_NONE}，{@code play()} 直接静默 return，所以「按跳只有动画没有声」。
     *
     * <p>两档共用长度 {@code $28}（asm:15195）；起手频率索引小跳 {@code $26}
     * （asm:15183 {@code lda #$26}）、大跳 {@code $18}（asm:15187 {@code lda #$18}）。
     * 后两段（asm:15196-15209）<b>只写</b> control/sweep 寄存器
     * （{@code $82/$a7 → $5f/$f6 → $48/$bc}），一次都不碰频率寄存器——所以音高
     * 走向完全由 {@code $4001} 的扫频单元产生：前两段 shift 7/6 把周期略微推大
     * （音高微降），第三段 {@code $bc} 的 negate 位一补数把周期持续减小（音高上扬）。
     */
    private static void jumpSfx() {
        System.out.println("[Audio] 跳跃音效（Sfx_SmallJump / Sfx_BigJump）");

        Asserts.eq("小跳走方波1", channelOf("smalljump"), Sfx.CH_SQ1);
        Asserts.eq("大跳走方波1", channelOf("bigjump"), Sfx.CH_SQ1);

        Sfx s = new Sfx();
        s.play("smalljump");
        Asserts.that("小跳能被启动", s.playing(Sfx.CH_SQ1), "没有占住方波1");
        Asserts.eq("小跳长度 $28", s.framesLeft(Sfx.CH_SQ1), 0x28);
        Asserts.eq("小跳起手频率取 FREQ[$26]",
                s.period(Sfx.CH_SQ1), MusicData.periodOf(0x26));
        int smallPeriod = s.period(Sfx.CH_SQ1);

        Sfx b = new Sfx();
        b.play("bigjump");
        Asserts.that("大跳能被启动", b.playing(Sfx.CH_SQ1), "没有占住方波1");
        Asserts.eq("大跳长度 $28", b.framesLeft(Sfx.CH_SQ1), 0x28);
        Asserts.eq("大跳起手频率取 FREQ[$18]",
                b.period(Sfx.CH_SQ1), MusicData.periodOf(0x18));
        Asserts.that("大小跳音高不同", smallPeriod != b.period(Sfx.CH_SQ1),
                "两档频率相同，等于只有一种跳声");

        // 真的出声：防「名字登记了、采样全 0」这种假接线。
        int nz = 0;
        for (int i = 0; i < 0x28; i++) {
            if (s.sampleFor(Sfx.CH_SQ1, 1.0 / 40.0) != 0.0) {
                nz++;
            }
            s.tick();
        }
        Asserts.eq("小跳 $28 帧内每帧都有非零采样", nz, 0x28);
        Asserts.that("小跳播完自动释放通道", !s.playing(Sfx.CH_SQ1), "还占着方波1");

        // ---- 扫频位域：这是「音高走向」的全部来源 ----
        // $a7 = 启用/add/shift 7/div 2 → 周期略增（音高微降）
        // $f6 = 启用/add/shift 6/div 7 → 也略增
        // $bc = 启用/negate/shift 4/div 3 → 一补数把周期持续压小（音高上扬）
        Asserts.eq("sweep 未 negate 时周期略增（$a7）",
                Sfx.sweepTarget(254, 0xa7), 255);
        Asserts.eq("sweep shift 6（$f6）同样略增",
                Sfx.sweepTarget(254, 0xf6), 257);
        Asserts.eq("sweep negate（$bc）用一补数把周期减小",
                Sfx.sweepTarget(254, 0xbc), 254 - 15 - 1);

        int[] ps = new int[0x28];
        Sfx t = new Sfx();
        t.play("smalljump");
        for (int i = 0; i < 0x28; i++) {
            ps[i] = t.period(Sfx.CH_SQ1);
            t.sampleFor(Sfx.CH_SQ1, 1.0 / 40.0);
            t.tick();
        }
        Asserts.that("前段音高不升（shift 7 只会把周期推大）", ps[2] >= ps[0],
                "周期反而变小：" + ps[0] + "→" + ps[2]);
        Asserts.that("第三段把周期压到起手的一半以下", ps[0x27] * 2 < ps[0],
                "末段周期 " + ps[0x27] + " 不够低，等于扫频没生效");
        boolean monoDown = true;
        for (int i = 12; i < 0x28; i++) {
            if (ps[i] > ps[i - 1]) {
                monoDown = false;
                break;
            }
        }
        Asserts.that("第三段周期单调下降（音高持续上扬）", monoDown, "中途有回跳");

        int[] pb = new int[0x28];
        Sfx tb = new Sfx();
        tb.play("bigjump");
        for (int i = 0; i < 0x28; i++) {
            pb[i] = tb.period(Sfx.CH_SQ1);
            tb.sampleFor(Sfx.CH_SQ1, 1.0 / 40.0);
            tb.tick();
        }
        Asserts.that("大跳也走上扬（末段不到起手一半）", pb[0x27] * 2 < pb[0],
                "末段周期 " + pb[0x27] + " 起手 " + pb[0]);

        // ---- 占空比与包络：$4000 的另一半 ----
        // NES 序列 duty2 = [0,0,0,0,1,1,1,1]：相位 0..3/8 为低、4..7/8 为高。
        // 极性本身不影响听感（方波反相同音），这里锁的是序列形状。
        Asserts.that("50% 占空比前半为低电平", !Sfx.dutyLevel(0.1, 2),
                "相位 0.1 应落在序列低半段");
        Asserts.that("50% 占空比后半为高电平", Sfx.dutyLevel(0.6, 2),
                "相位 0.6 应落在序列高半段");
        Asserts.that("12.5% 占空比只有最后一格为高", Sfx.dutyLevel(0.9, 0),
                "duty0 只在 index 7 为高");
        Asserts.that("25% 占空比在中点为低电平", !Sfx.dutyLevel(0.5, 1),
                "25% 占空比只有最后 1/4 为高");
        Asserts.that("第二段 $5f 是恒音量（d4=1）", (Sfx.JUMP_REG0_P2 & 0x10) != 0,
                "d4=0 会被当成衰减包络，第二段音量会掉");
        Asserts.that("第一段 $82 走衰减包络（d4=0）", (Sfx.JUMP_REG0_P1 & 0x10) == 0,
                "d4=1 则第一段不衰减");
    }

    private static void pauseCueAndMusicFreeze() {
        System.out.println("[Audio] 暂停提示音与音乐冻结");

        Asserts.eq("暂停提示音走方波1", channelOf("pause"), Sfx.CH_SQ1);

        Sfx p = new Sfx();
        p.play("pause");
        int a = MusicData.periodOf(0x44);
        int b = MusicData.periodOf(0x64);
        Asserts.eq("暂停首音周期 $44", p.period(Sfx.CH_SQ1), a);
        // 换音判定读的是「本帧开头的计数器值」，$2a 起第 7 帧才读到 $24
        for (int i = 0; i < 7; i++) {
            p.tick();
        }
        Asserts.eq("第 7 帧换到第二音 $64", p.period(Sfx.CH_SQ1), b);
        for (int i = 0; i < 6; i++) {
            p.tick();
        }
        Asserts.eq("第 13 帧回到第一音 $44", p.period(Sfx.CH_SQ1), a);
        for (int i = 0; i < 6; i++) {
            p.tick();
        }
        Asserts.eq("第 19 帧再换第二音 $64", p.period(Sfx.CH_SQ1), b);
        Asserts.eq("暂停提示音还剩 23 帧", p.framesLeft(Sfx.CH_SQ1), 42 - 19);

        MusicPlayer m = MusicPlayer.forSong(MusicPlayer.Song.AREA_UNDERGROUND);
        for (int i = 0; i < 20; i++) {
            m.tickFrame();
        }
        int posBefore = m.sq2Pos();
        m.setPaused(true);
        for (int i = 0; i < 30; i++) {
            m.tickFrame();
        }
        Asserts.eq("暂停期间音乐指针不动", m.sq2Pos(), posBefore);
        Asserts.that("暂停期间不会判成播完", !m.finished(), "暂停被判成播完");

        short[] buf = new short[64];
        m.render(buf, buf.length);
        Asserts.that("暂停且无提示音时输出为零", allZero(buf), "暂停时配乐仍在发声");

        m.sfx().play("pause");
        m.render(buf, buf.length);
        Asserts.that("暂停提示音仍能出声", !allZero(buf), "提示音被一起静音了");
        m.sfx().stop();

        m.setPaused(false);
        for (int i = 0; i < 60; i++) {
            m.tickFrame();
        }
        Asserts.that("取消暂停后从原位置继续", m.sq2Pos() != posBefore,
                "取消暂停后指针没动，pos=" + m.sq2Pos());
    }

    private static boolean allZero(short[] buf) {
        for (short s : buf) {
            if (s != 0) {
                return false;
            }
        }
        return true;
    }

    private static String ints(int n) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(i);
        }
        return sb.append(']').toString();
    }
}