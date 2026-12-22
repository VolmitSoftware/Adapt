package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Swords, second ability: Pocket Whetstone sharpens with a held grindstone. */
class PocketWhetstoneTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aShieldKeepsPriorityOverThePackedGrindstone() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);
    craft.bench.player.inventory().setItem(12, FakeItem.of("grindstone"));
    craft.bench.player.inventory().setOffHand(FakeItem.of("shield"));
    craft.sneakUse(FakeItem.tool("iron_sword", 250));
    assertThat(swordHit()).isEqualTo(2D);
  }

  @Test
  void aPackedGrindstoneWorksWithAnEmptyOffHand() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);
    craft.bench.player.inventory().setItem(12, FakeItem.of("grindstone"));
    craft.sneakUse(FakeItem.tool("iron_sword", 250));
    assertThat(swordHit()).isGreaterThan(2D);
    assertThat(craft.bench.count(Id.minecraft("grindstone"))).isOne();
  }

  @Test
  void aHeldGrindstoneSharpensTheSword() {
    craft.ability(AbilitySlot.SECOND, 1, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);

    sharpen(true);

    assertThat(swordHit()).isGreaterThan(2D);
  }

  @Test
  void standingUpDoesNothing() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);

    sharpen(false);

    assertThat(swordHit()).isEqualTo(2D);
  }

  @Test
  void withoutAGrindstoneInHandNothingSharpens() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);

    craft.sneakUse(FakeItem.tool("iron_sword", 250));

    assertThat(swordHit()).isEqualTo(2D);
  }

  private double swordHit() {
    craft.bench.player.holding(FakeItem.tool("iron_sword", 250));
    return craft.bench.kit.hit(craft.bench.player, MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D), 2D, false).damage();
  }

  private void sharpen(boolean sneaking) {
    craft.bench.player.inventory().setOffHand(FakeItem.of("grindstone"));
    if (sneaking) {
      craft.sneakUse(FakeItem.tool("iron_sword", 250));
    } else {
      craft.use(FakeItem.tool("iron_sword", 250));
    }
  }
}
