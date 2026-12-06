package ui;

import java.awt.image.BufferedImage;

import model.Camera;
import model.BrickChunk;
import model.Enemy;
import model.Fireball;
import model.Firework;
import model.Fixed;
import model.FloateyNum;
import model.Goomba;
import model.Item;
import model.Koopa;
import model.Level;
import model.Paratroopa;
import model.Player;
import model.PlayerSprite;
import model.Podoboo;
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
        return render(world, -1);
    }

    /**
     * 带通关文案地画一帧。
     *
     * <p>纯函数式：不修改 world。
     *
     * @param victoryMsg 要显示的 VictoryMode 文案号（{@code $0c}-{@code $12}），
     *                   {@code -1} 表示当前不显示文案。文案内容见
     *                   {@link #VICTORY_LINES}，出处 asm:2307-2375。
     */
    public BufferedImage render(World world, int victoryMsg) {
        BufferedImage img = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_ARGB);
        drawBackground(img, world.level);
        drawTiles(img, world);
        // 敌人与道具画在瓦片之上、玩家之下：玩家踩在 Goomba 头上时应该被画在上面。
        // 原版的 OAM 优先级也是玩家（$00-$07）高于敌人（$0e 之后）。
        drawItems(img, world);
        drawBrickChunks(img, world);
        drawEnemies(img, world);
        drawFireballs(img, world);
        drawPlayer(img, world);
        // 过关烟花：原版是敌人缓冲里的独立对象（asm:10410 RunFireworks），
        // 这里画在最上层——爆炸 16×16 覆盖旗杆/城堡，盖住玩家也不影响观察。
        drawFireworks(img, world);
        drawFloateyNums(img, world);
        drawHud(img, world);
        drawVictoryMessage(img, victoryMsg);
        drawGameOver(img, world);
        return img;
    }

    /**
     * VictoryMode 的七条文案，照 asm:1193-1215 {@code ThankPlayer} 选出的 {@code $0c}-{@code $12}。
     *
     * <p>字符串是按 asm:2307-2375 的 tile 序列逐个解码得到的，不是意译：
     * tile {@code $0a} 起是 {@code 'A'}，{@code $24} 是空格，{@code $2b} 是 {@code '!'}。
     * {@code $0e} 在原版里分两行写到两个 name table 地址，这里同样拆成两行。
     */
    private static final java.util.Map<Integer, String[]> VICTORY_LINES = java.util.Map.of(
            0x0c, new String[] {"THANK YOU MARIO!"},
            0x0d, new String[] {"THANK YOU LUIGI!"},
            0x0e, new String[] {"BUT OUR PRINCESS IS IN", "ANOTHER CASTLE!"},
            0x0f, new String[] {"YOUR QUEST IS OVER."},
            0x10, new String[] {"WE PRESENT YOU A NEW QUEST."},
            0x11, new String[] {"PUSH BUTTON B"},
            0x12, new String[] {"TO SELECT A WORLD"});

    /** 文案第一行落在游戏区第几行（行号按 8px 字高计，从状态栏下沿起算）。 */
    private static final int VICTORY_TOP_ROW = 4;

    /**
     * 画通关文案。
     *
     * <p>用 {@link Hud#defaultFont()}，与状态栏同一条退路：字形来源换成 CHR 时这行不用改。
     * 字色取 NES 白，与 {@code Hud.INK} 相同（那边是 private，这里不复制常量语义，只复制值）。
     */
    private void drawVictoryMessage(BufferedImage img, int victoryMsg) {
        String[] lines = VICTORY_LINES.get(victoryMsg);
        if (lines == null) {
            return;
        }
        Font font = Hud.defaultFont();
        int cols = SCREEN_W / GLYPH_W;
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i];
            int col = Math.max(0, (cols - s.length()) / 2);
            int py = PLAYFIELD_TOP + (VICTORY_TOP_ROW + i) * GLYPH_W;
            for (int k = 0; k < s.length(); k++) {
                font.draw(img, s.charAt(k), (col + k) * GLYPH_W, py, 0xFFFFFFFF);
            }
        }
    }

    /**
     * Game Over 遮罩：asm:1660 {@code OnePlayerGameOver} 画的是 {@code "GAME OVER"}。
     *
     * <p>只在「命数扣成负数」时出现；{@link World#gameComplete}（打通 8 世界）那条路径
     * 由通关文案接管，不该盖成 Game Over。
     */
    private void drawGameOver(BufferedImage img, World world) {
        if (!world.gameOver || world.gameComplete) {
            return;
        }
        // 原版 GameOverMode 先关屏幕输出再打字幕（asm:2960 inc DisableScreenFlag）；
        // 这里用半透明黑压暗场景，保留一点背景，能看出「游戏停住了」而不是渲染坏了。
        java.awt.Graphics2D g = img.createGraphics();
        try {
            g.setColor(new java.awt.Color(0, 0, 0, 160));
            g.fillRect(0, PLAYFIELD_TOP, SCREEN_W, SCREEN_H - PLAYFIELD_TOP);
        } finally {
            g.dispose();
        }
        drawCenteredText(img, "GAME OVER", VICTORY_TOP_ROW + 3);
        drawCenteredText(img, "PRESS ENTER", VICTORY_TOP_ROW + 6);
    }

    /** 在游戏区第 {@code row} 行居中画一行字（列宽按 8px 固定字距算）。 */
    private void drawCenteredText(BufferedImage img, String s, int row) {
        Font font = Hud.defaultFont();
        int cols = SCREEN_W / GLYPH_W;
        int col = Math.max(0, (cols - s.length()) / 2);
        int py = PLAYFIELD_TOP + row * GLYPH_W;
        for (int k = 0; k < s.length(); k++) {
            font.draw(img, s.charAt(k), (col + k) * GLYPH_W, py, 0xFFFFFFFF);
        }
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

    /**
     * 游戏区（playfield）在屏幕上的起始 y，也就是「逻辑坐标 → 屏幕坐标」的平移量。
     *
     * <p><b>为什么必须加这个偏移</b>：{@link Tuning#STATUS_BAR_HEIGHT} 说明
     * TileMap 第 0 行对应世界 y=32（asm:13082-13085），玩家与敌人的 y 都在这个
     * 逻辑空间里（{@code Player.boxBottom() = y + 32} 正好等于地表世界的 y）。
     * 早先渲染层直接把「行号 × 16」当屏幕 y，整块画面因此被画高了 32px：
     * 1-1 的地面（第 11、12 行）落在屏幕 176..208，而屏幕 208..240 是一条空背景带。
     * 逻辑坐标本身就是屏幕坐标（状态栏只是不参与地块），所以这里补上偏移即可。
     */
    static final int PLAYFIELD_TOP = Tuning.STATUS_BAR_HEIGHT;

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
        // 垂直方向只剩屏幕下半部分（状态栏占顶部 PLAYFIELD_TOP）：208/16 = 13 行，
        // 正好等于 TileMap 的行数，不会再多扫出界。
        int rows = (SCREEN_H - PLAYFIELD_TOP) / tile;

        for (int ty = 0; ty < rows; ty++) {
            for (int tx = 0; tx < cols; tx++) {
                int worldTileX = leftPx / tile + tx;
                int mt = world.tileMap.tileAt(worldTileX, ty);
                if (mt == 0) {
                    continue; // $00 是空洞 metatile（asm:3909 附近），跳过
                }
                int dx = tx * tile - (leftPx % tile);
                int dy = PLAYFIELD_TOP + ty * tile;
                // 正在上弹的块整体上移，见 BlockBump 类注释
                dy += world.bumpOffsetPx(worldTileX, ty);
                // metatile 号 → 2×2 个 tile 号 + 调色板组，全部来自 asm（MetatileGraphics）
                chr.drawMetatile(img, mt, dx, dy, tile);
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
        // player.y 是 32 高判定盒的<b>顶边</b>（{@code boxBottom() = y + 32} 才是脚底，
        // 见 Player.java:986），而精灵帧本身就是 4 行 × 8 = 32 高，
        // 所以帧顶就画在 y 处：帧底 = y + 32 = 脚底 = 站立时的地表。
        // 小 Mario 的上面两行是 $fc 自然留空，视觉上正好 16 高并贴地。
        // 逻辑空间与屏幕空间一致，不需要再补 PLAYFIELD_TOP。
        int py = Fixed.px(p.y);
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

    /**
     * 画敌人，照原版 {@code SpriteObjects} 的第 1-N 个槽位。
     *
     * <p>坐标口径：{@code Enemy.y()} 是<b>碰撞盒顶边</b>（{@code Goomba} 的脚底是
     * {@code y + BOX_H}，见 Goomba.java:123），逻辑空间已含状态栏偏移，
     * 因此屏幕 y 直接就是 {@code y}，不再加减任何量。
     *
     * <p>动画帧：原版由 {@code AnimTimer0x09} 每 8 帧换一帧（asm:11456 附近），
     * 这里用 {@code frame() >> 3 & 1} 得到同频的两个相位。
     */
    private void drawEnemies(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        int phase = (world.frame() >> 3) & 1;
        for (Enemy e : world.enemies) {
            if (!e.alive()) {
                continue;                   // 已被踩死/被火球打掉
            }
            int ex = Fixed.px(e.x()) - left;
            int ey = Fixed.px(e.y());
            if (e instanceof Goomba g && g.flattened()) {
                // 踩扁的 Goomba 只有 8 高，贴在 16 高判定盒的底边
                blit(img, EnemyArt.goombaFlat(), EnemyArt.W, EnemyArt.GOOMBA_FLAT_H,
                        ex, ey + EnemyArt.GOOMBA_H - EnemyArt.GOOMBA_FLAT_H, EnemyArt.GOOMBA_PALETTE);
            } else if (e instanceof Koopa k && k.state() != Koopa.State.WALKING) {
                // 壳（静止或被踢滑行）只占 16 高，boxHeight() 已随状态缩到 SHELL_H，
                // 顶边跟着下移（Koopa.stomp 里 y8 += 站姿高 - SHELL_H），故仍画在 y 处。
                boolean buzzy = k.kind() == Koopa.Kind.BUZZY;
                blit(img, buzzy ? EnemyArt.buzzyShell() : EnemyArt.shell(),
                        EnemyArt.W, EnemyArt.SHELL_H, ex, ey,
                        buzzy ? EnemyArt.BUZZY_PALETTE : koopaPalette(k));
            } else if (e instanceof Koopa k) {
                // 三种龟按变体换点阵/调色板：绿红龟共用同一套 24 高龟点阵，
                // 只有 1 号位颜色不同；铁头是另一套 16 高点阵。
                boolean buzzy = k.kind() == Koopa.Kind.BUZZY;
                blit(img, buzzy ? EnemyArt.buzzy(phase) : EnemyArt.koopa(phase),
                        EnemyArt.W, buzzy ? EnemyArt.BUZZY_H : EnemyArt.KOOPA_H,
                        ex, ey, buzzy ? EnemyArt.BUZZY_PALETTE : koopaPalette(k));
            } else if (e instanceof Paratroopa p) {
                // 飞龟=带白翅的龟，盒子同为 16×24，用专用点阵（翅膀是它唯一的辨识特征）。
                blit(img, EnemyArt.paratroopa(phase), EnemyArt.W, EnemyArt.KOOPA_H, ex, ey,
                        p.kind() == Paratroopa.Kind.RED_FLY
                                ? EnemyArt.KOOPA_RED_PALETTE
                                : EnemyArt.KOOPA_PALETTE);
            } else if (e instanceof Podoboo p) {
                // 岩浆泡：同一张点阵，上升/下落靠上下翻转区分。
                // 原版在 Enemy_Y_Speed >= 0（即不再上升）时置 VerticalFlipFlag。
                blit(img, EnemyArt.podoboo(p.vy() >= 0), EnemyArt.W, EnemyArt.PODOBOO_H,
                        ex, ey, EnemyArt.PODOBOO_PALETTE);
            } else {
                blit(img, EnemyArt.goomba(phase), EnemyArt.W, EnemyArt.GOOMBA_H,
                        ex, ey, EnemyArt.GOOMBA_PALETTE);
            }
        }
    }

    /** 龟的精灵子调色板：红龟换红系，绿龟用绿系。 */
    private static int koopaPalette(Koopa k) {
        return k.kind() == Koopa.Kind.RED
                ? EnemyArt.KOOPA_RED_PALETTE
                : EnemyArt.KOOPA_PALETTE;
    }

    /**
     * 画过关烟花爆炸，时序照 asm:10410 {@code RunFireworks}。
     *
     * <p><b>点阵已不再与火球爆炸共用</b>：原版 {@code DrawExplosion_Fireworks} 与
     * {@code DrawExplosion_Fireball} 取同一套 {@code ExplosionTiles}（asm:14256），
     * 所以早先直接复用了 {@link FireballArt#explosion}。但那只有 16×16、有效图案
     * 占中间 12px，整屏看只是个小黄点。现改用 {@link FireworkArt} 的 32×32 专用点阵，
     * 属<b>有意偏离原版</b>（登记在 docs/06 §6）。时序、发数、计分仍照原版机制。
     *
     * <p>坐标口径：{@code Firework.x} 已是世界像素（旗杆世界坐标 − 0x30 + 表偏移），
     * 故横坐标减摄像机左界；{@code y} 是屏幕像素（原版 Enemy_Y_HighPos = 1），直接可用。
     * 点阵放大到 32×32 后要按 {@link FireworkArt#DRAW_OFFSET} 往左上回退，
     * 否则爆炸中心会比原来右下偏 8px。
     */
    private void drawFireworks(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (Firework fw : world.fireworks) {
            int sx = fw.x - left - FireworkArt.DRAW_OFFSET;
            int sy = fw.y - FireworkArt.DRAW_OFFSET;
            blit(img, FireworkArt.frame(fw.gfxIndex()),
                    FireworkArt.SIZE, FireworkArt.SIZE,
                    sx, sy, FireworkArt.PALETTE);
        }
    }

    /**
     * 画火球与爆炸，照原版 {@code DrawFireball} / {@code DrawExplosion_Fireball}
     * （asm:6348-6383、asm:14262-14290）。
     *
     * <p>坐标口径：{@code Fireball.x/y} 与玩家同一逻辑空间（世界像素），故屏幕横坐标
     * 要减摄像机左界。火球判定盒是 {@code [x+4, y+6] - [x+14, y+14]}，宽 10 高 8，
     * 8×8 的精灵居中放在盒里 → 左上角取 {@code (x+5, boxTop)}。
     *
     * <p>爆炸是 2×2 个 8×8 图块（16×16），原版以火球为中心外扩：
     * {@code DrawExplosion_Fireball} 画 Y 时先减 4 再逐片加（asm:14275-14281）。
     * 所以爆炸左上角 = 火球精灵左上角 - (4, 4)。
     */
    private void drawFireballs(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        int phase = (world.frame() >> 2) & 1;      // 火球两帧交替，约每 4 帧换一次
        for (Fireball fb : world.fireballs) {
            if (!fb.active()) {
                continue;
            }
            int sx = Fixed.px(fb.x) + 5 - left;
            int sy = fb.boxTop();
            if (fb.exploding()) {
                // 爆炸每 2 帧换一帧：asm:14264 用 (state>>1)&7 选帧，state 每帧 +1
                int frame = Math.min(fb.explodeTimer / 2, FireballArt.EXPLODE_FRAMES - 1);
                blit(img, FireballArt.explosion(frame),
                        FireballArt.EXPLODE_W, FireballArt.EXPLODE_W,
                        sx - 4, sy - 4, FireballArt.PALETTE);
            } else {
                blit(img, FireballArt.fireball(phase),
                        FireballArt.W, FireballArt.W,
                        sx, sy, FireballArt.PALETTE);
            }
        }
    }

    /**
     * 画道具（蘑菇/火之花/星星/1-up）。
     *
     * <p>{@code Item.x/y} 是<b>世界像素</b>且与 TileMap 同一逻辑空间
     * （行 11 的砖块顶 = 208），所以屏幕 y 直接取 {@code topPx()}。
     */
    /**
     * 某块被顶碎时飞出的 4 片碎砖。
     *
     * <p>碎砖在原版是独立的 block object 精灵（tile {@code $84}、调色板 3，
     * asm:14163 {@code DrawBrickChunks}），不在瓦片表里，所以单独画一遍。
     * 颜色沿用砖块的橙色，尺寸 8×8（一块砖的四分之一）。
     */
    private void drawBrickChunks(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (BrickChunk c : world.brickChunks) {
            int y = c.topPx();
            drawChunkPiece(img, c.leftPieceX() - left, y);
            drawChunkPiece(img, c.rightPieceX() - left, y);
        }
    }

    /** 画 8×8 的一片碎砖。 */
    private void drawChunkPiece(BufferedImage img, int sx, int sy) {
        for (int y = 0; y < 8; y++) {
            int ty = sy + y;
            if (ty < 0 || ty >= SCREEN_H) {
                continue;
            }
            for (int x = 0; x < 8; x++) {
                int tx = sx + x;
                if (tx < 0 || tx >= SCREEN_W) {
                    continue;
                }
                img.setRGB(tx, ty, BRICK_CHUNK_COLOR);
            }
        }
    }

    /** 碎砖颜色（砖块橙色）。 */
    private static final int BRICK_CHUNK_COLOR = 0xffc84c0c;

    private void drawItems(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (Item it : world.items) {
            if (it.dead) {
                continue;
            }
            int[] pat;
            int palette;
            switch (it.type) {
                case MUSHROOM -> {
                    pat = ItemArt.mushroom();
                    palette = ItemArt.PALETTE_MUSHROOM;
                }
                case FIRE_FLOWER -> {
                    pat = ItemArt.flower();
                    palette = ItemArt.PALETTE_FLOWER;
                }
                case STAR -> {
                    pat = ItemArt.star();
                    palette = ItemArt.PALETTE_STAR;
                }
                case ONE_UP -> {
                    pat = ItemArt.oneUp();
                    palette = ItemArt.PALETTE_ONE_UP;
                }
                default -> {
                    continue;
                }
            }
            blit(img, pat, ItemArt.SIZE, ItemArt.SIZE,
                    it.leftPx() - left, it.topPx(), palette);
        }
    }

    /**
     * 把一个 16×N 的点阵画到屏幕。
     *
     * <p>索引 0 是透明（NES 精灵颜色 0 就是透明），1/2/3 走子调色板。
     * 越界像素直接丢弃——敌人从屏幕右沿走进来时半只在画面外是常态。
     */
    private void blit(BufferedImage img, int[] pat, int w, int h,
                      int screenX, int screenY, int subPalette) {
        for (int y = 0; y < h; y++) {
            int ty = screenY + y;
            if (ty < 0 || ty >= SCREEN_H) {
                continue;
            }
            for (int x = 0; x < w; x++) {
                int idx = pat[y * w + x];
                if (idx == 0) {
                    continue;
                }
                int tx = screenX + x;
                if (tx < 0 || tx >= SCREEN_W) {
                    continue;
                }
                img.setRGB(tx, ty, NesPalette.color(chr.paletteTable(), subPalette, idx));
            }
        }
    }

    private void drawHud(BufferedImage img, World world) {
        // 布局照 asm:1638 TopStatusBarLine / asm:2520 StatusBarData，见 {@link Hud}。
        Hud.draw(img, world);
    }
}
