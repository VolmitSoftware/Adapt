package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Agility, first ability: Sprinter's Offer stamps boots that soften falls. */
class SprintersOfferTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theTopLevelStampsEnchantedBootsAndTheyTakeAThirdOfAFall() {
    bench.ability("enchanting", "agility", AbilitySlot.FIRST, 3);
    assertThat(bench.handler("enchanting", "agility", AbilitySlot.FIRST, SprintersOffer.class)).isNotNull();
    ItemRef stamped = enchantAtTable(FakeItem.tool("iron_boots", 195));

    bench.player.setEquipment(EquipmentSlot.FEET, stamped);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void aSwordIsNeverStamped() {
    bench.ability("enchanting", "agility", AbilitySlot.FIRST, 3);
    ItemRef sword = enchantAtTable(FakeItem.tool("iron_sword", 250));

    bench.player.setEquipment(EquipmentSlot.FEET, sword);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void unstampedBootsTakeTheWholeFall() {
    bench.ability("enchanting", "agility", AbilitySlot.FIRST, 3);
    bench.player.setEquipment(EquipmentSlot.FEET, FakeItem.tool("iron_boots", 195));

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private ItemRef enchantAtTable(ItemRef piece) {
    FakeInventory table = new FakeInventory();
    table.setItem(0, piece);
    bench.player.openMenu(table, Moves.table(bench).location());
    Moves.enchant(bench, piece, 0, 5, Map.of(Id.minecraft("protection"), 1));
    bench.advance(2);
    return table.item(0);
  }
}
