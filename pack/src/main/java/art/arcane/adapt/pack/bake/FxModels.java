package art.arcane.adapt.pack.bake;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.pack.raster.Raster;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The effect models item displays show to players who loaded the pack: the client mod's world meshes (shells, flat
 * rings, hoops, cards and beams) baked as item models over the same textures, {@code textures/fx} of the client's
 * assets (see {@link PackPixels}). Each is item model {@code adapt:fx/<name>}, one block in radius or height so a display's scale sizes it,
 * tinted by the item's firework colour. A model that fades also has {@code <name>_f1} and {@code <name>_f2}, drawn
 * weaker.
 * <p>
 * A shell is cut into flat facets. Its texture is drawn again per shell with every facet's rows narrowed to the
 * facet's true outline, so the facets meet without gaps or doubled edges. Inward faces come before outward ones, and
 * an inner layer between them, so the far side blends under the near side.
 */
public final class FxModels {
    public static final String NAMESPACE = "adapt";
    public static final String ROOT = "fx/";
    /** Alpha of a fading model's two weaker copies. */
    static final double[] FADES = {0.55D, 0.22D};
    private static final double TAU = Math.PI * 2D;
    private static final double CENTRE = 8D;
    private static final double UNIT = 16D;
    private static final int RINGS = 12;
    private static final int FACET_PIXELS = 16;
    private static final List<Shape> SHAPES = shapes();

    private FxModels() {
    }

    /** One shell layer: its texture, alpha, and radius as a share of the model's. */
    record Layer(String texture, double alpha, double radius) {
    }

    private sealed interface Shape permits Shell, Disc, Band, Card, Solid {
        String name();

        boolean fades();
    }

    /**
     * A sphere of {@code layers}, outermost first, each tiled {@code tiles} times round and half that pole to pole; or
     * with {@code dome} its upper half alone, the texture run once from crown to rim.
     */
    private record Shell(String name, int tiles, int segments, boolean dome, boolean fades, List<Layer> layers) implements Shape {
        private int rings() {
            return dome ? RINGS / 2 : RINGS;
        }

        /** Whole textures from the top of the shell to its last ring. */
        private double rows() {
            return dome ? 1D : tiles / 2D;
        }
    }

    /**
     * A flat ring from {@code inner} (a share of its radius) out, the texture run {@code repeat} times round it and
     * drawn {@code gain} times as strong.
     */
    private record Disc(String name, String texture, double inner, int repeat, double gain, boolean fades) implements Shape {
        private Disc(String name, String texture, double inner, int repeat, boolean fades) {
            this(name, texture, inner, repeat, 1D, fades);
        }
    }

    /** An upright hoop one block tall, the texture run {@code repeat} times round it. */
    private record Band(String name, String texture, int repeat, boolean fades) implements Shape {
    }

    /** The texture on an upright quad one block tall; {@code crossed} adds a second at right angles, {@code flat} lays it down. */
    private record Card(String name, String texture, boolean crossed, boolean flat, boolean fades) implements Shape {
    }

    private record Solid(FxPiece piece) implements Shape {
        public String name() {
            return piece.look().modelName();
        }

        public boolean fades() {
            return true;
        }
    }

