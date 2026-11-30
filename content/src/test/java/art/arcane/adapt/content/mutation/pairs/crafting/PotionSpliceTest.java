package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Brewing, second ability: Potion Splice merges two potions of one effect. */
class PotionSpliceTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theSplicedBottleLastsTheLongerPlusAQuarterOfTheShorter() {
    craft.ability(AbilitySlot.SECOND, 1, PotionSplice.class);

    assertThat(ticks(splice("speed", "speed"))).isEqualTo(3600 + 400);
  }

  @Test
  void theTopLevelAddsSixtyPercent() {
    craft.ability(AbilitySlot.SECOND, 3, PotionSplice.class);

    assertThat(ticks(splice("speed", "speed"))).isEqualTo(3600 + 960);
  }

  @Test
  void differentEffectsDoNotSplice() {
    craft.ability(AbilitySlot.SECOND, 3, PotionSplice.class);

    assertThat(splice("speed", "strength").isEmpty()).isTrue();
  }

  private ItemRef splice(String first, String second) {
    return craft.prepare(CraftingBench.item("potion"), PotionSplice.RECIPE, Potions.of(first, 3600),
        Potions.of(second, 1600)).result();
  }

  private static int ticks(ItemRef potion) {
    return potion.potionContents().orElseThrow().customEffects().getFirst().durationTicks();
  }
}
