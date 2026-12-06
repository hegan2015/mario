package model;

/**
 * 子弹比尔（疯狂版，原版对象号 {@code $08} {@code BulletBill_FrenzyVar}）。
 *
 * <h2>只由疯狂子系统投放</h2>
 * <p>本类只对应「疯狂生成器 {@code $17} 在非水下关吐出来的」那一支
 * （asm:8739-8747 {@code DoBulletBills}）。炮台版（{@code $09}
 * {@code BulletBill_CannonVar}）走另一套炮台计时器逻辑，本工程未实现炮台，
 * 因此两者没有共用代码——不要把它们合并。
 *
 * <h2>行为</h2>
 * <ul>
 *   <li><b>恒速向左直飞</b>：asm:9579-9587 {@code MoveBulletBill} 把
 *       {@code Enemy_X_Speed} 写死成 {@code $e8}（8.4 定点，即 −1.5 px/帧），
 *       然后走通用的 {@code MoveEnemyHorizontally}。没有重力、没有起伏。</li>
 *   <li><b>免疫火球与壳/块</b>：asm:11164-11167 {@code ChkOtherEnemies} 里
 *       {@code cmp #BulletBill_FrenzyVar / beq ExHCF}——直接在「被火球/壳击中」
 *       的判定里退出，既不消灭也不给分。</li>
 *   <li><b>可以被踩</b>：asm:11393-11400 的宽容分支只把 {@code $09}（炮台版）
 *       排除在外（那支走 {@code ChkForPlayerInjury}），{@code $08} 会落到
 *       「玩家在其上方 → {@code EnemyStomped}」，与飞青鱼同一档（200 分）。</li>
 * </ul>
 *
 * <h2>被击败时的下落</h2>
 * <p>asm:9581-9583 检查 {@code Enemy_State} 的 d5：置位时改走
 * {@code MoveJ_EnemyVertically}（竖直坠落）。本作踩死即消失、不保留击倒态实体
 * （与 Goomba/Blooper 的处理一致），故未复刻该分支。
 */
public final class BulletBill implements Enemy {

    /**
     * 横向速度 −1.5 px/帧，{@link Fixed#PIXEL} 单位/像素。
     *
     * <p>asm:9584 {@code lda #$e8}：原版速度是 8.4 定点，{@code $e8} = −24/16
     * = −1.5 px/帧，换算到本项目「16 单位/像素」正好也是 −24。
     */
    static final int SPEED = -24;

    /** asm:9587 {@code jmp MoveEnemyHorizontally} 的 8.8 小数累加器增量。 */
    static final int SPEED_88 = SPEED * 16;

    /**
     * 判定盒，asm:12777 {@code $09}：{@code (x+3,y+14)} 到 {@code (x+13,y+20)}。
     * 与青鱼、Goomba 同属 {@code SmallBBox}。
     */
    static final int BOX_LEFT = 0x03;
    static final int BOX_TOP = 0x0e;
    static final int BOX_RIGHT = 0x0d;
    static final int BOX_BOTTOM = 0x14;

    /** 落后画面左缘这么多（像素）就回收——顶替原版的 {@code EnemyOffscrBitsMasked}。 */
    private static final int KILL_X_BEHIND = 0x40;

    /** 横向速度（16 单位/像素），恒为负。 */
    private final int vx = SPEED;

    /** 世界坐标 x，{@link Fixed#PIXEL} 单位/像素。 */
    private int x;
    /** 横向小数累加器（原版 {@code Enemy_X_MoveForce}，8.8）。 */
    private int xForce;
    /** 纵向位置，8.8 定点。子弹比尔不受重力，整数部分恒定。 */
    private int y8;

    private boolean alive = true;

    /**
     * @param worldX 世界坐标 x（{@link Fixed} 单位）
     * @param spawnY 出生像素 Y（疯狂生成器从 {@code Enemy17YPosData} 取得）
     */
    public BulletBill(int worldX, int spawnY) {
        this.x = worldX;
        this.y8 = spawnY << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return 0; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.BULLET_BILL; }
    @Override public int boxWidth() { return BOX_RIGHT - BOX_LEFT; }
    @Override public int boxHeight() { return BOX_BOTTOM - BOX_TOP; }
    /** 子弹比尔没有专属计时器（原版只有 X 速度与 X_MoveForce）。 */
    @Override public int timer() { return 0; }

    /** 免疫火球：asm:11166。 */
    @Override public boolean fireballProof() { return true; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        moveHorizontally(SPEED_88);
        // 原版靠屏幕外回收槽位；本作没有槽位，留在列表里会一路漂到关卡外。
        if (Fixed.px(x) < w.camera.leftBound() - KILL_X_BEHIND) {
            alive = false;
        }
    }

    /** 8.8 小数累加器推进横向位置（同 asm:9608-9617 的借位写法）。 */
    private void moveHorizontally(int delta88) {
        xForce += delta88;
        while (xForce < 0) {
            xForce += 0x100;
            x -= Fixed.PIXEL;
        }
        while (xForce >= 0x100) {
            xForce -= 0x100;
            x += Fixed.PIXEL;
        }
    }

    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        int ox = Fixed.px(x);
        int oy = y8 >> 8;
        return pRight > ox + BOX_LEFT && pLeft < ox + BOX_RIGHT
                && pBottom > oy + BOX_TOP && pTop < oy + BOX_BOTTOM;
    }

    /** 被踩：踩踏音，直接消失（子弹比尔不留壳、无压扁帧）。 */
    @Override
    public void stomp(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
    }

    /**
     * 被火球/壳/块击败：asm:11166 令其直接免疫，因此正常路径下不会调到。
     * 保留实现只为接口完整（例如日后的调试指令强制击杀）。
     */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
    }

    /** 免疫滑行壳撞击：与 {@link #fireballProof()} 同一条 asm:11166。 */
    @Override
    public void shellDefeat(World w) {
        // 刻意留空。
    }
}
