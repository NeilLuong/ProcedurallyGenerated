import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import javax.imageio.ImageIO;

/**
 * Draws level text files as PNG pictures (used for the slides / write-up).
 *   java RenderLevels out.png level1.txt [level2.txt ...]   -> all levels stacked in one image
 */
public class RenderLevels {
    static final int T = 10;

    static Color color(char c) {
        switch (c) {
            case 'X': return new Color(150, 90, 40);
            case '#': return new Color(190, 150, 90);
            case 't': case 'T': return new Color(40, 160, 60);
            case 'S': case 'C': case 'U': case 'L': return new Color(210, 110, 50);
            case '!': case '@': case '?': case 'Q': return new Color(250, 200, 30);
            case 'o': return new Color(255, 225, 60);
            case '*': return new Color(30, 30, 30);
            case '%': return new Color(120, 120, 200);
            case '|': return new Color(180, 180, 220);
            case 'M': return new Color(40, 90, 230);
            case 'F': return new Color(255, 255, 255);
            case '-': return null;
            default: return new Color(220, 40, 40); // enemies
        }
    }

    public static void main(String[] a) throws IOException {
        int n = a.length - 1;
        String[][] lv = new String[n][];
        int w = 0, h = 0;
        for (int i = 0; i < n; i++) {
            lv[i] = new String(Files.readAllBytes(Paths.get(a[i + 1]))).split("\n");
            w = Math.max(w, lv[i][0].length());
            h = lv[i].length;
        }
        int label = 22;
        BufferedImage img = new BufferedImage(w * T, n * (h * T + label), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(110, 180, 240));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        for (int i = 0; i < n; i++) {
            int oy = i * (h * T + label);
            g.setColor(Color.WHITE);
            g.drawString(new File(a[i + 1]).getName(), 4, oy + 15);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < lv[i][y].length(); x++) {
                    char c = lv[i][y].charAt(x);
                    Color col = color(c);
                    if (col == null) continue;
                    g.setColor(col);
                    if (c == 'o') g.fillOval(x * T + 2, oy + label + y * T + 2, T - 4, T - 4);
                    else if (Character.isLowerCase(c) && "gkry".indexOf(c) >= 0 || Character.isUpperCase(c) && "GKRY".indexOf(c) >= 0)
                        g.fillOval(x * T + 1, oy + label + y * T + 1, T - 2, T - 2);
                    else g.fillRect(x * T, oy + label + y * T, T, T);
                }
            }
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
