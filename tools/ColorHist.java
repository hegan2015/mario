import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

public final class ColorHist {
    public static void main(String[] a) throws Exception {
        BufferedImage img = ImageIO.read(new File(a[0]));
        Map<Integer, Integer> h = new HashMap<>();
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int c = img.getRGB(x, y) & 0xFFFFFF;
                h.merge(c, 1, Integer::sum);
            }
        }
        h.entrySet().stream()
                .sorted((p, q) -> q.getValue() - p.getValue())
                .limit(12)
                .forEach(e -> System.out.printf("#%06x %d%n", e.getKey(), e.getValue()));
    }
}
