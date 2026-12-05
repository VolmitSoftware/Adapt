package art.arcane.adapt.mod.fidelity;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mob.NavigationPort;
import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.api.viewer.GlintPort;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MenuPort;
import art.arcane.adapt.api.viewer.NameplatePort;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.viewer.ViewerBlockPort;
import art.arcane.adapt.api.world.AnvilCostPort;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.api.world.BreakSoundPort;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BuoyancyPort;
import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.api.world.DestroySpeedPort;
import art.arcane.adapt.api.world.EnchantLevelPort;
import art.arcane.adapt.api.world.EnchantOffersPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FoodPort;
import art.arcane.adapt.api.world.MapPort;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.mod.fidelity.decoy.ModDecoyPort;
import art.arcane.adapt.mod.fidelity.field.ModAnchorPort;
import art.arcane.adapt.mod.fidelity.field.ModFieldPort;
import art.arcane.adapt.mod.fidelity.hold.ModHoldPort;
import art.arcane.adapt.mod.fidelity.input.ModBindingPort;
import art.arcane.adapt.mod.fidelity.mob.ModAccentPort;
import art.arcane.adapt.mod.fidelity.mob.ModNavigationPort;
import art.arcane.adapt.mod.fidelity.motion.ModGravityPort;
import art.arcane.adapt.mod.fidelity.motion.ModMotionPort;
import art.arcane.adapt.mod.fidelity.net.ModClientFeatures;
import art.arcane.adapt.mod.fidelity.net.ModFidelityTransport;
import art.arcane.adapt.mod.fidelity.projectile.ModBoltPort;
import art.arcane.adapt.mod.fidelity.projectile.ModThrownPort;
import art.arcane.adapt.mod.fidelity.viewer.ModClientStatePort;
import art.arcane.adapt.mod.fidelity.viewer.ModGlintPort;
import art.arcane.adapt.mod.fidelity.viewer.ModLayerPort;
import art.arcane.adapt.mod.fidelity.viewer.ModMarkPort;
import art.arcane.adapt.mod.fidelity.viewer.ModMenuPort;
import art.arcane.adapt.mod.fidelity.viewer.ModNameplatePort;
import art.arcane.adapt.mod.fidelity.viewer.ModScreenPort;
import art.arcane.adapt.mod.fidelity.viewer.ModViewerBlockPort;
import art.arcane.adapt.mod.fidelity.world.ModAnvilCostPort;
import art.arcane.adapt.mod.fidelity.world.ModAnvilLimitPort;
import art.arcane.adapt.mod.fidelity.world.ModBreakSoundPort;
import art.arcane.adapt.mod.fidelity.world.ModBreakWavePort;
import art.arcane.adapt.mod.fidelity.world.ModBuoyancyPort;
import art.arcane.adapt.mod.fidelity.world.ModCompassPort;
import art.arcane.adapt.mod.fidelity.world.ModDestroySpeedPort;
import art.arcane.adapt.mod.fidelity.world.ModEnchantLevelPort;
import art.arcane.adapt.mod.fidelity.world.ModEnchantOffersPort;
import art.arcane.adapt.mod.fidelity.world.ModFlyInPort;
import art.arcane.adapt.mod.fidelity.world.ModFoodPort;
import art.arcane.adapt.mod.fidelity.world.ModMapPort;
import art.arcane.adapt.mod.fidelity.world.ModMerchantPort;
import art.arcane.adapt.mod.fidelity.world.ModRedstonePort;
import art.arcane.adapt.mod.fidelity.world.ModShockPort;
import art.arcane.adapt.mod.fidelity.world.ModSurfacePort;
import art.arcane.adapt.mod.fidelity.world.ModTimePort;
import art.arcane.adapt.mod.fidelity.world.ModUseTimePort;
import art.arcane.adapt.mod.registry.ModDeclaredContent;
import art.arcane.adapt.platform.EngineFeature;

/** Installs every fidelity port of a mod server and answers the engine features they stand for. */
public final class ModFidelity {
    private ModFidelity() {
    }

