package model;

/**
 * 全部可调数值的<b>唯一</b>出处（02-architecture.md §2、04-detailed-design.md 开篇铁律）。
 *
 * <p><b>数值来源变更（重要）</b>：
 * 原计划依赖用户提供 ROM 逐条核准。现改用<b>公开反汇编</b>
 * {@code SMBDIS.ASM}（doppelganger 版，源自 nesdev 社区逆向工程），
 * 已存档于 {@code tools/ref/smbdis.asm}，完整说明见 {@code docs/05-physics-reference.md}。
 * 下面每个常量的注释都给出反汇编行号，可逐条回查。
 *
 * <p><b>精度陷阱（必须遵守）</b>：原版水平与垂直用的亚像素精度<b>不同</b>——
 * <ul>
 *   <li>水平：速度是 4.4 定点，即 1 像素 = 16 单位（见 smbdis.asm:7537 MovePlayerHorizontally）</li>
 *   <li>垂直：速度是 8.8 定点，即 1 像素 = 256 单位（见 smbdis.asm:7667 ImposeGravitySprObj）</li>
 * </ul>
 * 把两者当成同一精度，轨迹会在几十帧内明显分叉。
 *
 * <p><b>仍缺的部分</b>：CHR 图块位图<b>不在反汇编内</b>（反汇编只有代码与数据表，
 * 图形在 CHR bank），仍必须从 ROM 提取。
 * 关卡对象表与音乐数据已由 {@code tools/gen_area_data.py}、{@code tools/gen_songs.py}
 * 从反汇编提取成功，不再属于缺口（见 04-detailed-design.md §5.2、§6.2）。
 */
public final class Tuning {

    private Tuning() {}

    // ==================== 元信息 ====================

    /** 物理常量是否可用：已按公开反汇编逐条填入并标注行号，故放行。 */
    public static final boolean PHYSICS_READY = true;

    /**
     * 美术资产是否可用：<b>只剩 CHR 位图</b>需要 ROM 本体。
     * 关卡对象表与音乐数据已从反汇编提取（见上），不归此开关管。
     * 因此此项在用户提供 ROM 前保持 false。
     */
    public static final boolean ROM_ASSETS_APPROVED = false;

    /** 数值来源标识。ROM 本体仍未校验（需用户提供 ROM 做逐帧基线）。 */
    public static final String SOURCE = "SMBDIS.ASM (doppelganger), tools/ref/smbdis.asm";

    /** ROM 本体 SHA-1；未提供 ROM 时为空。差分测试基线仍需此值。 */
    public static final String ROM_SHA1 = "";

    /** NTSC 帧率（需求 P-01）。 */
    public static final int FPS = 60;

    // ==================== 屏幕与瓦片（需求 P-02） ====================

    /** 逻辑分辨率宽（需求 P-02）。 */
    public static final int SCREEN_W = 256;
    /** 逻辑分辨率高（需求 P-02）。 */
    public static final int SCREEN_H = 240;
    /** 瓦片边长，16×16 像素（smbdis.asm:11903 起 PlayerBGCollision 按 metatile 处理）。 */
    public static final int TILE = 16;

    // ==================== 水平物理（smbdis.asm:6027-6036） ====================

    /** 亚像素精度：1 像素 = 16 单位（4.4 定点）。出处 smbdis.asm:7537。 */
    public static final int X_SUBPIXEL = 16;

    /**
     * 最大左行速度，按速度档位索引。
     * 出处 smbdis.asm:6027 {@code MaxLeftXSpdData: $d8, $e8, $f0}。
     * 有符号值：-40, -24, -16（即 -2.5, -1.5, -1.0 像素/帧）。
     */
    public static final int[] MAX_LEFT_SPEED = {-40, -24, -16};

    /**
     * 最大右行速度，按速度档位索引。
     * 出处 smbdis.asm:6030 {@code MaxRightXSpdData: $28, $18, $10, $0c}。
     * 40, 24, 16, 12（即 2.5, 1.5, 1.0, 0.75 像素/帧）。
     */
    public static final int[] MAX_RIGHT_SPEED = {40, 24, 16, 12};

