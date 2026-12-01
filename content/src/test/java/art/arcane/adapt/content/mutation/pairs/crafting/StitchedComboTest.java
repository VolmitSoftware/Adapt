package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Unarmed, second ability: Stitched Combo turns Masterwork points into extra stacks. */
class StitchedComboTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void everyTwentyFivePointsIsAStackUpToTheLevelCap() {
    StitchedCombo combo = craft.ability(AbilitySlot.SECOND, 1, StitchedCombo.class);

    assertThat(combo.stacks(Forging.mark(Wraps.create(96), 60), 1)).isEqualTo(1);
    assertThat(combo.stacks(Forging.mark(Wraps.create(96), 60), 3)).isEqualTo(2);
  }

  @Test
  void theBestGrandArtisanWrapsFillTheTopLevelCap() {
    StitchedCombo combo = craft.ability(AbilitySlot.SECOND, 3, StitchedCombo.class);
    craft.learn("crafting", "crafting/masterwork", 3, CraftingMasterwork.class);

    ItemRef best = Forging.force(craft.bench.player, Wraps.create(96), 1D);

    assertThat(combo.stacks(best, 3)).isEqualTo(3);
  }

  @Test
  void plainWrapsCarryNoStacks() {
    StitchedCombo combo = craft.ability(AbilitySlot.SECOND, 3, StitchedCombo.class);

    assertThat(combo.stacks(Wraps.create(96), 3)).isZero();
  }

  @Test
  void stacksAddToBareHandedPunches() {
    craft.ability(AbilitySlot.SECOND, 3, StitchedCombo.class);
    craft.learn("unarmed", "unarmed/combo_chain", 1, UnarmedComboChain.class);
    craft.bench.player.inventory().setOffHand(Wraps.create(96));
    double plain = WrapsBench.punch(craft).damage();
    craft.bench.player.inventory().setOffHand(Forging.mark(Wraps.create(96), 150));

    assertThat(WrapsBench.punch(craft).damage()).isGreaterThan(plain);
  }
}
