package art.arcane.adapt.assetgen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Procedural pixel art. A family draws a grid of levels, 0 transparent and 1 to 4 the steps of a four-colour ramp from
 * dark to light; the same inputs always give the same bytes.
 */
final class Pixels {
    static final List<String> FAMILIES = List.of("spark", "mote", "ring", "glyph", "shard", "wisp", "ribbon", "droplet", "chip", "puff", "streak", "dial", "paw", "ghost", "smoke");
    static final int FRAMES = 4;
    static final int[] GREY = {0x5a5a5a, 0x9a9a9a, 0xd0d0d0, 0xffffff};

    // One loose fold of smoke. The small detached pieces keep drifting as the centre wears through.
    private static final List<List<String>> SMOKE = List.of(
            List.of(
                    "................",
                    "................",
                    "......1121......",
                    ".....123321.....",
                    "....12344321....",
                    "....123343211...",
                    ".....122333321..",
                    "......11234321..",
                    "...112..123321..",
                    "..12332112321...",
                    "..1234322321....",
                    "...12333221.....",
                    "....112221......",
                    "......121.......",
                    "................",
                    "................"),
            List.of(
                    "................",
                    ".....111........",
                    "....12321.......",
                    "...1234431......",
                    "...1234321......",
                    "....12321.111...",
                    ".....121..12321.",
                    "..1...112233431.",
                    ".1221..12344321.",
                    ".1233222333321..",
                    "..1233433221....",
                    "...1123321......",
                    ".....1221..1....",
                    "......11........",
                    "................",
                    "................"),
            List.of(
                    "................",
                    "....111.........",
                    "...12321........",
                    "..12331...11....",
                    "..1231...12321..",
                    "...11...1234321.",
                    ".....1...123321.",
                    ".11......112321.",
                    ".1221...112321..",
                    ".123322123321...",
                    "..123343321.....",
                    "....12221.......",
                    "......11...1....",
                    ".....1..........",
                    "................",
                    "................"),
            List.of(
                    "................",
                    "................",
                    "...111....1.....",
                    "..1221...1221...",
                    "..121....12321..",
                    "...1......11221.",
                    "............121.",
                    "...........121..",
                    ".11.....11221...",
                    "..121..1231.....",
                    "...1222211......",
                    "....111.........",
                    "..1.............",
                    ".........1......",
                    "................",
                    "................"));

    static byte[] particle(String family, int frame, int[] ramp) {
        if (!family.equals("smoke")) {
            return png(frame(family, frame), size(family), ramp);
        }
        int[] pixels = frame(family, frame);
        int width = size(family);
        BufferedImage image = new BufferedImage(width, width, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < pixels.length; i++) {
            int level = pixels[i];
            if (level > 0) {
                int alpha = (48 - 11 * frame) * level;
                image.setRGB(i % width, i / width, alpha << 24 | ramp[level - 1]);
            }
        }
        return encode(image);
    }

    private Pixels() {
    }

    static int size(String family) {
        return switch (family) {
            case "streak", "dial" -> 32;
            case "ring", "wisp", "ribbon", "puff", "paw", "ghost", "smoke" -> 16;
            default -> 8;
        };
    }

