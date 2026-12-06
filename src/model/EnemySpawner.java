package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 敌人对象流解码器，逐条移植自 smbdis.asm:7887 {@code ProcessEnemyData}。
 *
 * <p>与地形解码（{@link AreaDecoder}）的根本差别：<b>地形可以一次解完，敌人不行</b>。
 * 原版只在敌人即将进入画面时才把它放进敌人槽，原因有二：
 * <ul>
 *   <li>敌人槽只有 6 个（{@code Enemy_ID} 数组，asm:124），全关敌人装不下；</li>
 *   <li>成组敌人的坐标取自<b>生成当帧的屏幕右边界</b>（asm:8775-8778），
 *       而不是对象数据里的标称列。所以它们的最终坐标无法预先算出。</li>
 * </ul>
 *
 * <p>因此本类比 {@link AreaDecoder} 多一份状态：字节流游标、页号、页选标志。
 * 调用方每帧用当前屏幕右边界驱动它，语义等价于原版「给一个空槽找一个敌人」。
 *
 * <p><b>未实现</b>：asm:8004 {@code CheckFrenzyBuffer} 的藤蔓/食人花槽位逻辑，
 * 以及 {@code InitEnemyObject} 之后各敌人专属的初始化。这两块属于 P3，
 * 当前只负责「把谁、在哪一帧、放到哪个坐标」算对。
 */
public final class EnemySpawner {

    /** 敌人流终止码（asm:7889 {@code cmp #$ff}）。 */
    public static final int TERMINATOR = 0xff;

    /** 可供解码器使用的敌人槽数（asm:7898 {@code cpx #$05}）。 */
    public static final int MAX_SLOTS = 5;

    /** Goomba（asm:597 {@code Goomba = $06}）。 */
    public static final int GOOMBA = 0x06;
    /** Buzzy Beetle（asm:598）。 */
    public static final int BUZZY_BEETLE = 0x02;
    /** Green Koopa Troopa（asm:596 {@code GreenKoopa = $00}）。 */
    public static final int GREEN_KOOPA = 0x00;
    /** Red Koopa Troopa（asm:599 {@code RedKoopa = $03}），走到边缘会转身。 */
    public static final int RED_KOOPA = 0x03;
    /** Podoboo 岩浆泡（asm:608 {@code Podoboo = $0c}）。 */
    public static final int PODOBOO = 0x0c;
    /**
     * Blooper 乌贼（{@code $07}）：水下关（2-2、7-2）主力，见 {@link Blooper}。
     *
     * <p>本工作区无 SMB 反汇编源，此对象号沿用既有缺口清单的记录，未再核对 asm 标签。
     */
    public static final int BLOOPER = 0x07;

    /** 锤子兄弟 {@code $05}：见 {@link HammerBro}。对象号沿用既有缺口清单记录，未核对 asm 标签。 */
    public static final int HAMMER_BRO = 0x05;

    /** 云龟 Lakitu（对象号 $11）：空中飞行，投放 Spiny。 */
    public static final int LAKITU = 0x11;

    /** 跳绿龟 {@code $0e}：走 asm:9372 {@code MoveJumpingEnemy}，落地弹起。 */
    public static final int GREEN_PARATROOPA_JUMP = 0x0e;
    /** 红飞龟 {@code $0f}：走 asm:9378 {@code ProcMoveRedPTroopa}，原地上下摆。 */
    public static final int RED_PARATROOPA = 0x0f;
    /** 飞绿龟 {@code $10}：走 asm:9403 {@code MoveFlyGreenPTroopa}，左右往返。 */
    public static final int GREEN_PARATROOPA_FLY = 0x10;
    /** 库巴火 {@code $15}：库巴吐出的火焰，见 {@link BowserFlame}。 */
    public static final int BOWSER_FLAME = 0x15;
    /** 库巴 {@code $2d}：城堡关 BOSS，见 {@link Bowser}。 */
    public static final int BOWSER = 0x2d;

    /** 成组敌人的组码下界（asm:7984 {@code cmp #$37}）。 */
    private static final int GROUP_ID_MIN = 0x37;
    /** 成组敌人的组码上界（不含，asm:7986 {@code cmp #$3f}）。 */
    private static final int GROUP_ID_MAX = 0x3f;
    /** 成组敌人之间的水平间距，24px（asm:8797 {@code adc #$18}）。 */
    private static final int GROUP_SPACING = 0x18;
    /** 成组敌人在低位的 Y（asm:8771 {@code ldy #$b0}）。 */
    private static final int GROUP_Y_LOW = 0xb0;
    /** 成组敌人在高位的 Y（asm:8774 {@code ldy #$70}）。 */
    private static final int GROUP_Y_HIGH = 0x70;
    /** 行 $0e：关卡区域指针命令（asm:7973 {@code cmp #$e0}）。 */
    private static final int ROW_AREA_POINTER = 0x0e;
    /** 行 $0f：页控制命令（asm:7931 {@code cmp #$0f}）。 */
    private static final int ROW_PAGE_CONTROL = 0x0f;
    /** 槽满时唯一还能入队的残余码（asm:7903 {@code cmp #$2e}）。 */
    private static final int RESIDUAL_KEEP = 0x2e;

