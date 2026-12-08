package model;

/**
 * 飞龟（Paratroopa）：会跳的绿龟与两种会飞的龟。原版对象号
 * {@code $0e}/{@code $0f}/{@code $10}，分别走 asm:9372 {@code MoveJumpingEnemy}、
 * asm:9378 {@code ProcMoveRedPTroopa}、asm:9403 {@code MoveFlyGreenPTroopa}
 * （分派表见 asm:9101-9103 {@code EnemyMovementSubs}）。
 *
 * <h2>三种变体的差别</h2>
 * <ul>
 *   <li>{@link Kind#GREEN_JUMP}：地面爬行 + 每次落地重新弹起。重力照 asm:9388
 *       {@code MoveJ_EnemyVertically: ldy #$1c}（28/256 px/帧²，限速 3），
 *       落地时的弹起初速照 asm:12668 {@code EnemyJump: lda #$fd / sta Enemy_Y_Speed}
 *       （−3 px/帧）。</li>
 *   <li>{@link Kind#RED_FLY}：<b>不横向移动</b>，只在中心上下摆。
 *       中心位置照 asm:8218-8223 {@code InitRedPTroopa}：纵向 &lt; {@code $80}
 *       则中心 = 原位置 + 48px，否则 − 32px。加速照 asm:7621-7627
 *       {@code MoveRedPTroopa}：下向力 {@code $03}、上向力 {@code $06}、限速 {@code $02}，
 *       所以「向上」时净加速度是 3/256 向上，和向下时对称。</li>
 *   <li>{@link Kind#GREEN_FLY}：横向按 asm:9421 {@code XMoveCntr_GreenPTroopa}
 *       的计数器左右往返（次级上限 {@code $13}、每 4 帧走一步，两个来回才反向，
 *       即 152 帧一侧）；纵向每 4 帧移 1px，方向照 asm:9408-9417 由
 *       {@code FrameCounter} 的 d6 位决定。</li>
 * </ul>
 *
 * <h2>为什么不并进 {@link Koopa}</h2>
 * 龟类共用的那套「缩壳 / 踢壳 / 壳滑行」飞龟<b>完全没有</b>：踩飞龟只是把翅膀打掉、
 * 变成一个普通的行走龟（asm:11521 附近 {@code EnemyStomped} 的降级分支）。这里用
 * {@link #stomp} 把实例替换成 {@link Koopa}，而不是在 {@link Koopa} 里再加一个
 * 「我有翅膀」的开关——状态机差别比绿/红/铁头大得多。
 *
 * <p><b>两处历史疑问均已定调（见 {@link #stomp}）</b>：①落地后<b>不会</b>原地复活翅膀——
 * 原版只有 asm:11482-11500 {@code ChkForDemoteKoopa} 单向降级，无回改路径；②踩踏音效
 * 用 {@code Sfx_EnemyStomp}（asm:11444，对所有可踩敌人统一发），不是 {@code Sfx_Kick}。
 *
 * <p>地形不存字段：{@link #step(World)} 每帧都拿得到 {@code w.tileMap}，
 * 存一份引用只会多一条「map 和 World 不同步」的隐患。
 */
public final class Paratroopa implements Enemy {

    /** 碰撞盒宽（像素），与 {@link Koopa#BOX_W} 一致。 */
    public static final int BOX_W = 16;
    /** 碰撞盒高（像素）。飞龟是站姿龟的高度。 */
    public static final int BOX_H = 24;

    /** 变体。 */
    public enum Kind {
        /** 跳绿龟 {@code $0e}：地面爬行，每次落地弹起。 */
        GREEN_JUMP,
        /** 红飞龟 {@code $0f}：原地上下摆。 */
        RED_FLY,
        /** 飞绿龟 {@code $10}：左右往返 + 上下小幅摇摆。 */
        GREEN_FLY
    }

    /** 跳绿龟的重力增量：asm:9388 {@code ldy #$1c}，28/256 px/帧²。 */
    /**
     * 踩掉翅膀的降级分控制码，照 asm:11493 {@code lda #$03} → 400 分。
     *
     * <p>注意这是**降级**分，与踩 Goomba/Koopa 走的 {@code HandleStompedShellE} 连踩分不是一回事：
     * 飞龟在 {@code ChkForDemoteKoopa}（asm:11482）里走的是另一条分支，不进连踩计数。
     */
    private static final int DEMOTED_KOOPA_POINTS_CTRL = 0x03;

    private static final int JUMP_GRAVITY = 0x1c;
    /** 跳绿龟/飞龟的垂直限速：asm:9389 {@code lda #$03}。 */
    private static final int JUMP_MAX_SPEED = 3;
    /** 落地弹起初速：asm:12668 {@code lda #$fd} = −3 px/帧。 */
    private static final int JUMP_BOUNCE = -3;

