package ui;

import java.awt.image.BufferedImage;

import model.Camera;
import model.BrickChunk;
import model.CheepCheep;
import model.Bowser;
import model.BowserFlame;
import model.Blooper;
import model.BulletBill;
import model.Enemy;
import model.Fireball;
import model.Firebar;
import model.Firework;
import model.Fixed;
import model.FloateyNum;
import model.Goomba;
import model.Hammer;
import model.HammerBro;
import model.Item;
import model.Koopa;
import model.Lakitu;
import model.Level;
import model.Paratroopa;
import model.Player;
import model.PlayerSprite;
import model.Platform;
import model.Podoboo;
import model.Spiny;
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

    /** 状态栏字体缓存：只在有真实 CHR 时创建，避免每帧 new。 */
    private Font chrFont;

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
        // 关卡子调色板随背景变化：地面/地下/水面/城堡各自的 32 字节配色表不同，
        // 同一 tile 号在不同关里颜色不同（asm:2239-2287）。渲染前统一设一次。
        if (chr.isLoaded()) {
            chr.withPalette(paletteFor(world.level));
        }
        BufferedImage img = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_ARGB);
        drawBackground(img, world.level);
        drawTiles(img, world);
        // 横幅是 name table 里的背景 tile（asm:1669），所以画在瓦片之上、精灵之下。
        drawWarpZoneBanner(img, world);
        // 敌人与道具画在瓦片之上、玩家之下：玩家踩在 Goomba 头上时应该被画在上面。
        // 原版的 OAM 优先级也是玩家（$00-$07）高于敌人（$0e 之后）。
        drawItems(img, world);
        drawBrickChunks(img, world);
        drawEnemies(img, world);
        // 三角旗在玩家之下：玩家挂杆时是「抱着杆」，原版 OAM 里旗子槽（$05）排在
        // 玩家（$00-$07 之前的部分）之后，画在玩家前面就会被玩家盖住。
        drawPoleFlag(img, world);
        drawFireballs(img, world);
        drawHammers(img, world);
        drawBowserFlames(img, world);
        drawPlayer(img, world);
        // 过关烟花：原版是敌人缓冲里的独立对象（asm:10410 RunFireworks），
        // 这里画在最上层——爆炸 16×16 覆盖旗杆/城堡，盖住玩家也不影响观察。
        drawFireworks(img, world);
        // 星旗也来自敌人缓冲（asm:3748 FindEmptyEnemySlot），同样画在场景之上。
        drawStarFlag(img, world);
        drawFloateyNums(img, world);
        drawHud(img, world);
        drawVictoryMessage(img, victoryMsg);
        drawGameOver(img, world);
        return img;
    }

    /** 标题画面文字色：原版标题版面的属性字节是 {@code $55}（四象限全 palette 1），
     *  地面关调色板组 1 的字色即 NES 白，与状态栏同色。 */
    private static final int TITLE_INK = 0xFFFFFFFF;

    /**
     * 画标题画面的一帧。
     *
     * <p>只读入参，不碰任何逻辑状态，与 {@link #render(World)} 同一条约定。
     *
     * <p>层次按原版 ScreenRoutines 的执行顺序（asm:1366-1378）：
     * 先状态栏（{@code WriteTopStatusLine}/{@code WriteBottomStatusLine}，任务 2、3），
     * 再标题版面（{@code DrawTitleScreen}，任务 12），然后菜单图标
     * （{@code ClearBuffersDrawIcon}，任务 13），最后最高分（{@code WriteTopScore}，任务 14）。
     *
     * @param title           静态版面（见 {@link TitleScreen}）
     * @param numberOfPlayers 0 = 单人、1 = 双人；决定蘑菇图标画在第 18 行还是第 20 行
     * @param topScore        最高分，显示在第 23 行第 16 列起 6 位
     */
    public BufferedImage renderTitle(TitleScreen title, int numberOfPlayers, int topScore) {
        return renderTitle(title, numberOfPlayers, topScore, false);
    }

    /**
     * 同上，另外可选地画出「有存档可续」的提示。
     *
     * <p><b>为什么三参版本要原样保留</b>：{@code UiSelfTest} 里两条
     * 「标题帧与 ROM 版面逐像素相等」的断言（「标题帧就是 ROM 版面（逐像素相等）」
     * 与「回标题后画面回到 ROM 版面」，按文本检索——行号会随编辑漂移）拿
     * {@code renderTitle(...)} 的输出当基准图。若在三参版本里就画提示，基准与被测
     * 会同时改变、断言恒真——那就成了假绿。提示只能由显式传 {@code true} 的调用方触发。
     *
     * <p><b>文案为什么不用 {@code +}</b>：原版字模表里没有加号，
     * {@link GlyphTiles#tileOf} 对未收录字符走 default 分支返回 -1
     * （{@code GlyphTiles.java:78}，实测 {@code known('+') == false}），而
     * {@link Font#draw} 要 {@code if (t >= 0)} 才落笔（{@code Font.java:50}）——
     * 于是 {@code "A+START"} 会被画成 {@code "ASTART"}，两个词挤成一坨，
     * 比少一个符号更容易误读。故文案只用 A-Z、数字、空格与 {@code - !}。
     *
     * @param showContinueHint 有可续进度时才画；无存档时标题画面与原版版面完全一致
     */
    public BufferedImage renderTitle(TitleScreen title, int numberOfPlayers, int topScore,
                                     boolean showContinueHint) {
        int black = NesPalette.argb(0x0f);   // 标题画面整屏底色就是 $0f 黑
        BufferedImage img = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < SCREEN_H; y++) {
            for (int x = 0; x < SCREEN_W; x++) {
                img.setRGB(x, y, black);
            }
        }

        Font font = hudFont();
        // 标题画面的状态栏还没有局面可读：分数/金币/计时都是 0，关卡号 1-1。
        Hud.draw(img, font, 0, 0, "1-1", 0);

        for (int row = 0; row < TitleScreen.ROWS; row++) {
            for (int col = 0; col < TitleScreen.COLS; col++) {
                int tile = title.tileAt(col, row);
                if (tile == TitleScreen.BLANK) {
                    continue;               // $24 是空格，跳过省下整页的绘制
                }
                font.drawTile(img, tile, col * GLYPH_W, row * GLYPH_W, TITLE_INK);
            }
        }

        int iconRow = numberOfPlayers == 0 ? TitleScreen.ICON_ROW_1P : TitleScreen.ICON_ROW_2P;
        font.drawTile(img, TitleScreen.MUSHROOM_TILE,
                TitleScreen.ICON_COL * GLYPH_W, iconRow * GLYPH_W, TITLE_INK);

        Hud.digits(img, font, topScore, TitleScreen.TOP_SCORE_DIGITS,
                TitleScreen.TOP_SCORE_COL, TitleScreen.TOP_SCORE_ROW, true);

        if (showContinueHint) {
            // 本作自创 UI（原版标题画面没有这行字，A+Start 是无提示的秘技）。
            // 画在第 26 行：版面被 ROM 脚本占满到第 23 行，26 行是空闲带，
            // 且不压状态栏（底行 HUD 在第 26 行以下，见 TitleScreen 的版面注释）。
            // 取常量而非就地字面量：测试断言的字符串与这里渲染的必须是同一份，
            // 否则改了文案，「字形都收录」那条断言就在验一句没被画出来的话。
            String hint = TitleScreen.CONTINUE_HINT;
            int col = (TitleScreen.COLS - hint.length()) / 2;
            for (int i = 0; i < hint.length(); i++) {
                font.draw(img, hint.charAt(i), (col + i) * GLYPH_W,
                        TitleScreen.CONTINUE_HINT_ROW * GLYPH_W, TITLE_INK);
            }
        }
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
     * 字色取 NES 白，与 {@code Hud.INK} 相同（那边是 private，这里不复制常量语义，只复制值）。
     *
     * <p>字形走 {@link #hudFont()}（CHR 已加载时是 {@link ChrFont}），与状态栏同一个来源。
     * 早先这里写死 {@code Hud.defaultFont()}，结果接了 ROM 也还是手绘点阵——
     * 状态栏已是原版字形，过关文案却不是，一眼就能看出两套字。
     */
    private void drawVictoryMessage(BufferedImage img, int victoryMsg) {
        String[] lines = VICTORY_LINES.get(victoryMsg);
        if (lines == null) {
            return;
        }
        Font font = hudFont();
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

    /**
     * 在游戏区第 {@code row} 行居中画一行字（列宽按 8px 固定字距算）。
     *
     * <p>字形同 {@link #hudFont()}，GAME OVER / PRESS ENTER 也走原版字形。
     */
    private void drawCenteredText(BufferedImage img, String s, int row) {
        Font font = hudFont();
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
     * <p>原版用 {@code FloateyNumTileData} 里的固定 tile 对，这里按字符画，
     * 字形同 {@link #hudFont()}：{@link Font#draw} 会经 {@link GlyphTiles} 换成 tile 号，
     * 所以接上 CHR 后数字自动变成原版字形。
     */
    private void drawFloateyNums(BufferedImage img, World world) {
        Font font = hudFont();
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

    /**
     * 传输区横幅 {@code "WELCOME TO WARP ZONE!"} 的 tile 序列，逐字节抄 asm:1669-1672。
     *
     * <p>不走字符串，是因为这里要的是<b>原版 tile 号</b>而不是字符：
     * 接上 CHR 后 {@link ChrFont#drawTile} 直接从这里取模，中间多一层
     * {@link GlyphTiles} 只会多一个可能出错的地方。
     */
    private static final int[] WARP_ZONE_TEXT_TILES = {
        0x20, 0x0e, 0x15, 0x0c, 0x18, 0x16, 0x0e, 0x24,     // "WELCOME "
        0x1d, 0x18, 0x24,                                   // "TO "
        0x20, 0x0a, 0x1b, 0x19, 0x24,                       // "WARP "
        0x23, 0x18, 0x17, 0x0e, 0x2b,                       // "ZONE!"
    };

    /** 横幅文案落在 name table 的哪一行、哪一列：asm:1670 的 {@code $25, $84} = 行 12 列 4。 */
    private static final int WARP_ZONE_TEXT_ROW = 12;
    private static final int WARP_ZONE_TEXT_COL = 4;

    /** 三个世界号占位符的行列：asm:1673-1675 的 {@code $26,$25} / {@code $26,$2d} / {@code $26,$35}。 */
    private static final int WARP_ZONE_NUM_ROW = 17;
    private static final int[] WARP_ZONE_NUM_COLS = {5, 13, 21};

    /**
     * 画传输区横幅，照 asm:1669-1675 {@code WarpZoneWelcome} + asm:1760-1770
     * {@code PrintWarpZoneNumbers}。
     *
     * <p><b>为什么固定在屏幕坐标、不跟相机走</b>：原版是把这些 tile 写进 name table 的
     * 固定地址，而触发横幅的 {@code ScrollLockObject_Warp}（asm:3577-3578）同一帧就翻转
     * {@code ScrollLock} 把相机钉住——横幅出现之后相机再也不动，所以「name table 内的
     * 固定位置」和「屏幕上的固定位置」是同一件事。本工程的传输区列本就属于滚动锁列
     * （见 {@link Camera#lockedByData()}），结论相同，直接按屏幕坐标画即可。
     *
     * <p>行号直接用 name table 行：状态栏占顶部 32px = 4 行，与 {@link #PLAYFIELD_TOP}
     * 一致，故「name table 行 r」在屏幕上就是 {@code r * 8}。
     *
     * <p>三个世界号取的是 {@link World#warpZoneNumberTiles()} 给出的原始 tile 号，
     * 不是「世界号」——两者数值恰好相等（{@code $04} 既是数字 '4' 也是世界 4），
     * 见那边的注释。
     */
    private void drawWarpZoneBanner(BufferedImage img, World world) {
        int[] nums = world.warpZoneNumberTiles();
        if (nums == null) {
            return;
        }
        Font font = hudFont();
        int ty = WARP_ZONE_TEXT_ROW * GLYPH_W;
        for (int i = 0; i < WARP_ZONE_TEXT_TILES.length; i++) {
            font.drawTile(img, WARP_ZONE_TEXT_TILES[i],
                    (WARP_ZONE_TEXT_COL + i) * GLYPH_W, ty, 0xFFFFFFFF);
        }
        int ny = WARP_ZONE_NUM_ROW * GLYPH_W;
        for (int i = 0; i < nums.length; i++) {
            font.drawTile(img, nums[i], WARP_ZONE_NUM_COLS[i] * GLYPH_W, ny, 0xFFFFFFFF);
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
        //   ctrl 为 0 时按 AreaType 取（水面 $22 / 地面 $22 / 地下 $0f / 城堡 $0f）；
        //   ctrl 为 4-7 时改按 ctrl 取（$0f / $22 / $0f / $0f）。
        // 这是 $3F00 通用背景色，硬件会把它用于所有子调色板的颜色 0。
        int nesIndex = skyNesIndex(level);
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
        //
        // 翻转照 asm:15001-15022 DrawSpriteObject：$03（PlayerFacingDir）的 bit1
        // 决定翻转——不动就得交换左右两格并给两格都置 $40 镜像位。
        // PlayerFacingDir 是 1=右 / 2=左 / 3=左右同按，bit1 恰好只在朝左时为 1。
        boolean flip = (p.facingDir & 0b10) != 0;
        boolean killed = p.life == Player.Life.DYING;
        for (int row = 0; row < 4; row++) {
            int[] tiles = PlayerSprite.rowTiles(p.gfxOffset, row);
            // asm:14729-14757 ChkForPlayerAttrib：这些行左右两格是同一个 tile，
            // 必须「左格不翻、右格镜像」，且该规则覆盖上面的朝向翻转。
            boolean forceMirror = PlayerSprite.forceRightMirrorRow(p.gfxOffset, killed, row);
            for (int col = 0; col < 2; col++) {
                int tile;
                boolean hflip;
                if (forceMirror) {
                    tile = tiles[col];
                    hflip = col == 1;                 // 左不翻、右镜像
                } else {
                    // DrawSpriteObject 翻转时把 $00/$01 交换位置，两格都镜像
                    tile = flip ? tiles[1 - col] : tiles[col];
                    hflip = flip;
                }
                // $fc 是空位：原版 CHR 里该图块本身就是全透明（asm:15001-15037
                // 的 DrawOneSpriteRow 不做跳过判断），占位点阵必须显式跳过。
                if (PlayerSprite.isEmpty(tile)) {
                    continue;
                }
                int baseX = px + col * SpriteArt.TILE;
                int baseY = py + row * SpriteArt.TILE;
                // 有真实 CHR 时按原版图块号取 PT0 的真实像素；否则回退到手绘占位。
                // 两者共用同一套图块号（PlayerGraphicsTable），换过去不会错帧。
                if (chr.drawSpriteTile(img, tile, baseX, baseY, spritePalette, hflip)) {
                    continue;
                }
                int[] pat = SpriteArt.pattern(tile);
                if (pat == null) {
                    continue;                // 未登记的点阵：跳过而不是画黑块
                }
                for (int y = 0; y < SpriteArt.TILE; y++) {
                    int ty = baseY + y;
                    if (ty < 0 || ty >= SCREEN_H) {
                        continue;
                    }
                    for (int x = 0; x < SpriteArt.TILE; x++) {
                        int sx = hflip ? SpriteArt.TILE - 1 - x : x;
                        int idx = pat[y * SpriteArt.TILE + sx];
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
            // 火焰棒：枢轴不是精灵位置，要逐颗画旋转中的火球（asm:9702 ProcFirebar）。
            // 必须独立分支：它的 box 是 0×0，drawEnemyChr 会在枢轴上画出一颗孤立精灵。
            if (e instanceof Firebar fb) {
                drawFirebar(img, fb, world.frame(), left);
                continue;
            }
            // 大型升降平台：asm:13333 DrawLargePlatform 横排 6 个 girder 精灵（tile $5b，
            // palette $02）。它不在 EnemyGraphicsTable 里，走不到 drawEnemyChr。
            if (e instanceof Platform p) {
                drawLargePlatform(img, p, ex, ey);
                continue;
            }
            // 真 CHR 优先：按原版 EnemyGraphicsTable 画 3 行 × 2 列精灵。
            // 占位表（无点阵）时返回 false，落回下面的 EnemyArt 手绘。
            if (drawEnemyChr(img, e, phase, ex, ey)) {
                continue;
            }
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
            } else if (e instanceof Bowser) {
                // 库巴：asm 的 EnemyGfxTableOffsets（asm:13597）只有 27 项（索引 $00-$1a），
                // 库巴号 $2d 越界——原版由 EnemyGfxHandler 的库巴专用分支绘制
                // （asm:13708 CheckBowserFront，按 BowserGfxFlag 分 front/rear，asm:13715-13718），
                // 本作尚未接这套分支，drawEnemyChr 返回 false，这里画 32×24 占位点阵。
                blit(img, EnemyArt.bowser(), EnemyArt.BOWSER_W, EnemyArt.BOWSER_H,
                        ex, ey, EnemyArt.BOWSER_PALETTE);
            } else if (e instanceof Blooper) {
                // 乌贼：asm 里偏移可查（EnemyGfxTableOffsets 索引 $07 = $3c，asm:13598；
                // 对应 EnemyGraphicsTable 的 bloober 两帧，asm:13563-13564），但本作
                // 尚未接线，故仍画 16×16 占位点阵。
                blit(img, EnemyArt.blooper(), EnemyArt.W, 16, ex, ey,
                        EnemyArt.BLOOPER_PALETTE);
            } else if (e instanceof HammerBro) {
                // 锤子兄弟：走真实 CHR（$a8 起的 4 帧）；无 CHR 时画 16×24 占位点阵。
                blit(img, EnemyArt.hammerBro(), EnemyArt.W, EnemyArt.HAMMER_BRO_H,
                        ex, ey, EnemyArt.HAMMER_BRO_PALETTE);
            } else if (e instanceof Lakitu) {
                // 云龟：走真实 CHR（$90/$96 两帧）。
                blit(img, EnemyArt.lakitu(), EnemyArt.W, 16, ex, ey,
                        EnemyArt.LAKITU_PALETTE);
            } else if (e instanceof Spiny) {
                // 刺猬：走真实 CHR（$24/$2a 两帧）。
                blit(img, EnemyArt.spiny(), EnemyArt.W, 16, ex, ey,
                        EnemyArt.SPINY_PALETTE);
            } else if (e instanceof CheepCheep c) {
                // 青鱼：与真 CHR 同为 16x16 两帧，鱼身压在点阵下半部（对应 $48 首行空块）。
                blit(img, EnemyArt.cheepCheep(phase), EnemyArt.W, 16, ex, ey,
                        enemyPalette(c));
            } else {
                blit(img, EnemyArt.goomba(phase), EnemyArt.W, EnemyArt.GOOMBA_H,
                        ex, ey, EnemyArt.GOOMBA_PALETTE);
            }
        }
    }

    /**
     * 用真实 CHR 画一只敌人，点阵组织照原版 {@code EnemyGraphicsTable}（asm:13552）：
     * 每帧 6 个图块，按 2 列 × 3 行排布；本方法负责选帧、对齐与翻转。
     *
     * <p><b>纵向对齐</b>：原版精灵固定画 3 行共 24px，而敌人判定盒只有 16 或 24 高。
     * 精灵底边贴判定盒底边，所以精灵顶 = 盒底 - 24：
     * Goomba/壳/岩浆泡（盒高 16）比盒顶高 8px，Koopa/飞龟（盒高 24）正好贴盒顶。
     *
     * <p><b>翻转</b>：水平翻转取 {@code vx()<0}（原版 {@code Enemy_MovingDir}）；
     * 垂直翻转只给岩浆泡用，照原版在 {@code vy>=0}（不再上升）时置 {@code VerticalFlipFlag}。
     *
     * @return true 表示已用 CHR 画好；false 表示占位表或无对应帧，调用方应回退 {@link EnemyArt}
     */
    /**
     * 画大型升降平台，照 asm:13333 {@code DrawLargePlatform}。
     *
     * <p>原版把 {@code Enemy_X_Position} 交给 {@code SixSpriteStacker} 横排 6 个精灵，
     * 六格同 tile {@code $5b}（girder 长条）、属性 {@code $02}（子调色板 2）。
     * castle 关或二次困难模式只保留前 4 格（asm:13344-13350 把后两个的 Y 设成
     * {@code $f8} 移出画面）——这里按 {@code AreaType == 3} 与困难模式门控。
     *
     * <p>平台的 {@code x()} 已是精灵左缘（构造时含 {@code PosPlatform} 的 12px 抬位），
     * 因此第 n 格画在 {@code ex + n*8}。
     */
    private void drawLargePlatform(BufferedImage img, Platform p, int ex, int ey) {
        if (chr.isLoaded()) {
            for (int n = 0; n < 6; n++) {
                blitSprite(img, 0x5b, ex + n * 8, ey, 2, false, false);
            }
            return;
        }
        // 无 CHR 点阵时兜底：画一条 6 格长条的实心带，避免「平台存在但看不见」。
        int color = NesPalette.color(NesPalette.UNDERGROUND, 2, 1);
        for (int y = 0; y < 8; y++) {
            int ty = ey + y;
            if (ty < 0 || ty >= SCREEN_H) {
                continue;
            }
            for (int x = 0; x < 48; x++) {
                int tx = ex + x;
                if (tx < 0 || tx >= SCREEN_W) {
                    continue;
                }
                img.setRGB(tx, ty, color);
            }
        }
    }

    private boolean drawEnemyChr(BufferedImage img, Enemy e, int phase, int ex, int ey) {
        if (!chr.isLoaded()) {
            return false;
        }
        int off = enemyOffset(e, phase);
        if (off < 0) {
            return false;
        }
        boolean hflip = e.vx() < 0;
        boolean vflip = e instanceof Podoboo p && p.vy() >= 0;
        int pal = enemyPalette(e);
        // 青鱼与子弹比尔的判定盒 {@code $09 = (3,14)-(13,20)} 不贴盒顶，精灵顶就是盒顶：
        // 点阵第 1 行是空块，本体落在 y+8..y+24，正好把 y+14..y+20 的盒子包在里面。
        // 其余敌人按「精灵底边贴盒底」反推盒顶。
        int top = (e instanceof CheepCheep || e instanceof BulletBill)
                ? ey : ey + e.boxHeight() - 24;
        for (int row = 0; row < 3; row++) {
            int srcRow = vflip ? 2 - row : row;
            for (int col = 0; col < 2; col++) {
                int srcCol = hflip ? 1 - col : col;
                int tile = EnemyGfx.tileAt(off, srcRow * 2 + srcCol);
                blitSprite(img, tile, ex + col * 8, top + row * 8, pal, hflip, vflip);
            }
        }
        return true;
    }

    /**
     * 敌人 -> EnemyGraphicsTable 偏移；不覆盖的类型返回 -1。
     *
     * <p>包内可见是为了让 {@link UiSelfTest} 直接断言「对象 → 帧偏移」的映射本身：
     * 合成 CHR 里每块图块长得一样，黑盒渲染分不出「偏移接错了」与「根本没接」，
     * 早先云龟/刺猬/锤子兄弟就是因为这里缺分支而被静默画成 Goomba。
     */
    static int enemyOffset(Enemy e, int phase) {
        if (e instanceof CheepCheep) {
            // 灰/红/飞鱼共用 $48 起的两帧（asm:13599-13600 的 $0a/$0b/$14 三项）
            return EnemyGfx.CHEEP_F1 + phase * 6;
        }
        if (e instanceof BulletBill) {
            // asm:13598 第 $08 项 = $ea，单帧无动画（phase 不参与）
            return EnemyGfx.BULLET_BILL;
        }
        if (e instanceof Goomba g) {
            return g.flattened() ? EnemyGfx.GOOMBA_FLAT : EnemyGfx.GOOMBA;
        }
        if (e instanceof Koopa k) {
            boolean buzzy = k.kind() == Koopa.Kind.BUZZY;
            if (k.state() != Koopa.State.WALKING) {
                return (buzzy ? EnemyGfx.BUZZY_SHELL_UP_F1 : EnemyGfx.SHELL_UP_F1) + phase * 6;
            }
            return (buzzy ? EnemyGfx.BUZZY_F1 : EnemyGfx.KOOPA_F1) + phase * 6;
        }
        if (e instanceof Paratroopa) {
            return EnemyGfx.PARA_F1 + phase * 6;
        }
        if (e instanceof Podoboo) {
            return EnemyGfx.PODOBOO;
        }
        // 刺猬 / 云龟 / 锤子兄弟：三者都有真实帧偏移（asm:13552 的 $24/$90/$a8），
        // 早先漏接导致真 CHR 模式下它们全被画成 Goomba（$54）。
        if (e instanceof Spiny) {
            return EnemyGfx.SPINY_F1 + phase * 6;
        }
        if (e instanceof Lakitu) {
            return EnemyGfx.LAKITU_F1 + phase * 6;
        }
        if (e instanceof HammerBro) {
            return EnemyGfx.HAMMER_BRO_F1 + phase * 6;
        }
        return -1;
    }

    /**
     * 敌人精灵子调色板，沿用 {@link EnemyArt} 已按 asm EnemyAttributeData 定好的组号。
     *
     * <p>包内可见供 {@link UiSelfTest} 断言映射——它默认返回 Goomba 的组号，
     * 漏写分支不会报错，只会静默换个配色（云龟曾因此用上 Goomba 的红系）。
     */
    static int enemyPalette(Enemy e) {
        if (e instanceof Goomba) {
            return EnemyArt.GOOMBA_PALETTE;
        }
        if (e instanceof Koopa k) {
            if (k.kind() == Koopa.Kind.BUZZY) {
                return EnemyArt.BUZZY_PALETTE;
            }
            return koopaPalette(k);
        }
        if (e instanceof Paratroopa p) {
            return p.kind() == Paratroopa.Kind.RED_FLY
                    ? EnemyArt.KOOPA_RED_PALETTE : EnemyArt.KOOPA_PALETTE;
        }
        if (e instanceof Podoboo) {
            return EnemyArt.PODOBOO_PALETTE;
        }
        // 下面三项按 asm:13603 EnemyAttributeData 取：Lakitu($11)=$01、Spiny($12)=$02、
        // HammerBro($05)=$01。子调色板 = 4 + 属性值。
        if (e instanceof Lakitu) {
            return EnemyArt.LAKITU_PALETTE;
        }
        if (e instanceof Spiny) {
            return EnemyArt.SPINY_PALETTE;
        }
        if (e instanceof HammerBro) {
            return EnemyArt.HAMMER_BRO_PALETTE;
        }
        // 青鱼按 asm:13605-13606 EnemyAttributeData 取：$0a=01（灰）、$0b=02（红）、
        // $14=02（飞鱼，与红鱼同色）。子调色板 = 4 + 属性值。
        if (e instanceof CheepCheep c) {
            return c.kind() == CheepCheep.Kind.GREY
                    ? EnemyArt.CHEEP_PALETTE : EnemyArt.CHEEP_RED_PALETTE;
        }
        // 子弹比尔：asm:13603 EnemyAttributeData[$08] = $03 → 子调色板 7。
        if (e instanceof BulletBill) {
            return EnemyArt.BULLET_PALETTE;
        }
        return EnemyArt.GOOMBA_PALETTE;
    }

    /** 画一个 8x8 精灵图块，带水平/垂直镜像；颜色 0 跳过，让底色透出。 */
    private void blitSprite(BufferedImage img, int tile, int dx, int dy,
                            int subPalette, boolean hflip, boolean vflip) {
        int[] px = chr.spriteIndices(tile);
        if (px == null) {
            return;
        }
        for (int y = 0; y < 8; y++) {
            int ty = dy + y;
            if (ty < 0 || ty >= img.getHeight()) {
                continue;
            }
            int sy = vflip ? 7 - y : y;
            for (int x = 0; x < 8; x++) {
                int tx = dx + x;
                if (tx < 0 || tx >= img.getWidth()) {
                    continue;
                }
                int sx = hflip ? 7 - x : x;
                int idx = px[sy * 8 + sx];
                if (idx == 0) {
                    continue;
                }
                img.setRGB(tx, ty, NesPalette.color(chr.paletteTable(), subPalette, idx));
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
     * <p><b>与火球爆炸共用同一套图块</b>：原版 {@code DrawExplosion_Fireworks}
     * （asm:14268）和 {@code DrawExplosion_Fireball}（asm:14259）取同一张
     * {@code ExplosionTiles = $68,$67,$66}（asm:14256），而且都是用
     * {@code DumpFourSpr} 把<b>同一个</b> tile 填进 4 个精灵槽、靠属性翻转拼成 16×16。
     * 所以这里直接复用 {@link #drawExplosionChr}，与 {@link #drawFireballs} 同一条路径。
     *
     * <p>早先为「看得明显」改成 32×32 手绘点阵（{@code FireworkArt}），属有意偏离原版；
     * 现已按用户要求改回原版尺寸与像素，那套大点阵不再使用。
     *
     * <p>坐标口径：{@code Firework.x/y} 指 16×16 爆炸区的<b>左上角</b>
     * （{@code x} 是世界像素、要减摄像机左界；{@code y} 已是屏幕像素，原版
     * {@code Enemy_Y_HighPos}=1）。{@link #drawExplosionChr} 收的是「精灵左上角」并
     * 自己往左上扩 4px，故传入时 +4 抵消，最终正好落回 {@code (x, y)}。
     */
    private void drawFireworks(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (Firework fw : world.fireworks) {
            int sx = fw.x - left;
            int sy = fw.y;
            if (drawExplosionChr(img, fw.gfxIndex(), sx + 4, sy + 4)) {
                continue;
            }
            // 占位 CHR 无点阵：退回手绘爆炸图，与真 CHR 同为 16×16 且左上角对齐
            blit(img, FireballArt.explosion(fw.gfxIndex()),
                    FireballArt.EXPLODE_W, FireballArt.EXPLODE_W,
                    sx, sy, FireballGfx.PALETTE);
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
    /** 画锤子兄弟投出的锤子（抛物线投射物）。 */
    private void drawHammers(BufferedImage img, World world) {
        for (Hammer h : world.hammers) {
            if (!h.alive()) {
                continue;
            }
            int sx = Fixed.px(h.x()) - world.camera.leftBound();
            if (sx < -EnemyArt.HAMMER_W || sx > 256) {
                continue;
            }
            int sy = Fixed.px(h.y());
            blit(img, EnemyArt.hammer(), EnemyArt.HAMMER_W, EnemyArt.HAMMER_W,
                    sx, sy, EnemyArt.HAMMER_PALETTE);
        }
    }

    /**
     * 画库巴火（{@code $15}）。
     *
     * <p>同样没有可核对的 CHR 偏移，走 {@link EnemyArt#flame()} 占位点阵。
     * 位置取判定盒左上角，盒 8×8 与点阵同尺寸，直接对齐。
     */
    private void drawBowserFlames(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (BowserFlame f : world.bowserFlames) {
            int fx = Fixed.px(f.x()) - left;
            int fy = Fixed.px(f.y());
            blit(img, EnemyArt.flame(), EnemyArt.FLAME_W, EnemyArt.FLAME_W,
                    fx, fy, EnemyArt.FLAME_PALETTE);
        }
    }

    private void drawFireballs(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        int frame = world.frame();
        int phase = (frame >> 2) & 1;                   // asm:14239-14243：$64/$65 每 4 帧换
        boolean flip = FireballGfx.bothFlipped(frame);   // asm:14247-14251：每 8 帧翻 180°
        for (Fireball fb : world.fireballs) {
            if (!fb.active()) {
                continue;
            }
            int sx = Fixed.px(fb.x) + 5 - left;
            int sy = fb.boxTop();
            if (fb.exploding()) {
                // 爆炸每 2 帧换一帧：asm:14261-14266 用 (state>>1)&7 选帧，state 每帧 +1
                int f = Math.min(fb.explodeTimer / 2, FireballGfx.explosionFrameCount() - 1);
                if (drawExplosionChr(img, f, sx, sy)) {
                    continue;
                }
                blit(img, FireballArt.explosion(f),
                        FireballArt.EXPLODE_W, FireballArt.EXPLODE_W,
                        sx - 4, sy - 4, FireballGfx.PALETTE);
            } else {
                if (drawFireballChr(img, phase, flip, sx, sy)) {
                    continue;
                }
                blit(img, FireballArt.fireball(phase),
                        FireballArt.W, FireballArt.W,
                        sx, sy, FireballGfx.PALETTE);
            }
        }
    }

    /**
     * 用真实 CHR 画火球：单个 8×8，图块与翻转照 asm:14237-14252。
     *
     * <p>{@code flip} 是<b>横竖同时翻</b>（属性 {@code $02} / {@code $c2} 交替），
     * 即整块转 180°，不是单方向镜像——只翻一边画出来会和原版的滚动方向不一致。
     *
     * @return true 表示画了真实 CHR；false 表示占位 CHR 无点阵，调用方回退手绘
     */
    private boolean drawFireballChr(BufferedImage img, int phase, boolean flip, int x, int y) {
        return drawSpriteOrNull(img, FireballGfx.fireballTile(phase), x, y,
                FireballGfx.PALETTE, flip, flip);
    }

    /**
     * 画火焰棒：每一段都是一颗 8×8 火球精灵，绕枢轴匀速旋转。
     *
     * <p>帧规则照 asm:14237-14252 {@code DrawFirebar}：图块号取 {@code (frame>>2)&1}
     * 在 {@code $64/$65} 间每 4 帧切换；再右移两位（即 frame 的 bit4）置位时属性加
     * {@code %11000000}，横竖同翻 = 180°。
     *
     * <p>注意它比玩家火球多移两位（见 {@link #drawFireballs} 的 {@code >>3}），
     * 所以翻面周期是 16 帧而非 8 帧——照抄玩家火球会让火焰棒翻得快一倍。
     */
    private void drawFirebar(BufferedImage img, Firebar fb, int frame, int left) {
        int phase = (frame >> 2) & 1;
        boolean flip = ((frame >> 4) & 1) != 0;
        for (int i = 0; i < fb.ballCount(); i++) {
            int x = fb.ballPixelX(i) - left;
            int y = fb.ballPixelY(i);
            if (drawSpriteOrNull(img, FireballGfx.fireballTile(phase), x, y,
                    FireballGfx.PALETTE, flip, flip)) {
                continue;
            }
            blit(img, FireballArt.fireball(phase), FireballArt.W, FireballArt.W,
                    x, y, FireballGfx.PALETTE);
        }
    }

    /**
     * 用真实 CHR 画火球爆炸：<b>同一个 tile</b> 平铺成 2×2，靠翻转拼成 16×16。
     *
     * <p>照 asm:14268-14300 {@code DrawExplosion_Fireworks} 的四个槽位：
     * 左上不翻、右下双翻、左下竖翻、右上横翻。这不是「四张不同的图」，
     * 当成 2×2 独立图块画会让四个角各长各的。
     *
     * @param x 火球精灵左上角（爆炸以它为中心向四周各扩 4 像素）
     * @return true 表示画了真实 CHR；false 表示占位 CHR 无点阵，调用方回退手绘
     */
    private boolean drawExplosionChr(BufferedImage img, int frame, int x, int y) {
        int tile = FireballGfx.explosionTile(frame);
        if (chr.spriteIndices(tile) == null) {
            return false;                            // 先探一次，避免只画出四分之一
        }
        int pal = FireballGfx.PALETTE;
        blitSprite(img, tile, x - 4, y - 4, pal, false, false);
        blitSprite(img, tile, x - 4, y + 4, pal, false, true);
        blitSprite(img, tile, x + 4, y - 4, pal, true, false);
        blitSprite(img, tile, x + 4, y + 4, pal, true, true);
        return true;
    }

    /**
     * 画一个 8×8 精灵图块；占位 CHR（无点阵）时返回 false 让调用方回退手绘。
     *
     * <p>{@link #blitSprite} 本身是 void 且遇缺图静默跳过，调用方无从判断，
     * 所以这里先探一次点阵再画。
     */
    private boolean drawSpriteOrNull(BufferedImage img, int tile, int x, int y,
                                     int subPalette, boolean hflip, boolean vflip) {
        if (chr.spriteIndices(tile) == null) {
            return false;
        }
        blitSprite(img, tile, x, y, subPalette, hflip, vflip);
        return true;
    }

    /**
     * 某块被顶碎时飞出的 4 片碎砖。
     *
     * <p>碎砖在原版是独立的 block object 精灵（tile {@code $84}、palette 位 {@code $03}，
     * asm:14163 {@code DrawBrickChunks}），不在瓦片表里，所以单独画一遍。
     * 一个 {@link BrickChunk} 画左右两份（镜像摆放，见该类注释），4 个精灵共用
     * 同一份翻转属性——asm 也是 {@code DumpFourSpr} 把同一个属性字节灌进 4 个槽。
     *
     * <p>翻转节拍来自 {@code FrameCounter}（asm:14176-14182），所以这里读
     * {@link World#frame()} 而<b>不能</b>自己计数：渲染必须无状态，否则同一世界
     * 渲染两次会出现不同画面。
     */
    private void drawBrickChunks(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        boolean hflip = BrickChunkGfx.flipH(world.frame());
        boolean vflip = BrickChunkGfx.flipV(world.frame());
        for (BrickChunk c : world.brickChunks) {
            int y = c.topPx();
            drawChunkPiece(img, c.leftPieceX() - left, y, hflip, vflip);
            drawChunkPiece(img, c.rightPieceX() - left, y, hflip, vflip);
        }
    }

    /**
     * 画 8×8 的一片碎砖。
     *
     * <p>有真实 CHR 时走 sprite tile {@link BrickChunkGfx#TILE}（斜向锯齿的碎砖角）；
     * 无 CHR（{@link ChrSheet#placeholder}）时退回橙色实心块——那只是占位表现，
     * 不是为了「像原版」。
     */
    private void drawChunkPiece(BufferedImage img, int sx, int sy,
                                boolean hflip, boolean vflip) {
        if (drawSpriteOrNull(img, BrickChunkGfx.TILE, sx, sy,
                BrickChunkGfx.PALETTE, hflip, vflip)) {
            return;
        }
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

    /**
     * 画道具（蘑菇/火之花/星星/1-up）。
     *
     * <p>{@code Item.x/y} 是<b>世界像素</b>且与 TileMap 同一逻辑空间
     * （行 11 的砖块顶 = 208），所以屏幕 y 直接取 {@code topPx()}。
     */
    private void drawItems(BufferedImage img, World world) {
        int left = world.camera.leftBound();
        for (Item it : world.items) {
            if (it.dead) {
                continue;
            }
            int[] pat;
            int palette;
            int gfxOffset;
            switch (it.type) {
                case MUSHROOM -> {
                    pat = ItemArt.mushroom();
                    palette = ItemArt.PALETTE_MUSHROOM;
                    gfxOffset = PowerUpGfx.MUSHROOM;
                }
                case FIRE_FLOWER -> {
                    pat = ItemArt.flower();
                    palette = ItemArt.PALETTE_FLOWER;
                    gfxOffset = PowerUpGfx.FLOWER;
                }
                case STAR -> {
                    pat = ItemArt.star();
                    palette = ItemArt.PALETTE_STAR;
                    gfxOffset = PowerUpGfx.STAR;
                }
                case ONE_UP -> {
                    pat = ItemArt.oneUp();
                    palette = ItemArt.PALETTE_ONE_UP;
                    gfxOffset = PowerUpGfx.ONE_UP;
                }
                default -> {
                    continue;
                }
            }
            int x = it.leftPx() - left;
            // 精灵顶与判定盒顶同高。原版 asm:13486-13489 DrawPowerUp 的 sprite Y 是
            // Enemy_Rel_YPos + 8，那是因为原版判定盒（Enemy_BoundBoxCtrl = $03 →
            // BoundBoxCtrlData[3] 的 y 偏移 $09、高 $15）比精灵更低更长；本项目把判定盒
            // 简化成 16×16，且落地时按「盒底贴块顶」夹停（Item.stepWalking），
            // 再照抄 +8 会让蘑菇/星星半埋进块里。
            int y = it.topPx();
            if (!drawItemChr(img, gfxOffset, x, y, palette)) {
                blit(img, pat, ItemArt.SIZE, ItemArt.SIZE,
                        it.leftPx() - left, it.topPx(), palette);
            }
        }
    }

    /**
     * 用真实 CHR 画一件道具：2 行 × 2 列 8×8 精灵。
     *
     * <p>图块号与编排来自 {@link PowerUpGfx}（逐字节照抄 asm:13476 PowerUpGfxTable）。
     * 火焰花和星星的<b>右列是同一图块的水平镜像</b>（asm:13531 FlipPUpRightSide 给
     * 右上/右下两格置 OAM 的 {@code $40}），不能当成另一张图。
     *
     * @return true 表示画了真实 CHR；false 表示占位 CHR 没有点阵，调用方应回退手绘
     */
    private boolean drawItemChr(BufferedImage img, int gfxOffset, int x, int y, int palette) {
        if (!chr.isLoaded()) {
            return false;
        }
        boolean mirrorRight = PowerUpGfx.rightMirrored(gfxOffset);
        for (int row = 0; row < 2; row++) {
            int[] tiles = PowerUpGfx.rowTiles(gfxOffset, row);
            int dy = y + row * ChrSheet.TILE_SIZE;
            if (!chr.drawSpriteTile(img, tiles[0], x, dy, palette)) {
                return false;                       // 占位表：交给 ItemArt 手绘
            }
            if (!chr.drawSpriteTile(img, tiles[1], x + ChrSheet.TILE_SIZE, dy,
                    palette, mirrorRight)) {
                return false;
            }
        }
        return true;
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

    /**
     * 画旗杆上的三角旗（{@code FlagpoleFlagObject}）。
     *
     * <p>3 个 8×8 sprite，照 asm:13260-13287 {@code FlagpoleGfxHandler}：
     * <pre>
     * (x,   y  ) tile $7e   ← 旗帜左半
     * (x+8, y  ) tile $7f   ← 旗帜右半（骷髅面）
     * (x+8, y+8) tile $7e   ← 右下补块
     * </pre>
     * 三个 sprite 属性字节都是 {@code $01}（asm:13280-13282），即精灵子调色板 1、
     * 不翻转、无背景优先。
     *
     * <p>横坐标取「旗杆像素 − 8」：原版 asm:3976-3979 在建造旗杆时就把旗子 X 存成
     * {@code GetAreaObjXPosition - 8}，旗子因此横跨杆两侧、视觉上骑在杆上。
     *
     * <p>纵坐标直接读 {@link World#poleFlagY}：初始 {@code $30}（杆上部），玩家挂杆
     * 下滑期间跟着下移到 {@code $aa} 停住。
     */
    private void drawPoleFlag(BufferedImage img, World world) {
        if (!chr.isLoaded()) {
            return;                     // 占位表没有 sprite 点阵，手绘也不冒充
        }
        int col = world.poleColumn();
        if (col < 0) {
            return;                     // 无形之旗杆（城堡关）不画
        }
        int x = col * 16 - 8 - world.camera.leftBound();
        int y = world.poleFlagY;
        blitSprite(img, POLE_FLAG_TILE_LEFT, x, y, POLE_FLAG_PALETTE, false, false);
        blitSprite(img, POLE_FLAG_TILE_RIGHT, x + 8, y, POLE_FLAG_PALETTE, false, false);
        blitSprite(img, POLE_FLAG_TILE_LEFT, x + 8, y + 8, POLE_FLAG_PALETTE, false, false);
    }

    // ---- 开场过渡黑屏（asm:1541 DisplayIntermediate）的版面常量 ----
    // 全部由 asm:1647-1655 WorldLivesDisplay 的 VRAM 缓冲脚本解出，
    // 每个字节的来历都写在注释里，别凭「看起来该在这儿」改坐标。

    /** 「WORLD  - 」段起点：asm:1651 {@code $21,$4b}。名字表偏移 $14b = 331 → 行 10、列 11。 */
    private static final int INTER_ROW = 331 / 32;               // = 10
    private static final int INTER_COL = 331 % 32;               // = 11
    /** 世界号写入位：{@code VRAM_Buffer1+19} 是本段第 7 个 tile（19-13=6），列 11+6。 */
    private static final int INTER_WORLD_COL = INTER_COL + 6;    // = 17
    /** 连字符位：段内第 6 个 tile 是 {@code $28}（'-'），列 11+7。 */
    private static final int INTER_DASH_COL = INTER_COL + 7;     // = 18
    /** 关卡号写入位：{@code VRAM_Buffer1+21} 是本段第 9 个 tile（21-13=8），列 11+8。 */
    private static final int INTER_LEVEL_COL = INTER_COL + 8;    // = 19

    /** 「×」段起点：asm:1649 {@code $21,$cd}。偏移 $1cd = 461 → 行 14、列 13。 */
    private static final int INTER_X_ROW = 461 / 32;             // = 14
    private static final int INTER_X_COL = 461 % 32;             // = 13
    /** 乘号本身是段内第 3 个 tile（前面两个是空格），列 13+2。 */
    private static final int INTER_TIMES_COL = INTER_X_COL + 2;  // = 15
    /** 命数写入位：{@code VRAM_Buffer1+8} 是本段第 6 个 tile（8-3=5），列 13+5。 */
    private static final int INTER_LIVES_COL = INTER_X_COL + 5;  // = 18

    /**
     * 过渡黑屏上玩家图标的站位与帧：asm:14537 {@code IntermediatePlayerData}。
     *
     * <p>{@code $58,$01,$00,$60,$ff,$04} 依次写进 {@code $02..$07}，即
     * 纵坐标 {@code $58}、朝向 {@code $01}、属性 {@code $00}、横坐标 {@code $60}、
     * 行数 {@code $04}。
     *
     * <p>不论玩家此刻是火球还是大马里奥，这里画出来的都是小体型站姿——
     * asm:1394 {@code SetupIntermediate} 先把 {@code PlayerStatus} 存栈、置 {@code #$00}
     * （小且非火球），画完才恢复。{@code $b8} 即 {@code GFX_TBL[15]}，
     * 见 {@link PlayerSprite#Y_GROW}。
     */
    private static final int INTER_PLAYER_X = 0x60;
    private static final int INTER_PLAYER_Y = 0x58;
    private static final int INTER_PLAYER_GFX = 0xb8;
    /** 属性字节 {@code $00} → 精灵子调色板 4（asm:1394 段内的 {@code jsr GetPlayerColors}）。 */
    private static final int INTER_PLAYER_PALETTE = 4;

    /**
     * 画开场过渡黑屏。
     *
     * <p>原版这是 {@code OperMode_Task = 1} 的 ScreenRoutines 链（asm:1366-1378）逐帧
     * 往 VRAM 缓冲里写出来的；本移植按同样的数据一次性合成，时序交给
     * {@link model.IntermediateScreen}。两个阶段的差别只有 {@code textVisible()}：
     * 第一个 147 帧是纯黑场（名字表已被 {@code InitScreen} 清空），之后才出现
     * WORLD 文字、命数与玩家图标。
     *
     * <p>只读入参，不改任何逻辑状态——与 {@link #render(World)} 同一条约定。
     *
     * @param screen 过渡状态机（管时序与要显示的关卡号/命数）
     * @param world  当前局面，用来取分数与金币
     */
    public BufferedImage renderIntermediate(model.IntermediateScreen screen, World world) {
        int black = NesPalette.argb(0x0f);   // asm:1394 把底色压成 $0f 黑
        BufferedImage img = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < SCREEN_H; y++) {
            for (int x = 0; x < SCREEN_W; x++) {
                img.setRGB(x, y, black);
            }
        }

        Font font = hudFont();
        // 状态栏：分数与金币沿用当前局面，关卡号是本关，计时器画 000——
        // 区域计时器要等 AreaParserTask 之后才初始化，黑屏这时的 TIME 确实是 000。
        Hud.draw(img, font, world.score, world.coins,
                screen.worldNumber + "-" + screen.levelNumber, 0);

        if (!screen.textVisible()) {
            return img;                      // 纯黑场
        }

        text(img, font, "WORLD", INTER_ROW, INTER_COL);
        text(img, font, Integer.toString(screen.worldNumber), INTER_ROW, INTER_WORLD_COL);
        text(img, font, "-", INTER_ROW, INTER_DASH_COL);
        text(img, font, Integer.toString(screen.levelNumber), INTER_ROW, INTER_LEVEL_COL);
        text(img, font, "\u00d7", INTER_X_ROW, INTER_TIMES_COL);
        text(img, font, Integer.toString(screen.displayedLives()), INTER_X_ROW, INTER_LIVES_COL);

        drawIntermediatePlayer(img);
        return img;
    }

    /**
     * 按<b>字符</b>在名字表格 {@code (row, col)} 上画一串字。
     *
     * <p>只画前景点、不填底色（同 {@link Font#drawTile} 的约定），所以能叠在黑场上。
     * 参数顺序是 {@code (row, col)} 而不是 Hud 那边的 {@code (col, row)}——
     * 本类所有版面常量都以「行、列」成对命名，跟着常量走不易接反。
     */
    private void text(BufferedImage img, Font font, String s, int row, int col) {
        for (int i = 0; i < s.length(); i++) {
            font.draw(img, s.charAt(i), (col + i) * GLYPH_W, row * GLYPH_W, 0xFFFFFFFF);
        }
    }

    /**
     * 过渡黑屏上那个站着的小马里奥（asm:14540 {@code DrawPlayer_Intermediate}）。
     *
     * <p>站位 {@code $60,$58} 是<b>目标方块的左上角</b>，四行两列共 8 个精灵槽里
     * 上半两行是 {@code $fc} 空位（小体型只占下面 16×16），{@link PlayerSprite#isEmpty}
     * 跳过后画面上的实际墨迹是 {@code x96..111 / y104..119}——UI 自测按这个范围断言。
     */
    private void drawIntermediatePlayer(BufferedImage img) {
        for (int row = 0; row < 4; row++) {
            int[] tiles = PlayerSprite.rowTiles(INTER_PLAYER_GFX, row);
            for (int col = 0; col < 2; col++) {
                int tile = tiles[col];
                if (PlayerSprite.isEmpty(tile)) {
                    continue;                // $fc 是空位，CHR 里本来就是全透明
                }
                blitSprite(img, tile, INTER_PLAYER_X + col * 8, INTER_PLAYER_Y + row * 8,
                        INTER_PLAYER_PALETTE, false, false);
            }
        }
    }

    /**
     * 画通关后升起的星旗（{@code StarFlagObject}）。
     *
     * <p>4 个 8×8 sprite 拼成 2×2，照 asm:10531-10552 {@code DrawStarFlag}：
     * tile 依次 {@code $54,$55,$56,$57}，X 偏移 {@code 0,8,0,8}，Y 偏移
     * {@code 0,0,8,8}（asm:10447-10451 的 {@code StarFlagXPosAdder} /
     * {@code StarFlagYPosAdder} / {@code StarFlagTileData}）。属性字节
     * {@code $22}（asm:10541），即精灵子调色板 2、无翻转、背景优先。
     *
     * <p><b>它不在旗杆上</b>：横坐标取自城堡（asm:3750 {@code GetAreaObjXPosition}
     * 在城堡流程里），纵坐标从 {@link World#FLAG_Y_START}（{@code $90}）每帧升 1
     * 像素到 {@link World#FLAG_Y_TOP}（{@code $72}）。杆上那面随玩家下滑的是
     * {@link #drawPoleFlag}。
     *
     * <p>只在升旗流程走到过之后才画：{@code flagTask} 还停在 {@link World.FlagTask#IDLE}
     * 时原版那个对象槽压根没建（asm:3748-3764 要等走进城堡才创建）。
     */
    private void drawStarFlag(BufferedImage img, World world) {
        if (!chr.isLoaded()) {
            return;
        }
        if (world.flagTask == World.FlagTask.IDLE) {
            return;                     // 还没走进城堡，星旗对象尚不存在
        }
        int col = world.castleColumn();
        if (col < 0) {
            return;
        }
        int x = col * 16 - world.camera.leftBound();
        int y = world.flagY;
        for (int i = 0; i < 4; i++) {
            blitSprite(img, STAR_FLAG_TILES[i], x + STAR_FLAG_X_ADD[i], y + STAR_FLAG_Y_ADD[i],
                    STAR_FLAG_PALETTE, false, false);
        }
    }

    /** 三角旗两块 tile：左半与右半，asm:13283-13287。 */
    private static final int POLE_FLAG_TILE_LEFT = 0x7e;
    private static final int POLE_FLAG_TILE_RIGHT = 0x7f;
    /** 三角旗属性字节 {@code $01} → 精灵子调色板 1。asm:13280-13282。 */
    private static final int POLE_FLAG_PALETTE = 1;

    /** 星旗四块 tile，asm:10451 {@code StarFlagTileData}。 */
    private static final int[] STAR_FLAG_TILES = {0x54, 0x55, 0x56, 0x57};
    /** 星旗 X 偏移，asm:10448 {@code StarFlagXPosAdder}。 */
    private static final int[] STAR_FLAG_X_ADD = {0, 8, 0, 8};
    /** 星旗 Y 偏移，asm:10445 {@code StarFlagYPosAdder}。 */
    private static final int[] STAR_FLAG_Y_ADD = {0, 0, 8, 8};
    /** 星旗属性字节 {@code $22} → 精灵子调色板 2。asm:10541。 */
    private static final int STAR_FLAG_PALETTE = 2;

    private void drawHud(BufferedImage img, World world) {
        // 布局照 asm:1638 TopStatusBarLine / asm:2520 StatusBarData，见 {@link Hud}。
        // 字形来源：有真实 CHR 就用 ChrFont（逐像素还原原版字形），
        // 否则用 BitmapFont 的手绘占位。HUD 的 tile 号全部来自背景表，走 +256 偏移。
        Hud.draw(img, world, hudFont());
    }

    /** 状态栏字体：CHR 已加载时用真实字形，否则用手绘占位。 */
    private Font hudFont() {
        if (!chr.isLoaded()) {
            return Hud.defaultFont();
        }
        if (chrFont == null) {
            chrFont = new ChrFont(chr);
        }
        return chrFont;
    }

    /** 关卡配色表：先按 AreaType 选（asm:2239 {@code WaterPaletteData}、
     *  asm:2251 {@code GroundPaletteData}、asm:2263 {@code UndergroundPaletteData}、
     *  asm:2275 {@code CastlePaletteData}），再按 {@code BackgroundColorCtrl} 叠加
     *  （asm:1436-1442，见 {@link NesPalette#applyBackgroundColorCtrl}）。 */
    static int[][] paletteFor(Level level) {
        int[][] base = switch (level.background()) {
            case OVERWORLD -> NesPalette.GROUND;
            case UNDERGROUND -> NesPalette.UNDERGROUND;
            case UNDERWATER -> NesPalette.WATER;
            case CASTLE -> NesPalette.CASTLE;
        };
        return NesPalette.applyBackgroundColorCtrl(base, level.backgroundColorCtrl());
    }

    /** 天空（{@code $3F00} 通用背景色）的 NES 索引，asm:1427 {@code BackgroundColors}。 */
    static int skyNesIndex(Level level) {
        return NesPalette.backgroundNesIndex(level.background(), level.backgroundColorCtrl());
    }
}
