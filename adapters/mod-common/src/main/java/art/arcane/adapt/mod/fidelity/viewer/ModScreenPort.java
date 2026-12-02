package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/** Screen effect frames. */
public final class ModScreenPort implements ScreenPort {
    private static final String RESULT_CHANNEL = "adapt:result_bar";
    private static final int RESULT_COLOR = 0x7FD957;

    @Override
    public boolean renders(PlayerRef viewer) {
        return viewer != null && viewer.isOnline() && FidelityChannels.has(viewer.uuid(), FidelityProtocol.WORLD_UI);
    }

    @Override
    public boolean play(PlayerRef viewer, ScreenFx effect) {
        if (effect == null || !renders(viewer)) {
            return false;
        }
        int color = effect.color() == null ? FxFrame.NO_COLOR : effect.color().packed();
        float strength = Float.isFinite(effect.strength()) ? Math.max(0.0F, Math.min(1.0F, effect.strength())) : 0.0F;
        FidelityChannels.send(viewer.uuid(), new FxFrame.ScreenFx(effect.effect(), strength,
                Math.max(0, effect.fadeInTicks()), effect.holdTicks(), Math.max(0, effect.fadeOutTicks()), color),
                FxPriority.GAMEPLAY);
        return true;
    }

    @Override
    public void stop(PlayerRef viewer, Id effect) {
        if (effect != null && renders(viewer)) {
            FidelityChannels.send(viewer.uuid(), new FxFrame.ScreenFxStop(effect), FxPriority.GAMEPLAY);
        }
    }

    @Override
    public boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
        if (widget == null || !renders(viewer)) {
            return false;
        }
        FidelityChannels.send(viewer.uuid(), new FxFrame.Hud(widget, args == null ? FxArgs.EMPTY : args),
                FxPriority.GAMEPLAY);
        return true;
    }

    @Override
    public void clearHud(PlayerRef viewer, Id widget) {
        if (widget != null && renders(viewer)) {
            FidelityChannels.send(viewer.uuid(), new FxFrame.HudClear(widget, null), FxPriority.GAMEPLAY);
        }
    }

    @Override
    public boolean resultBar(PlayerRef viewer, BlockRef block, float fill, int ticks) {
        if (block == null || !renders(viewer) || !Float.isFinite(fill)) {
            return false;
        }
        Vec3 top = new Vec3(block.x() + 0.5D, block.y() + 1.25D, block.z() + 0.5D);
        String key = block.x() + "," + block.y() + "," + block.z();
        FidelityChannels.send(viewer.uuid(), new FxFrame.Mark(RESULT_CHANNEL, key, FxFrame.Mark.Kind.HEALTH_BAR, top,
                Vec3.ZERO, FxFrame.NO_ENTITY, null, RESULT_COLOR, 1.0F, 1.0F, false, true, Math.max(1, ticks), null,
                Math.max(0.0F, Math.min(2.0F, fill))), FxPriority.GAMEPLAY);
        return true;
    }
}
