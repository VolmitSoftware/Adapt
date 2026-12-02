package art.arcane.adapt.client.fidelity;

import art.arcane.adapt.client.art.ArtClient;
import art.arcane.adapt.client.entity.EntityStyles;
import art.arcane.adapt.client.field.FieldClient;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.gravity.GravityClient;
import art.arcane.adapt.client.hold.HoldClient;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.client.layer.LayerClient;
import art.arcane.adapt.client.marks.MarkClient;
import art.arcane.adapt.client.motion.MotionClient;
import art.arcane.adapt.client.projectile.ProjectileClient;
import art.arcane.adapt.client.screenfx.ScreenClient;
import art.arcane.adapt.client.surface.SurfaceClient;
import art.arcane.adapt.client.time.TimeClient;
import art.arcane.adapt.client.wave.WaveClient;
import art.arcane.adapt.client.world.WorldLayers;

/** Starts every client system of the fidelity runtime. Each loader calls it at client construction. */
public final class ClientFidelity {
    private ClientFidelity() {
    }

    public static void init() {
        FxClient.init();
        WorldLayers.init();
        EntityStyles.init();
        BindingKeys.init();
        MotionClient.init();
        HoldClient.init();
        ProjectileClient.init();
        FieldClient.init();
        SurfaceClient.init();
        TimeClient.init();
        MarkClient.init();
        LayerClient.init();
        ScreenClient.init();
        WaveClient.init();
        GravityClient.init();
        ArtClient.init();
    }
}