    private static List<Shape> shapes() {
        List<Shape> list = new ArrayList<>();
        for (int tiles : new int[]{2, 4, 8}) {
            int segments = tiles == 8 ? 32 : 24;
            list.add(new Shell("stasis_t" + tiles, tiles, segments, false, true,
                    List.of(new Layer("stasis_glint", 0.9D, 1D), new Layer("stasis_shell", 0.85D, 0.995D))));
            list.add(new Shell("sand_t" + tiles, tiles, segments, false, true, List.of(new Layer("suspended_sand", 0.95D, 1D))));
            list.add(new Shell("blood_t" + tiles, tiles, segments, false, true,
                    List.of(new Layer("blood_globe", 0.8D, 1D), new Layer("blood_drip", 0.9D, 0.985D))));
            list.add(new Shell("veil_t" + tiles, tiles, segments, false, true, List.of(new Layer("veil", 0.9D, 1D))));
        }
        list.add(new Shell("ward_t2", 2, 24, false, true, List.of(new Layer("gear_ward", 0.9D, 1D))));
        list.add(new Shell("hour_cage", 12, 24, true, true, List.of(new Layer("hour_ribs", 1D, 1D))));
        list.add(new Disc("rune_ring", "rune_band", 0.66D, 3, true));
        list.add(new Disc("rune_ring_wide", "rune_band", 0.84D, 6, true));
        list.add(new Disc("glyph_ring", "glyph_ring", 0.7D, 3, true));
        list.add(new Disc("time_dial", "time_dial", 0.816D, 12, true));
        list.add(new Disc("time_hand", "time_hand", 0.1D, 1, true));
        list.add(new Disc("hour_dial", "hour_dial", 0.633D, 12, true));
        list.add(new Disc("hour_hand", "hour_hand", 0.1D, 1, true));
        list.add(new Disc("edge_ring", "edge_ring", 0.88D, 4, true));
        list.add(new Disc("wave_ring", "wave", 0.8D, 4, true));
        list.add(new Disc("gate_ring", "gate_ring", 0.8D, 4, true));
        list.add(new Disc("blueprint_ring", "blueprint", 0.8D, 6, true));
        list.add(new Disc("ember_ring", "ember", 0.82D, 4, true));
        list.add(new Disc("foam_ring", "foam", 0.82D, 4, true));
        list.add(new Disc("gust_ring", "gust", 0.6D, 3, true));
        list.add(new Disc("shock_ring", "gear_shock", 0.6D, 2, 2.5D, true));
        list.add(new Band("light_rise", "light_rise", 4, true));
        list.add(new Band("rune_hoop", "rune_band", 3, true));
        list.add(new Band("glyph_hoop", "glyph_ring", 3, true));
        list.add(new Band("gate_coil", "gate_coil", 4, true));
        list.add(new Band("flame_hoop", "gear_flame", 2, true));
        list.add(new Band("soul_hoop", "gear_soulflame", 2, true));
        list.add(new Band("splash_hoop", "gear_splash", 2, true));
        list.add(new Band("swirl_hoop", "gear_swirl", 2, true));
        list.add(new Band("hour_ribs", "hour_ribs", 6, true));
        for (PackLook look : PackLook.values()) {
            if (look.modelName().startsWith("flight_")) {
                list.add(new Card(look.modelName(), look.modelName(), false, false, true));
            }
        }
        list.add(new Card("star", "star", false, false, true));
        list.add(new Card("impact", "impact", false, false, true));
        list.add(new Card("glyph", "glyph", false, false, true));
        list.add(new Card("rift_tear", "rift_tear", false, false, true));
        list.add(new Card("rift_crack", "rift_crack", true, false, true));
        list.add(new Card("fracture", "fracture", true, false, true));
        list.add(new Card("beam", "beam", true, false, true));
        list.add(new Card("bolt", "bolt", true, false, true));
        list.add(new Card("tether", "tether", true, false, true));
        list.add(new Card("streak", "streak", true, false, true));
        list.add(new Card("strand", "strand", true, false, true));
        list.add(new Card("rift_thread", "rift_thread", true, false, true));
        list.add(new Card("flame", "flame", true, false, true));
        list.add(new Card("soul_flame", "soul_flame", true, false, true));
        list.add(new Card("ripple", "ripple", false, true, true));
        list.add(new Card("crack", "crack", false, true, true));
        list.add(new Card("range_curtain", "range_curtain", false, false, true));
        list.add(new Card("range_edge", "range_edge", false, false, true));
        list.add(new Card("range_corner", "range_corner", false, false, true));
        for (FxPiece piece : FxPiece.values()) {
            list.add(new Solid(piece));
        }
        return List.copyOf(list);
    }

