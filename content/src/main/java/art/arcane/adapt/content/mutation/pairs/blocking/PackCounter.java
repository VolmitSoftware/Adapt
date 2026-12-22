package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.UUID;

/** Blocking leading Taming, third ability: a pet hit near you spends one counter stack and the attacker takes the counter. */
public final class PackCounter extends ShieldAbility<PackCounter.Config> {
  /** Ticks from the pet being hit to the counter landing on the attacker. */
  static final long COUNTER_TICKS = 4;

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
      fire(owner, attacker, null, false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    LivingRef pet = context(LivingRef.class);
    PlayerRef p = use.player();
    if (attacker == null || pet == null || !pet.isValid() || pet.isDead() || !attacker.isValid() || attacker.isDead()
        || !canDamageTarget(p, attacker) || Guard.spend(p, 1) <= 0) {
      return Outcome.MISSED;
    }
    Guard.strikeLater(p, attacker, 1, COUNTER_TICKS);
    Vec3 mid = attacker.location().position().subtract(pet.location().position()).multiply(0.5D).add(0D, pet.height() * 0.6D, 0D);
    GuardFx.cue(this, (EntityRef) pet, BlockingDeclarations.CUE_PACK_COUNTER, FxArgs.builder().entity("target", attacker.uuid())
            .id("species", pet.type()).number("tall", pet.height()).build(), FxPriority.COMBAT, p,
        (FxEmitter emitter) -> emitter.particle(Particles.SWEEP_ATTACK, 1, mid.x(), mid.y(), mid.z(), 0D, 0D));
    Vec3 flank = new Vec3(0D, pet.height() * 0.6D, 0D);
    GuardFx.packFlight(this, pet.location(), p, PackLook.STREAK, SkillMaterial.TAMING_GOLD, 0.4D,
        GuardFx.facing(mid.withY(0)), (int) COUNTER_TICKS, (PlayerRef viewer) -> true, flank, mid.multiply(2D).subtract(flank));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When a pet near you is hit, one counter stack is spent and the attacker takes the counter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a pet is guarded at levels 1, 2 and 3.", impact = "Higher values guard pets farther away.")
    double[] rangeByLevel = {8D, 12D, 16D};
  }
}
