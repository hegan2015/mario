package audio;

/**
 * 短音效：与配乐<b>共用通道</b>的 NES 音效。
 *
 * <h2>为什么是「占用通道」而不是「叠加」</h2>
 * 原版音效不是独立混音出来的一路。它只是往 {@code Square1SoundQueue} /
 * {@code Square2SoundQueue} / {@code NoiseSoundQueue} 里塞一个编号，例如
 * asm:6296-6297 {@code lda #Sfx_Fireball / sta Square1SoundQueue}。播放期间
 * 该通道的配乐让位（音乐数据照常推进，只是不输出波形）。所以这里的语义是
 * 音效<b>盖住</b>某条通道，不是叠加在音乐上。
 *
 * <p>通道归属逐条取自反汇编的 {@code sta ...SoundQueue} 落点，见
 * {@link #channelOf}；这样「火球声会压住方波1 的旋律」这类原版听感才对得上。
 *
 * <h2>波形数据是手绘占位，不是 ROM 提取</h2>
 * 仓库不含 ROM 的音效 PRG 段（需求 R7.1）。下面的频率与时长是按听感手写的
 * 近似值，只保证「哪条通道、大概多长、音高走向」与原版一致。要逐字节对齐
 * 得从卡带导出音效数据表——在那之前这里是<b>占位</b>，别当成已核准数值。
 */
public final class Sfx {

    /** 原版 {@code Square1SoundQueue}：bump / 火球 / 踩敌 / 侧撞 / 缩小 / 旗杆。 */
    public static final int CH_SQ1 = 0;
    /** 原版 {@code Square2SoundQueue}：金币 / 火力全开 / 计时 / 爆响。 */
    public static final int CH_SQ2 = 1;
    /** 原版 {@code NoiseSoundQueue}：碎砖 / 烟花这类噪声型音效。 */
    public static final int CH_NOISE = 2;
    /** 当前没有音效时会话的通道值。 */
    public static final int CH_NONE = -1;

    /**
     * 一段音：频率（Hz；噪声通道用它当"颗粒更新率"）与持续帧数。
     *
     * <p>帧是原版的 {@code FRAMES_PER_SEC}，不是毫秒——这样音效时长和
     * 逻辑层、配乐层用同一把尺子。
     */
    private record Step(int hz, int frames) {}

    /** 交错写 (hz, frames) 的小工具，省掉一长串 {@code new Step(...)}。 */
    private static Step[] steps(int... pairs) {
        Step[] out = new Step[pairs.length / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Step(pairs[i * 2], pairs[i * 2 + 1]);
        }
        return out;
    }

    private Step[] steps;
    private int channel = CH_NONE;
    private int seg;
    private int framesLeft;
    private double phase;
    private int lfsr = 0x4a1;

    /**
     * 当前占用的通道；没有音效在播时返回 {@link #CH_NONE}。
     *
     * <p>{@link MusicPlayer#render} 靠它决定把哪条通道的波形换掉。
     */
    public int channel() {
        return steps == null ? CH_NONE : channel;
    }

    /** 是否有音效正在播。 */
    public boolean playing() {
        return steps != null;
    }

    /** 当前音效还剩几帧（自测用；播完为 0）。 */
    public int framesLeft() {
        return steps == null ? 0 : framesLeft;
    }

    /** 立刻掐掉当前音效（塌桥后的静音、换关清场都用它）。 */
    public void stop() {
        steps = null;
        channel = CH_NONE;
        seg = 0;
        framesLeft = 0;
    }

    /**
     * 起播一个音效。名字不认识就静默忽略——音效缺失不该让游戏崩掉。
     *
     * <p>与{@code SoundQueue} 一致：新音效直接顶掉正在播的旧音效，
     * 不排队。原版队列本身也只有一格。
     */
    public void play(String name) {
        Step[] s = stepsOf(name);
        if (s == null || s.length == 0) {
            return;
        }
        steps = s;
        channel = channelOf(name);
        seg = 0;
        framesLeft = s[0].frames();
        phase = 0;
    }

    /** 一帧推进，由 {@link MusicPlayer#tickFrame} 每帧调用一次。 */
    public void tick() {
        if (steps == null) {
            return;
        }
        if (--framesLeft > 0) {
            return;
        }
        if (++seg >= steps.length) {
            steps = null;                 // 整条播完
            channel = CH_NONE;
            return;
        }
        framesLeft = steps[seg].frames();
        phase = 0;
    }

    /** 合成一个采样点；没有音效时为 0（调用方据此直接跳过混音）。 */
    public double sample(double invRate) {
        if (steps == null) {
            return 0;
        }
        if (channel == CH_NOISE) {
            // 噪声：按 hz 的节奏推动 LFSR，得到比方波粗糙的音色。
            phase += steps[seg].hz * invRate;
            if (phase >= 1.0) {
                phase -= Math.floor(phase);
                lfsr = ((lfsr & 1) != 0) ? ((lfsr >>> 1) ^ 0x6000) : (lfsr >>> 1);
            }
            return ((lfsr & 1) == 0 ? 1.0 : -1.0) * 0.6;
        }
        phase += steps[seg].hz * invRate;
        phase -= Math.floor(phase);
        return phase < 0.5 ? 0.8 : -0.8;   // 50% 占空比方波，与原版 $9x 一致
    }

    /**
     * 通道归属，照反汇编里每个 {@code Sfx_*} 的落点。
     *
     * <p>逐条出处：bump asm:7310/11971/12620/12756、火球 asm:6296、
     * 踩敌 asm:6127/11444、侧撞 asm:11198/11359、缩小 asm:12285、
     * 旗杆 asm:5815 全走方波1；金币 asm:12379、火力全开 asm:7154/11242、
     * 爆响 asm:6850/10436、计时 asm:10496 走方波2；
     * 碎砖 asm:10117 走噪声。
     */
    private static int channelOf(String name) {
        return switch (name) {
            case "coin", "powerup", "growpowerup", "timertick", "timewarn",
                 "blast", "fireworks" -> CH_SQ2;
            case "breakblock", "axe" -> CH_NOISE;
            default -> CH_SQ1;
        };
    }

    /** 各音效的占位波形：{@code (hz, frames)} 交替。 */
    private static Step[] stepsOf(String name) {
        return switch (name) {
            case "bump" -> steps(140, 2);
            case "fireball" -> steps(420, 2, 260, 2);
            case "stomp" -> steps(3200, 3);
            case "kick" -> steps(2400, 4);
            case "breakblock" -> steps(3600, 7);
            case "blast" -> steps(2000, 8);
            case "fireworks" -> steps(2600, 6);
            case "axe" -> steps(3000, 5);
            case "coin" -> steps(988, 2, 1319, 7);
            case "growpowerup" -> steps(523, 2, 659, 2, 784, 2, 1047, 3);
            case "powerup" -> steps(659, 2, 880, 2, 1047, 2);
            case "shrink" -> steps(1047, 2, 784, 2, 523, 3);
            case "timertick" -> steps(1000, 1);
            case "timewarn" -> steps(1500, 2);
            case "flagpole" -> steps(392, 3, 523, 3, 659, 3, 784, 4);
            default -> null;
        };
    }
}
