package model;

/**
 * 固定步长补帧累加器（02-architecture.md §3）。
 *
 * <pre>
 * ui 定时器 ──▶ 累加器补帧 ──▶ 逻辑 step(1/60) × N ──▶ 渲染 1 次
 * </pre>
 *
 * <p><b>核心保证</b>：逻辑步长恒为 1/60，与显示器刷新率无关。
 * 120 Hz 显示器上每渲染帧的逻辑步数可能为 0，60 Hz 下为 1 ——
 * 但<b>逻辑轨迹完全相同</b>。这条性质由本类保证，并由
 * {@code SelfTest#frameClock()} 逐项验证。
 *
 * <p>这里刻意用整数纳秒而非 {@code double} 秒：浮点累加会让 1/60 无法精确表示，
 * 长期运行出现累积漂移，最终多跑或少跑一帧——帧级复刻不允许这种事。
 *
 * <p>放在 model 层而非 ui 层：它是纯逻辑、无 AWT，因此可以无头自测。
 * ui 层只负责把真实时间差喂给它，并执行返回的步数。
 */
public final class FrameClock {

    /** 一逻辑帧的纳秒数。1 秒 = 1_000_000_000 ns，60 帧 → 16_666_666.67ns，取整不可整除。 */
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    /** 一逻辑帧的纳秒数（整数）。用「秒/帧」算而非硬编码，避免写错。 */
    public static final long STEP_NANOS = NANOS_PER_SECOND / Tuning.FPS;

    /**
     * 单次调用最多补几帧。
     *
     * <p>防「死亡螺旋」：若某一帧卡顿很久（如窗口被拖动、GC 停顿），
     * 累加器会想一次性补几百帧，导致更卡、累加更多，永远追不上。
     * 超过上限就丢弃时间（游戏略慢），而不是让程序卡死。
     */
    public static final int MAX_STEPS_PER_CALL = 5;

    private long accumulatedNanos;

    /**
     * 喂入自上次调用以来流逝的时间，返回本渲染帧应执行的逻辑步数。
     *
     * <p>不足一步的时间会<b>留在累加器里</b>，下次继续累计——
     * 这是「120Hz 每帧 0 步、两帧后补 1 步」得以成立的原因，也是
     * 「逻辑轨迹与刷新率无关」的关键。
     *
     * @param elapsedNanos 流逝纳秒数，负数按 0 处理
     * @return 应执行的逻辑步数，范围 0..{@link #MAX_STEPS_PER_CALL}
     */
    public int advance(long elapsedNanos) {
        if (elapsedNanos > 0) {
            accumulatedNanos += elapsedNanos;
        }
        int steps = 0;
        while (accumulatedNanos >= STEP_NANOS && steps < MAX_STEPS_PER_CALL) {
            accumulatedNanos -= STEP_NANOS;
            steps++;
        }
        // 触顶说明严重卡顿：丢弃积压，避免越欠越多
        if (steps == MAX_STEPS_PER_CALL && accumulatedNanos >= STEP_NANOS) {
            accumulatedNanos = 0;
        }
        return steps;
    }

    /** 当前累加器里未满一步的余量（纳秒），用于调试与自测。 */
    public long pendingNanos() {
        return accumulatedNanos;
    }

    /** 重置（切关、暂停恢复时用）。 */
    public void reset() {
        accumulatedNanos = 0;
    }
}
