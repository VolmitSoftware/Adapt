package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;

import java.util.Objects;

/** Bench steps the Pocket Watch, Deja Vu and Overtime ability tests share. */
final class WatchBench {
  private WatchBench() {
  }

  static <A extends Adaptation<?>> A learn(SignatureBench bench, String skill, Id id, Class<A> type, int level) {
    A adaptation = Objects.requireNonNull(PairAbility.owned(id, type));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  static ChronosPocketWatch learnPocketWatch(SignatureBench bench) {
    return learn(bench, "chronos", ChronosPocketWatch.ID, ChronosPocketWatch.class, 1);
  }

  static ChronosDejaVu learnDejaVu(SignatureBench bench) {
    return learn(bench, "chronos", ChronosDejaVu.ID, ChronosDejaVu.class, 1);
  }

  /** Learns Time Lord, which carries Overtime's stretch once Chronos is mutated. */
  static TimeLord learnTimeLord(SignatureBench bench) {
    return bench.upgrade("chronos", TimeLord.class, 1);
  }

  /** Puts the player in the air under Pocket Watch's hidden slow fall. */
  static void drift(SignatureBench bench) {
    learnPocketWatch(bench);
    bench.player.setOnGround(false);
    bench.player.addEffect(EffectInstance.of(WatchKit.SLOW_FALLING, 15, 0).withAmbient(true).withParticles(false)
        .withIcon(false));
  }
}
