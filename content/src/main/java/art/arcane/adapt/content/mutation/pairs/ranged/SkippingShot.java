package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Seaborne, third ability: an arrow loosed low over water skips off the surface, as Ricochet Bolt
 * bounces off blocks, gaining speed with each skip.
 */
public final class SkippingShot extends PairAbility<SkippingShot.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final int FLIGHT_LIMIT = 48;
  private final Map<UUID, Skim> skims = new ConcurrentHashMap<>();

  public SkippingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lily_pad"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().skipsByLevel, level), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !skims.isEmpty();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || skims.size() >= FLIGHT_LIMIT) {
      return;
    }
    Vec3 aim = ArrowShots.arrow(e).velocity();
    if (aim.lengthSquared() < 1.0E-6D || Math.abs(aim.normalize().y()) > getConfig().shallowness) {
      return;
    }
    int skips = byLevel(getConfig().skipsByLevel, getActiveLevel(player));
    if (RangedFidelity.adoptArrow(ArrowShots.arrow(e), (BoltSpec.Builder spec) -> spec.skipsOnWater(skips)).isPresent()) {
      return;
    }
    skims.put(ArrowShots.arrow(e).uuid(), new Skim(ArrowShots.arrow(e), player, byLevel(getConfig().skipsByLevel, getActiveLevel(player)),
        AdaptApi.clock().tick() + getConfig().flightTicks));
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Skim> it = skims.values().iterator();
    while (it.hasNext()) {
      Skim skim = it.next();
      if (now > skim.untilTick() || skim.left() <= 0 || !skim.arrow().isValid() || skim.arrow().isInBlock()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(skim.arrow(), () -> {
        if (touchesWater(skim.arrow())) {
          fire(skim.owner(), null, skim.arrow().location(), false, skim);
        }
      });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Skim skim = context(Skim.class);
    if (skim == null || skims.get(skim.arrow().uuid()) != skim) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = skim.arrow();
    Vec3 v = arrow.velocity();
    double horizontal = Math.sqrt((v.x() * v.x()) + (v.z() * v.z()));
    if (v.y() >= 0D || horizontal < 1.0E-3D || Math.abs(v.y()) > horizontal * getConfig().shallowness * 2D) {
      return Outcome.MISSED;
    }
    double gain = 1D + getConfig().speedGainPerSkip;
    Vec3 skipped = new Vec3(v.x() * gain, Math.abs(v.y()) * getConfig().skipLift, v.z() * gain);
    arrow.setVelocity(skipped);
    Loc at = arrow.location();
    if (ArrowShots.movable(arrow)) {
      arrow.teleport(new Loc(at.world(), at.x(), Math.floor(at.y()) + 1.05D, at.z(), at.yaw(), at.pitch()),
          TeleportCause.PLUGIN);
    }
    skims.put(arrow.uuid(), new Skim(arrow, skim.owner(), skim.left() - 1, skim.untilTick()));
    cue(at, new FxCue(RangedPairCues.SKIPPING_SHOT, FxArgs.builder().vector("direction", skipped).build()), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.SPLASH, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean touchesWater(ProjectileRef arrow) {
    Loc at = arrow.location();
    return arrow.isInWater() || WATER.equals(at.world().blockAt(at).type());
  }

  private record Skim(ProjectileRef arrow, PlayerRef owner, int left, long untilTick) {
  }

  @ConfigDescription("An arrow loosed low over water skips off the surface, faster each time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Skips per arrow at levels 1, 2 and 3.", impact = "Higher values skip farther.")
    int[] skipsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Steepest shot that still skims, as the share of its speed that goes up or down.", impact = "Higher values let steeper shots skip.")
    double shallowness = 0.35D;
    @ConfigDoc(value = "Speed an arrow gains per skip.", impact = "Higher values make each skip faster.")
    double speedGainPerSkip = 0.1D;
    @ConfigDoc(value = "Share of its downward speed a skip turns upward.", impact = "Higher values make higher hops.")
    double skipLift = 0.7D;
    @ConfigDoc(value = "Ticks an arrow is watched for water after it leaves the bow.", impact = "Higher values skip on longer shots.")
    int flightTicks = 80;
  }
}
