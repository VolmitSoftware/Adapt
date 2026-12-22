package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Hunter, third ability: Steady Aim builds Predator Focus from arrow hits. */
class SteadyAimTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHunter.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void focusSnaresTheQuarryAndExpiresBeforeALateSwing() {
    bench.ability("ranged", "hunter", AbilitySlot.THIRD, 3);
    archery.hit(archery.loose(), zombie, 2D);
    archery.hit(archery.loose(), zombie, 2D);
    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isTrue();
    bench.advance(130);
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void everyThirdArrowHitAddsAStackAtTheFirstLevel() {
    bench.ability("ranged", "hunter", AbilitySlot.THIRD, 1);

    archery.hit(archery.loose(), zombie, 10D);
    archery.hit(archery.loose(), zombie, 10D);
    double third = archery.hit(archery.loose(), zombie, 10D).damage();

    assertThat(third).isCloseTo(10.7D, within(1.0E-9D));
  }

  @Test
  void theMeleeFollowUpPicksUpTheStacks() {
    bench.ability("ranged", "hunter", AbilitySlot.THIRD, 3);
    for (int i = 0; i < 4; i++) {
      archery.hit(archery.loose(), zombie, 10D);
    }

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(11.4D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void switchingTargetsStartsOver() {
    bench.ability("ranged", "hunter", AbilitySlot.THIRD, 3);
    FakeLiving other = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 8.5D);
    archery.hit(archery.loose(), zombie, 10D);
    archery.hit(archery.loose(), other, 10D);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }
}
