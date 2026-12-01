package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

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

  @Test
  void theExtraBreaksDoNotSetTheSpadeOffAgain() {
    craft.ability(AbilitySlot.THIRD, 1, MasterworkSpade.class);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    wall();

    carve(Forging.mark(FakeItem.tool("iron_shovel", 250), 40));

    assertThat(craft.bench.platform.protection().broken()).hasSize(1 + 4 + 1);
  }

  @Test
  void aLongRunOfDirtStopsWhereTheDigsOwnCellsEnd() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkSpade.class);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    for (int x = -20; x <= 20; x++) {
      craft.bench.world.set(x, 61, 3, "dirt");
    }

    carve(Forging.mark(FakeItem.tool("iron_shovel", 250), 40));
    craft.bench.advance(40);

    assertThat(craft.bench.platform.protection().broken()).hasSize(1 + 4 + 3);
    for (int x = 2; x <= 20; x++) {
      assertThat(craft.bench.world.blockAt(x, 61, 3).type().path()).as("x %s", x).isEqualTo("dirt");
      assertThat(craft.bench.world.blockAt(-x, 61, 3).type().path()).as("x %s", -x).isEqualTo("dirt");
    }
  }

  @Test
  void atTheTopLandshaperLevelTheSpadeDigsTheNextRingOut() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkSpade.class);
    craft.learn("excavation", "excavation/tunneler", 3, ExcavationTunneler.class);
    wall();

    carve(Forging.mark(FakeItem.tool("iron_shovel", 250), 40));

    List<BlockRef> broken = craft.bench.platform.protection().broken();
    assertThat(broken).hasSize(1 + 8 + 3);
    assertThat(broken).filteredOn((BlockRef block) -> Math.abs(block.x()) == 2 || Math.abs(block.y() - 61) == 2)
        .hasSize(3);
  }

  private void dig(ItemRef shovel) {
    craft.bench.player.holding(shovel);
    craft.bench.breakBlock(craft.bench.world.blockAt(0, 61, 3));
    craft.bench.advance(5);
  }

  /** A seven by seven dirt wall facing the player, centred on the block they dig. */
  private void wall() {
    for (int x = -3; x <= 3; x++) {
      for (int y = 58; y <= 64; y++) {
        craft.bench.world.set(x, y, 3, "dirt");
      }
    }
  }

  /** Digs the wall's centre as a real break, so the block goes and the dig's extra breaks run. */
  private void carve(ItemRef shovel) {
    craft.bench.player.holding(shovel);
    craft.bench.platform.protection().attemptBreak(craft.bench.player, craft.bench.world.blockAt(0, 61, 3));
    craft.bench.advance(5);
  }
}
