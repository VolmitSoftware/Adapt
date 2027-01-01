package art.arcane.adapt.pack.bake;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.manifest.PackKeys;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Assembles the pack from baked kits and icons: {@code pack.mcmeta}, the space font, the client's "Inventory"
 * label blanked in every locale, the text row fonts, each
 * kit layout's glyph font and textures, the animated slot items, the icon items, the fixed art and paint the screens
 * ask for by their {@link PackArt} keys, and the manifest. Files are kept sorted
 * by path and every JSON and PNG is written the same way each time, so the same input gives the same bytes and zip.
 */
public final class PackWriter {
    public static final String NAMESPACE = "adapt";
    public static final String SPACE_FONT = NAMESPACE + ":ui/space";
    public static final String PAINT_FONT = NAMESPACE + ":ui/paint";
    public static final String DARK_PAINT_FONT = NAMESPACE + ":ui/paint_dark";
    public static final int FIRST_CODEPOINT = 0xE000;
    /** The resource pack formats of the clients the pack is for: 26.1.2 (84.0) through 26.4.1 (104.0). */
    public static final int MIN_FORMAT = 84;
    public static final int MAX_FORMAT = 104;
    private static final int SPACE_POWERS = 11;
    /** What paint cells are padded to a multiple of. HUD cells are not padded: their width is their advance. */
    private static final int PAINT_CELL_STEP = 8;
    /** The client's hover highlight sprites, drawn 24 pixels square centred on the hovered slot. */
    static final String HIGHLIGHT_BACK = "assets/minecraft/textures/gui/sprites/container/slot_highlight_back.png";
    static final String HIGHLIGHT_FRONT = "assets/minecraft/textures/gui/sprites/container/slot_highlight_front.png";
    static final int HIGHLIGHT_SIZE = 24;
    /**
     * The hover wash: a mid brown at about a third, which darkens light paper and lifts dark paper, since a pack has one
     * highlight sprite for every viewer.
     */
    static final int HOVER = 0x5A6E5436;
    /** The earliest DOS time Java writes without an extended time field. */
    private static final LocalDateTime ZIP_TIME = LocalDateTime.of(1980, 1, 1, 0, 0, 2);

    private final String description;
    private final PackFiles out;
    private final PageWriter pageWriter;
    private final ArtWriter artWriter;
    private final TextFonts textFonts;
    private final List<PackManifest.Icon> icons = new ArrayList<>();
    private final TreeSet<String> iconFolders = new TreeSet<>();
    private final TreeSet<String> looseIcons = new TreeSet<>();
    private final Map<Integer, Integer> spaces = new TreeMap<>();
    private final TreeMap<String, Raster> ribbons = new TreeMap<>();
    private final TreeMap<String, Raster> ornaments = new TreeMap<>();
    private final TreeMap<String, MutateFace> mutateFaces = new TreeMap<>();
    private final List<PackManifest.KitStyle> kitStyles = new ArrayList<>();
    private List<SkinBake.Piece> skins = List.of();
    private Raster tooltipShape;
    private PackManifest.Hud hud;
    private List<ItemLookFiles.Overlay> itemLookOverlays = List.of();
    private JsonObject layout;

    public PackWriter(String description) {
        this.description = description;
        out = new PackFiles();
        pageWriter = new PageWriter(out);
        artWriter = new ArtWriter(out, pageWriter);
        textFonts = new TextFonts(out);
    }

    /** A built pack: its files by path (manifest included) and the manifest. */
    public record Built(Map<String, byte[]> files, PackManifest manifest) {
        public Built {
            files = new TreeMap<>(files);
        }

