package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Shockwave frames to clients in range. */
public final class ModShockPort implements ShockPort {
    private static final double VIEW_MARGIN = 24.0D;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean shock(Loc center, ShockSpec spec) {
        if (center == null || center.world() == null || spec == null || !Double.isFinite(spec.radius())
                || spec.radius() <= 0.0D) {
            return false;
        }
        double strength = Double.isFinite(spec.strength()) ? Math.max(0.0D, spec.strength()) : 1.0D;
        Vec3 direction = spec.direction() == null || !spec.direction().isFinite() ? Vec3.ZERO : spec.direction();
        double cone = Double.isFinite(spec.coneDegrees()) ? Math.max(0.0D, Math.min(360.0D, spec.coneDegrees())) : 360.0D;
        FxFrame.Shock frame = new FxFrame.Shock(center.position(), spec.radius(), strength,
                Math.max(1, spec.travelTicks()), direction, cone);
        WorldUiViewers.send(center, spec.radius() + VIEW_MARGIN, frame, FxPriority.COMBAT);
        return true;
    }
}
