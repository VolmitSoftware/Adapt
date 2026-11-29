import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public final class LabelPng {
    private static final int FONT_SIZE = 26;
    private static final int PADDING = 10;
    private static final int RADIUS = 10;

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 2) {
            System.err.println("usage: java LabelPng.java <text> <out.png>");
            System.exit(2);
        }
        System.setProperty("java.awt.headless", "true");
        String text = arguments[0];
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, FONT_SIZE);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D measure = probe.createGraphics();
        FontMetrics metrics = measure.getFontMetrics(font);
        int width = metrics.stringWidth(text) + PADDING * 2;
        int height = metrics.getAscent() + metrics.getDescent() + PADDING * 2;
        int baseline = PADDING + metrics.getAscent();
        measure.dispose();

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(new Color(16, 16, 20, 190));
        graphics.fillRoundRect(0, 0, width, height, RADIUS * 2, RADIUS * 2);
        graphics.setFont(font);
        graphics.setColor(Color.WHITE);
        graphics.drawString(text, PADDING, baseline);
        graphics.dispose();
        ImageIO.write(image, "png", new File(arguments[1]));
    }
}
