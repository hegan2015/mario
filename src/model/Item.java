package model;

/**
 * 顶块弹出的道具实体，照 smbdis.asm:7162 {@code PowerUpObjHandler} 与 asm:7126 {@code SetupPowerUp}。
 *
 * <p><b>生命周期两段</b>：
 * <ol>
 *   <li><b>上升段</b>（{@link #state} 为 1..{@link #RISE_DONE}）：从块内向上钻出。
 *       每帧 {@code state++}，但只有 {@code FrameCounter & 3 == 0} 那一帧才真减 1 像素
 *       （asm:7167-7171 {@code lda FrameCounter / and #$03 / bne / dec Enemy_Y_Position}），
 *       所以整段上升是「17 帧内升 4~5 像素」的慢速钻出。</li>
 *   <li><b>移动段</b>（{@link #state} 的 d7 置位，值 {@link #STATE_MOVING}）：
 *       asm:7172-7176 写 {@code Enemy_X_Speed = $10}（= 1 像素/帧）、{@code MovingDir = 1}（向右）。
 *       之后按类型分流（asm:7162-7186 {@code PowerUpObjHandler}）。</li>
 * </ol>
 *
 * <p><b>四种类型的移动差异</b>（asm:7177-7186，这是原版的真实分支，不是简化）：
 * <ul>
 *   <li>蘑菇 / 1-up：{@code MoveNormalEnemy} + {@code EnemyToBGCollisionDet} —— 水平匀速走、
 *       受重力、撞墙反向、踩地停住。</li>
 *   <li>星星：{@code MoveJumpingEnemy} + {@code EnemyJump} —— 受重力并不断弹跳。</li>
 *   <li><b>火花（火之花）完全不动</b>：asm:7184 的 {@code cmp #$02 / bne RunPUSubs}，
 *       类型 1 既不进蘑菇分支也不进星星分支，只做绘制与碰撞判定。这是原版行为，
 *       不是漏实现。</li>
 * </ul>
 *
 * <p><b>主计时控制非 0 时所有道具停摆</b>（asm:7171 {@code lda TimerControl / bne RunPUSubs}），
 * 与玩家受伤闪烁/死亡冻结保持同步。
 */
public final class Item {

    /** 道具种类，编号即原版 {@code PowerUpType}（$39）的取值。 */
    public enum Type {
        /** $00 蘑菇：小马里奥吃了变大。 */
        MUSHROOM(0x00),
        /** $01 火之花：超级马里奥吃了变火球马里奥。火花本身不移动。 */
        FIRE_FLOWER(0x01),
        /** $02 星星：短暂无敌。 */
        STAR(0x02),
        /** $03 1-up 蘑菇：加一条命。 */
        ONE_UP(0x03);

        /** 原版 {@code PowerUpType} 的数值。 */
        public final int code;

        Type(int code) {
            this.code = code;
        }

        /** 按原版数值取类型；越界返回 {@code null}。 */
        public static Type ofCode(int code) {
            for (Type t : values()) {
                if (t.code == code) {
                    return t;
                }
            }
            return null;
        }
    }

    /** 道具判定框边长（像素）。原版 {@code Enemy_BoundBoxCtrl = $03}，即 16×16。 */
    public static final int SIZE = 16;

    /** 上升段结束的 state 阈值，asm:7173 {@code cmp #$11}。 */
    public static final int RISE_DONE = 0x11;

    /** 移动段的 state 取值（d7 置位），asm:7175 {@code lda #%10000000}。 */
    public static final int STATE_MOVING = 0x80;

    /** 水平速度 1 像素/帧，asm:7172 {@code lda #$10 / sta Enemy_X_Speed}（1/16 像素为单位）。 */
    public static final int WALK_SPEED = 1;

    /** 星星每次落地后的弹跳初速，照 asm:10090 {@code EnemyJump} 写入的 {@code -4}。 */
    public static final int STAR_BOUNCE_VY = -4;

    /** 重力：每帧落下力。取与原版敌人一致的下落力（{@code MoveNormalEnemy} 里的 $28）。 */
    public static final int GRAVITY = 0x28;

    /** 终端下落速度。 */
    public static final int MAX_FALL = 4;

    /** 种类。 */
    public final Type type;

    /** 世界坐标（定点，1/16 像素），指判定框左上角。 */
    public int x;
    public int y;

    /** 竖直速度（像素/帧）。 */
    public int vy;

