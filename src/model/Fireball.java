package model;

/**
 * 火球（需求 F-09，asm:6274-6410 {@code ProcFireball_Bubble} / {@code FireballObjCore}）。
 *
 * <p><b>数值全部来自反汇编</b>，逐条标注行号，没有一处是猜的：
 * <ul>
 *   <li>横向初速 {@code FireballXSpdData}（asm:6324）= {@code $40, $c0}，
 *       即右 {@code +4px/帧}、左 {@code -4px/帧}（{@code MoveObjectHorizontally} 的高半字节即整数像素）；</li>
 *   <li>纵向初速 {@code $04}（asm:6340）＝向下 4px/帧；</li>
 *   <li>重力 {@code $50}/256 像素每帧²、限速 {@code $03}（asm:6361-6364）；</li>
 *   <li>反弹速度 {@code $fd}＝向上 3px/帧（asm:12747）；</li>
 *   <li>爆炸状态 {@code $80}（asm:12753）；</li>
 *   <li>判定盒 {@code BoundBoxCtrl = $07}（asm:6344）→ 表项 {@code $06,$04,$0a,$08}
 *       （asm:12777）：左偏 4、上偏 6、宽 10、高 8。</li>
 * </ul>
 *
 * <p><b>为什么自己算定点而不复用 Item 的整数 vy</b>：火球的反弹、爆炸时机都对
 * 「一帧里位移了几分之一像素」敏感——初速 4px/帧 + 重力 0.3125px/帧² 是原版手感的核心，
 * 取整成整数像素会让第一次落地的时间点差好几帧。所以速度和重力都按 1/16 像素记。
 */
public final class Fireball {

    /** 未激活（asm:6288 {@code Fireball_State} = 0）。 */
    public static final int STATE_INACTIVE = 0;

    /** 飞行中（asm:6345 {@code dec Fireball_State,x} 之后的常态值）。 */
    public static final int STATE_ACTIVE = 1;

    /** 刚投出、还没落到玩家手上那一帧（asm:6298 {@code $02}）。 */
    public static final int STATE_SPAWN = 2;

    /** 爆炸态：d7 置位（asm:12753 {@code lda #$80}）。 */
    public static final int STATE_EXPLODE = 0x80;

    /** 横向初速表（asm:6324 {@code FireballXSpdData}）：向右 $40。 */
    public static final int X_SPEED_RIGHT = 0x40;

    private static final int X_SPEED_LEFT = -0x40;

    /** 纵向初速（asm:6340 {@code lda #$04}）。 */
    private static final int VY_INIT = 4 * Fixed.PIXEL;

    /** 向下重力（asm:6361 {@code lda #$50}）：每帧 0x50/256 = 5/16 像素。 */
    private static final int GRAVITY = 5;

    /** 纵向限速（asm:6363 {@code lda #$03}）：3px/帧。 */
    private static final int VY_MAX = 3 * Fixed.PIXEL;

    /** 反弹初速（asm:12747 {@code lda #$fd}）：向上 3px/帧。 */
    private static final int VY_BOUNCE = -3 * Fixed.PIXEL;

    /** 判定盒：左偏 / 上偏 / 宽 / 高（asm:12777 {@code $06,$04,$0a,$08} 的后三项 + 左上偏移）。 */
    public static final int BOX_LEFT = 4;

    public static final int BOX_TOP = 6;

    public static final int BOX_W = 10;

    public static final int BOX_H = 8;

    /**
     * 爆炸总帧数：原版从 {@code $80} 起每 2 帧换一帧画面，到 {@code $86} 时
     * {@code (state >> 1) & 7 == 3} 即熄灭，也就是 {@code $80..$85} 共 6 帧
     * （asm:14262-14270 {@code DrawExplosion_Fireball}）。
     */
    public static final int EXPLODE_FRAMES = 6;

    /**
     * 火球精灵边长：原版火球是<b>单个 8×8 精灵</b>，{@code Fireball_Y_Position}
     * 是它的顶边，所以底边就是 {@code y+8}。
     */
    public static final int SPRITE_H = 8;