    public static void install() {
        AdaptPorts.install(FidelityChannels.Transport.class, new ModFidelityTransport());
        AdaptPorts.install(ClientFeatures.class, new ModClientFeatures());
        AdaptPorts.install(DeclaredContent.class, new ModDeclaredContent());
        AdaptPorts.install(HoldPort.class, new ModHoldPort());
        AdaptPorts.install(ThrownPort.class, new ModThrownPort());
        AdaptPorts.install(BoltPort.class, new ModBoltPort());
        AdaptPorts.install(FieldPort.class, new ModFieldPort());
        AdaptPorts.install(AnchorPort.class, new ModAnchorPort());
        AdaptPorts.install(SurfacePort.class, new ModSurfacePort());
        AdaptPorts.install(TimePort.class, new ModTimePort());
        AdaptPorts.install(BreakWavePort.class, new ModBreakWavePort());
        AdaptPorts.install(ShockPort.class, new ModShockPort());
        AdaptPorts.install(FlyInPort.class, new ModFlyInPort());
        AdaptPorts.install(EnchantOffersPort.class, new ModEnchantOffersPort());
        AdaptPorts.install(LayerPort.class, new ModLayerPort());
        AdaptPorts.install(MarkPort.class, new ModMarkPort());
        AdaptPorts.install(ScreenPort.class, new ModScreenPort());
        AdaptPorts.install(MotionPort.class, new ModMotionPort());
        AdaptPorts.install(GravityPort.class, new ModGravityPort());
        AdaptPorts.install(BindingPort.class, new ModBindingPort());
        AdaptPorts.install(DecoyPort.class, new ModDecoyPort());
        AdaptPorts.install(RedstonePort.class, new ModRedstonePort());
        AdaptPorts.install(MerchantPort.class, new ModMerchantPort());
        AdaptPorts.install(EnchantLevelPort.class, new ModEnchantLevelPort());
        AdaptPorts.install(DestroySpeedPort.class, new ModDestroySpeedPort());
        AdaptPorts.install(CompassPort.class, new ModCompassPort());
        AdaptPorts.install(ViewerBlockPort.class, new ModViewerBlockPort());
        AdaptPorts.install(MenuPort.class, new ModMenuPort());
        AdaptPorts.install(MapPort.class, new ModMapPort());
        AdaptPorts.install(BreakSoundPort.class, new ModBreakSoundPort());
        AdaptPorts.install(NavigationPort.class, new ModNavigationPort());
        AdaptPorts.install(AccentPort.class, new ModAccentPort());
        AdaptPorts.install(BuoyancyPort.class, new ModBuoyancyPort());
        AdaptPorts.install(FoodPort.class, new ModFoodPort());
        AdaptPorts.install(ClientStatePort.class, new ModClientStatePort());
        AdaptPorts.install(UseTimePort.class, new ModUseTimePort());
        AdaptPorts.install(GlintPort.class, new ModGlintPort());
        AdaptPorts.install(NameplatePort.class, new ModNameplatePort());
        AdaptPorts.install(AnvilCostPort.class, new ModAnvilCostPort());
        AdaptPorts.install(AnvilLimitPort.class, new ModAnvilLimitPort());
    }

    /** A feature is supported once its port reports itself available. */
    public static boolean supports(EngineFeature feature) {
        return switch (feature) {
            case BLOCK_TICK_ACCELERATION -> TimePort.current().blocksAvailable();
            case ENTITY_TICK_SCALING -> TimePort.current().entitiesAvailable();
            case CLIENT_PREDICTED_MOTION -> MotionPort.current().available();
            case REAL_HOLDS -> HoldPort.current().available();
            case REGISTERED_CONTENT -> DeclaredContent.current().registered();
            case KEY_BINDINGS -> BindingPort.current().available();
            case GRAVITY_FRAMES -> GravityPort.current().available();
            case PLAYER_SURFACES -> SurfacePort.current().available();
            default -> false;
        };
    }
}
