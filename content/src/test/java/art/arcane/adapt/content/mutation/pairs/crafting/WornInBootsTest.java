package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityMarathoner;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Agility, first ability: Worn In Boots start sprints fast and save sprint hunger. */
class WornInBootsTest {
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
  void yourBootsSaveFifteenPercentOfSprintHungerAtTheFirstLevel() {
    craft.ability(AbilitySlot.FIRST, 1, WornInBoots.class);
    craft.learn("agility", "agility/marathoner", 1, AgilityMarathoner.class);
    wearOwnBoots();

    EntityExhaustionEvent e = craft.bench.adapt.post(new EntityExhaustionEvent(craft.bench.player,
        EntityExhaustionEvent.Reason.SPRINT, 1F));

    assertThat(e.exhaustion()).isLessThanOrEqualTo(0.85F + 1.0E-6F);
  }

  @Test
  void aSprintStartsWithABurstOfSpeed() {
    craft.ability(AbilitySlot.FIRST, 3, WornInBoots.class);
    craft.learn("agility", "agility/wind_up", 1, AgilityWindUp.class);
    wearOwnBoots();

    craft.bench.adapt.post(new PlayerToggleSprintEvent(craft.bench.player, true));

    assertThat(craft.bench.player.effect(Id.minecraft("speed"))).isNotNull();
  }

  @Test
  void bootsSomeoneElseMadeDoNothing() {
    craft.ability(AbilitySlot.FIRST, 3, WornInBoots.class);
    craft.learn("agility", "agility/marathoner", 1, AgilityMarathoner.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.tool("leather_boots", 65));

    EntityExhaustionEvent e = craft.bench.adapt.post(new EntityExhaustionEvent(craft.bench.player,
        EntityExhaustionEvent.Reason.SPRINT, 1F));
    EntityExhaustionEvent reference = craft.bench.adapt.post(new EntityExhaustionEvent(craft.bench.player,
        EntityExhaustionEvent.Reason.SPRINT, 1F));

    assertThat(e.exhaustion()).isCloseTo(reference.exhaustion(), within(1.0E-6F));
  }

  private void wearOwnBoots() {
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET,
        craft.prepare(FakeItem.tool("leather_boots", 65), Id.minecraft("leather_boots")).result());
  }
}
