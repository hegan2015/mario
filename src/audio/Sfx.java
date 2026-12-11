package audio;

/**
 * 短音效：与配乐<b>共用通道</b>的 NES 音效。
 *
 * <h2>三条独立通道槽，而不是一个</h2>
 * 原版有三个互不干扰的音效缓冲：{@code Square1SoundBuffer} /
 * {@code Square2SoundBuffer} / {@code NoiseSoundBuffer}（asm:15246-15249、
 * 15431-15435、15572-15574）。它们各自持有名字与长度计数器，所以塌桥那一帧
 * 能同时排上两个音效——asm:10115-10118 一口气往 {@code Square2SoundQueue} 塞
 * {@code Sfx_Blast}、往 {@code NoiseSoundQueue} 塞 {@code Sfx_BrickShatter}。
 * 只用一个槽位就做不到这件事，所以这里按通道分成三份。
 *
 * <h2>为什么是「占用通道」而不是「叠加」</h2>
 * 音效不是独立混音出来的一路。它只是往上面那三个队列里塞编号，播放期间该通道的
 * 配乐<b>让位</b>（音乐数据照常推进，只是不输出波形）。{@code MusicPlayer#render}
 * 据此把被占通道的波形换掉。
 *
 * <h2>数据来源：频率与长度是 ROM 真值</h2>
 * 频率索引、数据表、长度计数器全部照抄反汇编：例如 1-up 的
 * {@code ExtraLifeFreqData}（asm:15345）6 个音、每 8 帧一个、共 {@code $30}=48 帧，
 * 见 {@link #tickRom}。索引经 {@link MusicData#periodOf} 解码成 11 位周期，
 * 这条路径与原版 {@code Dump_Freq_Regs}（asm:15141-15152）是同一套换算。
 *
 * <h2>方波的音高走向靠 {@code $4001} 的扫频单元，不靠频率寄存器</h2>
 * 这是本文件最容易读漏的一点：跳跃音的<b>后两段只写控制寄存器</b>，一次都没有写过
 * {@code $4002}/{@code $4003}（asm:15196-15209 的 {@code DmpJpFPS} 只调
 * {@code Dump_Squ1_Regs}，which 只写 {@code $4000}/{@code $4001}）。所以它的
 * 「先压一下再往上扬」完全由硬件扫频单元产生——不建模 {@code $4001} 就只能发出
 * 一个平音。{@code $4000}/{@code $4001} 都在 {@link Voice#reg0}/{@link Voice#reg1}
 * 里按寄存器真值存，位域解释见 {@link #sweepTarget} 与 {@link #dutyLevel}。
 *
 * <p><b>仍有偏差</b>：长度计数器装载（{@code $4003} 的 d7-d3）与三角波的线性计数器
 * 未建模；方波2 的音效只写了频率，没写 {@code $4000}，故沿用固定 50% 占空比与
 * 满音量——它们的音色与「余韵」与原版仍有差异。
 */
public final class Sfx {

    /** 原版 {@code Square1SoundQueue}：跳跃 / bump / 踩敌 / 侧撞 / 缩小 / 火球 / 旗杆。 */
    public static final int CH_SQ1 = 0;
    /** 原版 {@code Square2SoundQueue}：金币 / 变身 / 1UP / 计时 / 爆响。 */
    public static final int CH_SQ2 = 1;
    /** 原版 {@code NoiseSoundQueue}：碎砖这类噪声型音效。 */
    public static final int CH_NOISE = 2;
    /** 没有音效在播时的通道值。 */
    public static final int CH_NONE = -1;

    private static final int VOICES = 3;

    // ---- ROM 数据表（逐字节照抄，出处见各行） ----

    /** asm:15345 {@code ExtraLifeFreqData}：1-up 的 6 个音，每 8 帧换一个。 */
    static final int[] EXTRA_LIFE_FREQ = {0x58, 0x02, 0x54, 0x56, 0x4e, 0x44};

