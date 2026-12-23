package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Brewing, third ability: Steeped Lining gives a steeped piece's effect while it is worn. */
class SteepedLiningTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final DataKey<String> STORE = DataKey.adapt("steeped_store", DataCodecs.STRING);

  @TempDir
  Path data;

  private CraftingBench craft;
  private SteepedLining lining;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void steepingStoresTwiceThePotionsFullLengthAtTheFirstLevel() {
    learn(1);

    ItemRef piece = steep(chestplate(), "speed", 1800, 0);

    assertThat(store(piece)).isEqualTo(3600);
    assertThat(String.join("|", piece.lore())).contains("Speed I");
  }

  @Test
  void theTopLevelStoresFourTimesAndAScalesWithLevel() {
    learn(3);

    assertThat(store(steep(chestplate(), "speed", 1800, 0))).isEqualTo(7200);
  }

  @Test
  void aWornPieceGivesItsEffectAtTheStoredLevelWithoutDrinking() {
    learn(1);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, steep(chestplate(), "strength", 1800, 1));

    pass();

    EffectInstance strength = craft.bench.player.effect(STRENGTH);
    assertThat(strength.amplifier()).isEqualTo(1);
    assertThat(strength.durationTicks()).isEqualTo(600);
  }

  @Test
  void theStoreDrainsOnlyWhileThePieceIsWorn() {
    learn(1);
    ItemRef piece = steep(chestplate(), "speed", 1800, 0);
    craft.bench.player.inventory().addItem(piece);
    pass();
    assertThat(store(piece)).isEqualTo(3600);

    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, piece);
    long until = System.currentTimeMillis() + 120L;
    while (System.currentTimeMillis() < until) {
      Thread.onSpinWait();
    }
    pass();

    assertThat(store(craft.bench.player.inventory().armor(EquipmentSlot.CHEST))).isLessThan(3600);
  }

  @Test
  void anEffectRenewsOnlyWhenItDropsUnderTenSeconds() {
    learn(1);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, steep(chestplate(), "regeneration", 1800, 0));
    pass();
    craft.bench.player.setEffectDuration(REGENERATION, 500);

    pass();
    assertThat(craft.bench.player.effect(REGENERATION).durationTicks()).isEqualTo(500);
    craft.bench.player.setEffectDuration(REGENERATION, 150);
    pass();

    assertThat(craft.bench.player.effect(REGENERATION).durationTicks()).isEqualTo(600);
    assertThat(craft.bench.player.effect(REGENERATION).amplifier()).isZero();
  }

  @Test
  void theSameEffectOnTwoPiecesGivesOneEffectAndDrainsOnlyTheFirst() {
    learn(1);
    ItemRef helmet = steep(FakeItem.tool("iron_helmet", 165), "speed", 1800, 0);
    ItemRef chest = steep(chestplate(), "speed", 1800, 0);
    craft.bench.player.inventory().setArmor(EquipmentSlot.HEAD, helmet);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, chest);

    pass();

    assertThat(craft.bench.player.effects()).hasSize(1);
    assertThat(store(craft.bench.player.inventory().armor(EquipmentSlot.HEAD))).isLessThan(3600);
    assertThat(store(craft.bench.player.inventory().armor(EquipmentSlot.CHEST))).isEqualTo(3600);
  }

  @Test
  void steepingAgainTopsUpToThreePotionsWorth() {
    learn(1);
    ItemRef piece = steep(chestplate(), "speed", 1800, 0);
    piece = steep(piece, "speed", 1800, 0);
    piece = steep(piece, "speed", 1800, 0);
    assertThat(store(piece)).isEqualTo(10800);

    assertThat(craft.prepare(CraftingBench.item("leather_chestplate"), SteepedLining.RECIPE, piece, Potions.of("speed", 1800))
        .result().isEmpty()).isTrue();
  }

  @Test
  void aPieceHoldsOneEffectAtATime() {
    learn(1);
    ItemRef piece = steep(chestplate(), "speed", 1800, 0);

    assertThat(craft.prepare(CraftingBench.item("leather_chestplate"), SteepedLining.RECIPE, piece, Potions.of("haste", 1800))
        .result().isEmpty()).isTrue();
  }

  @Test
  void theTableRefusesEveryEffectOffTheAllowList() {
    learn(3);

    for (String refused : List.of("absorption", "health_boost", "saturation", "invisibility", "instant_health", "poison",
        "slowness", "weakness")) {
      assertThat(refusal(Potions.of(refused, 900))).as(refused).isTrue();
    }
    assertThat(refusal(Potions.of(Id.adapt("custom_brew"), 900, 0, "potion"))).isTrue();
  }

  @Test
  void levelCapsHoldAtBeaconStrength() {
    learn(3);

    assertThat(refusal(Potions.of("resistance", 900, 1))).isTrue();
    assertThat(refusal(Potions.of("regeneration", 900, 1))).isTrue();
    assertThat(refusal(Potions.of("speed", 900, 2))).isTrue();
    assertThat(refusal(Potions.of("speed", 900, 1))).isFalse();
    assertThat(refusal(Potions.of("resistance", 900, 0))).isFalse();
  }

  @Test
  void steepingPlaysItsOwnCue() {
    learn(1);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.STEEPED_LINING);

    craft.craft(CraftingBench.item("leather_chestplate"), SteepedLining.RECIPE, chestplate(), Potions.of("speed", 1800));

    assertThat(cues).hasSize(1);
  }

  @Test
  void theCraftWorksWhenTheTableMatchedInfusedGearsRecipe() {
    learn(1);
    Id other = Id.adapt("brewing-infused-gear-one");
    ItemRef shown = CraftingBench.item("chainmail_chestplate");

    assertThat(store(craft.prepare(shown, other, chestplate(), Potions.of("speed", 1800)).result())).isEqualTo(3600);
    CraftItemEvent taken = craft.craft(shown, other, chestplate(), Potions.of("speed", 1800));

    assertThat(taken.isCancelled()).isFalse();
    assertThat(store(taken.currentItem())).isEqualTo(3600);
  }

  @Test
  void anotherAbilitysRecipeStaysRefusedWithoutThisOne() {
    craft.mutateOnly();
    Id other = Id.adapt("brewing-infused-gear-one");
    ItemRef shown = CraftingBench.item("chainmail_chestplate");

    assertThat(craft.prepare(shown, other, chestplate(), Potions.of("speed", 1800)).result().isEmpty()).isTrue();
    assertThat(craft.craft(shown, other, chestplate(), Potions.of("speed", 1800)).isCancelled()).isTrue();
  }

  private void learn(int level) {
    lining = craft.ability(AbilitySlot.THIRD, level, SteepedLining.class);
  }

  private void pass() {
    lining.onTick();
    craft.bench.advance(1);
  }

  private boolean refusal(ItemRef potion) {
    return craft.prepare(CraftingBench.item("leather_chestplate"), SteepedLining.RECIPE, chestplate(), potion).result().isEmpty();
  }

  private ItemRef steep(ItemRef armor, String effect, int ticks, int amplifier) {
    return craft.prepare(CraftingBench.item("leather_chestplate"), SteepedLining.RECIPE, armor, Potions.of(effect, ticks, amplifier))
        .result();
  }

  private static ItemRef chestplate() {
    return FakeItem.tool("iron_chestplate", 240);
  }

  private static int store(ItemRef piece) {
    return Integer.parseInt(piece.data().get(STORE).split(";")[2]);
  }
}