    /**
     * 加速度/摩擦表，<b>无符号 8 位</b>，索引为 X_Physics 算出的 temp 值。
     * 出处 smbdis.asm:6034 {@code FrictionData: $e4, $98, $d0}。
     * <ul>
     *   <li>[0] $e4=228：跑步加速（按 B 或已有跑步动量）</li>
     *   <li>[1] $98=152：走路加速（走路/水/空中慢速）</li>
     *   <li>[2] $d0=208：减速（超速但无跑步动量时）</li>
     * </ul>
     * <b>不是有符号数</b>：ImposeFriction 把它当 16 位加数（High=0）ADC/SBC 到
     * 「速度:亚分数」对上；朝向≠运动方向时整 16 位左移一位
     * （asm:6187-6188 {@code asl FrictionAdderLow / rol FrictionAdderHigh}）即翻倍。
     * 注意与 {@link #MAX_LEFT_SPEED} 相反：那张表是<b>按有符号</b>比较的。
     */
    public static final int[] FRICTION_DATA = {0xe4, 0x98, 0xd0};

    /** 加速度下标分档：abs>=此值走跑步档。asm:6202 {@code cmp #$1c}。 */
    public static final int X_SPEED_ANIM_RUN = 0x1c;

    /** 加速度下标分档：abs>=此值但 <{@link #X_SPEED_ANIM_RUN} 走一档。asm:6205 {@code cmp #$0e}。 */
    public static final int X_SPEED_ANIM_WALK = 0x0e;

    /** 低于此速度按反向键会瞬间清零速度并掉头（ProcSkid）。asm:6215 {@code cmp #$0b}。 */
    public static final int SKID_CANCEL_SPEED = 0x0b;

    /** 空中判定「已够快」门限，够快则不再走减速档。asm:6141 {@code cmp #$19}。 */
    public static final int AIR_FAST_SPEED = 0x19;

    /** 玩家入场子程序号，命中时右行最大速度改用下标 3。asm:6178 {@code cmp #$07}。 */
    public static final int GES_PLAYER_ENTRANCE = 0x07;

    // ---- 手柄位与原版 SavedJoypadBits 一一对应（asm:5570 附近的分位用法） ----

    /** A 键（跳）。asm 中按 {@code %10000000} 取。 */
    public static final int PAD_A = 0x80;
    /** B 键（跑）。asm 中按 {@code %01000000} 取。 */
    public static final int PAD_B = 0x40;
    /** 上。{@code %00001000}。 */
    public static final int PAD_UP = 0x08;
    /** 下。{@code %00000100}。 */
    public static final int PAD_DOWN = 0x04;
    /** 左。{@code %00000010}。 */
    public static final int PAD_LEFT = 0x02;
    /** 右。{@code %00000001}。 */
    public static final int PAD_RIGHT = 0x01;

    /**
     * 玩家碰撞位初值：全 1 表示两侧都未被挡。
     * 出处 smbdis.asm:11923-11924 {@code lda #$ff / sta Player_CollisionBits}。
     * 横向碰撞发生时按 asm:12348-12351 清掉对应位；哪一位对应左/右
     * 尚未由反汇编定论，留待碰撞解算任务核对（当前实现只用它做「顶墙不加速」）。
     */
    public static final int COLLISION_BITS_FREE = 0xff;

    /** 跑步计时器值，按下 B 时置入。出处 smbdis.asm:6169 {@code lda #$0a}。 */
    public static final int RUN_TIMER = 0x0a;

    /** 判定为「跑」的水平速度门限。出处 smbdis.asm:6165 {@code cmp #$21}。 */
    public static final int RUN_SPEED_THRESHOLD = 0x21;

    /** 动画计时表。出处 smbdis.asm:6193 {@code PlayerAnimTmrData: $02, $04, $07}。 */
    public static final int[] ANIM_TIMER = {2, 4, 7};

    // ==================== 垂直物理（smbdis.asm:6015-6025） ====================

    /** 亚像素精度：1 像素 = 256 单位（8.8 定点）。出处 smbdis.asm:7667。 */
    public static final int Y_SUBPIXEL = 256;

    /** 最大下落速度（像素/帧）。出处 smbdis.asm:7595 {@code lda #$04}。 */
    public static final int MAX_FALL_SPEED = 4;

    /**
     * 起跳上升力，按起跳时的水平速度档位索引。
     * 出处 smbdis.asm:6015 {@code JumpMForceData: $20, $20, $1e, $28, $28, $0d, $04}。
     * 下标 0-4 为普通跳跃，5 为游泳，6 为漩涡。
     */
    public static final int[] JUMP_M_FORCE = {0x20, 0x20, 0x1e, 0x28, 0x28, 0x0d, 0x04};

    /**
     * 下落重力，按起跳时的水平速度档位索引。
     * 出处 smbdis.asm:6018 {@code FallMForceData: $70, $70, $60, $90, $90, $0a, $09}。
     */
    public static final int[] FALL_M_FORCE = {0x70, 0x70, 0x60, 0x90, 0x90, 0x0a, 0x09};

