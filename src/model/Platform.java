package model;

/**
 * 大型升降平台：向上走的 {@code $26}（{@code LargeLiftUp}）与向下走的 {@code $27}
 * （{@code LargeLiftDown}）。
 *
 * <p>这是原版的<b>敌人对象</b>，不是区域对象——此前 {@link World#createEnemy} 没有对应
 * 分支，{@code $26/$27} 落到 {@code default -> null} 被静默丢弃，于是 1-2 终点前那段
 * 「没有电梯」。数据本身一直在：{@code World1Areas} 第三项 {@code $c0}（asm:4468）→
 * AreaType 2（asm:4360）→ {@code EnemyDataAddrLow[28] = E_UndergroundArea1}
 * （asm:4493），对应 {@link LevelData#ENEMY}[28]，其中可解析出 4 块：
 * {@code $a1 $26}、{@code $a9 $26}（上）与 {@code $b7 $27}、{@code $bd $27}（下）。
 *
 * <h2>行为（逐条对 asm）</h2>
 * <ul>
 *   <li><b>初始化抬 X</b>：asm:8974 {@code CommonSmallLift} → asm:8997 {@code PosPlatform}
 *       给 {@code Enemy_X_Position} 加 {@code $0c}（12px）。</li>
 *   <li><b>恒定速度、不加速</b>：{@code PlatLiftUp}（asm:8957）设
 *       {@code Y_MoveForce=$10 / Y_Speed=$ff}，{@code PlatLiftDown}（asm:8966）设
 *       {@code $f0 / $00}。两者都是 15/16 像素每帧（−15/16 与 +15/16），
 *       {@code MoveLiftPlatforms}（asm:10986）只做「小数累加 + 进位进整像素」，
 *       <b>不进重力</b>（{@link #step} 里因此没有 {@code ImposeGravity}）。</li>
 *   <li><b>不反向</b>：原版靠 {@code OffscreenBoundsCheck} 把走远的平台擦掉，没有触顶反弹。</li>
 * </ul>
 *
 * <h2>与玩家的碰撞</h2>
 * <p>原版玩家能站在大平台上（asm:11847 {@code PositionPlayerOnVPlat}）。本类第一版
 * <b>不参与碰撞</b>：{@link #overlapsPlayer} 恒 {@code false}，避免把它当成会伤害玩家的敌人。
 * 站立跟随留作后续（需要改动 {@code Player} 的落地判定与 {@code World.step} 的碰撞顺序）。
 */
public final class Platform implements Enemy {

    /** 上升平台对象号（asm:8113 {@code dc.w LargeLiftUp}）。 */
    public static final int ID_UP = EnemySpawner.LARGE_LIFT_UP;

    /** 下降平台对象号（asm:8114 {@code dc.w LargeLiftDown}）。 */
    public static final int ID_DOWN = EnemySpawner.LARGE_LIFT_DOWN;

    /**
     * 每帧位移，单位 8.8 定点（256 = 1 像素）。
     *
     * <p>由 {@code Y_Speed + Y_MoveForce/256} 得来：上升 {@code $ff + $10/256}
     * = −1 + 0.0625 = −15/16 → −240；下降 {@code $00 + $f0/256} = +0.9375 → +240。
     */
    static final int SPEED_UNITS = 240;

    /** 出屏回收阈值（像素）：比画面上下各多留一块，走远了就消失，等价原版擦除。 */
    private static final int ERASE_MARGIN = 32;
    private static final int SCREEN_H = 240;

    /** 世界坐标 x（16 单位/像素，已含 {@code PosPlatform} 的 12px 抬位）。 */
    private final int x;

    /** 世界坐标 y，8.8 定点。 */
    private int y8;

    /** true = 向上（{@code $26}），false = 向下（{@code $27}）。 */
    private final boolean up;

    private boolean alive = true;

    /**
     * @param worldX    出生世界坐标 x（16 单位/像素）
     * @param pixelY    对象流给出的纵向坐标（像素）
     * @param up        true 造 {@code $26}（上升），false 造 {@code $27}（下降）
     */
    public Platform(int worldX, int pixelY, boolean up) {
        // asm:8997 PosPlatform：Enemy_X_Position += PlatPosDataLow[1] = $0c
        this.x = worldX + 12 * Fixed.PIXEL;
        this.y8 = pixelY << 8;
        this.up = up;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return 0; }
    @Override public int vy() { return up ? -(SPEED_UNITS >> 4) : (SPEED_UNITS >> 4); }
    @Override public int timer() { return 0; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return up ? ID_UP : ID_DOWN; }

    /** 包围盒宽：asm:8933 {@code SPBBox} 的 {@code $05} → {@code BoundBoxCtrlData} 第 6 项
     *  {@code $00,$00,$20,$0d}，右偏移 {@code $20} = 32px。 */
    @Override public int boxWidth() { return 32; }

    /** 包围盒高：精灵高 8px（{@code $5b} 长条一格）。 */
    @Override public int boxHeight() { return 8; }

    /** 平台不可踩（原版踩上去是站立，不是踩扁）。 */
    @Override public boolean stompable() { return false; }

    /** 火球打不掉（原版 {@code ChkOtherEnemies} 不把平台当敌人处理）。 */
    @Override public boolean fireballProof() { return true; }

    /**
     * 不参与「敌人×玩家」伤害判定。
     *
     * <p>第一版只让平台出现在画面上并移动，站立跟随尚未接线；若沿用默认 AABB，
     * 玩家碰到平台会被当成撞敌人而受伤。
     */
    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        return false;
    }

    /** asm:10986 {@code MoveLiftPlatforms}：只做定点累加，不进重力。 */
    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        y8 += up ? -SPEED_UNITS : SPEED_UNITS;
        int py = y8 >> 8;
        if (py < -ERASE_MARGIN || py > SCREEN_H + ERASE_MARGIN) {
            alive = false;
        }
    }
}
