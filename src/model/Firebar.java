package model;

/**
 * 火焰棒（Firebar）：城堡关里绕固定支点旋转的一串火球。原版对象号 {@code $1b-$1e}
 * 是短火焰棒、{@code $1f} 是长火焰棒，走 asm:8376 {@code InitLongFirebar} /
 * asm:8379 {@code InitShortFirebar} 与 asm:9626 {@code ProcFirebar}
 * （分派表见 asm:9024-9032，{@code $1b-$1f} 全部落 {@code RunFirebarObj}）。
 *
 * <h2>为什么它是 1-4 / 4-4 / 6-4「空无一敌」的原因</h2>
 * <p>8 个城堡关的对象流里，第二字节低 6 位出现最多的是 {@code $1b}/{@code $1d}
 * （例如 asm:4526 {@code E_CastleArea1} 的 {@code $76,$dd,$bb,$4c,$ea,$1d,…}）。
 * 本类落地之前，{@code World.createEnemy} 的 {@code default -> null} 把它们静默丢弃，
 * 于是城堡关只剩偶尔落进生成窗口的岩浆泡。
 *
 * <h2>行为（逐条对 asm）</h2>
 * <ul>
 *   <li><b>支点不动</b>：{@code ProcFirebar} 只改 {@code FirebarSpinState_*}，
 *       从不写 {@code Enemy_X/Y_Position}，所以整根火棒绕出生点旋转。</li>
 *   <li><b>出生点上移右下各 4 像素</b>：asm:8390-8404 给 X、Y 各加 {@code $04}
 *       （X 的进位加进页号，本作是世界坐标故直接加）。</li>
 *   <li><b>转速/转向查表</b>：asm:8370 {@code FirebarSpinSpdData} =
 *       {@code $28,$38,$28,$38,$28}，asm:8373 {@code FirebarSpinDirData} =
 *       {@code $00,$00,$10,$10,$00}，下标都是 {@code ID − $1b}。
 *       转向值取 0 表示每次<b>加</b>转速，非 0 表示<b>减</b>（asm:10642-10662）。</li>
 *   <li><b>相位</b>：{@code FirebarSpinState_Low} 是累加的 8 位低字节，进位进
 *       {@code FirebarSpinState_High}；高字节只保留低 5 位（asm:9650 {@code and #%00011111}）。
 *       长火焰棒额外跳过 {@code $08}/{@code $18} 两个相位（asm:9652-9661），
 *       让 12 颗火球的方位不至于正好落在水平线上。</li>
 *   <li><b>球数</b>：asm:9667-9673 短棒最多 5 段、长棒 11 段。原版长棒是靠
 *       {@code DuplicateEnemyObj} 复制出第二个对象、各占 6 个 OAM 槽拼出来的
 *       （asm:8376），因为一个敌人对象只有 6 个精灵槽。本作没有 OAM 槽位限制，
 *       所以用<b>单个对象 11 颗球</b>表示——观测结果等价，不需要复制对象。</li>
 *   <li><b>不可踩、火球打不掉</b>：asm:11341 与敌人一样走 {@code InjurePlayer}，
 *       但它没有「被踩」分支；{@code InitShortFirebar} 末尾装的
 *       {@code TallBBox2} 在原版注释里也标明 bbox control「not used」。</li>
 * </ul>
 *
 * <h2>与实现的差异：碰撞盒取整</h2>
 * <p>原版 asm:9809-9866 是「逐球比较玩家与球心的 8 像素差」，且把玩家近似成
 * 1 或 2 个纵向采样点。本作其余敌人一律用 AABB，这里改用<b>每颗球 8×8 的 AABB
 * 与玩家盒判交</b>，既保留「逐球判定」这个关键性质（站在火棒扫不到的象限不会受伤），
 * 又与全工程的碰撞口径一致。
 */
public final class Firebar implements Enemy {

    /** 短火焰棒的最低号 {@code $1b}。 */
    public static final int SHORT_MIN = 0x1b;

    /** 短火焰棒的最高号 {@code $1e}。 */
    public static final int SHORT_MAX = 0x1e;

    /** 长火焰棒 {@code $1f}。 */
    public static final int LONG_ID = 0x1f;

    /** 单颗火球边长（像素）：原版一个 8×8 精灵。 */
    public static final int BALL_SIZE = 8;

    /** 短棒球数：asm:9669 {@code ldy #$05}，画第 0-$04 段。 */
    public static final int SHORT_BALLS = 5;

    /** 长棒球数：asm:9672 {@code ldy #$0b}，画第 0-$0a 段。 */
    public static final int LONG_BALLS = 11;

    /** 出生点横向偏移（像素）：asm:8397-8404。 */
    static final int INIT_X_OFFSET = 4;

    /** 出生点纵向偏移（像素）：asm:8390-8394。 */
    static final int INIT_Y_OFFSET = 4;

