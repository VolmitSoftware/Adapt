package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Swords, second ability: Heirloom Ink cheapens anvil work on heirloom swords. */
class HeirloomInkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void anHeirloomCostsAQuarterLessAtTheFirstLevel() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "swords", AbilitySlot.SECOND, HeirloomInk.class)).isNotNull();

    assertThat(anvil(heirloom(), 8).repairCost()).isLessThan(anvil(FakeItem.tool("iron_sword", 250), 8).repairCost());
  }

  @Test
  void theTopLevelHalvesTheCost() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);

    assertThat(anvil(heirloom(), 8).repairCost()).isLessThanOrEqualTo(4);
  }

  @Test
  void anOrdinarySwordPaysInFull() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);

    assertThat(anvil(FakeItem.tool("iron_sword", 250), 8).repairCost()).isGreaterThan(4);
  }

  private static ItemRef heirloom() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    sword.data().set(DataKey.adapt("heirloom_edge", DataCodecs.BYTE), (byte) 1);
    sword.data().set(DataKey.adapt("heirloom_edge_bonus", DataCodecs.DOUBLE), 1D);
    return sword;
  }

  private PrepareAnvilEvent anvil(ItemRef sword, int cost) {
    return bench.adapt.post(new PrepareAnvilEvent(bench.player, InventoryKind.ANVIL, List.of(sword, Moves.book("sharpness", 1)),
        sword.copy(), "", cost));
  }
}
