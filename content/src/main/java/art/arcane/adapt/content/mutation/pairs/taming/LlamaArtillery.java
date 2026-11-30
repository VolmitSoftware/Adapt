package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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
      AdaptApi.scheduler().runEntity(llama, () -> llama.rangedAttack(target));
      spat++;
    }
    return spat > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void spitLanded(EntityDamageByEntityEvent e, LivingRef victim) {
    PlayerRef owner = PetEvents.owner(e.causingEntity());
    if (owner == null || victim == owner || PetEvents.ownedBy(victim, owner)) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    if (PetEvents.level(RangedPinningShot.ID, owner) > 0) {
      victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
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
  }
}