    /** 红飞龟向下力：asm:7624 {@code lda #$03}。 */
    private static final int RED_PT_DOWN_FORCE = 3;
    /** 红飞龟向上力：asm:7626 {@code lda #$06}（是下向力的两倍，故净加速度同量反向）。 */
    private static final int RED_PT_UP_FORCE = 6;
    /** 红飞龟垂直限速：asm:7628 {@code lda #$02}。 */
    private static final int RED_PT_MAX_SPEED = 2;
    /** 红飞龟中心位置下移量：asm:8210 {@code ldy #$30}。 */
    private static final int RED_PT_CENTER_DOWN = 48;
    /** 红飞龟中心位置上移量：asm:8215 {@code ldy #$e0}（= −32）。 */
    private static final int RED_PT_CENTER_UP = -32;

    /** 飞绿龟次级计数器上限：asm:9422 {@code lda #$13}。 */
    private static final int GREEN_FLY_CYCLES = 0x13;
    /** 飞绿龟计数器每 4 帧走一步：asm:9430 {@code and #%00000011}。 */
    private static final int GREEN_FLY_STEP = 4;
    /** 一侧持续时间（帧）= 19 步 × 4 帧 × 2 个来回。 */
    private static final int GREEN_FLY_LEG = GREEN_FLY_CYCLES * GREEN_FLY_STEP * 2;

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;
    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;
    /** 水平速度，单位 16 单位/帧。 */
    private int vx;
    /** 垂直速度，8.8 定点。 */
    private int vy8;

    private final Kind kind;

    /** 红飞龟的摆动中心（像素）。只有 {@link Kind#RED_FLY} 有意义，其余变体恒 0。 */
    private final int centerPy;
    /** 红飞龟当前是否在「向下」相位。 */
    private boolean redGoingDown = true;

    /** 飞绿龟的横向换向计时（帧）。 */
    private int greenFlyTimer;

    private boolean alive = true;

    /**
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素（碰撞盒左上角）
     * @param kind   变体
     */
    public Paratroopa(int worldX, int pixelY, Kind kind) {
        this.x = worldX;
        this.y8 = pixelY << 8;
        this.kind = kind;
        this.vx = Tuning.ENEMY_WALK_SPEED;
        if (kind == Kind.RED_FLY) {
            // asm:8210-8215：纵向坐标 < $80 时中心在下 48px，否则在上 32px。
            this.centerPy = pixelY < 0x80 ? pixelY + RED_PT_CENTER_DOWN
                                         : pixelY + RED_PT_CENTER_UP;
            this.vx = 0;              // ProcMoveRedPTroopa 不调 MoveEnemyHorizontally
        } else {
            this.centerPy = 0;
        }
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return 0; }
    @Override public boolean alive() { return alive; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }
    @Override public boolean stompable() { return alive; }

    /** 对象号按变体返回，照 asm:608-610 {@code GreenParatroopaJump/RedParatroopa/GreenParatroopaFly}。 */
    @Override public int id() {
        switch (kind) {
            case GREEN_JUMP: return EnemySpawner.GREEN_PARATROOPA_JUMP;
            case RED_FLY:    return EnemySpawner.RED_PARATROOPA;
            default:         return EnemySpawner.GREEN_PARATROOPA_FLY;
        }
    }

    /** 掉头。红飞龟 {@code vx} 恒 0（只上下摆），取反仍为 0。 */
    @Override public void turnAround() { vx = -vx; }

    /** 变体。 */
    public Kind kind() { return kind; }

    @Override
    public void stomp(World w) {
        if (!alive) {
            return;
        }
        // asm:11444-11445：踩任何敌人统一发 Sfx_EnemyStomp。此前只有 Goomba/Koopa 发了，
        // 飞龟漏掉 → 踩上去没声音。
        w.emit(World.Event.Type.SOUND, "stomp");

        // 踩飞龟 = 打掉翅膀，落成一只同色行走龟，照 asm:11482-11500 ChkForDemoteKoopa：
        //   and #%00000001 把 ID $09/$0e/$0f/$10 降级成 $00/$01（绿/红龟）；
        //   sty Enemy_State,x 把状态归零 → 落成的是「正常行走龟」，不是缩壳；
        //   400 分（asm:11493 lda #$03）；
        //   jsr EnemyFacePlayer 让它转身面对玩家，速度取 DemotedKoopaXSpdData（asm:11291 $08/$f8）。
        //
        // ⚠ 原版**没有**「落地后重长翅膀」这回事：翅膀被打掉就是永久降级，
        //   $0e/$0f/$10 三个 ID 之后不会再出现。这条注释专为堵住「它会不会长回来」的反复猜测。
        Koopa.Kind asKoopa = kind == Kind.RED_FLY ? Koopa.Kind.RED : Koopa.Kind.GREEN;
        Koopa landed = new Koopa(x, Fixed.px(y()), asKoopa);
        // EnemyFacePlayer：玩家在左边 → 朝右走（$08），玩家在右边 → 朝左走（$f8）。
        // Koopa 构造默认朝左，只有「玩家在左」那一种要翻过来。
        if (Fixed.px(w.player.x) < Fixed.px(x)) {
            landed.turnAround();
        }
        alive = false;
        w.makeFloateyNum(DEMOTED_KOOPA_POINTS_CTRL, Fixed.px(x), Fixed.px(y()));
        w.replaceEnemy(this, landed);
    }

