package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.panel.PanelScreens;
import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelDress;
import art.arcane.adapt.client.protocol.PanelLayout;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileAction;
import art.arcane.adapt.client.protocol.TileHint;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.LegacyRun;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.pack.raster.RasterDraw;
import art.arcane.adapt.pack.raster.RasterTextures;
import art.arcane.adapt.platform.menu.ClickKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Dressed panels drawn off screen for a person to look at: with {@code ADAPT_PANEL_PREVIEW=<folder>} in the environment it
 * writes an Atlas-like list, a Rift Anchor-like list, a One Mind-like list with bars and a settings form, on light and
 * dark paper, through the pack's raster with the text and item icons laid over it. Without the variable it does nothing.
 */
class ThemedPanelPreviewTest {
    private static final int SCALE = 3;

    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    @Test
    void writeSamples() throws IOException {
        String folder = System.getenv("ADAPT_PANEL_PREVIEW");
        Assumptions.assumeTrue(folder != null, "preview run only");
        Path out = Path.of(folder);
        Files.createDirectories(out);
        for (PageTone tone : PageTone.values()) {
            String suffix = tone.name().toLowerCase(java.util.Locale.ROOT);
            write(out.resolve("atlas-" + suffix + ".png"), tone, 480, 270,
                    ThemedPanelScreenTest.atlas(1, 24, ThemedPanelScreenTest.dress("adapt:discovery")));
            write(out.resolve("rift-" + suffix + ".png"), tone, 480, 270, rift());
            write(out.resolve("taming-" + suffix + ".png"), tone, 480, 270, taming());
            write(out.resolve("form-" + suffix + ".png"), tone, 480, 270, form());
        }
        write(out.resolve("atlas-compact-light.png"), PageTone.LIGHT, 427, 240,
                ThemedPanelScreenTest.atlas(1, 24, ThemedPanelScreenTest.dress("adapt:discovery")));
    }

    private static PanelTile tile(int slot, String icon, String name, String value, String section, boolean glint, TileHint hint,
                                  TileRole role, List<TileAction> actions) {
        return new PanelTile(slot, IconRef.item(icon), 1, name, List.of(), glint, hint, role, section, value, null, actions);
    }

    private static PanelView rift() {
        List<TileAction> clicks = List.of(new TileAction(ClickKind.LEFT, "Travel"), new TileAction(ClickKind.RIGHT, "Open container"),
                new TileAction(ClickKind.SHIFT_RIGHT, "Remove waystone"));
        List<PanelTile> tiles = new ArrayList<>();
        tiles.add(tile(0, "minecraft:lodestone", "Home", "Here", "", true, null, TileRole.ENTRY, clicks));
        tiles.add(tile(1, "minecraft:lodestone", "Mountain Observatory above the Cherry Grove", "world 1204, 141, -388", "", false,
                null, TileRole.ENTRY, clicks));
        tiles.add(tile(2, "minecraft:lodestone", "Nether Hub", "world_nether 12, 70, 4", "", false, null, TileRole.ENTRY, clicks));
        tiles.add(tile(3, "minecraft:lodestone", "Farm", "world -220, 63, 510", "", false, null, TileRole.ENTRY, clicks));
        return new PanelView(5, 1, "Rift Anchors", 1, PanelLayout.LIST, null, List.of("Rift"), tiles, new PanelDress("adapt:rift", Map.of()));
    }

    private static PanelView taming() {
        List<TileAction> clicks = List.of(new TileAction(ClickKind.LEFT, "Next order"));
        List<PanelTile> tiles = new ArrayList<>();
        tiles.add(tile(0, "minecraft:lead", "Fetch", "", "", false, TileHint.of(HintKind.TOGGLE, "ON"), TileRole.SETTING,
                List.of(new TileAction(ClickKind.LEFT, "Toggle"))));
        tiles.add(tile(1, "minecraft:saddle", "Bond", "", "", false, null, TileRole.ACTION, List.of(new TileAction(ClickKind.LEFT, "Bond"))));
        String[] names = {"Sir Barksalot the Third of the Northern Kennels", "Tabby", "Shadowfax", "Biscuit", "Captain Whiskers"};
        String[] roles = {"Guard", "Hunter", "Follow", "Stay", "Guard"};
        double[] health = {0.9, 0.35, 1.0, 0.6, 0.15};
        Map<Integer, Double> bars = new TreeMap<>();
        for (int index = 0; index < names.length; index++) {
            tiles.add(tile(9 + index, index == 2 ? "minecraft:saddle" : "minecraft:bone", names[index], roles[index], "Pets", false, null,
                    TileRole.ENTRY, clicks));
            bars.put(9 + index, health[index]);
        }
        return new PanelView(6, 1, "One Mind", 3, PanelLayout.LIST, null, List.of("Taming"), tiles, new PanelDress("adapt:taming", bars));
    }