    /** Every model name, weaker copies included, in the order written. */
    public static List<String> names() {
        List<String> names = new ArrayList<>();
        for (Shape shape : SHAPES) {
            names.add(shape.name());
            if (shape.fades()) {
                for (int step = 1; step <= FADES.length; step++) {
                    names.add(shape.name() + "_f" + step);
                }
            }
        }
        return names;
    }

    /** Writes every model, its item definition and its textures; a weaker copy is its model's child with its own textures. */
    static void write(PackFiles out) {
        Map<String, Raster> sources = new TreeMap<>();
        for (Shape shape : SHAPES) {
            int copies = shape.fades() ? FADES.length : 0;
            for (int step = 0; step <= copies; step++) {
                String name = step == 0 ? shape.name() : shape.name() + "_f" + step;
                double strength = step == 0 ? 1D : FADES[step - 1];
                JsonObject model = switch (shape) {
                    case Shell shell -> shell(out, sources, shell, name, strength);
                    case Disc disc -> disc(out, sources, disc, name, strength);
                    case Band band -> band(out, sources, band, name, strength);
                    case Solid solid -> solid(out, sources, solid, name, strength);
                    case Card card -> card(out, sources, card, name, strength);
                };
                if (step > 0) {
                    model.remove("elements");
                    model.addProperty("parent", NAMESPACE + ":item/" + ROOT + shape.name());
                }
                out.put("assets/" + NAMESPACE + "/models/item/" + ROOT + name + ".json", model.toString().getBytes(StandardCharsets.UTF_8));
                item(out, name);
            }
        }
    }

    private static void item(PackFiles out, String name) {
        JsonObject tint = new JsonObject();
        tint.addProperty("type", "minecraft:firework");
        tint.addProperty("default", -1);
        JsonArray tints = new JsonArray();
        tints.add(tint);
        JsonObject inner = new JsonObject();
        inner.addProperty("type", "minecraft:model");
        inner.addProperty("model", NAMESPACE + ":item/" + ROOT + name);
        inner.add("tints", tints);
        JsonObject definition = new JsonObject();
        definition.add("model", inner);
        out.put("assets/" + NAMESPACE + "/items/" + ROOT + name + ".json", PackJson.json(definition));
    }

    private static JsonObject shell(PackFiles out, Map<String, Raster> sources, Shell shell, String name, double strength) {
        JsonObject textures = new JsonObject();
        JsonArray elements = new JsonArray();
        List<Layer> layers = shell.layers();
        for (int index = 0; index < layers.size(); index++) {
            Layer layer = layers.get(index);
            String key = "l" + index;
            Raster drawn = shellTexture(source(sources, layer.texture()), shell.tiles(), shell.segments(), shell.rings(), shell.rows(),
                    layer.alpha() * strength);
            textures.addProperty(key, texture(out, name + "_" + key, drawn));
        }
        // Far side first: outer layers' inward faces, then inner layers', then outward faces from the inside out.
        for (int index = 0; index < layers.size(); index++) {
            facets(elements, shell, layers.get(index).radius(), "#l" + index, false);
        }
        for (int index = layers.size() - 1; index >= 0; index--) {
            facets(elements, shell, layers.get(index).radius(), "#l" + index, true);
        }
        textures.addProperty("particle", "#l0");
        return model(textures, elements);
    }

