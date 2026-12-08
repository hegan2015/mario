package model;

/**
 * 藤蔓，照 smbdis.asm:6706 {@code VineObjectHandler}（对象号 {@code $2f}）。
 *
 * <p>触发链：大对象/小对象里的 {@code VineBlock}（metatile {@code $56}/{@code $5b}）
 * 被顶到 → {@code Setup_Vine}（asm:6681）在<b>块的位置</b>建出一个藤对象 →
 * 之后每帧 {@code VineObjectHandler} 让它往上长。
 *
 * <p><b>生长节奏</b>（asm:6713-6722）：{@code FrameCounter} 右移两次看 bit1，
 * 该位为 1 的那两帧长 1 像素、为 0 的两帧不长 —— 平均 0.5 像素/帧，
 * 长到<b>本根藤自己的上限</b>为止：上限查 {@link Tuning#VINE_MAX_HEIGHTS}，下标是本关
 * 第几根藤（第一根 {@code $30} = 48px，第二根起 {@code $60} = 96px，见 asm:6704
 * {@code VineHeightData} 与 asm:6709-6711 的 {@code ldy VineFlagOffset / dey}）。
 *
 * <p><b>可攀区间的口径</b>（asm:6724-6740）：藤高不到 {@code $20}（32 像素）时
 * 一个碰撞瓦片都不写；到了以后，每帧在「藤尖下方 16 像素」那一格写 metatile
 * {@code $26}（且该格必须是空的）。
 *
 * <p><b>写下去的瓦片永不清除</b>——这点容易看反：{@code KillVine}（asm:6736）
 * 只擦掉藤<b>对象</b>（{@code EraseEnemyObject}）并把 {@code VineFlagOffset} /
 * {@code VineHeight} 归零，<b>不碰</b>已经写进名字表的 {@code $26}；它的唯一入口是
 * {@code VineObjectHandler} 里「离屏位 {@code %00001100} 非零」那一支（asm:6728-6736），
 * 既没有「被吃掉」也没有「换区域时」这条调用路径（换区域靠整区重建把瓦片一起刷掉）。
 * 所以生长过程中瓦片不回收。
 * 藤尖每 2 帧上移 1 像素，所以「藤尖+16」的行号每 16 像素才换一格，
 * 结果是一路留下 {@code $26} 的轨迹，从砖顶直到藤尖下方 16 像素的<b>整条藤都能爬</b>；
 * 只有最上面 16 像素（藤尖那一段）没有可攀瓦片。曾经的注释写成
 * 「只有藤尖附近一两格能抓」，那是把「每帧写一格」误读成「只保留一格」。
 *
 * <p><b>形状</b>：藤画成精灵（asm:13105 {@code DrawVine}，tile {@code $e0}/$e1），
 * 碰撞瓦片 {@code $26} 本身在 CHR 的 metatile 表里是空的，所以本类只维护
 * 「长到哪了」与「该写哪一格」，画面交给 {@code Renderer#drawVines}。
 */
public final class Vine {

    /** 藤根所在瓦片列。 */
    public final int column;

    /** 藤根的世界纵坐标（像素）= 出藤那块砖的顶边。 */
    public final int baseY;

    /** 已长高度（像素）。 */
    private int height;

    /** 本根藤的最高像素，来自 {@link Tuning#VINE_MAX_HEIGHTS}。 */
    public final int maxHeight;

    public Vine(int column, int baseY, int maxHeight) {
        this.column = column;
        this.baseY = baseY;
        this.maxHeight = maxHeight;
    }

    public int height() { return height; }

    /** 藤尖的世界纵坐标（像素）。 */
    public int topY() { return baseY - height; }

    /** 是否已经长满（长满后不再生长，但精灵照旧画）。 */
    public boolean grown() { return height >= maxHeight; }

    /**
     * 推进一帧生长，照 asm:6713-6722。
     *
     * @param frameCounter 原版 {@code FrameCounter}（本工程的 {@code World#frame()}）
     * @return 本帧是否长高了 1 像素
     */
    public boolean step(int frameCounter) {
        if (grown()) {
            return false;
        }
        // asm:6716-6719 FrameCounter 右移两次，看 d1 是否置位；不置位就这一帧不长。
        if ((frameCounter & 0x02) == 0) {
            return false;
        }
        height++;
        return true;
    }

    /**
     * 藤高到该值以后才写可攀瓦片（asm:6726 {@code cmp #$20 / bcc ExitVH}）。
     *
     * @return 该写可攀瓦片的那一「块缓冲行」（已扣掉状态栏），藤还没长够时返回 -1
     */
    public int climbableRow() {
        if (height < Tuning.VINE_CLIMBABLE_HEIGHT) {
            return -1;
        }
        // asm:6729-6731：区块坐标取「藤尖 + 16 像素」（BlockBuffer adders 索引 $1b
        // 的 X/Y 增量是 $04/$10；X 增量用不到，因为写入的永远是藤自己那一列）。
        int py = topY() + 0x10;
        return (py - Tuning.STATUS_BAR_HEIGHT) >> 4;
    }

    /** 人读坐标，给自测/日志用。 */
    @Override
    public String toString() {
        return "Vine(col=" + column + ", baseY=" + baseY + ", h=" + height + ")";
    }
}
