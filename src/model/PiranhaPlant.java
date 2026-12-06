package model;

/**
 * 食人花（Piranha Plant）：从水管里一上一下窜出来的花。
 * 原版对象号 {@code $0d}，走 asm:8815 {@code InitPiranhaPlant} 与
 * asm:10578 {@code MovePiranhaPlant}（分派表见 asm:9100 {@code EnemyMovementSubs}）。
 *
 * <h2>它不来自敌人对象流</h2>
 * 这是最容易漏的一点：{@code $0d} 在 32 关的敌人流里<b>一次都不出现</b>。
 * 食人花是 asm:3844 {@code VerticalPipe} 画竖管时顺带调
 * {@code InitPiranhaPlant} 生成出来的，所以它只能靠解码出的管位来放
 * （{@link AreaDecoder.PipeSpot}）。asm:3851-3853 因此还带三条门槛：
 * <ul>
 *   <li>装饰管（{@code d3} 用途位未置）不长花，只有可进入的管才长；</li>
 *   <li><b>1-1 永远不长</b>（{@code AreaNumber | WorldNumber} 为 0 就跳过）；</li>
 *   <li>敌人槽满（5 个）时不长。</li>
 * </ul>
 *
 * <h2>行为（逐条对 asm）</h2>
 * <ul>
 *   <li><b>升降范围</b>：出生位 = 管口行 ×16 + 32（asm:4312 {@code GetAreaObjYPosition}），
 *       记为最低点 {@code DownYPos}；最高点 {@code UpYPos = DownYPos − $18}，
 *       正好是花自身的 24px 高（asm:8822-8825）。</li>
 *   <li><b>初速向下</b>：{@code PiranhaPlant_Y_Speed = $01}（asm:8816-8817），
 *       所以第一次动之前它在「已缩回管内」的姿态。</li>
 *   <li><b>只在玩家不靠近时冒头</b>：asm:10589-10599 先算玩家与花的横向距离，
 *       小于 {@code $21}（33px）就直接返回——这是「站管口等花」能成立的机制。</li>
 *   <li><b>一次只走一个方向</b>：{@code PiranhaPlant_MoveFlag} 置位期间不再重新判方向
 *       （asm:10583-10585）。到顶/到底那一帧把标志清零并设
 *       {@code EnemyFrameTimer = $40}（asm:10627-10630），静止 64 帧后再反向。</li>
 *   <li><b>隔帧移动</b>：asm:10621-10623 {@code lda FrameCounter / lsr / bcc}——
 *       奇偶帧才动 1px，所以走完 24px 要 48 帧。</li>
 *   <li><b>不可踩</b>：asm:11340-11342 {@code cpy #PiranhaPlant / beq InjurePlayer}，
 *       碰到就是受伤，没有踩踏分支。</li>
 *   <li><b>怕火球/龟壳/顶砖</b>：asm:11163-11175 {@code ChkOtherEnemies} 只放过
 *       {@code $08}/{@code $0c}/≥{@code $15}，{@code $0d} 会落到
 *       {@code ShellOrBlockDefeat}，且那里特判「先把 Y 加 {@code $18}」让花缩回管内再消失。</li>
 * </ul>
 *
 * <h2>已知偏差</h2>
 * <ul>
 *   <li>原版按屏幕滚动逐列渲染对象，管子被扫到时才建花，所以花的相位从「管子进屏」
 *       开始算；本工程在解码期一次性建好全部花，相位从开局算。<b>幅度一致、相位不同</b>，
 *       看着都是「一上一下」，但具体某帧在哪无法与 ROM 逐帧对上。</li>
 *   <li>原版敌人槽上限 5 会让部分管不长花；本工程不设这个上限。</li>
 * </ul>
 */
public final class PiranhaPlant implements Enemy {

    /** asm:8824 上抬量 {@code $18}：正好是花的高度。 */
    public static final int RISE = 0x18;

    /** asm:8823 到顶/到底后的静止帧数 {@code $40}。 */
    public static final int REST_FRAMES = 0x40;

    /** asm:10597 玩家横向距离小于它就<b>不</b>冒头（{@code cmp #$21}）。 */
    public static final int NEAR_DIST = 0x21;

    /** 判定盒宽。asm:12767 {@code BoundBoxCtrlData} 第 9 项给 13，这里按精灵整框取 16。 */
    public static final int BOX_W = 16;

    /** 判定盒高：与上抬量一致，花刚好整个露出管口。 */
    public static final int BOX_H = RISE;

    /** asm:8816 初速 {@code $01}（正 = 向下，即「缩在管内」）。 */
    private static final int INIT_SPEED = 1;

