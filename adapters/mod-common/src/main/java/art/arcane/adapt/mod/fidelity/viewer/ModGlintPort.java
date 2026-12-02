package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.GlintPort;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.world.WorldUiViewers;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;

/** Glint frames to viewers in range of the holder; a strength below 0 clears the slot back to the item's own. */
public final class ModGlintPort implements GlintPort {
    public static final float CLEAR = -1.0F;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean glint(EntityRef holder, EquipmentSlot slot, float from, float to, int ticks) {
        if (holder == null || !holder.isValid() || slot == null || !Float.isFinite(from) || !Float.isFinite(to)) {
            return false;
        }
        send(holder, new FxFrame.Glint(holder.entityId(), slot.ordinal(), clamp(from), clamp(to), Math.max(0, ticks)));
        return true;
    }

    @Override
    public void clear(EntityRef holder, EquipmentSlot slot) {
        if (holder != null && holder.isValid() && slot != null) {
            send(holder, new FxFrame.Glint(holder.entityId(), slot.ordinal(), CLEAR, CLEAR, 0));
        }
    }

    private static void send(EntityRef holder, FxFrame.Glint frame) {
        WorldUiViewers.send(holder.location(), WorldUiViewers.RANGE, frame, FxPriority.GAMEPLAY);
    }

    private static float clamp(float strength) {
        return Math.max(0.0F, Math.min(1.0F, strength));
    }
}