    /** 水平朝向：1 = 右，-1 = 左。asm:7176 {@code sta Enemy_MovingDir}。 */
    public int movingDir = 1;

    /** 原版 {@code Enemy_State}：上升段 1..$11，移动段 $80 起（d7 置位）。 */
    public int state = 1;

    /** 已消亡（被吃掉或掉出屏幕）。 */
    public boolean dead;

    private Item(Type type, int x, int y) {
        this.type = type;
        this.x = x;
        this.y = y;
    }

    /**
     * 由被顶的块生成一件道具，照 asm:7126 {@code SetupPowerUp}。
     *
     * <p>位置：{@code Enemy_X_Position = Block_X_Position}、
     * {@code Enemy_Y_Position = Block_Y_Position - 8}（asm:7136-7141）。
     * 少减的那 8 像素让道具初始半埋在块里，靠上升段钻出来。
     *
     * <p><b>坐标空间</b>：与 {@link Player}、{@link TileMap} 同一个逻辑空间——
     * 世界 y=0 是屏幕顶端，状态栏占 0..{@link Tuning#STATUS_BAR_HEIGHT}，
     * 瓦片第 r 行占 {@code [32+16r, 32+16r+16)}。调用方传的 {@code blockY}
     * 因此必须是<b>绝对像素</b>（块顶 = {@code 32 + 行号 × 16}），
     * 不是「行号 × 16」。
     *
     * @param type    道具种类
     * @param blockX  被顶块的左上角 x（像素）
     * @param blockY  被顶块的左上角 y（像素，逻辑空间）
     */
    public static Item spawnedFromBlock(Type type, int blockX, int blockY) {
        return new Item(type, blockX * Fixed.PIXEL, (blockY - 8) * Fixed.PIXEL);
    }

    /** 是否处于上升段（尚未开始横向移动）。 */
    public boolean isRising() {
        return (state & STATE_MOVING) == 0;
    }

    /** 是否已进入移动段（asm:7168 {@code asl / bcc GrowThePowerUp} 的 d7 判定）。 */
    public boolean isMoving() {
        return (state & STATE_MOVING) != 0;
    }

    /** 判定框左上角像素坐标。 */
    public int leftPx() {
        return Fixed.px(x);
    }

    /** 判定框左上角像素坐标。 */
    public int topPx() {
        return Fixed.px(y);
    }

    /** 判定框右沿像素（不含）。 */
    public int rightPx() {
        return leftPx() + SIZE;
    }

    /** 判定框下沿像素（不含）。 */
    public int bottomPx() {
        return topPx() + SIZE;
    }

    /** 与一个矩形是否相交（半开区间）。 */
    public boolean overlaps(int otherLeft, int otherTop, int otherRight, int otherBottom) {
        return rightPx() > otherLeft && leftPx() < otherRight
                && bottomPx() > otherTop && topPx() < otherBottom;
    }

    /**
     * 推进一帧，照 asm:7162 {@code PowerUpObjHandler}。
     *
     * @param frameCounter 世界帧计数（上升段靠它的低 2 位门控）
     * @param timerControl 主计时控制，非 0 时道具整体停摆（asm:7171）
     * @param map          瓦片地图，用于移动段的碰撞
     */
    public void step(int frameCounter, int timerControl, TileMap map) {
        if (dead) {
            return;
        }
        if (isRising()) {
            stepRising(frameCounter);
            return;
        }
        // asm:7171：主计时控制非 0 → 直接跳到 RunPUSubs，不做移动
        if (timerControl != 0) {
            return;
        }
        switch (type) {
            case MUSHROOM, ONE_UP -> stepWalking(map);
            case STAR -> stepJumping(map);
            // asm:7184：火之花走到这里就什么都不做，只留给绘制与碰撞
            case FIRE_FLOWER -> {
            }
        }
    }

    /** 上升段，照 asm:7167-7176 {@code GrowThePowerUp} 前半。 */
    private void stepRising(int frameCounter) {
        if ((frameCounter & 3) == 0) {
            y -= Fixed.PIXEL;                                   // asm:7170 dec Enemy_Y_Position
            int grown = state;                                   // asm:7171-7172（比较的是自增前的值）
            state = grown + 1;
            if (grown >= RISE_DONE) {
                state = STATE_MOVING;                            // asm:7175
                movingDir = 1;                                   // asm:7176 rol 后置 1 = 向右
            }
        } else {
            // 非门控帧只推进 state，不移动，asm:7171 inc Enemy_State
            state = state + 1;
            if (state > RISE_DONE) {
                state = STATE_MOVING;
                movingDir = 1;
            }
        }
    }