    /** 一次成功入队的敌人。 */
    public static final class Spawn {
        /** 敌人 ID（{@code Enemy_ID}）。 */
        public final int id;
        /** 世界像素 X。 */
        public final int worldX;
        /** 纵向坐标（{@code Enemy_Y_Position}，高字节恒为 1）。 */
        public final int y;

        Spawn(int id, int worldX, int y) {
            this.id = id;
            this.worldX = worldX;
            this.y = y;
        }

        @Override
        public String toString() {
            return "id=$" + String.format("%02x", id) + " x=" + worldX + " y=" + y;
        }
    }

    private final byte[] data;
    /** 世界号；行 $0e 命令用它判断区域指针是否属于本世界（asm:8036）。 */
    private final int worldNumber;

    /** 字节流游标（{@code EnemyDataOffset}）。 */
    private int offset;
    /** 当前页号（{@code EnemyObjectPageLoc}，asm:157）。 */
    private int pageLoc;
    /** 页选标志（{@code EnemyObjectPageSel}），保证同一对象只自增一次页号。 */
    private boolean pageSel;

    private int areaPointer = -1;
    private int entrancePage = -1;
    private boolean exhausted;

    /**
     * @param data        敌人对象流原始字节，含末尾 {@code $ff}
     * @param worldNumber 世界号，1-1 为 0（{@code WorldNumber} 从 0 起算）
     */
    public EnemySpawner(byte[] data, int worldNumber) {
        this.data = data;
        this.worldNumber = worldNumber;
    }

    /** 行 $0e 解出的区域指针；未遇到则为 -1。1-1 为 {@code $c2}。 */
    public int areaPointer() {
        return areaPointer;
    }

    /** 行 $0e 解出的进入页；未遇到则为 -1。1-1 为 0。 */
    public int entrancePage() {
        return entrancePage;
    }

    /** 字节流游标（差分测试用）。 */
    public int offset() {
        return offset;
    }

    /** 是否已读到终止码。 */
    public boolean exhausted() {
        return exhausted;
    }

