package model;

/**
 * 玩家（04-detailed-design.md §2）。
 *
 * <p><b>P0 阶段只建结构与状态机骨架</b>：字段、形态/物理/生命三维状态、
 * 转换规则表都已就位；但每一处涉及数值的运算都先经 {@link Tuning#requireApproved()}，
 * 未核准时直接抛异常，绝不用占位值跑出假轨迹。
 */
public final class Player {

    /** 形态（由道具决定）。 */
    public enum Form { SMALL, BIG, FIRE }

    /** 物理状态。与 {@link Form} 正交（02-architecture.md §4.3）。 */
    public enum Phys { GROUND, JUMP, FALL, SKID, CROUCH, CLIMB, SWIM, DEAD }

    /** 生命/表现层状态。 */
    public enum Life { ALIVE, DYING, TRANSFORMING, INVULNERABLE }

    // ---- 位置与速度：全部定点（1/16 像素） ----

    /** 世界坐标 x（定点）。 */
    public int x;
    /** 世界坐标 y（定点）。 */
    public int y;
    /** 水平速度（定点/帧）。 */
    public int vx;
    /** 垂直速度（定点/帧）。 */
    public int vy;

    /** 朝向：+1 右 / -1 左。 */
    public int facing = 1;

    public Form form = Form.SMALL;
    public Phys phys = Phys.FALL;
    public Life life = Life.ALIVE;

    /** 通用计时器（无敌、变身冻结等，语义随 life 变化）。 */
    public int timer;

    /** 是否着地（由碰撞解算写入）。 */
    public boolean onGround;

    /** 蹲下标志（原版 CrouchingFlag）。仅大 Mario 有效。 */
    public boolean crouching;

    /**
     * 单帧推进。顺序见 04-detailed-design.md §2.4：
     * 先水平后垂直，各自独立解算。逻辑层不接受 dt（固定 1/60）。
     *
     * <p>P0 阶段：先过数值核准关，再进物理。未核准即抛。
     */
    public void step(Input in, Input prev, World w) {
        Tuning.requireApproved();

        // --- 以下为 P1 起逐步填充的实现骨架，全部依赖 Tuning 中待核准的常量 ---

        // 1) 水平：加速/摩擦/转向（SKID），夹到 MAX_WALK / MAX_RUN
        updateHorizontal(in);

        // 2) 垂直：重力（上升/下落不同）、跳跃初速与按住加成、终端速度
        updateVertical(in, prev);

        // 3) 碰撞：先水平后垂直（顺序不可改，否则墙跳 bug 复现不出来）
        resolveCollisions(w.tileMap);

        // 4) 状态转移
        updateState();
    }

    private void updateHorizontal(Input in) {
        // 【待 ROM 核准】实现在 P1，数值全部取自 Tuning：
        // ACC_GROUND_WALK / ACC_GROUND_RUN / ACC_AIR_WALK / ACC_AIR_RUN /
        // MAX_WALK / MAX_RUN / FRICTION / SKID_DECEL / OVERSPEED_DECEL
        throw new UnsupportedOperationException("P1 实现：水平物理");
    }

    private void updateVertical(Input in, Input prev) {
        // 【待 ROM 核准】实现在 P1，数值取自 Tuning：
        // JUMP_INIT / JUMP_INIT_VX_FACTOR / JUMP_HOLD_BONUS /
        // GRAVITY_RISE / GRAVITY_FALL / MAX_FALL
        throw new UnsupportedOperationException("P1 实现：垂直物理");
    }

    private void resolveCollisions(TileMap map) {
        // 【待 ROM 核准】实现在 P1：先水平后垂直，单向平台用上一帧位置判定
        throw new UnsupportedOperationException("P1 实现：碰撞解算");
    }

    private void updateState() {
        // 【待 ROM 核准】状态转移表见 04-detailed-design.md §2.1
        throw new UnsupportedOperationException("P1 实现：状态转移");
    }

    /**
     * 当前应使用的碰撞盒 ctrl 值。
     *
     * <p>取值路径照抄 smbdis.asm:5589-5599：大 Mario 用 {@code $01}，小 Mario 用 {@code $00}，
     * 蹲下用 {@code $02}。该处的分支结构与紧邻注释矛盾，映射已标为待 ROM 实测确认。
     */
    public int bboxCtrl() {
        if (form == Form.SMALL) {
            return Tuning.BBOX_CTRL_SMALL;
        }
        return crouching ? Tuning.BBOX_CTRL_BIG_CROUCH : Tuning.BBOX_CTRL_BIG;
    }

    /** 当前碰撞盒宽度（像素）= 行数据的 right - left。 */
    public int boxWidth() {
        Tuning.requireApproved();
        int[] row = Tuning.bboxRow(bboxCtrl());
        return row[2] - row[0];
    }

    /** 当前碰撞盒高度（像素）= 行数据的 bottom - top。 */
    public int boxHeight() {
        Tuning.requireApproved();
        int[] row = Tuning.bboxRow(bboxCtrl());
        return row[3] - row[1];
    }
}
