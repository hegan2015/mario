package model;

/**
 * 绿龟（Green Koopa Troopa）。原版对象号 {@code $00}（{@link EnemySpawner#GREEN_KOOPA}）。
 *
 * <p>三态：<b>行走</b> → 被踩<b>缩壳</b> → 再踩/侧撞<b>滑行壳</b>。滑行速度取
 * smbdis.asm:11292 {@code DemotedKoopaXSpdData: dc.b $08, $f8}，即 ±0.5 px/帧。
 * 行走与重力参数与 {@link Goomba} 相同（同走 {@code MoveNormalEnemy}）。
 *
 * <p><b>未实现</b>：红龟的「走到边缘转身」（需要 {@code Enemy_ID} 区分红/绿，
 * 且依赖瓦片前瞻判定，待 ROM 实机核对）；飞龟（Paratroopa）的跳跃行为。
 */
public final class Koopa implements Enemy {

    /** 行走态碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 行走态碰撞盒高（像素）。龟比 Goomba 高，站姿 24px。 */
    public static final int BOX_H = 24;
    /** 缩壳后的碰撞盒高（像素）。 */
    public static final int SHELL_H = 16;

    /** 状态机。 */
    public enum State {
        /** 正常行走。 */
        WALKING,
        /** 静止的壳。 */
        SHELL,
        /** 被踢出的滑行壳。 */
        SLIDING
    }

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;
    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;
    /** 水平速度，单位 16 单位/帧。 */
    private int vx;
    /** 垂直速度，8.8 定点。 */
    private int vy8;

    private State state = State.WALKING;
    private boolean alive = true;

    /**
     * @param worldX 出生世界坐标 x，单位 16 单位/像素
     * @param pixelY 出生世界坐标 y，单位像素（指碰撞盒左上角）
     */
    public Koopa(int worldX, int pixelY) {
        this.x = worldX;
        this.y8 = pixelY << 8;
        this.vx = Tuning.ENEMY_WALK_SPEED;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vy8 >> 4; }
    @Override public int timer() { return 0; }
    @Override public boolean alive() { return alive; }

    /** 当前状态。 */
    public State state() { return state; }

    /** 当前碰撞盒高度（像素），随状态变化。 */
    @Override public int boxHeight() {
        return state == State.WALKING ? BOX_H : SHELL_H;
    }

    @Override public int boxWidth() { return BOX_W; }

    @Override public boolean stompable() { return alive; }

    /**
     * 踩「静止的壳」是踢壳，不是踩死。
     *
     * <p>依据 asm:11347-11358 {@code HandlePECollisions}：{@code Enemy_State} 去掉 d7 后
     * {@code >= $02}（即缩壳/滑行态）且 ID 不是 Goomba，就走踢壳分支——
     * 给 {@code $03 + StompChainCounter} 分，<b>不加连踩计数、不给 -4 反弹</b>。
     *
     * <p>只有 {@link State#SHELL} 算「静止的壳」；{@link State#SLIDING} 的 d7 已被置位
     * （asm:11352 {@code asl} 取 d7 为进位 → {@code bcs ChkForPlayerInjury}），
     * 踩它走的是 {@code EnemyStomped} → 停下，不是踢壳。
     */
    @Override public boolean stompKicksShell() { return alive && state == State.SHELL; }

    @Override
    public void stomp(World w) {
        switch (state) {
            case WALKING:
                // 踩行走龟 → 缩壳。壳高比站姿矮，需要把 y 下移对齐地面
                state = State.SHELL;
                vx = 0;
                y8 += (BOX_H - SHELL_H) << 8;
                w.emit(World.Event.Type.SOUND, "stomp");
                break;
            case SHELL:
                // 踩静止壳 → 踢出（朝玩家来的方向，此处按原版取向左）
                state = State.SLIDING;
                vx = Tuning.ENEMY_WALK_SPEED;
                w.emit(World.Event.Type.SOUND, "kick");
                break;
            case SLIDING:
                // 踩滑行壳 → 停下
                state = State.SHELL;
                vx = 0;
                w.emit(World.Event.Type.SOUND, "stomp");
                break;
            default:
                break;
        }
    }

    @Override
    public void kill(World w) {
        if (state == State.WALKING) {
            // 侧向撞击行走龟 = 缩壳（不致死），照原版
            stomp(w);
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        // asm:11173 ShellOrBlockDefeat → asm:11185-11187 {lda #$02 ;award 200 points by default}
        // → jsr SetupFloateyNumber。龟不属于 Goomba/HammerBro 两个特例，故取默认的 200 分。
        w.makeFloateyNum(SHELL_DEFEAT_CTRL, Fixed.px(x), y());
    }

    /** 被打死时的点数控制码，asm:11185 {@code lda #$02}（= 200 分）。 */
    private static final int SHELL_DEFEAT_CTRL = 0x02;

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        TileMap map = w.tileMap;
        int boxH = boxHeight();

        // 1. 水平移动（静止壳不移动）+ 撞墙转身
        if (vx != 0) {
            int newX = x + vx;
            int probeX = Fixed.px(newX) + (vx < 0 ? 0 : BOX_W);
            if (solidAt(map, probeX, Fixed.px(y()) + boxH / 2)) {
                vx = -vx;
            } else {
                x = newX;
            }
        }

        // 2. 重力
        vy8 += Tuning.ENEMY_GRAVITY;
        int maxVy = Tuning.ENEMY_MAX_FALL_SPEED << 8;
        if (vy8 > maxVy) {
            vy8 = maxVy;
        }
        y8 += vy8;

        // 3. 落地吸附
        int footPy = Fixed.px(y()) + boxH;
        if (vy8 > 0 && solidAt(map, Fixed.px(x) + BOX_W / 2, footPy)) {
            int surfacePy = (rowOf(footPy) << 4) + Tuning.STATUS_BAR_HEIGHT;
            y8 = (surfacePy - boxH) << 8;
            vy8 = 0;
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
