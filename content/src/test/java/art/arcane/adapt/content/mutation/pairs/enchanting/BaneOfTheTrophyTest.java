package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHunter;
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

/** Enchanting leading Hunter, first ability: Bane of the Trophy turns a trophy head into a species bane. */
class BaneOfTheTrophyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aZombieHeadGivesTheSwordATenthMoreAgainstZombieKind() {
    bench.ability("enchanting", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "hunter", AbilitySlot.FIRST, BaneOfTheTrophy.class)).isNotNull();
    bench.player.inventory().setOffHand(FakeItem.of("zombie_head"));

    bench.player.holding(enchantAtTable(FakeItem.tool("iron_sword", 250)));

    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(Moves.hit(bench, bench.player, TestMob.spawn(bench.platform, "husk", 1.5D, 0D), 10D).damage()).isCloseTo(11D, within(1.0E-9D));
    assertThat(Moves.hit(bench, bench.player, TestMob.spawn(bench.platform, "frostbite", 1.5D, 0D), 10D).damage()).isCloseTo(11D, within(1.0E-9D));
    assertThat(Moves.hit(bench, bench.player, TestMob.spawn(bench.platform, "skeleton", 1.5D, 0D), 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBaneAddsThreeTenths() {
    bench.ability("enchanting", "hunter", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(FakeItem.of("creeper_head"));

    bench.player.holding(enchantAtTable(FakeItem.tool("iron_sword", 250)));

    assertThat(Moves.hit(bench, bench.player, TestMob.spawn(bench.platform, "creeper", 1.5D, 0D), 10D).damage()).isCloseTo(13D, within(1.0E-9D));
  }

  @Test
  void enchantingWithoutAHeadMakesNoBane() {
    bench.ability("enchanting", "hunter", AbilitySlot.FIRST, 3);

    bench.player.holding(enchantAtTable(FakeItem.tool("iron_sword", 250)));

    assertThat(Moves.hit(bench, bench.player, TestMob.spawn(bench.platform, "zombie", 1.5D, 0D), 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private ItemRef enchantAtTable(ItemRef weapon) {
    FakeInventory table = new FakeInventory();
    table.setItem(0, weapon);
    bench.player.openMenu(table, Moves.table(bench).location());
    Moves.enchant(bench, weapon, 0, 5, Map.of(Id.minecraft("sharpness"), 1));
    bench.advance(2);
    bench.player.openMenu(null, null);
    return table.item(0);
  }
}
