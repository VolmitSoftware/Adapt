package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Kinetics, second ability: holding sneak while falling with an axe dives like Meteor Cadence, and the
 * Ground Smash that ends the dive lands wider and harder for every block fallen.
 */
public final class FellingDive extends PairAbility<FellingDive.Config> {
  private final SmashLanding landing = new SmashLanding(this);
  private final Map<UUID, Double> fallen = new ConcurrentHashMap<>();

  public FellingDive(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerBlockByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
    if (!e.isSneaking()) {
      fallen.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && !player.isOnGround() && SmashLanding.held(player) && ItemKinds.isAxe(player.inventory().mainHand())) {
      dive(player);
      return;
    }
    SmashLanding.Smash smash = landing.lands(e, level);
    Double depth = fallen.remove(player.uuid());
    if (smash == null) {
      return;
    }
    if (depth == null || depth < getConfig().minimumFall || !fire(player, null, player.location(), false, new Dive(smash, depth))) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    AxeMotion.forget(e.player().uuid());
    landing.forget(e.player().uuid());
    fallen.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Dive dive = context(Dive.class);
    if (dive == null) {
      return Outcome.MISSED;
    }
    double blocks = Math.min(getConfig().maxCountedFall, dive.depth());
    SmashLanding.Smash heavy = dive.smash().wider(byLevel(getConfig().radiusByLevel, use.level()))
        .harder(blocks * byLevel(getConfig().damagePerBlockByLevel, use.level()));
    landing.smash(use.player(), use.center(), heavy);
    cue(use.center(), new FxCue(AxesDeclarations.CUE_DIVE_RIM,
            FxArgs.builder().number("radius", heavy.radius()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> GearRigs.shock(this, use.center(), heavy.radius() * 0.6D, heavy.radius() * 1.2D,
            GearRigs.ground(use.center(), GearRigs.DUST), 10, FxKind.AESTHETIC, use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private void dive(PlayerRef player) {
    Vec3 velocity = player.velocity();
    fallen.merge(player.uuid(), (double) player.fallDistance(), Math::max);
    KineticsMeteorCadence meteor = owned(KineticsMeteorCadence.ID, KineticsMeteorCadence.class);
    double pull = meteor == null || !meteor.isEnabled() ? getConfig().downwardAcceleration
        : meteor.getDownwardAcceleration(Math.max(1, AxesKit.level(player, meteor)));
    if (AxeMotion.grant(player, AxesDeclarations.KERNEL_FELLING_DIVE, new MotionTuning(getActiveLevel(player),
        Map.of("accel", pull, "terminal", getConfig().terminalSpeed)))) {
      return;
    }
    if (velocity.y() >= 0D) {
      return;
    }
    player.setVelocity(new Vec3(velocity.x(), Math.max(-getConfig().terminalSpeed, velocity.y() - pull), velocity.z()));
  }

  private record Dive(SmashLanding.Smash smash, double depth) {
  }

  @ConfigDescription("Sneaking while falling with an axe dives, and the Ground Smash that ends the dive grows with the fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to the smash radius at levels 1, 2 and 3.", impact = "Higher values reach farther mobs.")
    double[] radiusByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Damage added per block fallen at levels 1, 2 and 3.", impact = "Higher values reward deeper dives.")
    double[] damagePerBlockByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Blocks of fall a dive needs before it counts.", impact = "Higher values ignore short hops.")
    double minimumFall = 2D;
    @ConfigDoc(value = "Most blocks of fall counted for damage.", impact = "Higher values let very deep dives hit harder.")
    double maxCountedFall = 30D;
    @ConfigDoc(value = "Downward speed added each move while diving when Meteor Cadence is not registered.", impact = "Higher values dive faster.")
    double downwardAcceleration = 0.08D;
    @ConfigDoc(value = "Fastest dive, in blocks per tick.", impact = "Higher values allow faster dives.")
    double terminalSpeed = 3D;
  }
}
