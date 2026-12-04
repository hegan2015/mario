package ui;

import java.awt.image.BufferedImage;

import model.Camera;
import model.Fixed;
import model.FloateyNum;
import model.Level;
import model.Player;
import model.PlayerSprite;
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

    /** 一个字形占的像素宽：原版 8×8 点阵，与状态栏一致。 */
    private static final int GLYPH_W = 8;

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
        drawPlayer(img, world);
        drawFloateyNums(img, world);
        drawHud(img, world);
        return img;
    }

    /**
     * 踩敌浮空数字，照 asm:1340-1357 {@code FloateyNumbersRoutine} 的绘制部分。
     *
     * <p>原版用 {@code FloateyNumTileData} 里的固定 tile 对，这里先用默认字体画字符——
     * 与状态栏同一条退路：字形来源换成 CHR 时，这行代码不用改。
     */
    private void drawFloateyNums(BufferedImage img, World world) {
        Font font = Hud.defaultFont();
        // leftBound() 已经是像素，不要再过 Fixed.px()——那是定点数转换，会再除 16。
        int left = world.camera.leftBound();
        for (FloateyNum f : world.floateyNums) {
            if (!f.visible()) {
                continue;
            }
            String s = f.text();
            int px = f.x - left;
            for (int i = 0; i < s.length(); i++) {
                font.draw(img, s.charAt(i), px + i * GLYPH_W, f.y, 0xFFFFFFFF);
            }
        }
    }

    /** 状态栏占用的高度（像素）。原版属性表以 32x32 为一块，故顶部 32px 整块换色。 */
    static final int STATUS_BAR_H = 32;

    private void drawBackground(BufferedImage img, Level level) {
        // 背景色照 asm:1427 BackgroundColors：
        //   水面 $22 / 地面 $22 / 地下 $0f / 城堡 $0f
        // 这是 $3F00 通用背景色，硬件会把它用于所有子调色板的颜色 0。
        int nesIndex = switch (level.background()) {
            case OVERWORLD -> 0x22;      // 地面关天空蓝 $22
            case UNDERWATER -> 0x22;     // 水下关同为 $22
            case UNDERGROUND -> 0x0f;    // 地下关纯黑 $0f
            case CASTLE -> 0x0f;         // 城堡关纯黑 $0f
        };
        int sky = NesPalette.argb(nesIndex);

        // 状态栏区域必须是黑底，不能沿用天空蓝。
        // 证据：asm:1643 `dc.b $23, $c0, $7f, $aa` 把 nametable 0 的属性表整片刷成
        // 调色板组 2；GroundPaletteData 的组 2（asm:2252）= $0f,$30,$21,$0f，
        // 其颜色 0 = $0f 黑。属性表以 32x32 像素为一块，所以顶部 32px 整块是黑的。
        // 之前整屏刷天空色，导致 HUD 白字直接叠在蓝天上，与原版不符。
        int bar = NesPalette.argb(0x0f);

        for (int y = 0; y < SCREEN_H; y++) {
            int c = y < STATUS_BAR_H ? bar : sky;
            for (int x = 0; x < SCREEN_W; x++) {
                img.setRGB(x, y, c);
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
                int worldTileX = leftPx / tile + tx;
                int mt = world.tileMap.tileAt(worldTileX, ty);
                if (mt == 0) {
                    continue; // $00 是空洞 metatile（asm:3909 附近），跳过
                }
                int dx = tx * tile - (leftPx % tile);
                // metatile 号 → 2×2 个 tile 号 + 调色板组，全部来自 asm（MetatileGraphics）
                chr.drawMetatile(img, mt, dx, ty * tile, tile);
            }
        }
    }

    private void drawPlayer(BufferedImage img, World world) {
        Player p = world.player;
        // asm:14437-14441：无敌计时未归零时隔帧不画，形成闪烁。
        if (p.injuryTimer != 0 && (world.frame() & 1) != 0) {
            return;
        }
        // 必须减去摄像机左边界：player.x 是世界坐标，不是屏幕坐标。
        // 漏掉这一项会让玩家永远钉在画面最左边（滚动后直接飘出屏幕）。
        int px = Fixed.px(p.x) - world.camera.leftBound();
        // 精灵占据固定 16×32 的框（4 行 × 2 列，每格 8×8），脚底对齐：
        // player.y 是脚底所在的屏幕 y（World 把玩家稳定停在地面表面上，1-1 实测 y=176，
        // 而地块第 11 行正好画在 y=176）。小 Mario 的上面两行是 $fc，自然留空，
        // 视觉上正好 16 高并贴地；按 y 往下画则会陷进地里半个身子。
        int py = Fixed.px(p.y) - SpriteArt.frameHeight();
        // 精灵配色取自关卡精灵子调色板，不是自创 RGB。asm:2257 起的地面关表里
        // 子调色板 4 为 {$0f,$16,$27,$18}：$16 红、$27 橙棕，正是小/大 Mario 的红帽红衫；
        // 子调色板 6 为 {$0f,$16,$30,$27}：红 + 白，是火焰 Mario 的白背带裤。
        // （子调色板 5 是 {$0f,$1a,$30,$27} 绿+白，属敌人，Mario 不能用它。）
        int spritePalette = switch (p.form) {
            case SMALL, BIG -> 4;
            case FIRE -> 6;
        };
        // 真查表：帧的组合关系由 model 的 PlayerGraphicsTable 决定（asm:14400-14431），
        // 渲染层只问「这个图块号长什么样」。gfxOffset 由 Player.resolveGraphics
        // 按 asm:14586-14688 逐帧算出，所以走路/跳跃/滑行/蹲下/爬杆会真的换帧。
        for (int row = 0; row < 4; row++) {
            int[] tiles = PlayerSprite.rowTiles(p.gfxOffset, row);
            for (int col = 0; col < 2; col++) {
                int tile = tiles[col];
                // $fc 是空位：原版 CHR 里该图块本身就是全透明（asm:15001-15037
                // 的 DrawOneSpriteRow 不做跳过判断），占位点阵必须显式跳过。
                if (PlayerSprite.isEmpty(tile)) {
                    continue;
                }
                int[] pat = SpriteArt.pattern(tile);
                if (pat == null) {
                    continue;                // 未登记的点阵：跳过而不是画黑块
                }
                int baseX = px + col * SpriteArt.TILE;
                int baseY = py + row * SpriteArt.TILE;
                for (int y = 0; y < SpriteArt.TILE; y++) {
                    int ty = baseY + y;
                    if (ty < 0 || ty >= SCREEN_H) {
                        continue;
                    }
                    for (int x = 0; x < SpriteArt.TILE; x++) {
                        int idx = pat[y * SpriteArt.TILE + x];
                        if (idx == 0) {
                            continue;        // 透明像素
                        }
                        int tx = baseX + x;
                        if (tx < 0 || tx >= SCREEN_W) {
                            continue;
                        }
                        img.setRGB(tx, ty, NesPalette.color(chr.paletteTable(), spritePalette, idx));
                    }
                }
            }
        }
    }

    private void drawHud(BufferedImage img, World world) {
        // 布局照 asm:1638 TopStatusBarLine / asm:2520 StatusBarData，见 {@link Hud}。
        Hud.draw(img, world);
    }
}
