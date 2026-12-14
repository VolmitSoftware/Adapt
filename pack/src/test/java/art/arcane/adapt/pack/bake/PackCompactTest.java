package art.arcane.adapt.pack.bake;

import art.arcane.adapt.pack.raster.Raster;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackCompactTest {
    @Test
    void jsonLosesOnlyTheWhitespaceOutsideItsStrings() {
        String pretty = "{\n  \"a b\": \"x \\\" y\\\\\",\n\t\"c\": [ 1, 2 ]\r\n}\n";
        assertEquals("{\"a b\":\"x \\\" y\\\\\",\"c\":[1,2]}", new String(PackCompact.minify(pretty.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
    }

    @Test
    void aFontTextureWhoseBytesAnotherTextureHoldsIsDroppedAndItsProvidersDrawTheOneKept() {
        Raster dot = new Raster(2, 2);
        dot.set(0, 0, 0xFF112233);
        Raster line = new Raster(2, 1);
        line.set(1, 0, 0xFF445566);
        TreeMap<String, byte[]> files = new TreeMap<>();
        files.put("assets/adapt/textures/font/a/g0.png", dot.png());
        files.put("assets/adapt/textures/font/b/g0.png", dot.png());
        files.put("assets/adapt/textures/font/c/g0.png", line.png());
        files.put("assets/adapt/textures/gui/skill/x.png", line.png());
        files.put("assets/adapt/textures/gui/skill/y.png", line.png());
        files.put("assets/adapt/font/b.json", font("adapt:font/b/g0.png"));
        files.put("assets/adapt/font/c.json", font("adapt:font/c/g0.png"));

        Map<String, String> moved = PackCompact.compact(files);

        assertEquals(Map.of("assets/adapt/textures/font/b/g0.png", "assets/adapt/textures/font/a/g0.png",
                "assets/adapt/textures/font/c/g0.png", "assets/adapt/textures/gui/skill/x.png"), moved);
        assertEquals(Set.of("assets/adapt/textures/font/a/g0.png", "assets/adapt/textures/gui/skill/x.png", "assets/adapt/textures/gui/skill/y.png",
                "assets/adapt/font/b.json", "assets/adapt/font/c.json"), files.keySet());
        assertEquals("{\"providers\":[{\"type\":\"bitmap\",\"file\":\"adapt:font/a/g0.png\",\"ascent\":7,\"chars\":[\"\ue000\"]}]}",
                new String(files.get("assets/adapt/font/b.json"), StandardCharsets.UTF_8));
        assertTrue(new String(files.get("assets/adapt/font/c.json"), StandardCharsets.UTF_8).contains("\"file\":\"adapt:gui/skill/x.png\""));
    }

    private static byte[] font(String file) {
        return ("{\n  \"providers\": [\n    {\"type\": \"bitmap\", \"file\": \"" + file + "\", \"ascent\": 7, \"chars\": [\"\\ue000\"]}\n  ]\n}\n")
                .getBytes(StandardCharsets.UTF_8);
    }
}
