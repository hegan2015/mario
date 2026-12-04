package model;

/**
 * 一帧的输入快照，不可变值对象（04-detailed-design.md §7）。
 *
 * <p>由 UI 层每帧采样一次，logic 层只读；同一逻辑帧内输入不可变。
 *
 * <p><b>为什么单独记「按下沿」</b>：原版大量行为区分「按住」与「刚按下」——
 * 跳跃只在按下沿触发、暂停只在按下沿生效。用 {@link #edge(Input)} 与上一帧比较得到。
 */
public final class Input {

    /** 全放开的空输入，作为首帧的上一帧基准。 */
    public static final Input NONE = new Input(false, false, false, false, false, false);

    public final boolean left;
    public final boolean right;
    public final boolean up;
    public final boolean down;
    public final boolean run;
    public final boolean jump;

    public Input(boolean left, boolean right, boolean up, boolean down, boolean run, boolean jump) {
        this.left = left;
        this.right = right;
        this.up = up;
        this.down = down;
        this.run = run;
        this.jump = jump;
    }

    /**
     * 返回「本帧按下沿」：仅当本帧按下且上一帧未按下的键为 true。
     *
     * <p>方向键的按下沿同样有意义（部分行为依赖「刚开始按」）。
     */
    public Input edge(Input prev) {
        Input p = prev == null ? NONE : prev;
        return new Input(
                left && !p.left,
                right && !p.right,
                up && !p.up,
                down && !p.down,
                run && !p.run,
                jump && !p.jump);
    }

    /** 左右同按：原版中右侧优先（与后续差分校验，标记待确认）。 */
    public int horizontalSign() {
        if (right) return 1;
        if (left) return -1;
        return 0;
    }

    @Override
    public String toString() {
        return "Input{L=" + left + " R=" + right + " U=" + up
                + " D=" + down + " RUN=" + run + " JUMP=" + jump + '}';
    }
}
