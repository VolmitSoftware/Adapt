package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Hunter, second ability: Snare Kit makes more snares per craft. */
class SnareKitTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theFirstLevelMakesThreeSnares() {
    craft.ability(AbilitySlot.SECOND, 1, SnareKit.class);

    assertThat(snares()).isEqualTo(3);
  }

  @Test
  void theTopLevelMakesFive() {
    craft.ability(AbilitySlot.SECOND, 3, SnareKit.class);

    assertThat(snares()).isEqualTo(5);
  }

  @Test
  void withoutTheAbilityTheRecipeMakesTwo() {
    craft.mutateOnly();

    assertThat(snares()).isEqualTo(2);
  }

  private int snares() {
    return craft.craft(CraftingBench.item("tripwire_hook", 2), SnareKit.RECIPE).currentItem().amount();
  }
}
