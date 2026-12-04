package ui;

import java.awt.image.BufferedImage;

import model.Camera;
import model.Fixed;
import model.Input;
import model.Level;
import model.Player;
import model.TileMap;
import model.Tuning;
import model.World;

/**
 * 渲染层无头自测（02-architecture.md §7「渲染层」）。
 *
 * <p>用 {@code -Djava.awt.headless=true} 跑，不需要显示器。
 *
 * <p>关键验证项：<b>渲染绝不能修改逻辑状态</b>。否则同一输入序列在
 * 「开/关渲染」下会跑出不同轨迹，差分测试直接失效——这是最隐蔽也最致命的 bug。
 */
public final class UiSelfTest {

    private UiSelfTest() {}

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        passed = 0;
        failed = 0;

        renderProducesCorrectSize();
        backgroundByType();
        playerDrawnAtPosition();
        renderDoesNotMutateWorld();
        placeholderChrVaries();
        tileScaling();
        gameBlocksHonestly();

        System.out.println();
        System.out.println("  合计：通过 " + passed + " / 失败 " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void ok(String label) {
        passed++;
        System.out.println("  [PASS] " + label);
    }

    private static void bad(String label, String detail) {
        failed++;
        System.out.println("  [FAIL] " + label + "  ->  " + detail);
    }

    private static void check(String label, boolean cond, String detail) {
        if (cond) ok(label); else bad(label, detail);
    }

    private static Level level(Level.Background bg) {
        return new Level(1, 1, bg, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 0,
                java.util.List.<byte[]>of(), new TileMap(32, 15));
    }

    private static void renderProducesCorrectSize() {
        System.out.println("[Renderer] 版面尺寸");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        BufferedImage img = r.render(new World(level(Level.Background.OVERWORLD)));
        check("宽度为 256", img.getWidth() == 256, "w=" + img.getWidth());
        check("高度为 240", img.getHeight() == 240, "h=" + img.getHeight());
    }

    private static void backgroundByType() {
        System.out.println("[Renderer] 背景类型区分");
        Renderer r = new Renderer(ChrSheet.placeholder(256));

        BufferedImage over = r.render(new World(level(Level.Background.OVERWORLD)));
        BufferedImage under = r.render(new World(level(Level.Background.UNDERGROUND)));

        // 取屏幕中部一点（避开 HUD 与玩家）
        int overPx = over.getRGB(200, 200);
        int underPx = under.getRGB(200, 200);
        check("地上与地下背景色不同", overPx != underPx,
                "over=" + Integer.toHexString(overPx)
                        + " under=" + Integer.toHexString(underPx));
        check("地下背景为黑", underPx == 0xFF000000,
                "actual=" + Integer.toHexString(underPx));
    }

    private static void playerDrawnAtPosition() {
        System.out.println("[Renderer] 玩家绘制位置");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        w.player.x = Fixed.of(100, 0);
        w.player.y = Fixed.of(150, 0);
        w.player.form = Player.Form.SMALL;

        BufferedImage img = r.render(w);
        // 玩家占位方块为 12×16，取方块内部一点，应是小 Mario 的颜色（非天空色）
        int px = img.getRGB(104, 154);
        check("玩家位置上有玩家颜色", px != 0xFF5C94FC,
                "实际是天空色，玩家没画出来: " + Integer.toHexString(px));

        // 远处应是天空
        int far = img.getRGB(240, 220);
        check("远处不是玩家颜色", far == 0xFF5C94FC,
                "actual=" + Integer.toHexString(far));
    }

    /**
     * 渲染必须是只读的。
     * 这条若失败，差分测试会给出无法解释的偏差，且极难定位。
     */
    private static void renderDoesNotMutateWorld() {
        System.out.println("[Renderer] 渲染只读");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        w.player.x = Fixed.of(64, 5);
        w.player.y = Fixed.of(120, 3);
        w.player.vx = Fixed.of(2, 7);
        w.player.vy = Fixed.of(-1, 9);
        w.player.form = Player.Form.BIG;

        int x0 = w.player.x;
        int y0 = w.player.y;
        int vx0 = w.player.vx;
        int vy0 = w.player.vy;
        Player.Form form0 = w.player.form;
        int frame0 = w.frame();
        int cam0 = w.camera.leftBound();
        Input in0 = w.currentInput();

        r.render(w);
        r.render(w);
        r.render(w);

        check("渲染后 player.x 不变", w.player.x == x0, x0 + " -> " + w.player.x);
        check("渲染后 player.y 不变", w.player.y == y0, y0 + " -> " + w.player.y);
        check("渲染后 player.vx 不变", w.player.vx == vx0, vx0 + " -> " + w.player.vx);
        check("渲染后 player.vy 不变", w.player.vy == vy0, vy0 + " -> " + w.player.vy);
        check("渲染后 player.form 不变", w.player.form == form0, form0 + " -> " + w.player.form);
        check("渲染后 frame 不变", w.frame() == frame0, frame0 + " -> " + w.frame());
        check("渲染后摄像机不变", w.camera.leftBound() == cam0, cam0 + " -> " + w.camera.leftBound());
        check("渲染后输入不变", w.currentInput() == in0, "输入被替换了");
        check("渲染不入队事件", w.events.isEmpty(), "events=" + w.events);
    }

    private static void placeholderChrVaries() {
        System.out.println("[ChrSheet] 占位图块");
        ChrSheet chr = ChrSheet.placeholder(256);
        check("无 ROM 时为未加载状态", !chr.isLoaded(), "不应谎称已加载 CHR");
        check("图块数量正确", chr.tileCount() == 256, "count=" + chr.tileCount());

        int[] t0 = chr.tileIndices(0);
        int[] t1 = chr.tileIndices(1);
        check("图块为 64 像素", t0.length == 64, "len=" + t0.length);

        boolean differs = false;
        for (int i = 0; i < 64; i++) {
            if (t0[i] != t1[i]) { differs = true; break; }
        }
        check("不同索引图案不同", differs, "索引 0 与 1 图案相同，无法区分图块");

        // 重复取同一索引必须返回同一缓存（避免每帧重复构造）
        check("同索引返回缓存", chr.tileIndices(5) == chr.tileIndices(5),
                "未命中缓存，每帧会重复分配数组");
    }

    /**
     * CHR pattern 是 8×8，逻辑瓦片是 16×16，必须正确放大而非混用。
     * 混用会让整个版面缩成 1/4，是常见错误。
     */
    private static void tileScaling() {
        System.out.println("[ChrSheet] 图块缩放");

        ChrSheet chr = ChrSheet.placeholder(256);
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);

        // 16px 瓦片必须填满 16×16 区域
        chr.drawTileAt(img, 3, 0, 0, 16);
        check("16px 瓦片填到 (15,15)", img.getRGB(15, 15) != 0,
                "(15,15) 未被绘制，说明瓦片没填满");
        check("16px 瓦片不越界到 (16,16)", img.getRGB(16, 16) == 0,
                "画到了 16px 之外，尺寸算错");

        // 放大必须保持 2×2 块内颜色一致（最近邻放大）
        check("放大后同块内颜色一致",
                img.getRGB(0, 0) == img.getRGB(1, 1),
                "最近邻放大应使 2×2 同色");

        // 8px pattern 只占 8×8
        BufferedImage img8 = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        chr.drawTileAt(img8, 3, 0, 0, 8);
        check("8px pattern 不越界到 (8,8)", img8.getRGB(8, 8) == 0,
                "8px 画到了 8px 之外");

        // 非法尺寸必须报错，不能静默画错
        boolean threw = false;
        try {
            chr.drawTileAt(img, 3, 0, 0, 12);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("非 8 倍数尺寸抛异常", threw, "12px 被接受了，会画出错位图案");
    }

    /**
     * 未核准数值时，游戏必须「诚实阻塞」：不推进、记录原因、不伪造运行。
     * 若这条失效，程序会看似在跑而实际什么都没算——比直接崩溃更危险。
     */
    private static void gameBlocksHonestly() {
        System.out.println("[MarioGame] 未核准时诚实阻塞");

        MarioGame g = new MarioGame();
        World w = new World(level(Level.Background.OVERWORLD));

        check("初始无阻塞原因", g.blockedReason() == null,
                "actual=" + g.blockedReason());

        int done = g.advanceWorld(w, 3, Input.NONE);

        check("一帧都没推进", done == 0, "推进了 " + done + " 帧");
        check("记录了阻塞原因", g.blockedReason() != null,
                "异常被吞掉了，界面会假装在运行");
        // 物理常量已从公开反汇编填入，防线放行；但物理代码尚未实现，
        // 所以此处应报「P1 实现：…」而不是「未核准」。断言两者其一，防止测试
        // 绑定到某个具体阶段而失去意义。
        String reason = g.blockedReason();
        check("阻塞原因指明未实现或未核准",
                reason != null && (reason.contains("P1 实现") || reason.contains("核准")),
                "reason=" + reason);
        check("帧计数未推进", w.frame() == 0, "frame=" + w.frame());
    }
}
