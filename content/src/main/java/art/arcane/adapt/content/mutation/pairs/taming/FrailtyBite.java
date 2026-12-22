package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Taming leading Tragoul, third ability: your pets' bites carry Curse of Frailty, weakening what they bite. */
public final class FrailtyBite extends PairAbility<FrailtyBite.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public FrailtyBite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(TragoulCurseOfFrailty.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().weaknessTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(TragoulCurseOfFrailty.ID, owner) > 0) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null || victim.isDead()) {
      return Outcome.MISSED;
    }
    LivingRef attacker = context(LivingRef.class);
    if (attacker != null && !attacker.isDead() && victim.hasEffect(WEAKNESS)
        && victim.has(EntityTrait.ENEMY) && !Mutations.farmed(use.player(), victim)) {
      double stolen = Math.min(attacker.maxHealth() - attacker.health(), byLevel(getConfig().healByLevel, use.level()));
      if (stolen > 0D) {
        attacker.heal(stolen);
      }
    }
    int ticks = byLevel(getConfig().weaknessTicksByLevel, use.level());
    boolean slow = use.level() >= getConfig().slownessLevel;
    if (GuardFx.registered()) {
      victim.addEffect(EffectInstance.of(TragOulDeclarations.FRAILTY.id(), ticks, slow ? 1 : 0).withAmbient(true));
      victim.addEffect(EffectInstance.of(WEAKNESS, ticks, 0).withAmbient(true).withParticles(false).withIcon(false));
      if (slow) {
        victim.addEffect(EffectInstance.of(SLOWNESS, ticks, 0).withAmbient(true).withParticles(false).withIcon(false));
      }
      GuardFx.layer(victim, LayerSpec.of(TragOulDeclarations.LAYER_FRAILTY).value(slow ? 1 : 0).forTicks(ticks));
      return Outcome.INSTANT;
    }
    victim.addEffect(EffectInstance.of(WEAKNESS, ticks, 0));
    if (slow) {
      victim.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
    }
    fx(victim.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.WITCH, 6, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your pets' bites weaken their targets, and slow them at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Weakness ticks a bite gives at levels 1, 2 and 3.", impact = "Higher values keep bitten targets weak longer.")
    int[] weaknessTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Ability level from which bites also give Slowness.", impact = "Lower values slow bitten targets sooner.")
    int slownessLevel = 3;
    @ConfigDoc(value = "Health regained by a pet biting an already weakened hostile mob.", impact = "Higher values keep the pet fighting longer against a cursed enemy.")
    double[] healByLevel = {1D, 2D, 4D};
  }
}
