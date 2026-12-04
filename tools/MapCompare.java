import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import model.LevelLoader;
import model.TileMap;

/**
 * 诊断用：把网上的 1-1 全程地图 PNG 解码成「瓦片占位网格」，
 * 与我们的 {@link TileMap} 逐格比对，输出不一致的单元格。
 *
 * <p>做法：参考图是 16px/格的整关地图，把每个 16×16 单元里「非天空色」的像素占比
 * 超过阈值即判定该格有东西；我们这边「tile != 0」即判定有东西。只比对静态地形，
 * 因此敌人/道具精灵会被算作多出来的格，输出里要人工剔除。
 *
 * <p>用法：{@code java -cp out tools/MapCompare.java out/ref/smb-1-1-map.png}
 */
public final class MapCompare {

    private static final int CELL = 16;
    /** 单元内非背景像素占比超过它就算「有东西」。 */
    private static final double INK = 0.12;

    public static void main(String[] args) throws Exception {
        File f = new File(args.length > 0 ? args[0] : "out/ref/smb-1-1-map.png");
        BufferedImage ref = ImageIO.read(f);
        if (ref == null) {
            throw new IllegalStateException("读不到图：" + f);
        }
        int cols = ref.getWidth() / CELL;
        int rows = ref.getHeight() / CELL;
        int sky = dominantColor(ref);
        System.out.printf("背景色判定 #%06x%n", sky);
        boolean[][] refGrid = decode(ref, cols, rows, sky);

        TileMap m = LevelLoader.load(1, 1).tileMap();
        System.out.println("参考图 " + ref.getWidth() + "x" + ref.getHeight()
                + " = " + cols + "x" + rows + " 格；我们的地图 " + m.width() + "x" + m.height() + " 格");

        // 找最佳对齐：参考图可能带边距
        int bestDx = -1;
        int bestDy = -1;
        int bestMiss = Integer.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = 0; dx <= 16; dx++) {
                int miss = 0;
                for (int ty = 0; ty < m.height(); ty++) {
                    for (int tx = 0; tx < m.width(); tx++) {
                        int ry = ty + dy;
                        int rx = tx + dx;
                        boolean r = ry >= 0 && ry < rows && rx >= 0 && rx < cols && refGrid[ry][rx];
                        boolean o = m.tileAt(tx, ty) != 0;
                        if (r != o) {
                            miss++;
                        }
                    }
                }
                if (miss < bestMiss) {
                    bestMiss = miss;
                    bestDx = dx;
                    bestDy = dy;
                }
            }
        }
        System.out.println("最佳对齐 dx=" + bestDx + " dy=" + bestDy
                + "，不一致 " + bestMiss + " 格 / 共 " + (m.width() * m.height()) + " 格");

        if (args.length > 1 && "grid".equals(args[1])) {
            for (int ry = 0; ry < rows; ry++) {
                StringBuilder sb = new StringBuilder(String.format("ref%2d|", ry));
                for (int rx = 0; rx < cols; rx++) {
                    sb.append(refGrid[ry][rx] ? '#' : '.');
                }
                System.out.println(sb);
            }
        }

        System.out.println("不一致明细（col,row 都是我们地图的坐标；R=参考图有,O=我们有）");
        int shown = 0;
        for (int ty = 0; ty < m.height(); ty++) {
            StringBuilder sb = new StringBuilder("row=" + ty + " ");
            boolean any = false;
            for (int tx = 0; tx < m.width(); tx++) {
                int ry = ty + bestDy;
                int rx = tx + bestDx;
                boolean r = ry >= 0 && ry < rows && rx >= 0 && rx < cols && refGrid[ry][rx];
                boolean o = m.tileAt(tx, ty) != 0;
                if (r != o) {
                    sb.append(tx).append(r ? "R" : "O").append(' ');
                    any = true;
                    shown++;
                }
            }
            if (any) {
                System.out.println(sb.toString().trim());
            }
        }
        System.out.println("合计 " + shown + " 处");
    }

    private static boolean[][] decode(BufferedImage img, int cols, int rows, int sky) {
        boolean[][] g = new boolean[rows][cols];
        for (int ry = 0; ry < rows; ry++) {
            for (int rx = 0; rx < cols; rx++) {
                int ink = 0;
                for (int y = 0; y < CELL; y++) {
                    for (int x = 0; x < CELL; x++) {
                        int rgb = img.getRGB(rx * CELL + x, ry * CELL + y) & 0xFFFFFF;
                        if (!near(rgb, sky, 24)) {
                            ink++;
                        }
                    }
                }
                g[ry][rx] = ink > INK * CELL * CELL;
            }
        }
        return g;
    }

    /** wiki 制图的底色不是 NES 天空色，取全图最高频色当背景。 */
    private static int dominantColor(BufferedImage img) {
        java.util.Map<Integer, Integer> h = new java.util.HashMap<>();
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                h.merge(img.getRGB(x, y) & 0xFFFFFF, 1, Integer::sum);
            }
        }
        int best = 0;
        int bestCount = -1;
        for (java.util.Map.Entry<Integer, Integer> e : h.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    private static boolean near(int a, int b, int tol) {
        int dr = Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF));
        int dg = Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF));
        int db = Math.abs((a & 0xFF) - (b & 0xFF));
        return dr <= tol && dg <= tol && db <= tol;
    }
}