    @Override
    public void kill(World w) {
        alive = false;
    }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        switch (kind) {
            case GREEN_JUMP -> stepJump(w);
            case RED_FLY -> stepRedFly();
            case GREEN_FLY -> stepGreenFly(w);
        }
    }

    // ---- 跳绿龟：asm:9372 MoveJumpingEnemy ----

    private void stepJump(World w) {
        // MoveJ_EnemyVertically：先施加重力，再移动横向（asm:9373-9374 的调用顺序）。
        vy8 += JUMP_GRAVITY;
        int cap = JUMP_MAX_SPEED << 8;
        if (vy8 > cap) {
            vy8 = cap;
        } else if (vy8 < -cap) {
            vy8 = -cap;
        }
        y8 += vy8;

        int footPy = Fixed.px(y()) + BOX_H;
        if (vy8 > 0 && solidAt(w.tileMap, Fixed.px(x) + BOX_W / 2, footPy)) {
            // 落地：贴到地面，然后照 asm:12668 重新弹起。
            int surfaceRow = rowOf(footPy);
            int surfacePy = Tuning.STATUS_BAR_HEIGHT + surfaceRow * 16;
            y8 = (surfacePy - BOX_H) << 8;
            vy8 = JUMP_BOUNCE << 8;
        }

        moveHorizontally(w);
    }

    // ---- 红飞龟：asm:9378 ProcMoveRedPTroopa ----

    private void stepRedFly() {
        int py = Fixed.px(y());
        // asm:9384-9396：先比中心，再决定这一帧的加速度方向。
        redGoingDown = py < centerPy;
        if (redGoingDown) {
            vy8 += RED_PT_DOWN_FORCE;          // 下向：只加下向力
        } else {
            vy8 += RED_PT_DOWN_FORCE - RED_PT_UP_FORCE;  // 上向：净 −3
        }
        int cap = RED_PT_MAX_SPEED << 8;
        if (vy8 > cap) {
            vy8 = cap;
        } else if (vy8 < -cap) {
            vy8 = -cap;
        }
        y8 += vy8;
    }

    // ---- 飞绿龟：asm:9403 MoveFlyGreenPTroopa ----

    private void stepGreenFly(World w) {
        // 横向：asm:9421 XMoveCntr_GreenPTroopa 的计数器，两个来回（152 帧）才反向。
        greenFlyTimer++;
        if (greenFlyTimer >= GREEN_FLY_LEG) {
            greenFlyTimer = 0;
            vx = -vx;
        }
        moveHorizontally(w);

        // 纵向：asm:9408-9417，每 4 帧移 1px，方向由 FrameCounter 的 d6 位决定。
        if ((w.frame() & 0x03) == 0) {
            y8 += ((w.frame() & 0x40) != 0 ? 1 : -1) << 8;
        }
    }

    /** 横向移动 + 撞墙反向（照 {@code MoveObjectHorizontally} 的边界行为）。 */
    private void moveHorizontally(World w) {
        if (vx == 0) {
            return;
        }
        x += vx;
        int px = Fixed.px(x);
        int midPy = Fixed.px(y()) + BOX_H / 2;
        int leadPx = vx < 0 ? px : px + BOX_W - 1;
        if (solidAt(w.tileMap, leadPx, midPy)) {
            vx = -vx;
            x += vx * 2;              // 退回一帧的距离
        }
    }

    // ---- 瓦片查询（参数一律为像素） ----

    private static boolean solidAt(TileMap map, int pixelX, int pixelY) {
        int col = pixelX >> 4;
        int row = rowOf(pixelY);
        if (row < 0 || col < 0) {
            return false;
        }
        return map.collisionAt(col, row) != TileMap.Collision.PASSABLE;
    }

    private static int rowOf(int pixelY) {
        return (pixelY - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }
}
