package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.FxFrameCodec;
import art.arcane.adapt.client.skin.SkinPainter;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.FakeResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.KitDraw;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuHeaderClientTest {
    private static final String RIFT = SkinPainter.ROOT + "rift/";
    private static final String GOLEMANCY = SkinPainter.ROOT + "golemancy/";

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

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

    @Test
    void aDecodedHeaderDrawsUntilTheMatchingClearFrame() throws Exception {
        TestMenu menu = new TestMenu(32);
        MenuHeaderClient.ActiveMenu active = new MenuHeaderClient.ActiveMenu(menu, new Object());
        HudWidgetClient.reset();
        try {
            FxFrame.Hud show = new FxFrame.Hud(HudWidgets.MENU_HEADER, header("rift", 41.6D));
            FxFrame.Hud decoded = (FxFrame.Hud) FxFrameCodec.decode(FxFrameCodec.encode(show));
            MenuHeaderClient.show(active, decoded.args());
            KitDraw open = draw();
            MenuHeaderClient.render(open, 100, 50, menu, active);

            assertTrue(open.calls("blit").getFirst().contains("/rift/"));
            assertEquals(List.of("item minecraft:brewing_stand 102,32"), open.calls("item"));
            assertTrue(open.calls("text").getFirst().endsWith(" 42m"));

            FxFrame.HudClear clear = new FxFrame.HudClear(HudWidgets.MENU_HEADER, null);
            assertTrue(HudWidgetClient.accept(FxFrameCodec.decode(FxFrameCodec.encode(clear))));
            KitDraw closed = draw();
            MenuHeaderClient.render(closed, 100, 50, menu, active);
            assertTrue(closed.calls("blit").isEmpty());
            assertTrue(closed.calls("item").isEmpty());
            assertTrue(closed.calls("text").isEmpty());
        } finally {
            HudWidgetClient.reset();
        }
    }

    @Test
    void aRecipeBookOverlayCanHideTheContentsWithoutExpiringTheSameContainersHeader() throws Exception {
        TestMenu menu = new TestMenu(32);
        Object world = new Object();
        MenuHeaderClient.ActiveMenu active = new MenuHeaderClient.ActiveMenu(menu, world);
        HudWidgetClient.reset();
        try {
            MenuHeaderClient.show(active, header("rift", 0D));
            KitDraw before = draw();
            MenuHeaderClient.render(before, 100, 50, menu, active);
            assertEquals(List.of("item minecraft:brewing_stand 102,32"), before.calls("item"));

            Thread.sleep(1_800L);
            MenuHeaderClient.tick(new MenuHeaderClient.ActiveMenu(menu, world));

            KitDraw restored = draw();
            MenuHeaderClient.render(restored, 100, 50, menu, active);
            assertEquals(before.calls("item"), restored.calls("item"));
        } finally {
            HudWidgetClient.reset();
        }
    }

    @Test
    void aDifferentContainerWithTheSameIdCannotInheritTheHeader() {
        Object world = new Object();
        MenuHeaderClient.ActiveMenu portable = new MenuHeaderClient.ActiveMenu(new TestMenu(32), world);
        MenuHeaderClient.ActiveMenu plain = new MenuHeaderClient.ActiveMenu(new TestMenu(32), world);
        FxArgs header = header("rift", 0D);

        MenuHeaderClient.show(portable, header);
        assertNull(MenuHeaderClient.args(plain));
        assertNull(MenuHeaderClient.args(portable));

        MenuHeaderClient.show(portable, header);
        MenuHeaderClient.tick(null);
        assertNull(MenuHeaderClient.args(plain));
    }

    @Test
    void aNewHeaderReplacesTheOldPayloadAndWorldChangesAndResetDiscardIt() {
        TestMenu menu = new TestMenu(32);
        MenuHeaderClient.ActiveMenu active = new MenuHeaderClient.ActiveMenu(menu, new Object());
        FxArgs first = header("rift", 0D);
        FxArgs replacement = header("golemancy", 8D);

        MenuHeaderClient.show(active, first);
        MenuHeaderClient.show(active, replacement);
        assertSame(replacement, MenuHeaderClient.args(active));
        assertNull(MenuHeaderClient.args(new MenuHeaderClient.ActiveMenu(menu, new Object())));
        assertNull(MenuHeaderClient.args(active));

        MenuHeaderClient.show(active, first);
        HudWidgetClient.reset();
        assertNull(MenuHeaderClient.args(active));

        MenuHeaderClient.show(null, replacement);
        assertNull(MenuHeaderClient.args(active));
    }

    private static final class TestMenu extends AbstractContainerMenu {
        private TestMenu(int id) {
            super(null, id);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }
}
