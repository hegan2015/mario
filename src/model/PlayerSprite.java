package model;

/**
 * 玩家精灵选帧：从原版反汇编逐字节移植。
 *
 * <p>数据源（本地 {@code tools/ref/smbdis.asm}，只有文本与号码，不含像素）：
 * <ul>
 *   <li>{@code PlayerGfxTblOffsets} asm:14394-14396 —— 16 字节，下标是 asm 的 Y
 *       （姿势索引，<b>不是</b>字节偏移），值才是 {@code PlayerGraphicsTable} 偏移</li>
 *   <li>{@code PlayerGraphicsTable} asm:14400-14431 —— 26 行 × 8 字节 = 0xd0，
 *       再加 asm:14429-14431「used by both player sizes」3 行，共 0xd8</li>
 *   <li>{@code ProcessPlayerAction} asm:14586-14650、{@code GetGfxOffsetAdder}
 *       asm:14681-14688、{@code GetOffsetFromAnimCtrl} asm:14710-14715、
 *       {@code AnimationControl} asm:14663-14679</li>
 *   <li>{@code HandleChangeSize} asm:14694-14727、{@code ChkForPlayerAttrib}
 *       asm:14729-14757、{@code SwimKickTileNum}/{@code SwimTileRepOffset}
 *       asm:14433-14434 / asm:647</li>
 * </ul>
 *
 * <p>为什么要这个类：它是「玩家状态 → CHR 图块号」的唯一接口。表对了，用户把
 * 自己合法 dump 的 CHR 接进来就是原版像素；表错了，接上真 CHR 也是错帧（站立
 * 画成走路第一帧之类）。这里只有号码，没有版权像素。
 *
 * <h2>表布局</h2>
 * <pre>
 *   0x00-0x5f  大玩家 12 帧：walk1/2/3, skid, jump, swim1/2/3, climb1/2, crouch, throw
 *   0x60-0xb7  小玩家 11 帧：walk1/2/3, skid, jump, swim1/2/3, climb1/2, killed
 *   0xb8-0xcf  共用 3 帧：small stand, intermediate grow, big stand
 * </pre>
 * 每帧 4 行 × 每行 2 列（左、右），故帧间步进 8 字节。
 *
 * <p>{@code $fc} 的真相要说准：{@code DrawOneSpriteRow}（asm:15001-15037）<b>不做任何
 * 跳过判断</b>，它把 $fc 原样写进 OAM 的图块号。之所以画不出东西，是因为原版 CHR 的
 * $fc 号图块本身是全透明像素。因此：接真 CHR 时按 $fc 取块即可（结果为空）；
 * 用占位图块表时必须显式跳过，否则会凭空多出一块图案。渲染层两条路径都要走对。
 *
 * <h2>Y 的真实含义（asm 注释与代码交叉核对）</h2>
 * <pre>
 *   0 jump  1 swim  2 stand  3 skid  4 walk/fall  5 climb  6 crouch  7 throw
 * </pre>
 * 依据：asm:14596-14599 先 {@code ldy #$06}（crouch）、无蹲则 {@code ldy #$00}（jump）；
 * asm:14606-14616 站立 $02、按键反向滑行 {@code iny} → $03、行走 $04；
 * asm:14626 下落 {@code ldy #$04}；asm:14636 爬 $05；asm:14643 游 $01；
 * asm:14500 投掷 $07；asm:14484 死亡 $0e；asm:14708 生长 $0f。
 */
public final class PlayerSprite {

    private PlayerSprite() {
    }

    /** asm 里的 $fc：本行空位，跳过不画。 */
    public static final int EMPTY = 0xfc;

    /** asm:14394-14396，16 项；前 8 项大玩家、后 8 项小玩家（{@code PlayerSize} 加 8）。 */
    private static final int[] GFX_TBL = {
            0x20, 0x28, 0xc8, 0x18, 0x00, 0x40, 0x50, 0x58,
            0x80, 0x88, 0xb8, 0x78, 0x60, 0xa0, 0xb0, 0xb8,
    };

