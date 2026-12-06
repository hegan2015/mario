package model;

/**
 * 每种敌人独立实现此接口（02-architecture.md §4.4）。
 *
 * <p><b>不抽公共基类</b>：原版各敌人行为差异极大（有的受重力、有的不受，
 * 有的能踩、有的不能，计时器各自独立），强行抽象会让基类充满
 * 「这个字段只对某几种有效」的开关，反而更难对齐原版。
 *
 * <p>共用的只有数据结构：位置、速度、存活标志、专属计时器。
 */
public interface Enemy {

    /** 世界坐标 x（定点）。 */
    int x();

    /** 世界坐标 y（定点）。 */
    int y();

    /** 水平速度（定点/帧）。 */
    int vx();

    /** 垂直速度（定点/帧）。 */
    int vy();

    /** 该敌人专属计时器（语义由各实现自定）。 */
    int timer();

    /** 是否存活。 */
    boolean alive();

    /**
     * 是否已被消灭——含「正在播放死亡/压扁动画、尚未从列表移除」的过渡态。
     *
     * <p>与 {@link #alive()} 的区别：Goomba 被踩后先进入 {@code flatTimer} 压扁倒计时，
     * 这段时间 {@code alive()} 仍为 {@code true}（还要继续画），但对玩家而言它已经被消灭了。
     * 统计击杀数必须用这个口径，否则踩死 Goomba 一个都记不上。
     *
     * <p>默认等于 {@code !alive()}；有过渡态的敌人覆写。
     */
    default boolean defeated() {
        return !alive();
    }

    /** 推进一帧，自己决定怎么动。 */
    void step(World w);

    /** 碰撞盒宽（像素）。 */
    default int boxWidth() {
        return 16;
    }

    /** 碰撞盒高（像素）。随状态变化的敌人（如缩壳的龟）需覆写。 */
    default int boxHeight() {
        return 16;
    }

    /**
     * 当前是否可被踩。
     *
     * <p>默认 {@code true}；刺猬、火棒等不可踩的实现覆写为 {@code false}。
     * 走默认值而非抽象方法，是为了让「不可踩」成为需要显式声明的例外。
     */
    default boolean stompable() {
        return alive();
    }

    /**
     * 是否免疫火球。
     *
     * <p>默认 {@code false}；Buzzy Beetle 这类硬壳敌覆写为 {@code true}
     * （asm:11178-11180 {@code cmp #BuzzyBeetle / beq ExHCF} 直接跳过，连碰撞都不处理）。
     * 与 {@link #stompable()} 同理：让「免疫」成为需要显式声明的例外，
     * 而不是给每种敌人都写一遍「我不免疫」。
     */
    default boolean fireballProof() {
        return false;
    }

    /**
     * 被玩家踩到。实现须自行处理「踩扁/缩壳/滑行」等后续状态。
     *
     * @param w 用于入队音效/计分事件
     */
    default void stomp(World w) {
        // 默认无反应
    }

    /**
     * 本次踩踏是否属于 asm:11347-11374 的「<b>踢壳</b>」分支，而不是 {@code EnemyStomped} 的踩死。
     *
     * <p>依据 asm:11347-11358：敌人状态去掉 d7 后 {@code >= $02} 且 ID 不是 Goomba，
     * 就是「静止的壳」——玩家碰到只是把它踢出去。原版这段给
     * {@code StompChainCounter + 3} 分（asm:11362-11374），且
     * <b>不增加连踩计数、不给 -4 反弹速度</b>（走 {@code ExPEC} 直接返回）。
     *
     * <p>走默认 {@code false} 是为了让「踢壳」成为需要显式声明的特例：绝大多数敌人
     * 被踩就是被踩（走 {@code EnemyStomped}）。
     *
     * <p><b>必须在 {@link #stomp(World)} 之前调用</b>——踩一下就改状态了。
     */
    default boolean stompKicksShell() {
        return false;
    }

    /**
     * 侧向撞击或火球致死。
     *
     * @param w 用于入队音效/计分事件
     */
    default void kill(World w) {
        // 默认无反应
    }
}