    /** 击杀得分控制码，asm:11176-11180 {@code lda #$02} → 200 分（非 Goomba 非锤子兄弟的默认值）。 */
    private static final int SHELL_DEFEAT_CTRL = 0x02;

    private final int x;

    /** 最低点 / 最高点（定点，{@code UpY = DownY - 24px}）。 */
    private final int downY;
    private final int upY;

    private int y;

    /** {@code PiranhaPlant_Y_Speed}：+1 向下，−1 向上。 */
    private int speed = INIT_SPEED;

    /** {@code PiranhaPlant_MoveFlag}：非 0 表示正在移动，不再重判方向。 */
    private int moveFlag;

    /** {@code EnemyFrameTimer}：到端点后静止 {@link #REST_FRAMES} 帧。 */
    private int frameTimer;

    private boolean alive = true;

    /**
     * @param pipeX   管左列的世界像素 x（2 列宽管的<b>第一列</b>）
     * @param pipeTopY 管口行的世界像素 y（含状态栏偏移）
     */
    public PiranhaPlant(int pipeX, int pipeTopY) {
        // asm:3862-3865：X 再 +8 让 16px 宽的花落在 32px 宽的管中间
        this.x = (pipeX + 8) * Fixed.PIXEL;
        this.downY = pipeTopY * Fixed.PIXEL;
        this.upY = (pipeTopY - RISE) * Fixed.PIXEL;
        this.y = downY;
    }

    @Override public int x() { return x; }

    @Override public int y() { return y; }

    @Override public int vx() { return 0; }

    @Override public int vy() { return speed * Fixed.PIXEL; }

    /** 对外暴露的计时器 = 到端点后的静止倒计时。 */
    @Override public int timer() { return frameTimer; }

    @Override public boolean alive() { return alive; }

    @Override public int id() { return EnemySpawner.PIRANHA_PLANT; }

    @Override public int boxWidth() { return BOX_W; }

    @Override public int boxHeight() { return BOX_H; }

    /** asm:11341 碰到就受伤，没有踩踏分支。 */
    @Override public boolean stompable() { return false; }

    /** 火球能打死它（asm:11163-11175 的豁免名单里没有 {@code $0d}）。 */
    @Override public boolean fireballProof() { return false; }

    /** 管口行（世界像素 y），渲染时用它把缩在管内的部分裁掉。 */
    public int pipeTopPx() { return Fixed.px(downY); }

    /** 是否整朵露出管口（用于自测断言与渲染判断）。 */
    public boolean risen() { return y <= upY; }

    /** 当前是向上还是向下（{@code PiranhaPlant_Y_Speed} 的符号）。 */
    public boolean rising() { return speed < 0; }

    @Override
    public void step(World w) {
        if (!alive) {
            return;
        }
        // asm:786-800：主计时控制非 0 时全部帧计时器停摆。
        if (w.timerControl != 0) {
            return;
        }
        if (frameTimer > 0) {
            frameTimer--;
        }
        if (frameTimer != 0) {
            return;                          // asm:10580-10582
        }

        if (moveFlag == 0) {
            if (speed >= 0) {
                // asm:10589-10599：玩家横向距离 < $21 就不冒头（只在「准备上升」时判）
                int diff = Math.abs(Fixed.px(w.player.x) + w.player.boxWidth() / 2
                        - (Fixed.px(x) + BOX_W / 2));
                if (diff < NEAR_DIST) {
                    return;
                }
            }
            speed = -speed;                  // asm:10601-10605 ReversePlantSpeed
            moveFlag++;
        }

        int target = speed >= 0 ? downY : upY;   // asm:10609-10613 SetupToMovePPlant
        if ((w.frame() & 1) == 0) {
            return;                          // asm:10621-10623：奇偶帧才动
        }
        y += speed * Fixed.PIXEL;
        if (y == target) {                   // asm:10624-10630
            moveFlag = 0;
            frameTimer = REST_FRAMES;
        }
    }

    /**
     * 被火球/龟壳/顶砖打死。
     *
     * <p>asm:11176-11181 对食人花有特判：<b>先把 Y 加 {@code $18}</b> 让它缩回管内，
     * 再置「已消灭」状态——所以画面上是「花掉了下去」，不是原地消失。
     */
    @Override
    public void kill(World w) {
        if (!alive) {
            return;
        }
        y += RISE * Fixed.PIXEL;
        alive = false;
        w.emit(World.Event.Type.SOUND, "kick");
        w.makeFloateyNum(SHELL_DEFEAT_CTRL, Fixed.px(x), y);
    }
}
