package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Seaborne, first ability: Wet Fletching keeps wet arrows fast underwater and calls lightning. */
class WetFletchingTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSeaborne.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.setInWater(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWetArrowUnderwaterKeepsHalfItsLostSpeedAtTheFirstLevel() {
    bench.ability("ranged", "seaborne", AbilitySlot.FIRST, 1);
    WetFletching wet = bench.handler("ranged", "seaborne", AbilitySlot.FIRST, WetFletching.class);
    FakeProjectile arrow = archery.loose();
    arrow.setInWater(true);
    arrow.setVelocity(arrow.velocity().multiply(0.6D));

    wet.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().length()).isCloseTo(2.4D, within(1.0E-6D));
  }

  @Test
  void fromTheSecondLevelEveryThirdHitCallsLightning() {
    bench.ability("ranged", "seaborne", AbilitySlot.FIRST, 2);

    archery.hit(archery.loose(), zombie, 2D);
    archery.hit(archery.loose(), zombie, 2D);
    assertThat(bench.world.lightningStrikes()).isEmpty();
    archery.hit(archery.loose(), zombie, 2D);

    assertThat(bench.world.lightningStrikes()).hasSize(1);
  }

  @Test
  void aDryArcherGetsNothing() {
    bench.ability("ranged", "seaborne", AbilitySlot.FIRST, 3);
    bench.player.setInWater(false);
    bench.world.weather(false, false);
    WetFletching wet = bench.handler("ranged", "seaborne", AbilitySlot.FIRST, WetFletching.class);
    FakeProjectile arrow = archery.loose();
    arrow.setInWater(true);
    arrow.setVelocity(arrow.velocity().multiply(0.6D));

    wet.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().length()).isCloseTo(1.8D, within(1.0E-6D));
  }
}