    /**
     * 尝试放置一个敌人对象，对应原版「为空槽解析下一个对象」。
     *
     * <p>返回空列表有两种含义，调用方必须区分：
     * <ul>
     *   <li>{@link #offset()} 前进了 —— 对象被消费（命令、已越过的对象、困难模式专用）；</li>
     *   <li>{@link #offset()} 没动 —— 对象还在屏幕右边更远处，<b>本帧不要消费</b>，下帧再试。</li>
     * </ul>
     *
     * @param slotsUsed         已占用的槽数
     * @param rightPage         屏幕右边界所在页
     * @param rightX            屏幕右边界在页内的像素 X
     * @param primaryHardMode   一次通关后的困难模式（Goomba → Buzzy Beetle）
     * @param secondaryHardMode 二次通关后的困难模式（{@code d6} 位对象是否出现）
     */
    public List<Spawn> next(int slotsUsed, int rightPage, int rightX,
                            boolean primaryHardMode, boolean secondaryHardMode) {
        while (true) {
            if (offset >= data.length || (data[offset] & 0xff) == TERMINATOR) {
                exhausted = true;
                return List.of();
            }
            int b0 = data[offset] & 0xff;
            int row = b0 & 0x0f;

            // asm:7894-7905：槽满时只有 $2e 残余码例外；行 $0e 不受槽数限制
            if (row != ROW_AREA_POINTER && slotsUsed >= MAX_SLOTS) {
                if (offset + 1 >= data.length
                        || (data[offset + 1] & 0x3f) != RESIDUAL_KEEP) {
                    return List.of();
                }
            }
            if (offset + 1 >= data.length) {
                exhausted = true;
                return List.of();
            }
            int b1 = data[offset + 1] & 0xff;

            // asm:7908-7915：扩展右边界 = 右边界 + 48px
            int sum = rightX + 0x30;
            int extX = sum & 0xf0;
            int extPage = (rightPage + (sum > 0xff ? 1 : 0)) & 0xff;

            // asm:7918-7924：第二字节 d7 置位则该对象属于下一页
            if ((b1 & 0x80) != 0 && !pageSel) {
                pageSel = true;
                pageLoc = (pageLoc + 1) & 0xff;
            }

            // asm:7926-7941：行 $0f 是页控制命令，不是敌人；消费 2 字节后继续解析
            if (row == ROW_PAGE_CONTROL && !pageSel) {
                pageLoc = b1 & 0x3f;
                offset += 2;
                pageSel = true;
                continue;
            }

            int x = b0 & 0xf0;
            int enemyWorldX = pageLoc * 256 + x;

            // asm:7949-7952：对象已在右边界左侧 → 被越过了，丢弃
            if (enemyWorldX < rightPage * 256 + rightX) {
                if (row == ROW_AREA_POINTER) {
                    // asm:7953-7957：行 $0e 即便被越过也仍要执行
                    parseRow0e(b1);
                } else {
                    advance(row);
                }
                return List.of();
            }

            // asm:7959-7964：还在「右边界+48」之外 → 不消费，留给后面的帧
            if (enemyWorldX > extPage * 256 + extX) {
                return List.of();
            }

            // 进入生成窗口
            int y = (b0 << 4) & 0xff;

            // asm:7973-7974：行 $0e 是区域指针命令，不产生敌人
            if (row == ROW_AREA_POINTER) {
                parseRow0e(b1);
                return List.of();
            }

            // asm:7976-7980：第二字节 d6 表示仅困难模式出现
            if ((b1 & 0x40) != 0 && !secondaryHardMode) {
                advance(row);
                return List.of();
            }

            int id = b1 & 0x3f;
            advance(row);

            // asm:7984-7988：$37-$3e 是成组敌人，坐标取屏幕右边界
            if (id >= GROUP_ID_MIN && id < GROUP_ID_MAX) {
                return expandGroup(id, rightPage, rightX, primaryHardMode);
            }
            // asm:7990-7999：普通 Goomba 在一次通关后的困难模式变成 Buzzy Beetle
            if (id == GOOMBA && primaryHardMode) {
                id = BUZZY_BEETLE;
            }
            List<Spawn> out = new ArrayList<>(1);
            out.add(new Spawn(id, enemyWorldX, y));
            return out;
        }
    }

    /**
     * 行 $0e：关卡区域指针（asm:8022-8050 {@code ParseRow0e}）。
     *
     * <p>第三字节高 3 位是世界号，低 5 位是进入页；世界号匹配时，
     * 第二字节作为区域指针存入（1-1 为 {@code $c2}，即那根可钻的 bonus 管）。
     * 消费 3 字节（asm:8048 {@code Inc3B}）。
     */
    private void parseRow0e(int b1) {
        int third = (offset + 2 < data.length) ? (data[offset + 2] & 0xff) : -1;
        if (third >= 0 && (third >> 5) == worldNumber) {
            areaPointer = b1;
            entrancePage = third & 0x1f;
        }
        offset += 3;
        pageSel = false;
    }

    /** 消费当前对象并清除页选标志（asm:8042-8054 {@code Inc2B/Inc3B}）。 */
    private void advance(int row) {
        offset += (row == ROW_AREA_POINTER) ? 3 : 2;
        pageSel = false;
    }

    /**
     * 成组敌人展开（asm:8756 {@code HandleGroupEnemies}）。
     *
     * <p>组码 {@code $37-$3e} 减 {@code $37} 得 0-7：
     * <ul>
     *   <li>{@code d2} 决定种类：0-3 为 Goomba，4-7 为 Green Koopa；</li>
     *   <li>{@code d1} 决定 Y：置位取 {@code $70}，否则 {@code $b0}；</li>
     *   <li>{@code d0} 决定数量：置位 3 只，否则 2 只。</li>
     * </ul>
     * 全部从屏幕右边界起、每只间隔 24px 依次排开。
     */
    private List<Spawn> expandGroup(int groupId, int rightPage, int rightX,
                                    boolean primaryHardMode) {
        int diff = groupId - GROUP_ID_MIN;
        int id = (diff < 4)
                ? (primaryHardMode ? BUZZY_BEETLE : GOOMBA)
                : GREEN_KOOPA;
        int y = ((diff & 0x02) != 0) ? GROUP_Y_HIGH : GROUP_Y_LOW;
        int count = ((diff & 0x01) != 0) ? 3 : 2;

        List<Spawn> out = new ArrayList<>(count);
        int page = rightPage;
        int x = rightX;
        for (int i = 0; i < count; i++) {
            out.add(new Spawn(id, page * 256 + x, y));
            x += GROUP_SPACING;
            if (x > 0xff) {
                x &= 0xff;
                page = (page + 1) & 0xff;
            }
        }
        return out;
    }
}