    /** asm:14400-14431 PlayerGraphicsTable，下标 = 字节偏移 0x00-0xd7。 */
    private static final int[] GFX = {
            // ---- 0x00 大玩家 ----
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, // walking frame 1
            0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f, //        frame 2
            0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, //        frame 3
            0x18, 0x19, 0x1a, 0x1b, 0x1c, 0x1d, 0x1e, 0x1f, // skidding
            0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, // jumping
            0x08, 0x09, 0x28, 0x29, 0x2a, 0x2b, 0x2c, 0x2d, // swimming frame 1
            0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x30, 0x2c, 0x2d, //         frame 2
            0x08, 0x09, 0x0a, 0x0b, 0x2e, 0x2f, 0x2c, 0x2d, //         frame 3
            0x08, 0x09, 0x28, 0x29, 0x2a, 0x2b, 0x5c, 0x5d, // climbing frame 1
            0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x5e, 0x5f, //         frame 2
            0xfc, 0xfc, 0x08, 0x09, 0x58, 0x59, 0x5a, 0x5a, // crouching
            0x08, 0x09, 0x28, 0x29, 0x2a, 0x2b, 0x0e, 0x0f, // fireball throwing
            // ---- 0x60 小玩家 ----
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x33, 0x34, 0x35, // walking frame 1
            0xfc, 0xfc, 0xfc, 0xfc, 0x36, 0x37, 0x38, 0x39, //        frame 2
            0xfc, 0xfc, 0xfc, 0xfc, 0x3a, 0x37, 0x3b, 0x3c, //        frame 3
            0xfc, 0xfc, 0xfc, 0xfc, 0x3d, 0x3e, 0x3f, 0x40, // skidding
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x41, 0x42, 0x43, // jumping
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x33, 0x44, 0x45, // swimming frame 1
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x33, 0x44, 0x47, //         frame 2
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x33, 0x48, 0x49, //         frame 3
            0xfc, 0xfc, 0xfc, 0xfc, 0x32, 0x33, 0x90, 0x91, // climbing frame 1
            0xfc, 0xfc, 0xfc, 0xfc, 0x3a, 0x37, 0x92, 0x93, //         frame 2
            0xfc, 0xfc, 0xfc, 0xfc, 0x9e, 0x9e, 0x9f, 0x9f, // killed
            // ---- 0xb8 两种体型共用 ----
            0xfc, 0xfc, 0xfc, 0xfc, 0x3a, 0x37, 0x4f, 0x4f, // small player standing
            0xfc, 0xfc, 0x00, 0x01, 0x4c, 0x4d, 0x4e, 0x4e, // intermediate grow frame
            0x00, 0x01, 0x4c, 0x4d, 0x4a, 0x4a, 0x4b, 0x4b, // big player standing
    };

    // 姿势索引（asm 的 Y）
    public static final int Y_JUMP = 0;
    public static final int Y_SWIM = 1;
    public static final int Y_STAND = 2;
    public static final int Y_SKID = 3;
    public static final int Y_WALK = 4;
    public static final int Y_CLIMB = 5;
    public static final int Y_CROUCH = 6;
    public static final int Y_THROW = 7;
    public static final int Y_KILLED = 0x0e;   // asm:14484
    public static final int Y_GROW = 0x0f;     // asm:14708（GFX_TBL[15]=$b8）

    /** asm:647 SwimTileRepOffset = PlayerGraphicsTable + $9e（小玩家 killed 帧第 3 行左格）。 */
    public static final int SWIM_TILE_REP = GFX[0x9e];

    /** asm:14433-14434 SwimKickTileNum。 */
    public static final int SWIM_KICK_TILE_0 = 0x31;
    public static final int SWIM_KICK_TILE_1 = 0x46;

    /** asm:14691-14692 ChangeSizeOffsetAdder，20 字节。 */
    private static final int[] CHANGE_SIZE_ADDER = {
            0x00, 0x01, 0x00, 0x01, 0x00, 0x01, 0x02, 0x00, 0x01, 0x02,
            0x02, 0x00, 0x02, 0x00, 0x02, 0x00, 0x02, 0x00, 0x02, 0x00,
    };

