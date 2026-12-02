package art.arcane.adapt.assetgen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The fidelity asset tool of the mod build.
 * <p>Usage: {@code AssetGen <generate|verify|sheets> <legacy|modern> <adapt root> <output>}. {@code generate} writes the
 * generated resources below the output, {@code verify} checks that output against the authored resources, and
 * {@code sheets} writes one contact sheet PNG per skill plus {@code shared.png}.
 */
public final class AssetGen {
    private static final String RESOURCES = "adapters/client-common/src/main/resources";
    private static final String DATA = "adapters/tools/assetgen";
    private static final int SCALE = 4;

    private AssetGen() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 4) {
            throw new IllegalArgumentException("usage: AssetGen <generate|verify|sheets> <legacy|modern> <adapt root> <output>");
        }
        boolean modern = switch (args[1]) {
            case "modern" -> true;
            case "legacy" -> false;
            default -> throw new IllegalArgumentException("Unknown model family " + args[1]);
        };
        Path root = Path.of(args[2]);
        Path output = Path.of(args[3]);
        Path resources = root.resolve(RESOURCES);
        Canon canon = Canon.read(root);
        ArtData data = ArtData.read(root.resolve(DATA));
        switch (args[0]) {
            case "generate" -> write(output, new Generator(canon, data, resources, modern).generate());
            case "verify" -> {
                List<String> problems = new Verifier(canon, data, modern).verify(output, resources);
                if (!problems.isEmpty()) {
                    throw new IllegalStateException(problems.size() + " fidelity asset problems:\n  " + String.join("\n  ", problems));
                }
            }
            case "sheets" -> write(output, sheets(new Generator(canon, data, resources, modern).generate(), data, resources));
            default -> throw new IllegalArgumentException("Unknown mode " + args[0]);
        }
    }

    private static void write(Path output, Map<String, byte[]> files) throws IOException {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            Path target = output.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, file.getValue());
        }
    }

    /** Every particle frame, item, block and effect texture, grouped by the skill whose name it starts with. */
    private static Map<String, byte[]> sheets(Map<String, byte[]> generated, ArtData data, Path resources) throws IOException {
        Map<String, byte[]> textures = new TreeMap<>();
        for (String folder : List.of("particle", "item", "block", "mob_effect")) {
            Path authored = resources.resolve(Generator.ROOT + "textures/" + folder);
            if (Files.isDirectory(authored)) {
                try (Stream<Path> listing = Files.list(authored)) {
                    for (Path file : listing.sorted().toList()) {
                        textures.put(Generator.ROOT + "textures/" + folder + '/' + file.getFileName(), Files.readAllBytes(file));
                    }
                }
            }
        }
        for (Map.Entry<String, byte[]> file : generated.entrySet()) {
            if (file.getKey().startsWith(Generator.ROOT + "textures/") && file.getKey().endsWith(".png")) {
                textures.put(file.getKey(), file.getValue());
            }
        }
        Map<String, List<BufferedImage>> groups = new TreeMap<>();
        for (Map.Entry<String, byte[]> texture : textures.entrySet()) {
            String name = texture.getKey().substring(texture.getKey().lastIndexOf('/') + 1);
            String group = "shared";
            for (String skill : data.styles.keySet()) {
                if (name.startsWith(skill + '_') || name.startsWith(skill + '-')) {
                    group = skill;
                }
            }
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(texture.getValue()));
            if (image != null && image.getWidth() <= 32 && image.getHeight() <= 32) {
                groups.computeIfAbsent(group, (String ignored) -> new ArrayList<>()).add(image);
            }
        }
        Map<String, byte[]> sheets = new HashMap<>();
        for (Map.Entry<String, List<BufferedImage>> group : groups.entrySet()) {
            sheets.put(group.getKey() + ".png", Pixels.encode(sheet(group.getValue())));
        }
        return sheets;
    }

    private static BufferedImage sheet(List<BufferedImage> images) {
        int cell = 32 * SCALE + 8;
        int columns = 8;
        int rows = (images.size() + columns - 1) / columns;
        BufferedImage sheet = new BufferedImage(columns * cell, StrictMath.max(1, rows) * cell, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < sheet.getHeight(); y++) {
            for (int x = 0; x < sheet.getWidth(); x++) {
                sheet.setRGB(x, y, ((x / 8 + y / 8) & 1) == 0 ? 0xff2a2a2a : 0xff333333);
            }
        }
        for (int index = 0; index < images.size(); index++) {
            BufferedImage image = images.get(index);
            int scale = 32 * SCALE / StrictMath.max(image.getWidth(), image.getHeight());
            int left = (index % columns) * cell + 4;
            int top = (index / columns) * cell + 4;
            for (int y = 0; y < image.getHeight() * scale; y++) {
                for (int x = 0; x < image.getWidth() * scale; x++) {
                    int argb = image.getRGB(x / scale, y / scale);
                    if ((argb >>> 24) != 0) {
                        sheet.setRGB(left + x, top + y, argb);
                    }
                }
            }
        }
        return sheet;
    }
}
