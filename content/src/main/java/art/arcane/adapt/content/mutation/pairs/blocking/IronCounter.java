package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Blocking leading Golemancy, first ability: when a parry spends your counter stacks, your nearest golem punches the
 * attacker too, harder for each stack spent.
 */
public final class IronCounter extends ShieldAbility<IronCounter.Config> {
  public IronCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"), Hook.COUNTER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 1), 2);
  }

  @Override
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
    fire(defender, attacker, null, false, spend);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    CounterSpend spend = context(CounterSpend.class);
    PlayerRef defender = use.player();
    if (attacker == null || spend == null || !attacker.isValid() || attacker.isDead()) {
      return Outcome.MISSED;
    }
    GolemHandle golem = OwnedGolems.nearest(defender, defender.location(), byLevel(getConfig().rangeByLevel, use.level()),
        (GolemHandle handle) -> handle.entity() != null && handle.entity().isValid());
    MobRef body = golem == null ? null : golem.entity();
    if (body == null) {
      return Outcome.MISSED;
    }
    double punch = body.attributeValue(Attributes.ATTACK_DAMAGE);
    double damage = (Double.isNaN(punch) ? getConfig().fallbackPunch : punch)
        + (spend.stacks() * byLevel(getConfig().damagePerStackByLevel, use.level()));
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid() && !attacker.isDead()) {
        attacker.setNoDamageTicks(0);
        AbilityDamage.deal(attacker, damage, defender);
      }
    });
    Loc to = attacker.location().add(0, 1D, 0);
    GuardFx.cue(this, body.location().add(0, 1.5D, 0), BlockingDeclarations.CUE_PUNCH,
        FxArgs.builder().vector("to", to.position()).integer("pips", spend.stacks()).build(), FxPriority.COMBAT, defender,
        (FxEmitter emitter) -> {
          GearRigs.streak(this, body.location().add(0, 1.5D, 0), to.position(), GearRigs.IRON, 0.1D, 7, FxKind.AESTHETIC, defender, GearRigs.FALLBACK);
          emitter.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 1F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("When a parry spends your counter stacks, your nearest golem punches the attacker too.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you the golem may stand at levels 1, 2 and 3.", impact = "Higher values call golems from farther away.")
    double[] rangeByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Extra punch damage per counter stack spent at levels 1, 2 and 3.", impact = "Higher values make big counters hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Punch damage when the golem's attack damage cannot be read.", impact = "Higher values make the punch hit harder on such servers.")
    double fallbackPunch = 7D;
  }
}
