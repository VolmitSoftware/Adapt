package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Agility, third ability: Earth Mover aimed at the ground under your own feet throws you up and
 * forward like a Super Jump. Soft Fall covers the landing on soft ground. A heave takes the click, so Burrow and
 * Landshaper's slam leave it alone.
 */
public final class GroundHeave extends PairAbility<GroundHeave.Config> {
  private static final double GRAVITY = 0.08D;

  public GroundHeave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    requires(ExcavationEarthMover.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (Launches.clicked(e) && heave(e.player(), e.clickedBlock())) {
      e.setCancelled(true);
    }
  }

  private boolean heave(PlayerRef player, @Nullable BlockRef clicked) {
    if (getActiveLevel(player) <= 0 || player.location().pitch() < getConfig().minPitch || !player.isOnGround()) {
      return false;
    }
    if (clicked != null && (clicked.x() != player.location().blockX() || clicked.z() != player.location().blockZ())) {
      return false;
    }
    return fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    double height = byLevel(getConfig().heightByLevel, use.level());
    Vec3 forward = Vec3.fromRotation(at.yaw(), 0F).withY(0D);
    Vec3 push = forward.lengthSquared() < 0.01D ? Vec3.ZERO : forward.normalize().multiply(getConfig().forwardSpeed);
    double lift = Math.sqrt(2D * GRAVITY * height);
    player.setVelocity(push.withY(lift));
    player.setFallDistance(0F);
    ExcavationFidelity.cue(this, at, "ground_heave", FxArgs.builder().number("height", height).build(),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> {
          TradeLooks.heaveRig(this, at, 0.3D, 1.4D, 0.3D, TradeLooks.ground(at), 12, FxKind.FUNCTIONAL, player);
          fx.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.8F, 0.7F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Earth Mover aimed at your feet throws you up and forward.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Height of the launch at levels 1, 2 and 3, in blocks.", impact = "Higher values throw you higher.")
    double[] heightByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Forward speed of the launch.", impact = "Higher values carry you farther.")
    double forwardSpeed = 0.6D;
    @ConfigDoc(value = "Least downward look, in degrees, that counts as aiming at your feet.", impact = "Lower values let shallower looks launch you.")
    float minPitch = 70F;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 10_000L};
    }
  }
}
