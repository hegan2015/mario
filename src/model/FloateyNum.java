package model;

/**
 * 浮空数字：踩敌后原地飘起的得分提示，对应原版 {@code FloateyNum_*} 三个数组
 * （{@code $04c7}/{@code $04d3}/{@code $04df}，用法见 asm:1284 {@code FloateyNumbersRoutine}）。
 *
 * <p><b>为什么单独建类而不是塞进 World</b>：原版这一组是 6 个槽位的固定数组，
 * 每帧照槽位序号推进（asm:5314-5319）；这里用列表一一对应，行为等价但不必管理空槽。
 *
 * <p><b>点数不是直接给的</b>：踩敌那一刻只记「点数控制码」，5 帧后才真正加进分数
 * （asm:1296-1313 的 {@code dec FloateyNum_Timer} 与 {@code cmp #$2b}）。
 * 这个延迟是可观测的，所以照搬，不图省事。
 */
public final class FloateyNum {

    /** 计时初值，asm:11536 {@code lda #$30}。 */
    public static final int TIMER_INIT = 0x30;

    /** 加到几帧时才结算，asm:1297 {@code cmp #$2b}（比较的是自减前的值）。 */
    public static final int AWARD_AT = 0x2b;

    /** 控制码上限，asm:1287-1290 把超出 $0b 的一律压回 $0b。 */
    public static final int CONTROL_MAX = 0x0b;

    /** 控制码 $0b 是 1UP 而不是分数，asm:1299-1303。 */
    public static final int CONTROL_ONE_UP = 0x0b;

    /** 点数控制码，0 表示已消失（asm:1286 {@code beq EndExitOne}）。 */
    public int control;

    /** 剩余显示帧数，减到 0 后控制码清零（asm:1292-1295）。 */
    public int timer = TIMER_INIT;

    /** 世界坐标 x（像素），原版存的是屏幕相对坐标 {@code Enemy_Rel_XPos}。 */
    public final int x;

    /** 世界坐标 y（像素），asm:11538-11539 直接抄敌人 y。 */
    public final int y;

    public FloateyNum(int control, int x, int y) {
        this.control = Math.min(control, CONTROL_MAX);
        this.x = x;
        this.y = y;
    }

    /** 是否还该画。 */
    public boolean visible() {
        return control != 0;
    }

    /**
     * 该控制码对应的显示文字，出自 asm:1263 {@code FloateyNumTileData}
     * （"100"/"200"/…/"8000"/"1-UP"）。
     */
    public String text() {
        if (control == CONTROL_ONE_UP) {
            return "1UP";
        }
        return Integer.toString(World.FLOATEY_POINTS[control]);
    }
}
