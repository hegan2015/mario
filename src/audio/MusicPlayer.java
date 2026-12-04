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
 * <p><b>鼓</b>：asm:15870 起分三档，写的是硬件寄存器——
 * {@code $400C}=音量（{@code $1c} 恒定音量 12）、{@code $400E}=噪声周期索引、
 * {@code $400F}=长度计数器装载值。发声时长按 NES 长度计数器表换算。
 *
 * <p><b>仍非逐采样等价</b>：脉冲波是理想方波、三角波是 16 级阶梯、噪声用 LFSR 近似，
 * 没有模拟 NES 的模拟低通与混响。音高、节奏、段落与原版一致，波形不等价。
 */
public final class MusicPlayer {

    /**
     * NES 长度计数器装载表（{@code $400F} 的 bit7-3 作索引），NTSC 帧数。
     * 硬件规格参数，不是 ROM 数据。
     */
    private static final int[] NES_LENGTH = {
        10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14,
        12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30,
    };

    /**
     * NES 噪声通道 16 档定时器周期（CPU 时钟周期），{@code $400E} 低 4 位作索引。
     * 硬件规格参数。周期越小，LFSR 时钟越快、噪声越「尖」。
     */
    private static final int[] NOISE_PERIODS = {
        4, 8, 16, 32, 64, 96, 128, 160, 202, 254, 380, 508, 762, 1016, 2034, 4068,
    };

    /** 鼓的三档：静音 / 短 / 强 / 长，对应 asm:15875-15897 的分支。 */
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

    /** 装载值 → 发声帧数（{@code $400F} 的 bit7-3 → NES 长度表）。 */
    static int lengthFrames(int load) {
        return NES_LENGTH[(load >> 3) & 0x1f];
    }

    /**
     * 方波通道状态（方波2 与方波1 共用结构，取数规则不同）。
     */
    private static final class Pulse {
        static final int[] DATA = MusicData.GROUND_MUSIC;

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

        void reset(int offset, boolean square1) {
            pos = offset;
            lenCounter = 1;
            lenBuffer = 1;
            period = -1;
            envCtrl = 0;
            vol = 0;
            this.square1 = square1;
            ended = false;
            altReg = false;
            phase = 0;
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
            if (pos >= DATA.length) {
                return -1;             // 越界：当作终止符处理，绝不回绕到别的段
            }
            return DATA[pos++] & 0xff;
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
        static final int[] DATA = MusicData.GROUND_MUSIC;

        int pos;
        int lenCounter;
        int lenBuffer = 1;
        int period = -1;
        boolean ended;
        double phase;

        void reset(int offset) {
            pos = offset;
            lenCounter = 1;
            lenBuffer = 1;
            period = -1;
            ended = false;
            phase = 0;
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
            if (pos >= DATA.length) {
                ended = true;
                return;
            }
            int b = DATA[pos++] & 0xff;
            if (b == 0x00) {
                return;                // asm:15818 beq LoadTriCtrlReg：跳过本音符
            }
            if ((b & 0x80) != 0) {
                lenBuffer = MusicData.lengthOf(b, lenOfs);   // 三角波走 ProcessLengthData
                if (pos >= DATA.length) {
                    ended = true;
                    return;
                }
                b = DATA[pos++] & 0xff;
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
        static final int[] DATA = MusicData.GROUND_MUSIC;

        int pos;
        int loopback;
        int beatLen;
        int periodIdx = -1;
        int framesLeft;
        int lfsr = 0x7fff;
        boolean ended;
        double phase;

        void reset(int offset) {
            pos = offset;
            loopback = offset;         // NoiseDataLoopbackOfs = header 的噪声偏移
            beatLen = 1;
            periodIdx = -1;
            framesLeft = 0;
            ended = false;
            phase = 0;
        }

        void tick(int lenOfs) {
            if (ended) {
                return;
            }
            if (beatLen > 0) {
                beatLen--;
            }
            if (beatLen > 0) {
                return;
            }
            if (framesLeft > 0) {
                framesLeft--;
            }
            int b;
            while (true) {
                if (pos >= DATA.length) {
                    pos = loopback;    // 防御：绝不越界读进后面的曲子
                }
                b = DATA[pos++] & 0xff;
                if (b != 0x00) {
                    break;
                }
                pos = loopback;        // asm:15866 数据为 0 → 重装噪声块偏移
            }
            Beat beat = classifyBeat(b);
            beatLen = MusicData.lengthOfAlt(b, lenOfs);
            periodIdx = beatPeriodIndex(beat);
            framesLeft = beat == Beat.SILENT ? 0 : lengthFrames(beatLengthLoad(beat));
            if (beatLen == 0) {
                beatLen = 1;
            }
        }

        double sample(double invRate) {
            if (periodIdx < 0 || framesLeft <= 0) {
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
    private MusicData.Track[] sequence;
    private int seqIndex;
    private boolean looping;
    private boolean finished;
    private volatile boolean running;
    private SourceDataLine line;
    private Thread thread;

    /** 单段播放（不回绕），用于单段试听与自测。 */
    public MusicPlayer(MusicData.Track track) {
        this.sequence = new MusicData.Track[] {track};
        this.looping = false;
        load(0);
    }

    /** 地面关 33 段完整循环，照 asm:15642-15656 与 asm:15984-15993。 */
    public static MusicPlayer groundLoop() {
        MusicPlayer p = new MusicPlayer(MusicData.GROUND_SEQUENCE[0]);
        p.sequence = MusicData.GROUND_SEQUENCE;
        p.looping = true;
        p.load(0);
        return p;
    }

    private void load(int index) {
        seqIndex = index;
        MusicData.Track t = sequence[index];
        squ2.reset(t.sq2(), false);
        squ1.reset(t.squ1(), true);
        tri.reset(t.tri());
        noise.reset(t.noise());
        finished = false;
    }

    /** 回到曲首。 */
    public synchronized void rewind() {
        load(0);
    }

    /** 推进一帧（1/60 秒），更新全部通道状态。 */
    public synchronized void tickFrame() {
        if (finished) {
            return;
        }
        squ2.tick(sequence[seqIndex].lenOfs());
        squ1.tick(sequence[seqIndex].lenOfs());
        tri.tick(sequence[seqIndex].lenOfs());
        noise.tick(sequence[seqIndex].lenOfs());
        // 方波2 读到 $00 即本段结束（asm:15706 EndOfMusicData → MusicLoopBack）
        if (squ2.ended) {
            if (looping) {
                load((seqIndex + 1) % sequence.length);
            } else {
                finished = true;
            }
        }
    }

    /** 循环播放是否还在继续（单段播完为 false）。 */
    public synchronized boolean finished() {
        return finished;
    }

    /** 当前段编号（自测用）。 */
    public synchronized int segmentIndex() {
        return seqIndex;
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
        return noise.periodIdx >= 0 && noise.framesLeft > 0;
    }

    /** 合成一帧的采样到 {@code out}。 */
    public synchronized void render(short[] out, int frames) {
        double invRate = 1.0 / MusicData.SAMPLE_RATE;
        for (int i = 0; i < frames; i++) {
            double mix = 0;
            mix += squ2.sample(invRate) * 0.34;
            mix += squ1.sample(invRate) * 0.20;
            mix += tri.sample(invRate) * 0.30;
            mix += noise.sample(invRate) * 0.22;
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
