package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** Unarmed leading Enchanting, third ability: Unwritten Grip turns unspent levels into combo punch damage. */
class UnwrittenGripTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillEnchanting.class));
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.THIRD, level);
    bench.handler("unarmed", "enchanting", AbilitySlot.THIRD, UnwrittenGrip.class);
    bench.upgrade("unarmed", UnbrokenCombo.class, 1);
  }

  private double punch(int experienceLevel) {
    bench.player.setLevel(experienceLevel);
    return bench.kit.hit(bench.player, zombie, 1D, false).damage();
  }

  /** The extra a punch at {@code experienceLevel} deals over the same punch with no levels, at a full combo. */
  private double bonusAtFullCombo(int experienceLevel) {
    for (int i = 0; i < 6; i++) {
      punch(0);
    }
    double plain = punch(0);
    return punch(experienceLevel) - plain;
  }

  @Test
  void aComboPunchAddsThreeHundredthsPerLevelAtTheFirstLevel() {
    learn(1);

    assertThat(bonusAtFullCombo(30)).isCloseTo(0.9D, within(1.0E-6D));
  }

  @Test
  void theBonusStopsAtTheCap() {
    learn(1);

    assertThat(bonusAtFullCombo(100)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsAHalfAndCapsAtOneAndAHalf() {
    learn(3);

    assertThat(bonusAtFullCombo(30)).isCloseTo(1.5D, within(1.0E-6D));
  }

  @Test
  void theFirstLevelNeedsFourStacksAlready() {
    learn(1);
    punch(0);
    punch(0);
    double third = punch(0);
    double fourth = punch(0);

    double fifth = punch(30);
    double sixth = punch(30);

    assertThat(fifth - fourth).isCloseTo((fourth - third) + 0.9D, within(1.0E-6D));
    assertThat(sixth - fifth).isCloseTo(fourth - third, within(1.0E-6D));
  }

  @Test
  void theTopLevelNeedsOnlyTwoStacks() {
    learn(3);
    double first = punch(0);
    double second = punch(0);
    double third = punch(30);

    double fourth = punch(30);

    assertThat(third - second).isCloseTo((second - first) + 1.5D, within(1.0E-6D));
    assertThat(fourth - third).isCloseTo(second - first, within(1.0E-6D));
  }

  @Test
  void noLevelsAddNothing() {
    learn(3);

    assertThat(bonusAtFullCombo(0)).isZero();
  }

  @Test
  void aSwordInHandAddsNothing() {
    learn(3);
    for (int i = 0; i < 6; i++) {
      punch(0);
    }
    bench.player.holding(FakeItem.tool("diamond_sword", 1561));

    assertThat(punch(30)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aZombieWithNoWeaponStillTakesTheBonus() {
    learn(1);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bonusAtFullCombo(30)).isPositive();
  }
}
