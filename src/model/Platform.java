package model;

/**
 * 升降台：原版敌人对象 {@code $26} LargeLiftUp / {@code $27} LargeLiftDown。
 *
 * <p><b>为什么放在敌人列表里</b>：原版这两类就是敌人对象（{@code Enemy_ID}），走
 * {@code EnemyMovementSubs} 的跳表（asm:9166-9167 两个都指向 {@code MoveLargeLiftPlat}），
 * 由 {@code EnemySpawner} 从对象流投放、占 {@code MAX_SLOTS} 里的槽位。本作沿用同一条
 * 链路，而不是另造一套「平台」通道——否则 1-2 的对象流里那四块台子又会成为「丢失对象」。
 *
 * <p><b>竖直运动照 asm:10983-10994 {@code MoveLiftPlatforms}</b>：
 * <pre>
 *   dummy += Enemy_Y_MoveForce,x        ;8 位，进位进 C
 *   Y     += Enemy_Y_Speed,x + C        ;8 位存回 Enemy_Y_Position,x
 * </pre>
 * 初值由 asm:8958-8970 给出：{@code $26} 是 {@code MoveForce=$10, YSpeed=$ff}（净上行
 * 15/16 像素每帧），{@code $27} 是 {@code MoveForce=$f0, YSpeed=$00}（净下行 15/16 像素每帧）。
 *
 * <p>关键在于 <b>Y 是 8 位存回</b>，所以它是 {@code mod 256} 回绕的：台子升出屏顶会从
 * 底部回来、降到屏底会从顶部回来，永不停止。这不是「原版偷懒」，而是 {@code sta} 只有
 * 8 位的自然后果——少了这个回绕，台子飞出屏幕就再也不回来，玩家走到那里只剩空槽。
 *
 * <p><b>冻结</b>：{@code MoveLiftPlatforms} 第一句就是 {@code lda TimerControl / bne ExLiftP}，
 * 主计时控制非零时台子整帧不动（{@link World#timerControl}）。
 *
 * <p><b>不参与战斗</b>：台子既不能被踩也不能伤人，所以 {@link #overlapsPlayer} 恒
 * {@code false}、{@link #stompable()} 恒 {@code false}。玩家站台由
 * {@link World#stepPlatformStand()} 单独处理，<b>不能</b>走原本的敌人碰撞分支。
 */
public final class Platform implements Enemy {

    /** 大升降台宽度：{@code BoundBoxCtrlData} 索引 6 的宽度 {@code $30}（asm:12774）。 */
    public static final int WIDTH = 0x30;

    /** 大升降台碰撞盒高：同一表项的 {@code $0d}（asm:12774）。 */
    public static final int HEIGHT = 0x0d;

    /** 上行台初值 {@code Enemy_Y_MoveForce}，asm:8958-8959。 */
    private static final int UP_MOVE_FORCE = 0x10;
    /** 上行台初值 {@code Enemy_Y_Speed}，asm:8960-8961。 */
    private static final int UP_Y_SPEED = 0xff;
    /** 下行台初值 {@code Enemy_Y_MoveForce}，asm:8966-8967。 */
    private static final int DOWN_MOVE_FORCE = 0xf0;
    /** 下行台初值 {@code Enemy_Y_Speed}，asm:8968-8969。 */
    private static final int DOWN_Y_SPEED = 0x00;

    private final int id;
    private final int x;
    /** {@code Enemy_Y_Position}：屏内竖直坐标，8 位语义（{@code & 0xff}）。 */
    private int y8;
    /** {@code Enemy_YMF_Dummy}：8 位小数累加器，进位决定本帧是否多走 1 像素。 */
    private int yDummy;
    private final int moveForce;
    private final int ySpeed;
    private boolean alive = true;

    /**
     * @param x    世界坐标（定点，1px = {@link Fixed#PIXEL}）
     * @param y    对象流给的初始 {@code Enemy_Y_Position}
     * @param up   {@code true} = {@code $26} 上行；{@code false} = {@code $27} 下行
     */
    public Platform(int x, int y, boolean up) {
        this.x = x;
        this.y8 = y & 0xff;
        this.id = up ? EnemySpawner.LARGE_LIFT_UP : EnemySpawner.LARGE_LIFT_DOWN;
        this.moveForce = up ? UP_MOVE_FORCE : DOWN_MOVE_FORCE;
        this.ySpeed = up ? UP_Y_SPEED : DOWN_Y_SPEED;
    }

    @Override
    public int id() {
        return id;
    }

    @Override
    public int x() {
        return x;
    }

    /** 竖直位置按 {@link Fixed} 的定点口径给出，便于统一渲染。 */
    @Override
    public int y() {
        return y8 * Fixed.PIXEL;
    }

    /** 屏内顶边像素（0..255）。玩家站台判定用它。 */
    public int topY() {
        return y8;
    }

    @Override
    public int vx() {
        return 0;
    }

    /** 名义竖直速度，照初值 {@code Enemy_Y_Speed}（真实步进含进位，见 {@link #step}）。 */
    @Override
    public int vy() {
        return ySpeed;
    }

    @Override
    public int timer() {
        return 0;
    }

    @Override
    public int boxWidth() {
        return WIDTH;
    }

    @Override
    public int boxHeight() {
        return HEIGHT;
    }

    @Override
    public boolean alive() {
        return alive;
    }

    /** 台子踩不得：踩上去是「站住」，不是压扁。 */
    @Override
    public boolean stompable() {
        return false;
    }

    /** 台子不伤人：由 {@link World#stepPlatformStand()} 单独接管站立。 */
    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        return false;
    }

    /**
     * 一帧竖直运动，逐字复刻 asm:10983-10994 {@code MoveLiftPlatforms}。
     *
     * <p>两步都是 8 位：{@code dummy} 进位的那个帧 {@code Y} 多走 1 像素，所以净速度是
     * {@code 15/16} 像素每帧，且 {@code Y} 在 {@code 0..255} 内回绕。
     */
    @Override
    public void step(World w) {
        if (w.timerControl != 0) {
            return;                                  // asm:10984-10985 bne ExLiftP
        }
        int sum = yDummy + moveForce;
        int carry = sum >> 8;                        // 8 位加法的进位
        yDummy = sum & 0xff;
        y8 = (y8 + ySpeed + carry) & 0xff;           // 8 位 sta → mod 256 回绕
    }
}
