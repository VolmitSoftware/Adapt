package art.arcane.adapt.pack.bake;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.manifest.PackKeys;
import art.arcane.adapt.pack.raster.Raster;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Writes the design's fixed art and the paint the screens ask for by {@link PackArt} key: art pieces as item models drawn
 * at their offset from the slot, the items derived from them (blank, armed wash, seal marks, pips), the fixed pages as
 * glyph fonts through the page writer, and the paint font with every kit's crumb ribbon parts, maxed-row ornament and
 * Mutate face.
 */
final class ArtWriter {
    private static final String ART_TEXTURE = "item/adapt_ui/art/";
    private static final String ART_MODEL = "adapt_ui/art/";
    /** The wine wash over an armed button, as the design's mock draws it. */
    private static final int ARMED_WASH = 0x4DB2523F;
    private static final int ARMED_TICKS = 6;
    private static final int SEAL_GLINT_TICKS = 4;
    private static final int SEAL_REST_TICKS = 64;
    private static final int SEAL_ARMED_TICKS = 3;
    private static final double SEAL_FILL_ALPHA = 0.8;
    private static final String KIT_SPRITES = "adapt:gui/kit/";
    private static final String TOME_RIBBON = KIT_SPRITES + "ribbon";
    private static final int RIBBON_BORDER = 6;
    /** A list row's box height, which a maxed row's ornament is centred on. */
    private static final int BOX_HEIGHT = 17;
    private static final String MUTATE_BUTTON = "adapt:gui/kit/" + PackArt.BUTTON_PRIMARY;
    private static final int MUTATE_SLOTS = PackArt.FACES.get(PackArt.BUTTON_PRIMARY);
    private static final int MUTATE_BORDER = 4;
    static final int STACK_LAYERS = 3;

    private final PackFiles out;
    private final PageWriter pages;
    private final List<PackManifest.Art> art = new ArrayList<>();
    private final List<PackManifest.Paint> paint = new ArrayList<>();

    ArtWriter(PackFiles out, PageWriter pages) {
        this.out = out;
        this.pages = pages;
    }

    List<PackManifest.Art> art() {
        return art;
    }

    List<PackManifest.Paint> paint() {
        return paint;
    }

    /**
     * See {@link PackWriter#art}: the pieces as they are, then their dark variants under {@link PackKeys#dark} keys, each
     * piece's colours turned by {@link ToneRule#dark(int)} and its paper wells from {@code darkWells}.
     */
    void art(List<ArtPieces.Piece> pieces, InventoryWells wells, InventoryWells darkWells) {
        Map<String, Raster> light = new TreeMap<>();
        Map<String, Raster> dark = new TreeMap<>();
        for (ArtPieces.Piece piece : pieces) {
            Raster raster = Raster.decode(piece.png());
            light.put(piece.name(), raster);
            dark.put(piece.name(), ArtRules.dark(raster));
        }
        art(pieces, light, wells, "");
        derived("");
        art(pieces, dark, darkWells, PackKeys.DARK);
        derivedDark();
    }

    /** Writes each piece drawn as {@code drawn} gives it, every key and path behind {@code prefix}. */
    private void art(List<ArtPieces.Piece> pieces, Map<String, Raster> drawn, InventoryWells wells, String prefix) {
        for (ArtPieces.Piece piece : pieces) {
            String name = piece.name();
            Raster raster = drawn.get(name);
            if (name.startsWith("ledger/page_r")) {
                pages.glyphs(PackArt.TOME, prefix + PackArt.LEDGER + name.substring("ledger/page_r".length()), "ui/" + prefix + name, raster,
                        piece.offsetX(), piece.offsetY());
            } else if (name.equals("page/tome")) {
                pages.glyphs(PackArt.TOME, prefix + PackArt.SINGLE, "ui/" + prefix + "page/tome", raster, piece.offsetX(), piece.offsetY());
                if (wells != null) {
                    pages.glyphs(PackArt.TOME, prefix + PackArt.FALLBACK, "ui/" + prefix + "page/tome_fallback",
                            wells.over(raster, piece.offsetX(), piece.offsetY()), piece.offsetX(), piece.offsetY());
                }
            } else if (name.startsWith("tooltip/")) {
                out.tooltipStyle(PackWriter.NAMESPACE, prefix + name.substring("tooltip/".length()), raster);
            } else if (!name.startsWith(PackArt.FOOT_FACE_ART)) {
                boolean fill = name.startsWith("seal/fill_");
                String texture = texture(prefix + name, fill ? ArtRules.faded(raster, SEAL_FILL_ALPHA) : raster);
                artItem(prefix + name, piece.role(), List.of(new Layer(texture, piece.offsetX(), piece.offsetY(), piece.width(), piece.height(), fill)));
            }
        }
    }

