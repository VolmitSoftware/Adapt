package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.RecordingDraw;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    void crosshairWidgetsLeaveTheAimPointClear() {
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.closingArc(draw, 0xFFE8C15A, 0.0F);
        HudWidgetClient.closingArc(draw, 0xFFE8C15A, 0.5F);
        HudWidgetClient.chargeBar(draw, FxArgs.builder().number(HudWidgets.VALUE, 1.0D).build(), 0xFFE8C15A, 1.0F);
        int cx = draw.width() / 2;
        int cy = draw.height() / 2;
        int clear = HudWidgetClient.CROSSHAIR_CLEAR;
        List<int[]> fills = fills(draw);
        assertTrue(fills.size() >= 8);
        for (int[] fill : fills) {
            boolean overlaps = fill[0] < cx + clear && fill[2] > cx - clear && fill[1] < cy + clear && fill[3] > cy - clear;
            assertFalse(overlaps, "fill " + fill[0] + "," + fill[1] + "," + fill[2] + "," + fill[3] + " covers the aim point");
        }
        RecordingDraw counted = new RecordingDraw();
        HudWidgetClient.counter(counted, FxArgs.builder().integer(HudWidgets.COUNT, 12).build(), 0xFFE8C15A);
        String text = counted.calls().stream().filter((String call) -> call.startsWith("text ")).findFirst().orElseThrow();
        int left = Integer.parseInt(text.substring(5, text.indexOf(',')));
        assertTrue(left >= cx + clear, "the counter starts at " + left + ", inside the aim point's clear square");
    }

    @Test
    void closingArcBracketsShortenAsTheWindowCloses() {
        RecordingDraw full = new RecordingDraw();
        HudWidgetClient.closingArc(full, 0xFFE8C15A, 0.0F);
        RecordingDraw half = new RecordingDraw();
        HudWidgetClient.closingArc(half, 0xFFE8C15A, 0.5F);
        RecordingDraw spent = new RecordingDraw();
        HudWidgetClient.closingArc(spent, 0xFFE8C15A, 1.0F);
        assertTrue(span(fills(full)) > span(fills(half)));
        assertTrue(spent.calls().isEmpty());
    }

    private static List<int[]> fills(RecordingDraw draw) {
        return draw.calls().stream().filter((String call) -> call.startsWith("fill ")).map((String call) -> {
            String[] parts = call.substring(5, call.indexOf(' ', 5)).split(",");
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])};
        }).toList();
    }

    private static int span(List<int[]> fills) {
        int top = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (int[] fill : fills) {
            top = Math.min(top, fill[1]);
            bottom = Math.max(bottom, fill[3]);
        }
        return bottom - top;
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
    void radialDrawsEachSlotsOwnIconAndDimsTheUnpicked() {
        RecordingDraw draw = new RecordingDraw();
        HudWidgetClient.radial(draw, FxArgs.builder().integer(HudWidgets.COUNT, 3).integer(HudWidgets.VALUE, 0)
                .id(HudWidgets.ICON_ID, Id.minecraft("potion")).id(HudWidgets.ICON_ID + 0, Id.minecraft("potion"))
                .id(HudWidgets.ICON_ID + 1, Id.minecraft("splash_potion")).id(HudWidgets.ICON_ID + 2, Id.minecraft("lingering_potion"))
                .build(), 0xFFE8A33D);

        for (String item : List.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion")) {
            assertEquals(1L, draw.calls().stream().filter((String call) -> call.startsWith("item " + item + " ")).count(), item);
        }
        assertEquals(2L, draw.calls().stream().filter((String call) -> call.startsWith("fill") && call.endsWith("8a101010")).count());
    }

    @Test
    void pulsingIconFlashesItsColourOnceWithoutAWhitePlate() {
        FxArgs args = FxArgs.builder().id(HudWidgets.ICON_ID, Id.minecraft("speed")).flag(HudWidgets.PULSE, true)
                .color(HudWidgets.COLOR, Rgb.of(0x7A3FB0)).build();
        RecordingDraw fresh = new RecordingDraw();
        HudWidgetClient.icon(fresh, args, 0L, 0.0F, 0);
        RecordingDraw later = new RecordingDraw();
        HudWidgetClient.icon(later, args, 1_000L, 0.0F, 0);

        assertTrue(fresh.calls().stream().anyMatch((String call) -> call.startsWith("outline")));
        assertTrue(fresh.calls().stream().noneMatch((String call) -> call.startsWith("fill")));
        assertTrue(later.calls().stream().noneMatch((String call) -> call.startsWith("outline")));
    }

    @Test
    void pulsingEffectRingKeepsItsColourAndEasesItsAlpha() {
        FxArgs args = FxArgs.builder().number(HudWidgets.VALUE, 1.0D).flag(HudWidgets.PULSE, true).build();
        Set<Integer> alphas = new HashSet<>();
        for (long now = 0L; now < 900L; now += 50L) {
            RecordingDraw draw = new RecordingDraw();
            HudWidgetClient.effectRing(draw, args, 0xFF64E1FF, now);
            String color = draw.calls().get(0).split(" ")[2];
            assertTrue(color.endsWith("64e1ff"), color);
            alphas.add(Integer.parseUnsignedInt(color, 16) >>> 24);
        }
        assertTrue(alphas.size() > 4);
    }

    @Test
    void aHeaderReceivedWithoutAnActiveContainerLeavesOrdinaryWidgetsAlone() {
        HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.METER, FxArgs.builder().number(HudWidgets.VALUE, 0.5D).build()));
        assertTrue(HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.MENU_HEADER,
                FxArgs.builder().number(HudWidgets.VALUE, 40.0D).build())));

        assertNull(HudWidgetClient.newest(HudWidgets.MENU_HEADER));
        assertEquals(List.of(HudWidgets.METER), HudWidgetClient.showing());
        assertEquals(0.5D, HudWidgetClient.newest(HudWidgets.METER).number(HudWidgets.VALUE, 0.0D));
    }
}