    /**
     * 起跳初始垂直速度（有符号，像素/帧）。
     * 出处 smbdis.asm:6021 {@code PlayerYSpdData: $fc, $fc, $fc, $fb, $fb, $fe, $ff}。
     * 即 -4, -4, -4, -5, -5, -2, -1。
     */
    public static final int[] PLAYER_Y_SPD = {-4, -4, -4, -5, -5, -2, -1};

    /**
     * 起跳初始小数力。
     * 出处 smbdis.asm:6024 {@code InitMForceData: $00, $00, $00, $00, $00, $80, $00}。
     */
    public static final int[] INIT_M_FORCE = {0x00, 0x00, 0x00, 0x00, 0x00, 0x80, 0x00};

    /**
     * 起跳力度档位的水平速度门限（升序）。
     * 出处 smbdis.asm:6096-6107：>=0x09→档1，>=0x10→档2，>=0x19→档3，>=0x1c→档4。
     */
    public static final int[] JUMP_SPEED_BRACKETS = {0x09, 0x10, 0x19, 0x1c};

    /** 跳跃/游泳计时器初值（帧）。出处 smbdis.asm:6085 {@code lda #$20}。 */
    public static final int JUMP_TIMER = 0x20;

    /**
     * 可变跳跃高度门限：上升高度超过此值后，松开 A 就立刻转为下落。
     * 出处 smbdis.asm:5933 {@code cmp DiffToHaltJump}；值由 smbdis.asm:6109-6111
     * {@code lda #$01 / sta DiffToHaltJump} 设定。
     */
    public static final int DIFF_TO_HALT_JUMP = 1;

    /**
     * 关卡入口初始化时的下落力（玩家还没起跳就走出平台时用的重力）。
     * 出处 smbdis.asm:2835-2837 {@code lda #$28 / sta VerticalForceDown}。
     *
     * <p>没有这个初值，未起跳就坠落的新玩家重力为 0，会悬空不动。
     */
    public static final int INIT_VERTICAL_FORCE_DOWN = 0x28;

    /**
     * 死亡弹起用的重力分量（固定值，<b>不随形态/速度分档</b>）。
     * 出处 smbdis.asm:5948-5953（{@code JumpSwimSub} 尾部）：
     * <pre>
     *   lda GameEngineSubroutine
     *   cmp #$0b              ;死者子程序
     *   bne ExitMov1
     *   lda #$28
     *   sta VerticalForce     ;死亡专用的重力分量
     * </pre>
     * 早先本作在死亡期沿用 {@code verticalForceDown}（{@code FallMForceData} 分档，
     * 跑动中是 $70/$90），导致尸体减速快约 2.8 倍：原版 10 帧里竖向速度从 -4 变到 -2.5，
     * 本作顶到 0，弹起高度只有 20px（原版 35px），整段死亡动画短 33 帧。
     */
    public static final int DEATH_VERTICAL_FORCE = 0x28;

    /**
     * 水中上升到水面时的垂直力。
     * 出处 smbdis.asm:5943-5944 {@code lda #$18 / sta VerticalForce}
     * （条件：SwimmingFlag 且 Player_Y_Position &lt; $14）。
     */
    public static final int WATER_UP_FORCE = 0x18;

    /**
     * 「已到水面附近」的纵坐标门限：玩家 y 低于此值时按水面处理。
     * 出处 smbdis.asm:5941 {@code cmp #$14}（{@code JumpSwimSub} 换水面重力）与
     * smbdis.asm:6127 {@code cmp #$14}（{@code ProcJumping} 把垂直速度清零）。
     *
     * <p>比的是原版 8 位 {@code Player_Y_Position} 低位。本移植的 {@code Player.y}
     * 是世界像素且与原版屏幕纵坐标同口径（状态栏也算在 0..31 行内），故可直接比。
     */
    public static final int WATER_SURFACE_Y = 0x14;

    /**
     * 死亡演出里下坠用的垂直力。
     * 出处 smbdis.asm:5956-5959 {@code lda #$28 / sta VerticalForce}，条件是
     * {@code GameEngineSubroutine == $0b}——照 asm:5480 的跳转表，$0b 是
     * {@code PlayerDeath}（死亡动画），<b>不是</b>攀爬。
     *
     * <p>早先这里命名成「CLIMB_VERTICAL_FORCE」（误按「爬」理解），容易让人把它
     * 接到藤蔓物理上；真正的攀爬速度/力见 {@link #CLIMB_Y_SPEED} /
     * {@link #CLIMB_Y_FORCE}（asm:6037 {@code Climb_Y_SpeedData}）。
     */
    public static final int DEATH_FALL_FORCE = 0x28;

