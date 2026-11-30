package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Pickaxe, second ability: Salvaged Enchant saves an enchantment from a breaking pickaxe. */
class SalvagedEnchantTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theTopLevelAlwaysSavesABookFromABreakingPickaxe() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.SECOND, 3);
    assertThat(bench.handler("enchanting", "pickaxe", AbilitySlot.SECOND, SalvagedEnchant.class)).isNotNull();

    wear(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 4));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isEqualTo(1);
    assertThat(bench.world.items().getFirst().item().storedEnchantments()).containsEntry(Id.minecraft("efficiency"), 4);
  }

  @Test
  void aCurseIsNeverSaved() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.SECOND, 3);

    wear(FakeItem.tool("iron_pickaxe", 250).enchant("vanishing_curse", 1));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }

  @Test
  void otherToolsBreakWithoutABook() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.SECOND, 3);

    wear(FakeItem.tool("iron_axe", 250).enchant("efficiency", 4));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }

  @Test
  void theBookIsSavedFromTheLastDurabilityPointEvenWhenTheBreakReportsAnEmptyStack() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.SECOND, 3);

    wear(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 3));
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.empty()));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isEqualTo(1);
  }

  @Test
  void aPickaxeWithDurabilityLeftSavesNothing() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.SECOND, 3);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 3);
    pickaxe.setDamage(100);

    bench.adapt.post(new PlayerItemDamageEvent(bench.player, pickaxe, 1, 1));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }

  private void wear(FakeItem tool) {
    tool.setDamage(249);
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, tool, 1, 1));
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, tool));
  }
}
