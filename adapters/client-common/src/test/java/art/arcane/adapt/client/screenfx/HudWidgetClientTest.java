package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.RecordingDraw;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudWidgetClientTest {
    @AfterEach
    void reset() {
        HudWidgetClient.reset();
    }

    @Test
    void widgetsShowByKeyAndClearByKeyOrAll() {
        HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.PIPS, FxArgs.builder().text(HudWidgets.KEY, "a").integer(HudWidgets.COUNT, 2).build()));
        HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.PIPS, FxArgs.builder().text(HudWidgets.KEY, "b").integer(HudWidgets.COUNT, 1).build()));
        HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.HOURGLASS, FxArgs.builder().number(HudWidgets.VALUE, 0.5D).build()));
        assertEquals(List.of(HudWidgets.PIPS, HudWidgets.PIPS, HudWidgets.HOURGLASS), HudWidgetClient.showing());

        HudWidgetClient.accept(new FxFrame.HudClear(HudWidgets.PIPS, "a"));
        assertEquals(List.of(HudWidgets.PIPS, HudWidgets.HOURGLASS), HudWidgetClient.showing());

        HudWidgetClient.accept(new FxFrame.HudClear(HudWidgets.PIPS, null));
        assertEquals(List.of(HudWidgets.HOURGLASS), HudWidgetClient.showing());
    }

    @Test
    void pipsAndMetersStackUpwardsWithoutOverlap() {
        RecordingDraw draw = new RecordingDraw();
        int afterPips = HudWidgetClient.pips(draw, FxArgs.builder().integer(HudWidgets.COUNT, 1).integer(HudWidgets.MAX, 3).build(),
                0xFFFFFFFF, 200);
        assertEquals(192, afterPips);
        int afterMeter = HudWidgetClient.meter(draw, FxArgs.builder().number(HudWidgets.VALUE, 0.5D).text(HudWidgets.LABEL, "Vein").build(),
                0xFFFFFFFF, afterPips);
        assertEquals(174, afterMeter);
    }

    @Test
    void pipsDrawOneFillPerPipUpToMax() {
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.pips(draw, FxArgs.builder().integer(HudWidgets.COUNT, 2).integer(HudWidgets.MAX, 5).build(),
                0xFFFFFFFF, 0);

        assertEquals(5, draw.calls().stream().filter((String call) -> call.startsWith("fill")).count());
    }

    @Test
    void heartsSkinOnlyTheAbsorptionHeartsWhileAnyAreLeft() {
        RecordingDraw draw = new RecordingDraw();
        FxArgs bark = FxArgs.builder().text(HudWidgets.LABEL, "bark").flag(HudWidgets.ABSORPTION, true).build();
        HudWidgetClient.hearts(draw, bark, 0xFF000000, HudWidgetClient.HeartRows.of(20.0F, 20.0F, 8.0F));
        long cells = 27L;

        assertEquals(4L * cells, draw.calls().stream().filter((String call) -> call.startsWith("fill")).count());

        RecordingDraw spent = new RecordingDraw();
        assertFalse(HudWidgetClient.hearts(spent, bark, 0xFF000000, HudWidgetClient.HeartRows.of(20.0F, 20.0F, 0.0F)));
        assertTrue(spent.calls().isEmpty());
    }

    @Test
    void frozenIconIsGreyedWithItsHeldTimeUnderIt() {
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.icon(draw, FxArgs.builder().id(HudWidgets.ICON_ID, art.arcane.adapt.platform.value.Id.minecraft("speed"))
                .flag(HudWidgets.FROZEN, true).text(HudWidgets.LABEL, "1:05").build(), 0L, 0.0F, 0);

        assertTrue(draw.calls().stream().anyMatch((String call) -> call.startsWith("item minecraft:speed")));
        assertTrue(draw.calls().stream().anyMatch((String call) -> call.contains("1:05")));
        assertTrue(draw.calls().stream().anyMatch((String call) -> call.startsWith("fill") && call.endsWith("9a3a3a3a")));
    }

    @Test
    void iconRingDrainsFromItsStartOverTheTicks() {
        RecordingDraw full = new RecordingDraw();
        RecordingDraw half = new RecordingDraw();
        FxArgs args = FxArgs.builder().id(HudWidgets.ICON_ID, art.arcane.adapt.platform.value.Id.minecraft("feather"))
                .number(HudWidgets.FROM, 1.0D).number(HudWidgets.VALUE, 0.0D).build();
        HudWidgetClient.icon(full, args, 0L, 0.0F, 0);
        HudWidgetClient.icon(half, args, 0L, 0.5F, 0);

        long fullFills = full.calls().stream().filter((String call) -> call.startsWith("fill")).count();
        long halfFills = half.calls().stream().filter((String call) -> call.startsWith("fill")).count();
        assertEquals(76L, fullFills);
        assertEquals(38L, halfFills);
    }

    @Test
    void everyWidgetRendersWithoutArgs() {
        for (art.arcane.adapt.platform.value.Id widget : List.of(HudWidgets.HOURGLASS, HudWidgets.EFFECT_RING,
                HudWidgets.PIPS, HudWidgets.METER, HudWidgets.CHARGE_BAR, HudWidgets.CLOSING_ARC, HudWidgets.AIR_ROW,
                HudWidgets.FOOD_POUR, HudWidgets.COUNTER, HudWidgets.ICON, HudWidgets.RADIAL)) {
            HudWidgetClient.accept(new FxFrame.Hud(widget, FxArgs.EMPTY));
        }
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.render(draw);
        assertTrue(draw.calls().size() > 10);
    }

    @Test
    void radialDrawsOneSlotPerCountAndPicksOne() {
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.radial(draw, FxArgs.builder().integer(HudWidgets.COUNT, 4).integer(HudWidgets.VALUE, 1)
                .build(), 0xFFE8A33D);

        assertEquals(4, draw.calls().stream().filter((String call) -> call.startsWith("fill")).count());
        assertEquals(5, draw.calls().stream().filter((String call) -> call.startsWith("outline")).count());
    }

    @Test
    void menuHeaderOutlivesItsGraceOnlyWhileAScreenDraws() {
        HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.MENU_HEADER, FxArgs.builder().number(HudWidgets.VALUE, 40.0D)
                .build()));
        assertEquals(40.0D, HudWidgetClient.newest(HudWidgets.MENU_HEADER).number(HudWidgets.VALUE, 0.0D));
        HudWidgetClient.dropOlder(HudWidgets.MENU_HEADER, -1L);
        assertEquals(null, HudWidgetClient.newest(HudWidgets.MENU_HEADER));
    }
}