    /**
     * {@link PackArt#STACK}: up to {@link #STACK_LAYERS} icons drawn over each other, layer {@code i}
     * picked by custom model data string {@code i} (an icon's sprite id) and tinted by custom model data colour {@code i},
     * from the model drawing each sprite in {@code icons}.
     */
    void stack(Map<String, String> icons) {
        if (icons.isEmpty()) {
            return;
        }
        JsonArray layers = new JsonArray();
        for (int index = 0; index < STACK_LAYERS; index++) {
            JsonArray cases = new JsonArray();
            for (Map.Entry<String, String> icon : icons.entrySet()) {
                JsonObject tint = new JsonObject();
                tint.addProperty("type", "minecraft:custom_model_data");
                tint.addProperty("index", index);
                tint.addProperty("default", -1);
                JsonArray tints = new JsonArray();
                tints.add(tint);
                JsonObject model = new JsonObject();
                model.addProperty("type", "minecraft:model");
                model.addProperty("model", icon.getValue());
                model.add("tints", tints);
                JsonObject when = new JsonObject();
                when.addProperty("when", icon.getKey());
                when.add("model", model);
                cases.add(when);
            }
            JsonObject empty = new JsonObject();
            empty.addProperty("type", "minecraft:empty");
            JsonObject layer = new JsonObject();
            layer.addProperty("type", "minecraft:select");
            layer.addProperty("property", "minecraft:custom_model_data");
            layer.addProperty("index", index);
            layer.add("cases", cases);
            layer.add("fallback", empty);
            layers.add(layer);
        }
        JsonObject composite = new JsonObject();
        composite.addProperty("type", "minecraft:composite");
        composite.add("models", layers);
        JsonObject definition = new JsonObject();
        definition.add("model", composite);
        String path = "adapt_ui/" + PackArt.STACK;
        out.put("assets/" + PackWriter.NAMESPACE + "/items/" + path + ".json", PackJson.json(definition));
        art.add(new PackManifest.Art(PackArt.STACK, "icons stacked by custom model data strings and tinted by its colours",
                PackWriter.NAMESPACE + ":" + path, 0, 0, 16, 16));
    }