    /**
     * 低于这个纵坐标就跳过背景碰撞检测（asm:12728-12730
     * {@code lda Fireball_Y_Position,x / cmp #$18 / bcc ClearBounceFlag}）。
     *
     * <p>原版理由是「火球在状态栏那片区域里」不该和背景碰撞；副作用是这一帧
     * 会把 {@code FireballBouncingFlag} 清掉。
     */
    public static final int BG_CHECK_MIN_Y = 0x18;

    /** 状态：0 未激活 / 1 飞行 / 2 待生成。 */
    public int state = STATE_INACTIVE;

    /** 世界坐标（1/16 像素定点）。 */
    public int x;

    public int y;

    /** 速度：1/16 像素每帧。 */
    public int vx;

    public int vy;

    /** 是否已经反弹过一次（asm:12744 {@code FireballBouncingFlag}）。 */
    public boolean bounced;

    /** 爆炸动画已过的帧数。 */
    public int explodeTimer;

    /** 未激活的火球，供 {@link World} 预分配两个槽位。 */
    public Fireball() {}

    /** 是否还占着一个同屏名额（飞行中或爆炸中都算，asm:6290 判的是 state != 0）。 */
    public boolean active() {
        return state != STATE_INACTIVE;
    }

    /** 是否在爆炸状态。 */
    public boolean exploding() {
        return (state & 0x80) != 0;
    }

    /** 左边界（世界像素）。 */
    public int boxLeft() {
        return Fixed.px(x) + BOX_LEFT;
    }

    /** 上边界（世界像素）。 */
    public int boxTop() {
        return Fixed.px(y) + BOX_TOP;
    }

    /** 右边界（世界像素）。 */
    public int boxRight() {
        return boxLeft() + BOX_W;
    }

    /** 下边界（世界像素）。 */
    public int boxBottom() {
        return boxTop() + BOX_H;
    }

    /**
     * 按玩家位置和朝向点火（asm:6330-6346 的 {@code Fireball_State == 2} 分支）。
     *
     * @param facingDir 原版 {@code PlayerFacingDir}：1 右 / 2 左
     */
    public void spawnFrom(Player p, int facingDir) {
        x = p.x + 4 * Fixed.PIXEL;          // asm:6331 adc #$04
        y = p.y;
        vx = facingDir == 2 ? X_SPEED_LEFT : X_SPEED_RIGHT;
        vy = VY_INIT;
        bounced = false;
        explodeTimer = 0;
        // 原版这里写的是 state = $02（asm:6298），不是 1：FireballObjCore 先
        // {ldy Fireball_State / beq NoFBall / dey / beq RunFB}——state=2 时 dey 得 1，
        // 两个 beq 都不跳，于是走定位分支把 state 减到 1 就结束，<b>投出当帧不移动</b>。
        // 直接在 World 里写完位置再置 1，会让火球比原版多走一帧物理。
        state = STATE_SPAWN;
    }

    /**
     * 一帧推进（asm:6348-6374 {@code RunFB}）：重力 → 平移 → 背景碰撞 → 越界擦除。
     *
     * @param map  当前瓦片图，用于落地反弹判定
     * @param left 屏幕左边界（世界像素），用于越界擦除
     */
    public void step(TileMap map, int left) {
        if (!active()) {
            return;
        }
        if (state == STATE_SPAWN) {
            // asm:6334-6355：投出后的第一帧只把 state 减到 1（位置已在 spawnFrom 里定好）
            state = STATE_ACTIVE;
            return;
        }
        if (exploding()) {
            explodeTimer++;
            if (explodeTimer >= EXPLODE_FRAMES) {
                state = STATE_INACTIVE;
            }
            return;
        }
        // 重力（asm:7705 ImposeGravity 的向下分支）：加到速度上限为止
        vy = Math.min(vy + GRAVITY, VY_MAX);
        x += vx;
        y += vy;
        backgroundCollision(map);
        if (offScreen(left)) {
            state = STATE_INACTIVE;
        }
    }

