package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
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

/** Chronos leading Kinetics, third ability: Shattered Stillness breaks your field with a mace smash. */
class ShatteredStillnessTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSmashInsideTheFieldEndsItAndHitsEveryPinnedMob() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving pinned = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D);

    smash(struck, 5F);

    assertThat(pinned.damageTaken()).isCloseTo(6D, within(1.0E-6D));
    assertThat(struck.damageTaken()).isZero();
    assertThat(moment().stasis.insideOwnBubble(bench.player.uuid(), center())).isFalse();
  }

  @Test
  void theTopLevelPassesOnMoreOfTheSmash() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving pinned = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D);

    smash(struck, 5F);

    assertThat(pinned.damageTaken()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void aSwingWithoutAFallLeavesTheFieldUp() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving pinned = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D);

    smash(struck, 0F);

    assertThat(pinned.damageTaken()).isZero();
    assertThat(moment().stasis.insideOwnBubble(bench.player.uuid(), center())).isTrue();
  }

  private void learn(int level) {
    bench.ability("chronos", "kinetics", AbilitySlot.THIRD, level);
    bench.handler("chronos", "kinetics", AbilitySlot.THIRD, ShatteredStillness.class);
  }

  private void smash(FakeLiving target, float fall) {
    bench.player.holding(FakeItem.tool("mace", 500));
    bench.player.setFallDistance(fall);
    bench.kit.hit(bench.player, target, 20D, false);
  }

  private FrozenMoment moment() {
    return StasisBench.learnFrozenMoment(bench);
  }

  private Loc center() {
    return new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D);
  }
}
