package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.pack.raster.RasterTextures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The Golemancy guide drawn off screen for a person to look at: with {@code ADAPT_GUIDE_PREVIEW=<folder>} in the
 * environment it writes the skill page with its Guide button, the index, the Crook's recipe page, the how-to page for
 * building a golem and a locked page, on light and dark paper. Without the variable it does nothing.
 */
class GuidePreviewTest {
    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    @Test
    void writeSamples() throws IOException {
        String folder = System.getenv("ADAPT_GUIDE_PREVIEW");
        Assumptions.assumeTrue(folder != null, "preview run only");
        Path out = Path.of(folder);
        Files.createDirectories(out);
        for (PageTone tone : PageTone.values()) {
            String suffix = tone.name().toLowerCase(Locale.ROOT);
            write(out.resolve("skill-" + suffix + ".png"), tone, 480, 270, new Route.Skill(GuideSamples.SKILL));
            write(out.resolve("index-" + suffix + ".png"), tone, 480, 270, new Route.Guide(GuideSamples.SKILL, ""));
            write(out.resolve("crook-" + suffix + ".png"), tone, 480, 270, new Route.Guide(GuideSamples.SKILL, "crook"));
            write(out.resolve("build-" + suffix + ".png"), tone, 480, 270, new Route.Guide(GuideSamples.SKILL, "build"));
            write(out.resolve("gather-" + suffix + ".png"), tone, 480, 270, new Route.Guide(GuideSamples.SKILL, "gather"));
            write(out.resolve("unlocks-" + suffix + ".png"), tone, 480, 270, new Route.Guide(GuideSamples.SKILL, "unlocks"));
        }
        write(out.resolve("build-compact-light.png"), PageTone.LIGHT, 427, 240, new Route.Guide(GuideSamples.SKILL, "build"));
    }

    private static void write(Path file, PageTone tone, int width, int height, Route route) throws IOException {
        PageTone.show(tone);
        RasterTextures files = new RasterTextures(ThemedPanelPreviewTest::read);
        UiSpriteCache sprites = new UiSpriteCache(files);
        ScreenFixture fixture = new ScreenFixture(width, height, 2.0, GuideSamples.catalog(), GuideSamples.player(), true);
        fixture.state.acceptSkillGuides("Guide", List.of(GuideSamples.guide()));
        fixture.router.themes().setReducedMotion(true);
        fixture.router.open(route);
        fixture.clock.advance(KitScreen.OPEN_MILLIS * 4);
        ThemedPanelPreviewTest.png(file, tone, width, height, (KitScreen) fixture.host.current(), files, sprites);
    }
}
