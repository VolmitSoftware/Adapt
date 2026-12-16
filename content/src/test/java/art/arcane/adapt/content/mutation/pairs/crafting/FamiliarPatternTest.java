package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Chronos, third ability: Familiar Pattern refunds repeated crafts. */
class FamiliarPatternTest {
  private static final Id PISTON = Id.minecraft("piston");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theFirstCraftIsFullPriceAndTheRepeatHandsOneBack() {
    craft.ability(AbilitySlot.THIRD, 1, FamiliarPattern.class);

    piston();
    assertThat(handedBack()).isZero();
    piston();

    assertThat(handedBack()).isEqualTo(1);
  }

  @Test
  void theTopLevelHandsBackTwo() {
    craft.ability(AbilitySlot.THIRD, 3, FamiliarPattern.class);

    piston();
    piston();

    assertThat(handedBack()).isEqualTo(2);
  }

  @Test
  void aRepeatAfterTheWindowIsFullPrice() {
    FamiliarPattern pattern = craft.ability(AbilitySlot.THIRD, 3, FamiliarPattern.class);
    pattern.getConfig().windowMillisByLevel = new long[]{-1L, -1L, -1L};

    piston();
    piston();

    assertThat(handedBack()).isZero();
  }

  @Test
  void aRepeatHandsBackCommonPartsInsteadOfTheNetherStar() {
    FamiliarPattern pattern = craft.ability(AbilitySlot.THIRD, 3, FamiliarPattern.class);
    pattern.getConfig().rareRefundChance = 0D;

    for (int craftCount = 0; craftCount < 10; craftCount++) {
      craft.take(CraftingBench.item("beacon"), Id.minecraft("beacon"), CraftingBench.item("glass"),
          CraftingBench.item("obsidian"), CraftingBench.item("nether_star"));
    }

    assertThat(craft.bench.count(Id.minecraft("nether_star"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("glass")) + craft.bench.count(Id.minecraft("obsidian"))).isEqualTo(18);
  }

  @Test
  void previewsAndLateCancellationsDoNotEstablishARepeatOrPayOne() {
    craft.ability(AbilitySlot.THIRD, 3, FamiliarPattern.class);
    var incomplete = craft.craft(CraftingBench.item("piston"), PISTON, CraftingBench.item("oak_planks"),
        CraftingBench.item("cobblestone"), CraftingBench.item("iron_ingot"), CraftingBench.item("redstone"));
    craft.bench.advance(1);
    piston();
    assertThat(handedBack()).isZero();

    var cancelled = craft.craft(CraftingBench.item("piston"), PISTON, CraftingBench.item("oak_planks"),
        CraftingBench.item("cobblestone"), CraftingBench.item("iron_ingot"), CraftingBench.item("redstone"));
    cancelled.setCancelled(true);
    craft.complete(cancelled);
    assertThat(handedBack()).isZero();
    assertThat(incomplete.isCancelled()).isFalse();
  }

  @Test
  void aRefundCannotExceedTheGridOrDuplicateAContainer() {
    FamiliarPattern pattern = craft.ability(AbilitySlot.THIRD, 3, FamiliarPattern.class);
    pattern.getConfig().refundByLevel = new int[]{50, 50, 50};
    for (int i = 0; i < 2; i++) {
      craft.take(CraftingBench.item("cake"), Id.minecraft("cake"), CraftingBench.item("milk_bucket"),
          CraftingBench.item("milk_bucket"), CraftingBench.item("milk_bucket"), CraftingBench.item("sugar"),
          CraftingBench.item("egg"), CraftingBench.item("sugar"), CraftingBench.item("wheat"),
          CraftingBench.item("wheat"), CraftingBench.item("wheat"));
    }
    assertThat(craft.bench.count(Id.minecraft("milk_bucket"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("egg"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("sugar"))).isEqualTo(2);
    assertThat(craft.bench.count(Id.minecraft("wheat"))).isEqualTo(3);
  }

  private void piston() {
    craft.take(CraftingBench.item("piston"), PISTON, CraftingBench.item("oak_planks"), CraftingBench.item("cobblestone"),
        CraftingBench.item("iron_ingot"), CraftingBench.item("redstone"));
  }

  private int handedBack() {
    return craft.bench.count(Id.minecraft("oak_planks")) + craft.bench.count(Id.minecraft("cobblestone"))
        + craft.bench.count(Id.minecraft("iron_ingot")) + craft.bench.count(Id.minecraft("redstone"));
  }
}