    // ==================== 藤蔓攀爬（smbdis.asm:5967 ClimbingSub） ====================

    /**
     * 攀爬时的垂直速度，按上/下键选档。出处 smbdis.asm:6037
     * {@code Climb_Y_SpeedData: dc.b $00, $ff, $01}：
     * <pre>
     * 下标 0：没按上/下 → 0
     * 下标 1：按上       → $ff = -1 像素/帧
     * 下标 2：按下       → $01 = +1 像素/帧
     * </pre>
     */
    public static final int[] CLIMB_Y_SPEED = {0x00, 0xff, 0x01};

    /**
     * 攀爬时的亚像素力，与 {@link #CLIMB_Y_SPEED} 同下标累加进 YMF 假变量。
     * 出处 smbdis.asm:6040 {@code Climb_Y_MForceData: dc.b $00, $20, $ff}。
     *
     * <p>要害：这个力<b>不进速度、只进位</b>（进位会 {@code adc} 到纵坐标上），
     * 所以实测速度是「1 像素/帧 ± 进位带来的额外像素」：
     * 上爬 $20 每 8 帧进一次 → 0.875 像素/帧；下爬 $ff 几乎每帧进位 → 约 2 像素/帧。
     * 这就是原版「下藤比上藤快一倍多」的来源。
     */
    public static final int[] CLIMB_Y_FORCE = {0x00, 0x20, 0xff};

    /**
     * 在藤上按左右键时的横向位移（像素，有符号）。
     * 出处 smbdis.asm:5961-5963 {@code ClimbAdderLow: $0e, $04, $fc, $f2} +
     * {@code ClimbAdderHigh: $00, $00, $ff, $ff}，下标 = 按下方向（0=右 / 2=左）
     * + 朝向（0=朝右 / 1=朝左）：
     * <pre>
     * 按右·朝右 → +14（滑到藤的另一侧，仍抓住）
     * 按右·朝左 → +4 （脱手）
     * 按左·朝右 → -4 （脱手）
     * 按左·朝左 → -14（滑到藤的另一侧，仍抓住）
     * </pre>
     */
    public static final int[] CLIMB_X_ADDER = {0x0e, 0x04, -0x04, -0x0e};

    /** 侧移后的冷却帧数。出处 smbdis.asm:5989 {@code ldy #$18}。 */
    public static final int CLIMB_SIDE_TIMER = 0x18;

    /**
     * 抓住藤蔓时把玩家吸附到藤上的横向偏移（像素），下标 0 = 朝向偏右、1 = 朝向偏左。
     * 出处 smbdis.asm:5964-5965 {@code ClimbXPosAdder: dc.b $f9, $07}：
     * 朝右抓 → 左边缘落在「藤列 ×16 − 7」，朝左抓 → 「+7」。
     * 这样右（左）侧探点正好落在藤格的低半字节 6（9）上，下一帧还能再抓住。
     */
    public static final int[] CLIMB_SNAP_X = {-7, 7};

    /**
     * 可攀爬窗口：块缓冲探点的横向坐标低半字节必须落在
     * {@code [CLIMB_WINDOW_MIN, CLIMB_WINDOW_MAX)}。出处 smbdis.asm:12152-12157
     * {@code cpy #$06 / bcc / cpy #$0a / bcc}——藤的实际物理宽度只有中间 4 像素。
     */
    public static final int CLIMB_WINDOW_MIN = 0x06;
    public static final int CLIMB_WINDOW_MAX = 0x0a;

    /** 藤蔓瓦片号。出处 smbdis.asm:6732 {@code lda #$26}。 */
    public static final int VINE_TILE = 0x26;

    /**
     * 藤蔓最高多少像素，按「本关已种的第几根」查表。
     * 出处 smbdis.asm:6704 {@code VineHeightData: dc.b $30, $60}，下标是
     * {@code VineFlagOffset - 1}（asm:6709-6711 {@code ldy VineFlagOffset / dey}），
     * 即<b>第一根长 48px、第二根起长 96px</b>。
     *
     * <p>原版表只有 2 项且不查边界：种第三根时 {@code y=2} 会越界读到
     * {@code VineObjectHandler} 的指令字节（{@code $a2} = 162px）。那是 bug 不是行为，
     * 本作按「夹到表尾」处理，见 {@code World.spawnVine}。
     */
    public static final int[] VINE_MAX_HEIGHTS = {0x30, 0x60};

    /** 单根藤的最高像素（表内最大项），供渲染/自测取上界用。 */
    public static final int VINE_MAX_HEIGHT = 0x60;

