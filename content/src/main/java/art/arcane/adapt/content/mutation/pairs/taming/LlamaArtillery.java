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
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Ranged, first ability: your llamas spit at whatever you shoot or whatever hurts you, and their spit
 * carries your Pinning Shot, plus Floaters at the top level.
 */
public final class LlamaArtillery extends PairAbility<LlamaArtillery.Config> {
  private static final Set<Id> LLAMAS = Set.of(Id.minecraft("llama"), Id.minecraft("trader_llama"));
  private static final Id SPIT = Id.minecraft("llama_spit");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private final Map<UUID, Long> spatAt = new ConcurrentHashMap<>();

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
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    if (SPIT.equals(e.damager().type())) {
      spitLanded(e, victim);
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

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long gap = byLevel(getConfig().spitMillisByLevel, use.level());
    double radius = getConfig().radius;
    int spat = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof MobRef llama) || !LLAMAS.contains(entity.type()) || !PetEvents.ownedBy(entity, player)
          || now - spatAt.getOrDefault(entity.uuid(), 0L) < gap) {
        continue;
      }
      spatAt.put(entity.uuid(), now);
      AdaptApi.scheduler().runEntity(llama, () -> spit(llama, target, player));
      spat++;
    }
    return spat > 0 ? Outcome.INSTANT : Outcome.MISSED;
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

  private void spitLanded(EntityDamageByEntityEvent e, LivingRef victim) {
    landed(PetEvents.owner(e.causingEntity()), victim);
  }

  private void landed(@Nullable PlayerRef owner, LivingRef victim) {
    if (owner == null || victim == owner || PetEvents.ownedBy(victim, owner)) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    if (PetEvents.level(RangedPinningShot.ID, owner) > 0) {
      victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
      GuardFx.accent(this, victim, TamingDeclarations.CUE_SPLAT, GuardFx.args("ticks", getConfig().pinTicks), owner);
    }
    if (level >= getConfig().floatersLevel && PetEvents.level(RangedFloaters.ID, owner) > 0) {
      victim.addEffect(EffectInstance.of(LEVITATION, getConfig().floatTicks, 0));
    }
  }

  private static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef source = e.damager() instanceof ProjectileRef shot ? shot.shooter() : e.damager();
    return source instanceof LivingRef living && !(source instanceof PlayerRef) ? living : null;
  }

  @ConfigDescription("Your llamas spit at what you shoot or what hurts you; the spit pins and, at the top level, floats.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between two spits of one llama at levels 1, 2 and 3, in milliseconds.", impact = "Lower values make llamas spit more often.")
    long[] spitMillisByLevel = {4_000L, 3_000L, 2_000L};
    @ConfigDoc(value = "Radius around you in which your llamas spit, in blocks.", impact = "Higher values let farther llamas join in.")
    double radius = 16D;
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
