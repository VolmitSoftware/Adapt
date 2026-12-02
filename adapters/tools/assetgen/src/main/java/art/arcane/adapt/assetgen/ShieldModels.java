package art.arcane.adapt.assetgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * The held model of an Adapt shield: the vanilla shield's plate and grip as model elements, in the coordinates of the
 * vanilla shield renderer, so the vanilla shield's display transforms place it in the hand and raise it.
 * <p>The texture is 32x32: front face at 0,0 and back face at 12,0 (12x22 each), grip side at 24,0 (6x6), grip end at
 * 30,0 (2x6), side edges at 24,8 and 25,8 (1x22), top and bottom edges at 0,22 and 0,23 (12x1).
 */
final class ShieldModels {
    private static final double[][] CARRIED = {
            {0, 90, 0, 10, 6, -4, 1}, {0, 90, 0, 10, 6, 12, 1}, {0, 180, 5, -10, 2, -10, 1.25}, {0, 180, 5, 10, 0, -10, 1.25}};
    private static final double[][] RAISED = {
            {45, 155, 0, -3.49, 11, -2, 1}, {45, 155, 0, 11.51, 7, 2.5, 1}, {0, 180, -5, -15, 5, -11, 1.25}, {0, 180, -5, 5, 5, -11, 1.25}};
    private static final String[] HANDS = {"thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand"};

    private ShieldModels() {
    }

    /**
     * The model carried or raised. On 26.x it takes the vanilla shield model's transforms as its parent; before that
     * the vanilla model is a built-in entity model no element model can inherit from, so the transforms are written out.
     */
    static JsonObject held(String texture, boolean raised, boolean modern) {
        JsonObject model = new JsonObject();
        if (modern) {
            model.addProperty("parent", raised ? "minecraft:item/shield_blocking" : "minecraft:item/shield");
        } else {
            model.addProperty("gui_light", "front");
        }
        JsonObject textures = new JsonObject();
        textures.addProperty("shield", texture);
        textures.addProperty("particle", texture);
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        JsonObject plate = element(new double[]{-6, -11, 1}, new double[]{6, 11, 2});
        face(plate, "south", 0, 0, 6, 11);
        face(plate, "north", 6, 0, 12, 11);
        face(plate, "west", 12, 4, 12.5, 15);
        face(plate, "east", 12.5, 4, 13, 15);
        face(plate, "up", 0, 11, 6, 11.5);
        face(plate, "down", 0, 11.5, 6, 12);
        elements.add(plate);
        JsonObject grip = element(new double[]{-1, -3, -5}, new double[]{1, 3, 1});
        face(grip, "west", 12, 0, 15, 3);
        face(grip, "east", 12, 0, 15, 3);
        face(grip, "north", 15, 0, 16, 3);
        face(grip, "up", 15, 0, 16, 3);
        face(grip, "down", 15, 0, 16, 3);
        elements.add(grip);
        model.add("elements", elements);
        if (!modern) {
            model.add("display", display(raised));
        }
        return model;
    }

    private static JsonObject display(boolean raised) {
        JsonObject display = new JsonObject();
        double[][] hands = raised ? RAISED : CARRIED;
        for (int index = 0; index < HANDS.length; index++) {
            display.add(HANDS[index], transform(hands[index]));
        }
        display.add("gui", transform(new double[]{15, -25, -5, 2, 3, 0, 0.65}));
        if (!raised) {
            display.add("fixed", transform(new double[]{0, 180, 0, -4.5, 4.5, -5, 0.55}));
            display.add("ground", transform(new double[]{0, 0, 0, 2, 4, 2, 0.25}));
        }
        return display;
    }

    private static JsonObject transform(double[] values) {
        JsonObject transform = new JsonObject();
        transform.add("rotation", vector(values[0], values[1], values[2]));
        transform.add("translation", vector(values[3], values[4], values[5]));
        transform.add("scale", vector(values[6], values[6], values[6]));
        return transform;
    }

    private static JsonObject element(double[] from, double[] to) {
        JsonObject element = new JsonObject();
        element.add("from", vector(from));
        element.add("to", vector(to));
        element.add("faces", new JsonObject());
        return element;
    }

    private static void face(JsonObject element, String side, double... uv) {
        JsonObject face = new JsonObject();
        face.add("uv", vector(uv));
        face.addProperty("texture", "#shield");
        element.getAsJsonObject("faces").add(side, face);
    }

    private static JsonArray vector(double... values) {
        JsonArray array = new JsonArray();
        for (double value : values) {
            array.add(value);
        }
        return array;
    }
}
