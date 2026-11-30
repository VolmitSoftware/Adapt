package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressurePoint;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Blocking leading Unarmed, third ability: a Counter Guard strike presses slowness and weakness into the attacker. */
public final class PressureCounter extends ShieldAbility<PressureCounter.Config> {
  public PressureCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"), Hook.COUNTER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxStepsByLevel, level), 0), 1);
  }

  @Override
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
    fire(defender, attacker, null, false, spend);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    CounterSpend spend = context(CounterSpend.class);
    if (attacker == null || spend == null || !attacker.isValid() || attacker.isDead()) {
      return Outcome.MISSED;
    }
    int steps = Math.min(byLevel(getConfig().maxStepsByLevel, use.level()), spend.stacks());
    int slow = 0;
    for (int step = 0; step < steps; step++) {
      slow = UnarmedPressure.stack(attacker, UnarmedPressure.SLOWNESS, steps - 1, getConfig().durationTicks);
      UnarmedPressure.stack(attacker, UnarmedPressure.WEAKNESS, steps - 1, getConfig().durationTicks);
    }
    UnarmedPressurePoint.strikeFx(this, use.player(), attacker, slow, true);
    return Outcome.lasting(attacker, getConfig().durationTicks);
  }

  @ConfigDescription("Counter Guard strikes also press slowness and weakness into the attacker, a step per stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most slowness and weakness steps one counter presses at levels 1, 2 and 3.", impact = "Higher values slow and weaken countered attackers more.")
    int[] maxStepsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks the pressed slowness and weakness last.", impact = "Higher values keep countered attackers slowed longer.")
    int durationTicks = 80;
  }
}
