package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsQuakeGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Excavation, third ability: Quake Guard's brace after a smash on soft ground lasts longer and holds you fast. */
public final class SandbagBrace extends PairAbility<SandbagBrace.Config> {
  public SandbagBrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sandstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && KineticsKit.learned(KineticsQuakeGuard.ID, p) > 0
        && KineticsKit.soft(KineticsKit.ground(p).type())) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    KineticsQuakeGuard guard = PairAbility.owned(KineticsQuakeGuard.ID, KineticsQuakeGuard.class);
    int guardLevel = KineticsKit.learned(KineticsQuakeGuard.ID, p);
    if (guard == null || guardLevel <= 0 || !p.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) {
      return Outcome.MISSED;
    }
    long ticks = Math.round(guard.getBraceTicks(guardLevel) * byLevel(getConfig().lengthByLevel, use.level()));
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(p, getId().toString(), "sandbag-kb", Attributes.KNOCKBACK_RESISTANCE, 1D,
        AttributeOperation.ADD_VALUE, ticks);
    if (p.hasAttribute(Attributes.ARMOR_TOUGHNESS)) {
      attributes.applyTimed(p, getId().toString(), "sandbag-tough", Attributes.ARMOR_TOUGHNESS,
          guard.getToughness(guardLevel), AttributeOperation.ADD_VALUE, ticks);
    }
    return Outcome.lasting(p, (int) ticks);
  }

  @ConfigDescription("Quake Guard's brace after a smash on soft ground lasts longer and holds you in place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the brace lasts at levels 1, 2 and 3.", impact = "Higher values keep you braced longer.")
    double[] lengthByLevel = {1.5D, 2D, 2.5D};
  }
}