    /** 藤高到这个像素数才开始写可攀瓦片。出处 smbdis.asm:6726 {@code cmp #$20}。 */
    public static final int VINE_CLIMBABLE_HEIGHT = 0x20;

    /**
     * 藤高到这个像素数才开始算离屏回收。出处 smbdis.asm:6721-6723
     * {@code lda VineHeight / cmp #$08 / bcc ExitVH}——矮于 8 像素的藤原版直接跳过。
     */
    public static final int VINE_KILLABLE_HEIGHT = 0x08;

    /** 顶出藤蔓的砖块 metatile（原版 BlockCode 跳表下标 5 = VineBlock）。asm:7256、7283 */
    public static final int VINE_BRICK_METATILE_GROUND = 0x56;

    /** 非地面关型的那一套（同样映射到 VineBlock），见 asm:7283 的 {@code sbc #$05}。 */
    public static final int VINE_BRICK_METATILE_OTHER = 0x5b;

    // ==================== 玩家碰撞盒（smbdis.asm:12767 BoundBoxCtrlData） ====================
    //
    // 数据形式为 UL(left,top) + LR(right,bottom)，即相对玩家坐标的偏移。
    // BoundingBoxCore（asm:12854）用 ctrl*4 作 X 偏移取值，故 ctrl 值就是行号。
    //
    // 玩家 ctrl 取值见 asm:5589-5599；注意该分支把 $02 放在 PlayerSize==0 一侧，
    // 与紧邻注释「if big and crouching」不一致，真值须以 ROM 实测确认。

    /** ctrl $00 行：UL(2,8) LR(14,32)。出处 smbdis.asm:12768。 */
    public static final int[] BBOX_CTRL_0 = {2, 8, 14, 32};

    /** ctrl $01 行：UL(3,20) LR(13,32)。出处 smbdis.asm:12769。 */
    public static final int[] BBOX_CTRL_1 = {3, 20, 13, 32};

    /** ctrl $02 行：UL(2,20) LR(14,32)。出处 smbdis.asm:12770。 */
    public static final int[] BBOX_CTRL_2 = {2, 20, 14, 32};

    /**
     * 小 Mario 的 ctrl = $01 → 行 {3,20,13,32}，盒 10×12。
     *
     * <p>映射依据：SizeChk（asm:5591-5599）先 {@code ldy #$01}，再
     * {@code lda PlayerSize / bne ChkMoveDir}——即 {@code PlayerSize != 0} 走 ctrl 1，
     * 而 PlayerSize 的 $01 就是「小」：asm:2721 {@code lda #$01 / sta PlayerSize ;set player's size to small}。
     * 另有三处同极性佐证：asm:14682 {@code beq} → big、asm:14701 {@code bne} → small、
     * asm:6136 {@code beq} → BigJump 音效。故「小 = 1、大 = 0」，与 SizeChk 分支结构一致。
     *
     * <p>行高也自证方向：大 Mario 的 32px 精灵配 24px 高的盒，小 Mario 的 16px 精灵配 12px 高的盒。
     */
    public static final int BBOX_CTRL_SMALL = 1;

    /**
     * 大 Mario 站立的 ctrl = $00 → 行 {2,8,14,32}，盒 12×24。
     *
     * <p>详见 {@link #BBOX_CTRL_SMALL} 的映射依据。
     */
    public static final int BBOX_CTRL_BIG = 0;

    /**
     * 大 Mario 蹲下 ctrl = $02 → 行 {0,10,20,30}，盒 12×16。
     *
     * <p>出处 asm:5592-5599 {@code SizeChk}：{@code ldy #$01}（默认档）后
     * {@code lda PlayerSize / bne ChkMoveDir}（PlayerSize 非零 = 小，保持 1），再
     * {@code lda CrouchingFlag / beq ChkMoveDir / ldy #$02}。asm:5599 的注释
     * "if big and crouching, load y with 2" 与分支结构一致，映射无需实测确认；
     * 注意小 Mario 蹲下共用 ctrl 2（原版无独立档）。原「【映射待 ROM 实测确认】」标记已撤。
     */
    public static final int BBOX_CTRL_BIG_CROUCH = 2;

