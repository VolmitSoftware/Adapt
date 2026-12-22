package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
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

/** Ranged leading Swords, first ability: Barbed Arrows bleed targets and finish low ones harder. */
class BarbedArrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSwords.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void finishingAMonsterSpreadsTheBleedToItsPack() {
    bench.ability("ranged", "swords", AbilitySlot.FIRST, 3);
    FakeLiving second = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 8.5D);
    zombie.setHealth(zombie.maxHealth() * 0.2D);
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(25);
    assertThat(second.damageTaken()).isPositive();
  }

  @Test
  void anArrowBleedsTheTarget() {
    bench.ability("ranged", "swords", AbilitySlot.FIRST, 1);

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(25);

    assertThat(zombie.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aLowTargetTakesPartOfTheExecuteBonus() {
    bench.ability("ranged", "swords", AbilitySlot.FIRST, 1);
    zombie.setHealth(zombie.maxHealth() * 0.2D);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isCloseTo(12.5D, within(1.0E-9D));
  }

  @Test
  void aHealthyTargetTakesTheArrowAsShot() {
    bench.ability("ranged", "swords", AbilitySlot.FIRST, 3);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }
}
