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

    /**
     * 原版对象号（asm:596-625 的 {@code Enemy_ID} 常量表）。
     *
     * <p>此前本接口<b>没有</b> ID，{@code World.isStomp()} 里只能写「当前敌人 ID 都小于
     * {@code $07}，第二条分支走不到」——而 Blooper({@code $07})、Lakitu({@code $11})、
     * Bowser({@code $2d}) 等补上之后，那些分支其实早已真实可达，只是判不出来。
     *
     * <p>默认 {@code -1} 表示「未声明」。原版分支全是 {@code cmp #$07 / bcs}
     * （大于等于就走「大敌人」一侧），所以未知号按 &gt;= $07 处理更接近原版。
     */
    default int id() {
        return -1;
    }

    /**
     * 当前朝向，照 asm 的 {@code Enemy_MovingDir}：{@code 1}=右、{@code 2}=左、{@code 0}=无方向。
     *
     * <p>由 {@link #vx()} 推导，不给每个实现加字段：本工程所有敌人的水平速度一律
     * 「正=向右、负=向左」。原地不动的物体（食人花、火焰棒、红飞龟）返回 0。
     */
    default int movingDir() {
        int v = vx();
        if (v > 0) {
            return MOVING_RIGHT;
        }
        return v < 0 ? MOVING_LEFT : 0;
    }

    /** {@link #movingDir()} 的「向右」值，照 asm {@code Enemy_MovingDir} 的 {@code $01}。 */
    int MOVING_RIGHT = 1;
    /** {@link #movingDir()} 的「向左」值，照 asm {@code Enemy_MovingDir} 的 {@code $02}。 */
    int MOVING_LEFT = 2;

    /**
     * 玩家从侧面撞到它时，它是否会被「转身」，照 asm:11684-11702 {@code EnemyTurnAround}。
     *
     * <p>原版例外表（<b>顺序有意义</b>：前三条先于 {@code cmp #$07} 生效）：
     * <pre>
     * PiranhaPlant($0d) / Lakitu($11) / HammerBro($05)  → 不转
     * Spiny($12) / GreenParatroopaJump($0e)             → 转（虽然它们 ≥ $07）
     * 其余 ID ≥ $07                                      → 不转
     * 其余 ID &lt; $07                                      → 转
     * </pre>
     *
     * <p>Spiny 与绿跳龟必须排在 {@code >= $07} 之前判，否则会被错当成「大敌人」而不转。
     */
    default boolean turnsAroundOnSideHit() {
        int id = id();
        if (id == EnemySpawner.PIRANHA_PLANT || id == EnemySpawner.LAKITU
                || id == EnemySpawner.HAMMER_BRO) {
            return false;
        }
        if (id == EnemySpawner.SPINY || id == EnemySpawner.GREEN_PARATROOPA_JUMP) {
            return true;
        }
        return id >= 0 && id < EnemySpawner.BLOOPER;
    }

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

    /**
     * 壳体连撞计数，照原版 {@code ShellChainCounter,x}（{@code $0492}，<b>按敌人槽寻址</b>）。
     *
     * <p>原版这颗计数器就存在敌人对象自己的槽里，同屏两颗滑行壳各记各的——第一颗连撞
     * 三个敌人记 400/500/800，第二颗从头再记 400/500/800。默认 0 表示「与壳无关」。
     */
    default int shellChainCount() {
        return 0;
    }

    /** 连撞计数 +1，照 asm:11653 {@code inc ShellChainCounter,x}。默认空实现。 */
    default void incShellChain() {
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
     * 是否是「被踢出去滑行的壳」，即敌人间碰撞里「撞死别人」的主动方。
     *
     * <p>原版没有单独标志，判的是 {@code Enemy_State >= $06}（asm:11631 <b>ProcEnemyCollisions</b>
     * 的 {@code cmp #$06}）。滑行壳的 state 是 {@code $03 | d7 = $83}（asm:11352 踢壳时置 d7），
     * 静止壳 {@code $02}、行走 {@code $00} 都跨不过这条线，所以整字节比较的结果恰好
     * 只把滑行壳挑出来。（食人花的 {@code $06/$07} 也跨过这条线，但它在
     * {@code EnemiesCollision} 入口就被 {@code cmp #PiranhaPlant / beq} 挡掉了，见 asm:11558。）
     *
     * <p>这里不复刻 state 字节，只暴露这一个判定：本工程没有任何地方需要
     * {@code Enemy_State} 的其余位，暴露整字节会让每种敌人各写一份用不上的编码。
     *
     * <p>默认 {@code false}；只有 {@link Koopa} 的滑行态为真。
     */
    default boolean slidingShell() {
        return false;
    }

    /**
     * 掉头，照 asm:11702-11708 {@code RXSpd: lda Enemy_X_Speed / eor #$ff / tay / iny}
     * （即取相反数）。供 {@link #turnsAroundOnSideHit()} 为真的敌人在玩家侧撞时调用。
     *
     * <p>默认空实现：原地不动的物体（食人花、火焰棒）没有水平速度可反转。
     */
    default void turnAround() {
        // 默认无反应
    }

    /**
     * 侧向撞击或火球致死。
     *
     * @param w 用于入队音效/计分事件
     */
    default void kill(World w) {
        // 默认无反应
    }

    /**
     * 被壳或砖块打败，照 asm:11173 {@code ShellOrBlockDefeat}。
     *
     * <p>与 {@link #kill(World)} 是<b>两条不同的路</b>：本方法无条件把对象置为「已被打败」
     * （asm:11181-11184 去掉高位后 {@code ora #%00100000}），所以<b>行走态的龟也当场死</b>；
     * 而 {@link #kill(World)} 在本工程里承担「玩家侧撞/火球」的语义，{@link Koopa} 在行走态
     * 被它打只是缩壳。默认实现直接转调 {@code kill}：绝大多数敌人两种打的死法相同，
     * 只有龟需要区分。
     */
    default void shellDefeat(World w) {
        kill(w);
    }

    /**
     * 碰撞盒左边界（世界像素）。
     *
     * <p>默认盒从精灵左上角起、铺满 {@link #boxWidth()}，这是<b>近似</b>；
     * 原版每个物体都有自己的包围盒偏移（asm:12767 {@code BoundBoxCtrlData}），
     * 与精灵尺寸并不相等。需要精确对齐原版的敌人覆写本方法与
     * {@link #hitboxRight()}，不要改 {@link #boxWidth()}——那个是地形探测用的精灵尺寸。
     */
    default int hitboxLeft() {
        return Fixed.px(x());
    }

    /** 碰撞盒右边界（世界像素）。见 {@link #hitboxLeft()}。 */
    default int hitboxRight() {
        return Fixed.px(x()) + boxWidth();
    }

    /** 碰撞盒上边界（世界像素）。默认取精灵顶边；原版有包围盒偏移的敌人覆写。 */
    default int hitboxTop() {
        return Fixed.px(y());
    }

    /** 碰撞盒下边界（世界像素）。默认取精灵底边；原版有包围盒偏移的敌人覆写。 */
    default int hitboxBottom() {
        return Fixed.px(y()) + boxHeight();
    }

    /**
     * 本帧是否碰到玩家判定盒（像素坐标）。
     *
     * <p>默认实现就是「单盒 AABB」：与玩家盒判交。四边都取 {@code hitbox*}()
     * （可按原版包围盒表覆写），默认盒即精灵矩形。
     *
     * <p><b>四边都是闭区间</b>（{@code >=} / {@code <=}），贴边就算接触。依据是原版
     * asm:12932 {@code PlayerCollisionCore → SprObjectCollisionCore}：两盒逐轴比较用
     * {@code cmp / bcs CollisionFound}、{@code cmp / beq CollisionFound}，注释写的是
     * "if equal or greater, collision"，即角落坐标本身是含在盒内的、相等即相交。
     *
     * <p>这条不是「顺手写的更宽」——写宽写窄都会改时间轴：
     * ROM 实测（{@code tools/oracle_bbox.py --input jumpright}）t=1396 玩家盒
     * {@code [120,130]} 与 Goomba 盒 {@code [130,140]} 右缘正好等于左缘，
     * {@code Enemy_CollisionBits} 当帧就置 d0（{@code $01}），原版据此当场判死。
     *
     * <p>但要老实记一笔：<b>改成闭区间本身并没有改善逐帧差分的任何一处</b>。
     * 实测（2026-12-10）jumpright 段 2 严格不等与闭区间都是 208 分叉、停点都是 697，
     * 只按右 3000 帧两种写法都是 0 分叉——因为那两处判撞帧被隔帧门挡掉，
     * 差 1px 的边界根本没被读到。真正卡住段 2 的是「重进流水线比原版短 1 帧」，
     * 见 {@code docs/06-verification-status.md} §4.1 末。
     *
     * <p>多段物体必须覆写——{@link Firebar} 是绕支点旋转的一串火球，用单个大盒会让
     * 玩家在火棒当帧扫不到的那半圆里隔空受伤。
     *
     * <p>抽成接口方法而不是在 {@code World} 里 {@code instanceof} 分派：碰撞判定是
     * 每种敌人自己的几何，放回各自实现才不会随着物体种类增加把 {@code World} 变成
     * 一个巨大的分支表。
     */
    default boolean overlapsPlayer(int pLeft, int pTop, int pRight, int pBottom) {
        int t = hitboxTop();
        return pRight >= hitboxLeft() && pLeft <= hitboxRight()
                && pBottom >= t && pTop <= hitboxBottom();
    }
}