        /**
         * The pack as a zip: entries sorted, fixed times, no directory entries, and each entry's sizes and checksum in its
         * header, so it carries neither a data descriptor nor an extended time field.
         */
        public byte[] zip() {
            try (ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                    zip.setLevel(Deflater.BEST_COMPRESSION);
                    Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
                    byte[] buffer = new byte[1 << 16];
                    for (Map.Entry<String, byte[]> file : files.entrySet()) {
                        ZipEntry entry = new ZipEntry(file.getKey());
                        entry.setTimeLocal(ZIP_TIME);
                        CRC32 crc = new CRC32();
                        crc.update(file.getValue());
                        entry.setCrc(crc.getValue());
                        entry.setSize(file.getValue().length);
                        deflater.reset();
                        deflater.setInput(file.getValue());
                        deflater.finish();
                        long compressed = 0;
                        while (!deflater.finished()) {
                            compressed += deflater.deflate(buffer);
                        }
                        entry.setCompressedSize(compressed);
                        zip.putNextEntry(entry);
                        zip.write(file.getValue());
                        zip.closeEntry();
                    }
                    deflater.end();
                }
                return bytes.toByteArray();
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
    }

    /** The tome's 16x16 tooltip piece, whose shape every kit's tooltip frame takes; without it kits get no tooltip style. */
    public PackWriter tooltipShape(Raster shape) {
        tooltipShape = shape;
        return this;
    }

    /**
     * Adds one baked kit's layouts, its tooltip style from its palette, and its toast icon: the skill's icon
     * ({@link PackKeys#skillSprite}, when the icons added include it) with the kit's corner brackets over it. Its crumb
     * ribbon, maxed-row ornament and Mutate face go into the paint {@link #paint} writes.
     */
    public PackWriter kit(KitBake.Result result) {
        Id skill = result.kit().skill();
        String ns = skill.namespace();
        String kit = PackKeys.kit(skill);
        for (KitBake.Page page : result.pages()) {
            pageWriter.page(skill, page);
        }
        ribbons.put(kit, result.ribbon());
        ornaments.put(kit, KitOrnament.of(result.kit()));
        mutateFaces.put(kit, MutateFace.of(result.kit()));
        KitArt palette = KitArt.of(result.kit().kitJson());
        String style = null;
        if (tooltipShape != null) {
            out.tooltipStyle(ns, skill.path(), palette.tooltip(tooltipShape));
            style = skill.toString();
        }
        String toast = null;
        String sprite = PackKeys.skillSprite(skill);
        Id icon = Id.parse(sprite);
        if (out.has("assets/" + icon.namespace() + "/textures/" + icon.path() + ".png")) {
            Id modelPath = PackKeys.toast(skill);
            String texture = "item/" + modelPath.path();
            out.put("assets/" + ns + "/textures/" + texture + ".png", palette.toast().png());
            JsonObject model = new JsonObject();
            model.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", sprite);
            textures.addProperty("layer1", ns + ":" + texture);
            model.add("textures", textures);
            out.put("assets/" + ns + "/models/item/" + modelPath.path() + ".json", PackJson.json(model));
            out.item(ns, modelPath.path(), ns + ":item/" + modelPath.path(), false);
            toast = modelPath.toString();
        }
        kitStyles.add(new PackManifest.KitStyle(kit, style, toast == null ? null : sprite, toast));
        return this;
    }

    /**
     * Adds one kit baked on dark paper: its layouts as their {@link PackKeys#dark} variants and its tooltip style on dark
     * paper, named {@link PackKeys#darkKit} so the style doubles as the dark kit's. Its ribbon, ornament, Mutate face and
     * toast are art and stay the light kit's.
     */
    public PackWriter darkKit(KitBake.Result result) {
        Id skill = result.kit().skill();
        for (KitBake.Page page : result.pages()) {
            pageWriter.page(skill, page.as(PackKeys.dark(page.layout())));
        }
        if (tooltipShape != null) {
            out.tooltipStyle(skill.namespace(), PackKeys.dark(skill.path()),
                    PageTone.call(PageTone.DARK, () -> KitArt.of(result.kit().kitJson()).tooltip(tooltipShape)));
        }
        return this;
    }