    /** 相位高字节只保留低 5 位：asm:9650 {@code and #%00011111}。 */
    static final int SPIN_HIGH_MASK = 0x1f;

    /** 高字节的位宽：相位回绕周期是 32。 */
    static final int SPIN_HIGH_MOD = 0x20;

    /** asm:8370 {@code FirebarSpinSpdData}。 */
    static final int[] SPIN_SPEED = {0x28, 0x38, 0x28, 0x38, 0x28};

    /** asm:8373 {@code FirebarSpinDirData}：0 为加、非 0 为减。 */
    static final int[] SPIN_DIR = {0x00, 0x00, 0x10, 0x10, 0x00};

    /**
     * asm:9679 {@code FirebarPosLookupTbl}：11 组 × 9 项。
     *
     * <p>原版是「第 N 段 + 折返后的相位」二维查表的扁平数组，横向加数与纵向加数
     * 共用同一张表（纵向只是把相位再偏移 8 位后查）。
     */
    static final int[] POS_LOOKUP = {
            0x00, 0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x07, 0x08,
            0x00, 0x03, 0x06, 0x09, 0x0b, 0x0d, 0x0e, 0x0f, 0x10,
            0x00, 0x04, 0x09, 0x0d, 0x10, 0x13, 0x16, 0x17, 0x18,
            0x00, 0x06, 0x0c, 0x12, 0x16, 0x1a, 0x1d, 0x1f, 0x20,
            0x00, 0x07, 0x0f, 0x16, 0x1c, 0x21, 0x25, 0x27, 0x28,
            0x00, 0x09, 0x12, 0x1b, 0x21, 0x27, 0x2c, 0x2f, 0x30,
            0x00, 0x0b, 0x15, 0x1f, 0x27, 0x2e, 0x33, 0x37, 0x38,
            0x00, 0x0c, 0x18, 0x24, 0x2d, 0x35, 0x3b, 0x3e, 0x40,
            0x00, 0x0e, 0x1b, 0x28, 0x32, 0x3b, 0x42, 0x46, 0x48,
            0x00, 0x0f, 0x1f, 0x2d, 0x38, 0x42, 0x4a, 0x4e, 0x50,
            0x00, 0x11, 0x22, 0x31, 0x3e, 0x49, 0x51, 0x56, 0x58,
    };

    /** asm:9692 {@code FirebarMirrorData}：bit0 = 横向加，bit1 = 纵向加。 */
    static final int[] MIRROR_DATA = {0x01, 0x03, 0x02, 0x00};

    /** asm:9696 {@code FirebarTblOffsets}：第 N 段在 {@link #POS_LOOKUP} 里的基址。 */
    static final int[] TBL_OFFSETS = {
            0x00, 0x09, 0x12, 0x1b, 0x24, 0x2d,
            0x36, 0x3f, 0x48, 0x51, 0x5a, 0x63,
    };

    /** 支点世界坐标 x（16 亚像素/像素），全程不变。 */
    private final int x;

    /** 支点世界坐标 y（16 亚像素/像素），全程不变。 */
    private final int y;

    /** 原版对象号（决定转速、转向、球数）。 */
    private final int id;

    /** 每帧相位增量：{@code FirebarSpinSpdData[ID-$1b]}。 */
    private final int spinSpeed;

    /** true 表示每帧<b>减</b>相位（{@code FirebarSpinDirData} 非 0）。 */
    private final boolean counterClockwise;

    /** 球数：短棒 5、长棒 11。 */
    private final int balls;

    /** {@code FirebarSpinState_Low}：相位低字节。 */
    private int spinLow;

    /** {@code FirebarSpinState_High}：相位高字节，只用低 5 位。 */
    private int spinHigh;

    private boolean alive = true;

