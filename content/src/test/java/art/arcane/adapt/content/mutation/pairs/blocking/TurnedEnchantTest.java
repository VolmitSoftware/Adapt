package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Enchanting, first ability: Turned Enchant turns the attacker's weapon on it. */
class TurnedEnchantTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aCounterTurnsTheStrongestEnchantmentAtHalfStrength() {
    shield.ability(AbilitySlot.FIRST, 1, TurnedEnchant.class);
    FakeLiving attacker = armed();
    shield.stacks(2);

    shield.parry(attacker);

    assertThat(attacker.fireTicks()).isZero();
    assertThat(attacker.damageTaken()).isCloseTo(3D + 1.5D, within(0.001D));
  }

  @Test
  void theTopLevelAlsoBurnsWithItsFireAspect() {
    shield.ability(AbilitySlot.FIRST, 3, TurnedEnchant.class);
    FakeLiving attacker = armed();
    shield.stacks(2);

    shield.parry(attacker);

    assertThat(attacker.fireTicks()).isEqualTo(160);
    assertThat(attacker.damageTaken()).isCloseTo(3D + 3D, within(0.001D));
  }

  @Test
  void anUnenchantedAttackerTakesOnlyTheCounter() {
    shield.ability(AbilitySlot.FIRST, 3, TurnedEnchant.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.stacks(2);

    shield.parry(attacker);

    assertThat(attacker.fireTicks()).isZero();
    assertThat(attacker.damageTaken()).isCloseTo(3D, within(0.001D));
  }

  private FakeLiving armed() {
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 5).enchant("fire_aspect", 2));
    return attacker;
  }
}
