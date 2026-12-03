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

/** Unarmed leading Enchanting, first ability: Stripping Blow splits an enchantment off a disarmed item. */
class StrippingBlowTest {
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

  private StrippingBlow learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "enchanting", AbilitySlot.FIRST, StrippingBlow.class);
  }

  private void enchantedSword() {
    FakeItem sword = FakeItem.of("iron_sword");
    sword.setEnchantment(Id.minecraft("sharpness"), 3);
    sword.setEnchantment(Id.minecraft("unbreaking"), 1);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, sword);
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
  }

  @Test
  void theBestEnchantmentComesOffAsABook() {
    learn(1).getConfig().chanceByLevel[0] = 1D;
    enchantedSword();

    moves.finish(zombie, 1);

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isEqualTo(1);
    assertThat(bench.world.items()).anyMatch((item) -> item.item().type().equals(Id.minecraft("iron_sword"))
        && item.item().enchantmentLevel(Id.minecraft("sharpness")) == 0);
  }

  @Test
  void theBookKeepsTheEnchantmentsLevelAtTheTopLevel() {
    learn(3).getConfig().chanceByLevel[2] = 1D;
    enchantedSword();

    moves.finish(zombie, 1);

    assertThat(bench.world.items()).anyMatch((item) -> item.item().type().equals(Id.minecraft("enchanted_book"))
        && item.item().storedEnchantments().getOrDefault(Id.minecraft("sharpness"), 0) == 3);
  }

  @Test
  void aPlainItemGivesNoBook() {
    learn(3).getConfig().chanceByLevel[2] = 1D;
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }
}
