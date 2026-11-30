package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, third ability: Tasting Notes adds to meals for every few new foods tasted. */
class TastingNotesTest {
  private static final List<String> FOODS = List.of("bread", "apple", "carrot", "potato", "beetroot", "cookie",
      "melon_slice", "sweet_berries", "baked_potato", "pumpkin_pie");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFifthNewFoodAddsAPointToTheMealAtTheTopLevel() {
    learn(3);
    eatFirst(4);
    bench.player.setFoodLevel(10);

    eat("cookie");

    assertThat(bench.player.foodLevel()).isEqualTo(11);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theFirstLevelNeedsTenFoods() {
    learn(1);
    eatFirst(9);
    bench.player.setFoodLevel(10);
    eat("bread");
    assertThat(bench.player.foodLevel()).isEqualTo(10);

    eat("pumpkin_pie");

    assertThat(bench.player.foodLevel()).isEqualTo(11);
  }

  @Test
  void withoutTheHippoNothingIsAdded() {
    bench.ability("herbalism", "discovery", AbilitySlot.THIRD, 3);
    eatFirst(6);
    bench.player.setFoodLevel(10);

    eat("bread");

    assertThat(bench.player.foodLevel()).isEqualTo(10);
  }

  private void learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "discovery", AbilitySlot.THIRD, TastingNotes.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private void eatFirst(int count) {
    for (int i = 0; i < count; i++) {
      eat(FOODS.get(i));
    }
  }

  private void eat(String food) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft(food), 1), Hand.MAIN_HAND, null));
  }
}