    private static PanelView form() {
        List<TileAction> toggle = List.of(new TileAction(ClickKind.LEFT, "Toggle"));
        List<PanelTile> tiles = new ArrayList<>();
        tiles.add(new PanelTile(4, IconRef.item("minecraft:feather"), 1, "Agility", List.of("§7How Agility behaves for you."), false, null,
                TileRole.HEADER, "", "", null, List.of()));
        tiles.add(tile(10, "minecraft:lever", "Wall jump", "", "Movement", false, TileHint.of(HintKind.TOGGLE, "ON"), TileRole.SETTING, toggle));
        tiles.add(tile(11, "minecraft:lever", "Super jump while sneaking near ledges", "", "Movement", false,
                TileHint.of(HintKind.TOGGLE, "OFF"), TileRole.SETTING, toggle));
        tiles.add(tile(12, "minecraft:clock", "Sprint boost", "", "Movement", false,
                new TileHint(HintKind.NUMBER, "3", true, List.of(), 0D, 5D, 1D), TileRole.SETTING, List.of()));
        tiles.add(tile(13, "minecraft:compass", "Particles", "", "Effects", false,
                new TileHint(HintKind.CHOICE, "Few", true, List.of("None", "Few", "All"), null, null, null), TileRole.SETTING, List.of()));
        tiles.add(tile(14, "minecraft:name_tag", "Title", "", "Effects", false,
                new TileHint(HintKind.TEXT, "Swift", true, List.of(), null, null, null), TileRole.SETTING, List.of()));
        tiles.add(tile(15, "minecraft:barrier", "Reset", "", "Effects", false, TileHint.of(HintKind.DESTRUCTIVE, "Reset"), TileRole.ACTION,
                List.of(new TileAction(ClickKind.LEFT, ""))));
        tiles.add(ThemedPanelScreenTest.navigation(45, "back"));
        return new PanelView(7, 1, "Settings", 6, PanelLayout.FORM, null, List.of("Agility"), tiles, new PanelDress("adapt:agility", Map.of()));
    }

    private static void write(Path file, PageTone tone, int width, int height, PanelView view) throws IOException {
        PageTone.show(tone);
        RasterTextures files = new RasterTextures(ThemedPanelPreviewTest::read);
        UiSpriteCache sprites = new UiSpriteCache(files);
        ScreenFixture fixture = new ScreenFixture(width, height, 2.0, PreviewSamples.catalog(), PreviewSamples.player(), true);
        fixture.router.themes().setReducedMotion(true);
        PanelScreens screens = new PanelScreens(fixture.host, new ThemedPanelScreenTest.Recorder(), fixture.clock.motion(), fixture.router);
        screens.open(view);
        fixture.clock.advance(KitScreen.OPEN_MILLIS * 4);
        png(file, tone, width, height, (KitScreen) fixture.host.current(), files, sprites);
    }

