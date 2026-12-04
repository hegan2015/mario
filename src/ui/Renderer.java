package ui;

import java.awt.image.BufferedImage;

import model.Camera;
import model.Fixed;
import model.Level;
import model.Player;
import model.Tuning;
import model.World;

/**
 * 渲染管线（02-architecture.md §2 的 ui 层）。
 *
 * <p>职责边界严格：<b>只读 World，不写</b>。渲染层绝不能修改任何逻辑状态，
 * 否则同一输入序列在「开/关渲染」下会跑出不同轨迹，差分测试立即失效。
 *
 * <p>P0 阶段：版面骨架可画（背景、HUD 占位、玩家占位方块、瓦片占位），
 * 真实图块需 CHR 数据（待 ROM），因此 {@link ChrSheet} 用占位图案。
 * 这里刻意让「无图块也能画」——这样版面/HUD/滚动与图块解耦，可提前验证。
 */
public final class Renderer {

    /** 一屏的像素尺寸，唯一出处为 {@link Tuning}（需求 P-02：256×240）。 */
    public static final int SCREEN_W = Tuning.SCREEN_W;
    public static final int SCREEN_H = Tuning.SCREEN_H;

    private final ChrSheet chr;

    public Renderer(ChrSheet chr) {
        this.chr = chr;
    }

    /**
     * 把 World 的当前状态画成一帧图像。
     *
     * <p>纯函数式：不修改 world。返回新的 {@link BufferedImage} 便于无头自测。
     */
    public BufferedImage render(World world) {
        BufferedImage img = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_ARGB);
        drawBackground(img, world.level);
        drawTiles(img, world);
        drawPlayer(img, world.player);
        drawHud(img, world);
        return img;
    }

    private void drawBackground(BufferedImage img, Level level) {
        // 背景色由关卡类型决定（地上/地下/水下/城堡）。P0 用纯色占位。
        int sky = switch (level.background()) {
            case OVERWORLD -> 0xFF5C94FC;
            case UNDERGROUND -> 0xFF000000;
            case UNDERWATER -> 0xFF2038EC;
            case CASTLE -> 0xFF000000;
        };
        for (int y = 0; y < SCREEN_H; y++) {
            for (int x = 0; x < SCREEN_W; x++) {
                img.setRGB(x, y, sky);
            }
        }
    }

    private void drawTiles(BufferedImage img, World world) {
        // 只画屏幕范围内的瓦片；真实滚动偏移来自 camera.leftBound()
        // 注意：这里必须用 Tuning.TILE（逻辑瓦片 16px），不能用 ChrSheet.TILE_SIZE（CHR pattern 8px）
        Camera cam = world.camera;
        int leftPx = cam.leftBound();
        final int tile = Tuning.TILE;
        int cols = SCREEN_W / tile + 1;
        int rows = SCREEN_H / tile;

        for (int ty = 0; ty < rows; ty++) {
            for (int tx = 0; tx < cols; tx++) {
                int worldTileX = Fixed.px(leftPx) / tile + tx;
                int index = world.tileMap.tileAt(worldTileX, ty);
                if (index == 0) {
                    continue; // 0 表示空，跳过
                }
                int dx = tx * tile - (Fixed.px(leftPx) % tile);
                chr.drawTileAt(img, index, dx, ty * tile, tile);
            }
        }
    }

    private void drawPlayer(BufferedImage img, Player p) {
        // P0 用 12×16 占位方块代表玩家；真实精灵需 CHR 数据
        int px = Fixed.px(p.x);
        int py = Fixed.px(p.y);
        int w = 12;
        int h = 16;
        int color = switch (p.form) {
            case SMALL -> 0xFFE45C10;
            case BIG -> 0xFF00A800;
            case FIRE -> 0xFFF83800;
        };
        for (int y = py; y < py + h; y++) {
            for (int x = px; x < px + w; x++) {
                if (x < 0 || y < 0 || x >= SCREEN_W || y >= SCREEN_H) {
                    continue;
                }
                img.setRGB(x, y, color);
            }
        }
    }

    private void drawHud(BufferedImage img, World world) {
        // HUD 占位：顶部一条色带。真实 HUD 需字模（CHR 数据）。
        for (int x = 0; x < SCREEN_W; x++) {
            img.setRGB(x, 0, 0xFF000000);
            img.setRGB(x, 1, 0xFF000000);
        }
    }
}