    /** asm:15348 {@code PowerUpGrabFreqData}：吃道具的 27 个音，每 2 帧换一个。 */
    static final int[] POWERUP_GRAB_FREQ = {
        0x4c, 0x52, 0x4c, 0x48, 0x3e, 0x36, 0x3e, 0x36, 0x30,
        0x28, 0x4a, 0x50, 0x4a, 0x64, 0x3c, 0x32, 0x3c, 0x32,
        0x2c, 0x24, 0x3a, 0x64, 0x3a, 0x34, 0x2c, 0x22, 0x2c,
    };

    /** asm:15356 {@code PUp_VGrow_FreqData}：变身/藤蔓生长共用，每 2 帧换一个。 */
    static final int[] PUP_VGROW_FREQ = {
        0x14, 0x04, 0x22, 0x24, 0x16, 0x04, 0x24, 0x26,
        0x18, 0x04, 0x26, 0x28, 0x1a, 0x04, 0x28, 0x2a,
        0x1c, 0x04, 0x2a, 0x2c, 0x1e, 0x04, 0x2c, 0x2e,
        0x20, 0x04, 0x2e, 0x30, 0x22, 0x04, 0x30, 0x32,
    };

    /** asm:15545 {@code BrickShatterFreqData}：直接写入 {@code $400E} 的周期索引。 */
    static final int[] BRICK_SHATTER_FREQ = {
        0x01, 0x0e, 0x0e, 0x0d, 0x0b, 0x06, 0x0c, 0x0f,
        0x0a, 0x09, 0x03, 0x0d, 0x08, 0x0d, 0x06, 0x0c,
    };

    /** asm:16344 {@code BrickShatterEnvData}：碎砖每帧的包络值，与上表一一对应。 */
    static final int[] BRICK_SHATTER_ENV = {
        0x15, 0x16, 0x16, 0x17, 0x17, 0x18, 0x19, 0x19,
        0x1a, 0x1a, 0x1c, 0x1d, 0x1d, 0x1e, 0x1e, 0x1f,
    };

    /** 无 ROM 数据可依的音效，仍用固定波形占位；见 {@link #startPlaceholder}。 */
    private record Step(int hz, int frames) {}

    /**
     * 跳跃音效三段的方波寄存器真值（asm:15182-15209）。
     *
     * <p>小跳 {@code lda #$26}/大跳 {@code lda #$18} 只决定起手<b>频率索引</b>，
     * 三段共用下面这套 {@code $4000}/{@code $4001}：起手 {@code ldx #$82}/{\@code ldy #$a7}
     * （asm:15188-15189）、第二段 {@code #$5f}/{\@code #$f6}（asm:15201-15202）、
     * 第三段 {@code #$48}/{\@code #$bc}（asm:15205-15206，旗杆音共用 {@code $bc} 那行）。
     */
    static final int JUMP_REG0_P1 = 0x82;
    static final int JUMP_REG1_P1 = 0xa7;
    static final int JUMP_REG0_P2 = 0x5f;
    static final int JUMP_REG1_P2 = 0xf6;
    static final int JUMP_REG0_P3 = 0x48;
    static final int JUMP_REG1_P3 = 0xbc;

    /** 一条音效通道槽，对应原版一个 {@code *SoundBuffer}。 */
    private static final class Voice {
        String name = "";
        /** true = 由 ROM 数据表逐帧驱动，false = 固定波形占位。 */
        boolean rom;
        /** 原版 {@code Squ1/Squ2/Noise_SfxLenCounter}。 */
        int lenCounter;
        /** 原版 {@code Sfx_SecondaryCounter}（变身/藤蔓用）。 */
        int secondary;
        /** 解码后的 11 位 NES 周期；-1 表示静音。 */
        int period = -1;
        /**
         * 方波 {@code $4000}（{@code DDLC VVVV}）真值；-1 = 未建模，沿用固定音色。
         *
         * <p>d7d6 占空比、d5 长度计数器停止位、d4 包络循环、d3-d0 包络周期/恒音量。
         */
        int reg0 = -1;
        /** 方波 {@code $4001}（{@code EPPP NSSS}）真值；-1 = 不扫频。 */
        int reg1 = -1;
        /** 包络衰减计数 0..15：{@code $4000} 的 d4=0 时它就是当前音量。 */
        int volume;
        /** 包络分频器（每声明的周期数减一回音量）。 */
        int envDiv;
        /** 扫频分频器（每声明的周期数对周期做一次调整）。 */
        int sweepDiv;
        /** 噪声通道的周期索引（{@code $400E} 低 4 位）；-1 表示静音。 */
        int noiseIdx = -1;
        double phase;
        int lfsr = 0x4a1;
        Step[] steps;
        int seg;
        int framesLeft;

