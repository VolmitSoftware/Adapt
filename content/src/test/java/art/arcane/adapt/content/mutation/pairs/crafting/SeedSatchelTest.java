package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Herbalism, third ability: Seed Satchel refills sowing from a backpack. */
class SeedSatchelTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillHerbalism.class, "herbalism");
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("satchel", BackpackItem.Mode.SLOTS, 9, 1));
    BackpackItem.writeContents(pack, new ItemRef[]{CraftingBench.item("wheat_seeds", 20)});
    craft.bench.player.inventory().setItem(12, pack);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anEmptyHandIsRefilledFromTheBackpack() {
    craft.ability(AbilitySlot.THIRD, 1, SeedSatchel.class);
    craft.learn("herbalism", "herbalism/seed_sower", 1, HerbalismSeedSower.class);

    sowLastSeed();

    assertThat(craft.bench.player.inventory().mainHand().type()).isEqualTo(SEEDS);
    assertThat(craft.bench.player.inventory().mainHand().amount()).isEqualTo(20);
  }

  @Test
  void withoutSeedSowerTheHandStaysEmpty() {
    craft.ability(AbilitySlot.THIRD, 3, SeedSatchel.class);

    sowLastSeed();

    assertThat(craft.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aHandWithSeedsLeftIsNotTouched() {
    craft.ability(AbilitySlot.THIRD, 3, SeedSatchel.class);
    craft.learn("herbalism", "herbalism/seed_sower", 1, HerbalismSeedSower.class);
    ItemRef seeds = CraftingBench.item("wheat_seeds", 5);
    craft.bench.player.holding(seeds);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        seeds, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    craft.bench.advance(2);

    assertThat(craft.bench.player.inventory().mainHand().amount()).isEqualTo(5);
  }

  private void sowLastSeed() {
    ItemRef seed = CraftingBench.item("wheat_seeds", 1);
    craft.bench.player.holding(seed);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        seed, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    craft.bench.player.holding(FakeItem.empty());
    craft.bench.advance(2);
  }
}