    /** One frame of a family as levels, row by row. */
    static int[] frame(String family, int frame) {
        if (family.equals("smoke")) {
            return pattern(SMOKE.get(frame));
        }
        int size = size(family);
        double t = frame / (double) (FRAMES - 1);
        int[] levels = new int[size * size];
        SplittableRandom random = new SplittableRandom(family.hashCode() * 31L + frame);
        double[][] blobs = blobs(family, random);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = x + 0.5 - size / 2.0;
                double dy = y + 0.5 - size / 2.0;
                levels[y * size + x] = clamp(level(family, frame, t, dx, dy, size, blobs));
            }
        }
        if (family.equals("glyph")) {
            glyph(levels, size, random);
        }
        return levels;
    }

    private static double[][] blobs(String family, SplittableRandom random) {
        int count = family.equals("puff") ? 5 : family.equals("chip") ? 4 : 0;
        double[][] blobs = new double[count][3];
        double spread = family.equals("puff") ? 3.2 : 1.1;
        for (int index = 0; index < count; index++) {
            blobs[index][0] = (random.nextDouble() * 2 - 1) * spread;
            blobs[index][1] = (random.nextDouble() * 2 - 1) * spread;
            blobs[index][2] = family.equals("puff") ? 2.2 + random.nextDouble() * 1.6 : 1.0 + random.nextDouble() * 0.9;
        }
        return blobs;
    }

    private static int level(String family, int frame, double t, double dx, double dy, int size, double[][] blobs) {
        double r = StrictMath.sqrt(dx * dx + dy * dy);
        switch (family) {
            case "mote": {
                double radius = 3.2 - t * 1.6;
                return r < radius * 0.4 ? 4 : r < radius * 0.7 ? 3 : r < radius ? 2 : r < radius + 0.5 ? 1 : 0;
            }
            case "spark": {
                double arm = 3.6 - t * 1.6;
                double ax = StrictMath.abs(dx);
                double ay = StrictMath.abs(dy);
                if (r < 1.0) {
                    return 4;
                }
                if ((ax < 0.6 && ay < arm) || (ay < 0.6 && ax < arm)) {
                    return StrictMath.max(ax, ay) < arm * 0.5 ? 3 : 2;
                }
                return frame < 2 && StrictMath.abs(ax - ay) < 0.6 && r < arm * 0.6 ? 1 : 0;
            }
            case "ring": {
                double radius = 2.0 + t * 5.0;
                double width = 1.6 - t * 0.6;
                double distance = StrictMath.abs(r - radius);
                return distance < width * 0.4 ? 4 : distance < width * 0.8 ? 3 : distance < width ? 2 : distance < width + 0.5 ? 1 : 0;
            }
            case "shard": {
                double angle = frame * StrictMath.PI / 4.0;
                double along = dx * StrictMath.cos(angle) + dy * StrictMath.sin(angle);
                double across = StrictMath.abs(-dx * StrictMath.sin(angle) + dy * StrictMath.cos(angle));
                double half = 1.4 * (1.0 - StrictMath.abs(along) / 3.4) + 0.2;
                if (StrictMath.abs(along) > 3.4 || across > half) {
                    return across < half + 0.6 && StrictMath.abs(along) < 3.6 ? 1 : 0;
                }
                return across < half * 0.4 ? 4 : across < half * 0.8 ? 3 : 2;
            }
            case "wisp": {
                // a plume: round at the foot, drawn up to a point that leans a little each frame
                double rise = (5.5 - dy) / 12.0;
                if (rise < 0 || rise > 1) {
                    return 0;
                }
                double lean = StrictMath.sin(frame * StrictMath.PI / 2.0) * 1.3 * rise * rise;
                double swell = StrictMath.sin(StrictMath.PI * StrictMath.pow(rise, 0.55));
                double width = (4.4 - t * 1.2) * swell * (1.0 - rise * 0.55);
                double distance = StrictMath.abs(dx - lean);
                if (width < 0.35) {
                    return distance < 0.5 && rise < 0.97 ? 2 : 0;
                }
                double core = distance / width + rise * 0.5;
                return core < 0.45 ? 4 : core < 0.8 ? 3 : distance < width ? 2 : distance < width + 0.6 ? 1 : 0;
            }
            case "ribbon": {
                // a straight blade of light, widest at its middle and drawn to a point at both ends
                double reach = 7.5 - t * 2.0;
                double along = StrictMath.abs(dx) / reach;
                if (along > 1) {
                    return 0;
                }
                double half = (2.3 - t * 0.9) * (1.0 - along * along);
                double distance = StrictMath.abs(dy);
                return distance < half * 0.3 ? 4 : distance < half * 0.65 ? 3 : distance < half ? 2
                        : distance < half + 0.5 && along < 0.85 ? 1 : 0;
            }
            case "droplet": {
                double stretch = 1.0 + t * 0.6;
                double body = StrictMath.sqrt(dx * dx + (dy - 0.8) * (dy - 0.8) / (stretch * stretch));
                double tip = dy < 0.8 && dy > -3.2 * stretch ? 2.2 * (dy + 3.2 * stretch) / (4.0 * stretch) : -1;
                boolean inside = body < 2.2 || StrictMath.abs(dx) < tip;
                if (!inside) {
                    return 0;
                }
                return dx < -0.4 && dy > -0.5 && dy < 1.5 ? 4 : body < 1.2 ? 3 : 2;
            }
            case "streak": {
                double reach = 15.0 - t * 2.0;
                double ax = StrictMath.abs(dx);
                double ay = StrictMath.abs(dy);
                if (ax > reach) {
                    return 0;
                }
                double taper = 1.0 - ax / reach;
                if (ay < 1.0) {
                    return taper > 0.45 ? 4 : taper > 0.2 ? 3 : 2;
                }
                return ay < 2.0 && taper > 0.4 ? 1 : 0;
            }
            case "dial": {
                double edge = StrictMath.abs(r - 14.0);
                double turn = StrictMath.atan2(dy, dx) / (StrictMath.PI / 6.0);
                double off = StrictMath.abs(turn - StrictMath.rint(turn)) * r * StrictMath.PI / 6.0;
                boolean quarter = StrictMath.floorMod((long) StrictMath.rint(turn), 3L) == 0L;
                if (off < 0.75 && r < 14.5 && r > (quarter ? 9.5 : 12.0)) {
                    return 4;
                }
                return edge < 0.6 ? 3 : edge < 1.3 ? 1 : 0;
            }
            case "paw": {
                double pad = StrictMath.sqrt(dx * dx / 12.0 + (dy - 2.5) * (dy - 2.5) / 7.0);
                if (pad < 1.0) {
                    return pad < 0.6 ? 4 : 3;
                }
                for (int toe = 0; toe < 4; toe++) {
                    double tx = -5.1 + toe * 3.4;
                    double ty = toe == 0 || toe == 3 ? -1.6 : -4.0;
                    double reach = StrictMath.sqrt((dx - tx) * (dx - tx) + (dy - ty) * (dy - ty));
                    if (reach < 1.6) {
                        return reach < 0.9 ? 4 : 3;
                    }
                }
                return 0;
            }
            case "ghost": {
                double body = StrictMath.sqrt(dx * dx / 9.0 + dy * dy / 44.0) + t * 0.25;
                return body < 0.4 ? 3 : body < 0.75 ? 2 : body < 1.0 ? 1 : 0;
            }
            case "chip":
            case "puff": {
                double best = 0;
                for (double[] blob : blobs) {
                    double bx = dx - blob[0];
                    double by = dy - blob[1];
                    double scale = family.equals("puff") ? 0.6 + 0.5 * t : 1.0;
                    double value = 1.0 - StrictMath.sqrt(bx * bx + by * by) / (blob[2] * scale + 0.4);
                    best = StrictMath.max(best, value);
                }
                if (best <= 0) {
                    return 0;
                }
                int level = best > 0.6 ? 4 : best > 0.35 ? 3 : best > 0.12 ? 2 : 1;
                return family.equals("puff") ? level - (int) StrictMath.floor(t * 1.5) : level;
            }
            default:
                return 0;
        }
    }

    private static void glyph(int[] levels, int size, SplittableRandom random) {
        boolean[] on = new boolean[25];
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 3; x++) {
                boolean bit = random.nextInt(100) < 55 || (x == 2 && y % 2 == 0);
                on[y * 5 + x] = bit;
                on[y * 5 + (4 - x)] = bit;
            }
        }
        Arrays.fill(levels, 0);
        int offset = (size - 5) / 2;
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                if (on[y * 5 + x]) {
                    levels[(y + offset) * size + x + offset] = 4;
                }
            }
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (levels[y * size + x] == 0 && touches(levels, size, x, y)) {
                    levels[y * size + x] = 1;
                }
            }
        }
    }

    private static boolean touches(int[] levels, int size, int x, int y) {
        for (int oy = -1; oy <= 1; oy++) {
            for (int ox = -1; ox <= 1; ox++) {
                int nx = x + ox;
                int ny = y + oy;
                if (nx >= 0 && ny >= 0 && nx < size && ny < size && levels[ny * size + nx] == 4) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int clamp(int level) {
        return StrictMath.max(0, StrictMath.min(4, level));
    }

    /** A 16x16 item placeholder: a framed symmetric pattern seeded by the id, in the ramp. */
    static int[] item(String seed) {
        int size = 16;
        int[] levels = new int[size * size];
        SplittableRandom random = new SplittableRandom(seed.hashCode());
        for (int y = 2; y < 14; y++) {
            for (int x = 2; x < 8; x++) {
                int level = random.nextInt(100) < 50 ? 2 + random.nextInt(3) : 0;
                levels[y * size + x] = level;
                levels[y * size + (15 - x)] = level;
            }
        }
        for (int y = 1; y < 15; y++) {
            for (int x = 1; x < 15; x++) {
                if (levels[y * size + x] == 0 && neighbour(levels, size, x, y)) {
                    levels[y * size + x] = 1;
                }
            }
        }
        return levels;
    }

    /** An 18x18 mob effect icon: a ringed disc around a 5x5 glyph seeded by the id. */
    static int[] effect(String seed) {
        int size = 18;
        int[] levels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = x + 0.5 - 9;
                double dy = y + 0.5 - 9;
                double r = StrictMath.sqrt(dx * dx + dy * dy);
                levels[y * size + x] = r < 6.5 ? 2 : r < 8.0 ? 1 : 0;
            }
        }
        SplittableRandom random = new SplittableRandom(seed.hashCode());
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 3; x++) {
                if (random.nextInt(100) < 55 || (x == 2 && y == 2)) {
                    levels[(y + 7) * size + x + 7] = 4;
                    levels[(y + 7) * size + (4 - x) + 7] = 4;
                }
            }
        }
        return levels;
    }

    private static boolean neighbour(int[] levels, int size, int x, int y) {
        return levels[y * size + x - 1] > 1 || levels[y * size + x + 1] > 1 || levels[(y - 1) * size + x] > 1
                || levels[(y + 1) * size + x] > 1;
    }

    /** The levels as a PNG in the ramp. */
    /** Levels from 16 rows of 16 characters: {@code 1} to {@code 4} pick a ramp step, anything else is clear. */
    static int[] pattern(List<String> rows) {
        int size = 16;
        if (rows.size() != size) {
            throw new IllegalArgumentException("A pattern needs 16 rows, not " + rows.size());
        }
        int[] levels = new int[size * size];
        for (int y = 0; y < size; y++) {
            String row = rows.get(y);
            if (row.length() != size) {
                throw new IllegalArgumentException("Pattern row " + y + " is " + row.length() + " wide, not 16");
            }
            for (int x = 0; x < size; x++) {
                char c = row.charAt(x);
                levels[y * size + x] = c >= '1' && c <= '4' ? c - '0' : 0;
            }
        }
        return levels;
    }

    static byte[] png(int[] levels, int width, int[] ramp) {
        return png(levels, width, ramp, 0xff);
    }

    /** As {@link #png(int[], int, int[])} with every drawn pixel at {@code alpha}. */
    static byte[] png(int[] levels, int width, int[] ramp, int alpha) {
        int height = levels.length / width;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int level = levels[y * width + x];
                image.setRGB(x, y, level == 0 ? 0 : alpha << 24 | ramp[level - 1]);
            }
        }
        return encode(image);
    }

    static byte[] encode(BufferedImage image) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    static int[] ramp(List<String> colours) {
        if (colours.size() != 4) {
            throw new IllegalArgumentException("A ramp has four colours: " + colours);
        }
        int[] ramp = new int[4];
        for (int index = 0; index < 4; index++) {
            ramp[index] = rgb(colours.get(index));
        }
        return ramp;
    }

    static int rgb(String hex) {
        if (!hex.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException("Not a #rrggbb colour: " + hex);
        }
        return Integer.parseInt(hex.substring(1), 16);
    }

    /** A four-step ramp from one colour, darkest first. */
    static int[] rampOf(int rgb) {
        int[] ramp = new int[4];
        double[] scales = {0.35, 0.6, 0.85, 1.0};
        for (int index = 0; index < 4; index++) {
            double scale = scales[index];
            int red = (int) StrictMath.round(((rgb >> 16) & 0xff) * scale);
            int green = (int) StrictMath.round(((rgb >> 8) & 0xff) * scale);
            int blue = (int) StrictMath.round((rgb & 0xff) * scale);
            ramp[index] = index == 3 ? lighten(rgb) : (red << 16) | (green << 8) | blue;
        }
        return ramp;
    }

    private static int lighten(int rgb) {
        int red = ((rgb >> 16) & 0xff) + (255 - ((rgb >> 16) & 0xff)) / 2;
        int green = ((rgb >> 8) & 0xff) + (255 - ((rgb >> 8) & 0xff)) / 2;
        int blue = (rgb & 0xff) + (255 - (rgb & 0xff)) / 2;
        return (red << 16) | (green << 8) | blue;
    }
}
