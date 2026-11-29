package art.arcane.adapt.pack.bake;

import art.arcane.adapt.pack.raster.Raster;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The dark book's kit pieces ({@code kit/dark/}) are the light pieces with every drawn pixel turned by the tone rule and
 * the same slices; the bookmark is cloth on either paper and has none.
 */
class DarkKitTexturesTest {
    private static final String BOOKMARK = "bookmark.png";

    @Test
    void everyDarkPieceIsItsLightPieceTurned() throws IOException {
        Path kit = Builtin.root().resolve("assets/adapt/textures/gui/kit");
        Path dark = kit.resolve("dark");
        List<String> pieces = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(kit, "*.png")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.equals(BOOKMARK)) {
                    assertFalse(Files.exists(dark.resolve(name)));
                    continue;
                }
                pieces.add(name);
                Raster want = ArtRules.dark(Raster.decode(Files.readAllBytes(file)));
                Raster got = Raster.decode(Files.readAllBytes(dark.resolve(name)));
                assertEquals(want.width(), got.width(), name);
                assertEquals(want.height(), got.height(), name);
                for (int y = 0; y < want.height(); y++) {
                    for (int x = 0; x < want.width(); x++) {
                        int a = want.get(x, y);
                        int b = got.get(x, y);
                        assertEquals((a >>> 24) == 0 ? 0 : a, (b >>> 24) == 0 ? 0 : b, name + " " + x + "," + y);
                    }
                }
                String slice = name.replace(".png", ".json");
                assertEquals(Files.readString(kit.resolve(slice)), Files.readString(dark.resolve(slice)), slice);
            }
        }
        assertTrue(pieces.size() > 20);
    }
}
