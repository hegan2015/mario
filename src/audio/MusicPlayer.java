package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * SMB1 音乐播放器：按原版帧率推进音符流，实时合成 NES 风格波形。
 *
 * <p><b>为什么按帧推进</b>：原版 {@code MusicHandler}（asm:15611）由 NMI 每帧调用一次，
 * 音符切换只发生在帧边界。这里照搬「每帧更新通道状态、帧内连续合成」，
 * 时间网格因此与原版一致。
 *
 * <p><b>支持哪些曲目</b>：{@link #play(Song)} / {@link #forSong} 可按
 * {@link SongData} 里任意一首曲的 header 驱动播放，不再写死地面关数据。
 * {@link #groundLoop()} 保留为兼容入口，行为与改造前完全一致（33 段顺序循环）。
 *
 * <p><b>三条数据通路的差异（最容易写错的地方）</b>，见 asm:16028-16051 的格式定义：
 * <ul>
 *   <li><b>方波2 / 三角波</b>：bit7=1 是独立的长度字节（{@code ProcessLengthData}，
 *       索引 {@code (b&7)+$18}），bit7=0 是音符；方波2 的 {@code $00} 是<b>整段终止符</b>，
 *       三角波的 {@code $00} 只是跳过这个音符（asm:16036-16037）。</li>
 *   <li><b>方波1</b>：单字节同时编码长度与音高——长度位序是 d0,d7,d6
 *       （{@code AlternateLengthHandler}，asm:15910），音高是 {@code b&$3e}；
 *       {@code $00} 只表示装载备用控制字节 {@code $83/$94}。</li>
 *   <li><b>噪声</b>：同样单字节编码，音高是 {@code b&$3e}；{@code $00} 让偏移回到
 *       本段噪声块首（{@code NoiseDataLoopbackOfs}），不是整段结束。</li>
 * </ul>
 *
 * <p><b>音量</b>：包络按 {@code AreaMusicEnvData}（asm:16328）逐帧查表——
 * 换音符时 {@code Squ2_EnvelopeDataCtrl} 置 {@code $08}，每帧先 {@code dec} 再查表
 * （asm:15756-15760），所以索引从 7 递减到 0，音量 8→7→6→…→0，之后保持 0。
 * 这就是原版那种短促衰减，不是自创的等比衰减。
 *
 * <p><b>鼓</b>：asm:15870-15905 分三档，写的是硬件寄存器——
 * {@code $400C}=音量（{@code $1c} 恒定音量 12）、{@code $400E}=噪声周期索引、
 * {@code $400F}=长度计数器装载值。写完寄存器之后就没有任何软件计数器参与收尾
 * （{@code Noise_BeatLenCounter} 只决定<em>下一次换拍</em>的时刻，asm:15858），
 * 所以发声时长完全由 NES 硬件长度计数器决定，它以帧序列器的半帧时钟递减，
 * NTSC 下 14913 个 CPU 周期一次 ≈ 120Hz。因此装载值对应表项 N 只等于
 * N 个<b>半帧</b> = N/2 个 60Hz 帧：装 {@code $18}→表项 2→1 帧，
 * 装 {@code $58}→表项 10→5 帧。<b>把装载值直接当 60Hz 帧数是错的（长两倍）。</b>
 *
 * <p><b>哪些曲子有鼓</b>：asm:15854-15857 {@code lda AreaMusicBuffer / and #%11110011 /
 * beq ExitMusicHandler}——只有区域曲会进噪声例程，地下关（$04）、城堡关（$08）
 * 以及全部事件曲（播放事件曲时 {@code AreaMusicBuffer} 被清 0，asm:15631）都没有鼓。
 *
 * <p><b>仍非逐采样等价</b>：脉冲波是理想方波、三角波是 16 级阶梯、噪声用 LFSR 近似，
 * 没有模拟 NES 的模拟低通与混响。音高、节奏、段落与原版一致，波形不等价。
 * 原版的 {@code WaterEventMusEnvData} / {@code EndOfCastleMusicEnvData} 两套包络，
 * 以及 death 音乐不衰减包络等细节尚未移植，统一用 {@code AreaMusicEnvData}。
 */
public final class MusicPlayer {

    /**
     * NES 长度计数器装载表（{@code $400F} 的 bit7-3 作索引），单位是<b>半帧</b>：
     * 长度计数器由帧序列器的半帧时钟驱动，NTSC 约 120Hz。
     * 硬件规格参数，不是 ROM 数据。
     */
    private static final int[] NES_LENGTH = {
        10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14,
        12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30,
    };

    /**
     * NES 噪声通道 16 档定时器周期（CPU 时钟周期），{@code $400E} 低 4 位作索引。
     * 硬件规格参数。周期越小，LFSR 时钟越快、噪声越「尖」。
     *
     * <p>包级可见：{@code Sfx} 的碎砖音效也直接写这个寄存器，必须用同一张表。
     */
    static final int[] NOISE_PERIODS = {
        4, 8, 16, 32, 64, 96, 128, 160, 202, 254, 380, 508, 762, 1016, 2034, 4068,
    };

    /** 地面关数据块（{@link MusicData#GROUND_MUSIC}）在 {@link SongData#POOL} 里的起点。 */
    public static final int GROUND_BEGIN = SongData.GROUNDLEVELPART1.sq2();
    /** 地面关数据块的终点（不含），即 {@code CastleMusData} 起点。 */
    public static final int GROUND_END = SongData.CASTLEMUSDATA;

    /** 鼓的三档：静音 / 短 / 强 / 长，对应 asm:15873-15897 的分支。 */
    enum Beat { SILENT, SHORT, STRONG, LONG }

    /**
     * 判定节拍类型，照 asm:15873-15881：
     * {@code t = 字节 & $3e}；{@code $30} 长鼓、{@code $20} 强鼓、含 {@code $10} 位短鼓、其余静音。
     */
    static Beat classifyBeat(int raw) {
        int t = raw & 0x3e;
        if (t == 0x00) {
            return Beat.SILENT;
        }
        if (t == 0x30) {
            return Beat.LONG;
        }
        if (t == 0x20) {
            return Beat.STRONG;
        }
        if ((t & 0x10) != 0) {
            return Beat.SHORT;
        }
        return Beat.SILENT;
    }

    /** 鼓的噪声周期索引，照 asm:15883-15896 的 {@code ldx} 立即数。 */
    static int beatPeriodIndex(Beat beat) {
        return switch (beat) {
            case LONG, SHORT -> 0x03;
            case STRONG -> 0x0c;
            case SILENT -> -1;
        };
    }

    /** 鼓的长度计数器装载值，照 asm:15884-15896 的 {@code ldy} 立即数。 */
    static int beatLengthLoad(Beat beat) {
        return switch (beat) {
            case LONG -> 0x58;
            case SHORT, STRONG -> 0x18;
            case SILENT -> 0x10;
        };
    }

    /** 装载值 → NES 长度计数器表项（{@code $400F} 的 bit7-3 → 长度表），单位是半帧（120Hz）。 */
    static int lengthFrames(int load) {
        return NES_LENGTH[(load >> 3) & 0x1f];
    }

    /** 半帧数 → 60Hz 帧数（向上取整，与原版最多差 1 帧）。 */
    static int framesAt60(int halfFrames) {
        return (halfFrames + 1) / 2;
    }

    /** 装载值 → 实际发声的 60Hz 帧数。 */
    static int soundingFrames(int load) {
        return framesAt60(lengthFrames(load));
    }

    /**
     * 一段可播放数据：字节来源（整池或地面关切片）+ 四个通道绝对偏移 + 长度表偏移。
     *
     * <p>偏移是相对 {@link #data} 的绝对下标；{@link #dataEnd} 是本曲的上界（不含），
     * 通道读越界时按「数据结束」处理，绝不会绕回别的曲目（这就是防「读到别人音符」的闸门）。
     *
     * @param song  曲目（地面关分段来自 {@link MusicData.Track} 时为 null）
     * @param drums 该段是否驱动噪声通道，照 asm:15854-15857
     */
    public record Segment(SongData.Song song, int[] data, int dataEnd,
                          int sq2, int squ1, int tri, int noise, int lenOfs, boolean drums) {

        /** 实际可读上界（数组长度与曲目上界取小）。 */
        public int limit() {
            return Math.min(dataEnd, data.length);
        }
    }

    /**
     * 曲目窗口上界：本曲最后一个字节的下一个下标。
     *
     * <p>地面关各段的 header 偏移会指向后续段里共享的噪声块（如 P1 的 noise 落在
     * P2A 起点之后），所以整块地面关用同一个窗口 {@code [73, 492)}；其余曲目取
     * 「下一首曲的起点」，正好是 ROM 里相邻两首的分界。
     */
    public static int windowEnd(SongData.Song song) {
        int start = song.sq2();
        if (start >= GROUND_BEGIN && start < GROUND_END) {
            return GROUND_END;                 // 地面关共享噪声块，整块同窗口
        }
        int best = SongData.POOL_SIZE;
        for (SongData.Song other : SongData.ALL) {
            int s = other.sq2();
            if (s > start && s < best) {
                best = s;
            }
        }
        return best;
    }

    /**
     * 该曲是否驱动噪声通道（鼓），照 asm:15854-15857 与 asm:15631：
     * 地下关、城堡关、以及全部事件曲都不进噪声例程。
     */
    public static boolean drumsFor(SongData.Song song) {
        if (song == SongData.UNDERGROUNDMUS || song == SongData.CASTLEMUS || song == SongData.SILENCE) {
            return false;
        }
        for (SongData.Song event : SongData.EVENT_INDEX) {
            if (event == song) {
                return false;
            }
        }
        return true;
    }

    /** 曲目 header → 播放器分段（唯一的偏移换算点）。 */
    public static Segment segmentOf(SongData.Song song) {
        // time-up 曲的长度表偏移要再加 NoteLengthTblAdder=$08（asm:15633-15637）。
        int adder = song == SongData.TIMERUNNINGOUT ? 0x08 : 0x00;
        return new Segment(song, SongData.POOL, windowEnd(song),
                song.sq2(), song.sq1(), song.tri(), song.noise(),
                song.lenOfs() + adder, drumsFor(song));
    }

    /** 地面关分段（{@link MusicData.Track}）→ 播放器分段；偏移相对 419 字节切片。 */
    public static Segment segmentOf(MusicData.Track track) {
        return new Segment(null, MusicData.GROUND_MUSIC, MusicData.GROUND_MUSIC.length,
                track.sq2(), track.squ1(), track.tri(), track.noise(), track.lenOfs(), true);
    }

    /** 地面关 33 段（顺序见 {@link MusicData#GROUND_SEQUENCE}）。 */
    public static Segment[] groundSegments() {
        MusicData.Track[] tracks = MusicData.GROUND_SEQUENCE;
        Segment[] segs = new Segment[tracks.length];
        for (int i = 0; i < tracks.length; i++) {
            segs[i] = segmentOf(tracks[i]);
        }
        return segs;
    }

    /**
     * ui 层可直接使用的曲目句柄。
     *
     * <p>事件曲来自 {@link SongData#EVENT_INDEX}（asm:15966-15973），区域曲来自
     * {@link SongData#AREA_INDEX}（asm:15975-15982）。{@link #AREA_GROUND} 是地面关
     * BGM，播放时展开为 33 段循环。
     *
     * <p><b>注意</b>：1-UP、变身/道具提示在原版是<b>音效</b>
     * （{@code Sfx_ExtraLife} 等，asm:566 / asm:1302 / asm:15510 起的音效例程），
     * 不是音乐曲目，所以这里没有对应常量；要播这些音效需要另做音效通道。
     */
    public enum Song {
        /** 死亡（EVENT_INDEX[0]）。 */
        DIE(SongData.DEATHMUS),
        /** GAME OVER（EVENT_INDEX[1]）。 */
        GAME_OVER(SongData.GAMEOVERMUS),
        /** 胜利（EVENT_INDEX[2]，原版会自我循环，见 asm:15709；这里按事件曲播一次）。 */
        VICTORY(SongData.VICTORYMUS),
        /** 城堡过关（EVENT_INDEX[3]）。 */
        WIN_CASTLE(SongData.WINCASTLEMUS),
        /** 备用 GAME OVER（EVENT_INDEX[4]，与 [1] 同一份数据）。 */
        ALT_GAME_OVER(SongData.GAMEOVERMUS),
        /** 关卡通过（EVENT_INDEX[5]）。 */
        LEVEL_COMPLETE(SongData.ENDOFLEVELMUS),
        /** 时间到（EVENT_INDEX[6]，长度表偏移另加 $08，播放更快）。 */
        TIME_UP(SongData.TIMERUNNINGOUT),
        /** 静音（EVENT_INDEX[7] / AREA_INDEX[7]，数据只有 $00）。 */
        SILENCE(SongData.SILENCE),
        /** 地面关 BGM（AREA_INDEX[0]），33 段循环。 */
        AREA_GROUND(SongData.GROUNDLEVELPART1),
        /** 水下关（AREA_INDEX[1]）。 */
        AREA_WATER(SongData.WATERMUS),
        /** 地下关（AREA_INDEX[2]，无鼓）。 */
        AREA_UNDERGROUND(SongData.UNDERGROUNDMUS),
        /** 城堡关（AREA_INDEX[3]，无鼓）。 */
        AREA_CASTLE(SongData.CASTLEMUS),
        /** 无敌星（AREA_INDEX[4] / [6]）。 */
        AREA_STAR(SongData.STAR_CLOUD),
        /** 进关小前奏（AREA_INDEX[5]）。 */
        AREA_PIPE_LEADIN(SongData.GROUNDLEVELLEADIN);

        private final SongData.Song source;

        Song(SongData.Song source) {
            this.source = source;
        }

        /** 对应的原始 header。 */
        public SongData.Song source() {
            return source;
        }

        /** 该曲在区域曲表里（而不是事件曲表）。 */
        public boolean area() {
            return name().startsWith("AREA_");
        }
    }

    /**
     * 方波通道状态（方波2 与方波1 共用结构，取数规则不同）。
     */
    private static final class Pulse {
        int[] data = MusicData.GROUND_MUSIC;
        int limit = data.length;

        int pos;
        int lenCounter;
        int lenBuffer = 1;
        int period = -1;      // -1 = 静音
        int envCtrl;
        int vol;
        boolean square1;
        boolean ended;
        boolean altReg;       // 方波1 的 AltRegContentFlag 是否已装载
        double phase;

        void reset(int offset, int[] data, int limit, boolean square1) {
            this.data = data;
            this.limit = limit;
            pos = Math.max(offset, 0);
            lenCounter = 1;
            lenBuffer = 1;
            period = -1;
            envCtrl = 0;
            vol = 0;
            this.square1 = square1;
            // header 偏移 $00 表示该通道整条跳过（asm:15765 beq HandleTriangleMusic），
            // SongData 把这种情况编码成 -1。
            ended = offset < 0;
            altReg = false;
            phase = 0;
        }

        /** 曲终时把通道置静音（原版 asm:15724-15731 清控制寄存器）。 */
        void stop() {
            ended = true;
            period = -1;
            vol = 0;
            envCtrl = 0;
        }

        void tick(int lenOfs) {
            if (ended) {
                return;
            }
            if (lenCounter > 0) {
                lenCounter--;
            }
            if (lenCounter == 0) {
                if (square1) {
                    fetchSquare1(lenOfs);
                } else {
                    fetchSquare2(lenOfs);
                }
                if (ended) {
                    return;            // asm:15702 直接跳出，不做包络装载
                }
            }
            updateEnvelope();
        }

        private int nextByte() {
            if (pos >= limit) {
                return -1;             // 越界：当作终止符处理，绝不回绕到别的曲目
            }
            return data[pos++] & 0xff;
        }

        /** 方波2：bit7=长度字节，$00=整段终止（asm:15696-15748）。 */
        private void fetchSquare2(int lenOfs) {
            int b = nextByte();
            if (b < 0 || b == 0x00) {
                ended = true;          // asm:15702 beq EndOfMusicData
                period = -1;
                vol = 0;
                return;
            }
            if ((b & 0x80) != 0) {
                lenBuffer = MusicData.lengthOf(b, lenOfs);   // asm:15733 Squ2LengthHandler
                b = nextByte();
                if (b < 0 || b == 0x00) {
                    ended = true;
                    period = -1;
                    vol = 0;
                    return;
                }
            }
            setNote(b & 0x7f);
            lenCounter = lenBuffer;
        }

        /** 方波1：单字节编码，长度位序 d0,d7,d6，音高 b&$3e（asm:15764-15793）。 */
        private void fetchSquare1(int lenOfs) {
            int b;
            while (true) {
                b = nextByte();
                if (b < 0) {
                    ended = true;
                    period = -1;
                    vol = 0;
                    return;
                }
                if (b != 0x00) {
                    break;
                }
                altReg = true;         // asm:15775-15779 装载 $83/$94 备用控制字节
            }
            lenBuffer = MusicData.lengthOfAlt(b, lenOfs);
            setNote(b & 0x3e);
            lenCounter = lenBuffer;
        }

        /** 取频率寄存器；低字节为 0 即休止（asm:15145 beq NoTone → envCtrl=0）。 */
        private void setNote(int note) {
            int p = MusicData.periodOf(note);
            if (p < 0) {
                period = -1;
                envCtrl = 0;
                return;
            }
            period = p;
            envCtrl = 8;               // LoadControlRegs 对地面关返回 $08
        }

        /** 逐帧包络：先 dec 再查表（asm:15756-15760）。 */
        private void updateEnvelope() {
            if (envCtrl != 0) {
                envCtrl--;
            }
            int i = Math.min(envCtrl, MusicData.AREA_ENV.length - 1);
            vol = MusicData.AREA_ENV[i] & 0x0f;
        }

        double sample(double invRate) {
            if (period < 0 || vol <= 0) {
                return 0;
            }
            phase += MusicData.freqOf(period) * invRate;
            phase -= Math.floor(phase);
            double v = phase < 0.5 ? 1.0 : -1.0;      // $9x 的占空比位 d7d6=10 → 50%
            return v * (vol / 15.0);
        }
    }

    /** 三角波通道（asm:15811-15852）：无音量控制，$00 跳过音符而不是终止。 */
    private static final class Tri {
        int[] data = MusicData.GROUND_MUSIC;
        int limit = data.length;

        int pos;
        int lenCounter;
        int lenBuffer = 1;
        int period = -1;
        boolean ended;
        double phase;

        void reset(int offset, int[] data, int limit) {
            this.data = data;
            this.limit = limit;
            pos = offset;
            lenCounter = 1;
            lenBuffer = 1;
            period = -1;
            ended = false;
            phase = 0;
        }

        void stop() {
            ended = true;
            period = -1;
        }

        void tick(int lenOfs) {
            if (ended) {
                return;
            }
            if (lenCounter > 0) {
                lenCounter--;
            }
            if (lenCounter > 0) {
                return;
            }
            if (pos >= limit) {
                ended = true;
                return;
            }
            int b = data[pos++] & 0xff;
            if (b == 0x00) {
                return;                // asm:15818 beq LoadTriCtrlReg：跳过本音符
            }
            if ((b & 0x80) != 0) {
                lenBuffer = MusicData.lengthOf(b, lenOfs);   // 三角波走 ProcessLengthData
                if (pos >= limit) {
                    ended = true;
                    return;
                }
                b = data[pos++] & 0xff;
                if (b == 0x00) {
                    return;
                }
            }
            int p = MusicData.periodOf(b & 0x7f);
            if (p >= 0) {
                period = p;            // 低字节为 0 时原版不动频率寄存器，保持前一个音
            }
            lenCounter = lenBuffer;
        }

        /** NES 三角波是 16 级阶梯（32 步一周期）。 */
        double sample(double invRate) {
            if (period < 0) {
                return 0;
            }
            phase += MusicData.triFreqOf(period) * invRate;
            phase -= Math.floor(phase);
            int s = (int) (phase * 32);
            int step = s < 16 ? s : 31 - s;
            return (step / 15.0) * 2.0 - 1.0;
        }
    }

    /** 噪声通道（鼓），照 asm:15854-15905。 */
    private static final class Noise {
        int[] data = MusicData.GROUND_MUSIC;
        int limit = data.length;

        int pos;
        int loopback;
        int beatLen;
        int periodIdx = -1;
        /** 剩余发声<b>半帧</b>数：硬件长度计数器以 120Hz 递减，故每帧减 2。 */
        int halfFrames;
        boolean enabled = true;
        int lfsr = 0x7fff;
        boolean ended;
        double phase;

        void reset(int offset, int[] data, int limit, boolean drums) {
            this.data = data;
            this.limit = limit;
            pos = offset;
            loopback = offset;         // NoiseDataLoopbackOfs = header 的噪声偏移
            beatLen = 1;
            periodIdx = -1;
            halfFrames = 0;
            enabled = drums;
            ended = false;
            phase = 0;
        }

        void stop() {
            ended = true;
            periodIdx = -1;
            halfFrames = 0;
        }

        void tick(int lenOfs) {
            if (ended || !enabled) {
                // 原版地下/城堡关与事件曲整段跳过噪声例程（asm:15854-15857），
                // 这时也不改 $400C，等于沿用上一次的噪声状态；这里直接静音。
                return;
            }
            // 硬件长度计数器由帧序列器的半帧时钟（≈120Hz）递减，
            // 也就是一个 60Hz 帧消耗两个半帧：每帧减 2。
            //
            // 曾经写成「每两帧减一」，把 120Hz 当成 60Hz 用，
            // 结果所有鼓声都比硬件长 4 倍：长鼓实测连续响 21 帧（应为 5），
            // 地面关一圈有 50% 的帧在响，鼓点糊成一片。
            if (halfFrames > 0) {
                halfFrames = Math.max(0, halfFrames - 2);
            }
            // 换拍间隔：Noise_BeatLenCounter 每帧 dec（asm:15858）
            if (beatLen > 0) {
                beatLen--;
            }
            if (beatLen > 0) {
                return;
            }
            int b;
            int guard = 0;
            while (true) {
                if (pos >= limit) {
                    pos = loopback;    // 防御：绝不越界读进后面的曲目
                }
                b = data[pos++] & 0xff;
                if (b != 0x00) {
                    break;
                }
                pos = loopback;        // asm:15866 数据为 0 → 重装噪声块偏移
                if (++guard > data.length) {
                    enabled = false;   // 全零块在原版会死循环，这里防御性关闭
                    periodIdx = -1;
                    halfFrames = 0;
                    return;
                }
            }
            Beat beat = classifyBeat(b);
            beatLen = MusicData.lengthOfAlt(b, lenOfs);
            periodIdx = beatPeriodIndex(beat);
            halfFrames = beat == Beat.SILENT ? 0 : lengthFrames(beatLengthLoad(beat));
            if (beatLen == 0) {
                beatLen = 1;
            }
        }

        boolean active() {
            return enabled && periodIdx >= 0 && halfFrames > 0;
        }

        double sample(double invRate) {
            if (!active()) {
                return 0;
            }
            int cpuPeriod = NOISE_PERIODS[periodIdx & 0x0f];
            phase += (MusicData.CPU_HZ / (double) cpuPeriod) * invRate;
            while (phase >= 1.0) {
                phase -= 1.0;
                int fb = (lfsr ^ (lfsr >> 1)) & 1;         // 短模式抽头 bit0/bit1
                lfsr = (lfsr >> 1) | (fb << 14);
            }
            return ((lfsr & 1) == 0 ? 1.0 : -1.0) * (12.0 / 15.0);
        }
    }

    private final Pulse squ2 = new Pulse();
    private final Pulse squ1 = new Pulse();
    private final Tri tri = new Tri();
    private final Noise noise = new Noise();
    private final Sfx sfx = new Sfx();
    private Segment[] sequence;
    private int seqIndex;
    private boolean looping;
    private boolean finished;
    /**
     * 暂停中（需求 S-07）。
     *
     * <p>对应原版 {@code GamePauseStatus} 的 bit0：置位时主循环跳过
     * {@code RunSoundSubroutines}（asm:15055-15063），同时 {@code SND_MASTERCTRL_REG}
     * 被清成 0 关掉全部通道。音乐指针（{@code MusicOffset_*}）不动，所以取消暂停后
     * <b>从原位置续播</b>，不需要重新选曲——这也是这里不用 {@link #silence()} 的原因：
     * 那会把曲目 reset 掉。
     *
     * <p>暂停音效本身仍要出声（它自己把声音再打开，asm:15071-15072），
     * 所以暂停期间只留方波1 那一路。
     */
    private boolean paused;
    private volatile boolean running;
    private SourceDataLine line;
    private Thread thread;

    /** 单段播放（不回绕），用于单段试听与自测。 */
    public MusicPlayer(MusicData.Track track) {
        this(new Segment[] {segmentOf(track)}, false);
    }

    /** 单段播放（不回绕）：任意曲目/任意分段。 */
    public MusicPlayer(Segment segment) {
        this(new Segment[] {segment}, false);
    }

    private MusicPlayer(Segment[] segments, boolean loop) {
        setSequence(segments, loop);
    }

    /** 地面关 33 段完整循环，照 asm:15642-15656 与 asm:15984-15993。 */
    public static MusicPlayer groundLoop() {
        return new MusicPlayer(groundSegments(), true);
    }

    /** 任意一首曲目，播一次即停（事件曲语义，asm:15706-15731）。 */
    public static MusicPlayer forSong(SongData.Song song) {
        return new MusicPlayer(segmentOf(song));
    }

    /**
     * 该曲目句柄是否按「区域曲」语义循环播放，照 asm:15711-15716。
     *
     * <p>原版在 {@code EndOfMusicData} 处判断：{@code lda AreaMusicBuffer}
     * {@code and #%01011111} {@code bne MusicLoopBack}——只要缓冲区里还剩任何区域曲
     * （bit0 地面 / bit1 水下 / bit2 地下 / bit3 城堡 / bit4 无敌星），曲终就
     * {@code MusicLoopBack} 重头再来。掩码里的 {@code $20}（bit5，进关小前奏）被
     * 刻意排除，所以小前奏与全部事件曲都是播一次即停。
     *
     * <p><b>为什么要单独判一次</b>：早先只有 {@link Song#AREA_GROUND} 走
     * 33 段循环，其余区域曲交给 {@code forSong(SongData.Song)} 播一次就
     * {@code finish()}。地下曲一遍 756 帧（约 12.6 秒）、城堡 480 帧、水下 1536 帧，
     * 放完即永久静音——这就是「进 1-2 后背景音乐突然没了」的根因。
     */
    public static boolean loopsAsAreaMusic(Song song) {
        return switch (song) {
            case AREA_GROUND, AREA_WATER, AREA_UNDERGROUND, AREA_CASTLE, AREA_STAR -> true;
            // 进关小前奏（bit5 被掩码排除）与全部事件曲：播一次即停。
            default -> false;
        };
    }

    /**
     * 按 ui 层的曲目句柄取播放器：{@link Song#AREA_GROUND} 展开为 33 段循环，
     * 其余区域曲单段循环，事件曲播一次。
     */
    public static MusicPlayer forSong(Song song) {
        if (song == Song.AREA_GROUND) {
            return groundLoop();
        }
        return new MusicPlayer(new Segment[] {segmentOf(song.source())}, loopsAsAreaMusic(song));
    }

    /**
     * ui 层统一入口，等价于 {@code forSong(Song)}。
     *
     * <pre>{@code
     * MusicPlayer music = MusicPlayer.forSong(MusicPlayer.Song.DIE);
     * }</pre>
     *
     * <p>需要复用同一个实例（避免每首曲都新开一条播放线程）时用实例方法
     * {@link #play(Song)}。
     */
    public static MusicPlayer forCue(Song song) {
        return forSong(song);
    }

    /** 任意分段序列；{@code loop} 为 true 时读完一段回到下一段（末段回到首段）。 */
    public static MusicPlayer forSequence(Segment[] segments, boolean loop) {
        return new MusicPlayer(segments, loop);
    }

    /** 区域音乐索引（{@code SongData.AREA_INDEX}，0..7），播一次即停。 */
    public static MusicPlayer forArea(int areaIndex) {
        return forSong(at(SongData.AREA_INDEX, areaIndex, "区域"));
    }

    /** 事件音乐索引（{@code SongData.EVENT_INDEX}，0..7），播一次即停。 */
    public static MusicPlayer forEvent(int eventIndex) {
        return forSong(at(SongData.EVENT_INDEX, eventIndex, "事件"));
    }

    private static SongData.Song at(SongData.Song[] table, int index, String what) {
        if (index < 0 || index >= table.length) {
            throw new IllegalArgumentException(what + "曲索引越界：" + index);
        }
        return table[index];
    }

    private void setSequence(Segment[] segments, boolean loop) {
        if (segments.length == 0) {
            throw new IllegalArgumentException("曲目序列不能为空");
        }
        sequence = segments.clone();
        looping = loop;
        load(0);
    }

    private void load(int index) {
        seqIndex = index;
        Segment s = sequence[index];
        int limit = s.limit();
        squ2.reset(s.sq2(), s.data(), limit, false);
        squ1.reset(s.squ1(), s.data(), limit, true);   // squ1 < 0：偏移为负，首字节即结束
        tri.reset(s.tri(), s.data(), limit);
        noise.reset(s.noise(), s.data(), limit, s.drums());
        finished = false;
    }

    private void finish() {
        finished = true;
        squ2.stop();
        squ1.stop();
        tri.stop();
        noise.stop();
    }

    /** 实例复用：切到另一首曲目，从曲首开始播一次。 */
    public synchronized MusicPlayer play(SongData.Song song) {
        setSequence(new Segment[] {segmentOf(song)}, false);
        return this;
    }

    /** 实例复用：切到另一首曲目，从曲首开始；区域曲循环、事件曲播一次（见 {@link #loopsAsAreaMusic}）。 */
    public synchronized MusicPlayer play(Song song) {
        if (song == Song.AREA_GROUND) {
            setSequence(groundSegments(), true);
        } else {
            // 不能直接调 play(SongData.Song)：那条路径一律不循环，区域曲会放完即静音。
            setSequence(new Segment[] {segmentOf(song.source())}, loopsAsAreaMusic(song));
        }
        return this;
    }

    /** 回到曲首。 */
    public synchronized void rewind() {
        load(0);
    }

    /**
     * 静音：停掉当前曲目，但保留播放线程与通道状态。
     *
     * <p>对应原版 asm:10087 {@code SetM2} 的静音——塌桥演出结束后要安静下来，
     * 之后的 {@code WIN_CASTLE} 还得在同一条线程上接着播。所以这里只
     * {@link #finish()}，不能用 {@link #stop()}（那会关掉音频设备）。
     */
    public synchronized void silence() {
        finish();
    }

    /** 音效对象：占用通道的短音，由 {@code SoundQueue} 触发。 */
    public Sfx sfx() {
        return sfx;
    }

    /**
     * 暂停/恢复音乐（需求 S-07）。
     *
     * <p>暂停时音乐数据不再推进、三条配乐通道静音，但音效仍照常推进——
     * 暂停提示音就排在方波1 上，见 {@code Sfx} 的 {@code "pause"}。
     */
    public synchronized void setPaused(boolean paused) {
        this.paused = paused;
    }

    /** 是否处于暂停（自测用）。 */
    public synchronized boolean paused() {
        return paused;
    }

    /** 推进一帧（1/60 秒），更新全部通道状态。 */
    public synchronized void tickFrame() {
        sfx.tick();
        if (finished || paused) {
            return;
        }
        Segment seg = sequence[seqIndex];
        squ2.tick(seg.lenOfs());
        squ1.tick(seg.lenOfs());
        tri.tick(seg.lenOfs());
        noise.tick(seg.lenOfs());
        // 方波2 读到 $00 即本段结束（asm:15706 EndOfMusicData → MusicLoopBack）
        if (squ2.ended) {
            if (looping) {
                load((seqIndex + 1) % sequence.length);
            } else {
                finish();
            }
        }
    }

    /** 播完为 true（循环播放只有被 stop 前不会变 true）。 */
    public synchronized boolean finished() {
        return finished;
    }

    /** 当前段编号（自测用）。 */
    public synchronized int segmentIndex() {
        return seqIndex;
    }

    /** 当前段的总段数（自测用）。 */
    public synchronized int segmentCount() {
        return sequence.length;
    }

    /** 当前段对应的曲目；地面关分段返回 null。 */
    public synchronized SongData.Song currentSong() {
        return sequence[seqIndex].song();
    }

    /** 当前段各方波/三角/噪声读指针（自测用：核对换曲后没有残留偏移）。 */
    public synchronized int sq2Pos() {
        return squ2.pos;
    }

    public synchronized int squ1Pos() {
        return squ1.pos;
    }

    public synchronized int triPos() {
        return tri.pos;
    }

    public synchronized int noisePos() {
        return noise.pos;
    }

    /** 当前段的方波2 周期（自测用；-1 表示静音）。 */
    public synchronized int melodyPeriod() {
        return squ2.period;
    }

    /** 方波2 当前音量级别 0..15（自测用）。 */
    public synchronized int melodyVolume() {
        return squ2.vol;
    }

    /** 方波2 包络计数器（自测用，8→0）。 */
    public synchronized int melodyEnvCtrl() {
        return squ2.envCtrl;
    }

    /** 鼓是否正在发声（自测用）。 */
    public synchronized boolean drumActive() {
        return noise.active();
    }

    /** 合成一帧的采样到 {@code out}。 */
    public synchronized void render(short[] out, int frames) {
        double invRate = 1.0 / MusicData.SAMPLE_RATE;
        // 三条通道各自独立让位：某条被音效占住就换掉那一条的配乐波形，其余照常。
        // 这正是原版 Sfx_* 塞 *SoundQueue 的效果——通道被顶掉，音乐数据照走。
        // 三个 sfx buffer 互不干扰，所以爆响(方波2)能与碎砖(噪声)同时发声。
        boolean fx1 = sfx.playing(Sfx.CH_SQ1);
        boolean fx2 = sfx.playing(Sfx.CH_SQ2);
        boolean fxn = sfx.playing(Sfx.CH_NOISE);
        for (int i = 0; i < frames; i++) {
            double mix = 0;
            if (!paused) {
                mix += (fx2 ? sfx.sampleFor(Sfx.CH_SQ2, invRate) : squ2.sample(invRate)) * 0.34;
                mix += tri.sample(invRate) * 0.30;
                mix += (fxn ? sfx.sampleFor(Sfx.CH_NOISE, invRate) : noise.sample(invRate)) * 0.22;
            }
            // 暂停时只留方波1：原版把 SND_MASTERCTRL_REG 清 0 关掉全部通道，
            // 唯独暂停音效自己（实打实在方波1 上）再把声音打开。不播音效就真的静音，
            // 连方波1 的配乐也一起停，且相位不推进（暂停期间音乐是「冻住」而非「跳过」）。
            if (fx1) {
                mix += sfx.sampleFor(Sfx.CH_SQ1, invRate) * 0.20;
            } else if (!paused) {
                mix += squ1.sample(invRate) * 0.20;
            }
            int v = (int) (mix * 0.55 * 32000);
            if (v > 32767) {
                v = 32767;
            }
            if (v < -32768) {
                v = -32768;
            }
            out[i] = (short) v;
        }
    }

    // ---- 实时输出 ----

    /** 后台线程播放；无音频设备时打印一行并停下，不抛异常。 */
    public void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this::loop, "smb-music");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        sfx.stop();
        if (thread != null) {
            thread.interrupt();
        }
        if (line != null) {
            line.stop();
            line.close();
            line = null;
        }
    }

    public boolean isRunning() {
        return running;
    }

    private void loop() {
        AudioFormat fmt = new AudioFormat(MusicData.SAMPLE_RATE, 16, 1, true, false);
        int frameSamples = MusicData.SAMPLE_RATE / MusicData.FRAMES_PER_SEC;
        short[] buf = new short[frameSamples];
        byte[] bytes = new byte[frameSamples * 2];
        try {
            line = AudioSystem.getSourceDataLine(fmt);
            line.open(fmt, frameSamples * 2 * 8);
            line.start();
        } catch (Exception e) {
            System.err.println("[audio] 无法打开音频设备：" + e.getMessage());
            running = false;
            return;
        }
        long nextFrame = System.nanoTime();
        long periodNanos = 1_000_000_000L / MusicData.FRAMES_PER_SEC;
        while (running) {
            tickFrame();
            render(buf, frameSamples);
            for (int i = 0; i < frameSamples; i++) {
                short s = buf[i];
                bytes[i * 2] = (byte) (s & 0xff);
                bytes[i * 2 + 1] = (byte) ((s >> 8) & 0xff);
            }
            line.write(bytes, 0, bytes.length);
            nextFrame += periodNanos;
            long sleep = nextFrame - System.nanoTime();
            if (sleep > 0) {
                try {
                    Thread.sleep(sleep / 1_000_000L, (int) (sleep % 1_000_000L));
                } catch (InterruptedException e) {
                    return;
                }
            } else {
                nextFrame = System.nanoTime();
            }
        }
    }
}
