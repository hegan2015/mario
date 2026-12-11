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
    /** 世界坐标（定点）。{@code $28} 横向移动会改写它。 */
    private int x;
    /** {@code Enemy_Y_Position}：屏内竖直坐标，8 位语义（{@code & 0xff}）。 */
    private int y8;
    /** {@code Enemy_YMF_Dummy}：8 位小数累加器，进位决定本帧是否多走 1 像素。 */
    private int yDummy;
    private final int moveForce;
    private final int ySpeed;
    private boolean alive = true;

    /** true = {@code $25}，走 asm:10897 {@code YMovingPlatform} 的重力摆动。 */
    private boolean yMoving;

    /** true = {@code $28}，走 asm:10928 {@code XMovingPlatform} 的水平往返。 */
    private boolean xMoving;

    /**
     * {@code $28} 的三个运动变量，asm:9424 {@code XMoveCntr_Platform} 与
     * asm:9444 {@code MoveWithXMCntrs} 用。
     *
     * <p>注意 {@code Enemy_X_Speed = $58} 与 {@code XMoveSecondaryCounter = $58}
     * <b>是同一个字节</b>（asm:285 / asm:464）：二级计数器既是「速度档位」也是水平速度，
     * 所以计数上升时平台同时加速、下降时减速，形成梯形速度曲线。
     */
    private int xPrimary;
    private int xSecondary;
    /** {@code Enemy_X_MoveForce}：水平亚像素累加器。 */
    private int xDummy;

    /**
     * 本帧水平位移（像素，含符号），照 asm:10786 返回残值 {@code $00}。
     * {@link World#stepPlatformStand()} 用它把站台上的玩家一起横向搬运。
     */
    private int lastXDeltaPx;

    /** asm:8919-8927 {@code InitVertPlatform}：顶位与中心位（8 位，均为屏内 Y）。 */
    private int topY;
    private int centerY;

    /** 重力摆动的 8 位力/速（asm:7705 {@code ImposeGravity}），仅 {@code $25} 用。 */
    private int vForce;
    private int vSpeed;

    /**
     * @param x    世界坐标（定点，1px = {@link Fixed#PIXEL}）
     * @param y    对象流给的初始 {@code Enemy_Y_Position}
     * @param up   {@code true} = {@code $26} 上行；{@code false} = {@code $27} 下行
     */
    public Platform(int x, int y, boolean up) {
        this(x, y, up ? EnemySpawner.LARGE_LIFT_UP : EnemySpawner.LARGE_LIFT_DOWN);
    }

    /**
     * 按原版对象号构造：{@code $26}/{@code $27} 匀速升降，{@code $25} 重力摆动。
     *
     * @param objectId 原版敌人对象号（{@code Enemy_ID}）
     */
    public Platform(int x, int y, int objectId) {
        this.x = x;
        this.y8 = y & 0xff;
        this.id = objectId;
        this.yMoving = objectId == EnemySpawner.Y_MOVING_PLATFORM;
        this.xMoving = objectId == EnemySpawner.X_MOVING_PLATFORM;
        if (yMoving) {
            // asm:8919-8927 InitVertPlatform
            if (y8 < 0x80) {
                topY = y8;
                centerY = (y8 + 0x40) & 0xff;
            } else {
                topY = (-y8) & 0xff;
                centerY = (y8 + 0xc0) & 0xff;
            }
            this.moveForce = 0;
            this.ySpeed = 0;
        } else if (xMoving) {
            // asm:8908 InitHoriPlatform → 二级计数器清零；CommonPlatCode → InitVStf 把
            // 竖直速度/力清 0（$28 只横向移动）。
            this.moveForce = 0;
            this.ySpeed = 0;
            this.xSecondary = 0;
            this.xPrimary = 0;
        } else {
            boolean up = objectId == EnemySpawner.LARGE_LIFT_UP;
            this.moveForce = up ? UP_MOVE_FORCE : DOWN_MOVE_FORCE;
            this.ySpeed = up ? UP_Y_SPEED : DOWN_Y_SPEED;
        }
    }

    /** 8 位有符号解释。 */
    private static int s8(int v) {
        return v > 127 ? v - 256 : v;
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
        if (yMoving) {
            // asm:10897 YMovingPlatform 没有 TimerControl 门（那是 MoveLargeLiftPlat 独有的）
            stepYMoving(w);
            return;
        }
        if (xMoving) {
            stepXMoving(w);
            return;
        }
        if (w.timerControl != 0) {
            return;                                  // asm:10984-10985 bne ExLiftP
        }
        int sum = yDummy + moveForce;
        int carry = sum >> 8;                        // 8 位加法的进位
        yDummy = sum & 0xff;
        y8 = (y8 + ySpeed + carry) & 0xff;           // 8 位 sta → mod 256 回绕
    }

    /**
     * asm:10928-10950 {@code XMovingPlatform}：水平往返平台 {@code $28}。
     *
     * <p>两段子程序（asm:9424 {@code XMoveCntr_Platform} + asm:9444
     * {@code MoveWithXMCntrs}）合起来是梯形速度曲线：二级计数器（也是 {@code Enemy_X_Speed}）
     * 每 4 帧 ±1，到端点后一级计数器进位；一级计数器 d1 决定左右方向。
     *
     * <p>它与 {@code $26}/{@code $27} 同属 asm:9147 {@code RunLargePlatform}，所以同样受
     * {@code TimerControl} 门控（计时器走动时台子停摆）。
     */
    private void stepXMoving(World w) {
        if (w.timerControl != 0) {
            return;                                  // asm:9147-9148 bne SkipPT
        }
        stepXMoveCntr(w.frame());                     // asm:10930
        moveWithXMCntrs();                            // asm:10931
    }

    /**
     * asm:9424 {@code XMoveCntr_Platform}：二级计数器每 4 帧走 1 格，到端点后
     * 一级计数器进位（决定方向翻转），照 asm:10929 的预设最大值 {@code $0e}。
     */
    private void stepXMoveCntr(int frame) {
        if ((frame & 0x03) != 0) {
            return;                                  // asm:9429-9430 bne NoIncXM
        }
        int max = 0x0e;                              // asm:10929 lda #$0e
        int sec = xSecondary;
        if ((xPrimary & 0x01) != 0) {                // asm:9436 lsr bcs DecSeXM
            if (sec == 0) {
                xPrimary++;                          // asm:9441 IncPXM
            } else {
                xSecondary--;                        // asm:9442-9443
            }
            return;
        }
        if (sec == max) {
            xPrimary++;                              // asm:9439-9440 IncPXM
        } else {
            xSecondary++;                            // asm:9438
        }
    }

    /**
     * asm:9444 {@code MoveWithXMCntrs}：按一级计数器 d1 定方向，把二级计数器当水平速度
     * （asm:285/464 两者同址），搬动平台。
     */
    private void moveWithXMCntrs() {
        int saved = xSecondary;
        boolean right = (xPrimary & 0x02) != 0;      // asm:9450 and #%00000010
        int speed = right ? saved : (-saved) & 0xff;  // asm:9454-9458 取二补数向左
        moveHorizontally(speed);
        xSecondary = saved;                          // asm:9469-9470 恢复二级计数器
    }

    /**
     * asm:10786 {@code MoveObjectHorizontally}：4.4 定点水平移动（高 4 位整数速度、低 4 位小数）。
     *
     * @param speed 8 位有符号速度（{@code $58} 语义）
     */
    private void moveHorizontally(int speed) {
        int frac = (speed << 4) & 0xf0;              // 低半字节移到高位 = 小数增量
        int whole = (speed >> 4) & 0x0f;             // 高半字节 = 整数速度
        if (whole >= 0x08) {
            whole |= 0xf0;                           // 负数符号扩展
        }
        int sum = xDummy + frac;
        xDummy = sum & 0xff;
        int carry = (sum >> 8) & 0x01;
        int delta = s8(whole) + carry;               // 本帧整数像素位移（含符号）
        x += delta * Fixed.PIXEL;
        lastXDeltaPx = delta;
    }

    /** 本帧水平位移（像素，含符号）；非 {@code $28} 恒 0。 */
    public int lastXDeltaPx() {
        return lastXDeltaPx;
    }

    private void stepYMoving(World w) {
        if (vSpeed == 0 && vForce == 0) {
            if (y8 < topY) {
                if ((w.frame() & 0x07) == 0) {
                    y8 = (y8 + 1) & 0xff;            // asm:10914 inc Enemy_Y_Position,x
                }
                return;                              // asm:10916 jmp ChkYPCollision
            }
        }
        if (y8 < centerY) {
            imposeGravity(false);                    // asm:10922 jsr MovePlatformDown
        } else {
            imposeGravity(true);                     // asm:10920 jsr MovePlatformUp
        }
    }

    /**
     * asm:7705 {@code ImposeGravity}，参数取 asm:7678-7688：
     * {@code $00=5}（下加速度）、{@code $01=$0a}（上加速度）、{@code $02=3}（最大速度）。
     *
     * @param up {@code true} = {@code MovePlatformUp}（压栈 1，额外做向上加速与下限钳制）
     */
    private void imposeGravity(boolean up) {
        // 1) dummy += MoveForce，进位进 C；Y 按当前速度移动（asm:7708-7719）
        int sum = yDummy + vForce;
        yDummy = sum & 0xff;
        int carry = (sum >> 8) & 0x01;
        y8 = (y8 + s8(vSpeed) + carry) & 0xff;

        // 2) MoveForce += $00（下加速度），速度带进位（asm:7720-7725）
        int f = vForce + 0x05;
        vForce = f & 0xff;
        int s = (vSpeed + (f >> 8)) & 0xff;

        // 3) 正向上限：速度 >= $02 且小数 >= $80 时钳到 $02（asm:7726-7735）
        if (s8(s) >= 0x03 && vForce >= 0x80) {
            s = 0x03;
            vForce = 0x00;
        }
        vSpeed = s & 0xff;

        if (!up) {
            return;                                  // asm:7736-7738 pla / beq ExVMove
        }

        // 4) MoveForce -= $01（上加速度），速度带借位（asm:7740-7749）
        int d = vForce - 0x0a;
        int borrow = d < 0 ? 1 : 0;
        vForce = d & 0xff;
        int s2 = (vSpeed - borrow) & 0xff;

        // 5) 负向上限：比 -$02 更负就钳到 -$02 且清小数（asm:7750-7760）
        int limit = (-0x03) & 0xff;                  // $fd
        if (s8(s2) >= -0x03 || vForce >= 0x80) {
            vSpeed = s2;
            return;
        }
        vSpeed = limit;
        vForce = 0xff;
    }
}