        boolean active() {
            return !name.isEmpty();
        }

        void clear() {
            name = "";
            rom = false;
            lenCounter = 0;
            secondary = 0;
            period = -1;
            reg0 = -1;
            reg1 = -1;
            volume = 0;
            envDiv = 0;
            sweepDiv = 0;
            noiseIdx = -1;
            phase = 0;
            steps = null;
            seg = 0;
            framesLeft = 0;
        }
    }

    private final Voice[] voices = new Voice[VOICES];

    public Sfx() {
        for (int i = 0; i < VOICES; i++) {
            voices[i] = new Voice();
        }
    }

    private Voice voice(int channel) {
        return voices[channel];
    }

    /** 该通道上是否有音效在播。{@code MusicPlayer#render} 据此决定是否让位。 */
    public boolean playing(int channel) {
        return channel >= 0 && channel < VOICES && voices[channel].active();
    }

    /** 是否有任一音效在播。 */
    public boolean playing() {
        return channel() != CH_NONE;
    }

    /**
     * 正在播的通道；多条同时播时按 方波1 → 方波2 → 噪声 的顺序取第一条。
     *
     * <p>没有音效时返回 {@link #CH_NONE}。
     */
    public int channel() {
        for (int i = 0; i < VOICES; i++) {
            if (voices[i].active()) {
                return i;
            }
        }
        return CH_NONE;
    }

    /** 指定通道上还剩几帧（自测用；没在播为 0）。 */
    public int framesLeft(int channel) {
        if (channel < 0 || channel >= VOICES) {
            return 0;
        }
        Voice v = voices[channel];
        return v.active() ? (v.rom ? v.lenCounter : v.framesLeft) : 0;
    }

    /** 当前占用的通道还剩几帧（自测兼容用）。 */
    public int framesLeft() {
        return framesLeft(channel());
    }

    /**
     * 指定通道上当前的 11 位 NES 周期（自测用；没在播为 {@code -1}）。
     *
     * <p>只读出来核对换音节奏用，不参与发声——发声走 {@link #sampleFor}。
     */
    int period(int channel) {
        if (channel < 0 || channel >= VOICES) {
            return -1;
        }
        return voices[channel].period;
    }

    /** 立刻掐掉全部音效（塌桥后的静音、换关清场都用它）。 */
    public void stop() {
        for (Voice v : voices) {
            v.clear();
        }
    }

    /**
     * 起播一个音效。名字不认识就静默忽略——音效缺失不该让游戏崩掉。
     *
     * <p>与三格队列一致：同一通道上新的顶掉旧的，不同通道互不干扰。唯一的例外是
     * 1-up：asm:15433-15434 在 {@code Square2SoundBuffer} 里留着 {@code Sfx_ExtraLife}
     * 时直接续播、不读队列，所以方波2 的其他音效打断不了它。
     */
    public void play(String name) {
        if (name == null) {
            return;
        }
        // asm:10115-10118：塌桥同时排上「爆响(方波2)」与「碎砖(噪声)」两个音效。
        if (name.equals("axe")) {
            start(CH_SQ2, "blast");
            start(CH_NOISE, "breakblock");
            return;
        }
        int ch = channelOf(name);
        if (ch == CH_NONE) {
            return;
        }
        // 1-up 占着方波2 时，不被打断（asm:15433）。
        if (ch == CH_SQ2 && voice(CH_SQ2).active() && voice(CH_SQ2).name.equals("oneup")
                && !name.equals("oneup")) {
            return;
        }
        start(ch, name);
    }

