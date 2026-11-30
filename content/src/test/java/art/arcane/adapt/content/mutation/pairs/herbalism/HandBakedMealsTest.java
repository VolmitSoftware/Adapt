package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, second ability: Hand-Baked Meals makes food you crafted more filling. */
class HandBakedMealsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
    bench.player.setFoodLevel(10);
    bench.player.setSaturation(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void breadYouBakedFeedsOneMore() {
    bench.ability("herbalism", "crafting", AbilitySlot.SECOND, 1);
    craftBread(1);

    HerbalismG1Fixtures.eat(bench, "bread");

    assertThat(bench.player.foodLevel()).isEqualTo(11);
    assertThat(bench.player.saturation()).isEqualTo(1F);
  }

  @Test
  void theTopLevelFeedsThreeMoreUntilTheBatchIsEaten() {
    bench.ability("herbalism", "crafting", AbilitySlot.SECOND, 3);
    craftBread(1);

    HerbalismG1Fixtures.eat(bench, "bread");
    HerbalismG1Fixtures.eat(bench, "bread");

    assertThat(bench.player.foodLevel()).isEqualTo(13);
  }

  @Test
  void boughtBreadFeedsAsUsual() {
    bench.ability("herbalism", "crafting", AbilitySlot.SECOND, 3);

    HerbalismG1Fixtures.eat(bench, "bread");

    assertThat(bench.player.foodLevel()).isEqualTo(10);
  }

  private void craftBread(int amount) {
    bench.adapt.post(new ItemCraftedEvent(bench.player, new FakeItem(Id.minecraft("bread"), amount), Id.minecraft("bread")));
  }
}
