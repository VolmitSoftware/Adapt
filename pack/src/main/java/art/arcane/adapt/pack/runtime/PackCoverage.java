package art.arcane.adapt.pack.runtime;

import art.arcane.adapt.pack.bake.IconFiles;
import art.arcane.adapt.pack.bake.PackManifest;
import art.arcane.adapt.pack.bake.SlotGrid;
import art.arcane.adapt.pack.hud.HudGlyphs;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.PackLayout;
import art.arcane.adapt.pack.layout.PackLayoutReader;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.manifest.PackSprites;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What a pack offers the code drawing with it, as keys with their geometry: manifest entries (pages, host slots, icons
 * with their item definitions, art, paint, kits, tooltip styles, text rows, spaces), the layout's screens and roles, the
 * HUD fonts' fixed glyphs at the codepoints {@link HudGlyphs} sets, each HUD icon's cells at whatever codepoint the
 * manifest gives it, item look numbers per material and effect models. A pack the server did not bake covers the server's
 * own bake when it offers every key of {@link #contract} with the same geometry; extras are ignored. Paint keys and text
 * rows that a layout derives follow the layout each pack ships, so a pack baked from a re-arranged layout still covers.
 */
public record PackCoverage(Map<String, String> keys, PackLayout layout) {
    private static final String ITEMS = "assets/minecraft/items/";
    private static final String FX = "assets/adapt/items/fx/";
    private static final String SHADERS = "assets/minecraft/shaders/";
    private static final List<String> HUD_FONTS = List.of("hud", "hud_dark");

    /** The keys of the pack holding {@code files}. */
    public static PackCoverage of(Map<String, byte[]> files) {
        PackManifest manifest = PackManifest.fromJson(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8));
        PackLayout layout = manifest.layout() == null ? PackLayoutReader.builtIn() : PackLayoutReader.read(manifest.layout());
        Map<String, String> keys = new TreeMap<>();
        manifest(manifest, files, keys);
        layout(layout, keys);
        Map<String, Map<Integer, String>> cells = new TreeMap<>();
        for (String font : HUD_FONTS) {
            byte[] json = files.get("assets/adapt/font/" + font + ".json");
            Map<Integer, String> glyphs = new TreeMap<>();
            if (json != null) {
                glyphs(JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject(), files, glyphs);
            }
            cells.put("adapt:" + font, glyphs);
            glyphs.forEach((Integer point, String cell) -> {
                if (point < HudGlyphs.FIRST_ICON || point == HudGlyphs.FALLBACK_ICON + HudGlyphs.SMALL_ICON_OFFSET) {
                    keys.put("glyph:adapt:" + font + ":" + point, cell);
                }
            });
        }
        if (manifest.hud() != null) {
            manifest.hud().icons().forEach((String sprite, Integer point) -> {
                StringBuilder cell = new StringBuilder();
                for (Map<Integer, String> glyphs : cells.values()) {
                    cell.append(glyphs.get(point)).append(" / ").append(glyphs.get(point + HudGlyphs.SMALL_ICON_OFFSET)).append(" ; ");
                }
                keys.put("hud:" + sprite, cell.toString());
            });
        }
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            String path = file.getKey();
            int items = path.indexOf(ITEMS);
            int shaders = path.indexOf(SHADERS);
            if (items >= 0 && path.endsWith(".json")) {
                looks(path.substring(items + ITEMS.length(), path.length() - 5), file.getValue(), keys);
            } else if (path.startsWith(FX) && path.endsWith(".json")) {
                keys.put("fx:" + path.substring(FX.length(), path.length() - 5), "");
            } else if (shaders >= 0) {
                keys.put("shader:" + path.substring(shaders), "");
            }
        }
        return new PackCoverage(keys, layout);
    }

    /**
     * The keys another pack must offer with the same geometry to cover this one: all but the paint keys and text rows this
     * pack's own layout derives, which a pack baked from another layout replaces with its own.
     */
    public Map<String, String> contract() {
        Map<String, String> contract = new TreeMap<>(keys);
        contract.keySet().removeAll(derived(layout));
        return contract;
    }

    /** The first key of this pack, the server's own, that {@code pack} lacks or draws at other geometry; null when it covers. */
    public String missing(PackCoverage pack) {
        for (Map.Entry<String, String> key : contract().entrySet()) {
            String theirs = pack.keys().get(key.getKey());
            if (theirs == null) {
                return key.getKey();
            }
            if (!theirs.equals(key.getValue())) {
                return key.getKey() + " at " + key.getValue();
            }
        }
        for (String key : derived(pack.layout())) {
            if (key.startsWith("paint:") && !pack.keys().containsKey(key)) {
                return key;
            }
        }
        return null;
    }

    /** The paint keys and text rows {@code layout} makes the screens ask for. */
    private static Set<String> derived(PackLayout layout) {
        Set<String> derived = new HashSet<>();
        for (PackArt.Paint paint : PackArt.paint(layout)) {
            derived.add("paint:" + paint.key());
        }
        for (int y : PackArt.textRows(layout)) {
            derived.add("row:" + (y - SlotGrid.TITLE_Y));
        }
        return derived;
    }

    private static void manifest(PackManifest manifest, Map<String, byte[]> files, Map<String, String> keys) {
        for (PackManifest.TextFont font : manifest.textFonts()) {
            keys.put("row:" + font.dy(), "");
        }
        for (int advance : manifest.spaces().values()) {
            keys.put("space:" + advance, "");
        }
        manifest.hostSlots().forEach((String mode, List<Integer> slots) -> keys.put("host:" + mode, new TreeSet<>(slots).toString()));
        for (PackManifest.PageFont page : manifest.pages()) {
            int left = Integer.MAX_VALUE;
            int top = Integer.MAX_VALUE;
            int right = Integer.MIN_VALUE;
            int bottom = Integer.MIN_VALUE;
            for (PackManifest.Glyph glyph : page.glyphs()) {
                left = Math.min(left, glyph.x());
                top = Math.min(top, glyph.y());
                right = Math.max(right, glyph.x() + glyph.width());
                bottom = Math.max(bottom, glyph.y() + glyph.height());
            }
            StringBuilder hosts = new StringBuilder();
            for (int slot : new TreeSet<>(page.items().stream().map(PackManifest.Item::slot).toList())) {
                hosts.append(' ').append(slot);
            }
            keys.put("page:" + page.kit() + "/" + page.layout(), page.mode() + " " + page.left() + "," + page.top() + " " + page.pageX() + ","
                    + page.pageY() + " " + left + "," + top + "," + right + "," + bottom + hosts);
        }
        for (PackManifest.Icon icon : manifest.icons()) {
            Id own = icon.sprite().contains("#") ? null : PackSprites.itemModel(icon.sprite());
            boolean drawn = files.containsKey(item(Id.parse(icon.model()))) && (own == null || files.containsKey(item(own)));
            keys.put("sprite:" + icon.sprite(), drawn ? "drawn" : "");
        }
        for (PackManifest.Art art : manifest.art()) {
            keys.put("art:" + art.name(), art.x() + "," + art.y() + " " + art.width() + "x" + art.height());
        }
        for (PackManifest.Paint paint : manifest.paint()) {
            keys.put("paint:" + paint.key(), paint.x() + "," + paint.y() + " " + paint.width() + "x" + paint.height() + " " + paint.advance());
        }
        for (PackManifest.KitStyle kit : manifest.kits()) {
            keys.put("kit:" + kit.kit(), (kit.tooltipStyle() != null) + " " + kit.toastSprite());
        }
        for (String style : manifest.tooltipStyles()) {
            keys.put("tooltip:" + style, "");
        }
        if (manifest.condensed() != null) {
            keys.put("condensed", "");
        }
    }

    /** The layout's names, which the screens' code refers to, with what that code relies on: kinds, counts and lines. */
    private static void layout(PackLayout layout, Map<String, String> keys) {
        keys.put("layout:grid", layout.grid().toString());
        for (ScreenLayout screen : layout.screens().values()) {
            String id = "layout:" + screen.id();
            keys.put(id, screen.pageKind() + " " + screen.ribbon() + " " + screen.cards().size());
            screen.slots().forEach((String role, List<PackSlot> slots) -> keys.put(id + "/slot/" + role, String.valueOf(slots.size())));
            screen.text().forEach((String role, TextSpec text) -> keys.put(id + "/text/" + role, String.valueOf(text.lines())));
            for (String role : screen.bars().keySet()) {
                keys.put(id + "/bar/" + role, "");
            }
        }
    }

    /** The item definition file of item model {@code model}. */
    private static String item(Id model) {
        return "assets/" + model.namespace() + "/items/" + model.path() + ".json";
    }

    /** Every glyph of a font by codepoint: a space by its advance, a bitmap glyph by its cell's height, ascent and width. */
    private static void glyphs(JsonObject json, Map<String, byte[]> files, Map<Integer, String> cells) {
        for (JsonElement element : json.getAsJsonArray("providers")) {
            JsonObject provider = element.getAsJsonObject();
            String type = provider.get("type").getAsString();
            if (type.equals("space")) {
                for (Map.Entry<String, JsonElement> advance : provider.getAsJsonObject("advances").entrySet()) {
                    cells.put(advance.getKey().codePointAt(0), "space " + advance.getValue().getAsInt());
                }
            } else if (type.equals("bitmap")) {
                String file = provider.get("file").getAsString();
                int colon = file.indexOf(':');
                byte[] png = files.get("assets/" + file.substring(0, colon) + "/textures/" + file.substring(colon + 1));
                int height = provider.has("height") ? provider.get("height").getAsInt() : 8;
                for (JsonElement row : provider.getAsJsonArray("chars")) {
                    int[] points = row.getAsString().codePoints().toArray();
                    String cell = height + " " + provider.get("ascent").getAsInt() + " " + (png == null ? -1 : IconFiles.width(png) / points.length);
                    for (int point : points) {
                        if (point != 0) {
                            cells.put(point, cell);
                        }
                    }
                }
            }
        }
    }

    /** The custom model data numbers the item definition {@code json} of {@code item} draws as something other than its fallback. */
    private static void looks(String item, byte[] json, Map<String, String> keys) {
        JsonElement model = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject().get("model");
        if (model == null || !model.isJsonObject() || !model.getAsJsonObject().has("entries")) {
            return;
        }
        JsonElement fallback = model.getAsJsonObject().get("fallback");
        for (JsonElement element : model.getAsJsonObject().getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            if (!entry.get("model").equals(fallback)) {
                keys.put("look:" + item + ":" + entry.get("threshold").getAsInt(), "");
            }
        }
    }
}