    private void start(int ch, String name) {
        Voice v = voice(ch);
        v.clear();
        v.name = name;
        v.lfsr = 0x4a1;
        if (!startRom(v, ch, name)) {
            startPlaceholder(v, name);
        }
    }

    /**
     * 用 ROM 真值初始化一条音效。
     *
     * @return false 表示该音效没有已核准的 ROM 数据，交给占位路径
     */
    private boolean startRom(Voice v, int ch, String name) {
        v.rom = true;
        switch (name) {
            // ---- 方波1 ----
            case "bump" -> {                    // asm:15215-15225
                v.lenCounter = 0x0a;
                v.period = MusicData.periodOf(0x0c);
            }
            case "fireball" -> {                // asm:15213-15222（与 bump 共用频率）
                v.lenCounter = 0x05;
                v.period = MusicData.periodOf(0x0c);
            }
            case "stomp" -> {                   // asm:15292-15303
                v.lenCounter = 0x0e;
                v.period = MusicData.periodOf(0x26);
            }
            case "kick" -> {                    // asm:15308-15314
                v.lenCounter = 0x0e;
                v.period = MusicData.periodOf(0x28);
            }
            case "smalljump" -> {                // asm:15182-15196 PlaySmallJump
                // 起手：lda #$26（asm:15183）→ PlaySqu1Sfx 写 $4000=$82 / $4001=$a7，
                // 频率取 FREQ[$26]。后两段（asm:15196-15209）只写 $4000/$4001，
                // 音高靠 $4001 的扫频单元推，见 tickRom。
                v.lenCounter = 0x28;            // asm:15195 大/小跳共用长度 $28
                v.period = MusicData.periodOf(0x26);
                v.reg0 = JUMP_REG0_P1;
                v.reg1 = JUMP_REG1_P1;
                applyEnvInit(v);
            }
            case "bigjump" -> {                 // asm:15186-15196 PlayBigJump
                v.lenCounter = 0x28;
                v.period = MusicData.periodOf(0x18);   // asm:15187 `lda #$18`
                v.reg0 = JUMP_REG0_P1;                  // 两档共用 control/sweep 序列
                v.reg1 = JUMP_REG1_P1;
                applyEnvInit(v);
            }
            case "flagpole" -> {                // asm:15166-15174
                v.lenCounter = 0x40;
                v.period = MusicData.periodOf(0x62);
            }
            case "shrink" -> {                  // asm:PlayPipeDownInj
                v.lenCounter = 0x2f;
                v.period = MusicData.periodOf(0x44);
            }
            case "pause" -> {                   // asm:15073-15075：长度 $2a，首个音 $44
                v.lenCounter = 0x2a;
                v.period = MusicData.periodOf(0x44);
            }
            // ---- 方波2 ----
            case "oneup" -> {                   // asm:15496-15507
                v.lenCounter = 0x30;
            }
            case "coin" -> {                    // asm:15537-15552
                v.lenCounter = 0x35;
                v.period = MusicData.periodOf(0x42);
            }
            case "timertick" -> {               // asm:15541-15552
                v.lenCounter = 0x06;
                v.period = MusicData.periodOf(0x42);
            }
            case "blast", "fireworks" -> {      // asm:15554-15568
                v.lenCounter = 0x20;
                v.period = MusicData.periodOf(0x5e);
            }
            case "powerup" -> {                 // asm:15401-15410（吃道具）
                v.lenCounter = 0x36;
            }
            case "growpowerup" -> {             // asm:15511-15538（道具出现）
                v.lenCounter = 0x10;
            }
            case "growvine" -> {                // asm:15513-15538（藤蔓生长）
                v.lenCounter = 0x20;
            }
            // ---- 噪声 ----
            case "breakblock" -> {              // asm:15550-15560
                v.lenCounter = 0x20;
            }
            default -> {
                return false;
            }
        }
        if (ch == CH_NOISE && !name.equals("breakblock")) {
            return false;
        }
        return true;
    }