    /** Draws {@code screen} through the pack's raster with its text and item icons laid over, {@link #SCALE} times, as a PNG. */
    static void png(Path file, PageTone tone, int width, int height, KitScreen screen, RasterTextures files, UiSpriteCache sprites)
            throws IOException {
        Raster raster = new Raster(width, height);
        RasterDraw draw = new RasterDraw(raster, sprites, files);
        screen.render(draw, -1000, -1000, 0.0F);
        raster.clear();
        draw = new RasterDraw(raster, sprites, files);
        screen.render(draw, -1000, -1000, 0.0F);
        BufferedImage image = new BufferedImage(width * SCALE, height * SCALE, BufferedImage.TYPE_INT_ARGB);
        int backdrop = tone == PageTone.DARK ? 0xFF15171A : 0xFF6E7F8E;
        for (int y = 0; y < height * SCALE; y++) {
            for (int x = 0; x < width * SCALE; x++) {
                int pixel = raster.get(x / SCALE, y / SCALE);
                image.setRGB(x, y, over(pixel, backdrop));
            }
        }
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        for (RasterDraw.ItemCall item : draw.items()) {
            int size = (int) Math.round(16 * item.scale() * SCALE);
            BufferedImage texture = vanilla(item.itemId());
            if (texture != null) {
                graphics.drawImage(texture, item.x() * SCALE, item.y() * SCALE, item.x() * SCALE + size, item.y() * SCALE + size, 0, 0, 16, 16, null);
                continue;
            }
            graphics.setColor(new Color(0xFF000000 | (item.itemId().hashCode() & 0x7F7F7F) | 0x303030, true));
            graphics.fillRect(item.x() * SCALE + SCALE, item.y() * SCALE + SCALE, size - SCALE * 2, size - SCALE * 2);
        }
        Font font = new Font(Font.SANS_SERIF, Font.PLAIN, (int) Math.round(8.5 * SCALE));
        int[] palette = UiTheme.current().legacyColours();
        for (RasterDraw.TextCall text : draw.texts()) {
            RasterDraw.Clip clip = text.clip();
            if (clip != null) {
                graphics.setClip(clip.left() * SCALE, clip.top() * SCALE, (clip.right() - clip.left()) * SCALE, (clip.bottom() - clip.top()) * SCALE);
            }
            int x = text.x() * SCALE;
            for (LegacyRun run : LegacyRun.parse(text.text(), palette)) {
                graphics.setFont(font.deriveFont(run.bold() ? Font.BOLD : Font.PLAIN, (float) (font.getSize() * text.scale())));
                int color = run.color() == 0 ? text.color() : run.color();
                graphics.setColor(new Color(0xFF000000 | color, true));
                graphics.drawString(run.text(), x, (int) Math.round((text.y() + 7 * text.scale()) * SCALE));
                x += graphics.getFontMetrics().stringWidth(run.text());
            }
            graphics.setClip(null);
        }
        graphics.dispose();
        ImageIO.write(image, "png", file.toFile());
    }

    /**
     * The item's texture from the client jar {@code adapt.pack.vanilla} names (its item texture, else its block's side or
     * top), or null without the jar or the texture; items then draw as coloured squares.
     */
    private static BufferedImage vanilla(String itemId) {
        String jar = System.getProperty("adapt.pack.vanilla");
        int colon = itemId.indexOf(':');
        if (jar == null || colon < 0) {
            return null;
        }
        try (ZipFile zip = new ZipFile(jar)) {
            for (String folder : List.of("item", "block")) {
                for (String suffix : List.of("", "_side", "_top")) {
                    ZipEntry entry = zip.getEntry("assets/" + itemId.substring(0, colon) + "/textures/" + folder + "/" + itemId.substring(colon + 1)
                            + suffix + ".png");
                    if (entry != null) {
                        try (InputStream stream = zip.getInputStream(entry)) {
                            return ImageIO.read(stream);
                        }
                    }
                }
            }
            return null;
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static int over(int pixel, int backdrop) {
        int alpha = pixel >>> 24;
        if (alpha == 255) {
            return pixel;
        }
        int red = (((pixel >> 16) & 0xFF) * alpha + ((backdrop >> 16) & 0xFF) * (255 - alpha)) / 255;
        int green = (((pixel >> 8) & 0xFF) * alpha + ((backdrop >> 8) & 0xFF) * (255 - alpha)) / 255;
        int blue = ((pixel & 0xFF) * alpha + (backdrop & 0xFF) * (255 - alpha)) / 255;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    static byte[] read(String id) {
        try (InputStream stream = ThemedPanelPreviewTest.class.getResourceAsStream("/assets/" + id.replace(':', '/'))) {
            return stream == null ? null : stream.readAllBytes();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
}
