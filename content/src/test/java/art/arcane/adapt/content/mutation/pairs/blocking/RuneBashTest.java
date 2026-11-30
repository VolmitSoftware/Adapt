package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Enchanting, third ability: Rune Bash weakens a struck mob's weapon for a while. */
class RuneBashTest {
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

  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");

  @Test
  void aBashKnocksTheStrongestEnchantmentDownForTenSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, RuneBash.class);
    FakeLiving target = armed();

    shield.bash(target, 4D);
    assertThat(level(target, SHARPNESS)).isEqualTo(2);
    assertThat(level(target, FIRE_ASPECT)).isEqualTo(1);

    shield.bench.advance(201);
    assertThat(level(target, SHARPNESS)).isEqualTo(3);
  }

  @Test
  void theTopLevelKnocksTwoDown() {
    shield.ability(AbilitySlot.THIRD, 3, RuneBash.class);
    FakeLiving target = armed();

    shield.bash(target, 4D);

    assertThat(level(target, SHARPNESS)).isEqualTo(2);
    assertThat(level(target, FIRE_ASPECT)).isZero();
  }

  @Test
  void aPlainHitLeavesTheWeaponAlone() {
    shield.ability(AbilitySlot.THIRD, 3, RuneBash.class);
    FakeLiving target = armed();

    shield.bench.kit.hit(shield.bench.player, target, 4D, false);

    assertThat(level(target, SHARPNESS)).isEqualTo(3);
  }

  private FakeLiving armed() {
    FakeLiving target = shield.zombie(0.5D, 2D);
    target.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 3).enchant("fire_aspect", 1));
    return target;
  }

  private static int level(FakeLiving target, Id enchantment) {
    return target.equipment(EquipmentSlot.MAIN_HAND).enchantmentLevel(enchantment);
  }
}
