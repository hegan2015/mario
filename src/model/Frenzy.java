package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 疯狂子系统（原版 {@code EnemyFrenzyQueue} + {@code FrenzyEnemyTimer}）。
 *
 * <h2>为什么需要它</h2>
 * <p>行 13 的区域对象里有三个「不是敌人、而是生成器」的项（asm:3524-3526
 * {@code AreaFrenzy}）：{@code $14} 飞青鱼、{@code $17} 子弹比尔或游泳青鱼、
 * {@code $18} 停止。原版把它们写进 {@code EnemyFrenzyQueue}，随后由
 * {@code ChkEnemyFrenzy}（asm:7873）在「本帧要生成一个敌人」时优先消费——
 * 也就是说<b>它们不占对象流的字节</b>，而是靠队列另开一条投放通道。
 *
 * <p>本工程没有敌人槽位数组，这条通道由本类持有同样的一队模式号。
 *
 * <h2>两个时序点，别搞混</h2>
 * <ol>
 *   <li><b>入队</b>（{@link #update}）：屏幕右边界越过该对象所在列时执行 asm:3608
 *       {@code AreaFrenzy}——扫一遍场上有没有同号敌人，有就把队列写成 0（取消），
 *       没有才写模式号。</li>
 *   <li><b>消费</b>（{@link #poll}）：照 asm:7873 {@code ChkEnemyFrenzy}，队列非空就
 *       当场取走并清空，交给各模式的初始化例程。原版此时不查计时器；
 *       {@code $14}/{@code $17} 的计时器检查在各自初始化里，未归零就「白取一次」——
 *       这个丢投放的行为是原版就有的，本类照抄。</li>
 * </ol>
 *
 * <h2>与 Sea 的槽位上限</h2>
 * <p>{@code $14} 同屏上限 3 条（asm:8429 {@code ldy #$03}），{@code $17} 的水下分支
 * 要求槽位号 &lt; 3（asm:8697 {@code cpx #$03}）。本工程用敌人列表长度顶替槽位号，
 * 与 {@link CheepCheep#flying} 的既有口径一致。
 */
public final class Frenzy {

    /** 队列空。原版用 0 表示空，这里用 −1，以便与「模式号 0」区分。 */
    static final int EMPTY = -1;

    /** asm:8678 {@code Bitmasks}：纵向位置去重用的位掩码。 */
    static final int[] BITMASKS = {
        0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80,
    };

    /** asm:8681 {@code Enemy17YPosData}：$17 投放时的纵向候选值（像素）。 */
    public static final int[] Y_POS_DATA = {
        0x40, 0x30, 0x90, 0x50, 0x20, 0x60, 0xa0, 0x70,
    };

    /** asm:8684 {@code SwimCC_IDData}：水下关 {@code $17} 的两种青鱼。 */
    static final int[] SWIM_ID_DATA = {EnemySpawner.GREY_CHEEP, EnemySpawner.RED_CHEEP};

    /** asm:8766 {@code lda #$20 / sta FrenzyEnemyTimer}：$17 投放后的节流帧数。 */
    static final int TIMER_17 = 0x20;

    /** asm:8584 {@code adc #$20}：$17 的出生 X = 屏幕右缘再往右 32 像素。 */
    static final int RIGHT_EXTENT_PX = 0x20;

    /** asm:8702 {@code cmp #$aa}：LSFR 第一字节的比较阈值。 */
    static final int LSFR_THRESHOLD = 0xaa;

    /** asm:8697 {@code cpx #$03}：水下关投放要求槽位号小于 3。 */
    static final int MAX_SWIM_SLOTS = 3;

    /** 一条调度项：对象列（世界像素）+ 模式号。 */
    public record Entry(int worldPx, int mode) {}

    private final List<Entry> schedule;

    /** 下一条待触发的调度项下标。 */
    private int next;

    /** 原版 {@code EnemyFrenzyQueue}：{@link #EMPTY} 表示空。 */
    private int queue = EMPTY;

    /** 原版 {@code FrenzyEnemyTimer}：非零时 $14/$17 的初始化直接返回。 */
    private int timer;

    /** 原版 {@code BitMFilter}：哪些纵向候选值已被取过。 */
    private int bitFilter;

    public Frenzy() {
        this(List.of());
    }

    public Frenzy(List<Entry> schedule) {
        this.schedule = new ArrayList<>(schedule);
    }

    public List<Entry> schedule() { return List.copyOf(schedule); }
    public int timer() { return timer; }
    public int queue() { return queue; }
    /** 队列里是否有一条待消费的项（原版 {@code lda EnemyFrenzyQueue / beq} 的反面）。 */
    public boolean occupied() { return queue != EMPTY; }
    /** 是否还有没触发的调度项（自测用）。 */
    public boolean pending() { return next < schedule.size(); }

    /**
     * 每帧推进：计时器减一，并把「右边界已越过的」调度项写进队列。
     *
     * @param rightEdgePx 屏幕右边界的世界像素（{@code camera.leftBound() + 255}）
     */
    public void update(World w, int rightEdgePx) {
        if (timer > 0) {
            timer--;
        }
        while (next < schedule.size() && schedule.get(next).worldPx() <= rightEdgePx) {
            Entry e = schedule.get(next++);
            // asm:3608-3618：场上已有同号敌人 → 队列写 0（取消本次），否则写模式号。
            // 多个对象同帧越过时后者覆盖前者，与原版共用同一个 $06cd 单元一致。
            queue = alreadyPresent(w, e.mode()) ? 0 : e.mode();
        }
    }

    /**
     * 消费队列并返回本帧要投放的敌人，照 asm:7873 {@code ChkEnemyFrenzy}。
     *
     * @return 新敌人；队列空、或本次投放被计时器/槽位上限拦下时返回 {@code null}
     */
    public Enemy poll(World w) {
        if (queue == EMPTY || queue == 0) {
            queue = EMPTY;
            return null;
        }
        int mode = queue;
        queue = EMPTY;
        return switch (mode) {
            case EnemySpawner.FRENZY_FLYING_CHEEP -> spawnFlyingCheep(w);
            case EnemySpawner.FRENZY_BILL_OR_CHEEP -> spawnBillOrSwimCheep(w);
            case EnemySpawner.FRENZY_STOP -> stop(w);
            default -> null;
        };
    }

    /** asm:8420 {@code InitFlyingCheepCheep}：先回填计时器，再判槽位上限。 */
    private Enemy spawnFlyingCheep(World w) {
        if (timer != 0) {
            return null;                       // asm:8421-8422
        }
        // asm:8424-8428：这次回填发生在槽位上限检查之前，所以即使投不出去也照样回填。
        timer = CheepCheep.FLY_TIMER_DATA[w.pseudoRandomByte(w.enemies.size() + 1) & 0x03];
        return CheepCheep.flying(w);
    }

    /** asm:8687 {@code BulletBillCheepCheep}：非水下投子弹比尔，水下投游泳青鱼。 */
    private Enemy spawnBillOrSwimCheep(World w) {
        if (timer != 0) {
            return null;                       // asm:8688-8689
        }
        boolean water = w.level.background() == Level.Background.UNDERWATER;
        int id;
        if (!water) {
            // asm:8741-8750 DoBulletBills：场上已有一只就不再投；否则播炮声。
            if (hasBill(w) || slotsInUse(w) >= 5) {
                return null;
            }
            w.emit(World.Event.Type.SOUND, "blast");
            id = EnemySpawner.BULLET_BILL;
        } else {
            if (slotsInUse(w) >= MAX_SWIM_SLOTS) {
                return null;                   // asm:8697-8698
            }
            // asm:8699-8711：LSFR 是否 ≥ $aa 与「是不是第 2 世界」各贡献 1 位，再取最低位。
            int off = 0;
            if ((w.pseudoRandomByte(w.enemies.size()) & 0xff) >= LSFR_THRESHOLD) {
                off++;
            }
            if (w.level.world() != 2) {
                off++;
            }
            id = SWIM_ID_DATA[off & 0x01];
        }
        int y = pickY(w);
        int xPx = rightEdgePx(w) + RIGHT_EXTENT_PX;
        timer = TIMER_17;
        if (id == EnemySpawner.BULLET_BILL) {
            return new BulletBill(xPx * Fixed.PIXEL, y);
        }
        return new CheepCheep(xPx * Fixed.PIXEL, y, id == EnemySpawner.RED_CHEEP
                ? CheepCheep.Kind.RED : CheepCheep.Kind.GREY, w.pseudoRandomByte(w.enemies.size()));
    }

    /**
     * 「已被占用的敌人槽位数」的近似值：屏幕水平范围内的敌人个数。
     *
     * <p>原版这里比的是<b>敌人槽位号</b>（asm:8697 {@code cpx #$03}、asm:8741 {@code cpx #$05}），
     * 而槽位是会回收的——敌人一出屏（{@code EnemyOffscrBitsMasked}）就腾空。
     * 本工程没有出屏回收（见 {@code docs/06} 的 A4 备注），{@code enemies} 只增不减，
     * 直接拿 {@code enemies.size()} 当槽位号会让水下关的 {@code $17} 永远投不出来
     * （2-2 的乌贼攒到 3 只就封顶）。改数「屏幕附近仍活着的敌人」，与「槽位未回收」等价。
     * 左右各放宽 32px，避免刚投出/刚出屏时的边界抖动。
     *
     * <p>包内可见：{@link CheepCheep#flying} 的 asm:8433「{@code cpx $00} 槽位号够小才投放」
     * 用的是同一口径，别再各自数一遍。
     */
    static int slotsInUse(World w) {
        int left = w.camera.leftBound();
        int right = left + 255;
        int n = 0;
        for (Enemy e : w.enemies) {
            int ex = Fixed.px(e.x());
            if (ex >= left - 32 && ex <= right + 32) {
                n++;
            }
        }
        return n;
    }

    private int pickY(World w) {
        // asm:8713-8726：在 8 个纵向候选里挑一个没被用过的（BitMFilter 去重），
        // 8 个全用过则清零重来。
        if ((bitFilter & 0xff) == 0xff) {
            bitFilter = 0;
        }
        int y = w.pseudoRandomByte(w.enemies.size()) & 0x07;
        for (int i = 0; i < 8; i++) {
            int idx = (y + i) & 0x07;
            if ((bitFilter & BITMASKS[idx]) == 0) {
                bitFilter |= BITMASKS[idx];
                return Y_POS_DATA[idx];
            }
        }
        return Y_POS_DATA[y];
    }

    /**
     * asm:8853 {@code EndFrenzy}：清队列，并让场上的云龟停手。
     *
     * <p><b>偏离</b>：原版是把每个 Lakitu 的 {@code Enemy_State} 置 1，让它进入
     * 「已停」状态；本工程的 {@link Lakitu} 是独立类、没有 state 字段，也没有
     * 「按 state 分支」的运动逻辑，因此这里只清队列。可观察差异是停止后云龟仍会
     * 继续投刺猬——要补齐得先给 Lakitu 引入 state 语义。
     *
     * <p>队列的清空由调用方（{@link #poll}）负责：它已经把 {@link #queue} 取走了，
     * 所以这里没有额外副作用。
     */
    private Enemy stop(World w) {
        // 云龟停手待 Lakitu 引入 state 后再接（见方法注释的偏离说明）。
        return null;
    }

    private static boolean hasBill(World w) {
        for (Enemy e : w.enemies) {
            if (e instanceof BulletBill) {
                return true;
            }
        }
        return false;
    }

    /** 场上是否已有该模式投放出来的敌人（asm:3610-3617 的 5 槽扫描）。 */
    private static boolean alreadyPresent(World w, int mode) {
        for (Enemy e : w.enemies) {
            if (mode == EnemySpawner.FRENZY_FLYING_CHEEP
                    && e instanceof CheepCheep c && c.kind() == CheepCheep.Kind.FLYING) {
                return true;
            }
            if (mode == EnemySpawner.FRENZY_BILL_OR_CHEEP
                    && (e instanceof BulletBill
                        || e instanceof CheepCheep c2 && c2.kind() != CheepCheep.Kind.FLYING)) {
                return true;
            }
        }
        return false;
    }

    /** 屏幕右边界（世界像素），与 {@code World.spawnDueEnemies} 同一口径。 */
    private static int rightEdgePx(World w) {
        return w.camera.leftBound() + 255;
    }
}
