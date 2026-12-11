package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.client.view.RecipeCycle;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.pack.raster.RasterTextures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * {@link RecipeSamples}' pages drawn off screen for a person to look at: with {@code ADAPT_RECIPE_PREVIEW=<folder>} in the
 * environment it writes the shaped, smithing, alternatives and station pages on light and dark paper, and the
 * alternatives page again one cycle later. Without the variable it does nothing.
 */
class RecipePreviewTest {
    private static final long CYCLE = RecipeView.Item.CYCLE_TICKS * RecipeCycle.TICK_MILLIS;

    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    @Test
    void writeSamples() throws IOException {
        String folder = System.getenv("ADAPT_RECIPE_PREVIEW");
        Assumptions.assumeTrue(folder != null, "preview run only");
        Path out = Path.of(folder);
        Files.createDirectories(out);
        for (PageTone tone : PageTone.values()) {
            String suffix = tone.name().toLowerCase(Locale.ROOT);
            write(out.resolve("shaped-" + suffix + ".png"), tone, RecipeSamples.ELEVATOR, 0L);
            write(out.resolve("smithing-" + suffix + ".png"), tone, RecipeSamples.REFORGE, 0L);
            write(out.resolve("alternatives-" + suffix + ".png"), tone, RecipeSamples.PATCH, 0L);
            write(out.resolve("alternatives-" + suffix + "-2.png"), tone, RecipeSamples.PATCH, CYCLE);
            write(out.resolve("station-" + suffix + ".png"), tone, RecipeSamples.RUNES, 0L);
        }
    }

    private static void write(Path file, PageTone tone, String adaptationId, long later) throws IOException {
        PageTone.show(tone);
        RasterTextures files = new RasterTextures(ThemedPanelPreviewTest::read);
        UiSpriteCache sprites = new UiSpriteCache(files);
        ScreenFixture fixture = new ScreenFixture(480, 270, 2.0, RecipeSamples.catalog(), RecipeSamples.player(), true);
        fixture.state.acceptRecipes(RecipeSamples.recipes());
        fixture.router.themes().setReducedMotion(true);
        fixture.router.open(new Route.Adaptation(adaptationId));
        fixture.clock.advance(KitScreen.OPEN_MILLIS * 4);
        fixture.clock.advance(Math.floorMod(-fixture.clock.motion().now(), CYCLE) + later);
        ThemedPanelPreviewTest.png(file, tone, 480, 270, (KitScreen) fixture.host.current(), files, sprites);
    }
}