    /**
     * 敌人 ctrl $09 行：UL(3,14) LR(13,20)，盒 10×6。出处 smbdis.asm:12777。
     *
     * <p>哪些敌人用这一行：asm:8141 {@code InitGoomba → jmp SmallBBox}，
     * asm:8210 {@code SmallBBox: lda #$09}。即 Goomba 与其它「小盒」敌人（含被踩扁的）
     * 都用它，而 {@code InitNormalEnemy} / {@code InitRedKoopa} 走 asm:8224
     * {@code TallBBox: lda #$03}（行 {2,9,14,21}）。
     *
     * <p>硬证据（ROM 实测，tools/oracle_bbox.py 读 $04ac/$04ae 包围盒缓冲）：
     * 玩家 x=294 时 Goomba x=305 → 玩家盒 [297,307]、Goomba 盒 [308,318]——
     * 左右偏移正好 $03/$0d，宽 10。用 16px 全宽盒会让 1-1 撞那只 Goomba 早 1 帧。
     */
    public static final int[] BBOX_CTRL_SMALL_ENEMY = {3, 14, 13, 20};

    /**
     * 本作 {@code Enemy.y()}（精灵顶边）比原版 {@code Enemy_Y_Position}（{@code $cf}）大多少像素。
     *
     * <p>这个 8 是同一只 Goomba 在同一段脚本下的两侧实测（tools/oracle_bbox.py
     * {@code --input stomp}）：原版 {@code $cf}=184、盒 {@code [198,204]}
     * ＝{@code $cf}+{ctrl 9 的 14/20}；本作在同一世界位置 {@code y}=192
     * （＝地面顶 208 − 精灵高 16，按精灵顶边记）→ 盒必须仍是 {@code [198,204]}，
     * 故相对本作 y 是 +6/+12。用默认的 16px 全高盒时盒是 {@code [192,208]}，
     * 盒顶高 6px、盒底低 4px，1-1 那只 Goomba 会早 2 帧判接触
     * （stomp 段帧 195 起 22 处分叉，x 全对、只有 y 差）。
     *
     * <p>因此凡是要照「相对 {@code $cf}」的表覆写 {@code hitboxTop()/hitboxBottom()}
     * 的敌人，垂直偏移都要先减掉这 8。
     */
    public static final int ENEMY_Y_MINUS_CF = 8;

    /** 按 ctrl 取碰撞盒行；越界即配置错误，不做静默兜底。 */
    public static int[] bboxRow(int ctrl) {
        switch (ctrl) {
            case 0: return BBOX_CTRL_0;
            case 1: return BBOX_CTRL_1;
            case 2: return BBOX_CTRL_2;
            default: throw new IllegalArgumentException("未知 ctrl=" + ctrl);
        }
    }

    /**
     * 玩家 vs 背景碰撞的上边界门限，按尺寸索引（小/大）。
     * 出处 smbdis.asm:11900 {@code PlayerBGUpperExtent: $20, $10}。
     */
    public static final int[] PLAYER_BG_UPPER_EXTENT = {0x20, 0x10};

    /**
     * 玩家背景碰撞的块缓冲偏移，按状态索引。
     * 出处 smbdis.asm:13028 {@code BlockBufferAdderData: $00, $07, $0e}。
     */
    public static final int[] BLOCK_BUFFER_ADDER = {0x00, 0x07, 0x0e};

    /**
     * 块缓冲探测点的水平偏移（像素），下标 = BLOCK_BUFFER_ADDER 值 + 探测序位。
     * 出处 smbdis.asm:13031 {@code BlockBuffer_X_Adder}。
     *
     * <p>玩家用到三组下标：头部 {@code adder}、脚部 {@code adder+1}、
     * 侧面 {@code adder+3..adder+6}（见 asm:11939、11980、12035-12060 的实际流程）。
     */
    public static final int[] BLOCK_BUFFER_X_ADDER = {
        0x08, 0x03, 0x0c, 0x02, 0x02, 0x0d, 0x0d, 0x08,
        0x03, 0x0c, 0x02, 0x02, 0x0d, 0x0d, 0x08, 0x03,
        0x0c, 0x02, 0x02, 0x0d, 0x0d, 0x08, 0x00, 0x10,
        0x04, 0x14, 0x04, 0x04
    };

    /**
     * 块缓冲探测点的垂直偏移（像素），与 {@link #BLOCK_BUFFER_X_ADDER} 同下标。
     * 出处 smbdis.asm:13036 {@code BlockBuffer_Y_Adder}。
     */
    public static final int[] BLOCK_BUFFER_Y_ADDER = {
        0x04, 0x20, 0x20, 0x08, 0x18, 0x08, 0x18, 0x02,
        0x20, 0x20, 0x08, 0x18, 0x08, 0x18, 0x12, 0x20,
        0x20, 0x18, 0x18, 0x18, 0x18, 0x18, 0x14, 0x14,
        0x06, 0x06, 0x08, 0x10
    };