    /** One ring of facets per latitude step, facing out or in. */
    private static void facets(JsonArray elements, Shell shell, double radius, String texture, boolean outward) {
        int segments = shell.segments();
        double reach = UNIT * radius;
        double step = Math.PI / RINGS;
        double height = 2D * reach * Math.sin(step / 2D);
        double depth = reach * Math.cos(step / 2D);
        for (int ring = 0; ring < shell.rings(); ring++) {
            double wide = Math.max(Math.sin(step * ring), Math.sin(step * (ring + 1)));
            double width = 2D * wide * reach * Math.tan(Math.PI / segments);
            double elevation = 90D - Math.toDegrees(step * (ring + 0.5D));
            for (int segment = 0; segment < segments; segment++) {
                JsonObject element = new JsonObject();
                element.add("from", PackJson.vector(CENTRE - width / 2D, CENTRE - height / 2D, CENTRE + depth));
                element.add("to", PackJson.vector(CENTRE + width / 2D, CENTRE + height / 2D, CENTRE + depth));
                element.add("rotation", rotation(-elevation, turn(segment, segments)));
                element.addProperty("shade", false);
                JsonObject faces = new JsonObject();
                faces.add(outward ? "south" : "north", face(texture, 16D * segment / segments, 16D * ring / shell.rings(),
                        16D * (segment + 1) / segments, 16D * (ring + 1) / shell.rings()));
                element.add("faces", faces);
                elements.add(element);
            }
        }
    }

    /**
     * {@code source} laid out one cell per facet, {@code rings} rings down from the top with {@code rows} textures over
     * them: each row narrowed to the facet's outline at that height and clear outside it, fading out toward a pole
     * where the tiles pinch.
     */
    static Raster shellTexture(Raster source, int tiles, int segments, int rings, double rows, double alpha) {
        int rowPixels = Math.max(8, Math.min(32, (int) Math.round(source.height() * rows / rings)));
        Raster out = new Raster(segments * FACET_PIXELS, rings * rowPixels);
        double step = Math.PI / RINGS;
        for (int y = 0; y < out.height(); y++) {
            int ring = y / rowPixels;
            double along = ((y % rowPixels) + 0.5D) / rowPixels;
            double top = Math.sin(step * ring);
            double bottom = Math.sin(step * (ring + 1));
            double share = (top + (bottom - top) * along) / Math.max(top, bottom);
            double down = (ring + along) / RINGS;
            double pole = Math.min(1D, Math.min(down, 1D - down) * 16D / 3D);
            for (int x = 0; x < out.width(); x++) {
                int segment = x / FACET_PIXELS;
                double across = ((x % FACET_PIXELS) + 0.5D) / FACET_PIXELS - 0.5D;
                if (Math.abs(across) > share / 2D + 0.5D / FACET_PIXELS) {
                    continue;
                }
                double u = (segment + 0.5D + across / share) / segments * tiles;
                double v = (ring + along) / rings * rows * 0.999D;
                out.set(x, y, scaled(sample(source, u, v), alpha * pole));
            }
        }
        return out;
    }

