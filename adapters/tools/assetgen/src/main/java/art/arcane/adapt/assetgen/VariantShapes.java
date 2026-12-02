package art.arcane.adapt.assetgen;

import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How an item variant's overlay sits on a base item: flat over a sprite, along a held tool, around a block, on a
 * shield's face or as a band round a head. Shield and head coordinates follow the vanilla special renderers.
 */
final class VariantShapes {
    static final String FLAT = "flat";
    static final String HANDHELD = "handheld";
    static final String BLOCK = "block";
    static final String SHIELD = "shield";
    static final String HEAD = "head";
    /** A skull base that also fits the worn head: an item on the head draws at 0.625, a skull at 1.1875. */
    static final String WORN_HEAD = "adapt:item/variant/worn_head";
    private static final List<String> HELD = List.of("_sword", "_axe", "_pickaxe", "_shovel", "_hoe");
    private static final List<String> FACES = List.of("north", "south", "east", "west", "up", "down");

    private VariantShapes() {
    }

    static String of(Id base) {
        String path = base.path();
        if (path.equals("shield")) {
            return SHIELD;
        }
        if (path.endsWith("_head") || path.endsWith("_skull")) {
            return HEAD;
        }
        if (path.endsWith("_log") || path.endsWith("_planks")) {
            return BLOCK;
        }
        if (path.equals("stick")) {
            return HANDHELD;
        }
        for (String suffix : HELD) {
            if (path.endsWith(suffix)) {
                return HANDHELD;
            }
        }
        return FLAT;
    }

    /** The base item's own model, for a base with no entry in models.json {@code bases}. */
    static JsonObject base(Id base) {
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:model");
        String folder = of(base).equals(BLOCK) ? "block/" : "item/";
        model.addProperty("model", base.namespace() + ":" + folder + base.path());
        if (base.namespace().equals("minecraft") && base.path().startsWith("leather_")) {
            JsonObject dye = new JsonObject();
            dye.addProperty("type", "minecraft:dye");
            dye.addProperty("default", -6265536);
            JsonArray tints = new JsonArray();
            tints.add(dye);
            model.add("tints", tints);
        }
        return model;
    }

    /** The composite's overlay entry; a shield's follows the blocking pose as the vanilla shield does. */
    static JsonObject overlayReference(String variant, String shape) {
        if (!shape.equals(SHIELD)) {
            return reference("adapt:item/variant/" + variant + "_" + shape);
        }
        JsonObject condition = new JsonObject();
        condition.addProperty("type", "minecraft:condition");
        condition.addProperty("property", "minecraft:using_item");
        condition.add("on_false", reference("adapt:item/variant/" + variant + "_shield"));
        condition.add("on_true", reference("adapt:item/variant/" + variant + "_shield_blocking"));
        return condition;
    }

    /** The overlay models one shape needs, by the suffix after the variant's path. */
    static Map<String, JsonObject> overlays(String shape, String texture) {
        Map<String, JsonObject> models = new LinkedHashMap<>();
        switch (shape) {
            case HANDHELD -> models.put("_" + HANDHELD, layered("minecraft:item/handheld", texture));
            case BLOCK -> models.put("_" + BLOCK, cube("minecraft:block/block", texture, new double[]{-0.05, -0.05, -0.05},
                    new double[]{16.05, 16.05, 16.05}, FACES));
            case SHIELD -> {
                double[] from = {-6, -11, 0.9};
                double[] to = {6, 11, 2.1};
                models.put("_" + SHIELD, cube("minecraft:item/shield", texture, from, to, List.of("north", "south")));
                models.put("_" + SHIELD + "_blocking", cube("minecraft:item/shield_blocking", texture, from, to, List.of("north", "south")));
            }
            case HEAD -> models.put("_" + HEAD, cube(WORN_HEAD, texture, new double[]{3.9, 2, 3.9},
                    new double[]{12.1, 4.5, 12.1}, List.of("north", "south", "east", "west")));
            default -> models.put("_" + FLAT, layered("minecraft:item/generated", texture));
        }
        return models;
    }

    /** The worn head base: the vanilla skull template with a head transform that sizes it as the skull renderer does. */
    static JsonObject wornHead() {
        JsonObject head = new JsonObject();
        head.add("rotation", vector(new double[]{0, 0, 0}));
        head.add("translation", vector(new double[]{0, 8.8, 0}));
        head.add("scale", vector(new double[]{1.9, 1.9, 1.9}));
        JsonObject display = new JsonObject();
        display.add("head", head);
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:item/template_skull");
        model.add("display", display);
        return model;
    }

    private static JsonObject reference(String model) {
        JsonObject reference = new JsonObject();
        reference.addProperty("type", "minecraft:model");
        reference.addProperty("model", model);
        return reference;
    }

    private static JsonObject layered(String parent, String texture) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", parent);
        JsonObject textures = new JsonObject();
        textures.addProperty("layer0", texture);
        model.add("textures", textures);
        return model;
    }

    private static JsonObject cube(String parent, String texture, double[] from, double[] to, List<String> faces) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", parent);
        JsonObject textures = new JsonObject();
        textures.addProperty("overlay", texture);
        textures.addProperty("particle", texture);
        model.add("textures", textures);
        JsonObject element = new JsonObject();
        element.add("from", vector(from));
        element.add("to", vector(to));
        JsonObject faceMap = new JsonObject();
        for (String face : faces) {
            JsonObject entry = new JsonObject();
            entry.add("uv", vector(new double[]{0, 0, 16, 16}));
            entry.addProperty("texture", "#overlay");
            faceMap.add(face, entry);
        }
        element.add("faces", faceMap);
        JsonArray elements = new JsonArray();
        elements.add(element);
        model.add("elements", elements);
        return model;
    }

    private static JsonArray vector(double[] values) {
        JsonArray array = new JsonArray();
        for (double value : values) {
            array.add(value);
        }
        return array;
    }
}
