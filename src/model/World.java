package model;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一局游戏的世界状态与<b>帧循环</b>（02-architecture.md §3）。
 *
 * <p>逻辑步长恒为 1/60，与显示器刷新率无关；{@link #step(Input)} <b>不接受 dt</b>
 * ——这是本项目与 cannon-bee 的刻意不同（04-detailed-design.md §1.3）。
 *
 * <p><b>10 个步骤的顺序即语义，不可随意调整</b>：原版中「先移动再判定」与
 * 「先判定再移动」在某些边界帧结果不同，差分测试会暴露这类偏差。
 *
 * <p>P0 阶段：流程骨架完整可跑，涉及未核准数值的步骤内部抛
 * {@link UnsupportedOperationException}。为让「帧循环顺序」本身可自测，
 * 各步骤都是可覆写方法（见 {@code SelfTest#frameOrder}）。
 */
public class World {

    /** 帧内产生的事件（音效、计分、HUD 变更），由渲染/音频层消费后清空。 */
    public static final class Event {
        public enum Type { SOUND, SCORE, HUD, FIREWORKS, AREA_COMPLETE }

        public final Type type;
        public final String detail;

        public Event(Type type, String detail) {
            this.type = type;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return type + ":" + detail;
        }
    }

    public final Player player;
    public Camera camera;
    public final TileMap tileMap;
    public final Level level;

    /**
     * 当前玩家号，照 asm:1195 {@code CurrentPlayer}：0 = Mario，非 0 = Luigi。
     *
     * <p>本作没有选人界面，正常游玩恒为 0；保留该字段是为了让 asm:1193-1197 的
     * Luigi 分支能被如实验证。
     */
    public int currentPlayer = 0;

    /** 敌人列表，顺序即导出顺序（差分测试按固定顺序比对，见 04 §9.2）。 */
    public final List<Enemy> enemies = new ArrayList<>();

    /**
     * 库巴吐出的火（对象号 {@code $15}）。
     *
     * <p>独立于 {@link #enemies}：它不占敌人槽、不受 {@code fireballProof} 等
     * 敌人规则约束，而且库巴被打倒后已经吐出的火仍要飞完（原版同理）。
     */
    public final List<BowserFlame> bowserFlames = new ArrayList<>();

    /** 锤子兄弟投出的锤子（抛物线）。与 {@link #bowserFlames} 同属「关卡投射物」。 */
    public final List<Hammer> hammers = new ArrayList<>();

    /**
     * 待入队的新敌人（目前只有云龟 Lakitu 投放的 Spiny 用它）。
     *
     * <p>为什么不在 enemies 里直接 add：敌人 step() 是在 for (Enemy e : enemies)
     * 循环中调用的，往里加元素会触发 ConcurrentModificationException。
     * 所以先塞进这里，等循环结束再统一并入。
     */
    public final List<Enemy> pendingEnemies = new ArrayList<>();


    /** 浮空数字（踩敌得分提示），对应原版 6 槽位的 {@code FloateyNum_*}（asm:1284）。 */
    public final List<FloateyNum> floateyNums = new ArrayList<>();

    /** 顶碎砖块飞出的碎砖（纯表现，asm:7417 {@code SpawnBrickChunks}）。 */
    public final List<BrickChunk> brickChunks = new ArrayList<>();

    /** 正在上弹的块（纯表现，asm:7483 {@code BouncingBlockHandler}）。 */
    public final List<BlockBump> blockBumps = new ArrayList<>();

    /** 关卡剩余时间（游戏内单位）。初值取自关卡头部 GameTimerSetting。 */
    public int timeLeft;

    /** 金币计数（HUD，需求 S-02）。 */
    public int coins;

    /**
     * 隐藏 1-up 块的累计金币数，原版 {@code CoinTallyFor1Ups}（${@code $0748}）。
     *
     * <p>与 HUD 的 {@link #coins} <b>不是同一个东西</b>：这个只增不减，满 100 也不清零、
     * 不折算成 1-up。原版在拿每一枚金币时 {@code inc}（金块转金币 asm:6998、
     * 地面静态金币 asm:12125 两条路），通关进 -4 时拿它跟
     * {@code Hidden1UpCoinAmts} 比（asm:5861），够数才给下一世界的隐藏 1-up。
     */
    public int coinTallyFor1Ups;

    /**
     * 隐藏 1-up 块标志，原版 {@code Hidden1UpFlag}（${@code $075d}）。
     *
     * <p>为真时，下一关解码才落下隐藏 1-up 块；块一出现就被清零（asm:4173-4177），
     * 所以这是「一次性」标志。置位的三个来源：开局 asm:1042、通关进 -4 且金币达标
     * asm:5863、走传输区（warp）asm:12315（传输区入口已实现，见 {@link #stepWarpZones}；
     * 但「从传输管道真的跳关」仍需 {@code AltEntranceControl}，尚未接通）。
     *
     * <p>初值由构造器算：只有在解码时确实落了块，才算「已消耗」。
     */
    public boolean hidden1UpFlag;

    /** 分数（HUD，需求 S-02）。 */
    public int score;

    /**
     * 剩余命数（HUD，需求 S-03）。
     *
     * <p><b>初值是 2，不是 3</b>：asm:2722-2723 {@code lda #$02 / sta NumberofLives}
     * 给的是 2，显示时 asm:1724-1726 会 {@code adc #$01} 加一再画，
     * 所以画面上是「3 条命」。扣命走 {@code dec} + {@code bpl}（asm:2913-2914），
     * 也就是 2→1→0→-1，<b>负数才 Game Over</b>，正好死 3 次结束。
     * 这里若直接写 3，就会变成死 4 次才结束。
     */
    public int lives = 2;

    /**
     * 本关累计死亡次数（<b>自定义规则</b>，非原版字段，原版无对应符号）。
     *
     * <p>只给烟花发数公式用，见 {@link #stepGameTimerFireworks}。在 {@link #killPlayer()}
     * 里 +1，<b>重生（{@link #respawn()}）不清零</b>——否则「死过一次就再也扣不到分」，
     * 这个惩罚项等于白设。换关时随新 {@code World} 实例自然归零。
     */
    public int deaths;

    /**
     * 本关累计消灭敌人数（<b>自定义规则</b>，非原版字段）。
     *
     * <p>口径是「敌人被永久消灭」，用 {@link Enemy#defeated()} 判定，所以
     * <b>踩出龟壳不算</b>（那只是缩壳，之后还能再打）而踩死 Goomba 算。
     * 同样只在换关时归零。
     */
    public int killCount;

    /**
     * 连踩计数 = 原版 {@code StompChainCounter}（{@code $0484}）。
     * 每踩一个 +1（asm:11503），玩家落地即清零（asm:12021）。
     */
    public int stompChainCounter;

    /**
     * 壳连撞计数<b>不在这里</b>——原版 {@code ShellChainCounter}（{@code $0492}）与
     * {@code Enemy_State} 同段、按敌人槽下标寻址，每只壳各记各的，所以它落在
     * {@link Koopa#shellChainCount()} 里；计分入口见 {@link #awardShellChainKill}。
     *
     * <p>分值控制码 = {@code $04 + 计数}（asm:11650 {@code adc #$04}），
     * 于是同一只壳连撞依次是 400/500/800/1000/2000/4000/5000/8000。
     */

    /**
     * 上一帧处于「已接触」状态的敌人对，照 asm:11580-11598 的 {@code Enemy_CollisionBits}。
     *
     * <p>原版用意：两只敌人叠在一起时，每帧都判交会每帧都掉头一次 → 原地抖动。
     * 所以接触<b>首次</b>成立时置位并处理，之后直到分离都不再处理。
     * 唯一例外是滑行壳（{@code Enemy_State} 的 d7 置位）——它要每帧吃掉重叠的敌人，
     * 见 asm:11576-11578 的 {@code ora Enemy_State,y / and #%10000000 / bne YesEC}。
     *
     * <p>键用对象身份而非敌人的列表下标：{@code enemies} 会随击杀增删，
     * 下标不稳定。每帧重建，自然清掉已移除的敌人。
     */
    private final Map<Enemy, Set<Enemy>> enemyContacts = new IdentityHashMap<>();

    /** 是否已通关（旗杆演出走完，或触到斧头）。 */
    public boolean levelComplete;

    /**
     * 游戏引擎子程序号，照 asm:5470 {@code GameRoutines} 表。
     *
     * <p>原版用这一个字节决定「这一帧跑哪段玩家控制逻辑」。它同时是两处门控的依据：
     * <ul>
     *   <li>asm:6441 {@code RunGameTimer}：子程序号 &lt; {@link #SUB_CTRL_THRESHOLD} 时
     *       计时器<b>完全不递减</b>（过关演出期间时间冻住）；</li>
     *   <li>asm:11897 {@code PlayerCtrlRoutine} 是常规物理的入口。</li>
     * </ul>
     */
    public static final int SUB_CTRL_THRESHOLD = 8;

    /** 常规玩家控制，asm:5470 表下标 8 {@code PlayerCtrlRoutine}。 */
    public static final int SUB_PLAYER_CTRL = 8;

    /** 旗杆下滑，asm:5470 表下标 4 {@code FlagpoleSlide}。 */
    public static final int SUB_FLAGPOLE_SLIDE = 4;

    /** 走向城堡，asm:5470 表下标 5 {@code PlayerEndLevel}。 */
    public static final int SUB_PLAYER_END_LEVEL = 5;

    /** 受伤闪烁，asm:5470 表下标 $0a {@code PlayerInjuryBlink}。 */
    public static final int SUB_PLAYER_INJURY_BLINK = 0x0a;

    /** 死亡下坠，asm:5470 表下标 $0b {@code PlayerDeath}（asm:11434 KillPlayer 写入）。 */
    public static final int SUB_PLAYER_DEATH = 0x0b;

    /** 扣命重进，asm:5470 表下标 $06 {@code PlayerLoseLife}（asm:5654 写入）。 */
    public static final int SUB_PLAYER_LOSE_LIFE = 0x06;

    /** 侧面横管进入，asm:5481 跳转表 {@code dc.w SideExitPipeEntry}。 */
    public static final int SUB_SIDE_PIPE_ENTRY = 0x02;

    /** 竖管下钻 / 换区，asm:5482 {@code dc.w VerticalPipeEntry}。 */
    public static final int SUB_VERTICAL_PIPE_ENTRY = 0x03;

    /** 换区后的入场过场（从管里升出来），asm:5486 {@code dc.w PlayerEntrance}。 */
    public static final int SUB_PLAYER_ENTRANCE = 0x07;

    /** 下钻管的换区计时器初值，asm:12280 {@code sta ChangeAreaTimer}。 */
    static final int PIPE_ENTRY_TIMER = 0x30;

    /**
     * 横管换区计时器初值，asm:12118 {@code AreaChangeTimerData: dc.b $a0, $34}。
     * 下标 0 用于相机停在首屏（{@code ScreenLeft_PageLoc == 0}），1 用于其余情况。
     */
    static final int[] AREA_CHANGE_TIMER_DATA = {0xa0, 0x34};

    /** 从管里升起的高度上限，asm:5519-5522（{@code cmp #$91 / bcc PlayerRdy}）。 */
    static final int PLAYER_ENTRANCE_RISE_LIMIT = 0x91;

    /**
     * 初次捕获平台的竖直容差（像素），见 {@link #stepPlatformStand()}。
     *
     * <p><b>只在「还没站上台」时用</b>：脚底跨过台面的那一帧要被判到，又不能把台面上方
     * 半屏的玩家吸过来。站上去之后改走粘滞跟踪，不再重判这个容差——理由见
     * {@link #playerStandingOn}。
     */
    static final int PLATFORM_STAND_TOLERANCE = 8;

    /**
     * 玩家当前站着的平台，对应原版 asm:10712 {@code PlatformCollisionFlag} 的粘滞语义。
     *
     * <p><b>为什么必须粘滞</b>：原版判上之后会把「落在哪块台」记进
     * {@code PlatformCollisionFlag,x}（asm:11710 {@code LargePlatformCollision}），
     * 之后每帧由平台自己的移动例程无条件按台面重新摆位（asm:10742
     * {@code PositionPlayerOnVPlat}）。本作早期版本改成每帧都用「脚底离台顶 ≤8px」
     * 重新判一次，对竖直摆动的 {@code $25} 会坏：台顶一帧移 3px，只要漏判一帧，
     * {@code vy} 就从 0 起算、几帧内差值越过 8px，<b>此后永久脱钩</b>。
     * 实测 1-3 开头的 {@code $25}：站 163 帧后从差值 -2 开始脱钩，vy 涨到 3，
     * 最终脚底 1125 而台顶 160，玩家掉出屏幕。
     *
     * <p>粘滞的解除条件只有三个：主动起跳（{@code vy < 0}）、走出台子水平范围、
     * 台子失效（被回收或不在 {@code enemies} 里）。
     */
    private Platform playerStandingOn;

    /**
     * 传输区管道按玩家 X 选目标世界，asm:1683 {@code WarpZoneNumbers}。
     *
     * <p>三项各占 4 字节：左管 / 中管 / 右管 / 填充。值要减一才是 0 基世界号。
     * 第一行（世界 1）是 {@code $04,$03,$02}，即 1-2 的左管去 4、中管去 3、右管去 2。
     */
    static final int[] WARP_ZONE_NUMBERS = {
        0x04, 0x03, 0x02, 0x00,
        0x24, 0x05, 0x24, 0x00,
        0x08, 0x07, 0x06, 0x00,
    };

    /** asm:2820 {@code AltYPosOffset: dc.b $08, $00}：进入方式 ≥2 时的 Y 表下标。 */
    static final int[] ALT_Y_POS_OFFSET = {0x08, 0x00};

    /** 竖管管口（可进入）的左半 / 右半 metatile，asm:12277-12278 的 {@code $10/$11}。 */
    static final int PIPE_METATILE_LEFT = 0x10;
    static final int PIPE_METATILE_RIGHT = 0x11;

    /** 横管下口 metatile（水下 / 陆地），asm:12110-12113 的 {@code $6c/$1f}。 */
    static final int SIDE_PIPE_BOTTOM = 0x6c;
    static final int SIDE_PIPE_BOTTOM_WATER = 0x1f;

    /**
     * 死亡初速，asm:11432-11433 {@code lda #$fc / sta Player_Y_Speed}。
     *
     * <p>有符号 -4，即「先向上弹 4 像素/帧」——这就是原版死掉时尸体轻轻一抖的来源。
     */
    public static final int DEATH_KICK_VY = -4;

    /**
     * 死亡后「尸身静默」的门限，asm:5768-5770 {@code lda TimerControl / cmp #$f0 / bcs ExitDeath}。
     *
     * <p>主计时控制从 {@code $ff} 每帧减 1，减到 {@code $f0} 前不跑任何物理，
     * 所以死亡后约 15 帧画面是定格的，之后才开始下落。
     */
    public static final int DEATH_FREEZE_BOUND = 0xf0;

    /**
     * 判「已掉出画面」的 y 下限（像素）。<b>两档，取决于死因</b>。
     *
     * <p>asm:5626-5648 {@code PlayerHole}：
     * <pre>
     * ldy #$04 / sty $07        ; 默认门限 = $04
     * ...
     * HoleDie: inx              ; 掉坑 / 时间到才走到这里
     * ...
     * HoleBottom: ldy #$06
     *             sty $07       ; 掉坑把门限抬到 $06
     * ChkHoleX: cmp $07         ; Player_Y_HighPos vs $07
     * </pre>
     * 撞敌死亡时子程序已是 {@code $0b}，{@code cpy #$0b / beq ChkHoleX} 直接跳过
     * {@code HoleBottom}，所以门限<b>保持 $04</b>；只有掉坑才用 {@code $06}。
     *
     * <p>两者都取 {@code $06} 会让撞敌死亡多等 512px 下坠（约 2.5 秒），
     * 死亡到重生的节奏明显拖沓。
     *
     * <p><b>换算成像素时必须减 1</b>：{@code Player_Y_HighPos} 从 1 起算（1 = y 在 0..255），
     * 不是「y 的高位字节」。故 HighPos &gt;= $04 等价于 y &gt;= 3×256 = 768px，
     * 直接写成 4×256 = 1024px 会晚 256px（约 21 帧）才触发重生——
     * 实测原版 1-1 掉坑在 y=772（HighPos=4）当帧就切去扣命。
     */
    public static final int DEATH_FALL_LIMIT_PX = 3 * 256;

    /** 掉坑的门限，asm:5646-5648 {@code HoleBottom: ldy #$06}，比撞敌死亡多等 2 屏（$06 → 5×256 = 1280px）。 */
    public static final int DEATH_FALL_LIMIT_HOLE_PX = 5 * 256;

    /** 本次死亡的 y 门限，由死因决定（撞敌/时间到 768，掉坑 1280）。 */
    private int deathFallLimitPx = DEATH_FALL_LIMIT_PX;

    /**
     * 受伤无敌计时初值，asm:11410-11411 {@code lda #$08 / sta InjuryTimer}。
     *
     * <p>单位不是帧：它属区间计时器，每 21 帧才减 1，故 8 个单位约 168 帧（≈2.8 秒）。
     */
    public static final int INJURY_TIMER_INIT = 8;

    /** 主计时控制初值，asm:11419-11420 {@code ldy #$ff / sty TimerControl}。 */
    static final int TIMER_CONTROL_INIT = 0xff;

    /** 闪烁前段的冻结上界，asm:5747 {@code cmp #$f0}：主计时控制 ≥ 此值时玩家操作被冻结。 */
    static final int BLINK_FREEZE_BOUND = 0xf0;

    /** 闪烁收尾的精确时刻，asm:5749 {@code cmp #$c8}。 */
    static final int BLINK_END = 0xc8;

    /** 区间计时器重置值，asm:793 {@code lda #$14}。 */
    static final int INTERVAL_TIMER_CTRL = 0x14;

    /**
     * 点数控制码 → 实际分值。
     *
     * <p>原版不直接存分，存的是「往第几位加几」（asm:1279 {@code ScoreUpdateData}），
     * 高位是分数位、低位是加数；再配合 asm:1263 {@code FloateyNumTileData} 的显示文本，
     * 可逐项对出这张表。第 {@code $0b} 档不是分数而是 1UP（asm:1299-1303），故不在此表。
     */
    static final int[] FLOATEY_POINTS = {0, 100, 200, 400, 500, 800, 1000, 2000, 4000, 5000, 8000};

    /**
     * 当前子程序号，初值即入场帧 {@link #SUB_PLAYER_ENTRANCE}。
     *
     * <p>原版进关后 {@code GameEngineSubroutine} 被置为 {@code $07}（asm:5520-5524
     * {@code PlayerRdy} 之外的入口路径都由 asm:2669 一带的 {@code jmp PlayerEntrance} 起头），
     * 于是<b>关卡的第一帧不跑玩家物理</b>：{@code PlayerEntrance} 走到 {@code PlayerRdy}
     * 那一支只做三件事——把子程序置回 {@code $08}、{@code PlayerFacingDir} 置 1、清
     * {@code AltEntranceControl}/{@code DisableCollisionDet}/{@code JoypadOverride}。
     *
     * <p>这一帧必须留：RAM 实测 1-1 开局 {@code $0e}(ges)=7、下一帧该帧末才变 8；
     * 随之 {@code $45}(Player_MovingDir) 在头两帧都停在 BSS 初值 0，到第一次真正跑
     * {@code X_Physics} 那帧才因 {@code facing(1) != moving(0)} 吃到 $0130 的双倍加速。
     * 少了这一帧，本作会把双倍档提前一帧，从第 3 帧起 xsub 恒超前 152。
     */
    public int gameEngineSubroutine = SUB_PLAYER_ENTRANCE;

    /**
     * 替代进入方式（原版 {@code AltEntranceControl}，$0752）：
     * 0 = 常规 / 0 号起点，1 = 竖管，2 = 从横管或藤升起，3 = 从藤上下来。
     *
     * <p>两处语义都靠它：asm:2851-2860 用它选起始坐标（X 用它的值作 {@code PlayerStarting_X_Pos}
     * 下标，≥2 时 Y 的下标改取 {@code AltYPosOffset}），asm:2669-2673 用它决定换区后
     * 起始屏是 {@code EntrancePage}（非 0）还是 {@code HalfwayPage}（0）。
     */
    public int altEntranceControl;

    /**
     * 进入页（原版 {@code EntrancePage}）：换区后从哪一屏开始。
     *
     * <p>它不是只读常量：对象流的行 $0e 每读到一次就改写一次（asm:8022-8040），
     * 所以「从奖励区出来回到主区第 10 屏」不是特例代码，而是奖励区自己的流里写着
     * 回主区的 {@code AreaPointer} 与 {@code EntrancePage}。
     */
    public int entrancePage;

    /** 换区计时器（原版 {@code ChangeAreaTimer}，$06de）。归零即换区。 */
    public int changeAreaTimer;

    /** 传输区下钻时选定的目标（asm:12318-12326 写好后等计时器归零才生效）。 */
    private AreaChange warpTarget;

    /**
     * 当前区编号（原版 {@code AreaPointer}，$06d5）。初值取 {@link Level#areaPointer()}，
     * 之后每帧与 {@link EnemySpawner} 解析行 $0e 的结果同步（asm:8022-8040）。
     */
    public int areaPointer;

    /**
     * 挂起的换区请求；非空即表示「本区已结束，请按这个目标重建 World」。
     *
     * <p>与 {@link #areaComplete} 同一套分工：{@code World} 刻意不做自我重建
     * （要连带处理事件游标、配乐线程），只把目标算好，由 UI 层换对象。
     */
    public AreaChange pendingAreaChange;

    /**
     * 换区目标：换到哪个区、以什么方式进入。
     *
     * <p>对应原版 asm:5711-5717 {@code ChgAreaPipe/ChgAreaMode} 定下的三个变量
     * （{@code AltEntranceControl} + {@code AreaPointer} + {@code EntrancePage}）。
     */
    public static final class AreaChange {
        /** 目标世界，1 基。 */
        public final int world;
        /** 目标关卡号，1 基（奖励区沿用来源关的 stage）。 */
        public final int stage;
        /** 目标区编号（原版 {@code AreaPointer}）。 */
        public final int areaPointer;
        /** 进入页（原版 {@code EntrancePage}）。 */
        public final int entrancePage;
        /** 进入方式（原版 {@code AltEntranceControl}）。 */
        public final int altEntranceControl;
        /** 新区的 {@code Hidden1UpFlag}：传输区跳关会强制置位（asm:12322）。 */
        public final boolean hidden1UpFlag;

        public AreaChange(int world, int stage, int areaPointer, int entrancePage,
                          int altEntranceControl, boolean hidden1UpFlag) {
            this.world = world;
            this.stage = stage;
            this.areaPointer = areaPointer;
            this.entrancePage = entrancePage & 0x1f;
            this.altEntranceControl = altEntranceControl & 0x03;
            this.hidden1UpFlag = hidden1UpFlag;
        }

        @Override
        public String toString() {
            return "AreaChange{" + world + "-" + stage + " ptr=$"
                    + Integer.toHexString(areaPointer) + " page=" + entrancePage
                    + " alt=" + altEntranceControl + "}";
        }
    }

    /**
     * 通关演出阶段，照 asm:5811 {@code FlagpoleSlide} / asm:5826 {@code PlayerEndLevel}。
     *
     * <p>{@code NONE} 走常规物理；{@code SLIDE} 挂杆下滑；{@code WALK} 强制右行走向城堡；
     * {@code DONE} 已通关。
     */
    public enum ExitPhase { NONE, SLIDE, WALK, DONE }

    public ExitPhase exitPhase = ExitPhase.NONE;

    /**
     * 城堡关通关演出（VictoryMode）的任务号，照 asm:1113 {@code VictoryMode} +
     * asm:1123 {@code VictoryModeSubroutines} 的跳表。
     *
     * <p>原版用 {@code OperMode = 2}（{@code VictoryModeValue}）与 {@code OperMode_Task}
     * 两级索引；本移植只复刻城堡关这条路径，所以用单个枚举表达，序号与汇编跳表一一对应：
     * <pre>
     * 0 BRIDGE_COLLAPSE  OperMode_Task=0，塌桥期间不跑敌人（asm:1116 beq AutoPlayer）
     * 1 SETUP            SetupVictoryMode    (asm:1135)
     * 2 WALK             PlayerVictoryWalk   (asm:1145)
     * 3 MESSAGES         PrintVictoryMessages(asm:1175)
     * 4 END_WORLD        PlayerEndWorld      (asm:1232)
     * </pre>
     *
     * <p>{@link #NONE} 表示没进演出（旗杆关不走这条路）。
     */
    public enum VictoryTask { NONE, BRIDGE_COLLAPSE, SETUP, WALK, MESSAGES, END_WORLD }

    /** 当前通关演出任务号。 */
    public VictoryTask victoryTask = VictoryTask.NONE;

    /**
     * 演出终点页，照 asm:1137-1139：{@code ScreenRight_PageLoc + 1}。
     *
     * <p>原版页号 = 世界坐标 / 256；玩家走到这一页且横向位置越过 {@code $60} 就停步。
     */
    public int destinationPageLoc;

    /** 原版 {@code VictoryWalkControl}（asm:1147）：非 0 表示这一帧要往右走。 */
    public int victoryWalkControl;

    /** 原版 {@code PrimaryMsgCounter} / {@code SecondaryMsgCounter}（asm:1179-1180）。 */
    public int primaryMsgCounter;
    public int secondaryMsgCounter;

    /** 原版 {@code WorldEndTimer}（asm:1225-1226）：倒计时到 0 才切世界。 */
    public int worldEndTimer;

    /** 选关标志，照 asm:1252-1254 {@code WorldSelectEnableFlag}；通关后按 B 置起。 */
    public boolean worldSelectEnabled;

    /** 打完全部 8 个世界（asm:1237-1240 的 world 8 分支）。 */
    public boolean gameComplete;

    /**
     * 升旗与结算状态机，照 asm:10453 {@code RunStarFlagObj} 的 {@code StarFlagTaskControl}。
     *
     * <p>五步与汇编的一一对应（asm:10461-10466 的跳表顺序）：
     * <pre>
     * 0 IDLE        StarFlagExit            什么都不做，等 PlayerEndLevel 把它置成 1
     * 1 FIREWORKS   GameTimerFireworks      按游戏时间末位决定烟花发数
     * 2 TIME_SCORE  AwardGameTimerPoints    剩余时间每 4 帧换 1 格、加 50 分
     * 3 RAISE_FLAG  RaiseFlagSetoffFWorks    旗子每帧升 1 像素到 Y=$72，然后点烟花
     * 4 DELAY_END   DelayToAreaEnd          等终点音乐播完
     * 5 NEXT_AREA   关卡切换                asm:5852 RdyNextA 起
     * </pre>
     */
    public enum FlagTask { IDLE, FIREWORKS, TIME_SCORE, RAISE_FLAG, DELAY_END, NEXT_AREA }

    /** 当前升旗状态。 */
    public FlagTask flagTask = FlagTask.IDLE;

    /**
     * 星旗当前 y（像素）。初始 {@code $90}，照 asm:3760
     * {@code lda #$90 / sta Enemy_Y_Position,x}（{@code StarFlagObject} 创建处）。
     *
     * <p><b>注意它与旗杆上的三角旗不是同一个对象</b>：本字段对应
     * {@code StarFlagObject}，画在<b>城堡</b>位置（X 取城堡对象坐标，asm:3750
     * {@code GetAreaObjXPosition}），通关后从 {@code $90} 升到 {@code $72}。
     * 旗杆上那面随玩家下滑的三角旗是 {@code FlagpoleFlagObject}，见
     * {@link #poleFlagY}。
     */
    public int flagY = FLAG_Y_START;

    /** 星旗升起顶点，asm:10521 {@code cmp #$72}。 */
    public static final int FLAG_Y_TOP = 0x72;

    /** 星旗初始高度，asm:3760 {@code lda #$90}。 */
    public static final int FLAG_Y_START = 0x90;

    /**
     * 旗杆上三角旗（{@code FlagpoleFlagObject}）的当前 y（像素）。
     *
     * <p>初始 {@code $30}，asm:3983-3984 {@code lda #$30 / sta Enemy_Y_Position+5}
     * （{@code FlagpoleObject} 建造旗杆时顺带建这面旗）。玩家挂杆下滑期间它跟着
     * <b>下移</b>（asm:6601-6603 {@code adc #$01}），到 {@link #POLE_FLAG_Y_END}
     * 或玩家滑到 {@code $a2} 后停住（asm:6592-6597）。
     *
     * <p>方向与星旗相反：三角旗是「抓着往下滑」，星旗是「往上升」。
     */
    public int poleFlagY = POLE_FLAG_Y_START;

    /** 三角旗下移终点，asm:6593 {@code cmp #$aa}。 */
    public static final int POLE_FLAG_Y_END = 0xaa;

    /** 三角旗初始高度，asm:3984 {@code lda #$30}。 */
    public static final int POLE_FLAG_Y_START = 0x30;

    /** 玩家滑到这个高度后三角旗不再下移，asm:6596 {@code cmp #$a2}。 */
    public static final int POLE_FLAG_PLAYER_STOP_Y = 0xa2;

    /**
     * 烟花剩余发数，asm:10470 {@code FireworksCounter}。
     *
     * <p>取值就是游戏时间的<b>末位本身</b>（asm:10467-10478 {@code SetFWC} 把 A
     * 直接存进来）：末位 1 → 1 发、3 → 3 发、6 → 6 发；其余存 {@code $ff}
     * （负数，表示完全不放）。
     */
    public int fireworksCounter;

    /**
     * 星星旗对象的 {@code Enemy_State}，asm:10469-10478 的 {@code ldy #$05/#$03/#$00}
     * 再 {@code sty Enemy_State,x}。
     *
     * <p>它唯一的作用是给 {@link #FIREWORKS_X_POS}/{@link #FIREWORKS_Y_POS} 加偏移，
     * 让「几个烟花」正好用掉表的末尾几项（1 发 → 用最后 1 项，6 发 → 用全部 6 项）。
     * 原版这里写 {@code adc Enemy_State,y} 并自注 "possibly not necessary"。
     */
    public int fireworksState;

    /** 已放出的烟花数（含正在炸的，用于渲染层与自测计数）。 */
    public int fireworksFired;

    /** 正在炸的烟花，照 asm:8628 {@code InitFireworks} 生成的 enemy object。 */
    public final List<Firework> fireworks = new ArrayList<>();

    /** 两发烟花之间的最小间隔，asm:8631 {@code lda #$20 / sta FrenzyEnemyTimer}。 */
    static final int FIREWORKS_INTERVAL = 0x20;

    /** 爆炸位置表，asm:8627 {@code FireworksXPosData}。 */
    static final int[] FIREWORKS_X_POS = {0x00, 0x30, 0x60, 0x60, 0x00, 0x20};

    /** 爆炸位置表，asm:8628 {@code FireworksYPosData}。 */
    static final int[] FIREWORKS_Y_POS = {0x60, 0x40, 0x70, 0x40, 0x60, 0x30};

    /** {@link #FIREWORKS_INTERVAL} 的倒计时。 */
    private int fireworksTimer;

    /**
     * 关卡已完成的结算标志：升旗流程走到 {@link FlagTask#NEXT_AREA} 即可切下一关。
     *
     * <p>由上层（{@code MarioGame}）轮询后重建 {@link World}：
     * 本类不自我替换，因为它持有 {@code final List} 等状态，重建比就地重置更不容易出错。
     */
    public boolean areaComplete;

    /** 切关目标：下一关的 world/stage，{@link #areaComplete} 为 true 时有效。 */
    public int nextWorld;

    public int nextStage;


    /** 是否已 Game Over（命数扣成负数，asm:2914-2918）。 */
    public boolean gameOver;

    /** 旗杆所在列（tile 坐标），无旗杆关卡为 -1。惰性扫描一次。 */
    private int flagpoleColumn = -1;
    private boolean flagpoleScanned;

    /** 城堡关斧头所在列，无斧头为 -1。斧头固定在第 {@link #AXE_ROW} 行。惰性扫描一次。 */
    static final int AXE_ROW = 6;
    private int axeCol = -1;
    private boolean axeScanned;

    /** 计时控制：每 {@link Tuning#GAME_TIMER_CTRL} 帧减 1 个游戏内时间单位。 */
    private int gameTimerCtrl = Tuning.GAME_TIMER_CTRL;

    /**
     * 主计时控制，asm:79 {@code TimerControl = $0747}。
     *
     * <p>非 0 时<b>所有</b>计时器停摆，本值每帧自减（asm:786-789）。受伤闪烁与死亡动画
     * 都靠它冻结时间：受伤时置 {@link #TIMER_CONTROL_INIT}，减到 {@link #BLINK_END}
     * 时由 {@code PlayerInjuryBlink} 收尾归零（asm:5749-5777）。
     */
    public int timerControl;

    /** 不在关卡重进流水线里。 */
    public static final int RELOAD_NONE = -1;

    /** 关卡初始化帧：屏幕左边界归零，玩家坐标不动。 */
    public static final int RELOAD_INIT_AREA_FRAME = 0;

    /** 屏幕例程链首帧：玩家坐标开始读作 0。 */
    public static final int RELOAD_SCREEN_ROUTINE_START = 1;

    /**
     * 屏幕例程链的<b>典型</b>帧数（163），对齐原版 {@code ScreenRoutines} 的
     * {@code ScreenRoutineTask} 推进：
     * <ul>
     *   <li>6 帧：task 0/1/2/3/4（写状态栏、清屏、建关卡数据，单帧即过）；</li>
     *   <li>中间屏窗口：task 7 {@code ResetSpritesAndScreenTimer} 等
     *       {@code ScreenTimer} 从 7 减到 0——<b>不是常数</b>，见
     *       {@link #RELOAD_SCREEN_HOLD_FRAMES}；</li>
     *   <li>1 帧：task 7 真读到 0 的那一帧（{@code MoveAllSpritesOffscreen} + 复位 timer，
     *       再 {@code inc ScreenRoutineTask}）；<b>task 5 不单独占帧</b>——它看到 timer
     *       已是 0 就当场复位并落到 task 6，两帧合一；</li>
     *   <li>16 帧：task 8 {@code AreaParserTaskControl} 12 帧 + task 9/$0a/$0b/$0c 各 1 帧。</li>
     * </ul>
     * 163 = 6 + 140 + 1 + 16 是「{@code ScreenTimer} 复位后第 14 帧就碰上区间计时器节拍」时的值。
     * 链的真实长度随相位浮动（±10 帧），由 {@link #reloadPlaceAt} 逐帧算，
     * 本常量只作参考与文档锚点。
     */
    public static final int RELOAD_SCREEN_ROUTINE_FRAMES = 163;

    /**
     * 中间屏等待的<b>典型</b>帧数（140 = 7 拍 × 20）。
     *
     * <p>为什么不是常数：{@code ScreenTimer}（{@code $07a0}）在 {@code Timers}（{@code $0780}）
     * 里的下标是 {@code $20}，属于<b>区间计时器</b>段，只在
     * {@code IntervalTimerControl}（{@code $077f}）借位那一帧才递减（asm:790-800），
     * 即每 21 帧减 1 格。复位值是 {@code #$07}（asm:1787），所以等待长度 =
     * 「到下一次区间节拍还有几帧」+ 6 × 21，取值 127-147，取决于死在第几帧。
     *
     * <p>硬证据（nes-py 真跑 ROM，逐帧读 {@code $07a0} 与 {@code $077f}；探针做法见
     * {@code tools/oracle_frames.py}）：1-1 一直按右时 {@code ScreenTimer} 在
     * 第 407 行被复位成 7、在第 420/441/…/546 行递减到 0，黑屏段 164 行
     * （本作 163 行——差的那 1 行是本作 {@code IntervalTimerControl} 相位领先 1 帧，
     * 原版的相位是从标题画面一路带过来的，且原版偶尔一帧内跑两轮主循环）。
     * 换成「按右 + 每 60 帧按 A」后原版黑屏掉到 155 行，本作 154 行。
     * 两个脚本、两个场景，本作都稳定短 1 行（right 164/163、jumpright 155/154），
     * 差的那 1 行仍是上面说的 {@code IntervalTimerControl} 相位领先 1 帧。
     * <b>不能用常量对齐</b>：窗口长度 = f(死亡帧在 21 帧区间节拍里的位置)，
     * 把 {@link #RELOAD_SCREEN_HOLD_START} 挪一帧只会把一个脚本对齐、把另一个推开；
     * 两个脚本之间差 9 行也正说明这一点，与链长无关。
     */
    public static final int RELOAD_SCREEN_HOLD_FRAMES = 140;

    /**
     * 链内 {@code DisplayIntermediate}（{@code ScreenRoutineTask = 6}）那一帧：
     * 只做一件事——把 {@code ScreenTimer} 复位成 {@code #$07}。
     */
    public static final int RELOAD_SCREEN_HOLD_START = RELOAD_SCREEN_ROUTINE_START + 5;

    /**
     * 中间屏等待结束（{@code ScreenTimer} 读作 0 的那一行）到摆位行的帧数：<b>21</b>。
     *
     * <p>实测（nes-py 真跑 ROM，逐帧读 {@code $073c ScreenRoutineTask} 与
     * {@code $07a0 ScreenTimer}，1-1 一直按右）：
     * <pre>
     * 行 406  task=6  timer=0   该帧 DisplayIntermediate 执行 jsr ResetScreenTimer
     *                          （asm:1564），timer 置 7、inc ScreenRoutineTask → 7
     * 行 546  timer 减到 0      ScreenRoutines 在本帧比 Timers 早跑，还没看到 0
     * 行 547  task=8           task 7 看到 0（asm:1780-1784）→ 复位 7、task → 8
     * 行 559/560/561/562       task 9 / 0a / 0b / 0c，0c DrawTitleScreen 走
     *                          IncModeTask_B 离开屏幕例程链
     * 行 567  采样 x=40,y=176   摆位
     * </pre>
     * 546 → 567 共 21 行 = 1（task 7 读到 0）+ 12（task 8）+ 4（task 9-0c）
     * + 2（二级初始化）+ 1（游戏核心）+ 1（摆位行自身）。
     * 旧值 19 的分解（「收尾 15 + 二级 2 + 核心 1 + 1」）把 task 8
     * {@code AreaParserTaskControl} 记成 15 帧，实测是 <b>12 帧</b>（547-558），
     * 加上 task 9-0c 各 1 帧、之后还有 5 行，才是 21。
     *
     * <p>少算这 2 帧的可见后果：1-1 一直按右时中间屏只有 161 帧（原版 164），
     * 且每次死亡都少 2 帧，段 2/3 的差分起点逐次前移。
     */
    public static final int RELOAD_HOLD_END_TO_PLACE = 21;

    private static final int RELOAD_SECONDARY_FRAMES = 2;

    /** 二级初始化首帧（{@code SecondaryGameSetup}，2 帧）；相位对齐时的值，实际由 {@link #reloadPlaceAt} 算。 */
    public static final int RELOAD_SECONDARY_START =
            RELOAD_SCREEN_ROUTINE_START + RELOAD_SCREEN_ROUTINE_FRAMES;

    /** 游戏核心首帧（{@code GameCoreRoutine} 刚回来，子程序已置 $07 但还没摆位）。 */
    public static final int RELOAD_CORE_FRAME = RELOAD_SECONDARY_START + RELOAD_SECONDARY_FRAMES;

    /** 摆位帧：坐标回到出生点／半程点，恢复操作（相位对齐时的值，实际见 {@link #reloadPlaceAt}）。 */
    public static final int RELOAD_PLACE_FRAME = RELOAD_CORE_FRAME + 1;

    /**
     * {@link #reloadPlaceAt} 的「还算不出来」哨兵：进流水线时置此值，等中间屏等待
     * 结束那一帧（{@link #stepScreenRoutine()}）才算得出真实摆位帧。
     */
    static final int RELOAD_PLACE_UNKNOWN = Integer.MAX_VALUE;

    /**
     * 关卡重进流水线已过帧数，{@link #RELOAD_NONE} 表示不在流水线里。
     *
     * <p>原版掉一条命后<b>不是当帧重生</b>：{@code PlayerLoseLife}（asm:2907）只扣命，
     * 随后走 {@code ContinueGame → InitializeArea → ScreenRoutines → SecondaryGameSetup →
     * GameCoreRoutine} 一整条重进流水线，中间还要播 140 帧中间屏。
     * 原版 1-1 一直按右、第 400 帧掉坑，用 nes-py 真跑 ROM 逐帧录得：
     * <pre>
     * 400  297/772/185   PlayerHole 判死
     * 401  297/772/185   PlayerLoseLife 扣命（坐标、相机都不动）
     * 402  297/772/0     InitializeArea：屏幕左边界归零
     * 403  0/0/0         ScreenRoutines 首项把玩家坐标清零
     * …    0/0/0         共 164 帧
     * 567  40/176/0      摆回出生点，恢复操作
     * </pre>
     * 本字段就是这条时间轴的下标（0 对应上表的 402 帧）。
     */
    private int reloadElapsed = RELOAD_NONE;

    /** 重进流水线当前阶段，初值 {@link ReloadPhase#NONE}。 */
    private ReloadPhase reloadPhase = ReloadPhase.NONE;

    /**
     * 中间屏计时器，asm:102 {@code ScreenTimer = $07a0}。
     *
     * <p>它的下标在 {@code Timers}（{@code $0780}）里是 {@code $20}，所以和
     * {@link Player#injuryTimer} 一样只在区间节拍那帧递减（每 21 帧 1 格）。
     * 复位值 {@code #$07}（asm:1787 {@code ResetScreenTimer}）。
     */
    private int screenTimer;

    /**
     * 本次重进的摆位帧（{@link #reloadElapsed} 的下标）。
     *
     * <p>不是常数：链内中间屏窗口由 {@link #screenTimer} 决定，长度随区间计时器相位浮动
     * （127-147 帧），所以摆位帧要等窗口结束那帧才算得出来。进流水线时先置
     * {@link #RELOAD_PLACE_UNKNOWN}，等 {@link #stepScreenRoutine()} 算出来。
     */
    private int reloadPlaceAt = RELOAD_PLACE_UNKNOWN;

    /**
     * 死亡当帧记下的相机页号，{@code -1} 表示「没记，按当前相机算」。
     *
     * <p>为什么要单独存一份：原版 asm:2920-2941 {@code PlayerLoseLife} 是<b>扣命那一刻</b>
     * 就拿 {@code ScreenLeft_PageLoc} 跟半程页比、把结论存进 {@code HalfwayPage}；
     * 而 {@code InitializeArea}（asm:2669）在此之后才把屏幕左边界清零。
     * 本作若等到 {@link #respawn()} 再去读相机，读到的永远是被清零后的第 0 页，
     * 半程点重生就永远不会生效（回归用例「越过半程点：相机回到第 5 页」因此变红）。
     */
    private int deathCameraPage = -1;

    /**
     * 区间计时器控制，asm:80 {@code IntervalTimerControl = $077f}。
     *
     * <p>减到负数时，下标超过 {@code $14} 的「区间计时器」才递减一次，随后重置为 {@code $14}
     * （asm:790-795），周期 21 帧。玩家的 {@link Player#injuryTimer} 就是区间计时器。
     */
    int intervalTimerControl = INTERVAL_TIMER_CTRL;

    /**
     * 8 字节伪随机寄存器，asm:259 {@code PseudoRandomBitReg = $07a7}。
     *
     * <p>8 个字节串成环形移位寄存器：NMI 每帧整体右移一位，移入位取
     * {@code bytes[0].d1 XOR bytes[1].d1}（asm:803-816）。种子 {@code $a5} 写在
     * {@code bytes[0]}，其余字节由 {@code InitializeMemory} 清零（asm:694-702）。
     *
     * <p>为什么要复刻：Podoboo 的起跳间隔是 {@code (LSFR & $0f) | $06} 个间隔计时器次
     * （asm:9193-9197）。不复刻就只能自拟随机，实测所有岩浆泡会同步起跳。
     */
    private final int[] pseudoRandom = {0xa5, 0, 0, 0, 0, 0, 0, 0};

    /**
     * 当前 {@link Player#injuryTimer} 的倒数是否由「无敌星」置起。
     *
     * <p>为什么要单独记：原版 {@code InjuryTimer}（{@code $079e}）与
     * {@code StarInvincibleTimer}（{@code $079f}）是<b>两个</b>计时器，这里合用了
     * 一个 {@code injuryTimer} 字段。而 asm:5340-5346 的「星快用完时把区域曲换回来」
     * 只对星生效，受伤无敌（{@code INJURY_TIMER_INIT}）不该触发，所以得有个标志区分。
     */
    boolean starTimerActive;

    /**
     * 连踩容错计时 = 原版 {@code StompTimer}（{@code $0791}）。
     *
     * <p>它是<b>帧计时器</b>（{@code $0791 - $0780 = $11}，下标 ≤ {@code $14}），每帧减 1。
     * 两个作用：踩敌时与连踩计数相加得出点数控制码（asm:11504-11507）；
     * 非零时即使玩家没在下落也允许踩（asm:11389-11390）。
     */
    public int stompTimer;

    /** 本帧入队的事件。渲染层消费后应清空。 */
    public final List<Event> events = new ArrayList<>();

    /**
     * 场上的道具（蘑菇 / 火之花 / 星星 / 1-up），照 asm:7162 {@code PowerUpObjHandler}。
     *
     * <p>原版把它们塞在敌人对象缓冲的第 5 号专用槽（{@code Enemy_ID+5 = PowerUpObject}），
     * 同一时刻只有一件；这里用列表承载，允许同屏多件，语义是超集而非偏离。
     */
    public final List<Item> items = new ArrayList<>();

    /**
     * 场上正在长的藤蔓，照 asm:6681 {@code Setup_Vine} 建的藤对象。
     *
     * <p>原版是敌人对象缓冲里的 {@code $2f} 号对象，靠 {@code VineFlagOffset} 计数：
     * {@code VineHeightData} 两档 {@code $30}/{@code $60} 由该计数选（第一根用 $30）。
     * 本工程用列表承载，不设槽位上限——32 关里出藤的砖只有 5 处（2-1/3-1/5-2/6-2 的
     * {@code $56}，4-2 的 {@code $5b}），不存在槽位竞争。
     */
    public final List<Vine> vines = new ArrayList<>();

    /**
     * 火球的两个专用槽，照 asm:6290-6293 {@code FireballCounter & 1} 选槽。
     *
     * <p><b>为什么是固定两个而不是列表</b>：原版同屏上限就是 2（回合交替复用同一个槽），
     * 用 {@code Fireball[2]} 才能保证「第 3 颗投不出去」这个行为天然成立。
     */
    public final Fireball[] fireballs = {new Fireball(), new Fireball()};

    /** asm:448 {@code FireballCounter}：每投一颗 +1，用 LSB 交替选槽。 */
    public int fireballCounter;

    /**
     * asm:447 {@code FireballThrowingTimer}：投掷动作的显示计时。
     *
     * <p>非 0 时玩家画「投掷」姿势（asm:14492-14499），归零即恢复。
     */
    public int fireballThrowingTimer;

    /** 敌人对象流解析器，逐帧按「进入屏幕右边界」投放敌人（照 asm:7887 ProcessEnemyData）。 */
    private EnemySpawner enemySpawner;

    /**
     * 疯狂子系统：行 13 的 {@code $14/$17/$18} 生成器，另开一条投放通道。
     * 见 {@link Frenzy}——它不占对象流字节，所以必须与 {@link #enemySpawner} 并行存在。
     */
    private Frenzy frenzy;

    /**
     * 包内可见而非 {@code private}：{@code SelfTest} 要直接断言队列/计时器状态
     * （「入队被取消写 0」「计时器未归零时白取一次」这类行为在 enemies 列表上看不出来）。
     */
    Frenzy frenzy() { return frenzy; }

    /**
     * 原版 {@code WarpZoneControl}（$06d6）：0 = 未进入传输区，4/5/6 = 传输区编号。
     * 由对象索引 39 的 {@code ScrollLockObject_Warp} 设定（asm:3567-3577），
     * 之后 {@code VerticalPipeEntry}（asm:5689）靠它把竖管走成「传输管」而非普通进管。
     */
    /** 原版 {@code WarpZoneControl}（$06d6）。包内可见：{@link SelfTest} 直接置位验管道分支。 */
    int warpZoneControl;

    /** 已触发过的传输区入口前缀计数（{@link Level#warpZoneColumns()} 按对象流原序），每处只触发一次。 */
    private int warpZonesTriggered;

    /** 原版 {@code WarpZoneControl}；0 表示本关没有（或还没到）传输区。 */
    public int warpZoneControl() { return warpZoneControl; }

    /**
     * 传输区横幅上三个世界号的 <b>tile 号</b>（左/中/右），供渲染层照抄 asm:1760-1770。
     *
     * <p><b>这些值同时是「世界号 + 1」和「屏幕上的 tile 号」</b>——原版是一份数据两用：
     * {@code PrintWarpZoneNumbers}（asm:1760）把它们直接塞进 VRAM 缓冲当字模号
     * （{@code $04} 就是数字 '{@code 4}' 的 tile），跳关时 {@code GetWNum}（asm:12302）
     * 又把同一个字节 {@code dey} 成世界号用。
     * {@code $24} 因此两义：它既是空格 tile，也是 37-1=36 号世界（minus world）。
     *
     * <p>取 3 个连续字节：原版 {@code lda WarpZoneNumbers,x / inx}（asm:1766-1768）
     * 每轮 {@code inx} 一次、{@code iny} 三次，正好填满三个占位符。
     *
     * @return 长度 3 的 tile 号数组；{@link #warpZoneControl()} 为 0 时返回 {@code null}
     *         （没有传输区，横幅整段不画）。
     */
    public int[] warpZoneNumberTiles() {
        if (warpZoneControl == 0) {
            return null;
        }
        int idx = ((warpZoneControl & 0x03) << 2);      // asm:12289-12292 asl asl
        return new int[] {
            WARP_ZONE_NUMBERS[idx], WARP_ZONE_NUMBERS[idx + 1], WARP_ZONE_NUMBERS[idx + 2],
        };
    }

    /**
     * 循环命令状态机（对象 45）：4-4 / 7-4 / 8-4 的「走错就退回四页」。
     * 见 {@link LoopCommand}——它只管判定，世界这边负责挂标志、算渲染器页号、执行回卷。
     */
    private LoopCommand loopCommand = new LoopCommand();

    /** 已挂过标志的循环命令对象个数（{@link Level#loopColumns()} 按对象流原序）。 */
    private int loopsParsed;

    /** 最近一次回卷落到的 {@code AreaDataOfsLoopback} 值（差分核对用，不参与逻辑）。 */
    private int loopBackOffset = -1;

    /** 包内可见：{@code SelfTest} 要直接驱动状态机做确定性断言。 */
    LoopCommand loopCommand() { return loopCommand; }

    /** 已回卷次数。 */
    private int loopBacks;

    /** 循环命令回卷次数（差分 / 自测用）。 */
    public int loopBacks() { return loopBacks; }

    /** 最近一次回卷的目标字节偏移（{@link LoopCommand#BACK_OFFSET}），未回卷为 -1。 */
    public int loopBackOffset() { return loopBackOffset; }

    /**
     * 渲染器领先相机的像素量（原版 {@code CurrentPageLoc} 与 {@code ScreenLeft_X_Pos} 的差）。
     *
     * <p><b>实测值</b>：`tools/oracle_frames.py` 的同款 nes-py 通道（探针见
     * {@code tools/oracle_parser_page.py}）跑 1-1「右跑+周期跳」6000 帧，逐帧读原版 RAM
     * {@code CurrentPageLoc=$0725} 与相机左缘 {@code ScreenLeft_PageLoc/$071a +
     * ScreenLeft_X_Pos/$071c}，用 {@code floor((camX + K)/256)} 拟合：K=374 命中
     * 5999/6000 帧（唯一反例是相机滚到 camX=394 那一帧，解析器落后 1 列，随后自纠）。
     * 换算成页：{@code CurrentPageLoc} 在 camX∈[0,137] 时是 1，camX=138 跳到 2，
     * camX=395 跳到 3——即「相机页 + 1」只在页内偏移 <138 像素时成立，之后是 +2。
     *
     * <p>机制上也自洽：{@code IncrementColumnPos}（asm:3063-3071）每渲染一列翻一次页，
     * 16 列 = 256 像素；{@code ScrollThirtyTwo}（asm:5366-5377）每累计 $20 像素跑一次
     * {@code AreaParserTaskHandler}（每次两列），故解析器与相机同速、恒定领先一屏多一点。
     * 领先量 374 = 一页 256 + 118，来自开局预解析（缓冲两屏）。
     */
    static final int PARSER_LEAD_PX = 374;

    /**
     * 原版 {@code CurrentPageLoc}（$0725）：渲染器当前正在解算的页。
     *
     * <p>本工程整关预解码、没有流式页面指针，用实测的线性关系反推
     * （见 {@link #PARSER_LEAD_PX}）：{@code (相机左缘 + 374) >>> 8}。
     * 循环命令的门控页（{@link LoopCommand#PAGE}）比的是这个量，不是相机页——
     * 两者相差 118 像素（7 格多），直接拿相机页去比会让回环判定晚大半个屏。
     */
    public int parserPage() { return (camera.leftBound() + PARSER_LEAD_PX) >>> 8; }

    /**
     * 原版 {@code CurrentColumnPos}（$0726）：解析器在本页内的列号（0-15）。
     *
     * <p>原版 {@code IncrementColumnPos} 每列 +1、低 4 位归零时翻页，所以
     * 「列号 0」等价于「解析器刚跨进这一页、还没解下一列」。相机静止时它就一直停在 0
     * （实测 1-1 在 camX∈[138,176] 停留了 39 帧列号都是 0），这正是循环命令门控
     * 能持续判定的窗口。
     */
    public int parserColumn() { return ((camera.leftBound() + PARSER_LEAD_PX) & 0xff) >>> 4; }

    /**
     * 包内可见：{@code SelfTest} 要断言回卷把敌人流清零重解（{@link EnemySpawner#offset()}）。
     * 原版对应 {@code EnemyDataOffset} 清零，见 asm:7806-7808。
     */
    EnemySpawner enemySpawner() { return enemySpawner; }

    /** 帧计数器。从 0 开始，每帧 +1。 */
    private int frame;

    /** 上一帧输入，用于算「按下沿」。 */
    private Input prevInput = Input.NONE;

    /** 本帧输入。 */
    private Input currentInput = Input.NONE;

    /**
     * 玩家出生横坐标表，asm:2816-2818 {@code PlayerStarting_X_Pos}。
     * 下标就是 {@code AltEntranceControl}（asm:2851-2857）：常规进入取 0 → $28，
     * 竖管换区取 1 → $18，横管/藤取 2 → $38。
     */
    private static final int[] PLAYER_START_X = {0x28, 0x18, 0x38, 0x28};

    /**
     * 玩家出生纵坐标表，asm:2823-2826 {@code PlayerStarting_Y_Pos}。
     * 原版按 {@code PlayerEntranceCtrl} 取下标（asm:2851-2860）。
     * 1-1 的头字节是 $50（asm:4957），d5-d3 = 2 → $b0，即站在地面上沿。
     */
    private static final int[] PLAYER_START_Y = {0x00, 0x20, 0xb0, 0x50, 0x00, 0x00, 0xb0, 0xb0, 0xf0};

    public World(Level level) {
        this(level, true);
    }

    /**
     * @param pendingHidden1Up 解码这一关时传入的 {@code Hidden1UpFlag}（见
     *                         {@link LevelLoader#load(int, int, boolean)}）。本关若真的
     *                         落了块，标志即视为已被吃掉，{@link #hidden1UpFlag} 归零。
     */
    public World(Level level, boolean pendingHidden1Up) {
        this(level, pendingHidden1Up, 0, 0);
    }

    /**
     * 带「替代进入」的构造：管道换区后按 {@code AltEntranceControl} 摆位并从管里升出来。
     *
     * @param altEntranceControl 原版 {@code AltEntranceControl}（$0752），0 = 常规进入
     * @param entrancePage       原版 {@code EntrancePage}，换区后从这一屏开始
     */
    public World(Level level, boolean pendingHidden1Up, int altEntranceControl, int entrancePage) {
        this.level = level;
        this.tileMap = level.tileMap();
        this.camera = new Camera(level.scrollLockType(), level.scrollLockColumns());
        this.player = new Player();
        this.hidden1UpFlag = pendingHidden1Up && !level.hasHidden1UpBlock();
        this.altEntranceControl = altEntranceControl & 0x03;
        this.entrancePage = entrancePage & 0x1f;
        this.areaPointer = level.areaPointer() >= 0
                ? level.areaPointer()
                : LevelLoader.areaPointer(level.world(), level.stage());
        placePlayerAtStart(level.playerEntrance());
        if (this.altEntranceControl != 0) {
            // asm:2669-2673 InitializeArea：AltEntranceControl 非零时用 EntrancePage 当起始屏，
            // 为零时用 HalfwayPage（关卡刚开始时为 0，故不必单独处理）。
            camera.setLeftBound(this.entrancePage << 8);
            // asm:5494 PlayerEntrance：换区后先进场过场（从管里升出来），再交还常规控制。
            gameEngineSubroutine = SUB_PLAYER_ENTRANCE;
        }
        // worldNumber 要 0 基：asm:8030-8033 拿它与行 $0e 第三字节的高 3 位比，
        // 原版那个比较对着的是 WorldNumber（1-1 时为 0）。此前传的是 1 基的
        // level.world()，于是世界 1 永远采纳不到本世界的行 $0e——奖励区「从哪来回哪去」
        // 的指针因此对不上，管道换区会把玩家原地重载（$25 → $25）。
        this.enemySpawner = new EnemySpawner(enemyData(level), level.world() - 1);
        this.frenzy = new Frenzy(level.frenzySchedule());
        this.timeLeft = level.timeLimit();
        spawnPiranhaPlants(level);
        applyAreaFlags();
        // 构造完就选一次帧：gfxOffset 的 0 值是「大玩家走路帧 1」，
        // 若不初始化，第一帧渲染会闪出一个大 Mario（小 Mario 本该只有下半身）。
        player.stepTransformGraphics(0);
    }

    /**
     * 按关卡区域类型设置玩家的「泳态」等区域相关标志。
     *
     * <p>原版在 {@code InitializeArea} 里按 {@code AreaType} 置 {@code SwimmingFlag}：
     * 类型 0（水下）置 1，其余置 0。本移植的 {@link Player} 早已实现整套泳姿与泳池
     * 物理（{@link Player#swimming} 参与起跳档位、上升力、泳姿选帧），但此前<b>全代码库
     * 从未把它置为 true</b>，导致 2-2、7-2 等水下关实际仍按陆地物理跑。
     *
     * <p>必须在两个时机都调用：<b>构造</b>与<b>重生</b>——{@link Player#resetForRespawn()}
     * 会把 {@code swimming} 清成 false，若重生后不重新置位，水下关死一次就变回陆地物理。
     */
    private void applyAreaFlags() {
        player.swimming = level.background() == Level.Background.UNDERWATER;
    }

    /**
     * 按关卡头的进入方式放置玩家，照 asm:2851-2860。
     *
     * <p>缺了这一步，{@link Player} 的 x/y 停在默认值 0，玩家会被画在屏幕左上角、
     * 并且卡在天空里落不下来——这一条是「画面完全不像原版」的直接原因之一。
     */
    private void placePlayerAtStart(int entranceCtrl) {
        int alt = altEntranceControl & 0x03;
        // asm:2851-2855：X 的下标恒取 AltEntranceControl；进入方式为 0/1 时 Y 的下标取
        // PlayerEntranceCtrl，否则改用 AltYPosOffset-2,y（2 → $08 从管里升起，3 → $00 从藤上下来）。
        int row = (alt == 0 || alt == 1)
                ? PLAYER_START_Y[clampIndex(entranceCtrl, PLAYER_START_Y.length)]
                : PLAYER_START_Y[ALT_Y_POS_OFFSET[alt - 2]];
        // asm:2669-2673：起始屏只对替代进入有效（常规进入恒为 HalfwayPage）。
        int page = (alt == 0) ? 0 : entrancePage;
        player.x = Fixed.of((page << 8) + PLAYER_START_X[alt], 0);
        player.y = Fixed.of(row, 0);
    }

    private static int clampIndex(int idx, int len) {
        return (idx >= 0 && idx < len) ? idx : 0;
    }

    /** 每个可进入竖管上的食人花；1-1 不长（asm:3851-3853）。 */
    public static final boolean PIRANHA_IN_1_1 = false;

    /**
     * 给每根可进入的竖管放一朵食人花。
     *
     * <p>依据 asm:3844-3884 {@code VerticalPipe}：食人花不来自敌人对象流，而是画管时
     * 顺手 {@code InitPiranhaPlant} 建出来的。三条门槛照抄：
     * 只在<b>可进入</b>的管上长（装饰管 {@code IDX_PIPE_DECO} 不长）、
     * <b>1-1 永远不长</b>（{@code lda AreaNumber / ora WorldNumber / beq}）、
     * 敌人槽满 5 个时跳过（本工程不设槽上限，见类注释的已知偏差）。
     *
     * <p>X 取管的第一列 ×16 再 {@code +8}（asm:3862-3865 让花落在 2 列宽管中间），
     * Y 取管口行 ×16 加状态栏 32px（asm:4312 {@code GetAreaObjYPosition}）。
     *
     * <p><b>与「5 个敌人槽」的关系（已知偏差）</b>：原版还会查
     * {@code FindEmptyEnemySlot}（asm:3898），没空槽就跳过这根管；而槽位之所以能腾出来，
     * 靠的是敌人出屏后 {@code Enemy_Flag} 清零。本工程没有「出屏即释放」这一步，
     * 敌人只在死亡时移出列表，所以若把食人花计入槽位，8-4 的 7 根管会一次占满
     * {@link EnemySpawner#MAX_SLOTS}，敌人对象流再也投放不出来（实测会停在
     * 「7 个敌人、600 帧后仍是 7」）。本文因此<b>不截断</b>：每根可进入的管都长花，
     * 且食人花不计入 {@code slotsUsed}（见 {@link #spawnDueEnemies}）。
     */
    private void spawnPiranhaPlants(Level level) {
        if (!PIRANHA_IN_1_1 && level.world() == 1 && level.stage() == 1) {
            return;
        }
        for (AreaDecoder.PipeSpot p : level.pipes()) {
            enemies.add(new PiranhaPlant(p.column * 16, blockTopPx(p.row)));
        }
    }

    /** 取关卡携带的敌人对象流；缺数据时返回空流（不抛异常，便于无敌人关卡自理）。 */
    private static byte[] enemyData(Level level) {
        List<byte[]> raw = level.rawObjectTable();
        if (raw.size() < 2) {
            return new byte[] {(byte) EnemySpawner.TERMINATOR};
        }
        return raw.get(1);
    }

    public int frame() { return frame; }

    public Input currentInput() { return currentInput; }

    public Input prevInput() { return prevInput; }

    /**
     * 单帧推进。顺序以 02-architecture.md §3 的 10 步为骨架，
     * 另按反汇编补入两处被省略的时序：逐帧计时器（asm:786-800）与受伤闪烁子程序（asm:5745）。
     *
     * @param in 本帧输入，本帧内不可变
     */
    public void step(Input in) {
        // 0. Game Over 之后世界必须停住。
        //    原版走 GameOverMode（asm:2947）把 OperMode 切走，游戏核心子程序不再被调用；
        //    这里若不拦，玩家会带着“已结束”的状态继续下落（实测 y 会一路涨到屏幕外），
        //    计时器也还在掉，画面看起来像卡死。重开由 UI 层按下 Start 键触发。
        if (gameOver) {
            stepInput(in);
            return;
        }
        // 1. 读输入
        stepInput(in);
        // 1.5 计时器递减（主计时控制 + 区间计时器，asm:786-800）
        stepTimers();
        // 1.52 帧计数 +1 —— 位置照 asm:806 `inc FrameCounter`：在计时器之后、
        //      伪随机移位（asm:808-816）与 OperModeExecutionTree 之前。
        //      **不能放到 step 末尾**：`PlayerEnemyCollision` 用 FrameCounter 的 d0 隔帧
        //      （asm:11295-11297 `lda FrameCounter / lsr / bcs NoPUp`，奇数帧直接跳过）。
        //      放末尾会让整帧奇偶反相——ROM 实测（tools/oracle_bbox.py）原版
        //      t=192 时 FrameCounter 为偶并判碰撞、t=191 为奇跳过；本作 t=192 读到 191
        //      就成了奇、反到 t=191 判，1-1 一直按右时玩家停点 295px vs 原版 297px。
        stepFrameCount();
        // 1.55 伪随机寄存器移位（asm:803-816，NMI 每帧做一次）
        stepPseudoRandom();
        // 1.6 受伤闪烁子程序（asm:5745 PlayerInjuryBlink）
        stepInjuryBlink();
        // 1.7 死亡流程：死亡期间其余步骤一律不走，否则敌人/顶块还会继续跑
        if (gameEngineSubroutine == SUB_PLAYER_DEATH) {
            stepDeath();
            return;
        }
        // 1.75 关卡重进流水线（扣命之后、摆回出生点之前的那 165 帧）
        if (reloadPhase != ReloadPhase.NONE) {
            stepReload();
            return;
        }
        if (gameEngineSubroutine == SUB_PLAYER_LOSE_LIFE) {
            stepLoseLife();
            return;
        }
        // 2. 玩家状态机推进（物理积分 → 碰撞解算 → 状态转移）
        //    滚动段（ScrollHandler）不在这一行之后跑，而是由 Player.step 插到「移动」与
        //    「背景碰撞」之间——原版顺序见 World.stepScrollPhase() 的注释。
        scrollPhaseDone = false;
        stepPlayer();
        // 2.5 管道进入与换区（asm:12271 HandlePipeEntry / asm:5684 VerticalPipeEntry /
        //     asm:5706 SideExitPipeEntry / asm:5494 PlayerEntrance）
        stepPipeEntry();
        // 1.7 asm:5625 PlayerHole：掉出屏幕下沿即判死（否则会无限下落）
        checkHoleDeath();
        // 3. 摄像机跟随与锁屏
        stepCamera();
        // 3.5 传输区入口触发（asm:3567-3580 ScrollLockObject_Warp）：设 WarpZoneControl + 杀食人花
        stepWarpZones();
        // 3.6 循环命令门控（asm:7827 ProcLoopCommand）：4-4/7-4/8-4 走错就退回四页。
        //     必须排在 stepScroll 之前——回卷会改相机的左边界。
        stepLoopCommand();
        // 4. 瓦片地图滚动（按摄像机边界裁切）
        stepScroll();
        // 4.5 藤蔓生长并写可攀瓦片（asm:6706 VineObjectHandler）
        stepVines();
        // 6. 玩家×敌人碰撞（asm:9068-9079 RunNormalEnemies 的顺序：包围盒 → 碰撞 → 移动）。
        //    **必须排在 stepEnemies 之前**：原版每帧先拿敌人「本帧还没动」的坐标算包围盒，
        //    判完玩家碰撞才执行 EnemyMovementSubs。若先移动再判，接触点会早一帧
        //    （ROM 实测：1-1 一直按右的第二次死亡，本作在原版前 1 帧判死，停点 295 vs 297）。
        stepEnemyCollision();
        // 6.1 升降台托住玩家（asm:10976-10977 ChkYPCollision -> asm:10742 PositionPlayerOnVPlat）。
        //     排在 stepEnemyCollision 之后：平台不参与伤害判定（overlapsPlayer 恒 false），
        //     只按「脚底落在台面上沿」吸附。
        stepPlatformStand();
        // 5. 敌人逐只推进（各自计时器）
        stepEnemies();
        // 5.5 敌人×敌人碰撞（asm:11547 EnemiesCollision）：滑行壳撞死别的敌人 / 普通敌人互撞掉头。
        //     自己判隔帧，与原版一致（两处都看 FrameCounter 的 d0）。
        stepEnemyVsEnemyCollision();
        // 6.2 浮空数字推进（踩敌得分在 5 帧后才真正落账，asm:1284）
        stepFloateyNums();
        // 6.5 顶块反应（砖块击碎 / 问号块出物 / 金币）
        stepBlockBump();
        // 6.6 顶块表现推进（碎砖飞散 / 空块上弹）
        stepBlockEffects();
        // 6.7 火球投掷与推进（asm:6274 ProcFireball_Bubble，排在敌人推进之后）
        stepFireballs();
        // 7. 道具/特效推进
        stepItems();
        // 8. 实体间碰撞（玩家×敌人、玩家×道具；火球×敌人在 stepFireballs 内）
        stepEntityCollision();
        // 9. 事件入队（音效、计分、HUD 变更）
        stepEvents();
        // 10. 通关判定（旗杆 / 城堡斧头，需求 L-06）
        //     必须排在计时器之前：原版 asm:5334 FlagpoleRoutine 先于 asm:5335 RunGameTimer，
        //     抓杆后子程序号被改成 4，计时器这一帧就直接冻结、不再递减。
        stepLevelExit();
        // 10.5 过关烟花爆炸推进（asm:10410 RunFireworks，独立于升旗状态机）
        stepFireworksBursts();
        // 11. 关卡计时递减
        stepTimer();
    }

    // ---- 以下各步骤拆开，便于自测验证「顺序」，也便于后续按需覆写 ----

    protected void stepInput(Input in) {
        prevInput = currentInput;
        currentInput = in == null ? Input.NONE : in;
    }

    /**
     * 计时器递减，照 asm:783-800。
     *
     * <pre>
     * 主计时控制非 0 → 自减，结果仍非 0 则本帧所有计时器都停摆；
     * 结果归 0 时这一帧照常递减。
     * 区间计时器控制自减到负数 → 区间计时器（含 InjuryTimer）递减一次，控制重置为 $14。
     * </pre>
     *
     * <p>因此普通计时器每帧减 1，受伤无敌计时每 21 帧减 1。
     */
    protected void stepTimers() {
        if (timerControl != 0) {
            timerControl--;
            if (timerControl != 0) {
                return;
            }
        }
        intervalTimerControl--;
        if (intervalTimerControl < 0) {
            intervalTimerControl = INTERVAL_TIMER_CTRL;
            if (player.injuryTimer > 0) {
                player.injuryTimer--;
                // asm:5340-5346：星无敌只剩 $04 时 GetAreaMusic 把区域曲换回来。
                // 条件是「玩家不在屏幕下沿」+区间计时器刚过（本分支即后者）。
                if (starTimerActive && player.injuryTimer == STAR_MUSIC_RESTORE_AT
                        && !playerBelowScreen()) {
                    emit(Event.Type.SOUND, "starmusicend");
                }
                if (player.injuryTimer == 0) {
                    starTimerActive = false;
                }
            }
            // asm:796-800 的区间计时器段（下标 $15-$23，每 $14 帧减 1）。
            // WorldEndTimer = $07a1 落在该段（$07a1-$0780 = $21），因此是每 21 帧减 1。
            // ScreenTimer = $07a0（下标 $20）同在段内，asm 从 x=$23 往下扫，顺序上先于 $21。
            if (screenTimer > 0) {
                screenTimer--;
            }
            if (worldEndTimer > 0) {
                worldEndTimer--;
            }
        }
        // 帧计时器（下标 ≤ $14）：asm:796-799 遇到 0 就跳过，不下溢。
        if (stompTimer > 0) {
            stompTimer--;
        }
        // SideCollisionTimer 在 $0785，相对 Timers 基址 $0780 的下标是 5，
        // 属于帧计时器段，asm:796-799 每帧减 1。
        // 漏掉这一条会永久停住：impedePlayerMove 只要还贴着墙就每帧重置成 $10，
        // 而 Camera.scrollAmount 见非零直接不滚 —— 实测跳过水管后玩家一路走到
        // 屏幕外（screenX 到 591px），摄像机左边界一直停在 131。
        if (player.sideCollisionTimer > 0) {
            player.sideCollisionTimer--;
        }
        stepTransform();
    }

    /**
     * 本帧是否为「区间计时器」的递减帧，照 asm:790-800。
     *
     * <p>{@code IntervalTimerControl} 每帧自减到负数的那一帧，才对下标 {@code $15-$23}
     * 的区间计时器各减 1，然后把控制值重置回 {@code $14}。所以判断方式就是
     * 「本帧刚被重置」——控制值恰为 {@code $14} 的帧只有这一帧。
     *
     * <p>给敌人用的意义：{@code EnemyIntervalTimer}（{@code $0796}）、
     * {@code WorldEndTimer} 等都在这一段里，把它们的倒计时写成「每帧减 1」会快 21 倍。
     */
    public boolean intervalTimerTick() {
        return intervalTimerControl == INTERVAL_TIMER_CTRL;
    }

    /** asm:803-816：8 字节串成环形寄存器，每帧整体右移一位。 */
    private void stepPseudoRandom() {
        // 移入位 = bytes[0].d1 XOR bytes[1].d1（两者都不置或都置则移入 0）。
        boolean carryIn = ((pseudoRandom[0] & 0x02) ^ (pseudoRandom[1] & 0x02)) != 0;
        for (int i = 0; i < pseudoRandom.length; i++) {
            boolean carryOut = (pseudoRandom[i] & 0x01) != 0;
            pseudoRandom[i] = (pseudoRandom[i] >> 1) | (carryIn ? 0x80 : 0x00);
            carryIn = carryOut;
        }
    }

    /**
     * 读伪随机寄存器的一个字节，等价于原版 {@code lda PseudoRandomBitReg,y}。
     *
     * @param slot 字节下标，越界按 8 取模（原版调用点只会用 0-7）
     */
    public int pseudoRandomByte(int slot) {
        return pseudoRandom[Math.floorMod(slot, pseudoRandom.length)];
    }

    /**
     * 变身动画计时，照 asm:14694-14727 {@code HandleChangeSize} 的收尾条件。
     *
     * <p>变大/变小的闪现在 {@link #TRANSFORM_FRAMES} 帧后结束，玩家回到
     * {@link Player.Life#ALIVE}，操作权交还。这期间 {@link #stepPlayer()} 不跑物理，
     * 否则变身的瞬间会被重力/碰撞打断。
     */
    private void stepTransform() {
        if (player.life != Player.Life.TRANSFORMING) {
            return;
        }
        if (transformTimer > 0) {
            transformTimer--;
        }
        if (transformTimer == 0) {
            player.life = Player.Life.ALIVE;
            player.animCtrl = 0;
            player.animTimer = 0;
        }
    }

    /**
     * 受伤闪烁子程序，照 asm:5745 {@code PlayerInjuryBlink}。
     *
     * <p>主计时控制 ≥ {@code $f0} 的前 16 帧冻结玩家操作（asm:5748 {@code ExitBlink}）；
     * 恰好减到 {@code $c8} 时收尾：主计时控制归零、子程序号回到常规控制
     * （asm:5773 {@code DonePlayerTask}）；其余帧照常跑玩家控制。
     */
    protected void stepInjuryBlink() {
        if (gameEngineSubroutine != SUB_PLAYER_INJURY_BLINK) {
            return;
        }
        if (timerControl == BLINK_END) {
            timerControl = 0;
            gameEngineSubroutine = SUB_PLAYER_CTRL;
        }
    }

    /** 受伤闪烁前段是否处于操作冻结（asm:5747-5748）。 */
    public boolean blinkFreezesControl() {
        return gameEngineSubroutine == SUB_PLAYER_INJURY_BLINK
                && timerControl >= BLINK_FREEZE_BOUND;
    }

    protected void stepPlayer() {
        if (gameEngineSubroutine == SUB_VERTICAL_PIPE_ENTRY
                || gameEngineSubroutine == SUB_SIDE_PIPE_ENTRY
                || gameEngineSubroutine == SUB_PLAYER_ENTRANCE) {
            // 管道过场期间不跑常规物理：原版这几种状态下压根不进 PlayerCtrlRoutine
            // （asm:5479 的跳转表直接指向 VerticalPipeEntry / SideExitPipeEntry / PlayerEntrance），
            // 位置由 stepPipeEntry 每帧挪一点，写成「物理照跑」会被重力抢先拉下去。
            return;
        }
        if (exitPhase == ExitPhase.SLIDE) {
            // 滑杆期间位置由 stepLevelExit 逐帧驱动（asm:5811 FlagpoleSlide），
            // 这一帧不跑常规物理，否则下坠与重力会互相打断。
            return;
        }
        // 城堡关 VictoryMode 只有 PlayerVictoryWalk 阶段跑物理（asm:1155 AutoControlPlayer）；
        // 塌桥、SETUP、MESSAGES、END_WORLD 四个阶段原版只画不跑（asm:1120 PlayerGfxHandler）。
        if (victoryTask != VictoryTask.NONE && victoryTask != VictoryTask.WALK) {
            return;
        }
        if (blinkFreezesControl()) {
            // 受伤闪烁前 16 帧：原版直接离开，不跑 PlayerCtrlRoutine（asm:5748）。
            return;
        }
        if (player.life == Player.Life.TRANSFORMING) {
            // 变身闪现存续期间不跑物理（asm:14445 PlayerChangeSizeFlag 置位时
            // PlayerCtrlRoutine 被整段绕过，只留 HandleChangeSize）。
            // 但选帧还得跑，否则闪现会僵在一帧上。
            player.stepTransformGraphics(frame);
            return;
        }
        // 通关演出期间强制右行，等价原版 AutoControlPlayer 写入 #$01（asm:5835）。
        // 上一帧输入同样给演出输入，避免真实的按下沿在这里触发跳跃/暂停。
        // 城堡关 VictoryMode 的 PlayerVictoryWalk（asm:1145）同样靠 AutoControlPlayer
        // 驱动，判定条件与 {@link #needsVictoryWalk()} 一致，因此这一帧就走，不必等下一帧。
        boolean forceWalk = exitPhase == ExitPhase.WALK
                || (victoryTask == VictoryTask.WALK && needsVictoryWalk());
        Input in = forceWalk ? EXIT_WALK_INPUT : currentInput;
        Input prev = forceWalk ? EXIT_WALK_INPUT : prevInput;
        // 未核准时 Player.step 内部会先抛 IllegalStateException
        player.step(in, prev, this);
        // asm:11952/11982/11992/12070 的 CheckForCoinMTiles 命中后，原版就地跳
        // HandleCoinMetatile（asm:12123）：擦掉金币瓦片并记一枚币。这里把「擦瓦片」
        // 留给 World（Player 不改地图），所以紧跟着玩家物理消费一次。
        stepCoinPickup();
        if (player.landedThisFrame) {
            // asm:12021 LandPlyr：落地即清零连踩计数，连击链断掉。
            stompChainCounter = 0;
        }
        if (player.jumpedThisFrame) {
            // asm:6135-6139 PJumpSnd：起跳当帧把跳跃音效写进方波1 队列。
            // 原版按 PlayerSize（asm:6136-6137 `ldy PlayerSize / beq`）二选一：
            // 小身形（PlayerSize=0）走 Sfx_SmallJump，其余走 Sfx_BigJump。
            emit(Event.Type.SOUND,
                    player.form == Player.Form.SMALL ? "smalljump" : "bigjump");
        }
    }

    /**
     * 滚动段（asm:5379-5455 {@code ScrollHandler}）：相机跟随 + {@code ChkPOffscr} 夹边。
     *
     * <p><b>调用时机由 {@link Player#step} 决定，不是由 {@link #step} 决定</b>：原版把
     * ScrollHandler 夹在 {@code PlayerMovementSubs}（asm:5592）与 {@code PlayerBGCollision}
     * （asm:5610）之间，所以「撞墙当帧置的 {@code SideCollisionTimer}」要到<b>下一次</b>
     * 滚动判定才生效（{@code ImpedePlayerMove} asm:12319 只被 PlayerBGCollision 调用：
     * asm:11831/12015/12117）。若把滚动放在碰撞之后，撞墙当帧就被自己刚置的计时器挡住，
     * 相机整段晚 1px——ROM 实测（1-1 右跑+周期跳）帧 199 原版 {@code cameraLeft}=195、本作 194。
     *
     * <p>只对「跑到常规物理」的帧生效；管道过场/滑杆/受伤闪烁/变身演出的帧不进
     * PlayerCtrlRoutine（原版同样不调 ScrollHandler），由 {@link #stepCamera()} 兜底。
     */
    void stepScrollPhase() {
        if (scrollPhaseDone) {
            return;
        }
        scrollPhaseDone = true;
        // 演出期间滚动由 PlayerVictoryWalk 手动驱动（asm:1166 ScrollScreen），
        // 常规跟随必须停，否则会和手动滚动互相拉扯。
        if (victoryTask != VictoryTask.NONE) {
            return;
        }
        camera.update(player, tileMap, frame);
        clampPlayerToScreenEdges();
    }

    protected void stepCamera() {
        // 演出期间滚动由 PlayerVictoryWalk 手动驱动（asm:1166 ScrollScreen），
        // 常规跟随必须停，否则会和手动滚动互相拉扯。
        if (victoryTask != VictoryTask.NONE) {
            camera.recordPlayerScreenX(player);
            return;
        }
        // 兜底：Player.step 在本帧提前退出（管道过场/滑杆/闪烁/变身）时滚动段还没跑。
        stepScrollPhase();
        // 原版 Player_Pos_ForScroll 在渲染玩家时写（asm:14566），供下一帧的
        // ScrollHandler 判定门限；这里等价地在帧末记一次（碰撞之后取最终位置）。
        camera.recordPlayerScreenX(player);
    }

    /** 本帧滚动段是否已执行（每帧在 {@link #stepPlayer()} 之前复位，见 {@link #step}）。 */
    private boolean scrollPhaseDone;

    /**
     * asm:5426-5455 {@code ChkPOffscr / KeepOnscr}：玩家整个跑出屏幕后夹回边界。
     *
     * <p>这是原版里「锁屏后玩家走不出画面」的唯一机制——<b>不是</b>相机去钳玩家，
     * 而是玩家越界后被拉回屏幕边缘：左缘夹到 {@code ScreenLeft_X_Pos}，
     * 右缘夹到 {@code ScreenRight_X_Pos - 16}（{@code X_SubtracterData} 的 {@code $00/$10}）。
     * 因为 {@code ScreenRight = ScreenLeft + 255}（asm:5460-5465 {@code GetScreenPosition}），
     * 右缘落点就是 {@code leftBound + 239}，也是玩家偏移 255-16 的来处。
     *
     * <p>没有这段时，2-2 这类带 41 号锁屏对象的关卡可以一路游进关卡数据以外的空白区
     * （宽 208 列却走到第 281 列）：相机锁住了，玩家却没被挡住。
     *
     * <p><b>只在关卡数据的滚动锁生效时夹</b>：原版 {@code ScrollHandler} 是无条件跑的，
     * 但那时相机永远跟着玩家，条件不可能成立。本移植放宽成「锁住时才夹」，
     * 一是等价于原版的可观察行为，二是不会误伤「直接摆位玩家」的自测用例。
     */
    private void clampPlayerToScreenEdges() {
        if (player.life != Player.Life.ALIVE) {
            return;                                   // 死亡/变身演出不参与夹紧
        }
        if (!camera.lockedByData()) {
            return;                                   // 相机能跟随，玩家不会被留在画面外
        }
        int left = camera.leftBound();
        int px = Fixed.px(player.x);
        if (px >= left + SCREEN_PX - 1) {             // 整个精灵已在屏幕右缘之外
            player.x = (left + SCREEN_PX - 1 - 16) << 4;
        } else if (px + 16 <= left) {                 // 整个精灵已在屏幕左缘之外
            player.x = left << 4;
        }
    }

    protected void stepScroll() {
        Tuning.requireApproved();
        // 本移植的 TileMap 持有**整关**瓦片数组（见 TileMap 构造），碰撞按世界坐标直接查表，
        // 因此没有原版 Block_Buffer_1/2 那种「有限缓冲需要逐列填装」的动作。
        // 原版缓冲滚动只影响「哪些列已载入」，不影响物理结果；
        // 若后续要做逐字节 RAM 级差分，这里才需要复刻缓冲填装（需 ROM 真值，见 docs/05 §7）。
        // 当前职责：确认物理已放行，避免静默跳过本步骤。
    }

    protected void stepEnemies() {
        // 生成与推进分两批：本帧刚生成出来的敌人<b>这一帧不推进</b>。
        // 原版实测（tools/oracle_enemies.py，1-1 一直按右）首只 Goomba 在 t97
        // 以 x=352 出现在槽 0，t98 才变成 351——生成帧位置原封不动。
        // 本作原先对 enemies 全表 step 一遍，生成的同一帧就吃了一次 vx=-8，
        // 于是从出生起恒少 1px（351 vs 352），并在第 759 帧导致玩家提前一帧
        // 撞上它、停在 295 而不是原版的 297。
        int alreadyActive = enemies.size();
        spawnDueEnemies();
        // 主计时控制非零时全体敌人原地冻结，照 asm:9078-9080：
        //     ldy TimerControl / bne SkipMove / jsr EnemyMovementSubs
        // 帧序很关键——判死与受伤都在**同一帧更早的** PlayerEnemyCollision（asm:9077）
        // 里走 SetKRout 置 TimerControl=$ff（asm:11416-11420），那一帧敌人一步都不该走。
        // 本作原先无条件推进，判死帧多走一步；实测（tools/oracle_enemies.py 对比
        // scratch/EnemyRight）1-1 一直按右时帧 192 起敌人 x 恒比原版少 1px（304 vs 305）。
        // 生成（spawnDueEnemies）不受此管：原版投放走 ScrollHandler/ProcessEnemyData；
        // 槽位回收与入场也照旧——原版 SkipMove 之后仍跳 OffscreenBoundsCheck。
        boolean freezeMove = timerControl != 0;
        for (int i = 0; i < alreadyActive; i++) {
            Enemy e = enemies.get(i);
            if (e.alive() && !freezeMove) {
                e.step(this);
            }
        }
        enemies.removeIf(e -> !e.alive());
        // 出屏回收，照 asm:11007 OffscreenBoundsCheck → asm:9174 EraseEnemyObject。
        // 原版每个敌人每帧走完移动（asm:9081 `SkipMove: jmp OffscreenBoundsCheck`，
        // 注意 TimerControl 冻结移动时也照跑）都要查一次横向位置，太靠左或太靠右
        // 就清空 Enemy_Flag,x —— 那一步的本质是**释放敌人槽**。
        //
        // 本工程此前整条缺失（原注释写「同屏敌人本就都在相机附近」），后果不是
        // 「敌人多留一会儿」而是**对象流彻底停摆**：出屏敌人永久占着
        // EnemySpawner.MAX_SLOTS 个槽，spawnDueEnemies 读到槽位满就不再消耗对象流。
        // 1-2 终点前四块升降台（$26/$27）恰好排在对象流末尾，worldX 2224/2464，
        // 而相机推到那里时 5 个槽已被身后出屏的 Goomba/Koopa 占死（实测帧 1674、
        // 左界 1969：占槽 5 = MAX_SLOTS、平台 0），于是玩家看到的是
        // 「缺口没有电梯、跳不过去」。
        eraseOffscreenEnemies();
        if (!pendingEnemies.isEmpty()) {
            enemies.addAll(pendingEnemies);
            pendingEnemies.clear();
        }
        stepBowserFlames();
        stepHammers();
    }

    /**
     * 出屏回收，照 asm:11007-11051 {@code OffscreenBoundsCheck} → asm:9174 {@code EraseEnemyObject}。
     *
     * <p>原版对每个敌人每帧算一对阈值（asm:11009-11032）：
     * <pre>
     *   左界 = ScreenLeft_X_Pos  - $48(72)   锤子兄弟/食人花改用 -$38(56)，即 left-16
     *   右界 = ScreenRight_X_Pos + $48(72)
     * </pre>
     * 敌人 {@code Enemy_PageLoc:Enemy_X_Position} 落在区间外就 {@code jsr EraseEnemyObject}
     * 清空 {@code Enemy_Flag,x}——本质是<b>释放敌人槽</b>，让后续投放能继续读对象流。
     *
     * <p>豁免照原版逐条搬：飞青鱼（asm:11010-11011）整条跳过；太靠右时
     * 锤子兄弟（{@code Enemy_State} 判等）、食人花、旗杆旗、星旗、跳跃弹簧不擦
     * （asm:11043-11050）。
     *
     * <p>只从 {@link #enemies} 里移除、不碰别的容器：本帧死亡观感与
     * 原版「清空槽位后当帧就画不出来」等价。
     */
    void eraseOffscreenEnemies() {
        int leftBound = camera.leftBound();
        int screenRight = leftBound + 255;   // asm:5463-5471 GetScreenPosition
        final int margin = 72;               // asm:11012/11021 的 $48
        final int nearLeft = 16;             // asm:11015 $38，即 left-72+56 = left-16

        enemies.removeIf(e -> shouldEraseOffscreen(e, leftBound, screenRight, margin, nearLeft));
    }

    /**
     * 单个敌人是否该按 asm:11007 擦掉。语义与阈值见 {@link #eraseOffscreenEnemies()}。
     *
     * <p>包内可见以便 {@code SelfTest} 直接断言边界两侧，不必造出真实关卡再跑。
     *
     * <p><b>两处已知省略</b>（都不会让结果变错，只会让某些对象多留一会儿）：
     * <ul>
     *   <li>asm:11043-11045 的「{@code Enemy_State} 等于 {@code $05}（刺猬蛋状态）不擦」——
     *       本工程不复刻 {@code Enemy_State} 字节，而刺猬蛋在太靠右时被擦并不影响观感；</li>
     *   <li>旗杆旗/星旗/跳跃弹簧的豁免——这三类在本工程不是 {@link Enemy}，
     *       从不进入 {@code enemies}，无从擦起。</li>
     * </ul>
     */
    boolean shouldEraseOffscreen(Enemy e, int leftBound, int screenRight, int margin, int nearLeft) {
        int id = e.id();
        if (id == EnemySpawner.FLYING_CHEEP) {
            return false;                                  // asm:11010-11011
        }
        boolean nearEdged = id == EnemySpawner.HAMMER_BRO || id == EnemySpawner.PIRANHA_PLANT;
        int px = Fixed.px(e.x());
        int leftLimit = nearEdged ? leftBound - nearLeft : leftBound - margin;
        if (px < leftLimit) {
            return true;                                   // TooFar（左侧）
        }
        if (px <= screenRight + margin) {
            return false;                                  // ExScrnBd：还在屏内
        }
        return !nearEdged;                                 // 太靠右：锤子兄弟/食人花不擦
    }

    /**
     * 升降台托住玩家，照 asm:10976-10977 {@code ChkYPCollision} -> asm:10742
     * {@code PositionPlayerOnVPlat}。
     *
     * <p>原版把这件事写在 {@code PlatformCollisionFlag} 里：玩家x敌人碰撞那一步
     * 先记下「落在哪块台的哪一格」，紧接着平台自己的移动例程把玩家按台面重新摆位。
     * 本作平台不进伤害/踩踏判定（{@link Platform#overlapsPlayer} 恒 false），
     * 因此单独一步做「贴台面 + 单向穿过 + 水平跟随」三件事。
     *
     * <p><b>两段式，对应原版的粘滞语义</b>（见 {@link #playerStandingOn}）：
     * <ol>
     *   <li><b>已站在台上</b>：每帧无条件按当前位置摆位，不再重判容差。竖直摆动的
     *       {@code $25} 台顶每帧移 3px，若每帧重判容差，漏判一帧就让 {@code vy}
     *       累积、几帧内超出容差并永久脱钩。</li>
     *   <li><b>还没站上台</b>：用 {@link #PLATFORM_STAND_TOLERANCE} 做初次捕获，
     *       且只在玩家不再上升（{@code vy >= 0}）时判，保持单向穿过。</li>
     * </ol>
     */
    void stepPlatformStand() {
        if (player.life != Player.Life.ALIVE) {
            playerStandingOn = null;
            return;
        }
        // 起跳那一帧就解除粘滞：原版由 PlayerEnemyCollision 清 PlatformCollisionFlag，
        // 本作不看 vy 就会把人粘在台上、跳不出去。
        if (player.vy < 0) {
            playerStandingOn = null;
            return;
        }
        if (playerStandingOn != null && !isStandable(playerStandingOn)) {
            playerStandingOn = null;
        }
        if (playerStandingOn != null) {
            sitOnPlatform(playerStandingOn);
            return;
        }
        int pL = player.boxLeft();
        int pR = player.boxRight();
        int pB = player.boxBottom();
        for (Enemy e : enemies) {
            if (!(e instanceof Platform p) || !p.alive()) {
                continue;
            }
            int top = p.topY();
            int left = Fixed.px(p.x());
            if (pR <= left || pL >= left + Platform.WIDTH) {
                continue;                                  // 水平没对上
            }
            if (pB < top - PLATFORM_STAND_TOLERANCE || pB > top + PLATFORM_STAND_TOLERANCE) {
                continue;                                  // 脚底离台面太远
            }
            playerStandingOn = p;
            sitOnPlatform(p);
            return;
        }
    }

    /** 该平台还能不能站：活着、且仍在 {@link #enemies} 里（被回收就不能再粘着）。 */
    private boolean isStandable(Platform p) {
        if (!p.alive()) {
            return false;
        }
        for (Enemy e : enemies) {
            if (e == p) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把玩家摆到台面上：脚底贴台顶、清下落速度、跟随台子水平位移。
     *
     * <p><b>不判容差</b>——这是粘滞跟踪的核心；越界由调用方（走出水平范围 / 起跳 /
     * 台子失效）解除。
     */
    private void sitOnPlatform(Platform p) {
        int pR = player.boxRight();
        int pL = player.boxLeft();
        int left = Fixed.px(p.x());
        if (pR <= left || pL >= left + Platform.WIDTH) {
            playerStandingOn = null;                       // 走出台子水平范围
            return;
        }
        int top = p.topY();
        player.y -= (player.boxBottom() - top) * Fixed.PIXEL;
        player.vy = 0;
        player.vyFraction = 0;
        // asm:10940 PositionPlayerOnHPlat：玩家站在 $28 上时随台子水平平移。
        // 原版把 asm:10786 返回的残值 $00 加到 Player_X_Position / PageLoc 上，
        // 这里等价地按本帧台子位移搬运玩家（$25/$26/$27 的 lastXDeltaPx 恒 0）。
        int dx = p.lastXDeltaPx();
        if (dx != 0) {
            player.x += dx * Fixed.PIXEL;
        }
        player.phys = Player.Phys.GROUND;
        // **必须同时置 Player_State=0**：跳跃判定（Player.java:497
        // `if (playerState != STATE_GROUND) return`）读的是 playerState，不是 phys。
        // 只置 phys 的话，站在台上 playerState 仍停在 FALL（平台没有瓦片，
        // checkFeet 永远不调 land()），于是按 A 键被那一行直接 return——台下能跳、
        // 台上跳不了。也不能改调 land()：它会 `y & 0xF0` 把人吸到瓦片边界，
        // 而台面 y 是任意像素（0..255），对齐会把玩家瞬移出去。
        player.playerState = Player.STATE_GROUND;
        player.landedThisFrame = true;
    }

    /**
     * 生成一团库巴火（对象号 {@code $15}）。
     *
     * @param pixelX 嘴部像素 x
     * @param pixelY 嘴部像素 y
     * @param dir    飞行方向，正数向右、负数向左
     */
    public void spawnBowserFlame(int pixelX, int pixelY, int dir) {
        bowserFlames.add(new BowserFlame(pixelX, pixelY, dir));
    }

    /**
     * 推进所有库巴火并回收消亡的。
     *
     * <p>用 {@code removeIf} 而不是在 {@link BowserFlame#step(World)} 里自删，
     * 保持「step 只改自身状态、容器由 World 统一维护」的既有约定
     * （与 {@link #enemies} 一致）。
     */
    private void stepBowserFlames() {
        for (BowserFlame f : bowserFlames) {
            f.step(this);
        }
        bowserFlames.removeIf(f -> !f.alive());
    }

    /**
     * 生成一把锤子（锤子兄弟 / 库巴投出）。
     *
     * @param pixelX 出生像素 x
     * @param pixelY 出生像素 y
     * @param dir    飞行方向，正数向右、负数向左
     * @param owner  投掷者，锤子会先在它手上举 {@link Hammer#HOLD_FRAMES} 帧（原版按
     *               {@code HammerEnemyOffset} 找回投掷者，asm:6909）；{@code null} 表示不举
     */
    public void spawnHammer(int pixelX, int pixelY, int dir, Enemy owner) {
        hammers.add(new Hammer(pixelX, pixelY, dir, owner));
    }

    /** 无投掷者的锤子（保留旧签名：立刻飞出，不在手上停留）。 */
    public void spawnHammer(int pixelX, int pixelY, int dir) {
        spawnHammer(pixelX, pixelY, dir, null);
    }

    /** 推进所有锤子并回收消亡的（容器由 World 统一维护，同 {@link #stepBowserFlames()}）。 */
    private void stepHammers() {
        for (Hammer h : hammers) {
            h.step(this);
        }
        hammers.removeIf(h -> !h.alive());
    }

    /**
     * 按屏幕右边界投放敌人，照 asm:7887 {@code ProcessEnemyData} 的槽位语义。
     *
     * <p>原版每帧只在有空槽时解析一个对象；{@link EnemySpawner#next} 返回空列表
     * 且 {@code offset()} 未前进表示「对象还在屏幕外」，本帧不消费。
     */
    private void spawnDueEnemies() {
        // asm:10087 SetM2 → KillAllEnemies：塌桥结束后不再投放敌人。
        // 原版是把敌人槽全清空且对象流已读完，这里用演出标志拦住投放。
        if (victoryTask != VictoryTask.NONE) {
            return;
        }
        // asm:5463-5471 GetScreenPosition：右边界 = 左边界 + $ff（255），并把低字节进位
        // 加到页号上。这里用完整的像素值相加再由 >>>8 拆页，与「低字节 adc #$ff 后
        // lda PageLoc / adc #$00」等价。**不是 +256**：屏幕跨 $100 时用 +256 会把
        // 「恰好落在 255 列」的对象错判成已越过，扩展窗口也会多出 16px。
        // 同一口径见 Camera.lockedByData()（Camera.java:72 的 (leftBound + 255) >>> 8）。
        int rightEdgePx = camera.leftBound() + 255;

        frenzy.update(this, rightEdgePx);
        // asm:7873-7892 ChkEnemyFrenzy：队列非空时本帧只走疯狂通道，**不再解对象流**。
        // 注意即使这次被计时器或槽位上限拦下（原版的「白取一次」）也要 return——
        // 原版同样是喂完 InitEnemyFrenzy 就跳出 ProcessEnemyData。
        // 另：本方法不再因 enemySpawner 耗尽提前返回，因为疯狂生成器可以在对象流
        // 读完（EOD）之后继续工作（asm:7890-7892 的 jmp CheckFrenzyBuffer 就在 EOD 分支里）。
        if (frenzy.occupied()) {
            Enemy spawned = frenzy.poll(this);
            if (spawned != null) {
                enemies.add(spawned);
            }
            return;
        }
        if (enemySpawner.exhausted()) {
            return;
        }
        // 食人花不占「敌人槽」：见 spawnPiranhaPlants 的说明（本工程无出屏释放，
        // 计入槽位会让 8-4 这类多管关卡的敌人彻底投放不出来）。
        int slotsUsed = 0;
        for (Enemy e : enemies) {
            if (!(e instanceof PiranhaPlant)) {
                slotsUsed++;
            }
        }
        int rightPage = rightEdgePx >>> 8;
        int rightX = rightEdgePx & 0xff;
        for (EnemySpawner.Spawn s : enemySpawner.next(slotsUsed, rightPage, rightX, false, false)) {
            // 库巴火 $15 不是 Enemy（不占敌人槽、不走踩踏/踢壳规则），
            // 与食人花同理单独投放：它是库巴吐息之外、少数会出现在对象流里的
            // 静态火焰（8 个城堡关各一处），朝左飞（玩家总是从左侧进场）。
            if (s.id == EnemySpawner.BOWSER_FLAME) {
                spawnBowserFlame(s.worldX * Fixed.PIXEL, s.y, -1);
                continue;
            }
            Enemy e = createEnemy(s);
            if (e != null) {
                enemies.add(e);
            }
        }
    }

    /**
     * 把 {@link EnemySpawner.Spawn} 映射成具体敌人实现。未支持的对象返回 null（静默跳过）。
     *
     * <p>包内可见而非 {@code private}：{@code SelfTest} 要逐对象号断言「解出来的
     * 是哪个实现、什么变体」，走真实关卡找样本太脆弱。
     */
    static Enemy createEnemy(EnemySpawner.Spawn s) {
        int px = s.worldX * Fixed.PIXEL;
        // 火焰棒：$1b-$1f 共用一套旋转逻辑，靠对象号查转速/转向/球数。
        if (s.id >= Firebar.SHORT_MIN && s.id <= Firebar.LONG_ID) {
            return new Firebar(px, s.y, s.id);
        }
        return switch (s.id) {
            case EnemySpawner.GOOMBA -> new Goomba(px, s.y);
            case EnemySpawner.GREEN_KOOPA -> new Koopa(px, s.y, Koopa.Kind.GREEN);
            case EnemySpawner.RED_KOOPA -> new Koopa(px, s.y, Koopa.Kind.RED);
            case EnemySpawner.BUZZY_BEETLE -> new Koopa(px, s.y, Koopa.Kind.BUZZY);
            // 飞龟三变体：asm:9101-9103 EnemyMovementSubs 的 $0e/$0f/$10 三支。
            // 地形不进构造器——Paratroopa 在 step(World) 里自己取 w.tileMap。
            case EnemySpawner.GREEN_PARATROOPA_JUMP ->
                    new Paratroopa(px, s.y, Paratroopa.Kind.GREEN_JUMP);
            case EnemySpawner.RED_PARATROOPA ->
                    new Paratroopa(px, s.y, Paratroopa.Kind.RED_FLY);
            case EnemySpawner.GREEN_PARATROOPA_FLY ->
                    new Paratroopa(px, s.y, Paratroopa.Kind.GREEN_FLY);
            // 岩浆泡：asm:8146-8149 的 InitPodoboo 会把纵向坐标覆盖成「画面下方」，
            // 所以对象流里的 s.y 不参与（构造函数保留该参数只为口径统一）。
            case EnemySpawner.PODOBOO -> new Podoboo(px, s.y);
            // 乌贼：水下关主力，不受重力、上下脉冲游动、可踩。
            case EnemySpawner.BLOOPER -> new Blooper(px, s.y);
            // 青鱼（游泳形态）：asm:8244 InitCheepCheep。LSFR 恒传 0 —— 它只决定
            // CheepCheepMoveMFlag 的初值（先上还是先下），不影响坐标与速度。
            case EnemySpawner.GREY_CHEEP -> new CheepCheep(px, s.y, CheepCheep.Kind.GREY, 0);
            case EnemySpawner.RED_CHEEP -> new CheepCheep(px, s.y, CheepCheep.Kind.RED, 0);
            // 库巴：城堡关 BOSS。$15 库巴火不走这里（不是 Enemy），见 spawnDueEnemies。
            case EnemySpawner.BOWSER -> new Bowser(px, s.y);
            // 云龟：空中飞行 BOSS，投放不可踩的 Spiny。
            case EnemySpawner.LAKITU -> new Lakitu(px, s.y);
            // 锤子兄弟：地面行动、周期投锤、可踩（1000 分）。
            case EnemySpawner.HAMMER_BRO -> new HammerBro(px, s.y);
            // 升降台：$26 上行 / $27 下行（asm:8113-8114、9166-9167）。
            // 它虽在敌人列表里，却不参与战斗（见 Platform 类注释）。
            case EnemySpawner.LARGE_LIFT_UP -> new Platform(px, s.y, true);
            case EnemySpawner.LARGE_LIFT_DOWN -> new Platform(px, s.y, false);
            // asm:9158 YMovingPlatform。此前没有分支，走到 default -> null 被静默丢弃，
            // 1-3 里那台平台于是「对象存在、脚下无碰撞体」，踩上去直接踏空。
            case EnemySpawner.Y_MOVING_PLATFORM -> new Platform(px, s.y, s.id);
            // asm:9169 XMovingPlatform。与 $25 同类问题：无分支即静默丢弃，
            // 1-3 三台水平往返平台踩上去就是踏空。
            case EnemySpawner.X_MOVING_PLATFORM -> new Platform(px, s.y, s.id);
            default -> null;
        };
    }

    /**
     * 把 {@code old} 原地替换成 {@code neu}，用于「踩飞龟 → 掉翅膀变行走龟」。
     *
     * <p>原版是同一槽位的 {@code Enemy_ID} 直接改号（asm:11521 {@code EnemyStomped}
     * 的降级分支），不需要新建对象。本作每种敌人是独立类，只能换实例。
     *
     * <p>用 {@link List#set} 而不是删+加：{@link Enemy#stomp(World)} 是从
     * 敌人列表的遍历里回调进来的，结构性修改会抛
     * {@code ConcurrentModificationException}。
     */
    public void replaceEnemy(Enemy old, Enemy neu) {
        int i = enemies.indexOf(old);
        if (i >= 0) {
            enemies.set(i, neu);
        }
    }

    /**
     * 敌人碰撞是否在本帧判定：玩家×敌人（asm:11295）与敌人×敌人（asm:11547）共用。
     *
     * <p>原版两处都是 `lda FrameCounter / lsr / bcs` 的隔帧门（04-detailed-design.md §4.3）。
     * 本作 frame 严格 +1、原版 FrameCounter 会掉帧（f1395/f1396 同为 `$9e`），相位对不齐，
     * 因此这条门<b>只能近似</b>：加上它把 1-1 stomp 段 22 处分叉清零、jumpright 段 2 从
     * 208 降到 103，剩余残差的根因就是掉帧本身（见 docs/06-verification-status.md §4.1）。
     *
     * <p>注意 frame 在 {@link #stepFrameCount()} 里<b>先自增</b>（asm:806），所以「本帧判定」
     * 用的是自增后的值：调用方想预判，要看 {@code enemyCollisionOnFrame(w.frame() + 1)}。
     */
    protected boolean shouldResolveEnemyCollision() {
        return enemyCollisionOnFrame(frame);
    }

    /** 隔帧规则本体，抽成静态函数作为唯一判定入口，便于自测与后续按关调整。 */
    public static boolean enemyCollisionOnFrame(int frame) {
        return (frame % 2) == 0;
    }

    /** asm:11650 {@code adc #$04}：壳连撞分值的基数。 */
    static final int SHELL_CHAIN_POINT_BASE = 4;

    /** asm:11639 {@code lda #$06}：两只滑行壳对撞时先手那只的分数控制码（1000 分）。 */
    static final int SHELL_MUTUAL_KILL_CTRL = 6;

    /**
     * 敌人×敌人碰撞，照 asm:11547-11605 {@code EnemiesCollision} 与
     * asm:11624-11685 {@code ProcEnemyCollisions}。
     *
     * <p><b>核心语义：谁是「主动方」。</b>原版比较 {@code Enemy_State >= $06}：
     * 滑行壳的 state 是 {@code $03 | d7 = $83}（asm:11352 踢壳时置 d7），静止壳 {@code $02}、
     * 行走 {@code $00} 都跨不过这条线——于是「滑出去的壳」自动成为主动方，见
     * {@link Enemy#slidingShell()}。可见结果：
     * <ul>
     *   <li>滑行壳 × 普通敌人 → 敌人被消灭，并按壳的连撞计数加分，壳继续滑；</li>
     *   <li>滑行壳 × 滑行壳 → 先手那只记 1000 分后双双消灭（asm:11636-11642）；</li>
     *   <li>普通 × 普通 → 两只都掉头（asm:11685 {@code MoveEOfs}），走的是
     *       {@code EnemyTurnAround} 的例外表，与玩家侧撞同一条规则。</li>
     * </ul>
     *
     * <p><b>离屏过滤</b>：asm:11583-11587 要求两只都不在屏幕外
     * （{@code EnemyOffscrBitsMasked} 为 0），已由
     * {@link #offscreenForCollision} 在 {@link #eligibleForEnemyCollision} 里实现。
     */
    protected void stepEnemyVsEnemyCollision() {
        if (!shouldResolveEnemyCollision()) {
            return;   // asm:11550-11552：FrameCounter 的 d0 未置位就整段跳过
        }
        if (level.background() == Level.Background.UNDERWATER) {
            return;   // asm:11554-11555：水下关（AreaType == 0）不做敌人之间碰撞
        }

        Map<Enemy, Set<Enemy>> nowContacts = new IdentityHashMap<>();
        int leftBound = camera.leftBound();
        for (int i = 0; i < enemies.size(); i++) {
            Enemy first = enemies.get(i);
            if (!eligibleForEnemyCollision(first, leftBound)) {
                continue;
            }
            for (int j = i + 1; j < enemies.size(); j++) {
                Enemy second = enemies.get(j);
                if (!eligibleForEnemyCollision(second, leftBound)) {
                    continue;
                }
                if (!enemyBoxesOverlap(first, second)) {
                    continue;
                }
                boolean wasContact = isContacted(first, second);
                markContact(nowContacts, first, second);
                // asm:11576-11598：滑行壳每帧都要处理（它得每帧吃掉重叠的敌人），
                // 其余靠 Enemy_CollisionBits 去抖——否则两只叠住的敌人会每帧掉头一次。
                if (wasContact && !first.slidingShell() && !second.slidingShell()) {
                    continue;
                }
                procEnemyCollisions(first, second);
            }
        }
        enemyContacts.clear();
        enemyContacts.putAll(nowContacts);
    }

    /**
     * 该对象是否参与敌人之间碰撞，照 asm:11556-11558 与 asm:11574-11576 的两道过滤。
     *
     * <p>入口处挡掉：已被打败的对象（d5 置位，asm:11625-11629）、
     * ID ≥ {@code $15} 的对象（asm:11558 {@code cmp #$15 / bcs}，即库巴火及其后）、
     * Lakitu 与食人花（asm:11560-11564 —— 它们是悬空/管内的，不该被壳撞飞）、
     * 以及本帧离屏的对象（asm:11566 / asm:11583 {@code EnemyOffscrBitsMasked}）。
     */
    private static boolean eligibleForEnemyCollision(Enemy e, int leftBound) {
        if (!e.alive() || e.defeated()) {
            return false;
        }
        int id = e.id();
        if (id >= EnemySpawner.BOWSER_FLAME) {
            return false;
        }
        if (id == EnemySpawner.LAKITU || id == EnemySpawner.PIRANHA_PLANT) {
            return false;
        }
        return !offscreenForCollision(e, leftBound);
    }

    /** {@link #offscreenForCollision} 的「左侧出屏」阈值：左缘档 8 起（即出屏 8px 以上）。 */
    static final int OFFSCR_LEFT_MARGIN = 8;

    /** 右缘阈值：距右缘 7px 以内（右缘档 0）或已跨到下一页。 */
    static final int OFFSCR_RIGHT_LIMIT = 248;

    /** 底缘阈值：asm:14950 {@code YOffscreenBitsData} 的第 4 档起（224 行以下）。 */
    static final int OFFSCR_BOTTOM_LIMIT = 224;

    /**
     * 本帧该敌人的「离屏掩码」是否非零，照 asm:8065 与 asm:12788-12824
     * {@code GetMaskedOffScrBits} / asm:14910-14976 {@code GetXOffscreenBits}、
     * {@code GetYOffscreenBits}。
     *
     * <p><b>它只是碰撞过滤，不是「冻结移动」</b>：原版 {@code EnemyOffscrBitsMasked}
     * （{@code $03d8}）非零时，敌人照常走 {@code EnemyMovementSubs}、照常画，
     * 只是跳过玩家碰撞（asm:11297）与敌人碰撞（asm:11566/11583）。
     * 本工程此前整条省略（旧注释写「同屏敌人本就都在相机附近」），
     * 后果是屏幕右缘还没真正进场的敌人、掉进坑里仍在坠落的敌人都能参与判定。
     *
     * <p><b>阈值从 8 档渐变表折算而来</b>（推导记在 docs/06 §4.3）。原版用
     * {@code ScreenEdge_X_Pos - Enemy_X_Position} 的差除以 8 查
     * {@code XOffscreenBitsData}，再用 {@code %0100} 掩码取位；折算成等价判定就是：
     * <pre>
     *   sx = Fixed.px(x) - leftBound          // 敌人左缘相对相机左边界的屏幕坐标
     *   sx &lt;= -8     → 挡（左侧出屏 ≥ 8px：左缘档 9 起命中 %0100）
     *   sx &gt;= 248    → 挡（距右缘 ≤ 7px 是右缘档 0；已跨页时档位翻到左侧满档）
     *   Fixed.px(y) &gt;= 224 → 挡（底缘档 4 起命中 %0100）
     * </pre>
     * 注意 <b>{@code sx} 落在 {@code [-7, -1]} 与 {@code [0, 247]} 之间时不算离屏</b>：
     * 出屏不足一格时精灵仍有一半可见，原版同样继续判定。
     *
     * <p>新投放的对象在原版由 asm:8065 直接置 1（出生即屏蔽），本作不加额外状态：
     * 投放发生在 {@code spawnDueEnemies()}（{@code stepEnemies()} 内），
     * 晚于本帧的 {@code stepEnemyCollision()}，下一帧几何判定接手——等价。
     */
    static boolean offscreenForCollision(Enemy e, int leftBound) {
        int sx = Fixed.px(e.x()) - leftBound;
        if (sx <= -OFFSCR_LEFT_MARGIN || sx >= OFFSCR_RIGHT_LIMIT) {
            return true;
        }
        return Fixed.px(e.y()) >= OFFSCR_BOTTOM_LIMIT;
    }

    /** 两只敌人的碰撞盒是否相交（原版 {@code SprObjectCollisionCore} 的等价判定）。 */
    private static boolean enemyBoxesOverlap(Enemy a, Enemy b) {
        int aL = Fixed.px(a.x());
        int aT = Fixed.px(a.y());
        int bL = Fixed.px(b.x());
        int bT = Fixed.px(b.y());
        return aL < bL + b.boxWidth() && bL < aL + a.boxWidth()
                && aT < bT + b.boxHeight() && bT < aT + a.boxHeight();
    }

    /** 上一帧这两只是否已经接触（照 {@code Enemy_CollisionBits}）。 */
    private boolean isContacted(Enemy a, Enemy b) {
        Set<Enemy> s = enemyContacts.get(a);
        return s != null && s.contains(b);
    }

    /** 记录本帧这一对处于接触状态。 */
    private static void markContact(Map<Enemy, Set<Enemy>> into, Enemy a, Enemy b) {
        into.computeIfAbsent(a, k -> newContactsSet()).add(b);
    }

    /** 按对象身份比较的集合（{@link Enemy} 各实现没有覆写 {@code equals}/{@code hashCode}）。 */
    private static Set<Enemy> newContactsSet() {
        return java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * 一对接触的敌人该如何反应，照 asm:11624-11685 {@code ProcEnemyCollisions}。
     *
     * @param first  外层先取到的那个（原版 {@code ObjectOffset} 槽，即 asm 里的 {@code x}）
     * @param second 与之比较的那个（原版 {@code $01} 槽，即 asm 里的 {@code y}）
     */
    private void procEnemyCollisions(Enemy first, Enemy second) {
        // asm:11625-11629：任一已进入「已被打败」状态 → 什么都不做。
        if (first.defeated() || second.defeated()) {
            return;
        }

        if (!first.slidingShell()) {
            if (!second.slidingShell()) {
                // asm:11685-11688 MoveEOfs：两只普通敌人互撞，各转一次身。
                turnEnemyAroundOnContact(first);
                turnEnemyAroundOnContact(second);
                return;
            }
            // asm:11659-11668 ProcSecondEnemyColl：second 才是滑行壳 → 撞死 first。
            awardShellChainKill(second, first);
            return;
        }

        // 到这里 first 是滑行壳（主动方）。
        // asm:11633-11635：second 是锤子兄弟就放它一马 —— 原版怕壳把「藏起来/进 alt 态」的
        // 锤子兄弟打没了，直接返回。
        if (second.id() == EnemySpawner.HAMMER_BRO) {
            return;
        }
        // asm:11636-11642：second 的 d7 也置位（两只滑行壳对撞）→ first 先记 1000 分、
        // 随即自己也走 ShellOrBlockDefeat：同归于尽。
        if (second.slidingShell()) {
            makeFloateyNum(SHELL_MUTUAL_KILL_CTRL, Fixed.px(first.x()), first.y());
            shellDefeatEnemy(first);
        }
        // asm:11643-11653 ShellCollisions：杀 second，按 first 的连撞计数加分，计数 +1。
        awardShellChainKill(first, second);
    }

    /**
     * 壳撞死一只敌人，照 asm:11643-11653。
     *
     * <p>两步计分是原版行为、不是笔误：先 {@code ShellOrBlockDefeat}（内含敌人自身分值
     * 100/200 分与 {@code Sfx_EnemySmack}），再按<b>这颗壳自己的</b>连撞计数另记一个
     * 浮空数字（{@code $04 + ShellChainCounter,x}）。所以踢壳连杀时屏幕上会同时出现两个分数。
     *
     * <p>计数按壳取（不是全局）：原版 {@code ShellChainCounter,x} 就在敌人槽里，
     * 两颗滑行壳各自从 400 分重新起算。
     *
     * @param attacker 主动方，即滑行壳（计数器取自它）
     * @param victim   被撞死的敌人
     */
    private void awardShellChainKill(Enemy attacker, Enemy victim) {
        shellDefeatEnemy(victim);
        makeFloateyNum(SHELL_CHAIN_POINT_BASE + attacker.shellChainCount(),
                Fixed.px(victim.x()), victim.y());
        attacker.incShellChain();
    }

    /** 走 {@code ShellOrBlockDefeat} 并记账（击杀统计用前后对比，避免把缩壳算成击杀）。 */
    private void shellDefeatEnemy(Enemy e) {
        boolean wasDefeated = e.defeated();
        e.shellDefeat(this);
        countKillIfNewlyDefeated(e, wasDefeated);
    }

    /**
     * 普通敌人互撞时的掉头，照 asm:11685-11708 {@code MoveEOfs → EnemyTurnAround}。
     *
     * <p>与玩家侧撞共用同一张例外表（食人花/Lakitu/锤子兄弟不转、Spiny 与绿跳龟必转、
     * 其余 ID ≥ {@code $07} 不转），见 {@link Enemy#turnsAroundOnSideHit()}。
     * 静止的壳 {@code vx} 为 0，掉头后仍是 0，不会凭空动起来。
     */
    private static void turnEnemyAroundOnContact(Enemy e) {
        if (e.turnsAroundOnSideHit()) {
            e.turnAround();
        }
    }

    /**
     * 玩家×敌人碰撞，照 asm:11294 {@code PlayerEnemyCollision}。
     *
     * <p>判定顺序即语义（<b>顺序不能换</b>）：
     * <ol>
     *   <li>包围盒不相交 → 跳过；</li>
     *   <li>踢壳（asm:11347-11374 {@code HandlePECollisions}）：静止的壳被碰到就是踢出去，
     *       给分后<b>直接返回</b>，根本不进踩踏/受伤判定——所以踢壳与玩家是否在下落无关；</li>
     *   <li>踩踏判定（asm:11377 {@code ChkForPlayerInjury}）；</li>
     *   <li>否则 → 玩家受伤。</li>
     * </ol>
     *
     * <p>踩踏后的反弹速度取 asm:11512 {@code SBnce: lda #$fc} → vy = -4
     * （Goomba/Koopa 的 ID 都 &lt; {@code $09}，走 {@code HandleStompedShellE} 分支）。
     *
     * <p><b>踩踏只看「是否在下落」，没有像素容差</b>——原版 asm:11379-11380 是
     * {@code lda Player_Y_Speed / bmi ChkInj / bne EnemyStomped}：只要垂直速度为正就踩，
     * 位置根本不参与。原先这里自创了「脚底超出敌人头顶 8px 以内」的容差，
     * 导致下落中撞进敌人身体的情形被误判成受伤，已删除。
     */
    protected void stepEnemyCollision() {
        Tuning.requireApproved();
        // 调用点固定在 stepEnemies() **之前**（见 step() 第 6 步）：原版 RunNormalEnemies
        // 是「算包围盒(asm:9074) → EnemyToBGCollisionDet → EnemiesCollision →
        // PlayerEnemyCollision(asm:9077) → EnemyMovementSubs(asm:9080)」，
        // 敌人的移动排在这些之后，所以判玩家碰撞时敌人用的是**本帧未移动**的坐标。
        //
        // 这一帧序差是实测出来的：1-1 一直按右的两段死亡，原版分别停在
        // t=192 与 t=759（tools/oracle_frames.py + tools/oracle_bbox.py 的实测帧表）；
        // 「先移动敌人再判」会让第二段提前一帧（t=758 就接触，停点 295 vs 原版 297）。
        // 而同两份死亡帧的 FrameCounter 一偶一奇（$5e / $65），说明原版那道
        // `lsr / bcs` 隔帧门（asm:11295-11297）在本题上无法用固定相位完全复现
        // （原版会掉帧，FrameCounter 会跳号）。本作照样加了同一道门（见下方
        // shouldResolveEnemyCollision 调用）：相位仍是近似的，但配合正确的 Goomba 盒几何后
        // 1-1 stomp 段与 jumpright 段 1 都逐帧全同，剩余残差只剩掉帧本身。
        if (player.life != Player.Life.ALIVE) {
            return;
        }
        // asm:11301-11303：只有子程序号等于 $08（PlayerCtrlRoutine）时才判碰撞。
        // 换言之受伤闪烁、升旗等演出期间，玩家免疫一切敌人。
        if (gameEngineSubroutine != SUB_PLAYER_CTRL) {
            return;
        }
        // asm:11391：无敌计时未归零时整段跳过，玩家碰到敌人也不掉血。
        if (player.injuryTimer != 0) {
            return;
        }
        // asm:11295-11297：FrameCounter 的 d0 未置位就整段跳过（隔帧门）。
        if (!shouldResolveEnemyCollision()) {
            return;
        }
        int pL = player.boxLeft();
        int pT = player.boxTop();
        int pR = player.boxRight();
        int pB = player.boxBottom();

        // 库巴火（$15）先判：它是独立投射物，不参与踩踏/踢壳那套敌人规则，
        // 碰到就受伤，且与敌人一样受「一帧只处理一次受伤」约束。
        for (BowserFlame f : bowserFlames) {
            int fL = Fixed.px(f.x());
            int fT = Fixed.px(f.y());
            int fR = fL + BowserFlame.BOX_W;
            int fB = fT + BowserFlame.BOX_H;
            if (pR > fL && pL < fR && pB > fT && pT < fB) {
                hurtPlayer();
                return;
            }
        }

        // 锤子：同样是独立投射物，碰上即受伤。举在投掷者手上时不判
        // （原版 PlayerHammerCollision 只在状态 0/1 的分支里调，asm:6953）。
        for (Hammer h : hammers) {
            if (h.holding()) {
                continue;
            }
            if (h.hits(pL, pT, pR, pB)) {
                hurtPlayer();
                return;
            }
        }

        int leftBound = camera.leftBound();
        for (Enemy e : enemies) {
            if (!e.alive()) {
                continue;
            }
            // asm:11296-11299：EnemyOffscrBitsMasked 非零就当这只不存在。
            // 与「敌人×敌人」那条路径共用同一判定，见 offscreenForCollision 的推导。
            if (offscreenForCollision(e, leftBound)) {
                continue;
            }
            int eL = Fixed.px(e.x());
            int eT = Fixed.px(e.y());
            // 几何判定交给敌人自己：默认单盒 AABB，多段物体（火焰棒）逐球判交。
            if (!e.overlapsPlayer(pL, pT, pR, pB)) {
                continue;
            }

            // asm:11349-11356：踩扁中的 Goomba（{@code Enemy_State}=$04）碰到玩家一律忽略。
            // 原版这段先 {@code and #%00000111 / cmp #$02 / bcc ChkForPlayerInjury}
            // （state 0/1 = 行走才算「活着的威胁」），再 {@code cmp #Goomba / beq ExPEC}
            // 把扁片直接放行。缺这条会表现为「玩家从扁片上弹起时被判侧撞受伤」。
            // {@link Enemy#defeated()} 目前只有 Goomba 覆写（扁片期间 alive 仍为 true），
            // 缩壳的 Koopa 不算 defeated，踢壳路径不受影响。
            if (e.defeated()) {
                continue;
            }

            // 1) 踢壳，asm:11347-11374。必须在踩踏判定之前：原版这段走 ExPEC 直接返回，
            //    既不给 -4 反弹，也不进 ChkForPlayerInjury。
            if (e.stompKicksShell()) {
                boolean wasDefeated = e.defeated();
                e.stomp(this);
                countKillIfNewlyDefeated(e, wasDefeated);
                awardKickedShell(e, eL, eT);
                continue;
            }

            if (isStomp(e) && e.stompable()) {
                boolean wasDefeated = e.defeated();
                e.stomp(this);
                countKillIfNewlyDefeated(e, wasDefeated);
                awardStompedEnemy(eL, eT);
                player.vy = STOMP_BOUNCE_SPEED;
                // asm:11512-11513 只写 Player_Y_Speed，**不碰** Player_Y_MoveForce，
                // 所以反弹沿用下落中已经累积的分数部分；清零会让上升第一帧就少 1px
                // （1-1 stomp 段帧 198 起 y 每帧偏 1px、累积到 3px）。
            } else {
                // asm:11393-11522：侧向撞击。玩家从侧面碰到敌人时，若敌人正「背离」玩家，
                // 先让它掉头（EnemyTurnAround），然后照原版一样受伤。
                // 无论朝向如何最终都受伤——原版两条分支都以 InjurePlayer 收尾，
                // 唯一可见差异就是这一下转身。
                if (enemyFacesAwayFromPlayer(e)) {
                    if (e.turnsAroundOnSideHit()) {
                        e.turnAround();
                    }
                }
                hurtPlayer();
                return;      // 一帧只处理一次受伤，避免重复扣血
            }
        }
    }

    /**
     * 敌人是否正「背离」玩家，照 asm:11393-11399。
     *
     * <pre>
     * 玩家在敌人左边（Player_Rel_XPos &lt; Enemy_Rel_XPos，asm:11394-11395）
     *     敌人朝左($02) → 背离，走 LInj（转身）
     *     敌人朝右($01) → 朝向，直接 InjurePlayer
     * 玩家在敌人右边或同列（asm:11396 ChkEnemyFaceRight）
     *     敌人朝左($02) → 朝向，直接 InjurePlayer
     *     敌人朝右($01) → 背离，走 LInj（转身）
     * </pre>
     *
     * <p>无方向（{@link Enemy#movingDir()} 为 0，食人花/火焰棒）一律按「背离」返回；
     * 这些物体在 {@link Enemy#turnsAroundOnSideHit()} 里是 false，所以不会真转身。
     */
    private boolean enemyFacesAwayFromPlayer(Enemy e) {
        boolean playerLeft = Fixed.px(player.x) < Fixed.px(e.x());
        int dir = e.movingDir();
        return playerLeft ? dir != Enemy.MOVING_LEFT : dir != Enemy.MOVING_RIGHT;
    }

    /**
     * 统计击杀：只要本次动作把敌人的 {@link Enemy#defeated()} 从 false 变成 true 就记一个。
     *
     * <p>用「前后状态对比」而不是「调了 stomp 就算」，是因为这两种动作经常<b>不</b>杀死敌人：
     * 踩行走中的 Koopa 只是缩壳（{@code alive} 仍为 true），侧撞行走龟在
     * {@code Koopa.kill} 里也是转成缩壳。若按调用次数计数，会把缩壳算成击杀、虚增发数。
     *
     * <p><b>自定义规则</b>用，非原版符号。
     */
    private void countKillIfNewlyDefeated(Enemy e, boolean wasDefeated) {
        if (!wasDefeated && e.defeated()) {
            killCount++;
        }
    }

    /**
     * 踢壳给分基数，asm:11367 {@code lda #$03 / adc StompChainCounter}。
     *
     * <p>注意踢壳<b>不增加</b>连踩计数、也<b>不增加</b>连踩计时（asm:11374 之后即
     * {@code ExPEC}/{@code rts}），跟踩死敌人（asm:11503-11508）是两条不同的路。
     */
    static final int KICKED_SHELL_CTRL_BASE = 3;

    /**
     * 壳快复活时按剩余计时器给分的表，asm:11326-11327 {@code KickedShellPtsData: dc.b $0a, $06, $04}。
     *
     * <p>下标就是壳的 {@code EnemyIntervalTimer}（0/1/2），即离复活只剩 0~2 个区间次时
     * 再踢一脚给 8000/2000/1000 分——原版留的「趁壳快醒时踢」奖励。
     */
    static final int[] KICKED_SHELL_PTS_DATA = {0x0a, 0x06, 0x04};

    /**
     * 踢壳计分，照 asm:11367-11374。
     *
     * <p>点数控制码的正常来源是 {@code #$03 + StompChainCounter}（即 400 分起）；
     * 但若这颗壳的复活计时器 {@code EnemyIntervalTimer}（{@code $0796}）已经减到
     * {@code $03} 以下，改用 {@link #KICKED_SHELL_PTS_DATA} 按计时器查表
     * （asm:11370-11373：{@code cpy #$03 / bcs KSPts} 才保留 +3 的结果）。
     *
     * @param shell 被踢的壳（只用来读它的复活计时器）
     */
    private void awardKickedShell(Enemy shell, int x, int y) {
        int timer = shell.timer();
        int ctrl = timer < KICKED_SHELL_PTS_DATA.length
                ? KICKED_SHELL_PTS_DATA[timer]
                : KICKED_SHELL_CTRL_BASE + stompChainCounter;
        makeFloateyNum(ctrl, x, y);
    }

    /** 能踩踏的敌人里 ID 最小的「非常规」一档，asm:602 {@code Bloober = $07}。 */
    static final int BLOOBER_ID = 0x07;

    /**
     * 踩踏判定，照 asm:11377-11390。
     *
     * <pre>
     * 垂直速度 &gt; 0（下落）        → 踩踏（asm:11380，无条件，连 ID 都不看）
     * 垂直速度 &lt; 0（上升）或 = 0    → 看 ID（asm:11381-11388）：
     *      ID &lt; $07（Goomba/Koopa 等） → 不踩
     *      ID ≥ $07（Bloober 及以后）   → 玩家 y+12 &lt; 敌人 y 才踩
     *    再兜一层：连踩计时未归零也算踩（asm:11389-11390）
     * </pre>
     *
     * <p>那条 {@code ID ≥ $07} 的分支是「大敌人从侧面偏上碰到也算踩」的宽容判定。
     * 早先 {@link Enemy} 没有 ID，这里只能写「当前敌人 ID 都小于 $07，走不到」；
     * 补上 Blooper({@code $07})、Lakitu({@code $11})、Bowser({@code $2d}) 之后
     * 它早已真实可达，缺了会出现「从侧上方碰乌贼/锤子兄弟反被撞伤」。
     *
     * <p>ID 未声明（{@link Enemy#id()} 返回 -1）按 &gt;= $07 处理：原版分支是
     * {@code cmp #$07 / bcs}，未知号落进「大敌人」一侧更接近原版意图。
     */
    private boolean isStomp(Enemy e) {
        // asm:11380：下落中，无条件算踩踏。
        if (player.vy > 0) {
            return true;
        }
        int id = e.id();
        boolean bigEnemy = id < 0 || id >= BLOOBER_ID;
        // asm:11384-11388：玩家 y + 12 < 敌人 y → 玩家位置在敌人上方，算踩。
        if (bigEnemy && Fixed.px(player.y) + STOMP_ABOVE_SLACK < Fixed.px(e.y())) {
            return true;
        }
        // asm:11389-11390：连踩计时未归零也允许算踩踏（这是连踩能接上的原因）。
        return stompTimer != 0;
    }

    /**
     * asm:11386 {@code adc #$0c}：玩家位置加 12 像素后再与敌人比较，
     * 即「玩家顶部比敌人顶部高出不到 12px 仍算踩」的容差。
     */
    static final int STOMP_ABOVE_SLACK = 12;

    /**
     * 踩死一只敌人的结算，照 asm:11500-11511 {@code HandleStompedShellE}。
     *
     * <pre>
     * StompChainCounter++            连踩计数 +1
     * 点数控制码 = 计数 + 连踩计时    asm:11504-11506
     * StompTimer++                   连踩计时 +1（之后每帧自动减 1）
     * </pre>
     *
     * <p>连踩计数在玩家落地时清零（asm:12021），所以同一串空中连踩才会计数累加，
     * 于是分值按 100/200/400/500/800/1000/… 递增。
     */
    private void awardStompedEnemy(int x, int y) {
        stompChainCounter++;
        makeFloateyNum(stompChainCounter + stompTimer, x, y);
        stompTimer++;
    }

    /** 生成一个浮空数字，照 asm:11534 {@code SetupFloateyNumber}（越界控制码压到 $0b）。 */
    void makeFloateyNum(int control, int x, int y) {
        floateyNums.add(new FloateyNum(control, x, y));
    }

    /**
     * 浮空数字推进，照 asm:1284-1313 {@code FloateyNumbersRoutine}。
     *
     * <p>计时归零则控制码清零（数字消失）；自减前的值正好是 {@link FloateyNum#AWARD_AT}
     * 的那一帧才真正加分——注意原版 {@code dec} 之后 {@code cmp} 比的是自减前的 A，
     * 所以是「值等于 $2b 时结算」，不是「减完等于 $2b」。
     */
    protected void stepFloateyNums() {
        for (int i = floateyNums.size() - 1; i >= 0; i--) {
            FloateyNum f = floateyNums.get(i);
            if (!f.visible()) {
                floateyNums.remove(i);
                continue;
            }
            if (f.timer == 0) {
                f.control = 0;          // asm:1292-1295
                continue;
            }
            int before = f.timer;
            f.timer = before - 1;
            if (before != FloateyNum.AWARD_AT) {
                continue;
            }
            if (f.control == FloateyNum.CONTROL_ONE_UP) {
                lives++;                // asm:1299-1303
                emit(Event.Type.SOUND, "oneup");
            } else {
                score += FLOATEY_POINTS[f.control];   // asm:1304-1313
                emit(Event.Type.HUD, "score=" + score);
            }
        }
    }

    /**
     * 踩踏反弹速度，asm:11512 {@code SBnce: lda #$fc} → -4。
     *
     * <p><b>别照抄 asm:11478 的 {@code lda #$fd}（-3）</b>：那是
     * {@code EnemyStompedPts} 分支，只服务 cheep-cheep / bullet bill / podoboo /
     * hammer bro / lakitu / bloober 这类特殊敌人。Goomba({@code $06}) 与
     * GreenKoopa({@code $00}) 的 ID 都 &lt; {@code $09}，走
     * {@code ChkForDemoteKoopa}(asm:11482) → {@code HandleStompedShellE}(asm:11500)
     * → {@code SBnce}，取的是 {@code $fc}。
     */
    static final int STOMP_BOUNCE_SPEED = -4;

    /**
     * 玩家受伤，照 asm:11406 {@code ForceInjury}。
     *
     * <p>小 Mario 直接进入死亡（asm:11408 {@code KillPlayer}）；大/火 Mario 降为小形态并
     * 进入无敌缓冲（asm:11409-11411）：置 {@link Player#injuryTimer} 为
     * {@link #INJURY_TIMER_INIT}、主计时控制为 {@link #TIMER_CONTROL_INIT}（冻结所有计时器）、
     * 子程序号切到 {@link #SUB_PLAYER_INJURY_BLINK}、玩家状态置「上升」
     * （asm:11415-11418 → {@code Player_State = $01}）。
     *
     * <p>无敌计时归零前不再受伤（asm:11403），归零后恢复正常碰撞——这正是原先
     * 「置标志但永不递减」造成的永久无敌坑。
     */
    private void hurtPlayer() {
        if (player.injuryTimer != 0) {
            return;      // asm:11403-11404
        }
        if (player.form == Player.Form.SMALL) {
            killPlayer();
        } else {
            player.form = Player.Form.SMALL;
            player.injuryTimer = INJURY_TIMER_INIT;
            timerControl = TIMER_CONTROL_INIT;
            gameEngineSubroutine = SUB_PLAYER_INJURY_BLINK;
            player.playerState = Player.STATE_JUMP;
            emit(Event.Type.SOUND, "shrink");
        }
    }

    /**
     * 某块当前的上弹偏移（逻辑像素，0 表示没在弹）。
     *
     * <p>渲染层据此把整块上移，而不是再画一个块——见 {@link BlockBump} 的类注释。
     */
    public int bumpOffsetPx(int tileX, int tileY) {
        for (BlockBump b : blockBumps) {
            if (b.tileX() == tileX && b.tileY() == tileY) {
                return b.offsetPx();
            }
        }
        return 0;
    }

    // ---- 火球（asm:6274 ProcFireball_Bubble / asm:6328 FireballObjCore）----

    /**
     * 投掷火球 + 推进两颗火球。照 asm:6274 {@code ProcFireball_Bubble} 与 asm:6328 {@code FireballObjCore}。
     *
     * <p>投掷条件逐条照抄 asm:6276-6298，缺一不可：
     * <ol>
     *   <li>形态是火焰（{@code PlayerStatus == $02}）</li>
     *   <li>B 键<b>本帧刚按下</b>——按住不放不会连发（{@code and PreviousA_B_Buttons}）</li>
     *   <li>轮到的那颗火球槽是空的（{@code Fireball_State == 0}）——这就是同屏 2 颗的来源</li>
     *   <li>玩家在地面高度（{@code Player_Y_HighPos} 减一为 0）</li>
     *   <li>没蹲下、也没在爬（{@code Player_State != 3}）</li>
     * </ol>
     *
     * <p><b>推进全部交给 {@link Fireball#step}</b>：重力、水平平移、落地反弹/爆炸、
     * 出屏熄灭都在 asm:6348-6374 {@code RunFB} 里，放在 World 侧只会和 Fireball 里的
     * 同一套判定重复；World 只负责「投掷」和「打敌人」两件 Fireball 看不到的事。
     */
    public void stepFireballs() {
        // ---- 1. 投掷判定 ----
        if (player.form == Player.Form.FIRE
                && currentInput.run && !prevInput.run
                // asm:6294-6296 {ldy Player_Y_HighPos / dey / bne}：玩家掉进坑里
                // （y 已到屏幕下方之外，页号 ≥ 2）时不能投。纵向无滚动，页号就是 y 的高字节。
                && Fixed.px(player.y) < 0x100
                && !player.crouching
                && player.playerState != Player.STATE_CLIMB) {
            int slot = fireballCounter & 1;
            Fireball fb = fireballs[slot];
            if (!fb.active()) {
                fb.spawnFrom(player, player.facingDir);
                fireballCounter++;
                // asm:6300-6304：投掷计时器 = 动画计时值，玩家动画计时器置为它减一
                fireballThrowingTimer = player.animTimerSet;
                player.fireballThrowTimer = player.animTimerSet;
                player.animTimer = Math.max(0, player.animTimerSet - 1);
                emit(Event.Type.SOUND, "fireball");
            }
        }

        // ---- 2. 逐个推进 ----
        for (Fireball fb : fireballs) {
            if (!fb.active()) {
                continue;
            }
            boolean wasExploding = fb.exploding();
            fb.step(tileMap, camera.leftBound());
            if (!wasExploding && fb.exploding()) {
                // asm:12752-12757 InitFireballExplode：转爆炸态的同时塞 Sfx_Bump。
                // Fireball 自己看不见事件队列，所以音在转换的那一帧由这里播一次。
                emit(Event.Type.SOUND, "bump");
            }
            if (fb.exploding()) {
                // 爆炸动画只是演出，不参与碰撞（asm:6330-6332 直接跳到 FireballExplosion）
                continue;
            }
            // ---- 3. 打敌人（asm:11061 FireballEnemyCollision）----
            // 隔帧判定：asm:11067-11069 {lda FrameCounter / lsr / bcs ExitFBallEnemy}，
            // 与玩家×敌人同一条隔帧规则，故复用 enemyCollisionOnFrame。
            if (!enemyCollisionOnFrame(frame)) {
                continue;
            }
            for (Enemy e : enemies) {
                if (!e.alive() || e.fireballProof()) {
                    continue;
                }
                if (hitsEnemy(fb, e)) {
                    boolean wasDefeated = e.defeated();
                    e.kill(this);       // 内含 Sfx_EnemySmack 与 100/200 分结算
                    countKillIfNewlyDefeated(e, wasDefeated);
                    fb.explode();
                    break;
                }
            }
        }
    }

    /**
     * 火球盒与敌人盒是否相交（asm:11099 {@code SprObjectCollisionCore} 的等价判定）。
     *
     * <p>盒子口径与玩家×敌人判定完全一致：敌人坐标是左上角，火球盒取自
     * asm:12777 的 {@code $06,$04,$0a,$08}（见 {@link Fireball#BOX_LEFT}）。
     */
    private static boolean hitsEnemy(Fireball fb, Enemy e) {
        int eL = Fixed.px(e.x());
        int eT = Fixed.px(e.y());
        int eR = eL + e.boxWidth();
        int eB = eT + e.boxHeight();
        return fb.boxRight() > eL && fb.boxLeft() < eR
                && fb.boxBottom() > eT && fb.boxTop() < eB;
    }

    /**
     * 顶块表现层推进：碎砖飞散与空块上弹。
     *
     * <p>放在 {@code stepBlockBump} 之后：本帧刚生成的碎砖/顶块也要当帧走一步，
     * 否则第一帧停在原位、肉眼能看出迟滞。
     */
    public void stepBlockEffects() {
        for (BrickChunk c : brickChunks) {
            c.step();
        }
        brickChunks.removeIf(c -> !c.alive());
        for (BlockBump b : blockBumps) {
            b.step();
        }
        blockBumps.removeIf(b -> !b.alive());
    }

    /** 已用过的空块 metatile（asm:7270 出物后写回的 {@code $c4}）。 */
    private static final int USED_BLOCK_TILE = 0xc4;

    /**
     * 拾取玩家本帧碰到的金币瓦片，照 asm:12123 {@code HandleCoinMetatile}。
     *
     * <p>原版这条路径是：探点命中 {@code $c2}/{@code $c3} → {@code HandleCoinMetatile}
     * → {@code ErACM}（把该格写成空瓦片并同步 VRAM）→ {@code GiveOneCoin}（加币 + 音效 + 计分）。
     * 缺这一段时地上的金币只能看不能吃——{@code addCoin()} 原本只有问号块出币那一条路会调。
     *
     * <p>金币是 {@code PASSABLE}，玩家可以正常穿过它，所以擦掉瓦片不会影响后续碰撞。
     */
    public void stepCoinPickup() {
        int tx = player.coinTx;
        int ty = player.coinTy;
        if (tx < 0) {
            return;
        }
        player.coinTx = -1;
        player.coinTy = -1;
        tileMap.setTile(tx, ty, 0, TileMap.Collision.PASSABLE);   // asm:7409 写空瓦片
        addCoin();                                               // asm:12124 GiveOneCoin
        emit(Event.Type.SOUND, "coin");                          // asm:12377 Sfx_CoinGrab
    }

    /**
     * 顶块反应：照 asm:4180 {@code QuestionBlock} 与 asm:12200 附近的块缓冲语义。
     *
     * <p>问号块 {@code $c0/$c1} 出物后变空块 {@code $c4}；隐藏金币 {@code $5f} 同理；
     * 砖块（{@code BREAKABLE}）大 Mario 顶碎、小 Mario 只弹。金币满 100 加一命。
     */
    /** 顶块判定。{@code public} 是为了让 ui 层的渲染自测能直接触发一次顶砖（同包外不可见会挡住回归）。 */
    public void stepBlockBump() {
        int tx = player.headBumpTx;
        int ty = player.headBumpTy;
        if (tx < 0 || ty < 0) {
            return;
        }
        player.headBumpTx = -1;
        player.headBumpTy = -1;

        int tile = tileMap.tileAt(tx, ty);
        //
        // asm:7270 BrickQBlockMetatiles：dc.b $c1, $c0, $5f, $60
        // 与 asm:7256 BlockCode 跳表的逐项对应关系（下标即 BlockBumpedChk 里数到的 y）：
        //   $c1 → MushFlowerBlock（0）
        //   $c0 → CoinBlock      （1）
        //   $5f → CoinBlock      （2）
        //   $60 → ExtraLifeMushBlock（3）
        // 之后 y≥9 的那批走 asm:7283 的 `sbc #$05`，所以 $5a..$5e 与 $55..$59 同义。
        //
        // 【bug 修正】此前把 $c1 当成金币块处理，是错的：$c1 是蘑菇/火之花块
        // (asm:7364-7372 MushFlowerBlock)，$c0 才是金币块。两者的图形完全一样，
        // 区别只在顶出来的东西。
        switch (tile) {
            // ---- 出道具（蘑菇 / 火之花） ----
            case 0xc1, 0x55, 0x5a -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                spawnPowerUp(tx, ty);
            }
            // ---- 出金币 ----
            case 0xc0, 0x5f, 0x58, 0x5d -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                addCoin();
                emit(Event.Type.SOUND, "coin");
            }
            // ---- 出 1-up ----
            case 0x60, 0x59, 0x5e -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                items.add(Item.spawnedFromBlock(Item.Type.ONE_UP, tx * 16, blockTopPx(ty)));
                emit(Event.Type.SOUND, "growpowerup");
            }
            // ---- 出藤蔓 ----
            // asm:7352 VineBlock 只 jsr Setup_Vine 就 rts：metatile 不替换、
            // 不 BrickShatter、也不 BumpBlock，所以这块砖顶完仍是 $56/$5b。
            case 0x56, 0x5b -> spawnVine(tx, ty);
            // ---- 出星星 ----
            case 0x57, 0x5c -> {
                tileMap.setTile(tx, ty, 0xc4, TileMap.Collision.SOLID);
                items.add(Item.spawnedFromBlock(Item.Type.STAR, tx * 16, blockTopPx(ty)));
                emit(Event.Type.SOUND, "growpowerup");
            }
            default -> {
                if (tileMap.collisionAt(tx, ty) == TileMap.Collision.BREAKABLE) {
                    if (player.form == Player.Form.SMALL) {
                        // 小马里奥顶不碎：块原地弹一下（asm:7483 BouncingBlockHandler）
                        blockBumps.add(new BlockBump(tx, ty));
                        emit(Event.Type.SOUND, "bump");
                    } else {
                        tileMap.setTile(tx, ty, 0, TileMap.Collision.PASSABLE);
                        score += 50;
                        // 4 片碎砖飞散（asm:7417 SpawnBrickChunks）
                        brickChunks.addAll(List.of(
                                BrickChunk.shatter(tx * 16, blockTopPx(ty))));
                        emit(Event.Type.SOUND, "breakblock");
                    }
                } else if (tile == USED_BLOCK_TILE) {
                    // 已用过的空块（$c4）仍是 block object，顶到照样弹一下，
                    // 否则玩家会以为按键没生效。地面/水管不是 block object，不弹。
                    blockBumps.add(new BlockBump(tx, ty));
                    emit(Event.Type.SOUND, "bump");
                }
            }
        }
    }

    /**
     * 顶出藤蔓，照 asm:6681 {@code Setup_Vine}（由 asm:7352 {@code VineBlock} 调用）。
     *
     * <p>原版把藤塞进敌人对象缓冲的第 5 号槽（{@code ldx #$05}），坐标直接从
     * 被顶那块砖的 {@code Block_PageLoc}/{@code X_Position}/{@code Y_Position} 复制；这里用
     * {@link Vine} 列表承载，语义等价（同屏最多 2 根藤，不存在槽位竞争）。
     *
     * <p>注意 {@code VineBlock} <b>不</b>替换 metatile、<b>不</b>播放顶块音、
     * 也<b>不</b>弹块，只放 Sfx_GrowVine。所以同一块砖可以反复顶出藤
     * （重复的藤会叠在列表里，但都长在同一点，视觉与碰撞无差别）。
     */
    private void spawnVine(int tx, int ty) {
        // asm:6709-6711 的下标是 VineFlagOffset-1，即「本关第几根」（spawn 前 size() 正好是 n-1）。
        // 原版表只有 2 项且越界读，本作夹到表尾（见 Tuning.VINE_MAX_HEIGHTS）。
        int idx = Math.min(vines.size(), Tuning.VINE_MAX_HEIGHTS.length - 1);
        vines.add(new Vine(tx, blockTopPx(ty), Tuning.VINE_MAX_HEIGHTS[idx]));
        emit(Event.Type.SOUND, "growvine");
    }

    /**
     * 传输区入口逐帧触发，照 asm:3567-3581 {@code ScrollLockObject_Warp}。
     *
     * <p>对象索引 39 与 40/41 共用 {@code ScrollLockObject} 的翻转逻辑（已由
     * {@link Camera#lockedByData()} 按页处理），但额外做两件事：定
     * {@code WarpZoneControl}、把食人花全部置为不活动。原版在「该对象的页号到达当前页」
     * 那一帧执行（asm:3567），本工程解码是整关一次跑完，故这里按
     * {@code 列 >>> 4 <= 相机右缘页} 逐帧比对，且每处只触发一次。
     *
     * <p>包内可见：{@code SelfTest.warpZone()} 要直接驱动它做确定性断言
     * （{@code step()} 里 {@code stepCamera()} 会按玩家位置重算相机，测不到「刚好越过」这一帧）。
     */
    void stepWarpZones() {
        List<Integer> cols = level.warpZoneColumns();
        int rightPage = (camera.leftBound() + 255) >>> 8;
        while (warpZonesTriggered < cols.size()
                && (cols.get(warpZonesTriggered) >>> 4) <= rightPage) {
            triggerWarpZone();
            warpZonesTriggered++;
        }
    }

    /**
     * 照 asm:3569-3580 定 {@code WarpZoneControl} 并杀食人花。
     *
     * <p>编号规则（{@code ldx #$04} 起按两个条件各 {@code inx} 一次）：
     * 世界 1 → 4；世界 &gt; 1 → 5；世界 &gt; 1 且地面关（{@code AreaType == 1}，
     * asm:3571-3575 的 {@code dey / bne}）→ 6。这三档对应 asm:12293-12296
     * 用低 2 位取 {@code WarpZoneNumbers} 的起始偏移。
     */
    private void triggerWarpZone() {
        if (level.world() == 1) {
            warpZoneControl = 4;
        } else {
            warpZoneControl = level.areaType() == 1 ? 6 : 5;
        }
        // asm:3579-3580：lda #PiranhaPlant / jsr KillEnemies —— 槽 0-4 里的食人花全部失效。
        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            if (it.next() instanceof PiranhaPlant) {
                it.remove();
            }
        }
    }

    /**
     * 循环命令门控与回卷，照 asm:7827-7866 {@code ProcLoopCommand} + asm:7797
     * {@code ExecGameLoopback}。
     *
     * <p>三件事按原版顺序：
     * <ol>
     *   <li><b>挂标志</b>：渲染器页号到达某个 45 号对象所在页时 {@code inc LoopCommand}。
     *       原版是在解析该列时做，本工程整关预解码，所以改成比对页号（与滚动锁、
     *       传输区同一套时机口径）。</li>
     *   <li><b>结算</b>：只在解析器位于本页第 0 列时判（原版 {@code CurrentColumnPos == 0}，
     *       即 asm:7829-7831）。相机静止时这个窗口会一直保持（见 {@link #parserColumn}），
     *       所以一次挂起的标志有多个帧的判定机会，一旦判中立刻清标志（asm:7860
     *       {@code InitLCmd}），不会重复回卷。</li>
     *   <li><b>回卷</b>：判定要求回卷时把玩家与相机各退四页、敌人对象流从头再解。</li>
     * </ol>
     */
    protected void stepLoopCommand() {
        int page = parserPage();
        // 1. 解到循环命令对象 → 挂标志（asm:3404 inc LoopCommand）
        java.util.List<Integer> cols = level.loopColumns();
        while (loopsParsed < cols.size() && (cols.get(loopsParsed) >>> 4) <= page) {
            loopCommand.noteParsed();
            loopsParsed++;
        }
        // 2. 列号 0 才结算，等价于原版的 CurrentColumnPos == 0（同一页内可判定多次，
        //    标志在首次判中后即清，与 asm:7860 一致）
        boolean columnZero = parserColumn() == 0;
        LoopCommand.Result r = loopCommand.evaluate(level.world(), page, columnZero,
                Fixed.px(player.y), player.onGround());
        if (r.verdict == LoopCommand.Verdict.LOOPBACK) {
            applyLoopback(r);
        }
    }

    /**
     * 执行回卷，照 asm:7797-7825 {@code ExecGameLoopback} + 紧随其后的 {@code KillAllEnemies}。
     *
     * <p>原版逐项把玩家 / 当前页 / 屏幕左右缘页 / 对象页各减 4 页，本工程对应的是
     * 玩家 {@code x} 与相机 {@code leftBound} 各退 {@code 4*256} 像素，再用
     * {@link EnemySpawner#rewind()} 复刻「敌人流清零重解」。关卡地形不回退：
     * 本工程整关预解码，几何是静态的，原版重画关卡也只是把同样的地形再画一遍。
     */
    private void applyLoopback(LoopCommand.Result r) {
        int shiftPx = 4 * 256;
        camera.setLeftBound(Math.max(0, camera.leftBound() - shiftPx));
        player.x = Math.max(0, player.x - shiftPx * Fixed.PIXEL);
        // asm:7863 jsr KillAllEnemies：敌人槽全清。库巴火与锤子是本工程另开的列表，
        // 同属「关卡里已有的敌方投掷物」，一并清掉，否则退回四页后会被残留火焰烧到。
        enemies.clear();
        bowserFlames.clear();
        hammers.clear();
        vines.clear();                                 // 藤占敌人槽 5，KillAllEnemies 一并清
        // 食人花在原始版本里是「画竖管时顺带生成」的，KillAllEnemies 把它们清掉之后，
        // 回卷重新解析到那些管时又会再种一遍。本工程不在对象流里建花，所以这里补种。
        spawnPiranhaPlants(level);
        enemySpawner.rewind();
        loopBackOffset = r.backOffset;
        loopBacks++;
    }

    /**
     * 藤蔓逐帧生长并写可攀瓦片，照 smbdis.asm:6706 {@code VineObjectHandler}。
     *
     * <p>两件事在同一帧做完（原版 {@code VineHeight++} 之后紧接着
     * {@code RunVSubs → WrCMTile}）：长 1 像素，然后在「藤尖 +16 像素」那一格
     * 写 {@code $26}。藤是<b>每 2 帧</b>长 1 像素（{@code FrameCounter} 的 bit1，
     * asm:6716-6719），16 像素要 32 帧才走完，所以同一格会被反复写——
     * 原版也是每帧都试写、非空格就跳过。写下去的 {@code $26} 不回收，
     * 于是从砖顶到藤尖下方 16 像素整条藤都留着可攀瓦片（详见 {@link Vine}）。
     */
    private void stepVines() {
        for (Vine v : vines) {
            v.step(frame);
            // asm:6721-6723：藤高不到 8 像素时原版直接 rts，既不画也不算离屏位。
            if (v.height() < Tuning.VINE_KILLABLE_HEIGHT) {
                continue;
            }
            // asm:6726-6741 KillVine：离屏位 %00001100 非零 → 清掉所有藤对象、
            // VineFlagOffset / VineHeight 归零，然后 WrCMTile 因高度为 0 而不再写瓦片。
            if (offscreenForVine(v.column, camera.leftBound())) {
                vines.clear();
                return;
            }
            int row = v.climbableRow();
            if (row < 0) {
                continue;
            }
            // asm:6733-6734：da ($06),y / bne ExitVH —— 该格非空就不写，不覆盖既有地形。
            if (tileMap.tileAt(v.column, row) == 0) {
                tileMap.setTile(v.column, row, Tuning.VINE_TILE, TileMap.Collision.PASSABLE);
            }
        }
    }

    /**
     * 藤的「整片回收」判定，照 asm:6735-6741 {@code lda Enemy_OffscreenBits /
     * and #%00001100 / beq WrCMTile}。
     *
     * <p>离屏字节的布局是 {@code (Y 位 << 4) | (X 位 >> 4)}（asm:14870-14884
     * {@code GetOffScreenBitsSet}），掩码 {@code %00001100} 只看 X 位的高两位，
     * 即 {@code XOffscreenBitsData}（asm:14903-14905）里的档 {@code 8/c/e/f}（左缘）
     * 与档 {@code 7}（右缘）。把 {@code DividePDiff}（asm:14979-14995）的
     * 「差值 / 8 取档、>= $38 走默认档」折算成几何判定：
     * <ul>
     *   <li><b>左缘</b>：{@code 16 位差值 = 0 - X >= 0}（即屏幕 X &lt;= 0）时进档 8，
     *       档 8 就含 bit3 → 判离屏，且越往左档越高（全是 bit3 置位）；</li>
     *   <li><b>右缘</b>：{@code 255 - X} 落在 0..7（即屏幕 X &gt;= 248）时进档 0，
     *       位模式 {@code $7f} 含 bit2 → 判离屏；再往右越页 → {@code $ff}。</li>
     * </ul>
     * 注意这条比敌人碰撞用的 {@code %0100}（左缘 8 像素）更早：藤一贴到左边界就回收。
     */
    static boolean offscreenForVine(int column, int leftBound) {
        int screenX = column * 16 - leftBound;
        return screenX <= 0 || screenX >= 248;
    }

    /**
     * 顶出道具，照 asm:7126 {@code SetupPowerUp} + asm:7144-7152 的类型判定。
     *
     * <p>出什么<b>不取决于块</b>，而取决于玩家当前形态（asm:7144-7151）：
     * <pre>
     * PlayerStatus == 0（小）  → PowerUpType = 0 蘑菇
     * PlayerStatus == 1（大）  → PowerUpType = 1 火之花
     * PlayerStatus == 2（火焰）→ lsr 之后仍是 1    火之花
     * </pre>
     * 所以同一个块，小马里奥顶出来是蘑菇，大马里奥顶出来就是火之花。
     */
    private void spawnPowerUp(int tx, int ty) {
        Item.Type type = player.form == Player.Form.SMALL ? Item.Type.MUSHROOM : Item.Type.FIRE_FLOWER;
        items.add(Item.spawnedFromBlock(type, tx * 16, blockTopPx(ty)));
        emit(Event.Type.SOUND, "growpowerup");           // asm:7152 Sfx_GrowPowerUp
    }

    /**
     * 瓦片行号 → 该行顶边的<b>逻辑像素 y</b>（含状态栏偏移）。
     *
     * <p>TileMap 第 0 行对应世界 y={@link Tuning#STATUS_BAR_HEIGHT}（asm:13082-13085），
     * 所以出物位置不能直接用 {@code ty * 16}——那会让道具比砖块高出 32px，
     * 悬在半空、玩家站着吃不到。
     */
    private static int blockTopPx(int ty) {
        return (ty << 4) + Tuning.STATUS_BAR_HEIGHT;
    }

    /** 拾取一枚金币：计数 +1，满 100 清零并加一命（asm:12230 附近语义）。 */
    private void addCoin() {
        coins++;
        // asm:6998（金块转出的金币）与 asm:12125（地面静态金币）都会 inc 这份从不归零的累计，
        // 它只喂 asm:5861 的隐藏 1-up 判定，跟 HUD 的 coins 是两笔账。
        coinTallyFor1Ups++;
        score += 200;
        if (coins >= 100) {
            coins -= 100;
            lives++;
            emit(Event.Type.SOUND, "oneup");
        }
        emit(Event.Type.HUD, "coins=" + coins);
    }

    /**
     * 玩家是否已掉出屏幕下沿，照 asm:6447 {@code lda Player_Y_HighPos / cmp #$02}。
     *
     * <p>原版 y 由 8 位低位 {@code Player_Y_Position} 与高位 {@code Player_Y_HighPos}
     * 拼成，高位到 2 即 y ≥ 512 像素。这里直接按定点像素比较。
     */
    private boolean playerBelowScreen() {
        return Fixed.px(player.y) >= Player.Y_HIGH_POS_LIMIT;
    }

    /**
     * 推进场上道具，照 asm:7162 {@code PowerUpObjHandler}。
     *
     * <p>掉落屏幕下沿即销毁（原版 {@code OffscreenBoundsCheck} 的等价语义），
     * 否则一件掉出地图的道具会永久占着列表。
     */
    protected void stepItems() {
        for (Item it : items) {
            it.step(frame, timerControl, tileMap);
            if (it.bottomPx() > Player.Y_HIGH_POS_LIMIT) {
                it.dead = true;
            }
        }
        items.removeIf(it -> it.dead);
    }

    /**
     * 关卡计时递减，照 asm:6439 {@code RunGameTimer}。
     *
     * <p>控制值每帧减 1，归零时重置为 {@link Tuning#GAME_TIMER_CTRL} 并让游戏内时间
     * 减 1；时间归零即「时间到」（asm:6468 {@code TimeUpOn}），玩家死亡。
     *
     * <p>三道门控，缺一不可：
     * <ul>
     *   <li>asm:6441：子程序号 &lt; 8 时不递减——<b>过关演出期间时间是冻住的</b>。
     *       {@code FlagpoleSlide}=4、{@code PlayerEndLevel}=5 都落在这区间；</li>
     *   <li>asm:6444：死亡动画期间不递减；</li>
     *   <li>asm:6447：玩家掉出屏幕下沿时不递减。</li>
     * </ul>
     *
     * <p>注意别和 {@code AwardGameTimerPoints}(asm:10522) 混淆：那是升旗流程里
     * 把剩余时间换成分数的逻辑，方向相反，且发生在演出之后。
     *
     * <p><b>调用顺序有语义</b>：原版 asm:5334 {@code FlagpoleRoutine} 先于
     * asm:5335 {@code RunGameTimer}，所以本方法必须排在 {@link #stepLevelExit()} 之后。
     * 若反了，抓杆那一帧会先扣一格时间，甚至在同一帧把时间扣到 0 而判死，
     * 白吞掉一次通关。
     */
    protected void stepTimer() {
        // asm:786-789：主计时控制非 0 时所有计时器停摆（受伤闪烁、死亡动画期间时间冻结）。
        if (timerControl != 0) {
            return;
        }
        // 城堡关通关演出期间时间冻结：原版此时 OperMode 已切到 VictoryMode(2)，
        // 根本不会走 RunGameTimer（asm:5335）。
        if (victoryTask != VictoryTask.NONE) {
            return;
        }
        if (gameEngineSubroutine < SUB_CTRL_THRESHOLD) {
            return;
        }
        if (player.life != Player.Life.ALIVE) {
            return;
        }
        if (playerBelowScreen()) {
            return;
        }
        gameTimerCtrl--;
        if (gameTimerCtrl > 0) {
            return;
        }
        gameTimerCtrl = Tuning.GAME_TIMER_CTRL;
        // asm:6452-6460：倒计时正好到 100 时播「时间快到了」，此后不再播。
        if (timeLeft == 100) {
            emit(Event.Type.SOUND, "timewarn");
        }
        if (timeLeft > 0) {
            timeLeft--;
        }
        if (timeLeft == 0) {
            // 时间到：无论大小形态一律致死（原版经 ForceInjury → KillPlayer）
            emit(Event.Type.SOUND, "timeup");
            killPlayer();
        }
    }

    /**
     * 实体间碰撞：玩家 × 道具拾取，照 asm:11244 {@code HandlePowerUpCollision}。
     *
     * <p><b>与敌人碰撞的顺序关系</b>：原版玩家碰撞敌人与碰撞道具是同一个
     * {@code PlayerEnemyCollision} 分派里的不同分支，本移植把敌人碰撞放在前面的
     * {@link #stepEnemyCollision()}（隔帧生效），道具拾取放在这里每帧判定——
     * 道具是按帧移动的，隔帧会漏掉擦身而过的帧。
     */
    protected void stepEntityCollision() {
        if (player.life != Player.Life.ALIVE) {
            return;
        }
        int pL = player.boxLeft();
        int pT = player.boxTop();
        int pR = player.boxRight();
        int pB = player.boxBottom();

        for (Item it : items) {
            if (it.dead || !it.isMoving()) {
                // 上升段的道具还不能吃，asm:7201-7203 `cmp #$06 / bcc ExitPUp`
                continue;
            }
            if (!it.overlaps(pL, pT, pR, pB)) {
                continue;
            }
            pickUp(it);
        }
        items.removeIf(it -> it.dead);
    }

    /**
     * 吃道具，照 asm:11244 {@code HandlePowerUpCollision}。
     *
     * <p>固定给 1000 分（asm:11246-11247 {@code lda #$06 / jsr SetupFloateyNumber}，
     * 控制码 6 对应 {@code FloateyNumTileData} 的 1000），播放 {@code Sfx_PowerUpGrab}，
     * 然后按类型分流：
     * <ul>
     *   <li>蘑菇 / 火之花：小 → 超级；超级 → 火焰；已是火焰则<i>什么都不做</i>
     *       （asm:11256-11258 {@code beq UpToSuper} / {@code cmp #$01} / {@code bne NoPUp}）。</li>
     *   <li>1-up：点数控制码改成 {@code $0b}（显示 1UP），<b>不加分</b>，加一条命。</li>
     *   <li>星星：无敌计时置 {@code $23} 并播星人音乐（asm:11250-11253）。</li>
     * </ul>
     */
    private void pickUp(Item it) {
        it.dead = true;
        if (it.type == Item.Type.ONE_UP) {
            // asm:11262 SetFor1Up：控制码换成 $0b（1UP），不加分
            makeFloateyNum(FLOATEY_ONE_UP_CTRL, it.leftPx(), it.topPx());
            lives++;
            emit(Event.Type.SOUND, "oneup");
            emit(Event.Type.HUD, "lives=" + lives);
            return;
        }
        makeFloateyNum(FLOATEY_POWERUP_CTRL, it.leftPx(), it.topPx());
        emit(Event.Type.SOUND, "powerup");

        switch (it.type) {
            case MUSHROOM, FIRE_FLOWER -> {
                if (player.form == Player.Form.SMALL) {
                    growTo(Player.Form.BIG);                 // asm:11255 UpToSuper
                } else if (player.form == Player.Form.BIG) {
                    growTo(Player.Form.FIRE);                // asm:11260-11265 置 PlayerStatus = 2
                }
                // 已是火焰形态：asm:11258 NoPUp，什么都不做
            }
            case STAR -> {
                player.injuryTimer = STAR_INVINCIBLE_TIMER;  // asm:11250 lda #$23
                starTimerActive = true;
                emit(Event.Type.SOUND, "starpower");         // asm:11252 StarPowerMusic
            }
            default -> {
            }
        }
    }

    /** 吃道具的固定点数控制码，asm:11246 {@code lda #$06}（1000 分）。 */
    static final int FLOATEY_POWERUP_CTRL = 6;

    /** 1-up 的点数控制码，asm:11262 {@code lda #$0b}。 */
    static final int FLOATEY_ONE_UP_CTRL = 0x0b;

    /** 星人无敌时长，asm:11250 {@code lda #$23}。 */
    static final int STAR_INVINCIBLE_TIMER = 0x23;

    /**
     * 星快用完时把区域曲换回来的计时阈值，asm:5342 {@code cmp #$04}。
     *
     * <p>不是「到 0 才换」：原版提前 4 个区间计时单位（4×21≈84 帧）就
     * {@code jsr GetAreaMusic}，让星曲淡出、区域曲先起，避免无敌刚结束那一下突兀。
     */
    static final int STAR_MUSIC_RESTORE_AT = 0x04;

    /**
     * 变身，照 asm:11268 {@code UpToSuper} / {@code UpToFiery} 的 {@code SetPRout} 语义。
     *
     * <p>原版置 {@code PlayerChangeSize} 让玩家在 20 帧里闪烁变形（{@link Player.Life#TRANSFORMING}），
     * 期间控制被夺走。这里复用同一条状态，变形结束后回到 {@link Player.Life#ALIVE}。
     */
    private void growTo(Player.Form target) {
        // 变身前的形态决定动画方向（变大 vs 变小），所以先记目标再切状态
        player.form = target;
        player.life = Player.Life.TRANSFORMING;
        player.animCtrl = 0;
        player.animTimer = 0;
        transformTimer = TRANSFORM_FRAMES;
        emit(Event.Type.SOUND, target == Player.Form.FIRE ? "firepower" : "grow");
    }

    /** 变身动画帧数，照 asm:14645 附近 {@code Player_ChangeSize} 的计数。 */
    static final int TRANSFORM_FRAMES = 20;

    /** 变身剩余帧数。 */
    int transformTimer;


    /**
     * 通关判定：旗杆关看旗杆列，城堡关看斧头（需求 L-06）。
     *
     * <p>旗杆：玩家右边界越过旗杆列即挂杆（asm:12168 {@code FlagpoleCollision}），
     * 随后进入通关演出 {@code exitPhase}（下滑 → 右行进城堡）。
     * 城堡：玩家碰到斧头瓦片 {@code $c5} 即通关（asm:4023 {@code CastleBridgeObj} 的链式拆除入口）。
     *
     * <p><b>未做的部分不掩饰</b>：滑杆演出之后的升旗/计分结算/切下一关
     * （{@code EndOfLevel}）、斧头砍断吊桥的连锁动画都还没搬。
     */
    protected void stepLevelExit() {
        // 演出途中死亡就中止，别让尸体继续滑杆/前行。
        if (player.life != Player.Life.ALIVE) {
            exitPhase = ExitPhase.NONE;
            return;
        }
        // 已进入通关演出则先推进演出，不再做碰撞检测。
        if (advanceExitSequence()) {
            return;
        }
        // 城堡关 VictoryMode（asm:1113）：塌桥及其后的四个子任务。
        // 一旦进入就不再回落做碰撞检测，否则每帧都会重复触发斧头分支。
        if (stepVictoryMode()) {
            return;
        }
        // 塌桥演出优先于「已通关就收工」的判断：原版拆桥要逐块进行（asm:10096
        // RemoveBridge 每次只拆一块），若先因 levelComplete 返回，桥会停在第一块。
        if (bridgeCollapsing) {
            stepBridgeCollapse();
            return;
        }
        if (levelComplete) {
            return;
        }
        if (level.exit() == Level.Exit.AXE) {
            if (touchesAxe() && !bridgeCollapsing) {
                // asm:4023 CastleBridgeObj：碰到斧头 → 斧头消失、桥开始逐块塌。
                // 原版随后让 Bowser 掉下去（BridgeCollapse 里查 Bowser 的状态），
                // 库里现在有 Bowser 实体（$2d），但库巴被打倒与桥塌各自独立触发：
                // 库巴死亡只发出音效/计分（Bowser.kill），桥仍由 axe 这里开始逐块塌。
                // 这一段是原版 asm:10096 RemoveBridge 的真实行为，不是自创分支。
                bridgeCollapsing = true;
                bridgeCollapseOffset = 0;
                bridgeCollapseTimer = 0;
                levelComplete = true;
                // asm:12128 HandleAxeMetatile：把 OperMode 置 2（VictoryMode）、
                // OperMode_Task 清 0。本移植用 victoryTask 表达同一件事：
                // BRIDGE_COLLAPSE 即 OperMode_Task=0，塌桥期间不跑敌人（asm:1116）。
                victoryTask = VictoryTask.BRIDGE_COLLAPSE;
                emit(Event.Type.SCORE, "axe");
                emit(Event.Type.SOUND, "axe");
                tileMap.setTile(axeCol(), AXE_ROW, 0, TileMap.Collision.PASSABLE);
            }
            return;
        }
        int col = flagpoleColumn();
        if (col < 0) {
            return;
        }
        if (Fixed.px(player.x) + player.boxWidth() >= col << 4) {
            // 分值取决于触碰瞬间的高度（asm:6612 GiveFPScr）。
            score += flagpoleScore(Fixed.px(player.y));
            emit(Event.Type.SCORE, "flagpole");
            emit(Event.Type.SOUND, "flagpole");
            // 抓住旗杆：切到爬杆态并开始下滑（asm:12168 FlagpoleCollision
            // 设 Player_State = 爬杆，随后 GameEngineSubroutine = FlagpoleSlide）。
            player.playerState = Player.STATE_CLIMB;
            snapToPole(col);
            exitPhase = ExitPhase.SLIDE;
            gameEngineSubroutine = SUB_FLAGPOLE_SLIDE;
        }
    }

    // ---- 通关演出：挂杆下滑 → 强制右行走向城堡（asm:5811 FlagpoleSlide / asm:5826 PlayerEndLevel）----

    /** 旗杆下滑结束高度，asm:5819 {@code cpy #$9e}。 */
    private static final int SLIDE_END_Y = 0x9e;

    /**
     * 下滑速度，单位像素/帧。出处 asm:6037
     * {@code Climb_Y_SpeedData: dc.b $00, $ff, $20} 一族的「下」档：
     * 原版 ClimbSub 里向下按的 Y 速度就是 1 像素/帧。
     */
    private static final int SLIDE_SPEED = 1;

    /** 强制右行输入，对应 asm:5835 {@code AutoControlPlayer} 写入的 #$01。 */
    private static final Input EXIT_WALK_INPUT = new Input(false, true, false, false, true, false);

    /** 城堡「挡砖」列，惰性扫描；-1 表示本关没有（如非城堡结尾）。 */
    private int castleStopColumn = -1;
    private boolean castleStopScanned;

    /** 把玩家吸附到旗杆这一列（左边缘贴杆，照原版挂杆位置）。 */
    private void snapToPole(int col) {
        int poleX = col << 4;
        int left = poleX - player.boxWidth() / 2;
        player.x = Fixed.of(left, 0);
        player.vx = 0;
        player.xSubPixel = 0;
        player.xMoveForce = 0;
        player.vy = 0;
        player.yDummy = 0;
    }

    /**
     * 推进通关演出。返回 true 表示本帧已由演出接管。
     *
     * <p>原版流程（asm:5811 起）：
     * ① 挂杆下滑到 Y = {@code $9e}；
     * ② 之后 AutoControlPlayer 强制右行，玩家走进城堡门口的挡砖；
     * ③ 原版接着播升旗、计分结算、切换下一关（{@code EndOfLevel}）。
     * <b>第 ③ 步还没搬</b>：这里只把 levelComplete 置起，交给上层决定。
     */
    private boolean advanceExitSequence() {
        switch (exitPhase) {
            case SLIDE:
                stepSlideDown();
                return true;
            case WALK:
                stepWalkToCastle();
                return true;
            case DONE:
                // 走进城堡之后接着跑升旗与结算（asm:10453 RunStarFlagObj）。
                // 这一段不接管「整体步骤」：玩家已不再受控，但敌人/计时/渲染照常。
                stepStarFlag();
                return true;
            default:
                return false;
        }
    }

    /**
     * 升旗与结算，照 asm:10453 {@code RunStarFlagObj}。
     *
     * <p>五个任务串成一条链，每步做完就 {@code inc StarFlagTaskControl} 推进下一步。
     * 这里的每个数值都来自汇编，不是估计值。
     */
    /**
     * 只推进升旗状态机一步，供自测逐帧核对（{@link #stepStarFlag} 的正常调用点在
     * {@link #advanceExitSequence} 的 {@code DONE} 分支，要先跑完整个滑杆+右行演出）。
     *
     * <p>包级可见，不进公共 API。
     */
    void flagTaskTick() {
        stepStarFlag();
    }

    private void stepStarFlag() {
        switch (flagTask) {
            case IDLE ->
                // asm:10459 StarFlagExit：任务号为 0 时什么都不做。
                // 由 stepWalkToCastle 走进城堡后推进到 FIREWORKS。
                { }
            case FIREWORKS -> stepGameTimerFireworks();
            case TIME_SCORE -> stepAwardGameTimerPoints();
            case RAISE_FLAG -> stepRaiseFlag();
            case DELAY_END -> stepDelayToAreaEnd();
            case NEXT_AREA -> stepNextArea();
        }
    }

    /**
     * 决定本次过关放几发烟花。
     *
     * <p><b>这是自定义规则，不是原版复刻。</b>原版 asm:10467 {@code GameTimerFireworks}
     * 只看游戏时间末位（1/3/6 → 1/3/6 发，其余不放），且已核实
     * {@code FireworksCounter} 在全反汇编里只有定义 + 4 处读写，没有任何一处碰命数、
     * 金币或杀敌数。此处按用户要求在时间末位之外叠加表现加成，属于**偏离复刻**，
     * 已在 {@code docs/06} 单列，注释里也无法给出 {@code asm:行号}（原版无此逻辑）。
     *
     * <pre>
     * 基数：时间末位 1→1、3→3、6→6、其它→0        （保留原版手感，asm:10469-10478）
     * +2   本关一次没死               （{@link #FW_BONUS_NO_DEATH}）
     * +1   每消灭 {@link #FW_KILLS_PER_BONUS} 个敌人，最多 +{@link #FW_BONUS_KILLS_MAX}
     * +1   金币达到 {@link #FW_COIN_THRESHOLD} 枚
     * 合计封顶 {@link #FW_MAX} 发，为 0 则不放
     * </pre>
     *
     * <p><b>为什么封顶 6</b>：爆炸位置表 {@link #FIREWORKS_X_POS}/{@link #FIREWORKS_Y_POS}
     * 各只有 6 项（asm:8627-8632），{@code idx = fireworksCounter + fireworksState}
     * 必须落在 0..5。令 {@code fireworksState = 6 - 发数}，N 发正好用掉表末尾 N 项——
     * 这正是原版 {@code ldy #$05/#$03/#$00} 在做的事（它自注 "possibly not necessary"）。
     * 发数一旦超过 6，这个映射就失效，只能任取位置，所以上限就定在 6。
     */
    private void stepGameTimerFireworks() {
        int n = fireworksBaseForTimeDigit(timeLeft % 10);
        if (deaths == 0) {
            n += FW_BONUS_NO_DEATH;
        }
        n += Math.min(killCount / FW_KILLS_PER_BONUS, FW_BONUS_KILLS_MAX);
        if (coins >= FW_COIN_THRESHOLD) {
            n += FW_BONUS_COINS;
        }

        if (n <= 0) {
            // 沿用原版 asm:10479 的 `#$ff` 约定，且必须存 -1 而不是 0xff：
            // 判定处 stepRaiseFlag 是 `> 0`，存 255 会变成放 255 颗、白加 127500 分。
            fireworksCounter = -1;
            fireworksState = 0;
        } else {
            n = Math.min(n, FW_MAX);
            fireworksCounter = n;
            fireworksState = FW_MAX - n;      // N 发正好用掉位置表末尾 N 项
        }
        fireworksTimer = 0;      // 进这一步时 FrenzyEnemyTimer 早已归零，允许立刻放第一发
        flagTask = FlagTask.TIME_SCORE;
    }

    /** 原版 asm:10469-10478 的基数：时间末位 1/3/6 → 1/3/6 发，其余 0 发。 */
    static int fireworksBaseForTimeDigit(int lastDigit) {
        return switch (lastDigit) {
            case 1 -> 1;
            case 3 -> 3;
            case 6 -> 6;
            default -> 0;
        };
    }

    // ---- 自定义烟花加成的可调参数（无 asm 依据，改这里即可调平衡）----

    /** 本关一次没死的加成发数。 */
    static final int FW_BONUS_NO_DEATH = 2;

    /** 每消灭多少个敌人加 1 发。 */
    static final int FW_KILLS_PER_BONUS = 10;

    /** 击杀加成最多加几发。 */
    static final int FW_BONUS_KILLS_MAX = 2;

    /** 金币加成门槛（枚）。 */
    static final int FW_COIN_THRESHOLD = 20;

    /** 达到金币门槛加几发。 */
    static final int FW_BONUS_COINS = 1;

    /** 发数上限，受位置表项数约束（见 {@link #stepGameTimerFireworks}）。 */
    static final int FW_MAX = FIREWORKS_X_POS.length;

    /**
     * asm:10484 {@code AwardGameTimerPoints}：剩余时间换成分数。
     *
     * <p>每 4 帧扣 1 格时间、加 50 分（asm:10486-10499）。时间全部换完（三个数位都为 0）
     * 就进下一步。扣时间的节拍靠 {@code FrameCounter & 4}（asm:10489 {@code and #%00000100}），
     * 即每 8 帧里有一半的帧（4 帧）动手，所以是「4 帧换 1 格」。
     */
    private void stepAwardGameTimerPoints() {
        if (timeLeft == 0) {
            flagTask = FlagTask.RAISE_FLAG;
            return;
        }
        if ((frame & 0x04) != 0) {
            emit(Event.Type.SOUND, "timertick");          // asm:10492 Sfx_TimerTick
        }
        timeLeft--;
        score += 50;                                     // asm:10498-10500 加 50 分
        emit(Event.Type.HUD, "time=" + timeLeft);
        emit(Event.Type.SCORE, "time");
    }

    /**
     * asm:10516 {@code RaiseFlagSetoffFWorks}：旗子每帧升 1 像素，升到 {@link #FLAG_Y_TOP}
     * 后按 {@link #fireworksCounter} 点烟花（两发之间隔 {@link #FIREWORKS_INTERVAL} 帧），
     * 放完设 6 帧间隔计时器，然后进最后一步。
     */
    private void stepRaiseFlag() {
        if (flagY > FLAG_Y_TOP) {
            flagY--;                                     // asm:10520 dec Enemy_Y_Position
            return;
        }
        if (fireworksCounter > 0) {
            // asm:10522-10523 是 `beq` + `bmi` 两条：0 和负数都不放。
            // 负数来自 asm:10479 的 `#$ff`，本移植存为 -1（见 stepGameTimerFireworks）。
            // 与原版一致：这一帧只是把 Fireworks 塞进 frenzy 队列，
            // 真正生成与计分由 stepFireworksBursts 负责。
            spawnFireworkIfDue();
            return;
        }
        // 没有烟花（或放完了）：asm:10528 DrawFlagSetTimer 设 6 帧间隔计时器
        flagDelayTimer = FLAG_DELAY_FRAMES;
        flagTask = FlagTask.DELAY_END;
    }

    /**
     * asm:8628 {@code InitFireworks}：受 {@code FrenzyEnemyTimer}（32 帧）节流，
     * 到点就 {@code dec FireworksCounter} 并生成一发烟花。
     *
     * <p>位置：{@code 旗杆X - 48 + FireworksXPosData[counter + state]}、
     * {@code FireworksYPosData[counter + state]}。表共 6 项，靠 {@link #fireworksState}
     * 让 N 发正好用掉末尾 N 项——这也是原版那行 "possibly not necessary" 的 {@code adc}
     * 真正在干的事：不加它，6 发表会越界、1 发也不会落在最后一个位置。
     */
    private void spawnFireworkIfDue() {
        if (fireworksTimer > 0) {
            fireworksTimer--;
            return;
        }
        fireworksTimer = FIREWORKS_INTERVAL;
        fireworksCounter--;                              // asm:8636 dec FireworksCounter
        int idx = fireworksCounter + fireworksState;
        if (idx < 0 || idx >= FIREWORKS_X_POS.length) {
            idx = Math.max(0, Math.min(idx, FIREWORKS_X_POS.length - 1));
        }
        int poleCol = flagpoleColumn();
        int x = (poleCol < 0 ? 0 : poleCol * Tuning.TILE) - 0x30 + FIREWORKS_X_POS[idx];
        fireworks.add(new Firework(x, FIREWORKS_Y_POS[idx]));
        fireworksFired++;
        emit(Event.Type.FIREWORKS, "burst:" + fireworksFired);
    }

    /**
     * 烟花爆炸推进，照 asm:10410 {@code RunFireworks}：每 8 帧换一帧图案，
     * 画满 3 帧后播 Sfx_Blast 并加 500 分（{@code FireworksSoundScore}）。
     *
     * <p>与升旗状态机无关：飞出最后一发后旗子流程立刻往下走，爆炸自己在这条
     * 独立列表里继续播完——原版也是同一个道理（object buffer 里各跑各的）。
     */
    public void stepFireworksBursts() {
        for (Firework fw : fireworks) {
            if (fw.step()) {
                emit(Event.Type.SOUND, "fireworks");     // asm:10431 Sfx_Blast
                score += 500;                            // asm:10433-10434 500 分
                emit(Event.Type.SCORE, "fireworks");
            }
        }
        fireworks.removeIf(fw -> !fw.alive());
    }

    /** 升完旗后的等待帧数，asm:10545 {@code lda #$06 / sta EnemyIntervalTimer,x}。 */
    private static final int FLAG_DELAY_FRAMES = 6;

    private int flagDelayTimer;

    /**
     * asm:10554 {@code DelayToAreaEnd}：等间隔计时器归零、终点音乐播完，才切下一关。
     *
     * <p>原版查的是 {@code EventMusicBuffer}；本移植没有那个缓冲，用固定等待
     * {@link #END_MUSIC_FRAMES} 帧替代，并如实注明这不是精确还原。
     */
    private void stepDelayToAreaEnd() {
        if (flagDelayTimer > 0) {
            flagDelayTimer--;
            return;
        }
        if (endMusicWait > 0) {
            endMusicWait--;
            return;
        }
        flagTask = FlagTask.NEXT_AREA;
    }

    /** 终点音乐的大致时长（帧）。原版等 EventMusicBuffer 空，这里用固定值。 */
    private static final int END_MUSIC_FRAMES = 120;
    private int endMusicWait = END_MUSIC_FRAMES;

    /**
     * 隐藏 1-up 块的累计金币门槛，逐字节照抄 asm:5829 {@code Hidden1UpCoinAmts}。
     *
     * <p>下标是 {@code WorldNumber}（0 基），即「本世界通关进 -4 时，
     * {@code CoinTallyFor1Ups} 至少要到多少，下一世界的 -1 才长隐藏 1-up 块」。
     * 原文 {@code dc.b $15,$23,$16,$1b,$17,$18,$23,$63}。
     */
    static final int[] HIDDEN_1UP_COIN_AMTS = {0x15, 0x23, 0x16, 0x1b, 0x17, 0x18, 0x23, 0x63};

    /**
     * asm:5852 {@code RdyNextA}：任务号到 5 之后推进关卡号，算出下一关。
     *
     * <pre>
     * LevelNumber++（即 stage）
     * 若 LevelNumber == $03 且本世界累计金币达标 → 置 Hidden1UpFlag（asm:5856-5863）
     * AreaNumber++ → LoadAreaPointer → ChgAreaMode（重开一关）
     * </pre>
     *
     * <p>本移植把「重建关卡」交给上层 {@code MarioGame}：这里只把目标 world/stage
     * 与 {@link #areaComplete} 置好。这样 World 不必在自己身上做破坏性重置。
     *
     * <p>隐藏 1-up 的标志置位见上面那段：判据是 {@link #coinTallyFor1Ups}（从不归零的累计）
     * 而非 HUD 的 {@link #coins}，查表 {@link #HIDDEN_1UP_COIN_AMTS}。
     */
    private void stepNextArea() {
        if (areaComplete) {
            return;
        }
        int stage = level.stage() + 1;
        int w = level.world();
        if (stage > LevelLoader.STAGES) {
            // 打完 -4 进下一世界
            stage = 1;
            w++;
        }
        if (stage == LevelLoader.STAGES && w >= 1 && w <= LevelLoader.WORLDS) {
            // asm:5856-5863：LevelNumber 自增后等于 3，说明正要进 -4，此时结算本世界
            // 累计金币（CoinTallyFor1Ups）；够 Hidden1UpCoinAmts 的门槛就置标志，
            // 让下一世界的 -1 出现隐藏 1-up 块。
            if (coinTallyFor1Ups >= HIDDEN_1UP_COIN_AMTS[w - 1]) {
                hidden1UpFlag = true;
            }
        }
        if (w > LevelLoader.WORLDS) {
            // 全 8 世界通关：不再有下一关，停在原地
            areaComplete = true;
            nextWorld = level.world();
            nextStage = level.stage();
            gameOver = false;
            emit(Event.Type.SOUND, "gameComplete");
            return;
        }
        nextWorld = w;
        nextStage = stage;
        areaComplete = true;
        emit(Event.Type.AREA_COMPLETE, w + "-" + stage);
    }

    /** 下滑到 asm:5819 的 {@code $9e} 就停，然后转右行。 */
    private void stepSlideDown() {
        int y = Fixed.px(player.y);
        if (y >= SLIDE_END_Y) {
            exitPhase = ExitPhase.WALK;
            gameEngineSubroutine = SUB_PLAYER_END_LEVEL;
            player.playerState = Player.STATE_GROUND;
            return;
        }
        player.y = Fixed.of(Math.min(y + SLIDE_SPEED, SLIDE_END_Y), 0);
        player.vy = 0;
        stepPoleFlag();
    }

    /**
     * 三角旗跟着玩家下滑，照 asm:6592-6603 {@code FlagpoleRoutine} 的移动段。
     *
     * <p>停止条件两条，任一成立即不再下移（原版都 `bcs GiveFPScr` 直接跳去结算）：
     * <ul>
     *   <li>旗子自己到 {@link #POLE_FLAG_Y_END}（{@code $aa}，asm:6593）；</li>
     *   <li>玩家滑到 {@link #POLE_FLAG_PLAYER_STOP_Y}（{@code $a2}，asm:6596）。</li>
     * </ul>
     * 每帧 1 像素，与玩家同速（asm:6601-6603 {@code adc #$01}）。
     *
     * <p>原版还要求 {@code Player_State == 爬杆}（asm:6589-6591）；本方法只在
     * {@link ExitPhase#SLIDE} 里被调用，进入该阶段时 {@link #snapToPole} 已把
     * 状态置为 {@code STATE_CLIMB}，条件恒成立，故不再重复判。
     */
    private void stepPoleFlag() {
        if (poleFlagY >= POLE_FLAG_Y_END) {
            return;
        }
        if (Fixed.px(player.y) >= POLE_FLAG_PLAYER_STOP_Y) {
            return;
        }
        poleFlagY++;
    }

    /**
     * 右行到城堡即通关。
     *
     * <p>照 asm:5826 {@code PlayerEndLevel}：强制右行，直到玩家被城堡挡住/走到门口。
     * 判定用两条，都不靠凭空的距离常量：
     * <ul>
     *   <li>玩家右边界越过城堡挡砖 {@code $52}（asm:3765-3766 {@code CastleObject} 补的那块）；</li>
     *   <li>右行停滞 {@link #WALK_STALL_FRAMES} 帧——玩家撞上城堡墙体，原版此时即进城堡。</li>
     * </ul>
     * 实测 1-1：墙体先挡住玩家（右边界差挡砖中心几像素），所以真正生效的是停滞判定。
     */
    private void stepWalkToCastle() {
        int x = Fixed.px(player.x);
        int stop = castleStopColumn();
        boolean passed = stop >= 0 && x + player.boxWidth() >= stop << 4;
        if (x > walkLastX) {
            walkLastX = x;
            walkStallFrames = 0;
        } else {
            walkStallFrames++;
        }
        if (passed || walkStallFrames >= WALK_STALL_FRAMES) {
            exitPhase = ExitPhase.DONE;
            levelComplete = true;
            // 走进城堡后玩家不再被 AutoControlPlayer 推动（原版 PlayerEndLevel 只读
            // Player_CollisionBits 判停，位置已不再更新）。不清水平速度的话，残留的
            // 右行惯性会把玩家一路推出关卡右端、掉坑判死 -> stepPlayer 把 exitPhase
            // 重置成 NONE，升旗与切关流程再也起不来（UiSelfTest.nextAreaLoaded 实测）。
            // 注：$52 挡砖在城堡区 row 10，大马里奥（盒顶 y=160）的侧探点在 y=168/184、
            // 只覆盖 row 8/9，探不到 row 10，所以大马里奥是「穿过挡砖」靠 passed 判停，
            // 比小马里奥更依赖这里清速。
            player.xSpeedAbs = 0;
            player.xMoveForce = 0;
            player.vx = 0;
            emit(Event.Type.SOUND, "levelComplete");
            // asm:5847-5849：走进城堡后把 StarFlagTaskControl 从 0 置成 1，
            // 升旗流程从这里开始滚动。
            flagTask = FlagTask.FIREWORKS;
        }
    }

    /** 右行停滞多久判定为「已走进城堡」。1 秒 = 60 帧，取半秒留余量。 */
    private static final int WALK_STALL_FRAMES = 30;

    private int walkLastX;
    private int walkStallFrames;

    /** 惰性扫描城堡挡砖列；从旗杆列往右找，避免误命中左边的同名瓦片。 */
    private int castleStopColumn() {
        if (!castleStopScanned) {
            castleStopScanned = true;
            int from = Math.max(0, flagpoleColumn());
            for (int tx = from; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, AreaDecoder.CASTLE_STOP_BRICK_ROW)
                        == AreaDecoder.CASTLE_STOP_BRICK_METATILE) {
                    castleStopColumn = tx;
                    break;
                }
            }
        }
        return castleStopColumn;
    }

    private boolean bridgeCollapsing;
    private int bridgeCollapseOffset;
    private int bridgeCollapseTimer;

    /** 斧头所在列的访问器，塌桥时用来定位桥的右端。 */
    private int axeCol() {
        return axeColumn();
    }

    /**
     * 吊桥塌陷，照 asm:10074 {@code BridgeCollapse} 的 {@code RemoveBridge} 分支。
     *
     * <p>原版 {@code BridgeCollapseData}（asm:10068）是一串 name table 低字节：
     * <pre>
     * $1a        ; 斧头
     * $58        ; 铁链
     * $98,$96,$94,$92,$90,$8e,$8c,$8a,$88,$86,$84,$82,$80  ; 桥面 13 块，自右向左
     * </pre>
     * 每次移除一块、{@code BridgeCollapseOffset} 加一，到 {@code $0f}（15）为止；
     * 动手的节拍由 {@code BowserFeetCounter} 控制，装载值 {@code #$04}（asm:10099-10100），
     * 即每 4 帧塌一块。
     *
     * <p>桥面共 {@code AreaDecoder.CASTLE_BRIDGE_COLUMNS}=13 列，从右端向左清空。
     */
    private void stepBridgeCollapse() {
        if (bridgeCollapseOffset >= BRIDGE_COLLAPSE_STEPS) {
            // 桥已整条拆完：清掉演出标志，否则它会一直为 true，外部无法
            // 区分「正在塌」和「已经塌完」。
            // asm:10087 SetM2：塌完后静音 + 清空所有敌人槽 + 任务号 +1，
            // 于是从这里进入 VictoryMode 的第一个子任务 SETUP（asm:1123-1131）。
            bridgeCollapsing = false;
            emit(Event.Type.SOUND, "silence");
            enemies.clear();
            victoryTask = VictoryTask.SETUP;
            return;
        }
        if (bridgeCollapseTimer > 0) {
            bridgeCollapseTimer--;
            return;
        }
        bridgeCollapseTimer = BRIDGE_STEP_FRAMES;          // asm:10099 lda #$04
        int col = bridgeRightColumn() - bridgeCollapseOffset;
        if (col >= 0) {
            tileMap.setTile(col, AreaDecoder.castleBridgeRow(), 0, TileMap.Collision.PASSABLE);
        }
        bridgeCollapseOffset++;
        // asm:10116-10118：每塌一块播枪声 + 砖碎声，合起来就是吊桥崩塌的音效
        emit(Event.Type.SOUND, "blast");
        emit(Event.Type.SOUND, "breakblock");
    }

    /** 桥面块数，即 asm:10068 {@code BridgeCollapseData} 的桥面项数。 */
    private static final int BRIDGE_COLLAPSE_STEPS = 13;

    // ---- 城堡关通关演出 VictoryMode（asm:1113-1258）----

    /** 屏幕宽度（像素），原版一个 name table 的宽度。 */
    private static final int SCREEN_PX = 256;

    /** 玩家停步的横向位置，asm:1151 {@code cmp #$60}。 */
    private static final int VICTORY_STOP_X = 0x60;

    /** 滚动小数累加器，asm:1161-1165 {@code ScrollFractional += $80}，两帧滚 1 像素。 */
    private int scrollFractional;

    /**
     * 推进通关演出，返回「这一帧是否由演出接管」。
     *
     * <p>任务号与汇编跳表一一对应（asm:1123-1131）：
     * {@code BRIDGE_COLLAPSE} 是塌桥（{@code OperMode_Task}=0），
     * 之后依次 {@code SETUP → WALK → MESSAGES → END_WORLD}。
     */
    private boolean stepVictoryMode() {
        if (victoryTask == VictoryTask.NONE) {
            return false;
        }
        switch (victoryTask) {
            case BRIDGE_COLLAPSE -> {
                if (bridgeCollapsing) {
                    stepBridgeCollapse();
                }
            }
            case SETUP -> stepVictorySetup();
            case WALK -> stepVictoryWalk();
            case MESSAGES -> stepVictoryMessages();
            case END_WORLD -> stepVictoryEndWorld();
            case NONE -> { }
        }
        return true;
    }

    /**
     * asm:1135 {@code SetupVictoryMode}：算终点页、放城堡过关音乐、任务号 +1。
     *
     * <p>终点页 = {@code ScreenRight_PageLoc + 1}（asm:1137-1139）。
     * 本移植按「屏幕右端所在页」= {@code (leftBound + 255) / 256} 换算。
     */
    private void stepVictorySetup() {
        int rightPage = (camera.leftBound() + SCREEN_PX - 1) >>> 8;
        // asm:1137-1138 原版把 DestinationPageLoc 设为屏幕右缘页号 +1。
        // 但本移植的 TileMap 是**有限解码区**（1-4 只有 160 瓦片 = 2560px），
        // 原版名表滚动默认这间房后面还有内容；照抄会算出页号 10，
        // 把玩家一路推出地图右缘摔死（实测玩家 y 一直增大到死亡）。
        // 因此把目标页钳到最后一块瓦片所在页，演出不越界。
        int lastPage = Math.max(0, (tileMap.width() * Tuning.TILE - 1) >>> 8);
        destinationPageLoc = Math.min(rightPage + 1, lastPage);
        emit(Event.Type.SOUND, "winCastle");      // asm:1139-1140 EndOfCastleMusic
        victoryTask = VictoryTask.WALK;
    }

    /**
     * asm:1145 {@code PlayerVictoryWalk}：玩家右行、画面同步右滚，直到左页到达终点页
     * 且玩家已过 {@code $60}。
     *
     * <p>「这一帧是否走」由 {@link #needsVictoryWalk()} 判定，玩家推进本身在
     * {@link #stepPlayer()} 里完成（那里把输入换成强制右行，同一帧生效）；
     * 这里只负责 {@code VictoryWalkControl} 与滚动，对应 asm:1156-1170。
     */
    private void stepVictoryWalk() {
        // asm:1147-1155：位置未到就置 1，已到置 0。
        victoryWalkControl = needsVictoryWalk() ? 1 : 0;

        // asm:1158-1159：屏幕左页还没到终点页就继续滚。
        int leftPage = camera.leftBound() >>> 8;
        if (leftPage != destinationPageLoc) {
            // asm:1161-1163：小数部分加 $80，进位即滚 1 像素。
            scrollFractional += 0x80;
            int scroll = scrollFractional >>> 8;
            scrollFractional &= 0xff;
            if (scroll != 0) {
                camera.setLeftBound(camera.leftBound() + scroll);
            }
            // asm:1170：滚动期间强行把控制值置 1，留在本任务。
            victoryWalkControl++;
        }

        // asm:1171-1173：控制值为 0 说明已经走到位，进下一个任务。
        if (victoryWalkControl == 0) {
            victoryTask = VictoryTask.MESSAGES;
        }
    }

    /**
     * 是否该继续右行，照 asm:1148-1155。
     *
     * <p>页号不等于终点页 → 走；页号相等但横向位置小于 {@code $60} → 也走。
     */
    private boolean needsVictoryWalk() {
        int px = Fixed.px(player.x);
        int page = px >>> 8;
        int xOnPage = px & 0xff;
        return page != destinationPageLoc || xOnPage < VICTORY_STOP_X;
    }

    /**
     * asm:1175 {@code PrintVictoryMessages}：按世界号与计数器挑选感谢/结局文案，
     * 全部打印完（主计数器到 7）后置 {@code WorldEndTimer = 6} 并进 {@code END_WORLD}。
     *
     * <p><b>未实现</b>：{@code CurrentPlayer} 的 Luigi 分支（asm:1193-1197）——
     * 本移植只有 Mario，{@code CurrentPlayer} 恒为 0，因此永远选 "THANK YOU MARIO!"。
     */
    private void stepVictoryMessages() {
        int world = level.world();
        int msgNo = -1;                   // 要打印的消息号（$0c-$12）；-1 = 本帧不打印
        boolean setTimer = false;

        if (secondaryMsgCounter == 0) {                       // asm:1178-1179
            int p = primaryMsgCounter;
            int y = -1;                   // 「tay」之后 Y 的值；-1 = 走 IncMsgCounter
            boolean toThankPlayer = false;

            if (p == 0) {                                     // asm:1181 beq ThankPlayer
                y = 0;
                toThankPlayer = true;
            } else if (p < 9) {                               // asm:1183-1184 残留比较
                if (world != 8) {
                    if (p >= 2) {                             // asm:1190-1192 MRetainerMsg
                        y = p;
                        toThankPlayer = true;
                    }
                } else if (p >= 3) {
                    y = p - 1;                                // asm:1189 sbc #$01
                    toThankPlayer = true;
                }
            }

            if (toThankPlayer) {
                // asm:1193-1198 ThankPlayer：Mario 时 Y 不加，直接 EvalForMusic；
                // Luigi 时 iny 之后 bne 恒真、直奔 EvalForMusic，不走 SecondPartMsg。
                if (y == 0 && currentPlayer != 0) {
                    y = 1;                                    // asm:1196-1197 iny
                } else if (y != 0) {
                    y++;                                      // asm:1201 SecondPartMsg iny
                    if (world != 8) {
                        y--;                                  // asm:1204 dey
                        if (y >= 4) {
                            setTimer = true;                  // asm:1205-1206
                        } else if (y >= 3) {
                            y = -1;                           // asm:1207-1208 回 IncMsgCounter
                        }
                    }
                }
                if (!setTimer && y >= 0) {
                    // asm:1209-1211 EvalForMusic：world 8 且 Y==3 先播胜利曲。
                    if (y == 3 && world == 8) {
                        emit(Event.Type.SOUND, "victory");
                    }
                    msgNo = y + 0x0c;                         // asm:1213-1215 adc #$0c
                }
            }
        }

        if (msgNo >= 0) {
            emit(Event.Type.HUD, "victoryMessage=" + msgNo);
        }

        if (setTimer) {
            // asm:1225-1227 SetEndTimer → IncModeTask_A，跳过 IncMsgCounter。
            worldEndTimer = 0x06;
            victoryTask = VictoryTask.END_WORLD;
            return;
        }

        // asm:1216-1222 IncMsgCounter：副计数器 += 4，进位进主计数器。
        int sum = secondaryMsgCounter + 4;
        secondaryMsgCounter = sum & 0xff;
        if (sum > 0xff) {
            primaryMsgCounter = (primaryMsgCounter + 1) & 0xff;
        }

        // asm:1223-1227：主计数器到 7 才设世界结束计时。
        if (primaryMsgCounter >= 7) {
            worldEndTimer = 0x06;
            victoryTask = VictoryTask.END_WORLD;
        }
    }

    /**
     * asm:1232 {@code PlayerEndWorld}：等 {@code WorldEndTimer} 归零后决定去哪。
     *
     * <p>world 1-7 → 进下一世界第 1 关（asm:1237-1247）；
     * world 8 → 等玩家按 B（asm:1249-1257）。{@code TerminateGame} 的计分结算
     * （asm:2914 起）本移植未搬，只置 {@link #gameComplete} 与选关标志。
     */
    private void stepVictoryEndWorld() {
        if (worldEndTimer != 0) {
            return;                                          // asm:1233-1234
        }
        if (level.world() >= LevelLoader.WORLDS) {
            // asm:1235-1239 EndChkBButton：看 B 键
            if (currentInput.run && !prevInput.run) {
                worldSelectEnabled = true;                   // asm:1252-1254
                lives = -1;                                  // asm:1255-1256 清命数
                gameComplete = true;
                gameOver = true;
                emit(Event.Type.SOUND, "gameComplete");
            }
            return;
        }
        // asm:1242-1247：AreaNumber/LevelNumber 清零 → 世界号 +1 → 载入新 area
        if (areaComplete) {
            return;
        }
        nextWorld = level.world() + 1;
        nextStage = 1;
        areaComplete = true;
        emit(Event.Type.AREA_COMPLETE, nextWorld + "-" + nextStage);
    }

    /** 每塌一块的间隔帧数，asm:10099 {@code lda #$04}。 */
    private static final int BRIDGE_STEP_FRAMES = 4;

    /** 桥的最右一列：从斧头列往左找到的第一块桥面。 */
    private int bridgeRightColumn() {
        int from = Math.max(0, axeColumn());
        for (int tx = from; tx >= 0; tx--) {
            if (tileMap.tileAt(tx, AreaDecoder.castleBridgeRow())
                    == AreaDecoder.castleBridgeMetatile()) {
                return tx;
            }
        }
        return -1;
    }

    /**
     * 旗杆分档阈值，从顶端到低端。出处 asm:12152
     * {@code FlagpoleYPosData: dc.b $18, $22, $50, $68, $90}。
     *
     * <p>原版 {@code ChkFlagpoleYPosLoop}(asm:12189) 从 x=4 倒着比，取第一个
     * {@code player_Y >= data[x]} 的档位；全都够不到时用最后一档（顶端）。
     */
    private static final int[] FLAGPOLE_Y_BANDS = {0x18, 0x22, 0x50, 0x68, 0x90};

    /**
     * 各档分值。由 asm:6574 {@code FlagpoleScoreMods: dc.b $05,$02,$08,$04,$01}
     * 配 asm:6577 {@code FlagpoleScoreDigits: dc.b $03,$03,$04,$04,$04} 经
     * {@code DigitModifier}/十万位布局换算而来：5×1000 / 2×1000 / 8×100 / 4×100 / 1×100。
     */
    private static final int[] FLAGPOLE_SCORES = {5000, 2000, 800, 400, 100};

    /** 按触碰高度返回旗杆分。 */
    private int flagpoleScore(int playerY) {
        for (int i = FLAGPOLE_Y_BANDS.length - 1; i >= 1; i--) {
            if (playerY >= FLAGPOLE_Y_BANDS[i]) {
                return FLAGPOLE_SCORES[i];
            }
        }
        return FLAGPOLE_SCORES[0];
    }

    /**
     * 玩家包围盒是否触到斧头瓦片。
     *
     * <p>斧头固定写在城堡关第 6 行（{@code AreaDecoder.AXE_ROW}）、瓦片值 {@code $c5}
     * （{@code AreaDecoder.AXE_METATILE}），见 AreaDecoder.java:584-586。每个城堡关只有一把，
     * 故惰性扫一次列号后缓存，避免每帧全图扫描。
     */
    private boolean touchesAxe() {
        int col = axeColumn();
        if (col < 0) {
            return false;
        }
        int aL = col << 4;
        int aT = AXE_ROW << 4;
        int pL = player.boxLeft();
        int pT = player.boxTop();
        return player.boxRight() > aL && pL < aL + 16
                && player.boxBottom() > aT && pT < aT + 16;
    }

    /** 斧头所在列，供自测定位（包级可见，不进公共 API）。 */
    int axeColumnForTest() {
        return axeColumn();
    }

    /** 塌桥演出是否正在播放，供自测核对（包级可见，不进公共 API）。 */
    boolean bridgeCollapsingForTest() {
        return bridgeCollapsing;
    }

    /** 惰性扫描斧头列：第 {@link #AXE_ROW} 行的瓦片 {@code $c5}。 */
    private int axeColumn() {
        if (!axeScanned) {
            axeScanned = true;
            for (int tx = 0; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, AXE_ROW) == 0xc5) {
                    axeCol = tx;
                    break;
                }
            }
        }
        return axeCol;
    }

    /** 惰性扫描旗杆列：第 0 行的旗杆顶球瓦片 {@code $24}。 */
    private int flagpoleColumn() {
        if (!flagpoleScanned) {
            flagpoleScanned = true;
            for (int tx = 0; tx < tileMap.width(); tx++) {
                if (tileMap.tileAt(tx, 0) == 0x24) {
                    flagpoleColumn = tx;
                    break;
                }
            }
        }
        return flagpoleColumn;
    }

    /**
     * 旗杆列的公开访问器，供渲染层定位三角旗。
     *
     * @return 旗杆所在列；{@code -1} 表示本关没有旗杆（如城堡关）
     */
    public int poleColumn() {
        return flagpoleColumn();
    }

    /**
     * 城堡对象列的公开访问器，供渲染层定位星旗。
     *
     * <p>星旗的横坐标在原点原版取自城堡（asm:3750 {@code GetAreaObjXPosition}
     * 在 {@code CastleObject} 流程里），不是旗杆。本作的城堡列只能经由
     * {@link #castleStopColumn()} 反推：挡砖 {@code $52} 画在
     * {@code o.column + CASTLE_STOP_BRICK_COL}（AreaDecoder#renderCastle），故
     * 城堡列 = 挡砖列 − 该偏移。
     *
     * @return 城堡左列；{@code -1} 表示本关没有城堡
     */
    public int castleColumn() {
        int stop = castleStopColumn();
        if (stop < 0) {
            return -1;
        }
        return stop - AreaDecoder.CASTLE_STOP_BRICK_COL;
    }

    protected void stepEvents() {
        // 事件由各步骤直接 events.add(...)，此处留作集中处理（如需排序/去重）
    }

    protected void stepFrameCount() {
        frame++;
    }

    /** asm:5625 PlayerHole：掉出屏幕下沿直接进死亡流程（身体已在下落，不再上弹）。 */
    /**
     * 管道进入与换区，照 asm:12271 {@code HandlePipeEntry} / asm:5684 {@code VerticalPipeEntry}
     * / asm:5706 {@code SideExitPipeEntry} / asm:5494 {@code PlayerEntrance}。
     *
     * <p>四个子程序号各管一段：
     * <ul>
     *   <li>{@link #SUB_PLAYER_CTRL} 帧才做「能不能进管」的检测（按下键 / 撞到横管口）；</li>
     *   <li>{@link #SUB_VERTICAL_PIPE_ENTRY} 下钻 1px/帧，{@code ChangeAreaTimer} 尽即换区；</li>
     *   <li>{@link #SUB_SIDE_PIPE_ENTRY} 横移进管口，计时更长的 {@code ChangeAreaTimer} 尽即换区；</li>
     *   <li>{@link #SUB_PLAYER_ENTRANCE} 换区后的过场：从管里升上来再交还控制。</li>
     * </ul>
     *
     * <p>换区不在本类内完成：只把目标算进 {@link #pendingAreaChange}，由 UI 层重建 World。
     * 这与 {@link #areaComplete} 的分工一致，理由见 {@code stepNextArea} 注释。
     */
    protected void stepPipeEntry() {
        if (pendingAreaChange != null) {
            return;      // 已挂换区请求：本世界不再跑管道逻辑，等 UI 层换对象
        }
        syncAreaPointer();
        switch (gameEngineSubroutine) {
            case SUB_VERTICAL_PIPE_ENTRY -> stepVerticalPipeEntry();
            case SUB_SIDE_PIPE_ENTRY -> stepSidePipeEntry();
            case SUB_PLAYER_ENTRANCE -> stepPlayerEntrance();
            default -> {
                if (gameEngineSubroutine == SUB_PLAYER_CTRL) {
                    checkPipeEntry();
                    checkSidePipeEntry();
                }
            }
        }
    }

    /**
     * 把行 $0e 写下的 {@code AreaPointer} / {@code EntrancePage} 同步进来，照 asm:8022-8040。
     *
     * <p>奖励区「从哪来回哪去」全靠这一步：原版 {@code ParseRow0e} 直接改写两个全局变量，
     * 奖励区自己的敌人流里就写着回主区的指针与页号，换区代码不需要知道「这是奖励区」。
     */
    private void syncAreaPointer() {
        int ptr = enemySpawner.areaPointer();
        if (ptr >= 0) {
            areaPointer = ptr;
        }
        int page = enemySpawner.entrancePage();
        if (page >= 0) {
            entrancePage = page & 0x1f;
        }
    }

    /**
     * 竖管入口检测，照 asm:12271-12283 {@code HandlePipeEntry}。
     *
     * <p>原版判的是「按下键 + 双脚所在 metatile 右边 {@code $11}、左边 {@code $10}」，
     * 这两个值只出现在<b>可进入</b>的竖管管口（{@code VerticalPipe} 的 {@code IDX_PIPE_WARP} 档），
     * 所以装饰管踩上去按 ↓ 不会有反应。
     */
    private void checkPipeEntry() {
        // asm:12272 读的是 Up_Down_Buttons（$0b），不是手柄原始 ↓ 位：asm:5583-5590 在
        // 「地面 + 下 + 左右同按」时把方向位清零，所以按着 → 跑过来时下键已经作废、
        // 竖管不会进（1-1 第 4 根管上按 → 只会原地刹住，不会被吸下去）。
        if ((player.upDownButtons(Player.joypadBits(currentInput)) & Tuning.PAD_DOWN) == 0
                || player.playerState != Player.STATE_GROUND) {
            return;
        }
        if (player.footRightTile != PIPE_METATILE_RIGHT || player.footLeftTile != PIPE_METATILE_LEFT) {
            return;
        }
        changeAreaTimer = PIPE_ENTRY_TIMER;
        gameEngineSubroutine = SUB_VERTICAL_PIPE_ENTRY;
        emit(Event.Type.SOUND, "pipedown");            // asm:12283 Sfx_PipeDown_Injury
        if (warpZoneControl != 0) {
            // asm:12285-12327 WarpZoneObject：传输区的管按玩家 X 选目标世界，直接跳关。
            applyWarpZone();
        }
    }

    /**
     * 传输区选关，照 asm:12285-12327 {@code WarpZoneObject}。
     *
     * <p>{@code WarpZoneControl} 低 2 位 ×4 得表内行偏移，再看玩家 X：
     * {@code <$60} 左管、{@code $60-$9f} 中管、{@code ≥$a0} 右管。
     * 世界 1 那一行是 {@code $04,$03,$02}，减一即 4 / 3 / 2 → 1-2 的左管去 4-1。
     *
     * <p><b>必须用屏幕坐标，不能用世界坐标</b>：asm:12298 读的是
     * {@code Player_X_Position}，那是<b>屏幕内</b> X（原版滚动时玩家屏幕位置不变，
     * 相机按像素推进）。本工程的 {@link Player#x} 是世界坐标（见 Player.java:23），
     * 传输区又总在关卡末尾、相机 leftBound 早已推到两千多像素，直接比世界坐标会让
     * 三根管全部落进 {@code ≥$a0} 的右管档——1-2 的左/中管将永远进不去。
     *
     * <p><b>已知偏离</b>：{@code $24} 是「minus world」（表里的数据残留），
     * 本工程世界号只有 1-8，取到表外的值就当这根管不通（原版会跳到 $24 世界）。
     */
    private void applyWarpZone() {
        int idx = ((warpZoneControl & 0x03) << 2);     // asm:12289-12292 asl asl
        int px = Fixed.px(player.x) - camera.leftBound();
        if (px >= 0x60) {
            idx++;                                     // asm:12300-12306
        }
        if (px >= 0xa0) {
            idx++;
        }
        int world = WARP_ZONE_NUMBERS[idx];            // asm:12310-12311
        if (world < 1 || world > 8) {
            return;
        }
        // asm:12312-12317：目标世界的第一个区 = FindAreaPointer(world, 0)。
        int ptr = LevelLoader.areaPointer(world, 1);
        warpTarget = new AreaChange(world, 1, ptr, 0, 0, true);   // asm:12318-12326
    }

    /**
     * 横管入口检测：消费 {@link Player#sidePipeTx}（由侧面碰撞写入），照 asm:12088-12124。
     *
     * <p>计时器有两个档：相机停在首屏时 {@code $a0}，否则 {@code $34}；
     * 玩家 X 低半字节为 0 时<b>不改</b>计时器（asm:12121-12123），原版靠这一条让人停在管口正中间。
     */
    private void checkSidePipeEntry() {
        if (player.sidePipeTy < 0) {
            return;
        }
        player.sidePipeTx = -1;
        player.sidePipeTy = -1;
        if ((Fixed.px(player.x) & 0x0f) != 0) {
            int idx = (camera.leftBound() >>> 8) == 0 ? 0 : 1;
            changeAreaTimer = AREA_CHANGE_TIMER_DATA[idx];
        }
        gameEngineSubroutine = SUB_SIDE_PIPE_ENTRY;    // asm:12125-12132
        emit(Event.Type.SOUND, "pipedown");
    }

    /** 竖管下钻，照 asm:5684-5706 {@code VerticalPipeEntry}。 */
    private void stepVerticalPipeEntry() {
        player.y += Fixed.PIXEL;                       // asm:5685-5686 MovePlayerYAxis(1)：向下 1px/帧
        changeAreaTimer--;                             // asm:5709
        if (changeAreaTimer == 0) {
            // asm:5688-5696：默认 0（传输区），非传输区先给 1，城堡关再给 2。
            int mode = 0;
            if (warpZoneControl == 0) {
                mode = (level.areaType() == AreaAddress.TYPE_CASTLE) ? 2 : 1;
            }
            changeArea(mode);
        }
    }

    /** 横管进入，照 asm:5706-5730 {@code SideExitPipeEntry} + {@code EnterSidePipe}。 */
    private void stepSidePipeEntry() {
        if ((Fixed.px(player.x) & 0x0f) != 0) {
            // asm:5718-5721：Player_X_Speed = $08，速度单位是 1/16 像素，即 0.5 像素/帧。
            player.x += 8;
        }
        player.vx = 0;
        player.facingDir = 1;                          // 朝右
        changeAreaTimer--;                             // asm:5709-5711
        if (changeAreaTimer == 0) {
            changeArea(2);                             // asm:5711-5712
        }
    }

    /**
     * 换区后的入场过场，照 asm:5494-5523 {@code PlayerEntrance} 的 {@code EntrMode2}。
     *
     * <p>只有 {@code AltEntranceControl == 2}（从横管出来）才有升起的动画：
     * 起点 Y 是 {@code PlayerStarting_Y_Pos[$08] = $f0}，每帧上移 1px，
     * 升到 Y &lt; {@code $91} 才交还常规控制。其余进入方式当帧就交还。
     */
    /**
     * 跳过进关的入场帧，让世界立刻进入常规控制。
     *
     * <p>只为自测与探针准备：这些用例大多「摆好玩家 -> 跑一帧 -> 断言」，而关卡的第一帧
     * 按原版是不跑玩家物理的（见 {@link #gameEngineSubroutine} 的注释）。真游戏流程
     * 绝不会调它——那会让本作与原版差一帧。
     */
    void skipEntranceFrame() {
        if (gameEngineSubroutine == SUB_PLAYER_ENTRANCE) {
            gameEngineSubroutine = SUB_PLAYER_CTRL;
        }
    }

    private void stepPlayerEntrance() {
        if (altEntranceControl != 2) {
            gameEngineSubroutine = SUB_PLAYER_CTRL;    // asm:5497-5505：其余模式直接进常规范畴
            return;
        }
        player.y -= Fixed.PIXEL;                       // asm:5519 MovePlayerYAxis($ff)：向上 1px/帧
        if (Fixed.px(player.y) < PLAYER_ENTRANCE_RISE_LIMIT) {
            gameEngineSubroutine = SUB_PLAYER_CTRL;    // asm:5520-5522 PlayerRdy
        }
    }

    /**
     * 挂上换区请求，照 asm:5709-5717 {@code ChgAreaPipe/ChgAreaMode}。
     *
     * @param mode 原版写入 {@code AltEntranceControl} 的值：0 传输区、1 竖管、2 横管教/藤
     */
    private void changeArea(int mode) {
        int targetWorld;
        int targetStage;
        int targetPointer;
        int targetPage;
        boolean targetFlag;
        if (mode == 0) {
            if (warpTarget == null) {
                // 表里取到的世界号不在 1-8（minus world），当作这根管不通。
                gameEngineSubroutine = SUB_PLAYER_CTRL;
                return;
            }
            targetWorld = warpTarget.world;
            targetStage = warpTarget.stage;
            targetPointer = warpTarget.areaPointer;
            targetPage = 0;
            targetFlag = true;                         // asm:12322 inc Hidden1UpFlag
        } else {
            targetWorld = level.world();
            targetStage = level.stage();
            targetPointer = areaPointer;               // 行 $0e 最后写入的值
            targetPage = entrancePage;
            targetFlag = hidden1UpFlag;
        }
        pendingAreaChange = new AreaChange(targetWorld, targetStage, targetPointer,
                targetPage, mode, targetFlag);
    }

    private void checkHoleDeath() {
        if (gameEngineSubroutine == SUB_PLAYER_ENTRANCE) {
            // 原版掉坑判定 PlayerHole（asm:5625）只在 PlayerCtrlRoutine 尾部可达
            // （asm:5610-5625 的几条 bcc/beq 都在那个例程里），子程序 $07 根本走不到；
            // 本移植的 checkHoleDeath 在 step() 里无条件调用，所以在换区过场期间显式跳过。
            return;
        }
        if (player.life != Player.Life.ALIVE || !playerBelowScreen()) {
            return;
        }
        player.vx = 0;
        player.life = Player.Life.DYING;
        gameEngineSubroutine = SUB_PLAYER_DEATH;
        timerControl = TIMER_CONTROL_INIT;
        // 掉坑：asm:5646-5648 HoleBottom 把门限抬到 $06
        deathFallLimitPx = DEATH_FALL_LIMIT_HOLE_PX;
        emit(Event.Type.SOUND, "die");
    }

    /** 入队一条事件。 */
    public void emit(Event.Type type, String detail) {
        events.add(new Event(type, detail));
    }

    /**
     * 玩家死亡，照 asm:11428-11435 {@code KillPlayer} + asm:11416-11422 {@code SetKRout}。
     *
     * <p>三个副作用必须同时生效，缺一个就会出现「假死」：
     * <ol>
     *   <li>子程序号切到 {@code $0b}，后续帧走 {@link #stepDeath()}；</li>
     *   <li>主计时控制置 {@code $ff}，冻结关卡时间（asm:11419-11420）；</li>
     *   <li>生命状态置 {@code DYING}，让受伤判定、计时判定、通关判定全部让路。</li>
     * </ol>
     */
    public void killPlayer() {
        // 自定义规则：每死一次 +1，供烟花发数公式扣分用（原版无此计数）。
        // 加 DYING 保护：踩坑/超时/撞敌可能在同一帧或连续帧重复调到，只记一次。
        if (player.life != Player.Life.DYING) {
            deaths++;
        }
        // asm:11429：水平速度归零，尸体不再横向滑动
        player.vx = 0;
        player.xMoveForce = 0;
        // asm:11432-11433：先向上弹一下
        player.vy = DEATH_KICK_VY;
        player.vyFraction = 0;
        // asm:11416-11418：状态置「跳」，让选帧落到死亡帧
        player.playerState = Player.STATE_JUMP;
        player.life = Player.Life.DYING;
        gameEngineSubroutine = SUB_PLAYER_DEATH;
        timerControl = TIMER_CONTROL_INIT;
        // 撞敌/时间到：asm:5636 只把门限设成默认 $04，HoleBottom 的 $06 不执行
        deathFallLimitPx = DEATH_FALL_LIMIT_PX;
        emit(Event.Type.SOUND, "die");
    }

    /**
     * 死亡下坠，照 asm:5767-5771 {@code PlayerDeath}。
     *
     * <p>关键在于<b>不跑碰撞</b>：asm:11904-11908 在子程序号等于 {@code $0b} 时直接跳过
     * {@code PlayerBGCollision}，所以尸体会穿过地面一直掉下去。这既是原版行为，
     * 也是「死后必须能落到底、否则永远停在原地」的唯一出路。
     */
    protected void stepDeath() {
        // asm:5768-5770：主计时控制尚未减到 $f0 时尸身不动
        if (timerControl >= DEATH_FREEZE_BOUND) {
            return;
        }
        // 纯重力积分：无输入、无碰撞
        player.stepDeathPhysics();
        // asm:5626-5648：掉到本次死因对应的门限以下，转扣命
        if (Fixed.px(player.y) >= deathFallLimitPx) {
            gameEngineSubroutine = SUB_PLAYER_LOSE_LIFE;
        }
    }

    /**
     * 扣命，照 asm:2907-2919 {@code PlayerLoseLife}。
     *
     * <p>{@code dec NumberofLives} 后判负：还有命就进关卡重进流水线（{@link #stepReload()}），
     * 没有就 Game Over。<b>扣命当帧不动坐标、不动相机</b>——原版这一帧只做 {@code dec} 与
     * {@code OperMode_Task} 清 0，摆位要等到 165 帧之后。
     */
    protected void stepLoseLife() {
        // asm:2920-2941：半程判定用的是**扣命这一帧**的 ScreenLeft_PageLoc，
        // 必须在流水线把相机清零之前记下来（见 deathCameraPage）。
        deathCameraPage = camera.leftBound() >>> 8;
        lives--;
        if (lives < 0) {
            gameOver = true;
            gameEngineSubroutine = SUB_PLAYER_CTRL;
            emit(Event.Type.SOUND, "gameover");
            return;
        }
        beginReload();
    }

    /**
     * 进入关卡重进流水线：扣命当帧已过，下一帧从 {@link #RELOAD_INIT_AREA_FRAME} 起算。
     *
     * <p>照 asm:2911-2919 {@code ContinueGame} 把 {@code OperMode_Task} 清 0 之后，
     * 原版会在 {@code OperMode=1} 下依次跑 {@code InitializeArea → ScreenRoutines →
     * SecondaryGameSetup → GameCoreRoutine}。这一整段期间玩家坐标读作 0、操作无效。
     */
    private void beginReload() {
        reloadElapsed = RELOAD_NONE;
        reloadPhase = ReloadPhase.LOSE_LIFE;
        screenTimer = 0;
        // asm:2997 `sta TimerControl`：原版在 ContinueGame 里把主计时控制清零，计时器
        // （含 IntervalTimerControl）从扣命当帧起就恢复递减。漏这一步会让区间计时器
        // 多冻 40 多帧，中间屏窗口跟着变长（实测黑屏 199 帧 vs 原版 155 帧）。
        timerControl = 0;
        // 摆位帧要等中间屏等待结束才知道（区间计时器相位决定），这里先占一个「未知」。
        reloadPlaceAt = RELOAD_PLACE_UNKNOWN;
        // 死亡曲与区域 BGM 的切换等摆位帧（respawn）才做，这里只停住一切。
        gameEngineSubroutine = SUB_PLAYER_CTRL;
    }

    /**
     * 关卡重进流水线一帧，照原版 {@code OperMode_Task} 的推进顺序。
     *
     * <p>逐帧行为（帧号对应 {@link #RELOAD_INIT_AREA_FRAME} 起的下标）：
     * <ul>
     *   <li>{@link #RELOAD_INIT_AREA_FRAME}：屏幕左边界归零（{@code InitializeArea}），
     *       玩家坐标仍保持死亡时的值；</li>
     *   <li>{@link #RELOAD_SCREEN_ROUTINE_START}：玩家坐标清零（{@code ScreenRoutines} 首项
     *       {@code MoveAllSpritesOffscreen}），此后 {@link #reloadScreenFrames()} 帧都读作 0；</li>
     *   <li>{@link #RELOAD_SCREEN_HOLD_START}：{@code DisplayIntermediate} 把
     *       {@code ScreenTimer} 复位成 {@code #$07}；</li>
     *   <li>之后 {@code ScreenRoutineTask = 7} 一直等到 {@code ScreenTimer} 归零——因为它是
     *       <b>区间计时器</b>，每 21 帧才减 1 格，所以这段窗口长度随相位浮动，
     *       摆位帧由此算进 {@link #reloadPlaceAt}（见 {@link #RELOAD_SCREEN_HOLD_FRAMES}）；</li>
     *   <li>{@link #reloadPlaceAt}：{@link #respawn()} 摆回出生点／半程点，恢复操作。</li>
     * </ul>
     * 中间帧不跑物理、敌人、游戏计时器——原版这段时间整个游戏核心都被 {@code OperMode_Task}
     * 挡住；但区间计时器（asm:790-800 在 NMI 里）照转，所以 {@link #stepTimers()} 仍在流水线上跑。
     */
    private void stepReload() {
        if (reloadPhase == ReloadPhase.LOSE_LIFE) {
            // 扣命帧已在上一帧做完（只 dec 命数），本帧是 InitializeArea。
            reloadElapsed = RELOAD_INIT_AREA_FRAME;
            reloadPhase = ReloadPhase.INIT_AREA;
            // asm:2966 InitializeArea → ScreenLeft_PageLoc/ScreenLeft_X_Pos 归零。
            camera.setLeftBound(0);
            return;
        }
        reloadElapsed++;
        if (reloadPhase == ReloadPhase.INIT_AREA
                && reloadElapsed == RELOAD_SCREEN_ROUTINE_START) {
            // ScreenRoutines 第一件事是把所有精灵挪出屏幕；玩家占对象槽 0，
            // 于是 Player_X_Position/Player_Y_Position 一并变成 0。
            player.x = 0;
            player.y = 0;
            reloadPhase = ReloadPhase.SCREEN_ROUTINE;
            return;
        }
        if (reloadPhase == ReloadPhase.SCREEN_ROUTINE) {
            stepScreenRoutine();
            if (reloadElapsed >= reloadPlaceAt - (RELOAD_SECONDARY_FRAMES + 1)) {
                reloadPhase = ReloadPhase.SECONDARY;
            }
            return;
        }
        if (reloadElapsed >= reloadPlaceAt) {
            reloadElapsed = RELOAD_NONE;
            reloadPhase = ReloadPhase.NONE;
            screenTimer = 0;
            respawn();
        }
    }

    /**
     * 屏幕例程链（{@code ScreenRoutines}）一帧。
     *
     * <p>链内任务：0/1/2/3/4（写状态栏、清屏、建关卡数据）本移植不逐帧模拟——它们的效果
     * 由 {@code Renderer} 直接按结果合成（见 {@code IntermediateScreen} 类注释）；
     * 这里只模拟<b>会影响后续帧数</b>的那个：task 6 {@code DisplayIntermediate} 复位
     * {@code ScreenTimer}，task 7 {@code ResetSpritesAndScreenTimer} 等它归零。
     */
    private void stepScreenRoutine() {
        int chainFrame = reloadElapsed - RELOAD_SCREEN_ROUTINE_START;   // 0 起
        int holdStart = RELOAD_SCREEN_HOLD_START - RELOAD_SCREEN_ROUTINE_START;
        if (chainFrame < holdStart) {
            return;
        }
        if (chainFrame == holdStart) {
            // asm:1787 ResetScreenTimer：lda #$07 / sta ScreenTimer
            screenTimer = IntermediateScreen.SCREEN_TIMER_TICKS;
            return;
        }
        if (screenTimer > 0) {
            // task 7：每 21 帧减 1 格，减到 0 的那一帧才知道窗口有多长。
            return;
        }
        if (reloadPlaceAt == RELOAD_PLACE_UNKNOWN) {
            // 归零这一帧：链里只剩 15 帧收尾任务，再 2 帧二级初始化 + 1 帧核心，才轮到摆位。
            reloadPlaceAt = reloadElapsed + RELOAD_HOLD_END_TO_PLACE;
        }
    }

    /**
     * 是否正处在关卡重进流水线里（扣命之后、摆回出生点之前）。
     *
     * <p>UI 据此决定画中间屏、以及是否跳过玩家/敌人的绘制——这段时间坐标都是 0，
     * 照常绘制会让玩家贴在左上角。
     */
    public boolean reloading() {
        return reloadPhase != ReloadPhase.NONE;
    }

    /** 重进流水线当前阶段，供 UI 判断该画黑场还是中间屏。 */
    public ReloadPhase reloadPhase() {
        return reloadPhase;
    }

    /**
     * 屏幕例程链已过帧数（0 表示还没进链）；不在链里返回 {@code -1}。
     *
     * <p>UI 用它判断中间屏何时开始显示：原版 {@code ScreenRoutineTask} 到 6
     * （{@code DisplayIntermediate}）才复位计时器、到 7 才画「WORLD x-y ×N」，
     * 即链内第 6 帧起、共 140 帧左右（实际长度随区间计时器相位浮动）。
     */
    public int reloadScreenFrames() {
        if (reloadPhase != ReloadPhase.SCREEN_ROUTINE) {
            return -1;
        }
        return reloadElapsed - RELOAD_SCREEN_ROUTINE_START;
    }

    /**
     * 当前 {@code ScreenTimer}（{@code $07a0}）的值。
     *
     * <p>只在重进流水线的中间屏等待段（{@code ScreenRoutineTask = 7}）有意义：
     * 它是 {@code Timers} 数组第 {@code $20} 项，每 21 帧减 1，见 {@link #stepTimers()}。
     */
    public int screenTimer() {
        return screenTimer;
    }

    /** 本轮重进流水线的摆位帧号（elapsed）；由中间屏等待结束时的区间计时器相位决定。 */
    public int reloadPlaceAt() {
        return reloadPlaceAt;
    }

    /** 关卡重进的阶段，与原版 {@code OperMode_Task} 的可见时序一一对应。 */
    public enum ReloadPhase {
        /** 不在重进流程。 */
        NONE,
        /** 扣命当帧（{@code PlayerLoseLife}）：命已减，坐标与相机都不动。 */
        LOSE_LIFE,
        /** 关卡初始化帧（{@code InitializeArea}）：相机左边界归零，坐标仍不动。 */
        INIT_AREA,
        /** 屏幕例程链（{@code ScreenRoutines}）：坐标读作 0，中段是中间屏。 */
        SCREEN_ROUTINE,
        /** 二级初始化（{@code SecondaryGameSetup}）：2 帧。 */
        SECONDARY,
    }

    /**
     * 重生：照 asm:2991 {@code ContinueGame} 的实际效果重载关卡状态。
     *
     * <p>摄像机、敌人投放队列、计时器、玩家状态全部回到起始状态，<b>但「起始」不一定是关卡开头</b>：
     * 死亡时若相机已经越过本关半程点页号，则从半程点重来（见 {@link #halfwayStartPage()}）。
     *
     * <p>敌人对象流不做「跳过」特判：{@link EnemySpawner} 本身就有「对象已在右边界左侧 → 丢弃」
     * 的分支（{@code EnemySpawner.next} 的 asm:7949-7952 段），相机从半程页起算后，
     * 之前的对象会逐帧被丢弃而不生成，等价于原版的 {@code BackloadingFlag} 回填。
     */
    public void respawn() {
        player.resetForRespawn();
        // 原版重进会由 AreaParser 重建整区瓦片（asm:4531 InitializeArea 的链内任务 4）：
        // 顶碎的砖、顶过的问号块、吃掉的金币一并复原。不重建就会把上一局的残状态
        // 带进新的一局，同一位置的地形与原版不同（已由 jumpright 差分实测出顶点分叉）。
        level.resetTerrain();
        int startPage = halfwayStartPage();
        deathCameraPage = -1;                          // 半程页只用一次，避免串到下一次重生
        if (startPage == 0) {
            placePlayerAtStart(level.playerEntrance());
        } else {
            placePlayerAtHalfway(startPage);
        }
        applyAreaFlags();

        camera = new Camera(level.scrollLockType(), level.scrollLockColumns());
        camera.setLeftBound(startPage << 8);
        enemySpawner = new EnemySpawner(enemyData(level), level.world() - 1);
        // 疯狂子系统带状态（队列/计时器/纵向去重位），复活必须整体重建，
        // 否则上一轮残留的队列会在出生点立刻吐一条敌人。
        frenzy = new Frenzy(level.frenzySchedule());
        enemies.clear();
        // 已吐出的库巴火同样属于「上一轮关卡状态」，复活时必须清掉，
        // 否则玩家会在出生点被残留火焰直接烧死（且这些火没有归属关卡数据可依赖）。
        bowserFlames.clear();
        hammers.clear();
        // 藤也是「上一轮关卡状态」：原版藤对象占敌人槽 5（asm:7353 ldx #$05），死亡重进
        // 时随整区重建一起消失。不清就会把上一局的藤和它的种植序号带进新一局——
        // 本作的藤高表下标取 vines.size()（World:2499），残留一根就让新局的第一根藤
        // 变成 $60 上限的「第二根」。
        vines.clear();
        // 食人花不来自敌人对象流（见 spawnPiranhaPlants 的说明），上面那句 clear()
        // 会把它们一起清掉；重载关卡时必须照构造器的做法重新按管位种回去，
        // 否则有竖管的关卡死一次后整关的花就永久消失了。
        spawnPiranhaPlants(level);

        // 死亡曲（DIE）是一次性的，播完就静音；复活必须把区域 BGM 换回来，
        // 否则「死一次之后背景音乐就没了」。原版进关卡时由 LoadAreaPointer /
        // 音乐引擎按区域重取曲目，这里用一条事件让 UI 层照 areaSongOf 重播。
        emit(Event.Type.SOUND, "respawn");

        timeLeft = level.timeLimit();
        timerControl = 0;
        intervalTimerControl = INTERVAL_TIMER_CTRL;
        gameEngineSubroutine = SUB_PLAYER_CTRL;
        exitPhase = ExitPhase.NONE;
        levelComplete = false;
        stompChainCounter = 0;
        stompTimer = 0;
        player.injuryTimer = 0;
        starTimerActive = false;
        deathFallLimitPx = DEATH_FALL_LIMIT_PX;
    }

    /**
     * 本次重生应使用的起始页号，0 表示从关卡开头。
     *
     * <p>照 asm:2920-2941 {@code PlayerLoseLife} 的比较段：
     * <pre>
     * cmp ScreenLeft_PageLoc
     * beq SetHalfway        ; 相等 → 用半程点
     * bcc SetHalfway        ; 半程点 &lt; 当前页 → 也用（相机已越过）
     * lda #$00              ; 否则从头开始
     * </pre>
     *
     * <p>这条比较是<b>必需</b>的：没越过半程点就死，必须从头来，否则玩家可以靠自杀跳过前半段。
     */
    private int halfwayStartPage() {
        if (altEntranceControl != 0) {
            // asm:2669-2673：换区进来的区没有半程点，重来就用换区时的 EntrancePage。
            return entrancePage;
        }
        int half = LevelLoader.halfwayPage(level.world(), level.stage());
        if (half == 0) {
            return 0;                                  // 世界 8、城堡关：无半程点
        }
        // asm ScreenLeft_PageLoc：死亡这条路要用死亡当帧记下的页号（相机此时已被清零），
        // 直接调 respawn() 的场合（关卡初始化）才回落到当前相机。
        int currentPage = deathCameraPage >= 0 ? deathCameraPage : (camera.leftBound() >>> 8);
        return half <= currentPage ? half : 0;
    }

    /**
     * 把玩家摆到半程点页开头，照 asm:2669-2675 + asm:2705-2708 的效果。
     *
     * <p>两个坐标都有出处：
     * <ul>
     *   <li>X = 页起点 + {@code PlayerStarting_X_Pos[0]}（{@code $28}＝40px）——
     *       asm:2857 用的是 {@code AltEntranceControl} 作下标，走管才算别的值，半程点不改变它。</li>
     *   <li>Y = {@code PlayerStarting_Y_Pos[2]}（{@code $b0}＝176px）——
     *       asm:2705-2708 {@code CheckHalfway} 把 {@code PlayerEntranceCtrl} 强制成 2，
     *       于是 asm:2859 查到的就是下标 2。这正是「地面高度」。</li>
     * </ul>
     */
    private void placePlayerAtHalfway(int page) {
        player.x = Fixed.of((page << 8) + PLAYER_START_X[0], 0);
        player.y = Fixed.of(PLAYER_START_Y[2], 0);
    }
}