    private static JsonObject disc(PackFiles out, Map<String, Raster> sources, Disc disc, String name, double strength) {
        Raster source = source(sources, disc.texture());
        int size = Math.max(64, Math.min(256, Integer.highestOneBit((int) Math.ceil(source.width() * disc.repeat() / Math.PI) - 1) << 1));
        Raster drawn = new Raster(size, size);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = (x + 0.5D) / size * 2D - 1D;
                double dy = (y + 0.5D) / size * 2D - 1D;
                double reach = Math.sqrt(dx * dx + dy * dy);
                if (reach > 1D || reach < disc.inner()) {
                    continue;
                }
                double angle = Math.atan2(dy, dx) / TAU;
                drawn.set(x, y, scaled(sample(source, (angle + 1D) * disc.repeat(), (reach - disc.inner()) / (1D - disc.inner()) * 0.999D),
                        strength * disc.gain()));
            }
        }
        JsonObject textures = new JsonObject();
        textures.addProperty("t", texture(out, name, drawn));
        textures.addProperty("particle", "#t");
        JsonArray elements = new JsonArray();
        elements.add(plane(new double[]{CENTRE - UNIT, CENTRE, CENTRE - UNIT}, new double[]{CENTRE + UNIT, CENTRE, CENTRE + UNIT}, null,
                "down", "up"));
        return model(textures, elements);
    }

    private static JsonObject band(PackFiles out, Map<String, Raster> sources, Band band, String name, double strength) {
        Raster source = source(sources, band.texture());
        JsonObject textures = new JsonObject();
        textures.addProperty("t", texture(out, band.texture() + suffix(name, band.name()), faded(source, strength)));
        textures.addProperty("particle", "#t");
        int segments = 24;
        double width = 2D * UNIT * Math.tan(Math.PI / segments);
        JsonArray elements = new JsonArray();
        for (String side : new String[]{"north", "south"}) {
            for (int segment = 0; segment < segments; segment++) {
                double from = (double) segment * band.repeat() / segments;
                double left = from - Math.floor(from);
                JsonObject element = new JsonObject();
                element.add("from", PackJson.vector(CENTRE - width / 2D, 0D, CENTRE + UNIT));
                element.add("to", PackJson.vector(CENTRE + width / 2D, UNIT, CENTRE + UNIT));
                element.add("rotation", rotation(0D, turn(segment, segments)));
                element.addProperty("shade", false);
                JsonObject faces = new JsonObject();
                faces.add(side, face("#t", 16D * left, 0D, 16D * (left + (double) band.repeat() / segments), 16D));
                element.add("faces", faces);
                elements.add(element);
            }
        }
        return model(textures, elements);
    }

    private static JsonObject solid(PackFiles out, Map<String, Raster> sources, Solid solid, String name, double strength) {
        JsonObject textures = new JsonObject();
        textures.addProperty("t", texture(out, "chisel" + suffix(name, solid.name()), faded(source(sources, "chisel"), strength)));
        textures.addProperty("particle", "#t");
        JsonArray elements = new JsonArray();
        for (FxPiece.Cut cut : solid.piece().cuts()) {
            JsonObject box = plane(new double[]{cut.from().x(), cut.from().y(), cut.from().z()},
                    new double[]{cut.to().x(), cut.to().y(), cut.to().z()}, null, "north", "south", "east", "west", "up", "down");
            box.addProperty("shade", true);
            elements.add(box);
        }
        return model(textures, elements);
    }

    private static JsonObject card(PackFiles out, Map<String, Raster> sources, Card card, String name, double strength) {
        Raster source = source(sources, card.texture());
        if (card.name().equals("rift_tear")) {
            source = tear(source);
        }
        JsonObject textures = new JsonObject();
        textures.addProperty("t", texture(out, card.texture() + suffix(name, card.name()), faded(source, strength)));
        textures.addProperty("particle", "#t");
        JsonArray elements = new JsonArray();
        if (card.flat()) {
            elements.add(plane(new double[]{CENTRE - UNIT, CENTRE, CENTRE - UNIT}, new double[]{CENTRE + UNIT, CENTRE, CENTRE + UNIT},
                    null, "down", "up"));
            return model(textures, elements);
        }
        double half = Math.min(24D, UNIT * source.width() / source.height() / 2D);
        double[] from = {CENTRE - half, 0D, CENTRE};
        double[] to = {CENTRE + half, UNIT, CENTRE};
        elements.add(plane(from, to, null, "north", "south"));
        if (card.crossed()) {
            elements.add(plane(from, to, rotation(0D, 90D), "north", "south"));
        }
        return model(textures, elements);
    }

    /** A rectangular item needs the taper that the client mesh supplies with its vertices. Keep both bright edges. */
    private static Raster tear(Raster strip) {
        Raster result = new Raster(strip.width(), strip.height());
        for (int y = 0; y < strip.height(); y++) {
            double height = (y + 0.5D) / strip.height();
            double span = 1D - Math.abs(2D * height - 1D);
            int width = Math.max(1, (int) Math.round(strip.width() * Math.pow(span, 0.76D)));
            int start = (strip.width() - width) / 2;
            if (start > 0 && (y / 4) % 3 == 1) {
                start += height < 0.5D ? 1 : -1;
            }
            for (int x = 0; x < width; x++) {
                int u = width == 1 ? 0 : (int) Math.round(x * (strip.width() - 1D) / (width - 1D));
                result.set(start + x, y, strip.get(u, y));
            }
        }
        return result;
    }

    private static String suffix(String name, String base) {
        return name.substring(base.length());
    }

    private static JsonObject plane(double[] from, double[] to, JsonObject rotation, String... sides) {
        JsonObject element = new JsonObject();
        element.add("from", PackJson.vector(from));
        element.add("to", PackJson.vector(to));
        if (rotation != null) {
            element.add("rotation", rotation);
        }
        element.addProperty("shade", false);
        JsonObject faces = new JsonObject();
        for (String side : sides) {
            faces.add(side, face("#t", 0D, 0D, 16D, 16D));
        }
        element.add("faces", faces);
        return element;
    }

    private static JsonObject face(String texture, double left, double top, double right, double bottom) {
        JsonObject face = new JsonObject();
        face.add("uv", PackJson.vector(left, top, right, bottom));
        face.addProperty("texture", texture);
        face.addProperty("tintindex", 0);
        return face;
    }

    /** Tilts about x, then turns about y, both round the model's centre. */
    private static JsonObject rotation(double x, double y) {
        JsonObject rotation = new JsonObject();
        rotation.add("origin", PackJson.vector(CENTRE, CENTRE, CENTRE));
        rotation.addProperty("x", round(x));
        rotation.addProperty("y", round(y));
        rotation.addProperty("z", 0D);
        return rotation;
    }

    private static double turn(int segment, int segments) {
        double degrees = 360D * segment / segments;
        return degrees > 180D ? degrees - 360D : degrees;
    }

    private static double round(double value) {
        return Math.round(value * 10_000D) / 10_000D;
    }

    private static JsonObject model(JsonObject textures, JsonArray elements) {
        JsonObject model = new JsonObject();
        model.add("textures", textures);
        model.add("elements", elements);
        return model;
    }

    /** Writes {@code drawn} as item texture {@code fx/<name>} and returns its id. */
    private static String texture(PackFiles out, String name, Raster drawn) {
        String path = "assets/" + NAMESPACE + "/textures/item/" + ROOT + name + ".png";
        if (!out.has(path)) {
            out.put(path, drawn.png());
        }
        return NAMESPACE + ":item/" + ROOT + name;
    }

    private static Raster faded(Raster source, double strength) {
        if (strength >= 1D) {
            return source;
        }
        Raster out = new Raster(source.width(), source.height());
        for (int y = 0; y < source.height(); y++) {
            for (int x = 0; x < source.width(); x++) {
                out.set(x, y, scaled(source.get(x, y), strength));
            }
        }
        return out;
    }

    /** The pixel at ({@code u}, {@code v}) in whole textures, both wrapping. */
    private static int sample(Raster source, double u, double v) {
        int x = (int) Math.floor((u - Math.floor(u)) * source.width());
        int y = (int) Math.floor((v - Math.floor(v)) * source.height());
        return source.get(Math.min(source.width() - 1, x), Math.min(source.height() - 1, y));
    }

    private static int scaled(int argb, double alpha) {
        int scaled = (int) Math.min(255L, Math.round((argb >>> 24) * Math.max(0D, alpha)));
        return scaled == 0 ? 0 : (scaled << 24) | (argb & 0xFFFFFF);
    }

    private static Raster source(Map<String, Raster> sources, String name) {
        return sources.computeIfAbsent(name, (String key) -> {
            Raster source = PackPixels.raster("fx/" + key);
            if (source == null) {
                throw new IllegalStateException("missing effect texture " + key);
            }
            return source;
        });
    }
}