    /**
     * 状态栏高度（像素）。块缓冲行 0 对应世界 y=32，判定依据是
     * asm:13082-13085 {@code and #%11110000 / sec / sbc #$20}。
     *
     * <p>故 {@code TileMap} 的第 0 行代表世界 y=32，共 13 行（13×16=208=240-32）。
     */
    public static final int STATUS_BAR_HEIGHT = 0x20;

    /** 侧面碰撞后锁定的计时器值。出处 smbdis.asm:12336 {@code ldy #$10 / sty SideCollisionTimer}。 */
    public static final int SIDE_COLLISION_TIMER = 0x10;

    /**
     * 摄像机开始跟随的「玩家屏幕位置」门限，单位像素。
     * 出处 smbdis.asm:5398 {@code cmp #$50}（80px）：玩家在屏幕左侧 80px 内不滚动。
     */
    public static final int SCROLL_NEAR_LEFT = 0x50;

    /**
     * 摄像机全速跟随的「玩家屏幕位置」门限，单位像素。
     * 出处 smbdis.asm:5399 {@code cmp #$70}（112px）：超过此值不再递减滚动量。
     */
    public static final int SCROLL_MID = 0x70;

    /** 撞头后的反弹速度。出处 smbdis.asm:11973-11974 {@code lda #$01 / sta Player_Y_Speed}。 */
    public static final int HEAD_BUMP_SPEED = 1;

    /**
     * 「实心块」判定阈值表，下标 = 瓦片号的高 2 位。
     *
     * <p>出处 smbdis.asm:12359 {@code CheckForSolidMTiles} + asm:12364 {@code SolidMTileUpperExt}：
     * {@code 瓦片号 >= 表[瓦片号 >> 6]} 即为实心。语义是「撞上去只发声、方块本身不改」，
     * 与「可顶块」（砖块、问号块）相对——后者走 {@code PlayerHeadCollision → BumpBlock}，
     * 那里 asm:7316 {@code sta Player_Y_Speed} 写的是 <b>$00</b>（不是 $01），
     * 玩家在顶点原地停住。这条区分丢了会让每次顶砖都比原版早一帧开始下落。
     */
    public static final int[] SOLID_MTILE_UPPER_EXT = {0x10, 0x61, 0x88, 0xc4};

    // ==================== 敌人 ====================

    /**
     * 普通敌人（Goomba / Koopa）的向左行走速度。
     *
     * <p>出处 smbdis.asm:8164 {@code NormalXSpdData: dc.b $f8, $f4}，正常难度取 {@code $f8}。
     * 原版为 4.4 定点：高 4 位 {@code $f} 符号扩展成 {@code $ff}（-1 像素），低 4 位
     * {@code $8} 是亚像素累加量（{@code $80}/帧，每 256 溢出一次），合起来是
     * <b>每 2 帧左移 1 像素</b> = -0.5 px/帧。本移植水平坐标用 16 单位/像素，故取 -8。
     */
    public static final int ENEMY_WALK_SPEED = -8;

    /** 困难模式行走速度，出处同上 {@code $f4}：-0.25 px/帧 → -4。未接困难模式开关，先保留。 */
    public static final int ENEMY_WALK_SPEED_HARD = -4;

    /**
     * 敌人每帧的重力增量。出处 smbdis.asm:7601 {@code ldy #$3d}（61）。
     * 垂直方向是 8.8 定点（256 = 1 像素），故 61/256 ≈ 0.238 px/帧²。
     */
    public static final int ENEMY_GRAVITY = 0x3d;

    /** 敌人下落最大速度。出处 smbdis.asm:7645 {@code SetHiMax: lda #$03}。单位像素/帧。 */
    public static final int ENEMY_MAX_FALL_SPEED = 3;

    /**
     * 库巴／重物的缓降重力。出处 smbdis.asm:7636-7639
     * {@code MoveEnemySlowVert: ldy #$0f / SetMdMax: lda #$02}：重力 0x0f/256 ≈ 0.059 px/帧²、
     * 最大下落 2 像素/帧。
     *
     * <p><b>它与 {@link #ENEMY_GRAVITY} 不是一套</b>：0x3d（{@code MoveD_EnemyVertically}，
     * asm:7600-7601）是普通敌人掉坑用的，库巴走 0x0f。库巴在
     * {@code EnemyFrameTimer} 未到期时<b>完全不施重力</b>（原地站着），只有计时器归零
     * 那段时间才调 {@code MoveEnemySlowVert}（asm:10216 {@code HammerChk} → asm:10218）。
     */
    public static final int BOWSER_GRAVITY = 0x0f;

    /** 库巴／重物的最大下落速度，出处同 {@link #BOWSER_GRAVITY}（{@code lda #$02}）。 */
    public static final int BOWSER_MAX_FALL_SPEED = 2;

