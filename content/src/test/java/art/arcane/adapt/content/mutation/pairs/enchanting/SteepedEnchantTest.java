package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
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

/** Enchanting leading Brewing, first ability: Steeped Enchant soaks a potion into an enchanted item. */
class SteepedEnchantTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void theSoakedSwordGivesItsEffectWhileHeld() throws InterruptedException {
    bench.ability("enchanting", "brewing", AbilitySlot.FIRST, 1);
    SteepedEnchant steeped = bench.handler("enchanting", "brewing", AbilitySlot.FIRST, SteepedEnchant.class);
    steeped.setInterval(50L);
    bench.player.inventory().setOffHand(potion());

    ItemRef sword = enchantAtTable(FakeItem.tool("iron_sword", 250));
    bench.player.holding(sword);

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
    long until = System.currentTimeMillis() + 5_000L;
    while (!bench.player.hasEffect(SPEED) && System.currentTimeMillis() < until) {
      bench.advance(1);
      Thread.sleep(10L);
    }
    assertThat(bench.player.hasEffect(SPEED)).isTrue();
  }

  @Test
  void theTopLevelSoaksTheItemToo() {
    bench.ability("enchanting", "brewing", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(potion());

    enchantAtTable(FakeItem.tool("iron_sword", 250));

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void enchantingWithoutAPotionSoaksNothing() {
    bench.ability("enchanting", "brewing", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(FakeItem.of("torch"));

    enchantAtTable(FakeItem.tool("iron_sword", 250));

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("torch"));
  }

  private static ItemRef potion() {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(SPEED, 3600, 0))));
    return potion;
  }

  private ItemRef enchantAtTable(ItemRef item) {
    FakeInventory table = new FakeInventory();
    table.setItem(0, item);
    bench.player.openMenu(table, Moves.table(bench).location());
    Moves.enchant(bench, item, 0, 5, Map.of(Id.minecraft("sharpness"), 1));
    bench.advance(2);
    bench.player.openMenu(null, null);
    return table.item(0);
  }
}