    /** The items the screens ask for that are not one design piece each: see {@link PackArt#items()}. */
    private void derived(String prefix) {
        blank();
        Raster wash = new Raster(18, 18);
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 18; x++) {
                wash.set(x, y, ARMED_WASH);
            }
        }
        String armed = animated(PackArt.ARMED, List.of(wash, new Raster(18, 18)), new int[][]{{0, ARMED_TICKS}, {1, ARMED_TICKS}});
        artItem(PackArt.ARMED, "armed button wash", List.of(new Layer(armed, -1, -1, 18, 18, false)));
        seals(prefix);
        pips(prefix);
    }

    /**
     * The dark variants of the derived items that differ on dark paper: the seal marks and the pips. The blank item and the
     * armed wash are the same on either paper.
     */
    private void derivedDark() {
        seals(PackKeys.DARK);
        pips(PackKeys.DARK);
    }

    private void seals(String prefix) {
        List<Raster> marks = new ArrayList<>();
        for (int frame = 0; frame <= 4; frame++) {
            marks.add(Raster.decode(out.get("assets/" + PackWriter.NAMESPACE + "/textures/" + ART_TEXTURE + prefix + "seal/mark_" + frame + ".png")));
        }
        String idle = animated(prefix + PackArt.SEAL_IDLE, marks, new int[][]{{1, SEAL_GLINT_TICKS}, {2, SEAL_GLINT_TICKS}, {3, SEAL_GLINT_TICKS},
                {4, SEAL_GLINT_TICKS}, {0, SEAL_REST_TICKS}});
        artItem(prefix + PackArt.SEAL_IDLE, "seal mark resting", List.of(new Layer(idle, -3, -3, 22, 22, false)));
        String glint = animated(prefix + PackArt.SEAL_ARMED, marks.subList(1, 5), new int[][]{{0, SEAL_ARMED_TICKS}, {1, SEAL_ARMED_TICKS},
                {2, SEAL_ARMED_TICKS}, {3, SEAL_ARMED_TICKS}});
        artItem(prefix + PackArt.SEAL_ARMED, "seal mark armed", List.of(new Layer(glint, -3, -3, 22, 22, false)));
    }

    private void pips(String prefix) {
        String fill = PackWriter.NAMESPACE + ":" + ART_TEXTURE + prefix + "pip/fill";
        String ring = PackWriter.NAMESPACE + ":" + ART_TEXTURE + prefix + "pip/ring";
        for (String state : PackArt.PIP_STATES) {
            for (int level = 1; level <= PackArt.PIP_LEVELS; level++) {
                String key = PackArt.pip(state, level);
                List<Layer> layers = new ArrayList<>();
                if (state.equals(PackArt.PIP_LEARNED)) {
                    layers.add(new Layer(fill, 0, 0, 16, 16, true));
                }
                layers.add(new Layer(PackWriter.NAMESPACE + ":" + ART_TEXTURE + prefix + key, 0, 0, 16, 16, false));
                if (layers.size() > 1) {
                    artItem(prefix + key, "level pip " + state + " " + level + " over its tinted fill", layers);
                }
                layers.add(new Layer(ring, -1, -1, 18, 18, false));
                artItem(prefix + PackArt.pipRing(state, level), "level pip " + state + " " + level + " with the previewed-level ring", layers);
            }
        }
    }

    /** {@link PackArt#BLANK}: an item that draws nothing. */
    private void blank() {
        String path = ART_MODEL + PackArt.BLANK;
        JsonObject empty = new JsonObject();
        empty.addProperty("type", "minecraft:empty");
        JsonObject definition = new JsonObject();
        definition.add("model", empty);
        out.put("assets/" + PackWriter.NAMESPACE + "/items/" + path + ".json", PackJson.json(definition));
        art.add(new PackManifest.Art(PackArt.BLANK, "draws nothing", PackWriter.NAMESPACE + ":" + path, 0, 0, 16, 16));
    }

    /** One texture an art item shows: its box relative to the slot's corner, tinted by custom model data colour 0 or not. */
    private record Layer(String texture, int x, int y, int width, int height, boolean tinted) {
    }

    /** Writes art texture {@code name} and returns its id. */
    private String texture(String name, Raster raster) {
        out.put("assets/" + PackWriter.NAMESPACE + "/textures/" + ART_TEXTURE + name + ".png", raster.png());
        return PackWriter.NAMESPACE + ":" + ART_TEXTURE + name;
    }

    /** Writes the animated art texture {@code name}: {@code frames} played as {@code sequence} (frame index, ticks), and returns its id. */
    private String animated(String name, List<Raster> frames, int[][] sequence) {
        Raster first = frames.get(0);
        Raster strip = new Raster(first.width(), first.height() * frames.size());
        for (int index = 0; index < frames.size(); index++) {
            strip.paste(frames.get(index), 0, index * first.height());
        }
        String path = "assets/" + PackWriter.NAMESPACE + "/textures/" + ART_TEXTURE + name + ".png";
        out.put(path, strip.png());
        JsonObject animation = new JsonObject();
        animation.addProperty("width", first.width());
        animation.addProperty("height", first.height());
        animation.addProperty("frametime", 1);
        JsonArray steps = new JsonArray();
        for (int[] step : sequence) {
            JsonObject frame = new JsonObject();
            frame.addProperty("index", step[0]);
            frame.addProperty("time", step[1]);
            steps.add(frame);
        }
        animation.add("frames", steps);
        JsonObject meta = new JsonObject();
        meta.add("animation", animation);
        out.put(path + ".mcmeta", PackJson.json(meta));
        return PackWriter.NAMESPACE + ":" + ART_TEXTURE + name;
    }

    /**
     * The item {@code name} drawing {@code layers} in order: a generated model for one plain 16x16 layer on its slot,
     * otherwise flat elements under one GUI transform, oversized when they reach past the slot.
     */
    private void artItem(String name, String role, List<Layer> layers) {
        int x0 = Integer.MAX_VALUE;
        int y0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        int y1 = Integer.MIN_VALUE;
        boolean tinted = false;
        for (Layer layer : layers) {
            x0 = Math.min(x0, layer.x());
            y0 = Math.min(y0, layer.y());
            x1 = Math.max(x1, layer.x() + layer.width());
            y1 = Math.max(y1, layer.y() + layer.height());
            tinted |= layer.tinted();
        }
        boolean onSlot = x0 == 0 && y0 == 0 && x1 == 16 && y1 == 16;
        JsonObject model;
        if (onSlot && layers.size() == 1 && !tinted) {
            model = new JsonObject();
            model.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", layers.get(0).texture());
            model.add("textures", textures);
        } else {
            MotionItems.Area box = new MotionItems.Area(0, SlotGrid.x(0) + x0, SlotGrid.y(0) + y0, x1 - x0, y1 - y0);
            MotionItems.Transform transform = MotionItems.transform(0, List.of(box));
            JsonObject textures = new JsonObject();
            JsonArray elements = new JsonArray();
            for (int index = 0; index < layers.size(); index++) {
                Layer layer = layers.get(index);
                String key = "l" + index;
                textures.addProperty(key, layer.texture());
                if (!textures.has("particle")) {
                    textures.addProperty("particle", layer.texture());
                }
                MotionItems.Area area = new MotionItems.Area(index, SlotGrid.x(0) + layer.x(), SlotGrid.y(0) + layer.y(), layer.width(), layer.height());
                elements.add(PackJson.element(key, area, SlotGrid.x(0), SlotGrid.y(0), transform, 8 + (index * 0.01), layer.tinted()));
            }
            model = PackJson.flatModel(textures, elements, transform);
        }
        String modelPath = ART_MODEL + name;
        out.put("assets/" + PackWriter.NAMESPACE + "/models/item/" + modelPath + ".json", PackJson.json(model));
        String modelId = PackWriter.NAMESPACE + ":item/" + modelPath;
        out.item(PackWriter.NAMESPACE, modelPath, modelId, !onSlot, tinted);
        art.add(new PackManifest.Art(name, role, PackWriter.NAMESPACE + ":" + modelPath, x0, y0, x1 - x0, y1 - y0));
    }

    /** Each skill kit's paint by kit key: its crumb ribbon, its maxed-row ornament and its Mutate face; and the skinned pages' glyphs. */
    record KitPaint(TreeMap<String, Raster> ribbons, TreeMap<String, Raster> ornaments, TreeMap<String, MutateFace> mutateFaces,
                    List<SkinBake.Piece> skins) {
    }

    /** See {@link PackWriter#paint}; the tome's crumb ribbon is added to {@code kits}' ribbons. */
    void paint(List<PackArt.Paint> pieces, Function<String, byte[]> sprites, List<ArtPieces.Piece> artPieces, KitPaint kits) {
        Map<String, Raster> named = new TreeMap<>();
        for (ArtPieces.Piece piece : artPieces) {
            named.put(piece.name(), Raster.decode(piece.png()));
        }
        JsonArray providers = new JsonArray();
        int codepoint = PackWriter.FIRST_CODEPOINT;
        for (PackArt.Paint piece : pieces) {
            codepoint = paintGlyph(piece, ArtRules.paint(piece, sprites, named), codepoint, providers, "");
        }
        TreeMap<String, Raster> ribbons = kits.ribbons();
        byte[] tome = sprites.apply(TOME_RIBBON);
        if (tome != null) {
            ribbons.put(PackArt.TOME, KitBake.nine(tome, KitBake.RIBBON_WIDTH, KitBake.RIBBON_HEIGHT, RIBBON_BORDER));
        }
        for (Map.Entry<String, Raster> ribbon : ribbons.entrySet()) {
            for (PackArt.Paint part : ribbonParts(ribbon.getKey())) {
                codepoint = paintGlyph(part, ArtRules.ribbon(part, ribbon.getValue()), codepoint, providers, "");
            }
        }
        for (Map.Entry<String, Raster> ornament : kits.ornaments().entrySet()) {
            for (PackArt.Paint part : ornamentParts(ornament.getKey(), ornament.getValue())) {
                codepoint = paintGlyph(part, ornament.getValue(), codepoint, providers, "");
            }
        }
        byte[] primary = sprites.apply(MUTATE_BUTTON);
        if (primary != null) {
            Raster button = KitBake.nine(primary, MUTATE_SLOTS * 18, 18, MUTATE_BORDER);
            for (Map.Entry<String, MutateFace> face : kits.mutateFaces().entrySet()) {
                Raster drawn = face.getValue().draw(button);
                for (PackArt.Paint part : mutateParts(face.getKey())) {
                    codepoint = paintGlyph(part, drawn, codepoint, providers, "");
                }
            }
        }
        for (SkinBake.Piece skin : kits.skins()) {
            codepoint = paintGlyph(skin.paint(), skin.light(), codepoint, providers, "");
        }
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        out.put("assets/" + PackWriter.NAMESPACE + "/font/ui/paint.json", PackJson.json(font));
        darkPaint(pieces, sprites, named, kits.mutateFaces(), kits.skins());
    }

    /**
     * The paint font {@link PackWriter#DARK_PAINT_FONT}: each piece of the screen layout drawn on dark paper, from the dark
     * kit pieces and the design pieces turned by {@link ToneRule#dark(int)}, and each kit's Mutate face on the dark primary
     * button, and the skinned pages' dark glyphs, under their {@link PackKeys#dark} keys. The kits' ribbons and ornaments are
     * art and keep their light glyphs.
     */
    private void darkPaint(List<PackArt.Paint> pieces, Function<String, byte[]> sprites, Map<String, Raster> named,
                           TreeMap<String, MutateFace> mutateFaces, List<SkinBake.Piece> skins) {
        Map<String, Raster> darkNamed = new TreeMap<>();
        named.forEach((String name, Raster raster) -> darkNamed.put(name, ArtRules.dark(raster)));
        Function<String, byte[]> darkSprites = (String id) -> {
            byte[] dark = id.startsWith(KIT_SPRITES) ? sprites.apply(KIT_SPRITES + PackKeys.DARK + id.substring(KIT_SPRITES.length())) : null;
            return dark != null ? dark : sprites.apply(id);
        };
        JsonArray providers = new JsonArray();
        int codepoint = PackWriter.FIRST_CODEPOINT;
        for (PackArt.Paint piece : pieces) {
            Raster raster = PageTone.call(PageTone.DARK, () -> ArtRules.paint(piece, darkSprites, darkNamed));
            codepoint = paintGlyph(piece, raster, codepoint, providers, PackKeys.DARK);
        }
        byte[] primary = darkSprites.apply(MUTATE_BUTTON);
        if (primary != null) {
            Raster button = KitBake.nine(primary, MUTATE_SLOTS * 18, 18, MUTATE_BORDER);
            for (Map.Entry<String, MutateFace> face : mutateFaces.entrySet()) {
                Raster drawn = face.getValue().draw(button);
                for (PackArt.Paint part : mutateParts(face.getKey())) {
                    codepoint = paintGlyph(part, drawn, codepoint, providers, PackKeys.DARK);
                }
            }
        }
        for (SkinBake.Piece skin : skins) {
            codepoint = paintGlyph(skin.paint(), skin.dark(), codepoint, providers, PackKeys.DARK);
        }
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        out.put("assets/" + PackWriter.NAMESPACE + "/font/ui/paint_dark.json", PackJson.json(font));
    }

    /**
     * Writes {@code raster} as the glyph of paint {@code piece} at {@code codepoint}, in the dark paint font under its dark
     * key when {@code prefix} is {@link PackKeys#DARK}; returns the next free codepoint.
     */
    private int paintGlyph(PackArt.Paint piece, Raster raster, int codepoint, JsonArray providers, String prefix) {
        if (raster == null) {
            return codepoint;
        }
        List<StillTiles.Tile> tiles = StillTiles.slice(raster, piece.dx(), piece.y());
        if (tiles.size() != 1) {
            throw new IllegalStateException("paint " + piece.key() + " is " + tiles.size() + " glyphs");
        }
        StillTiles.Tile tile = tiles.get(0);
        boolean dark = !prefix.isEmpty();
        String folder = dark ? "font/ui/paint_dark/p" : "font/ui/paint/p";
        out.glyph(PackWriter.NAMESPACE, folder + (codepoint - PackWriter.FIRST_CODEPOINT) + ".png", codepoint, tile, providers);
        paint.add(new PackManifest.Paint(prefix + piece.key(), dark ? PackWriter.DARK_PAINT_FONT : PackWriter.PAINT_FONT, codepoint, tile.x(),
                tile.y(), tile.width(), tile.height(), tile.advance()));
        return codepoint + 1;
    }

    /** The parts of {@code kit}'s crumb ribbon: its head, its middle in runs of every segment width, and its tail. */
    static List<PackArt.Paint> ribbonParts(String kit) {
        List<PackArt.Paint> parts = new ArrayList<>();
        parts.add(new PackArt.Paint(PackArt.ribbonHead(kit), PackArt.Kind.ART, "head", PackArt.RIBBON_HEAD, KitBake.RIBBON_HEIGHT, PackArt.RIBBON_Y, 0));
        for (int power = 0; power < PackArt.SEGMENT_POWERS; power++) {
            parts.add(new PackArt.Paint(PackArt.ribbonBody(kit, 1 << power), PackArt.Kind.ART, "body", 1 << power, KitBake.RIBBON_HEIGHT,
                    PackArt.RIBBON_Y, 0));
        }
        parts.add(new PackArt.Paint(PackArt.ribbonTail(kit), PackArt.Kind.ART, "tail", PackArt.RIBBON_TAIL, KitBake.RIBBON_HEIGHT, PackArt.RIBBON_Y, 0));
        return parts;
    }

    /** {@code kit}'s ornament on every slot row: centred on the row's box, drawn left of its anchor. */
    static List<PackArt.Paint> ornamentParts(String kit, Raster ornament) {
        List<PackArt.Paint> parts = new ArrayList<>();
        for (int rowY : PackArt.ROWS) {
            parts.add(new PackArt.Paint(PackArt.ornament(kit, rowY), PackArt.Kind.ART, "ornament", ornament.width(), ornament.height(),
                    rowY + ((BOX_HEIGHT - ornament.height()) / 2), -ornament.width()));
        }
        return parts;
    }

    /** {@code kit}'s Mutate face under a run of slots on every slot row, placed as {@link PackArt#face} pieces are. */
    static List<PackArt.Paint> mutateParts(String kit) {
        List<PackArt.Paint> parts = new ArrayList<>();
        for (int rowY : PackArt.ROWS) {
            parts.add(new PackArt.Paint(PackArt.face(PackArt.mutate(kit), rowY), PackArt.Kind.NINE, MUTATE_BUTTON, MUTATE_SLOTS * 18, 18, rowY - 1, -1));
        }
        return parts;
    }
}
