package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ranged leading Kinetics, second ability: a fully drawn shot fired straight down while in the air kicks you upward,
 * as Moon Jump lifts a jump.
 */
public final class RecoilHop extends PairAbility<RecoilHop.Config> {
  private record RunningShot(EntityShootBowEvent event, double share) {
  }

  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;

  public RecoilHop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    MotionLedger.onReset(this, (RecoilHop self, PlayerRef player) -> RangedFidelity.resyncHands(player, () -> {
      if (self.getActiveLevel(player) > 0) {
        self.predict(player, self.getActiveLevel(player));
      }
    }));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || e.isCancelled() || player.isFlying() || !ArrowShots.fullDraw(e) || getActiveLevel(player) <= 0) {
      return;
    }
    Vec3 aim = ArrowShots.arrow(e).velocity();
    if (aim.lengthSquared() < 1.0E-6D) {
      return;
    }
    if (!player.isOnGround() && aim.normalize().y() <= -getConfig().downwardness) {
      fire(player, null, player.location(), false);
    } else {
      double travel = Momentum.approach(player, aim, getConfig().startSpeed, getConfig().topSpeed);
      if (travel > 0D) {
        fire(player, null, player.location(), false, new RunningShot(e, travel));
      }
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    predict(player, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    predict(e.player(), getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  /** Hands the hop to the player's client, which lifts on the release tick of a full draw aimed down. */
  private boolean predict(PlayerRef player, int level) {
    return RangedFidelity.syncKernel(player, RangedFidelity.KERNEL_RECOIL_HOP, level, Map.of(
        "lift", launchSpeed(byLevel(getConfig().heightByLevel, Math.max(1, level))),
        "steepness", getConfig().downwardness));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    RunningShot shot = context(RunningShot.class);
    if (shot != null) {
      Vec3 velocity = ArrowShots.arrow(shot.event()).velocity();
      double multiplier = 1D + shot.share() * byLevel(getConfig().speedBonusByLevel, use.level());
      ArrowShots.arrow(shot.event()).setVelocity(velocity.multiply(Math.clamp(multiplier, 1D, 2D)));
      GearRigs.shock(this, player.eyeLocation(), 0.15D, 0.55D, GearRigs.CLOUD, 5, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
      return Outcome.INSTANT;
    }
    if (predict(player, use.level())) {
      MotionLedger.port().charge(player, RangedFidelity.KERNEL_RECOIL_HOP, 0,
          (int) Math.min(Integer.MAX_VALUE, cooldownMillis(use.level()) / 50L));
      player.setFallDistance(0F);
      return Outcome.INSTANT;
    }
    double lift = launchSpeed(byLevel(getConfig().heightByLevel, use.level()));
    player.setVelocity(player.velocity().withY(lift));
    player.setFallDistance(0F);
    GearRigs.shock(this, player.location(), 0.2D, 1.0D, GearRigs.CLOUD, 7, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    return Outcome.INSTANT;
  }

  /** The upward speed that rises {@code height} blocks under vanilla gravity and drag. */
  static double launchSpeed(double height) {
    double speed = 0D;
    double risen = 0D;
    while (risen < height && speed < 4D) {
      speed += 0.01D;
      double v = speed;
      risen = 0D;
      while (v > 0D) {
        risen += v;
        v = (v - GRAVITY) * DRAG;
      }
    }
    return speed;
  }

  @ConfigDescription("Advance while you release a full draw to put your speed into the arrow. Fire down in midair to kick yourself upward instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Forward speed in blocks per second where a full draw starts taking your momentum.", impact = "Lower values allow slower shots to carry momentum.")
    double startSpeed = 0.8D;
    @ConfigDoc(value = "Forward speed giving a full transfer in blocks per second.", impact = "Lower values reach full transfer sooner.")
    double topSpeed = 5.6D;
    @ConfigDoc(value = "Maximum projectile speed bonus when advancing at each level.", impact = "Higher values give a flatter trajectory and a harder impact.")
    double[] speedBonusByLevel = {0.35D, 0.55D, 0.8D};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks the kick lifts you at levels 1, 2 and 3.", impact = "Higher values kick you higher.")
    double[] heightByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How straight down the shot must go, from 0 to 1, where 1 is straight down.", impact = "Lower values accept slanted shots.")
    double downwardness = 0.8D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