    /**
     * The hover highlight every container draws behind a hovered slot's item: a wash of {@link #HOVER} over the slot's whole cell,
     * 18 wide and as tall as a list row's box, so the hovered part of a row darkens edge to edge with its neighbours'.
     * The client draws it at a fixed 24 pixels square on the hovered slot alone, so it can light no more than that cell.
     * Nothing is drawn over the item.
     */
    static Raster highlight() {
        Raster back = new Raster(HIGHLIGHT_SIZE, HIGHLIGHT_SIZE);
        int inset = (HIGHLIGHT_SIZE - 16) / 2;
        for (int y = inset; y <= inset + 16; y++) {
            for (int x = inset - 1; x <= inset + 16; x++) {
                back.set(x, y, HOVER);
            }
        }
        return back;
    }

    /**
     * Adds an item definition for each icon, its greyed copy, its outlined copy for dark paper when it would sink into it,
     * and the stack item drawing icons in layers. Art is held once: an icon whose pixels an earlier one has draws through
     * that one's model, and a greyed or outlined copy matching earlier art is named in the manifest by the item that
     * already draws it. Each sprite's own texture and item definition are always written, since the client mod reads the
     * one and {@code PackSprites#itemModel} names the other.
     */
    public PackWriter icons(List<IconFiles.Icon> list) {
        Map<String, String> models = new HashMap<>();
        Map<String, String> items = new HashMap<>();
        Map<String, String> stacked = new LinkedHashMap<>();
        for (IconFiles.Icon icon : list) {
            String ns = icon.namespace();
            String path = icon.path();
            out.put("assets/" + ns + "/textures/" + path + ".png", icon.png());
            String own = ns + ":adapt_ui/" + path;
            String model = iconModel(models, ns, path, icon.png());
            out.item(ns, "adapt_ui/" + path, model, false);
            items.putIfAbsent(PackJson.sha1(icon.png()), own);
            stacked.put(icon.sprite(), model);
            stitch(ns, path);
            icons.add(new PackManifest.Icon(icon.sprite(), own, texture(model)));
            byte[] dim = ArtRules.dim(Raster.decode(icon.png())).png();
            icons.add(new PackManifest.Icon(icon.sprite() + PackArt.DIM, iconCopy(models, items, ns, path + "_dim", dim),
                    texture(models.get(PackJson.sha1(dim)))));
            Raster outlined = ArtRules.darkOutline(Raster.decode(icon.png()));
            if (outlined != null) {
                byte[] dark = outlined.png();
                icons.add(new PackManifest.Icon(icon.sprite() + PackArt.DARK_ICON, iconCopy(models, items, ns, path + "_dark", dark),
                        texture(models.get(PackJson.sha1(dark)))));
            }
        }
        artWriter.stack(stacked);
        return this;
    }

    /** The model drawing {@code png}: an earlier one with the same pixels, else a new one at {@code path} over the texture written there. */
    private String iconModel(Map<String, String> models, String ns, String path, byte[] png) {
        return models.computeIfAbsent(PackJson.sha1(png), (String sha) -> {
            JsonObject json = new JsonObject();
            json.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", ns + ":" + path);
            json.add("textures", textures);
            out.put("assets/" + ns + "/models/adapt_ui/" + path + ".json", PackJson.json(json));
            return ns + ":adapt_ui/" + path;
        });
    }

    /** The item drawing {@code png}: an earlier one with the same pixels, else a new texture, model and item at {@code path}. */
    private String iconCopy(Map<String, String> models, Map<String, String> items, String ns, String path, byte[] png) {
        String sha = PackJson.sha1(png);
        String known = items.get(sha);
        if (known != null) {
            return known;
        }
        out.put("assets/" + ns + "/textures/" + path + ".png", png);
        stitch(ns, path);
        out.item(ns, "adapt_ui/" + path, iconModel(models, ns, path, png), false);
        items.put(sha, ns + ":adapt_ui/" + path);
        return ns + ":adapt_ui/" + path;
    }

    /** The texture file the icon model {@code model} ({@code ns:adapt_ui/<path>}) draws. */
    private static String texture(String model) {
        Id id = Id.parse(model);
        return "assets/" + id.namespace() + "/textures/" + id.path().substring("adapt_ui/".length()) + ".png";
    }