    /**
     * 蘑菇 / 1-up 的移动，照 asm:7186 {@code ShroomM} → {@code MoveNormalEnemy}。
     *
     * <p>水平匀速 1 像素/帧，撞墙反向；竖直受重力，踩到地面停住。
     */
    private void stepWalking(TileMap map) {
        // 水平
        int nx = x + movingDir * (WALK_SPEED * Fixed.PIXEL);
        int dirLeft = movingDir > 0 ? Fixed.px(nx) + SIZE - 1 : Fixed.px(nx);
        int dirTy = rowOf(Fixed.px(y));
        int dirTx = dirLeft / 16;
        if (isSolid(map, dirTx, dirTy) || isSolid(map, dirTx, dirTy + 1)) {
            movingDir = -movingDir;                              // 撞墙掉头
        } else {
            x = nx;
        }
        // 竖直：重力 + 落地夹停
        vy = Math.min(vy + 1, MAX_FALL);
        int ny = y + vy * Fixed.PIXEL;
        int bottomTy = rowOf(Fixed.px(ny) + SIZE - 1);
        if (isSolid(map, Fixed.px(x) / 16, bottomTy) || isSolid(map, (Fixed.px(x) + SIZE - 1) / 16, bottomTy)) {
            // 对齐到地面：块顶 = rowTop(bottomTy)
            y = (rowTop(bottomTy) - SIZE) * Fixed.PIXEL;
            vy = 0;
        } else {
            y = ny;
        }
    }

    /**
     * 星星的移动，照 asm:7183 {@code MoveJumpingEnemy} + {@code EnemyJump}。
     *
     * <p>与蘑菇同样水平移动，但落地时改为向上弹 {@link #STAR_BOUNCE_VY} 而不是停住。
     */
    private void stepJumping(TileMap map) {
        int nx = x + movingDir * (WALK_SPEED * Fixed.PIXEL);
        int dirLeft = movingDir > 0 ? Fixed.px(nx) + SIZE - 1 : Fixed.px(nx);
        int dirTy = rowOf(Fixed.px(y));
        int dirTx = dirLeft / 16;
        if (isSolid(map, dirTx, dirTy) || isSolid(map, dirTx, dirTy + 1)) {
            movingDir = -movingDir;
        } else {
            x = nx;
        }
        vy = Math.min(vy + 1, MAX_FALL);
        int ny = y + vy * Fixed.PIXEL;
        int bottomTy = rowOf(Fixed.px(ny) + SIZE - 1);
        if (isSolid(map, Fixed.px(x) / 16, bottomTy) || isSolid(map, (Fixed.px(x) + SIZE - 1) / 16, bottomTy)) {
            y = (rowTop(bottomTy) - SIZE) * Fixed.PIXEL;
            vy = STAR_BOUNCE_VY;                                 // asm:10090 弹起
        } else {
            y = ny;
        }
    }

    /**
     * 逻辑像素 y → 瓦片行号。状态栏不计入地块（{@link Tuning#STATUS_BAR_HEIGHT}），
     * 与 {@link Player} 的块缓冲换算口径一致。
     */
    private static int rowOf(int py) {
        return (py - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }

    /** 瓦片行号 → 该行顶边的逻辑像素 y。{@link #rowOf} 的逆运算。 */
    private static int rowTop(int row) {
        return (row << 4) + Tuning.STATUS_BAR_HEIGHT;
    }

    /**
     * 该格是否挡得住道具（蘑菇 / 火之花 / 星星 / 1-up 的落地与撞墙）。
     *
     * <p>必须把 {@link TileMap.Collision#BREAKABLE} 也算进去：砖块挡得住道具是常识，
     * 而且地下关的地面与平台本身就是砖（metatile $52），只认 SOLID 的话，
     * 1-2 里顶出来的蘑菇会直接穿过地面掉出屏幕。
     */
    private static boolean isSolid(TileMap map, int tx, int ty) {
        if (tx < 0 || tx >= map.width() || ty < 0 || ty >= map.height()) {
            return false;
        }
        TileMap.Collision c = map.collisionAt(tx, ty);
        return c == TileMap.Collision.SOLID || c == TileMap.Collision.BREAKABLE;
    }
}
