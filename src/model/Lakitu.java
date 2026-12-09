package model;

/**
 * 云龟（原版 Lakitu，对象号 {@code $11}）：骑云在玩家上方飞行，定时投放刺猬敌 Spiny。
 *
 * <p><b>行为</b>（依 docs/01 E-07「空中投放，Spiny 不可踩」与 docs/04「云上飞行 + 投掷 Spiny」）：
 * <ol>
 *   <li>不受重力，保持一个固定悬停高度；</li>
 *   <li>水平方向以有限速度追随玩家（原版会跟着玩家左右平移）；</li>
 *   <li>每隔固定帧数从身下投放一只 {@link Spiny} 落地。</li>
 * </ol>
 *
 * <p><b>为什么投放要走 {@code World.pendingEnemies}</b>：{@link #step(World)} 是在
 * {@code World.stepEnemies()} 的 {@code for (Enemy e : enemies)} 循环里被调用的，
 * 若此时直接 {@code enemies.add(...)} 会抛并发修改异常。因此这里只把新敌人塞进
 * 待入队列表，由 World 在循环结束后统一并入。
 *
 * <p><b>数值来源</b>：{@code tools/ref/smbdis.asm} 在本地可查——对象号
 * {@code Lakitu = $11}（asm:611），行为 {@code MoveLakitu}（asm:9969，内含
 * {@code Fr12S} 往 {@code EnemyFrenzyBuffer} 塞 spiny 号，asm:9981-9982），
 * 投放逻辑 {@code LakituAndSpinyHandler}（asm:8276）。但这些例程里的
 * <b>具体数值本作尚未逐条核对</b>：悬停高度、追随速度、投放间隔均为
 * 本项目的显式给定值，并在 {@code SelfTest} 里以字面量锁定，避免
 * 「看起来对但其实没被测到」。转正前不要当成原版真值。
 */
public final class Lakitu implements Enemy {

    /** 碰撞盒宽（像素）。 */
    public static final int BOX_W = 16;
    /** 碰撞盒高（像素）。 */
    public static final int BOX_H = 16;

    /** 与玩家的目标高度差（像素）：悬在玩家头顶上方这么多。 */
    public static final int HOVER_ABOVE_PLAYER = 48;
    /** 悬停高度的下限（像素），避免贴到状态栏。 */
    public static final int MIN_HOVER_Y = 48;

    /** 水平追随速度（16 单位/像素）。 */
    public static final int FOLLOW_SPEED = 8;
    /** 投放 Spiny 的间隔帧数。 */
    public static final int DROP_INTERVAL = 96;

    private int x;
    private int y8;
    private int vx;
    private int dropTimer = DROP_INTERVAL;
    private boolean alive = true;

    public Lakitu(int pixelX, int pixelY) {
        this.x = pixelX * Fixed.PIXEL;
        this.y8 = pixelY << 8;
    }

    @Override public int x() { return x; }
    @Override public int y() { return y8 >> 4; }
    @Override public int vx() { return vx; }
    @Override public int vy() { return 0; }
    @Override public int timer() { return dropTimer; }
    @Override public boolean alive() { return alive; }
    @Override public int id() { return EnemySpawner.LAKITU; }
    @Override public int boxWidth() { return BOX_W; }
    @Override public int boxHeight() { return BOX_H; }

    /** 原版踩云龟有效（踩掉云龟后它不再投放）。 */
    @Override public boolean stompable() { return true; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }

        // 1. 水平追随玩家（有限速度，不瞬移）
        int targetX = w.player.x;
        int dx = targetX - x;
        if (dx > FOLLOW_SPEED) {
            vx = FOLLOW_SPEED;
        } else if (dx < -FOLLOW_SPEED) {
            vx = -FOLLOW_SPEED;
        } else {
            vx = dx;
        }
        x += vx;

        // 2. 垂直悬停在玩家上方固定高度（逐帧向目标高度靠拢，不做瞬移）
        int targetY = Fixed.px(w.player.y) - HOVER_ABOVE_PLAYER;
        if (targetY < MIN_HOVER_Y) {
            targetY = MIN_HOVER_Y;
        }
        int curY = y();
        if (curY < targetY) {
            y8 += 1 << 7;          // 每帧向下 0.5px
        } else if (curY > targetY) {
            y8 -= 1 << 7;          // 每帧向上 0.5px
        }

        // 3. 定时投放 Spiny
        if (--dropTimer <= 0) {
            dropTimer = DROP_INTERVAL;
            w.pendingEnemies.add(new Spiny(Fixed.px(x), Fixed.px(y()) + BOX_H));
        }
    }

    @Override
    public void stomp(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "stomp");
        w.emit(World.Event.Type.SCORE, "lakitu");
    }

    @Override
    public void kill(World w) {
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        w.emit(World.Event.Type.SCORE, "lakitu");
    }
}
