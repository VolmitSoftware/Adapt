package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Stealth, first ability: hold Bastion Stance and, after a moment, mobs that are not already hitting
 * you lose track of you, while arrows from behind can miss.
 */
public final class HunkeredDown extends PairAbility<HunkeredDown.Config> {
  private static final double CURVE = 0.35D;
  private final Map<UUID, Long> crouched = playerState();
  private final Map<UUID, Long> hidden = playerState();
  private final Map<UUID, Set<UUID>> lost = playerState();
  private final Map<UUID, Map<UUID, Long>> hitters = playerState();

  public HunkeredDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dark_oak_trapdoor"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hideMillisByLevel, level), 2), 1);
    statLore(v, Format.pc(byLevel(getConfig().rearMissByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().knockback, level), 1), 3);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> watch(p, now));
      }
    }
  }

  private void watch(PlayerRef p, long now) {
    int level = getActiveLevel(p);
    if (level <= 0 || !usable() || !ShieldAbility.Guard.inStance(p)) {
      crouched.remove(p.uuid());
      Set<UUID> group = lost.remove(p.uuid());
      if (hidden.remove(p.uuid()) != null && group != null && level > 0 && usable()) {
        breakCover(p, level, group);
      }
      return;
    }
    long since = crouched.computeIfAbsent(p.uuid(), (UUID id) -> now);
    if (!hidden.containsKey(p.uuid()) && now - since >= byLevel(getConfig().hideMillisByLevel, level)) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    hidden.put(p.uuid(), System.currentTimeMillis());
    double radius = getConfig().loseTrackRadius;
    Set<UUID> group = new HashSet<>();
    for (EntityRef near : p.nearbyEntities(radius, radius, radius)) {
      if (group.size() >= getConfig().maxMobs) {
        break;
      }
      if (near instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())
          && !hitting(p, mob.uuid()) && !LoseTarget.seesThrough(mob)) {
        LoseTarget.drop(mob);
        group.add(mob.uuid());
      }
    }
    lost.put(p.uuid(), group);
    cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_HUNKER, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 1, 0, -0.82D, 0.3D, 0.08D, 0.003D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef p && hidden.containsKey(p.uuid()) && ShieldAbility.Guard.inStance(p)
        && !hitting(p, e.entity().uuid()) && !LoseTarget.seesThrough(e.entity())) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef source = e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof LivingRef shooter ? shooter
        : e.damager() instanceof LivingRef living ? living : null;
    if (e.damager() instanceof ProjectileRef shot && ShieldAbility.Guard.inStance(p) && fromBehind(p, shot)
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().rearMissByLevel, getActiveLevel(p))) {
      e.setCancelled(true);
      curvePast(p, shot);
      return;
    }
    if (source != null) {
      long now = System.currentTimeMillis();
      Map<UUID, Long> recent = hitters.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>());
      recent.put(source.uuid(), now);
      if (recent.size() > getConfig().maxMobs) {
        recent.values().removeIf((Long at) -> now - at > getConfig().hittingMillis);
      }
    }
  }

  private boolean hitting(PlayerRef p, UUID mob) {
    Map<UUID, Long> recent = hitters.get(p.uuid());
    Long at = recent == null ? null : recent.get(mob);
    return at != null && System.currentTimeMillis() - at <= getConfig().hittingMillis;
  }

  private static boolean fromBehind(PlayerRef p, ProjectileRef shot) {
    Vec3 look = p.location().direction().withY(0);
    Vec3 flight = shot.velocity().withY(0);
    return look.lengthSquared() > 1.0E-6D && flight.lengthSquared() > 1.0E-6D && flight.normalize().dot(look.normalize()) > 0.3D;
  }

  /** Where bolts exist, the missed shot keeps flying and bends past the player's back instead of dropping. */
  private void curvePast(PlayerRef p, ProjectileRef shot) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available()) {
      return;
    }
    Vec3 flight = shot.velocity();
    Vec3 side = new Vec3(flight.z(), 0D, -flight.x());
    if (side.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 bent = flight.add(side.normalize().multiply(flight.length() * CURVE));
    bolts.adopt(shot, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).build()).ifPresent((Bolt bolt) -> bolt.steer(bent));
    GuardFx.accent(this, shot, BlockingDeclarations.CUE_CURVE, FxArgs.EMPTY, p);
  }

  private void breakCover(PlayerRef player, int level, Set<UUID> group) {
    if (group.isEmpty()) {
      return;
    }
    for (EntityRef near : player.nearbyEntities(8D, 4D, 8D)) {
      if (!(near instanceof MobRef mob) || !group.contains(mob.uuid()) || mob.isDead() || !mob.isValid()
          || !player.hasLineOfSight(mob) || TargetRules.isBoss(mob) || TargetRules.claimed(mob)
          || Mutations.farmed(player, mob) || !TargetRules.harmable(this, player, mob)) {
        continue;
      }
      Vec3 offset = mob.location().position().subtract(player.location().position()).withY(0D);
      if (offset.lengthSquared() > 1.0E-6D) {
        mob.setVelocity(offset.normalize().multiply(byLevel(getConfig().knockback, level)).withY(0.4D));
      }
    }
  }

  @ConfigDescription("In Bastion Stance, mobs not already hitting you lose track of you and arrows from behind can miss.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time in the stance before mobs lose track of you at levels 1, 2 and 3, in milliseconds.", impact = "Lower values hide you sooner.")
    long[] hideMillisByLevel = {1_000L, 750L, 500L};
    @ConfigDoc(value = "Chance an arrow from behind misses you in the stance at levels 1, 2 and 3.", impact = "Higher values make your back safer.")
    double[] rearMissByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Blocks around you in which mobs lose track of you.", impact = "Higher values hide you from farther mobs.")
    double loseTrackRadius = 24D;
    @ConfigDoc(value = "Most mobs that lose track of you at once.", impact = "Lower values cap work in large crowds.")
    int maxMobs = 24;
    @ConfigDoc(value = "How recently a mob must have hit you to keep tracking you, in milliseconds.", impact = "Higher values let more mobs keep after you.")
    long hittingMillis = 3_000L;
    @ConfigDoc(value = "Speed of the push when leaving cover in blocks per tick.", impact = "Higher values open more space.")
    double[] knockback = {0.6D, 0.9D, 1.2D};
  }
}