    /** 没有 ROM 数据的音效：沿用固定波形，绝不冒充已核准值。 */
    private void startPlaceholder(Voice v, String name) {
        Step[] s = switch (name) {
            case "timewarn" -> steps(1500, 2);
            default -> null;
        };
        if (s == null || s.length == 0) {
            v.clear();
            return;
        }
        v.rom = false;
        v.steps = s;
        v.seg = 0;
        v.framesLeft = s[0].frames();
    }

    private static Step[] steps(int... pairs) {
        Step[] out = new Step[pairs.length / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Step(pairs[i * 2], pairs[i * 2 + 1]);
        }
        return out;
    }

    /** 一帧推进，由 {@link MusicPlayer#tickFrame} 每帧调用一次。 */
    public void tick() {
        for (Voice v : voices) {
            if (!v.active()) {
                continue;
            }
            if (v.rom) {
                tickRom(v);
            } else {
                tickPlaceholder(v);
            }
        }
    }

    /**
     * 逐帧推进一条 ROM 音效。
     *
     * <p>三个通道的换音节奏各不相同，但骨架一致：<b>先按当前计数器取音，再递减</b>
     * （原版 {@code *SfxHandler} 开头干活、末尾 {@code dec *SfxLenCounter}），
     * 计数器归零即结束。
     */
    private void tickRom(Voice v) {
        switch (v.name) {
            case "oneup" -> {
                // asm:15498-15504：低 3 位有任意一位为 1 就不换音，故每 8 帧一个音
                if ((v.lenCounter & 0x07) == 0) {
                    int y = v.lenCounter >> 3;                     // 6..1
                    if (y >= 1 && y <= EXTRA_LIFE_FREQ.length) {
                        v.period = MusicData.periodOf(EXTRA_LIFE_FREQ[y - 1]);
                    }
                }
                decLen(v);
            }
            case "powerup" -> {
                // asm:15405-15407：奇数帧不换音 → 每 2 帧一个音
                if ((v.lenCounter & 0x01) == 0) {
                    int y = v.lenCounter >> 1;                     // 27..1
                    if (y >= 1 && y <= POWERUP_GRAB_FREQ.length) {
                        v.period = MusicData.periodOf(POWERUP_GRAB_FREQ[y - 1]);
                    }
                }
                decLen(v);
            }
            case "growpowerup", "growvine" -> {
                // asm:15522-15527：这条不递减长度计数器，靠 secondary/2 逼近它
                v.secondary++;
                int y = v.secondary >> 1;
                if (y >= v.lenCounter) {
                    v.clear();
                    return;
                }
                if (y < PUP_VGROW_FREQ.length) {
                    v.period = MusicData.periodOf(PUP_VGROW_FREQ[y]);
                }
            }
            case "breakblock" -> {
                // asm:15553-15558：偶数帧不换音；表值直接是 $400E 的周期索引
                if ((v.lenCounter & 0x01) != 0) {
                    int y = v.lenCounter >> 1;
                    if (y < BRICK_SHATTER_FREQ.length) {
                        v.noiseIdx = BRICK_SHATTER_FREQ[y];
                    }
                }
                decLen(v);
            }
            case "coin" -> {
                // asm:15548-15551：counter 走到 $30 时把低字节直接改成 $54
                if (v.lenCounter == 0x30) {
                    v.period = (v.period & 0x700) | 0x54;
                }
                decLen(v);
            }
            case "blast", "fireworks" -> {
                // asm:15561-15566：counter 走到 $18 时换第二段音（索引 $18）
                if (v.lenCounter == 0x18) {
                    v.period = MusicData.periodOf(0x18);
                }
                decLen(v);
            }
            case "pause" -> {
                // asm:15077-15088：计数器走到 $24 换第二音，$1e 回第一音，
                // $18 再换第二音；之后不再写寄存器，最后一个音一直响到计数器归零。
                if (v.lenCounter == 0x24 || v.lenCounter == 0x18) {
                    v.period = MusicData.periodOf(0x64);
                } else if (v.lenCounter == 0x1e) {
                    v.period = MusicData.periodOf(0x44);
                }
                decLen(v);
            }
            case "smalljump", "bigjump" -> {
                // asm:15196-15209 ContinueSndJump：三段由长度计数器切分，**只写**
                // $4000/$4001，一次都不碰 $4002/$4003 —— 所以音高走向完全由扫频单元
                // 产生：$a7(shift7) 几乎不动 → $f6(shift6) 微动 → $bc(negate,shift4)
                // 每次把周期改小，音高持续上扬，直到计数器归零。
                if (v.lenCounter == 0x25) {
                    v.reg0 = JUMP_REG0_P2;
                    v.reg1 = JUMP_REG1_P2;
                    applyEnvInit(v);
                } else if (v.lenCounter == 0x20) {
                    v.reg0 = JUMP_REG0_P3;
                    v.reg1 = JUMP_REG1_P3;
                    applyEnvInit(v);
                }
                clockEnvelope(v);
                clockSweep(v);
                decLen(v);
            }
            default -> decLen(v);         // bump/stomp/kick/flagpole/shrink/timertick：单音
        }
    }

