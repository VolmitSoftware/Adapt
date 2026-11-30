package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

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
  void aHeldGrindstoneSharpensTheSword() {
    craft.ability(AbilitySlot.SECOND, 1, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);
    double before = craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    sharpen(true);

    assertThat(craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isGreaterThan(before);
  }

  @Test
  void standingUpDoesNothing() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);
    double before = craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    sharpen(false);

    assertThat(craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
  }

  @Test
  void withoutAGrindstoneInHandNothingSharpens() {
    craft.ability(AbilitySlot.SECOND, 3, PocketWhetstone.class);
    craft.learn("swords", "sword/whetstone_ritual", 1, SwordsWhetstoneRitual.class);
    double before = craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    craft.sneakUse(FakeItem.tool("iron_sword", 250));

    assertThat(craft.bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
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
