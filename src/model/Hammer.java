package model;

/**
 * 锤子，照 smbdis.asm:6904 {@code ProcHammerObj}（misc 对象，<b>不是</b> {@code Enemy}）。
 *
 * <p><b>坐标约定</b>：{@code x} 用 16 单位/像素（与 {@link Goomba#x()} 一致），
 * {@code y8} 用 8.8 定点（256 = 1 像素），与其它敌人相同。
 *
 * <h2>两个阶段</h2>
 * <ol>
 *   <li><b>举在手上</b>：{@code SpawnHammerObj}（asm:6874）把 {@code Misc_State} 置
 *       {@code $90}，之后每帧 {@code ProcHammerObj} 把状态减 1，并用
 *       {@code HammerEnemyOffset} 找回投掷者、把自身位置重设成
 *       {@code 投掷者 X+2 / Y-10}（asm:6938-6952）。状态从 {@code $10} 减到 {@code $02}
 *       共 14 帧，所以锤子先在投掷者身边跟 14 帧再飞出去。
 *       <b>这一阶段不判玩家碰撞</b>：{@code PlayerHammerCollision} 只在状态 &lt; 2 的
 *       那条分支里调（asm:6953），见 {@link #holding()}。</li>
 *   <li><b>飞出去</b>：状态到 2 → {@code Misc_Y_Speed = $fe}（-2 像素/帧，asm:6928-6929）、
 *       {@code Misc_X_Speed = HammerXSpdData[dir-1]}（{@code $10}/{@code $f0} = ±1 像素/帧，
 *       asm:6933-6937）。之后每帧按 {@code $00 = $10}、{@code $02 = $04} 施加重力
 *       （asm:6918-6923 设参 → asm:7705 {@code ImposeGravity}）：重力 0x10/256、
 *       最大下落 4 像素/帧。</li>
 * </ol>
 *
 * <h2>消亡</h2>
 * <p>原版锤子<b>不与地形碰撞</b>：{@code ProcHammerObj} 全程没有任何块缓冲检测，
 * 只有 {@code DrawHammer}（asm:13236-13241）发现 {@code Misc_OffscreenBits & %11111100}
 * 非零时把 {@code Misc_State} 清零、精灵挪出画面。本作等价取「出屏左/右 16px
 * 或落到 y&gt;240」即消亡；<b>早期版本那条「碰到实心地形就消亡」是项目自创规则，
 * 与 asm 不符，已删除</b>（重力换成原版 {@code $10} 之后锤子飞得很平，撞地即死的规则
 * 会让库巴的锤子几乎出不了桥面）。
 *
 * <p>判定盒 8×8 是原版值：{@code Misc_BoundBoxCtrl = $07}（asm:6891-6892）
 * → {@code BoundBoxCtrlData} 第 7 行 {@code $00,$00,$08,$08}（asm:12775）。
 */
public final class Hammer {

    /** 碰撞盒边长（像素），出处见类注释（{@code BoundBoxCtrlData} 第 7 行）。 */
    public static final int BOX = 8;

    /** 水平速度（16 单位/像素/帧），±16 即 1 像素/帧。出处 {@code HammerXSpdData}（asm:6871）。 */
    public static final int SPEED_X = 16;

    /** 飞出时的初速向上（8.8 定点）：原版 {@code Misc_Y_Speed = $fe} = -2 像素/帧。 */
    public static final int INIT_VY8 = -2 << 8;

    /**
     * 举在手上跟着投掷者的帧数。
     *
     * <p>{@code SpawnHammerObj} 置状态 {@code $90}（低 7 位 {@code $10}），
     * {@code ProcHammerObj} 每帧减 1，减到 2 的那一帧才起飞（asm:6907-6937）：
     * {@code $10→$02} 共 14 次递减。
     */
    public static final int HOLD_FRAMES = 14;

    /** 存活帧上限，避免飞出屏幕后长期占用（原版靠离屏位回收，本作另加硬上界）。 */
    public static final int LIFE_FRAMES = 240;

