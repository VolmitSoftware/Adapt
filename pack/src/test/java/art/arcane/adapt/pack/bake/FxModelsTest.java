package art.arcane.adapt.pack.bake;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.platform.value.Vec3;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The effect models: one per {@link PackLook} and weaker copy, valid for the 26.x clients, with shells that close. */
class FxModelsTest {
    private static final byte[] MCMETA = "{\"pack\":{\"description\":\"t\",\"min_format\":84,\"max_format\":104}}".getBytes(StandardCharsets.UTF_8);
    private static Map<String, byte[]> files;

    @BeforeAll
    static void bake() {
        PackFiles out = new PackFiles();
        FxModels.write(out);
        files = new TreeMap<>(out.files());
        files.put("pack.mcmeta", MCMETA);
    }

    private static JsonObject json(String path) {
        byte[] bytes = files.get(path);
        assertNotNull(bytes, path);
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void everyLookAndWeakerCopyHasAModel() {
        TreeSet<String> wanted = new TreeSet<>();
        for (PackLook look : PackLook.values()) {
            for (int fade = 0; fade <= PackLook.FADES; fade++) {
                wanted.add(look.model(fade).path().substring(FxModels.ROOT.length()));
            }
        }
        assertEquals(wanted, new TreeSet<>(FxModels.names()));
        for (String name : wanted) {
            JsonObject item = json("assets/adapt/items/fx/" + name + ".json").getAsJsonObject("model");
            assertEquals("adapt:item/fx/" + name, item.get("model").getAsString());
            assertEquals("minecraft:firework", item.getAsJsonArray("tints").get(0).getAsJsonObject().get("type").getAsString());
            json("assets/adapt/models/item/fx/" + name + ".json");
        }
    }

    @Test
    void theBakedFilesPassThePackValidator() {
        assertEquals(List.of(), PackValidator.check(files));
    }

    @Test
    void elementsStayInsideTheModelBoundsAndTurnOnTwoAxes() {
        JsonArray elements = json("assets/adapt/models/item/fx/stasis_t4.json").getAsJsonArray("elements");
        assertEquals(2 * 2 * 12 * 24, elements.size());
        for (JsonElement entry : elements) {
            JsonObject element = entry.getAsJsonObject();
            for (String corner : List.of("from", "to")) {
                for (JsonElement value : element.getAsJsonArray(corner)) {
                    assertTrue(value.getAsDouble() >= -16D && value.getAsDouble() <= 32D, element.toString());
                }
            }
            JsonObject rotation = element.getAsJsonObject("rotation");
            assertTrue(rotation.has("x") && rotation.has("y") && rotation.has("z") && !rotation.has("axis"));
            assertFalse(element.get("shade").getAsBoolean());
            assertEquals(1, element.getAsJsonObject("faces").size());
        }
    }

    @Test
    void aShellDrawsItsFarSideBeforeItsNearSide() {
        JsonArray elements = json("assets/adapt/models/item/fx/sand_t2.json").getAsJsonArray("elements");
        int half = elements.size() / 2;
        for (int index = 0; index < elements.size(); index++) {
            JsonObject faces = elements.get(index).getAsJsonObject().getAsJsonObject("faces");
            assertTrue(faces.has(index < half ? "north" : "south"), "element " + index);
        }
    }

    @Test
    void aWeakerCopySharesItsModelsShapeAndDrawsFainter() {
        JsonObject weak = json("assets/adapt/models/item/fx/rune_ring_f2.json");
        assertEquals("adapt:item/fx/rune_ring", weak.get("parent").getAsString());
        assertFalse(weak.has("elements"));
        assertTrue(peak(Raster.decode(files.get("assets/adapt/textures/item/fx/rune_ring_f2.png")))
                < peak(Raster.decode(files.get("assets/adapt/textures/item/fx/rune_ring.png"))));
    }

    @Test
    void aShellTextureNarrowsEachFacetTowardThePole() {
        Raster source = new Raster(16, 16);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                source.set(x, y, 0xFFFFFFFF);
            }
        }
        Raster shell = FxModels.shellTexture(source, 2, 24, 12, 1D, 1D);
        int row = shell.height() / 12;
        assertEquals(24 * 16, shell.width());
        // The top ring's facets are triangles: clear at the top corners, drawn at the middle of their base.
        assertEquals(0, shell.get(0, 0) >>> 24);
        assertTrue((shell.get(8, row - 1) >>> 24) > 0);
        // A facet at the equator is drawn edge to edge at full strength.
        assertEquals(0xFF, shell.get(0, row * 6 - 1) >>> 24);
        assertEquals(0xFF, shell.get(15, row * 6 - 1) >>> 24);
    }

    private static int peak(Raster raster) {
        int peak = 0;
        for (int pixel : raster.pixels()) {
            peak = Math.max(peak, pixel >>> 24);
        }
        return peak;
    }

    @Test
    void tearNarrowsAtBothTipsEvenWhileFading() {
        for (String suffix : List.of("", "_f1", "_f2")) {
            Raster tear = Raster.decode(files.get("assets/adapt/textures/item/fx/rift_tear" + suffix + ".png"));
            for (int y : List.of(0, tear.height() - 1)) {
                assertEquals(0, tear.get(0, y) >>> 24);
                assertEquals(0, tear.get(tear.width() - 1, y) >>> 24);
            }
            assertTrue((tear.get(tear.width() / 2, tear.height() / 2) >>> 24) > 0);
        }
    }

    @Test
    void solidModelsMatchTheClientCutsAtEveryFade() {
        for (FxPiece piece : FxPiece.values()) {
            String name = piece.look().modelName();
            JsonArray boxes = json("assets/adapt/models/item/fx/" + name + ".json").getAsJsonArray("elements");
            assertEquals(piece.cuts().size(), boxes.size());
            for (int i = 0; i < boxes.size(); i++) {
                JsonObject box = boxes.get(i).getAsJsonObject();
                assertEquals(6, box.getAsJsonObject("faces").size());
                assertEquals(piece.cuts().get(i).from(), corner(box.getAsJsonArray("from")));
                assertEquals(piece.cuts().get(i).to(), corner(box.getAsJsonArray("to")));
            }
            for (int fade = 1; fade <= PackLook.FADES; fade++) {
                String path = piece.look().model(fade).path();
                JsonObject child = json("assets/adapt/models/item/" + path + ".json");
                assertEquals("adapt:item/fx/" + name, child.get("parent").getAsString());
                assertFalse(child.has("elements"));
            }
        }
    }

    private static Vec3 corner(JsonArray values) {
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }
}
