package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Stealth, third ability: Frozen Prey makes pinned mobs unseeing targets. */
class FrozenPreyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitOnAPinnedMobCarriesPartOfAssassinate() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    double multiplier = FrozenPrey.multiplier(bench.player);

    double damage = bench.kit.hit(bench.player, zombie, 2D, false).damage();

    assertThat(multiplier).isGreaterThan(1D);
    assertThat(damage).isCloseTo(2D * (1D + ((multiplier - 1D) * 0.4D)), within(1.0E-6D));
  }

  @Test
  void theTopLevelCarriesMore() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    double multiplier = FrozenPrey.multiplier(bench.player);

    double damage = bench.kit.hit(bench.player, zombie, 2D, false).damage();

    assertThat(damage).isCloseTo(2D * (1D + ((multiplier - 1D) * 0.8D)), within(1.0E-6D));
  }

  @Test
  void aMobOutsideTheFieldIsHitPlain() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(2D);
  }

  private void learn(int level) {
    bench.ability("chronos", "stealth", AbilitySlot.THIRD, level);
    bench.handler("chronos", "stealth", AbilitySlot.THIRD, FrozenPrey.class);
  }
}
