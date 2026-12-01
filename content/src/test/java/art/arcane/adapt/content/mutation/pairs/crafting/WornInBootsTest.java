package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Agility, first ability: Worn In Boots start sprints with a burst of speed. */
class WornInBootsTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSprintStartsWithABurstOfSpeed() {
    craft.ability(AbilitySlot.FIRST, 3, WornInBoots.class);
    craft.learn("agility", "agility/wind_up", 1, AgilityWindUp.class);
    wearOwnBoots();

    craft.bench.adapt.post(new PlayerToggleSprintEvent(craft.bench.player, true));

    assertThat(craft.bench.player.effect(SPEED)).isNotNull();
  }

  @Test
  void bootsSomeoneElseMadeDoNothing() {
    craft.ability(AbilitySlot.FIRST, 3, WornInBoots.class);
    craft.learn("agility", "agility/wind_up", 1, AgilityWindUp.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.tool("leather_boots", 65));

    craft.bench.adapt.post(new PlayerToggleSprintEvent(craft.bench.player, true));

    assertThat(craft.bench.player.effect(SPEED)).isNull();
  }

  @Test
  void theHeadStartIsTheOnlyStat() {
    WornInBoots boots = craft.ability(AbilitySlot.FIRST, 3, WornInBoots.class);
    StatLines stats = new StatLines();

    boots.addSignatureStats(3, stats);

    assertThat(stats.lines()).hasSize(1);
  }

  private void wearOwnBoots() {
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET,
        craft.prepare(FakeItem.tool("leather_boots", 65), Id.minecraft("leather_boots")).result());
  }
}
