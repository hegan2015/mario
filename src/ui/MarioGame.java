package ui;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.Timer;

import model.Camera;
import model.FrameClock;
import model.Input;
import model.Level;
import model.TileMap;
import model.Tuning;
import model.World;

/**
 * 桌面入口：窗口 + 定时器 + 补帧 + 渲染（02-architecture.md §3）。
 *
 * <p><b>本类在 P0 阶段的诚实状态：</b>窗口、键盘采样、{@link FrameClock} 补帧、
 * {@link Renderer} 渲染都已接好，但 {@link World#step} 因数值未从 ROM 核准而
 * 主动抛 {@link IllegalStateException}。所以画面会明确显示「数值未核准」，
 * 而不是拿占位值跑出一条假的游戏画面。
 *
 * <p>这不是没做完，是刻意设计：需求 R7.3 明确「没有 ROM 就填数值等于编造」。
 * 与其给人一个能玩但物理全错的假货，不如让缺失立刻可见。
 */
public final class MarioGame extends JPanel {

    private static final long serialVersionUID = 1L;

    private final FrameClock clock = new FrameClock();
    private final Renderer renderer;
    private World world;

    /** 键盘采样结果，由 UI 线程写、逻辑线程读。 */
    private volatile boolean left, right, up, down, run, jump;

    /** 上一次定时器回调的时间戳（纳秒）。 */
    private long lastTickNanos = System.nanoTime();

    /** 若逻辑曾抛出未核准异常，记下消息，用于在画面上显示。 */
    private volatile String blockedReason;

    public MarioGame() {
        setPreferredSize(new Dimension(Renderer.SCREEN_W, Renderer.SCREEN_H));
        setFocusable(true);
        this.renderer = new Renderer(ChrSheet.placeholder(256));
        this.world = new World(placeholderLevel());
        installKeyBindings();
    }

    /**
     * P0 占位关卡：空白瓦片地图，仅用于让渲染管线有东西可画。
     * 真实关卡必须由 {@code tools/extract_levels.py} 从 ROM 提取（需求 L-02）。
     */
    private static Level placeholderLevel() {
        TileMap map = new TileMap(32, 15);
        return new Level(1, 1, Level.Background.OVERWORLD,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false,
                0, java.util.List.<byte[]>of(), map);
    }

    private void installKeyBindings() {
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) { setKey(e.getKeyCode(), true); }

            @Override
            public void keyReleased(KeyEvent e) { setKey(e.getKeyCode(), false); }
        });
    }

    private void setKey(int code, boolean pressed) {
        switch (code) {
            case KeyEvent.VK_LEFT -> left = pressed;
            case KeyEvent.VK_RIGHT -> right = pressed;
            case KeyEvent.VK_UP -> up = pressed;
            case KeyEvent.VK_DOWN -> down = pressed;
            case KeyEvent.VK_SHIFT -> run = pressed;
            // Z 或空格为跳跃
            case KeyEvent.VK_Z, KeyEvent.VK_SPACE -> jump = pressed;
            default -> { }
        }
    }

    /** 启动定时器。逻辑步长由 {@link FrameClock} 保证恒为 1/60。 */
    public void start() {
        // 16ms 定时器 = 约 60Hz；即便实际频率偏差，FrameClock 也会把逻辑步长拉回 1/60
        new Timer(16, e -> tick()).start();
    }

    private void tick() {
        long now = System.nanoTime();
        long elapsed = now - lastTickNanos;
        lastTickNanos = now;

        int steps = clock.advance(elapsed);
        Input in = new Input(left, right, up, down, run, jump);
        advanceWorld(world, steps, in);
        repaint();
    }

    /**
     * 推进 {@code steps} 帧；若逻辑因未核准数值抛异常，记录原因并停止本批推进。
     *
     * <p>包级可见以便自测：这条容错分支是「异常不被吞掉、也不伪造运行」的关键，
     * 若它悄悄失效，程序会看似在跑而实际什么都没算。
     *
     * @return 实际成功推进的帧数
     */
    int advanceWorld(World w, int steps, Input in) {
        int done = 0;
        for (int i = 0; i < steps; i++) {
            try {
                w.step(in);
                done++;
            } catch (IllegalStateException | UnsupportedOperationException ex) {
                // 未核准数值：停止推进并记录原因，不吞掉、不伪造
                blockedReason = ex.getMessage();
                clock.reset();
                break;
            }
        }
        return done;
    }

    /** 供自测读取当前阻塞原因。 */
    String blockedReason() {
        return blockedReason;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        BufferedImage img = renderer.render(world);
        g.drawImage(img, 0, 0, null);

        String reason = blockedReason;
        if (reason == null) {
            // 世界从未成功推进过：说明数值未核准
            if (!Tuning.PHYSICS_READY) {
                reason = "Tuning 数值未从 ROM 核准，物理逻辑未启用（需求 R7.3）";
            }
        }
        if (reason != null) {
            g.setColor(java.awt.Color.BLACK);
            g.fillRect(0, 100, Renderer.SCREEN_W, 40);
            g.setColor(java.awt.Color.WHITE);
            g.drawString("P0 骨架 · 逻辑未启用", 8, 118);
            g.drawString("原因：数值待 ROM 核准", 8, 134);
        }
    }

    public static void main(String[] args) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("Super Mario Bros · 帧级复刻（P0 骨架）");
            MarioGame game = new MarioGame();
            f.setContentPane(game);
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.pack();
            f.setResizable(false);
            f.setLocationRelativeTo(null);
            f.setVisible(true);
            game.requestFocusInWindow();
            game.start();
        });
    }
}
