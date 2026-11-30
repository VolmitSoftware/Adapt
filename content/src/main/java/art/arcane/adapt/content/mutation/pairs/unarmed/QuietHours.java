package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Unarmed leading Chronos, third ability: while you Meditate, the shared cooldown of Rewind, Instant Recall and
 * Hourglass Guard runs faster.
 */
public final class QuietHours extends MeditationAbility<QuietHours.Config> {
  public QuietHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 1), 1);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    long now = System.currentTimeMillis();
    long remaining = ChronosHourglassGuard.DEATH_SAVE.remaining(player, now);
    if (remaining <= 0L || remaining == Long.MAX_VALUE) {
      return false;
    }
    long extra = Math.round(1000D * (byLevel(getConfig().speedByLevel, level) - 1D));
    player.data().set(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), now + Math.max(0L, remaining - extra));
    return true;
  }

  @ConfigDescription("While you Meditate, the cooldown of Rewind, Instant Recall and Hourglass Guard runs faster.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "How many times as fast the cooldown runs at levels 1, 2 and 3.", impact = "Higher values wind the clock back sooner.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
  }
}
