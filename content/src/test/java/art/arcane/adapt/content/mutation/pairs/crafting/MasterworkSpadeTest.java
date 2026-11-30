package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Excavation, third ability: Masterwork Spade widens Tunneler for Masterwork shovels. */
class MasterworkSpadeTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
    for (int x = -1; x <= 1; x++) {
      for (int y = 60; y <= 62; y++) {
        craft.bench.world.set(x, y, 3, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMasterworkShovelCarvesExtraCells() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkSpade.class);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);

    dig(Forging.mark(FakeItem.tool("iron_shovel", 250), 40));

    assertThat(craft.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void withoutTunnelerTheShovelCarvesNothingExtra() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkSpade.class);
    dig(Forging.mark(FakeItem.tool("iron_shovel", 250), 40));

    assertThat(craft.bench.player.heardSounds()).isEmpty();
  }

  @Test
  void aPlainShovelCarvesNothingExtra() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkSpade.class);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    dig(FakeItem.tool("iron_shovel", 250));

    assertThat(craft.bench.player.heardSounds()).isEmpty();
  }

  private void dig(ItemRef shovel) {
    craft.bench.player.holding(shovel);
    craft.bench.breakBlock(craft.bench.world.blockAt(0, 61, 3));
    craft.bench.advance(5);
  }
}