    /**
     * 写 {@code $4000} 时包络被重置：音量回 15，分频器装入低 4 位。
     *
     * <p>d4=0 时低 4 位是衰减速率、包络从 15 往下走；d4=1 时它就是恒音量。
     */
    private static void applyEnvInit(Voice v) {
        v.volume = 15;
        v.envDiv = v.reg0 & 0x0f;
    }

    /** 包络时钟：硬件是 240Hz（一帧约 4 次），每 (速率+1) 次减一格音量。 */
    private void clockEnvelope(Voice v) {
        if (v.reg0 < 0 || (v.reg0 & 0x10) != 0) {
            return;                                    // 未建模 / 恒音量
        }
        for (int i = 0; i < 4; i++) {
            if (v.envDiv-- > 0) {
                continue;
            }
            v.envDiv = v.reg0 & 0x0f;
            if (v.volume > 0) {
                v.volume--;
            } else if ((v.reg0 & 0x20) != 0) {
                v.volume = 15;                         // d5 包络循环
            }
        }
    }

    /**
     * {@code $4001}（{@code EPPP NSSS}）的扫频目标周期。
     *
     * <p>negate 位（d3）用的是一补数：{@code 周期 - (周期>>shift) - 1}，所以它把周期
     * <b>减小</b>即音高上推；未 negate 时是 {@code 周期 + (周期>>shift)}。
     *
     * @param period 当前 11 位周期
     * @param reg1   {@code $4001} 寄存器真值
     */
    static int sweepTarget(int period, int reg1) {
        int change = period >> (reg1 & 0x07);
        if ((reg1 & 0x08) != 0) {
            change = -change - 1;
        }
        return Math.max(0, period + change);
    }

    /** 扫频单元是否正在把通道静音（周期 < 8 或目标周期越界）。 */
    private static boolean sweepMuted(Voice v) {
        if (v.period < 8) {
            return true;
        }
        return v.reg1 >= 0 && ((v.reg1 & 0x80) != 0) && (v.reg1 & 0x07) != 0
                && sweepTarget(v.period, v.reg1) > 2047;
    }

    /** 扫频时钟：硬件是 120Hz（一帧约 2 次），每 (分频器) 次调整一回周期。 */
    private void clockSweep(Voice v) {
        if (v.reg1 < 0 || (v.reg1 & 0x80) == 0 || (v.reg1 & 0x07) == 0) {
            return;                                    // 未建模 / 未启用 / shift=0
        }
        for (int i = 0; i < 2; i++) {
            if (v.sweepDiv-- > 0) {
                continue;
            }
            v.sweepDiv = (v.reg1 >> 4) & 0x07;
            int target = sweepTarget(v.period, v.reg1);
            if (v.period >= 8 && target <= 2047) {
                v.period = target;
            }
        }
    }

    private void decLen(Voice v) {
        if (--v.lenCounter <= 0) {
            v.clear();
        }
    }

