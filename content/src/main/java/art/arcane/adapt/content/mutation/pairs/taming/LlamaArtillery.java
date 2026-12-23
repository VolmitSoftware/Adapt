package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Ranged, first ability: your llamas come to your side when you fight and spit at whatever you shoot or
 * whatever hurts you. The spit slows, harder with your Pinning Shot, and carries Floaters at the top level. Leashed
 * llamas never walk over: on your lead they are already with you, and hitched to a fence they stay put.
 */
public final class LlamaArtillery extends PairAbility<LlamaArtillery.Config> {
  private static final Set<Id> LLAMAS = Set.of(Id.minecraft("llama"), Id.minecraft("trader_llama"));
  private static final Id SPIT = Id.minecraft("llama_spit");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private final Map<UUID, Long> spatAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> rallyAt = new ConcurrentHashMap<>();

  public LlamaArtillery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("llama_spawn_egg"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().spitMillisByLevel, level), 1), 1);
  }

  @Override
  public void unregister() {
    spatAt.clear();
    rallyAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim) || SPIT.equals(e.damager().type())) {
      return;
    }
    PlayerRef player = null;
    LivingRef target = null;
    if (e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter && victim != shooter) {
      player = shooter;
      target = victim;
    } else if (victim instanceof PlayerRef hurt && attacker(e) != null) {
      player = hurt;
      target = attacker(e);
    }
    if (player != null && target != null && !target.isDead() && !PetEvents.ownedBy(target, player)
        && getActiveLevel(player) > 0) {
      fire(player, target, target.location(), false);
    }
  }

  /** The hit, not its damage: a target the owner just shot is still immune, and the game then posts no damage event. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (!e.isCancelled() && SPIT.equals(e.projectile().type()) && e.hitEntity() instanceof LivingRef victim) {
      landed(PetEvents.owner(e.projectile().shooter()), victim);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long gap = byLevel(getConfig().spitMillisByLevel, use.level());
    double rally = getConfig().rallyRadius;
    double spitSquared = getConfig().spitRange * getConfig().spitRange;
    int spat = 0;
    for (EntityRef entity : player.nearbyEntities(rally, rally, rally)) {
      if (!(entity instanceof MobRef llama) || !LLAMAS.contains(entity.type()) || !PetEvents.ownedBy(entity, player)) {
        continue;
      }
      double distanceSquared = llama.location().distanceSquared(player.location());
      if (distanceSquared > getConfig().rallyStartDistance * getConfig().rallyStartDistance) {
        rally(llama, player, now);
      }
      if (distanceSquared > spitSquared || now - spatAt.getOrDefault(entity.uuid(), 0L) < gap) {
        continue;
      }
      spatAt.put(entity.uuid(), now);
      AdaptApi.scheduler().runEntity(llama, () -> spit(llama, target, player));
      spat++;
    }
    return spat > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** An unleashed, unridden llama walks over to its owner, at most once per rally gap; a llama with no path stays. */
  private void rally(MobRef llama, PlayerRef owner, long now) {
    if (AdaptApi.platform().host().animals().isLeashed(llama) || llama.vehicle() != null || !llama.passengers().isEmpty()
        || now - rallyAt.getOrDefault(llama.uuid(), 0L) < getConfig().rallyMillis) {
      return;
    }
    rallyAt.put(llama.uuid(), now);
    Loc to = owner.location();
    AdaptApi.scheduler().runEntity(llama, () -> llama.pathTo(to, getConfig().rallySpeed));
  }

  /**
   * The llama spits at {@code target}: a styled bolt with a trail where bolts exist, landing through {@link #landed},
   * otherwise its own vanilla spit.
   */
  private void spit(MobRef llama, LivingRef target, PlayerRef owner) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available()) {
      llama.rangedAttack(target);
      return;
    }
    Loc from = llama.eyeLocation();
    Vec3 aim = target.location().add(0, target.height() * 0.5D, 0).position().subtract(from.position());
    double distance = Math.sqrt(aim.lengthSquared());
    if (distance < 1.0E-3D) {
      return;
    }
    Vec3 velocity = aim.normalize().multiply(getConfig().spitSpeed).withY((aim.y() / distance) * getConfig().spitSpeed
        + (distance * getConfig().spitGravity * 0.5D / getConfig().spitSpeed));
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT).gravity(getConfig().spitGravity).damage(1D)
        .trail(TamingDeclarations.PAW).lifetimeTicks(60).onHit((BoltHit hit) -> {
          if (hit.entity() instanceof LivingRef victim && !victim.isDead()) {
            landed(owner, victim);
          }
        }).build();
    if (bolts.fire(llama, from, velocity, spec).isEmpty()) {
      llama.rangedAttack(target);
    }
  }

  private void landed(@Nullable PlayerRef owner, LivingRef victim) {
    if (owner == null || victim == owner || PetEvents.ownedBy(victim, owner) || !canDamageTarget(owner, victim)) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    if (PetEvents.level(RangedPinningShot.ID, owner) > 0) {
      victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
      GuardFx.accent(this, victim, TamingDeclarations.CUE_SPLAT, GuardFx.args("ticks", getConfig().pinTicks), owner);
    } else {
      victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().baseSlowTicks, getConfig().baseSlowAmplifier));
    }
    if (level >= getConfig().floatersLevel && PetEvents.level(RangedFloaters.ID, owner) > 0) {
      victim.addEffect(EffectInstance.of(LEVITATION, getConfig().floatTicks, 0));
    }
  }

  private static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef source = e.damager() instanceof ProjectileRef shot ? shot.shooter() : e.damager();
    return source instanceof LivingRef living && !(source instanceof PlayerRef) ? living : null;
  }

  @ConfigDescription("Your llamas come to your fights and spit at what you shoot or what hurts you; the spit slows, pins with Pinning Shot and floats at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between two spits of one llama at levels 1, 2 and 3, in milliseconds.", impact = "Lower values make llamas spit more often.")
    long[] spitMillisByLevel = {3000L, 2000L, 1250L};
    @ConfigDoc(value = "Radius around you in which your llamas spit, in blocks.", impact = "Higher values let farther llamas spit.")
    double spitRange = 16D;
    @ConfigDoc(value = "Radius around you from which your unleashed llamas walk over when you fight, in blocks.", impact = "Higher values bring llamas from farther away.")
    double rallyRadius = 32D;
    @ConfigDoc(value = "How far from you a llama must be before it walks over, in blocks.", impact = "Lower values pull in llamas that are already close.")
    double rallyStartDistance = 6D;
    @ConfigDoc(value = "Shortest time between two walks of one llama, in milliseconds.", impact = "Lower values let llamas answer each fight sooner.")
    long rallyMillis = 10_000L;
    @ConfigDoc(value = "Walking speed of a llama coming to you.", impact = "Higher values bring llamas in faster.")
    double rallySpeed = 1.2D;
    @ConfigDoc(value = "Ticks of Slowness the spit gives without Pinning Shot.", impact = "Higher values slow longer.")
    int baseSlowTicks = 20;
    @ConfigDoc(value = "Amplifier of the spit's Slowness without Pinning Shot, 0 for Slowness I.", impact = "Higher values slow harder.")
    int baseSlowAmplifier = 0;
    @ConfigDoc(value = "Ticks of Slowness the spit's Pinning Shot gives.", impact = "Higher values pin longer.")
    int pinTicks = 40;
    @ConfigDoc(value = "Amplifier of the spit's Slowness, 0 for Slowness I.", impact = "Higher values slow harder.")
    int pinAmplifier = 1;
    @ConfigDoc(value = "Ticks of Levitation the spit's Floaters gives.", impact = "Higher values float targets longer.")
    int floatTicks = 30;
    @ConfigDoc(value = "Ability level from which the spit carries Floaters.", impact = "Lower values add Floaters sooner.")
    int floatersLevel = 3;
    @ConfigDoc(value = "Launch speed of a llama's spit bolt, in blocks per tick.", impact = "Higher values reach targets sooner.")
    double spitSpeed = 1.5D;
    @ConfigDoc(value = "Downward pull on a llama's spit bolt each tick.", impact = "Higher values drop the spit in a steeper arc.")
    double spitGravity = 0.06D;
  }
}
