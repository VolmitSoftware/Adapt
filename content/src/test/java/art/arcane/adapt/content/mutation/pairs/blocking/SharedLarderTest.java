package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Herbalism, third ability: Shared Larder pays covered damage from your food. */
class SharedLarderTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aFifthOfTheCoveredDamageIsPaidFromFood() {
    shield.ability(AbilitySlot.THIRD, 1, SharedLarder.class);
    FakePlayer ally = shield.woundedAlly();
    shield.guard();
    shield.bench.player.setFoodLevel(20);

    shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D);
    shield.bench.advance(2);

    assertThat(shield.bench.player.foodLevel()).isEqualTo(19);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(3);
  }

  @Test
  void theTopLevelPaysHalf() {
    shield.ability(AbilitySlot.THIRD, 3, SharedLarder.class);
    FakePlayer ally = shield.woundedAlly();
    shield.guard();
    shield.bench.player.setFoodLevel(20);

    shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D);
    shield.bench.advance(2);

    assertThat(shield.bench.player.foodLevel()).isEqualTo(18);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(2);
  }

  @Test
  void aHungryGuardKeepsTheirLastFood() {
    shield.ability(AbilitySlot.THIRD, 3, SharedLarder.class);
    FakePlayer ally = shield.woundedAlly();
    shield.guard();
    shield.bench.player.setFoodLevel(6);

    shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D);
    shield.bench.advance(2);

    assertThat(shield.bench.player.foodLevel()).isEqualTo(6);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(4);
  }
}