    /**
     * 落地反弹或爆炸（asm:12727 {@code FireballBGCollision}）。
     *
     * <p>判定顺序不能换：先看脚下有没有实心块，没有就把反弹标志清掉；
     * 有块时——<b>正在上升</b>就已经碰地（说明是第二段弧顶撞地）、或<b>已经反弹过</b>，
     * 都转为爆炸；否则给一次向上的反弹速度并把 y 对齐到 8 像素格
     * （asm:12750 {@code and #$f8}）。
     *
     * <p><b>行号必须减状态栏高度</b>：{@code TileMap} 的第 0 行是世界 y=32
     * （见 {@link Tuning#STATUS_BAR_HEIGHT}）。直接 {@code y / 16} 会把行号往上
     * 多读两行，1-1 里第 11/12 行就是地面——火球会在出生帧就以为踩到了地。
     *
     * <h2>为什么没有「横向撞墙」这一段</h2>
     * 原版对火球<b>只做底部检测</b>：{@code RunFB} 里 {@code MoveObjectHorizontally}
     * 是纯位移、不带任何碰撞查询（asm:6368），而 {@code Fireball_X_Speed} 在整份
     * 反汇编中<b>只被写过一次</b>（asm:6350 投掷时设初速），之后从不反转。
     * 火球撞墙的实际表现是「水平穿进实心块 → 底边那一格变成实心 → 被这段底部
     * 判定接住」，于是按 asm:12737-12738 爆炸（已在反弹中／正在上升）。
     * 所以需求 F-09 写的「与墙壁反弹」并不存在独立的反弹逻辑，别照字面再补一段。
     */
    private void backgroundCollision(TileMap map) {
        int py = Fixed.px(y);
        // asm:12728-12730：纵坐标落在状态栏区域时整段跳过，顺手把反弹标志清掉。
        if (py < BG_CHECK_MIN_Y) {
            bounced = false;
            return;
        }
        // 检测点取<b>精灵底边</b> y+8（asm:13038 {@code BlockBuffer_Y_Adder+$1a = $08}）。
        // 不能用 boxBottom()：火球精灵是 8×8，判定盒却是 y+6 起、高 8（到 y+14），
        // 用盒底会晚 5px 才认地，视觉上火球浮在方块上方就弹起来了。
        int bottomRow = (py + SPRITE_H - Tuning.STATUS_BAR_HEIGHT) / Tuning.TILE;
        int leftCol = boxLeft() / Tuning.TILE;
        int rightCol = (boxRight() - 1) / Tuning.TILE;
        boolean solidBelow = false;
        for (int c = leftCol; c <= rightCol; c++) {
            if (isSolid(map.collisionAt(c, bottomRow))) {
                solidBelow = true;
                break;
            }
        }
        if (!solidBelow) {
            bounced = false;
            return;
        }
        if (vy < 0 || bounced) {
            explode();
            return;
        }
        vy = VY_BOUNCE;
        bounced = true;
        y = (y / (8 * Fixed.PIXEL)) * 8 * Fixed.PIXEL;   // asm:12750 and #$f8
    }

    /** 转爆炸态并播碰撞音（asm:12752-12757 {@code InitFireballExplode}）。 */
    public void explode() {
        state = STATE_EXPLODE;
        explodeTimer = 0;
    }

    /**
     * 该格对火球算不算「脚下有地」。
     *
     * <p>原版先 {@code BlockBufferChk_FBall} 取块号，再 {@code ChkForNonSolids}
     * 把云、水、背景这类非实心 metatile 排除掉（asm:12731-12734）。对应到这里：
     * {@code SOLID} 与 {@code BREAKABLE}（砖块）都算实心，砖块被火球撞上是反弹而不是穿过。
     * {@code ONEWAY} 不算——原版单向平台不在火球的地面判定里。
     */
    private static boolean isSolid(TileMap.Collision c) {
        return c == TileMap.Collision.SOLID || c == TileMap.Collision.BREAKABLE;
    }

    /**
     * 飞出屏幕即消失（asm:6370 {@code FBall_OffscreenBits and #%11001100}）。
     *
     * <p>原版掩掉的是「上/左/右」三向越界位；上下左右任一方向出屏都该消失——
     * 往下掉进坑里的火球留着只会在看不见的地方继续判定。
     */
    private boolean offScreen(int left) {
        return boxRight() < left
                || boxLeft() > left + 256
                || boxBottom() < 0
                || boxTop() > 240;
    }
}