    private int x;
    private int y8;
    private final int vx;
    private int vy8;
    private int life = LIFE_FRAMES;
    private boolean alive = true;

    /** 投掷者；为 {@code null} 表示「无主锤子」，直接起飞不摆姿势（自测用）。 */
    private final Enemy owner;
    /** 举着时相对投掷者的偏移（像素）。原版是 X+2 / Y-10（asm:6938-6948）。 */
    private final int holdDx;
    private final int holdDy;
    private int holdFrames;

    /**
     * @param pixelX 出生像素 x
     * @param pixelY 出生像素 y
     * @param dir    {@code +1} 朝右、{@code -1} 朝左
     */
    public Hammer(int pixelX, int pixelY, int dir) {
        this(pixelX, pixelY, dir, null);
    }

    /**
     * @param owner 投掷者，锤子先跟着它<b>举 14 帧</b>再飞；{@code null} 则立刻飞
     */
    public Hammer(int pixelX, int pixelY, int dir, Enemy owner) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
        this.vx = (dir >= 0 ? SPEED_X : -SPEED_X);
        this.vy8 = INIT_VY8;
        this.owner = owner;
        this.holdFrames = owner != null ? HOLD_FRAMES : 0;
        if (owner != null) {
            this.holdDx = pixelX - Fixed.px(owner.x());
            this.holdDy = pixelY - Fixed.px(owner.y());
        } else {
            this.holdDx = 0;
            this.holdDy = 0;
        }
    }

    public int x() { return x; }
    public int y() { return y8 >> 4; }
    public int vx() { return vx; }
    public int vy() { return vy8 >> 4; }
    public boolean alive() { return alive; }

    /**
     * 投掷者，{@code null} 表示无主锤。
     *
     * <p>库巴用它实现「同一时刻只举着一把」：原版投出时给自己置
     * {@code Enemy_State} d3，锤子进入状态 2（{@code SetHSpd}，asm:6933-6938）
     * 时再把 d3 清掉，等价于「手上还举着锤子就不许再投」。
     */
    Enemy owner() { return owner; }

    /** 是否还举在投掷者手上（此时不判玩家碰撞，见类注释）。 */
    public boolean holding() { return holdFrames > 0; }

    /** 是否与玩家碰撞盒相交（参数为像素）。 */
    public boolean hits(int pLeft, int pTop, int pRight, int pBottom) {
        if (holding()) {
            return false;      // 原版举手阶段不跑 PlayerHammerCollision
        }
        int l = Fixed.px(x);
        int t = Fixed.px(y());
        return l < pRight && l + BOX > pLeft && t < pBottom && t + BOX > pTop;
    }

    /** 一帧步进：先跟投掷者举着，之后水平匀速 + 原版重力；离屏或到期即消亡。 */
    public void step(World w) {
        if (!alive) {
            return;
        }
        if (holding()) {
            holdFrames--;
            if (owner != null && owner.alive()) {
                // asm:6938-6948：每帧按投掷者当前位置 + 偏移（投掷时是 +2/-10）重设坐标。
                x = (Fixed.px(owner.x()) + holdDx) * Fixed.PIXEL;
                y8 = (Fixed.px(owner.y()) + holdDy) << 8;
            }
            return;
        }
        if (--life <= 0) {
            alive = false;
            return;
        }
        x += vx;
        vy8 += Tuning.HAMMER_GRAVITY;
        int maxFall = Tuning.HAMMER_MAX_FALL_SPEED << 8;
        if (vy8 > maxFall) {
            vy8 = maxFall;
        }
        y8 += vy8;

        int px = Fixed.px(x);
        int py = Fixed.px(y());
        // 原版靠 Misc_OffscreenBits 回收（asm:13236-13241），这里折成等价的几何判定。
        if (px < w.camera.leftBound() - 16 || px > w.camera.leftBound() + 272 || py > 240) {
            alive = false;
        }
    }
}