    /**
     * Adds the HUD font {@code adapt:hud} from the design's well and cooldown art, the client HUD's slip and bar, a fallback
     * ability icon cut from {@code token}, and the skill and adaptation icons among {@code list}, which must also be added
     * with {@link #icons}; and the text shaders that move the HUD corner to the top left ({@link HudShader}).
     */
    public PackWriter hud(List<IconFiles.Icon> list, List<ArtPieces.Piece> pieces, Raster token) {
        Map<String, Raster> art = new TreeMap<>();
        for (ArtPieces.Piece piece : pieces) {
            art.put(piece.name(), Raster.decode(piece.png()));
        }
        hud = new PackManifest.Hud(HudFont.FONT, HudFont.write(out.files(), list, art, token));
        HudShader.write(out.files());
        return this;
    }

    /** Adds text fonts for rows whose top is each of {@code rows} below the title text's top; rows above -1 are skipped. */
    public PackWriter textRows(List<Integer> rows) {
        textFonts.rows(rows);
        return this;
    }

    /**
     * Adds the item looks' files and overlays (see {@link PackBake#itemLooks}); no file may replace one already
     * written.
     */
    public PackWriter itemLooks(ItemLookFiles.Pack looks) {
        itemLookOverlays = List.copyOf(looks.overlays());
        for (Map.Entry<String, byte[]> file : looks.files().entrySet()) {
            if (out.has(file.getKey())) {
                throw new IllegalStateException("An item look would replace " + file.getKey());
            }
            out.put(file.getKey(), file.getValue());
        }
        return this;
    }

    /** The screen layout the pack is baked from, which the manifest carries for the servers drawing with it. */
    public PackWriter layout(JsonObject json) {
        layout = json;
        return this;
    }

    public Built build() {
        Map<String, Integer> advances = new LinkedHashMap<>();
        for (int power = 0; power < SPACE_POWERS; power++) {
            int up = FIRST_CODEPOINT + power;
            int down = FIRST_CODEPOINT + SPACE_POWERS + power;
            advances.put(Character.toString(up), 1 << power);
            advances.put(Character.toString(down), -(1 << power));
            spaces.put(up, 1 << power);
            spaces.put(down, -(1 << power));
        }
        JsonObject space = new JsonObject();
        JsonArray spaceProviders = new JsonArray();
        spaceProviders.add(PackJson.spaceProvider(advances));
        space.add("providers", spaceProviders);
        out.put("assets/" + NAMESPACE + "/font/ui/space.json", PackJson.json(space));
        JsonObject blankLabel = new JsonObject();
        blankLabel.addProperty(Languages.INVENTORY_LABEL, "");
        for (String locale : Languages.locales()) {
            out.put("assets/minecraft/lang/" + locale + ".json", PackJson.json(blankLabel));
        }
        out.put(HIGHLIGHT_BACK, highlight().png());
        out.put(HIGHLIGHT_FRONT, new Raster(HIGHLIGHT_SIZE, HIGHLIGHT_SIZE).png());

        FxModels.write(out);
        atlas();
        out.put("pack.mcmeta", PackJson.json(mcmeta()));
        GlyphSheets.share(out.files(), List.of("hud", "hud_dark"), 1);
        GlyphSheets.share(out.files(), List.of("ui/paint", "ui/paint_dark"), PAINT_CELL_STEP);
        Map<String, String> moved = PackCompact.compact(out.files());
        List<PackManifest.PageFont> pages = new ArrayList<>();
        for (PackManifest.PageFont page : pageWriter.pages()) {
            List<PackManifest.Glyph> glyphs = new ArrayList<>();
            for (PackManifest.Glyph glyph : page.glyphs()) {
                String texture = moved.getOrDefault(glyph.texture(), glyph.texture());
                glyphs.add(new PackManifest.Glyph(glyph.codepoint(), texture, glyph.x(), glyph.y(), glyph.width(), glyph.height(), glyph.ascent(),
                        glyph.advance()));
            }
            pages.add(new PackManifest.PageFont(page.kit(), page.layout(), page.mode(), page.font(), page.left(), page.top(), page.pageX(),
                    page.pageY(), glyphs, page.items(), page.unplaced()));
        }
        String hash = PackJson.hash(out.files());
        PackManifest manifest = new PackManifest(PackManifest.SCHEMA, SPACE_FONT, spaces, textFonts.fonts(), pages,
                pageWriter.hostSlots(), icons, artWriter.art(), artWriter.paint(), kitStyles, out.styles(), hud, hash, textFonts.condensed(), layout);
        out.put(PackManifest.PATH, manifest.toJson().getBytes(StandardCharsets.UTF_8));
        return new Built(out.files(), manifest);
    }

