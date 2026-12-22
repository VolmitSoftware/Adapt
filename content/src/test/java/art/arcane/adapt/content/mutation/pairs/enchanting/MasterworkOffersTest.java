package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Crafting, second ability: Masterwork Offers boosts table offers on Masterwork gear. */
class MasterworkOffersTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void masterworkGearGainsFourPowerAtTheFirstLevel() {
    bench.ability("enchanting", "crafting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "crafting", AbilitySlot.SECOND, MasterworkOffers.class)).isNotNull();

    assertThat(cost(masterworked())).isEqualTo(9);
  }

  @Test
  void theTopLevelAddsTwelve() {
    bench.ability("enchanting", "crafting", AbilitySlot.SECOND, 3);

    assertThat(cost(masterworked())).isEqualTo(17);
  }

  @Test
  void plainGearGetsNothing() {
    bench.ability("enchanting", "crafting", AbilitySlot.SECOND, 3);

    assertThat(cost(FakeItem.tool("iron_pickaxe", 250))).isEqualTo(5);
  }

  @Test
  void theBoostShowsOnEveryPrepareAndOnlyTheEnchantStartsTheCooldown() {
    bench.ability("enchanting", "crafting", AbilitySlot.SECOND, 1);
    MasterworkOffers offers = bench.handler("enchanting", "crafting", AbilitySlot.SECOND, MasterworkOffers.class);
    PairCooldowns.set(offers, 60_000L);
    ItemRef gear = masterworked();

    assertThat(cost(gear)).isEqualTo(9);
    assertThat(cost(gear)).isEqualTo(9);
    assertThat(bench.ready(offers)).isTrue();
    enchant(gear);
    assertThat(bench.ready(offers)).isFalse();
  }

  @Test
  void anEnchantOfPlainGearStartsNoCooldown() {
    bench.ability("enchanting", "crafting", AbilitySlot.SECOND, 1);
    MasterworkOffers offers = bench.handler("enchanting", "crafting", AbilitySlot.SECOND, MasterworkOffers.class);
    PairCooldowns.set(offers, 60_000L);
    ItemRef gear = FakeItem.tool("iron_pickaxe", 250);

    assertThat(cost(gear)).isEqualTo(5);
    enchant(gear);
    assertThat(bench.ready(offers)).isTrue();
  }

  private ItemRef masterworked() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("crafting").getAdaptations()) {
      if (adaptation instanceof CraftingMasterwork masterwork) {
        return masterwork.apply(FakeItem.tool("iron_pickaxe", 250), new CraftingMasterwork.Bonus(0.2D, false));
      }
    }
    throw new IllegalStateException("Masterwork is not registered");
  }

  private int cost(ItemRef item) {
    return Moves.prepare(bench, item, new EnchantOffer(Id.minecraft("efficiency"), 1, 5)).offers().getFirst().cost();
  }

  private void enchant(ItemRef item) {
    Moves.enchant(bench, item, 0, 7, new HashMap<>(Map.of(Id.minecraft("efficiency"), 1)));
  }
}
