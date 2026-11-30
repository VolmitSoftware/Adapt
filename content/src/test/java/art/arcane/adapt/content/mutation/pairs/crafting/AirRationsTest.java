package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Seaborne, second ability: Air Rations gives Water Breathing for cooked fish. */
class AirRationsTest {
  private static final Id SPEED = Id.minecraft("water_breathing");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillSeaborne.class, "seaborne");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void cookedFishGivesFiveSecondsOfWaterBreathing() {
    craft.ability(AbilitySlot.SECOND, 1, AirRations.class);

    eat(cook(CraftingBench.item("cod")));

    assertThat(craft.bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }

  @Test
  void theTopLevelGivesTwelveSeconds() {
    craft.ability(AbilitySlot.SECOND, 3, AirRations.class);

    eat(cook(CraftingBench.item("cod")));

    assertThat(craft.bench.player.effect(SPEED).durationTicks()).isEqualTo(240);
  }

  @Test
  void plainBeefGivesNothing() {
    craft.ability(AbilitySlot.SECOND, 3, AirRations.class);

    eat(cook(CraftingBench.item("beef")));

    assertThat(craft.bench.player.effect(SPEED)).isNull();
  }

  private ItemRef cook(ItemRef meat) {
    return craft.bench.adapt.post(new FurnaceSmeltEvent(craft.bench.world.blockAt(3, 61, 3), meat,
        CraftingBench.item("cooked_cod"))).result();
  }

  private void eat(ItemRef food) {
    craft.bench.adapt.post(new PlayerItemConsumeEvent(craft.bench.player, food, Hand.MAIN_HAND, FakeItem.empty()));
  }
}
