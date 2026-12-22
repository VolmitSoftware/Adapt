package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Hunter, third ability: Hunter's Rations speeds you when you eat food from your kills. */
class HuntersRationsTest {
  private static final Id SPEED = Id.minecraft("speed");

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
  void cookedMeatFromYourKillGivesTwelveSecondsOfSpeed() {
    craft.ability(AbilitySlot.THIRD, 1, HuntersRations.class);

    eat(cook(hunt()));

    assertThat(craft.bench.player.effect(SPEED).durationTicks()).isEqualTo(240);
  }

  @Test
  void theTopLevelGivesThirtySeconds() {
    craft.ability(AbilitySlot.THIRD, 3, HuntersRations.class);

    eat(cook(hunt()));

    assertThat(craft.bench.player.effect(SPEED).durationTicks()).isEqualTo(600);
  }

  @Test
  void boughtMeatGivesNoSpeed() {
    craft.ability(AbilitySlot.THIRD, 3, HuntersRations.class);

    eat(cook(CraftingBench.item("beef")));

    assertThat(craft.bench.player.effect(SPEED)).isNull();
  }

  private ItemRef hunt() {
    EntityDeathEvent death = craft.bench.adapt.post(new EntityDeathEvent(MutationKit.zombie(craft.bench.world, 2D, 61D, 2D),
        craft.bench.player, craft.bench.player, craft.bench.player, DamageCause.ENTITY_ATTACK,
        List.of(CraftingBench.item("beef")), 0));
    return Drops.of(craft, death, Id.minecraft("beef"));
  }

  private ItemRef cook(ItemRef meat) {
    return craft.bench.adapt.post(new FurnaceSmeltEvent(craft.bench.world.blockAt(3, 61, 3), meat,
        CraftingBench.item("cooked_beef"))).result();
  }

  private void eat(ItemRef food) {
    craft.bench.adapt.post(new PlayerItemConsumeEvent(craft.bench.player, food, Hand.MAIN_HAND, FakeItem.empty()));
  }
}
