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
 *   <li><b>垂直无限循环</b>：{@code MoveLiftPlatforms}（asm:10986-10993）用 8 位寄存器
 *       累加 {@code Enemy_Y_Position}，Y 位置 <b>mod 256 回绕</b>——上行到顶从底部回来、
 *       下行到底从顶部回来，平台永远在本关来回走。本类用 {@code y8 &= 0xffff} 复刻这一点；
 *       不做回绕会让平台飞出去永不返回，玩家走到缺口时四块全在屏幕外（见 {@link #step}）。</li>
 *   <li><b>水平出屏才擦除</b>：{@code OffscreenBoundsCheck}（asm:11007）只查 X，不看 Y。</li>
 * </ul>
 *
 * <h2>与玩家的碰撞</h2>
 * <p>原版玩家能站在大平台上（asm:11847 {@code PositionPlayerOnVPlat}）。本类
 * {@link #overlapsPlayer} 恒 {@code false}，免得被当成会伤人的敌人；真正的站立判定在
 * {@link World#stepPlatformStand}：玩家落到 {@link #topY()} 上就贴住平台顶，
 * 每帧重新吸附，因此跟着平台升降不会掉下去。
 */
public final class Platform implements Enemy {

    /** 上升平台对象号（asm:8113 {@code dc.w LargeLiftUp}）。 */
    public static final int ID_UP = EnemySpawner.LARGE_LIFT_UP;

    /** 下降平台对象号（asm:8114 {@code dc.w LargeLiftDown}）。 */
    public static final int ID_DOWN = EnemySpawner.LARGE_LIFT_DOWN;

    /**
     * 每帧位移，单位 8.8 定点（256 = 1 像素）。
     *
     * <p>上升 {@code PlatLiftUp}（asm:8957）：{@code Y_MoveForce=$10}、
     * {@code Y_Speed=$ff}。{@code MoveLiftPlatforms}（asm:10986）先
     * {@code YMF_Dummy += $10} 再 {@code Y_Position += Y_Speed + carry}，
     * 于是每帧固定 −1px，且每 16 帧因小数进位再 −1 → 16 帧共 −17px = <b>17/16</b>。
     * 下降 {@code PlatLiftDown}（asm:8966）：{@code $f0 / $00}，每 16 帧 +15px
     * = <b>15/16</b>。
     */
    static final int SPEED_UP_UNITS = 272;

    static final int SPEED_DOWN_UNITS = 240;

    /**
     * 擦除只由<b>水平</b>出屏决定，照 asm:11007 {@code OffscreenBoundsCheck}。
     *
     * <p><b>这里是曾经「电梯不出现」的根因</b>：那段代码只比较
     * {@code Enemy_X_Position/PageLoc} 与左右屏边（左 / 右各放宽 {@code $48}=72px），
     * <b>压根不看 Y</b>。第一版照「上下各留 32px」做纵向擦除，
     * 于是 {@code y=16} 的上升平台 48 帧、{@code y=208} 的下降平台 68 帧就被擦掉，
     * 且永不重生——玩家走到缺口时四块全没了，看着就是「没有电梯、跳不过去」。
     */
    private static final int ERASE_MARGIN_PX = 72;

    private static final int SCREEN_W = 256;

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
    @Override public int vy() { return up ? -1 : 1; }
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
     * <p>平台不伤人，站立由 {@link World#stepPlatformStand} 单独处理
     * （见 {@link #topY()} / {@link #leftPx()}）。
     */
    @Override
    public boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        return false;
    }

    /** 平台顶面世界像素 Y（玩家脚底要贴到这里）。 */
    public int topY() {
        return y8 >> 8;
    }

    /** 平台左缘世界像素 X。{@link #x()} 是 16 单位/像素的定点，这里换成像素。 */
    public int leftPx() {
        return Fixed.px(x);
    }

    /** 本帧平台纵向位移（像素，向上为负），站立时玩家要跟着走这么多。 */
    public int frameDeltaY() {
        return up ? -1 : 1;
    }

    /** asm:10986 {@code MoveLiftPlatforms}：只做定点累加，不进重力。 */
    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // asm:10986-10993：YMF_Dummy 累加 + 进位进整像素；只有纵向，没有重力。
        //
        // 关键：原版 lda/adc/sta Enemy_Y_Position,x 是 8 位寄存器，Y 位置 mod 256
        // 回绕。所以升降台是「垂直无限循环」——上行到顶从底部回来，下行到底从顶部
        // 回来，永远在本关来回走。本类 y8 是 8.8 定点（低 8 位小数、高 8 位整数），
        // 因此整数部分回绕等价于 y8 &= 0xffff。
        //
        // 曾经这里不做回绕，平台飞出去就再也不回来：y=16 的 $26 十五帧出屏顶、
        // y=208 的 $27 三十四帧出屏底，玩家走到缺口时四块全在屏幕外——这才是
        // 「1-2 终点前没有电梯、跳不过去」的真正根因。
        y8 = (y8 + (up ? -SPEED_UP_UNITS : SPEED_DOWN_UNITS)) & 0xffff;
        // asm:11007 OffscreenBoundsCheck：只看水平。竖直方向靠上面的回绕留在屏幕内。
        int left = w.camera.leftBound();
        int px = Fixed.px(x);
        if (px < left - ERASE_MARGIN_PX || px > left + SCREEN_W + ERASE_MARGIN_PX) {
            alive = false;
        }
    }
}
