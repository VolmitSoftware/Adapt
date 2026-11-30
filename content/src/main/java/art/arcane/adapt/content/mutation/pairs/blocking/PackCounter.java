package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/** Blocking leading Taming, third ability: a pet hit near you spends one counter stack and the attacker takes the counter. */
public final class PackCounter extends ShieldAbility<PackCounter.Config> {
  public PackCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"), Hook.COUNTER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void petHit(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || !(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (owner == null || attacker == null || attacker.uuid().equals(owner.uuid()) || !TamePets.isOwnedPet(pet, ownerId)
        || getActiveLevel(owner) <= 0 || Guard.stacks(owner) <= 0 || !pet.location().sameWorld(owner.location())) {
      return;
    }
    double range = byLevel(getConfig().rangeByLevel, getActiveLevel(owner));
    if (pet.location().distanceSquared(owner.location()) <= range * range) {
      fire(owner, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(p, attacker)
        || Guard.spend(p, 1) <= 0) {
      return Outcome.MISSED;
    }
    attacker.setNoDamageTicks(0);
    Guard.strike(this, p, attacker, 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("When a pet near you is hit, one counter stack is spent and the attacker takes the counter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a pet is guarded at levels 1, 2 and 3.", impact = "Higher values guard pets farther away.")
    double[] rangeByLevel = {6D, 8D, 10D};
  }
}