    /**
     * asm:14586-14616 {@code ProcessPlayerAction}：由状态标志求姿势索引 Y。
     *
     * <p>判定顺序照抄汇编，不能重排：状态 3 先看爬，其次 2 落（复用走路帧），
     * 1 且<b>未</b>游泳才轮到跳。地面动作 {@code ProcOnGroundActs} <b>不看游泳标志</b>
     * ——asm 里水上状态由调用端 asm:14447-14452 单独处理，这里若擅自加游泳分支，
     * 水上走路就会显示成泳姿。
     *
     * <p>滑行条件按 asm:14610-14616 的 {@code and} 语义：绝对速度 ≥ $09（无符号）
     * 且移动方向与朝向不重叠，即「反向按键」才算刹车。
     *
     * @param state     asm {@code Player_State}：0 正常、1 跳、2 落、3 爬
     * @param swim      {@code SwimmingFlag}（仅状态 1 参与判定）
     * @param crouch    {@code CrouchingFlag}
     * @param xSpeed    {@code Player_X_Speed}，为 0 视为静止
     * @param lrButtons {@code Left_Right_Buttons}，为 0 视为没按键
     * @param absSpeed  {@code Player_XSpeedAbsolute}（0..$ff）
     * @param movingDir {@code Player_MovingDir}
     * @param facingDir {@code PlayerFacingDir}
     * @param throwing  {@code FireballThrowingTimer != 0}：投掷姿势<b>覆盖</b>其它一切
     *                  （asm:14492-14505 是先按常规姿势画完、再用 offset 7 重绘一遍，
     *                  所以等价于这里的最高优先级）
     */
    public static int poseIndex(int state, boolean swim, boolean crouch, int xSpeed,
                                int lrButtons, int absSpeed, int movingDir, int facingDir,
                                boolean throwing) {
        if (throwing) {
            return Y_THROW;     // asm:14500 ldy #$07
        }
        if (state == 3) {
            return Y_CLIMB;
        }
        if (state == 2) {
            return Y_WALK;      // ActionFalling asm:14626
        }
        if (state == 1) {
            if (swim) {
                return Y_SWIM;  // ActionSwimming asm:14643
            }
            return crouch ? Y_CROUCH : Y_JUMP;   // asm:14596-14601
        }
        if (crouch) {
            return Y_CROUCH;    // asm:14603-14605
        }
        if (xSpeed == 0 || lrButtons == 0) {
            return Y_STAND;     // asm:14607-14609
        }
        if (absSpeed >= 0x09 && (movingDir & facingDir) == 0) {
            return Y_SKID;      // asm:14610-14616 iny
        }
        return Y_WALK;          // ActionWalkRun asm:14631
    }

    /** 动画模式：asm 的三条出口语义不同，不能合并成一个 bool。 */
    public static final int MODE_RESET = 0;   // NonAnimatedActs asm:14618-14621 → animCtrl 归零
    public static final int MODE_HOLD = 1;    // ActionFalling asm:14625-14628 → 用当前帧、不推进
    public static final int MODE_CYCLE = 2;   // AnimationControl asm:14663 → 由计时器推进

    /**
     * 该姿势走哪条出口。依据 asm 的 jmp 目标：
     *
     * <ul>
     *   <li>{@code ActionWalkRun} asm:14630 / {@code ActionSwimming} asm:14642
     *       → {@code FourFrameExtent}（循环 3 帧）</li>
     *   <li>{@code ActionClimbing} asm:14635-14640：仅当 {@code Player_Y_Speed != 0}
     *       才循环 2 帧，否则 {@code NonAnimatedActs}</li>
     *   <li>{@code ActionFalling} asm:14625-14628：只 {@code GetCurrentAnimOffset}，
     *       <b>不碰计时器</b>——于是下落会冻结在起跳前那一帧走路图，不是循环动画</li>
     *   <li>站立、蹲、滑行、<b>跳跃</b> 全部落在 {@code NonAnimatedActs}
     *       （asm:14599 {@code ldy #$00} 后紧接 {@code jmp NonAnimatedActs}），
     *       所以跳跃是<b>单帧</b>，表里 $20/$80 各只有一行，不能做成循环</li>
     * </ul>
     */
    public static int animationMode(int pose, int state, boolean climbMoving, boolean swimIdle) {
        if (state == 2) {
            return MODE_HOLD;
        }
        if (pose == Y_THROW) {
            // 投掷是「画完再覆盖」，不改 PlayerAnimCtrl（asm:14492-14505 只重绘精灵，
            // 没有碰动画控制）。用 RESET 会让投掷结束后的走路帧从第 1 帧重来。
            return MODE_HOLD;
        }
        if (pose == Y_SWIM && swimIdle) {
            return MODE_HOLD;      // asm:14645-14650 三个条件都不满足则直落 GetCurrentAnimOffset
        }
        if (pose == Y_WALK || pose == Y_SWIM) {
            return MODE_CYCLE;
        }
        if (pose == Y_CLIMB) {
            return climbMoving ? MODE_CYCLE : MODE_RESET;
        }
        return MODE_RESET;
    }

