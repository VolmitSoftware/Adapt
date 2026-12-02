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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ranged leading Taming, second ability: arrows loosed while your own horse gallops take some of its speed and hit
 * harder the faster you ride.
 */
public final class HorseArcher extends PairAbility<HorseArcher.Config> {
  private static final Set<Id> MOUNTS = Set.of(Id.minecraft("horse"), Id.minecraft("donkey"), Id.minecraft("mule"),
      Id.minecraft("skeleton_horse"), Id.minecraft("zombie_horse"), Id.minecraft("camel"));
  private static final ProjectileMemo<Double> BONUS = ProjectileMemo.create();
  private static final long STALE_SAMPLE_TICKS = 20L;
  private final Map<UUID, Sample> samples = playerState();

  public HorseArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    setInterval(100);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> sample(player));
      }
    }
  }

  /**
   * Records where the player's mount stands. A player-steered mount moves on the client, so its server velocity
   * stays near zero; its speed is read from how far it moved between samples instead.
   */
  void sample(PlayerRef player) {
    EntityRef mount = player.vehicle();
    if (mount == null || !MOUNTS.contains(mount.type()) || getActiveLevel(player) <= 0) {
      samples.remove(player.uuid());
      return;
    }
    long tick = AdaptApi.clock().tick();
    Vec3 position = mount.location().position();
    Sample last = samples.get(player.uuid());
    Vec3 velocity = Vec3.ZERO;
    if (last != null && last.mount().equals(mount.uuid())) {
      velocity = tick > last.tick() ? position.subtract(last.position()).multiply(1D / (tick - last.tick())) : last.velocity();
    }
    samples.put(player.uuid(), new Sample(mount.uuid(), position, tick, velocity));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().maxBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef mount = player.vehicle();
    if (mount == null || !MOUNTS.contains(mount.type()) || !player.uuid().equals(mount.tameOwner())
        || horizontal(ride(player, mount)) < getConfig().gallopSpeed) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Double bonus = BONUS.get(e.damager());
    if (bonus != null && ArrowShots.archer(e, getConfig().projectiles) != null) {
      e.setDamage(e.damage() * (1D + bonus));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    EntityRef mount = use.player().vehicle();
    if (shot == null || mount == null) {
      return Outcome.MISSED;
    }
    Vec3 ride = ride(use.player(), mount);
    double share = Math.min(1D, horizontal(ride) / Math.max(0.01D, getConfig().fullSpeed));
    double bonus = share * byLevel(getConfig().maxBonusByLevel, use.level());
    ProjectileRef arrow = ArrowShots.arrow(shot);
    double damage = arrow.damage() * (1D + bonus);
    if (ArrowShots.movable(arrow) && RangedFidelity.adoptArrow(arrow, (BoltSpec.Builder spec) -> spec.damage(damage)
        .inheritsMotion(getConfig().carriedSpeed)).isPresent()) {
      cue(use.player().location(), new FxCue(RangedPairCues.HORSE_ARCHER, FxArgs.builder().vector("direction", ride.withY(0D))
              .number("share", share).build()), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> {
          });
      return Outcome.INSTANT;
    }
    BONUS.set(arrow, bonus);
    ArrowShots.arrow(shot).setVelocity(ArrowShots.arrow(shot).velocity().add(ride.withY(0D).multiply(getConfig().carriedSpeed)));
    cue(use.player().location(), new FxCue(RangedPairCues.HORSE_ARCHER, FxArgs.builder().vector("direction", ride.withY(0D)).number("share", share).build()), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CLOUD, 4, 0.3D));
    return Outcome.INSTANT;
  }

  /** The faster of the mount's server velocity and its sampled speed over the ground. */
  private Vec3 ride(PlayerRef player, EntityRef mount) {
    Vec3 server = mount.velocity();
    Sample sample = samples.get(player.uuid());
    if (sample == null || !sample.mount().equals(mount.uuid())) {
      return server;
    }
    long elapsed = AdaptApi.clock().tick() - sample.tick();
    Vec3 sampled;
    if (elapsed > STALE_SAMPLE_TICKS) {
      sampled = Vec3.ZERO;
    } else if (elapsed <= 0L) {
      sampled = sample.velocity();
    } else {
      sampled = mount.location().position().subtract(sample.position()).multiply(1D / elapsed);
    }
    return horizontal(sampled) > horizontal(server) ? sampled : server;
  }

  private static double horizontal(Vec3 v) {
    return Math.sqrt((v.x() * v.x()) + (v.z() * v.z()));
  }

  private record Sample(UUID mount, Vec3 position, long tick, Vec3 velocity) {
  }

  @ConfigDescription("Arrows loosed while your own horse gallops take some of its speed and hit harder the faster you ride.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Most extra damage, at full gallop, at levels 1, 2 and 3.", impact = "Higher values make mounted shots hit harder.")
    double[] maxBonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Least horizontal mount speed that counts as galloping, in blocks per tick.", impact = "Higher values need a faster ride before shots gain anything.")
    double gallopSpeed = 0.1D;
    @ConfigDoc(value = "Mount speed that gives the full bonus, in blocks per tick.", impact = "Lower values reach the full bonus at slower rides.")
    double fullSpeed = 0.5D;
    @ConfigDoc(value = "Share of the mount's speed added to the arrow.", impact = "Higher values make mounted arrows fly faster.")
    double carriedSpeed = 0.5D;
  }
}
