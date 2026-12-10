package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.skin.SkinPainter;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.FakeResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitDraw;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuHeaderClientTest {
    private static final String RIFT = SkinPainter.ROOT + "rift/";
    private static final String GOLEMANCY = SkinPainter.ROOT + "golemancy/";

    private static KitDraw draw() {
        FakeResources resources = new FakeResources();
        for (String folder : List.of(RIFT, RIFT + "dark/", GOLEMANCY, GOLEMANCY + "dark/")) {
            resources.put(folder + "page.png", FakeResources.png(32, 32))
                    .put(folder + "page.json", FakeResources.text("{\"border\": 10}"))
                    .put(folder + "panel.png", FakeResources.png(12, 12))
                    .put(folder + "panel.json", FakeResources.text("{\"border\": 4}"));
        }
        return new KitDraw().withSprites(new UiSpriteCache(resources));
    }

    private static FxArgs header(String kit, double distance) {
        return FxArgs.builder().id(HudWidgets.ICON_ID, Id.minecraft("brewing_stand")).text(HudWidgets.KIT, kit)
                .number(HudWidgets.VALUE, distance).build();
    }

    @Test
    void theHeaderIsTheKitPlateAboveTheWindowWithItsItemAndDistance() {
        KitDraw draw = draw();

        MenuHeaderClient.paint(draw, 100, 50, header("rift", 41.6D), PageTone.LIGHT);

        List<String> blits = draw.calls("blit");
        assertTrue(blits.getFirst().startsWith("blit " + RIFT + "panel.png 96,30 "), blits.toString());
        assertTrue(blits.stream().allMatch((String call) -> call.contains(RIFT + "panel.png")), blits.toString());
        assertEquals(List.of("item minecraft:brewing_stand 102,32"), draw.calls("item"));
        assertEquals(1, draw.calls("text").size());
        assertTrue(draw.calls("text").getFirst().endsWith(" 42m"), draw.calls("text").toString());
    }

    @Test
    void aWindowOpenedNearbyShowsNoDistanceAndAKitWithoutArtUsesTheFallbackDarkArt() {
        KitDraw draw = draw();

        MenuHeaderClient.paint(draw, 0, 40, header("kinetics", 0D), PageTone.DARK);

        assertTrue(draw.calls("blit").getFirst().startsWith("blit " + GOLEMANCY + "dark/panel.png -4,20 "), draw.calls("blit").toString());
        assertTrue(draw.calls("text").isEmpty());
    }
}