    /** 旧签名保留（默认按「非静止漂浮」处理），新代码请用四参版。 */
    public static int animationMode(int pose, int state, boolean climbMoving) {
        return animationMode(pose, state, climbMoving, false);
    }

    /**
     * 循环上限（asm 的 $00）。asm:14674-14677 是 {@code adc #$01 / cmp $00 / bcc}，
     * 即「next &lt; extent 才用 next」，所以 extent 是<b>开区间</b>：
     * 走路 0→1→2→0 共 3 帧，攀爬 0→1→0 共 2 帧。
     */
    public static int frameExtent(int pose) {
        return pose == Y_CLIMB ? 2 : 3;
    }

    /**
     * asm:14619-14623 与 asm:14710-14715：求 {@code PlayerGfxOffset}。
     * 即 {@code GFX_TBL[small ? Y+8 : Y] + animCtrl * 8}（三次 asl = ×8）。
     */
    public static int gfxOffset(int pose, boolean small, int animCtrl) {
        int y = small ? pose + 8 : pose;              // GetGfxOffsetAdder
        return GFX_TBL[y] + animCtrl * 8;             // GetOffsetFromAnimCtrl
    }

    /** 非动画姿势（站立、蹲、死、投掷第一帧）的偏移。 */
    public static int staticGfxOffset(int pose, boolean small) {
        return gfxOffset(pose, small, 0);
    }

    /**
     * asm:14694-14727 {@code HandleChangeSize}：生长/收缩逐帧偏移。
     *
     * <p>大玩家：A = adder[animCtrl]，Y=$0f，落到 {@code GetOffsetFromAnimCtrl}
     * 即 {@code adder*8 + $b8}，于是 $b8 小站、$c0 中间态、$c8 大站三帧轮换。
     * 小玩家：{@code ShrinkPlayer} 用 adder[n+10] 是否非零，在 $28（大泳）与
     * $88（小泳）之间切换——asm 注释自己写着 "apparently uses two of the
     * swimming frames"，原版收缩就是借泳姿画的。
     *
     * @param animCtrl asm 里已按每 4 帧推进、到 10 归零（asm:14696-14704）
     */
    public static int changeSizeOffset(boolean small, int animCtrl) {
        int n = Math.floorMod(animCtrl, 10);
        if (!small) {
            return GFX_TBL[Y_GROW] + CHANGE_SIZE_ADDER[n] * 8;
        }
        return CHANGE_SIZE_ADDER[(n + 10) % 20] != 0 ? GFX_TBL[Y_SWIM] : GFX_TBL[Y_SWIM + 8];
    }

    /** 取一帧第 row 行（0=最上）的左右图块号。 */
    public static int[] rowTiles(int gfxOffset, int row) {
        int base = gfxOffset + row * 2;
        if (row < 0 || row >= 4 || base + 1 >= GFX.length) {
            throw new IllegalArgumentException("图形表偏移越界: 0x"
                    + Integer.toHexString(base) + " row=" + row);
        }
        return new int[]{GFX[base], GFX[base + 1]};
    }

    /** 该格是否留空。 */
    public static boolean isEmpty(int tile) {
        return tile == EMPTY;
    }

