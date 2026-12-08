package model;

/**
 * 瓦片地图（02-architecture.md §4.6、04-detailed-design.md §3.3）。
 *
 * <p><b>原版只保留有限瓦片缓冲</b>（当前屏 + 邻接屏），不加载整关。
 * 缓冲大小必须与原版一致，否则缓冲外的敌人会被提前或延迟裁掉，
 * 滚动触发时机随之不同 → 敌人激活帧不同 → 行为分叉。
 *
 * <p>P0 阶段只建结构与裁切算法骨架，缓冲尺寸取 {@link Tuning#TILE_BUFFER_SCREENS}（待核准）。
 */
public final class TileMap {

    /** 碰撞属性四类（需求 L-03）。 */
    public enum Collision {
        /** 实心：六面都挡。 */
        SOLID,
        /** 可穿透：不挡。 */
        PASSABLE,
        /** 单向平台：只有从上往下落时挡，判定依据是上一帧脚底位置。 */
        ONEWAY,
        /** 可破坏（砖块等）。 */
        BREAKABLE
    }

    private final int[] tiles;
    private final Collision[] collision;
    private final int width;
    private final int height;

    public TileMap(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("瓦片尺寸必须为正：" + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.tiles = new int[width * height];
        this.collision = new Collision[width * height];
        java.util.Arrays.fill(this.collision, Collision.PASSABLE);
    }

    public int width() { return width; }

    public int height() { return height; }

    public int tileAt(int tx, int ty) {
        if (!inBounds(tx, ty)) return 0;
        return tiles[index(tx, ty)];
    }

    public Collision collisionAt(int tx, int ty) {
        if (!inBounds(tx, ty)) return Collision.PASSABLE;
        return collision[index(tx, ty)];
    }

    public void setTile(int tx, int ty, int tile, Collision col) {
        if (!inBounds(tx, ty)) return;
        int i = index(tx, ty);
        tiles[i] = tile;
        collision[i] = col;
    }

    /**
     * 用另一份同尺寸的瓦片地图整块覆盖本图。
     *
     * <p>用途是复刻原版「关卡重进时重新解析本区数据、重铺一遍瓦片」的效果
     * （asm:4531 {@code InitializeArea} 之后 ScreenRoutineTask 4 建关卡数据）。
     * 原版重进会把<b>顶碎的砖、顶过的问号块、吃掉的金币全部复原</b>；本作
     * {@link World#respawn()} 早先只把玩家摆回出生点、瓦片留着上一局的残状态，
     * 于是同一位置的地形与原版不同——实测 1-1 中段问号块已被顶成「已用块」
     * （实心），重进后跳顶上沿时本作 {@code vy} 被弹成 1、原版按可顶块置 0，
     * 跳跃顶点少停一帧，逐帧差分从该帧起一路分叉。
     */
    public void copyFrom(TileMap src) {
        if (src.width != width || src.height != height) {
            throw new IllegalArgumentException(
                    "瓦片地图尺寸不符：" + src.width + "x" + src.height
                            + " ≠ " + width + "x" + height);
        }
        System.arraycopy(src.tiles, 0, tiles, 0, tiles.length);
        System.arraycopy(src.collision, 0, collision, 0, collision.length);
    }

    private boolean inBounds(int tx, int ty) {
        return tx >= 0 && tx < width && ty >= 0 && ty < height;
    }

    private int index(int tx, int ty) {
        return ty * width + tx;
    }

    /**
     * 按摄像机左边界裁切出「当前可见缓冲」的瓦片索引。
     *
     * <p>P0 只实现坐标换算（不依赖任何未核准常量），
     * 实际的缓冲滚动与瓦片填装留给 P1（需要 {@link Tuning#TILE_BUFFER_SCREENS}）。
     */
    public int visibleTileStart(int cameraLeftPx) {
        Tuning.requireApproved();
        return Fixed.px(cameraLeftPx) / Tuning.TILE;
    }
}