    /**
     * @param worldX     出生世界坐标 x，单位 16 亚像素/像素
     * @param spawnPixelY 对象流里的纵向坐标（像素）
     * @param id         对象号，必须是 {@code $1b-$1f}
     */
    public Firebar(int worldX, int spawnPixelY, int id) {
        if (id < SHORT_MIN || id > LONG_ID) {
            throw new IllegalArgumentException("不是火焰棒的对象号：$" + Integer.toHexString(id));
        }
        this.id = id;
        // asm:8382-8389：下标 = ID − $1b。
        int dirIndex = id - SHORT_MIN;
        this.spinSpeed = SPIN_SPEED[dirIndex];
        this.counterClockwise = SPIN_DIR[dirIndex] != 0;
        this.balls = (id == LONG_ID) ? LONG_BALLS : SHORT_BALLS;
        // asm:8390-8404：出生点 X、Y 各 +4 像素。
        this.x = worldX + INIT_X_OFFSET * Fixed.PIXEL;
        this.y = spawnPixelY * Fixed.PIXEL + INIT_Y_OFFSET * Fixed.PIXEL;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int vx() { return 0; }
    @Override public int vy() { return 0; }

    /** 当前相位高字节（0-31）。 */
    @Override public int timer() { return spinHigh; }

    @Override public boolean alive() { return alive; }

    /** 对象号 $1b-$1f 由实例自带，见 {@link #enemyId()}。 */
    @Override public int id() { return id; }

    /** 支点处不占判定盒：真正的碰撞逐球算，见 {@link #overlapsPlayer}。 */
    @Override public int boxWidth() { return 0; }

    @Override public int boxHeight() { return 0; }

    /** 不可踩：原版没有「踩火焰棒」的分支，接触一律 {@code InjurePlayer}。 */
    @Override public boolean stompable() { return false; }

    /** 火球打不掉：火焰棒不是可击杀的敌人对象。 */
    @Override public boolean fireballProof() { return true; }

    /** 原版对象号。 */
    public int enemyId() { return id; }

    /** 球数：短棒 5、长棒 11。 */
    public int ballCount() { return balls; }

    /** 长火焰棒为 true。 */
    public boolean isLong() { return id == LONG_ID; }

    /**
     * 相位低字节（原版 {@code FirebarSpinState_Low}）。
     *
     * <p>包内可见，供自测核对「顺时针加、逆时针减」的加减方向：
     * 高字节只有进位才变，光看 {@link #timer()} 分不出方向。
     */
    int spinLow() { return spinLow; }

    @Override
    public void step(World w) {
        // asm:9648-9651：TimerControl 置位期间冻结相位（受伤闪烁等演出）。
        if (w.timerControl != 0) {
            return;
        }
        // asm:10642-10662 FirebarSpin：低字节累加（或累减），进位进高字节。
        int high = spinHigh;
        if (counterClockwise) {
            int low = spinLow - spinSpeed;
            if (low < 0) {
                low += 0x100;
                high -= 1;
            }
            spinLow = low;
        } else {
            int low = spinLow + spinSpeed;
            if (low > 0xff) {
                low -= 0x100;
                high += 1;
            }
            spinLow = low;
        }
        high &= SPIN_HIGH_MASK;
        // asm:9652-9661：长火焰棒避开 $08 / $18 两个相位。
        if (id >= LONG_ID && (high == 0x08 || high == 0x18)) {
            high = (high + 1) & SPIN_HIGH_MASK;
        }
        spinHigh = high;
    }

    /**
     * 第 {@code part} 颗火球的左上角像素 x。
     *
     * @param part 段号，0 到 {@link #ballCount()}-1
     */
    public int ballPixelX(int part) {
        int m = MIRROR_DATA[mirrorIndex()];
        int h = POS_LOOKUP[TBL_OFFSETS[part] + foldedH()];
        // asm:9755-9762：mirror 的 bit0 置位则加、清位则取补（往左）。
        return Fixed.px(x) + (((m & 0x01) != 0) ? h : -h);
    }

    /**
     * 第 {@code part} 颗火球的左上角像素 y。
     *
     * @param part 段号，0 到 {@link #ballCount()}-1
     */
    public int ballPixelY(int part) {
        int m = MIRROR_DATA[mirrorIndex()];
        int v = POS_LOOKUP[TBL_OFFSETS[part] + foldedV()];
        // asm:9770-9778：mirror 的 bit1 置位则加、清位则取补（往上）。
        return Fixed.px(y) + (((m & 0x02) != 0) ? v : -v);
    }

    /**
     * 与玩家判定盒判交：<b>逐球</b> 8×8。
     *
     * <p>故意不用「覆盖整根火棒的大盒」：火棒扫过的圆里有一半象限当帧是空的，
     * 用大盒会让玩家隔空受伤。
     */
    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        for (int part = 0; part < balls; part++) {
            int bx = ballPixelX(part);
            int by = ballPixelY(part);
            if (pRight > bx && pLeft < bx + BALL_SIZE
                    && pBottom > by && pTop < by + BALL_SIZE) {
                return true;
            }
        }
        return false;
    }

    /** asm:9705-9713：横向加数用相位低 4 位，超过 8 就折返。 */
    private int foldedH() {
        return fold(spinHigh & 0x0f);
    }

    /** asm:9717-9725：纵向加数用相位低 4 位加 8 再折返。 */
    private int foldedV() {
        return fold((spinHigh + 8) & 0x0f);
    }

    /**
     * 相位低 4 位的折返：不足 9 直接用，9 及以上取「16 减」。
     *
     * <p>asm:9709-9712 {@code eor #%00001111 / clc / adc #$01} 就是这条。
     */
    private static int fold(int lowNibble) {
        return (lowNibble < 0x09) ? lowNibble : ((lowNibble ^ 0x0f) + 1);
    }

    /** asm:9733-9736：镜像下标 = 相位高字节右移 3 位。 */
    private int mirrorIndex() {
        return (spinHigh >> 3) & 0x03;
    }
}
