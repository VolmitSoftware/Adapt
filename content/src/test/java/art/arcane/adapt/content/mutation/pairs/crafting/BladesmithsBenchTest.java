package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Swords, first ability: Bladesmith's Bench adds damage to Masterwork swords and merges kills. */
class BladesmithsBenchTest {
  private static final DataKey<Integer> KILLS = DataKey.adapt("heirloom_edge_kills", DataCodecs.INT);
  private static final DataKey<Double> ROLLED = DataKey.adapt("bladesmith_damage", DataCodecs.DOUBLE);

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
  void aMasterworkSwordRollsDamageInTheLevelRange() {
    craft.ability(AbilitySlot.FIRST, 3, BladesmithsBench.class);

    ItemRef made = craft.craft(Forging.mark(FakeItem.tool("iron_sword", 250), 40), Id.minecraft("iron_sword")).currentItem();

    assertThat(made.data().get(ROLLED)).isBetween(1D, 3D);
  }

  @Test
  void theFirstLevelRollsAtMostOne() {
    craft.ability(AbilitySlot.FIRST, 1, BladesmithsBench.class);

    ItemRef made = craft.craft(Forging.mark(FakeItem.tool("iron_sword", 250), 40), Id.minecraft("iron_sword")).currentItem();

    assertThat(made.data().get(ROLLED)).isBetween(0.5D, 1D);
  }

  @Test
  void mergingTwoSwordsAddsTheirKills() {
    craft.ability(AbilitySlot.FIRST, 1, BladesmithsBench.class);
    ItemRef first = FakeItem.tool("iron_sword", 250);
    first.data().set(KILLS, 3);
    ItemRef second = FakeItem.tool("iron_sword", 250);
    second.data().set(KILLS, 4);

    ItemRef merged = craft.craft(FakeItem.tool("iron_sword", 250), null, first, second).currentItem();

    assertThat(merged.data().get(KILLS)).isEqualTo(7);
  }

  @Test
  void aPlainSwordRollsNoDamage() {
    craft.ability(AbilitySlot.FIRST, 3, BladesmithsBench.class);

    assertThat(craft.craft(FakeItem.tool("iron_sword", 250), Id.minecraft("iron_sword")).currentItem().data().get(ROLLED))
        .isNull();
  }
}