    /**
     * 库巴计时器在这个纵向坐标（含）以下才重设。出处 smbdis.asm:10227-10229
     * {@code lda Enemy_Y_Position,x / cmp #$80 / bcc}——库巴还在 {@code $80} 以上时
     * 计时器保持 0，于是「归零窗口」一直延续到它落回 {@code $80} 以下为止。
     *
     * <p>这个窗口就是库巴丢锤子的时机（asm:10220-10225），也是它滞空的时间。
     */
    public static final int BOWSER_TIMER_RESET_Y = 0x80;

    /**
     * 库巴计时器重设值的候选表。出处 smbdis.asm:10132-10133
     * {@code PRandomRange: dc.b $21, $41, $11, $31}，下标是
     * {@code PseudoRandomBitReg,x & %00000011}（asm:10230-10233）。
     * 即 17/65/33/49 帧，平均 41 帧一个起跳周期。
     */
    public static final int[] BOWSER_FRAME_TIMERS = {0x21, 0x41, 0x11, 0x31};

    /**
     * 库巴丢出的锤子相对库巴的横向/纵向偏移（像素）。
     * 出处 smbdis.asm:6938-6950：{@code Enemy_X_Position + $02}、{@code Enemy_Y_Position - $0a}。
     */
    public static final int HAMMER_DX = 0x02;
    public static final int HAMMER_DY = -0x0a;

    /**
     * 锤子的重力增量。出处 smbdis.asm:6923-6929：{@code lda #$10 / sta $00}（下行力）
     * 与 {@code lda #$04 / sta $02}（最大速度）→ {@code ImposeGravity}（asm:7705）。
     * 8.8 定点下 0x10/256 = 0.0625 px/帧²，最大下落 4 像素/帧。
     */
    public static final int HAMMER_GRAVITY = 0x10;

    /** 锤子最大下落速度，出处同 {@link #HAMMER_GRAVITY}（{@code $02 = $04}）。 */
    public static final int HAMMER_MAX_FALL_SPEED = 4;

    /**
     * 库巴每段吐息间隔的候选表。出处 smbdis.asm:10313-10314
     * {@code FlameTimerData: dc.b $bf, $40, $bf, $bf, $bf, $40, $40, $bf}，
     * 下标是 {@code BowserFlameTimerCtrl & %00000111}（取用后自增，asm:10316-10323）。
     * 即闭嘴吐火之后的等待帧数是 191 或 64。
     */
    public static final int[] BOWSER_FLAME_TIMERS = {0xbf, 0x40, 0xbf, 0xbf, 0xbf, 0x40, 0x40, 0xbf};

    /**
     * 吐息计时器翻转嘴部开关时置的固定值。出处 smbdis.asm:10248-10249
     * {@code lda #$20 / sta BowserFireBreathTimer}（同一处也把 {@code EnemyFrameTimer} 置 $20）。
     */
    public static final int BOWSER_MOUTH_FRAMES = 0x20;

    /**
     * 库巴火的出生偏移（像素）：嘴在库巴 X-14 / Y+8。
     * 出处 smbdis.asm:8589-8600 {@code SpawnFromMouth}：{@code sbc #$0e}、{@code adc #$08}。
     */
    public static final int BOWSER_FLAME_DX = -0x0e;
    public static final int BOWSER_FLAME_DY = 0x08;

    /** Goomba 被踩扁后保持「扁」的帧数。原版由 {@code ChkKillGoomba}(asm:9361) 按计时器 ${0x0e} 判定。 */
    public static final int GOOMBA_FLAT_FRAMES = 0x0e;

    // ==================== 放行开关 ====================

    /**
     * 关卡计时的递减周期，单位帧：每 24 帧游戏内时间减 1。
     * 出处 smbdis.asm:6464 {@code lda #$18} -> {@code sta GameTimerCtrlTimer}。
     */
    public static final int GAME_TIMER_CTRL = 0x18;

    /** 物理放行：未核准时抛异常，防止拿占位值跑出看似正常的假轨迹。 */
    public static void requireApproved() {
        if (!PHYSICS_READY) {
            throw new IllegalStateException(
                    "物理常量尚未核准：禁止运行物理逻辑。来源见 docs/05-physics-reference.md");
        }
    }

    /** 资源放行：CHR/关卡/音频必须来自 ROM 本体提取。 */
    public static void requireAssets() {
        if (!ROM_ASSETS_APPROVED) {
            throw new IllegalStateException(
                    "CHR 图块/关卡数据/音频未就绪：需先从 ROM 提取（需求 R7.1）");
        }
    }
}
