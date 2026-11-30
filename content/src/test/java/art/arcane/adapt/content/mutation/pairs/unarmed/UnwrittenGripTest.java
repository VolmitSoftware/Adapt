package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Enchanting, third ability: Unwritten Grip lifts an enchantment off a weapon. */
class UnwrittenGripTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillEnchanting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private UnwrittenGrip learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "enchanting", AbilitySlot.THIRD, UnwrittenGrip.class);
  }

  private void enchantedSword() {
    FakeItem sword = FakeItem.of("iron_sword");
    sword.setEnchantment(Id.minecraft("sharpness"), 3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, sword);
  }

  @Test
  void theFifthComboPunchLiftsTheEnchantmentForEightSecondsAtTheFirstLevel() {
    learn(1);
    enchantedSword();

    moves.combo(zombie, 1, 5);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).enchantmentLevel(Id.minecraft("sharpness"))).isZero();
    bench.advance(160);
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).enchantmentLevel(Id.minecraft("sharpness"))).isEqualTo(3);
  }

  @Test
  void theTopLevelLiftsItAtThreeStacks() {
    learn(3);
    enchantedSword();

    moves.combo(zombie, 1, 3);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).enchantmentLevel(Id.minecraft("sharpness"))).isZero();
  }

  @Test
  void aShortComboLiftsNothing() {
    learn(1);
    enchantedSword();

    moves.combo(zombie, 1, 4);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).enchantmentLevel(Id.minecraft("sharpness"))).isEqualTo(3);
  }
}