    /**
     * Adds the design's fixed art: ledger pages and the plain tome page (and its top-rows-only copy with
     * inventory wells) as title glyph fonts, the plain tome tooltip as a tooltip style, every other piece but the foot-bar
     * faces (paint only) as an item model drawn at its offset from its slot, and the items {@link PackArt#items()} derives
     * from them; then the same on dark paper, the dark page's wells from {@code darkWells}.
     */
    public PackWriter art(List<ArtPieces.Piece> pieces, InventoryWells wells, InventoryWells darkWells) {
        artWriter.art(pieces, wells, darkWells);
        return this;
    }

    /**
     * Adds the paint font {@link #PAINT_FONT}: each of {@code pieces} drawn as one title glyph at its container y.
     * {@code sprites} gives a catalog sprite's PNG by id (null when missing); {@code pieces} without art are left out.
     */
    public PackWriter paint(List<PackArt.Paint> pieces, Function<String, byte[]> sprites, List<ArtPieces.Piece> artPieces) {
        artWriter.paint(pieces, sprites, artPieces, new ArtWriter.KitPaint(ribbons, ornaments, mutateFaces, skins));
        return this;
    }

    /** Adds the skinned pages' glyphs to the paint {@link #paint} writes. */
    PackWriter skins(List<SkinBake.Piece> pieces) {
        skins = List.copyOf(pieces);
        return this;
    }

    /**
     * Has the icon texture {@code ns:path} stitched: with its {@code gui/<kind>} folder, or alone when it sits in none. The
     * client walks every file of every pack for each folder source, so sources name whole kinds and never their subfolders.
     */
    private void stitch(String ns, String path) {
        int kind = path.indexOf('/', path.indexOf('/') + 1);
        if (kind < 0) {
            looseIcons.add(ns + ":" + path);
        } else {
            iconFolders.add(path.substring(0, kind));
        }
    }

    /** Stitches the icons into the atlas item models read from; page strips already live under {@code item/}. */
    private void atlas() {
        if (iconFolders.isEmpty() && looseIcons.isEmpty()) {
            return;
        }
        JsonArray sources = new JsonArray();
        for (String folder : iconFolders) {
            JsonObject source = new JsonObject();
            source.addProperty("type", "minecraft:directory");
            source.addProperty("source", folder);
            source.addProperty("prefix", folder + "/");
            sources.add(source);
        }
        for (String icon : looseIcons) {
            JsonObject source = new JsonObject();
            source.addProperty("type", "minecraft:single");
            source.addProperty("resource", icon);
            sources.add(source);
        }
        JsonObject atlas = new JsonObject();
        atlas.add("sources", sources);
        out.put("assets/minecraft/atlases/items.json", PackJson.json(atlas));
    }

    private JsonObject mcmeta() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", description);
        pack.addProperty("min_format", MIN_FORMAT);
        pack.addProperty("max_format", MAX_FORMAT);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        JsonObject overlays = HudShader.overlays();
        for (ItemLookFiles.Overlay overlay : itemLookOverlays) {
            JsonObject entry = new JsonObject();
            entry.addProperty("min_format", overlay.minFormat());
            entry.addProperty("max_format", MAX_FORMAT);
            entry.addProperty("directory", overlay.directory());
            overlays.getAsJsonArray("entries").add(entry);
        }
        root.add("overlays", overlays);
        return root;
    }
}