    /**
     * asm:14729-14757 {@code ChkForPlayerAttrib}：某些帧的特定行是「左右两格同一个
     * tile」，必须靠「左格不翻、右格镜像」才拼得成完整图形。
     *
     * <p>汇编判据（{@code PlayerGfxOffset} 与蹲下/站立/生长帧比较）：
     * <ul>
     *   <li>{@code $50}（蹲下）、{@code $b8}（小玩家站立）、{@code $c0}（生长中间帧）
     *       → 只处理<b>第 3 行</b>（row 2）</li>
     *   <li>{@code $c8}（大玩家站立）与死亡帧 → 处理<b>第 3、4 行</b>（row 2、3）</li>
     * </ul>
     * 数据佐证：小玩家站立 {@code $b8} 的 row3 是 {@code $4f,$4f}，大玩家站立
     * {@code $c8} 的 row2/row3 是 {@code $4a,$4a} 与 {@code $4b,$4b}——都是重复格。
     *
     * <p>这条<b>覆盖</b>朝向翻转：即使朝左，这些行也是「左不翻、右镜像」。
     *
     * @param gfxOffset 本帧 {@code PlayerGraphicsTable} 偏移
     * @param killed    是否处于死亡例程（asm {@code GameEngineSubroutine == $0b}）
     * @param row       0=最上
     * @return true 表示本行需按「左不翻、右镜像」绘制
     */
    public static boolean forceRightMirrorRow(int gfxOffset, boolean killed, int row) {
        boolean thirdRow = row == 2;
        boolean fourthRow = row == 3;
        if (killed) {
            return thirdRow || fourthRow;                  // KilledAtt + C_S_IGAtt
        }
        if (gfxOffset == 0x50 || gfxOffset == 0xb8 || gfxOffset == 0xc0) {
            return fourthRow;                              // 只走 C_S_IGAtt
        }
        if (gfxOffset == 0xc8) {
            return thirdRow || fourthRow;                  // 落到 KilledAtt 再贯穿 C_S_IGAtt
        }
        return false;
    }

    /** 整行是否留空——决定精灵实际高度，不能画成 8 行高的空白。 */
    public static boolean isRowEmpty(int gfxOffset, int row) {
        int[] t = rowTiles(gfxOffset, row);
        return isEmpty(t[0]) && isEmpty(t[1]);
    }

    /**
     * asm:14465-14472：游泳时改写脚部图块。若 spr7/spr8 已是 {@link #SWIM_TILE_REP}
     * 则本帧不再改写（asm:14469 "branch to leave"），否则脚部动画会每帧被重置。
     *
     * @param currentTile 当前第四行右格的图块号
     * @param secondSlot  asm 的 X：小玩家 1、大玩家 0（{@code BigKTS} asm:14466）
     * @return 要写入的图块号；-1 表示本帧不改
     */
    public static int swimKickTile(int currentTile, boolean secondSlot) {
        if (currentTile == SWIM_TILE_REP) {
            return -1;
        }
        return secondSlot ? SWIM_KICK_TILE_1 : SWIM_KICK_TILE_0;
    }

    /**
     * asm:14729-14757 {@code ChkForPlayerAttrib}。
     *
     * @return 0 不处理；4 只清第四行翻转；3 第三、四行都清（仅 $c8）
     */
    public static int attribMode(int gfxOffset) {
        if (gfxOffset == 0x50 || gfxOffset == 0xb8 || gfxOffset == 0xc0) {
            return 4;
        }
        if (gfxOffset == 0xc8) {
            return 3;
        }
        return 0;
    }

    /**
     * asm:14483-14485 {@code PlayerKilled}：{@code ldy #$0e} 后<b>直接</b>
     * {@code lda PlayerGfxTblOffsets,y}，不经过 {@code GetGfxOffsetAdder}，
     * 因此大小玩家死亡都用同一条小玩家 killed 行（$b0）。
     *
     * <p>这是个容易"顺手修正"错的点：看着像漏了体型判断，实际就是原版的写法，
     * 按 D1「完全一致（含原版 bug）」照搬。
     */
    public static int killedOffset() {
        return GFX_TBL[Y_KILLED];
    }

    /** 供自测核对：表必须是 0xd8 字节（asm 26 行 + 共用 3 行）。 */
    public static int tableLength() {
        return GFX.length;
    }

    /** 供自测核对：某个字节偏移处的原始值。 */
    public static int rawTileAt(int offset) {
        if (offset < 0 || offset >= GFX.length) {
            throw new IllegalArgumentException("offset=" + offset);
        }
        return GFX[offset];
    }
}
