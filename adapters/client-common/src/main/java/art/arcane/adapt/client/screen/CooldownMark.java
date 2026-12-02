package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.hud.HudPaint;
import art.arcane.adapt.client.hud.HudStatusEntry;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.engine.skill.LegacyContentNames;

import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * An adaptation's cooldown beside its key binding: a clock wipe that empties with the seconds left, or its charges as
 * pips, read live from the HUD's glyphs so it matches the HUD. Blank while the adaptation is ready, and while no
 * HUD is attached, as in the pack bake.
 */
public final class CooldownMark extends UiNode {
    private static final int DIAL = 9;
    private static final int PIP = 3;
    private static final int WIDTH = 34;
    private static final String STATUS_PREFIX = "adapt:status:";
    private static volatile Supplier<List<HudStatusEntry>> statuses = List::of;
    private static volatile LongSupplier clock = () -> 0L;

    private final String cooldownPurpose;
    private final String chargesPurpose;

    CooldownMark(String id, String adaptationId) {
        super(id);
        String owner = STATUS_PREFIX + LegacyContentNames.of(adaptationId) + ".";
        this.cooldownPurpose = owner + "cooldown";
        this.chargesPurpose = owner + "charges";
    }

    @Override
    public String kind() {
        return "cooldown";
    }

    @Override
    public void describe(Map<String, String> state) {
        HudStatusEntry entry = status(cooldownPurpose);
        long now = now();
        state.put("seconds", entry == null || entry.remaining(now) <= 0L ? "0" : Integer.toString(entry.secondsLeft(now)));
    }

    @Override
    public int preferredWidth(UiDraw metrics) {
        return WIDTH;
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        return Math.max(DIAL, metrics.lineHeight());
    }

    @Override
    protected void paint(UiFrame frame) {
        UiDraw draw = frame.draw();
        int track = (frame.theme().textMuted() & 0x00FFFFFF) | 0x60000000;
        int sweep = frame.theme().accent() | 0xFF000000;
        long now = now();
        int top = bounds().y() + (bounds().height() - DIAL) / 2;
        int left = bounds().x();
        HudStatusEntry cooldown = status(cooldownPurpose);
        if (cooldown != null && cooldown.glyph() == HudGlyph.COOLDOWN && cooldown.remaining(now) > 0L) {
            HudPaint.wipe(draw, left, top, DIAL, 0.0, 1.0, track);
            HudPaint.wipe(draw, left, top, DIAL, 0.0, cooldown.fractionLeft(now), sweep);
            String seconds = cooldown.secondsLeft(now) + "s";
            draw.text(seconds, left + DIAL + 3, bounds().y() + (bounds().height() - draw.lineHeight()) / 2 + 1,
                    frame.theme().text(), false);
            return;
        }
        HudStatusEntry charges = status(chargesPurpose);
        if (charges != null && charges.glyph() == HudGlyph.CHARGES && charges.maxStacks() > 0) {
            int max = Math.min(charges.maxStacks(), WIDTH / (PIP + 1));
            int pipTop = bounds().y() + (bounds().height() - PIP) / 2;
            for (int index = 0; index < max; index++) {
                int x = left + index * (PIP + 1);
                draw.fill(x, pipTop, x + PIP, pipTop + PIP, index < charges.stacks() ? sweep : track);
            }
        }
    }

    /** Attaches the HUD the marks read: its live statuses and its clock in milliseconds. */
    public static void attach(Supplier<List<HudStatusEntry>> hudStatuses, LongSupplier hudClock) {
        statuses = hudStatuses;
        clock = hudClock;
    }

    private static long now() {
        return clock.getAsLong();
    }

    private static HudStatusEntry status(String purpose) {
        List<HudStatusEntry> live = statuses.get();
        for (int index = 0; index < live.size(); index++) {
            HudStatusEntry entry = live.get(index);
            if (entry.purpose().equals(purpose)) {
                return entry;
            }
        }
        return null;
    }
}
