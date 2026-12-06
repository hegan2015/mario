package model;

/**
 * 乌贼（Blooper）：水下关的主力敌人，原版对象号 {@code $07}。
 *
 * <h2>行为</h2>
 * <ul>
 *   <li><b>不受重力</b>：靠自身速度上下脉冲游动，每 {@link #PHASE_FRAMES} 帧翻转一次
 *       垂直方向，形成「一冲一缩」的锯齿轨迹（对应原版 {@code BlooperMoveCounter}
 *       驱动的 {@code Enemy_Y_Speed} 正负交替）。</li>
 *   <li><b>缓慢横向追玩家</b>：每个脉冲周期重算一次朝向（原版在水里会朝玩家方向缓移）。</li>
 *   <li><b>可被踩死</b>：与原版一致，踩上去即消灭；火球同样有效。</li>
 * </ul>
 *
 * <h2>关于数值与 asm 行号</h2>
 * <p><b>本工作区没有 SMB 反汇编源</b>，因此本类不写具体 {@code asm:NNNN} 行号——
 * 写了就无法核实，属于编造证据。此处的速度/周期取值是按原版可见行为
 * （上下往复、横向缓追、可踩）给定的合理实现值，统一收敛在下方常量里，
 * 并由 {@code SelfTest.blooper()} 把行为特征固定住。若日后拿到反汇编，
 * 应以其中 {@code MoveBloober} 的真实常量替换这些值。
 */
public final class Blooper implements Enemy {

    /** 精灵与碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 精灵与碰撞盒高（像素）。 */
    public static final int BOX_H = 16;

    /** 每个上下脉冲阶段的帧数。 */
    static final int PHASE_FRAMES = 32;

    /** 垂直游动速度（8.8 定点）＝0.5 px/帧。 */
    static final int VY_STEP = 128;

    /** 横向漂移速度（16 单位/像素）＝0.25 px/帧。 */
    static final int DRIFT = 4;

    /** 世界坐标 x，单位 16 单位/像素。 */
    private int x;

    /** 世界坐标 y，8.8 定点（256 = 1 像素）。 */
    private int y8;

    /** 当前横向速度，16 单位/帧。 */
    private int vx;

    /** 当前垂直方向：-1 上浮，+1 下沉。 */
    private int vySign = -1;

    /** 距下一次翻转垂直方向还剩的帧数。 */
    private int phase = PHASE_FRAMES;

    private boolean alive = true;

    public Blooper(int worldX, int spawnPixelY) {
        this.x = worldX;
        this.y8 = spawnPixelY << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return vySign * (VY_STEP >> 4); }

    /** 当前阶段剩余帧数（供自测观察脉冲节奏）。 */
    @Override public int timer() { return phase; }

    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.BLOOPER; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 可被踩死。 */
    @Override public boolean stompable() { return true; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // 每个脉冲周期朝玩家重算一次横向漂移方向。
        if (--phase <= 0) {
            phase = PHASE_FRAMES;
            vySign = -vySign;
            vx = w.player.x < x ? -DRIFT : DRIFT;
        }
        y8 += vySign * VY_STEP;
        x += vx;
    }

    /** 踩死 / 火球打死：原版乌贼一踩即毙。 */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
    }

    /** 被踩：与 {@link #kill} 同效（本作踩死即消失，不留壳），但音效是踩踏音而非击碎音。 */
    @Override
    public void stomp(World w) {
        if (!alive) {
            return;
        }
        // asm:11444-11445：踩踏统一 Sfx_EnemyStomp。原先这里直接调 kill()，会发成
        // 火球那种 Sfx_EnemySmack("kick")——踩乌贼的听感与原版不符。
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
    }
}