    private void tickPlaceholder(Voice v) {
        if (--v.framesLeft > 0) {
            return;
        }
        if (++v.seg >= v.steps.length) {
            v.clear();
            return;
        }
        v.framesLeft = v.steps[v.seg].frames();
        v.phase = 0;
    }

    /**
     * 取某条通道上一帧的采样；该通道没在播音效时返回 0。
     *
     * @param channel {@link #CH_SQ1} / {@link #CH_SQ2} / {@link #CH_NOISE}
     */
    public double sampleFor(int channel, double invRate) {
        if (channel < 0 || channel >= VOICES) {
            return 0;
        }
        Voice v = voices[channel];
        if (!v.active()) {
            return 0;
        }
        if (!v.rom) {
            return samplePlaceholder(v, invRate);
        }
        if (channel == CH_NOISE) {
            if (v.noiseIdx < 0) {
                return 0;
            }
            int cpuPeriod = MusicPlayer.NOISE_PERIODS[v.noiseIdx & 0x0f];
            v.phase += (MusicData.CPU_HZ / (double) cpuPeriod) * invRate;
            while (v.phase >= 1.0) {
                v.phase -= 1.0;
                int fb = (v.lfsr ^ (v.lfsr >> 1)) & 1;
                v.lfsr = (v.lfsr >> 1) | (fb << 14);
            }
            return ((v.lfsr & 1) == 0 ? 1.0 : -1.0) * (12.0 / 15.0);
        }
        if (v.period < 0) {
            return 0;
        }
        v.phase += MusicData.freqOf(v.period) * invRate;
        v.phase -= Math.floor(v.phase);
        if (v.reg0 >= 0) {
            // 建了模的方波：按 $4000 的占空比与包络音量出声。
            if (sweepMuted(v)) {
                return 0;
            }
            double amp = v.volume / 15.0;
            return (dutyLevel(v.phase, (v.reg0 >> 6) & 0x03) ? 1.0 : -1.0) * amp;
        }
        return v.phase < 0.5 ? 0.8 : -0.8;     // 未建模：沿用固定 50% 占空比与幅度
    }

    /**
     * 方波占空比查表：{@code $4000} 的 d7d6 选 12.5/25/50/75%。
     *
     * @param phase 归一化相位 0..1
     * @param duty  d7d6 的取值 0..3
     */
    static boolean dutyLevel(double phase, int duty) {
        int idx = ((int) (phase * 8.0)) & 0x07;
        return switch (duty) {
            case 0 -> idx == 7;
            case 1 -> idx >= 6;
            case 2 -> idx >= 4;
            default -> idx >= 2;
        };
    }

    private double samplePlaceholder(Voice v, double invRate) {
        Step s = v.steps[v.seg];
        v.phase += s.hz() * invRate;
        v.phase -= Math.floor(v.phase);
        return v.phase < 0.5 ? 0.8 : -0.8;
    }

    /**
     * 音效名 → 通道，照反汇编里每个 {@code Sfx_*} 的 {@code sta ...SoundQueue} 落点。
     *
     * <p>方波1：bump asm:7310/11971/12620/12756、火球 asm:6296、踩敌 asm:6127/11444、
     * 侧撞 asm:11198/11359、缩小 asm:12285、旗杆 asm:5815-5817；
     * 方波2：金币 asm:12379、1UP asm:1302/7098、变身 asm:7154/11242、
     * 爆响 asm:6850/10436、计时 asm:10496；噪声：碎砖 asm:10117。
     */
    static int channelOf(String name) {
        return switch (name) {
            // pause 是暂停提示音，原版直接在 SoundEngine 里写方波1 的寄存器
            // （asm:15073-15088），不走 *SoundQueue，但落点同样是方波1。
            case "bump", "fireball", "stomp", "kick", "shrink", "flagpole",
                 "pause", "smalljump", "bigjump" -> CH_SQ1;
            case "coin", "oneup", "powerup", "growpowerup", "growvine",
                 "timertick", "timewarn", "blast", "fireworks" -> CH_SQ2;
            case "breakblock" -> CH_NOISE;
            default -> CH_NONE;
        };
    }
}
