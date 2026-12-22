package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Crafting, third ability: Stolen Pattern lifts the cut of a mob's armor, and your next gear craft of that material gives some back. */
class StolenPatternTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anIronHelmetZombieGivesBackIronOnAnIronPickaxe() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(2);
  }

  @Test
  void theBestArmorMaterialIsTaken() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.FEET, "iron_boots");
    wear(zombie, EquipmentSlot.HEAD, "diamond_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
    pickaxe("diamond");

    assertThat(bench.count(Id.minecraft("diamond"))).isEqualTo(2);
  }

  @Test
  void aLiftedPatternPaysOnArmorToo() {
    learn(1);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.CHEST, "golden_chestplate");

    bench.kit.hit(bench.player, zombie, 4D, false);
    craft("golden_chestplate", repeat("gold_ingot", 8));

    assertThat(bench.count(Id.minecraft("gold_ingot"))).isEqualTo(2);
  }

  @Test
  void pickedUpArmorLiftsNothing() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "diamond_helmet");
    zombie.setEquipmentDropChance(EquipmentSlot.HEAD, 2F);

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("diamond");

    assertThat(bench.count(Id.minecraft("diamond"))).isZero();
  }

  @Test
  void anUnarmoredMobWithASwordLiftsNothing() {
    learn(3);
    StealthPairMob vindicator = zombie();
    vindicator.setEquipment(EquipmentSlot.MAIN_HAND, bench.platform.host().items().create(Id.minecraft("iron_sword")));

    bench.kit.hit(bench.player, vindicator, 4D, false);
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  @Test
  void aDisarmedMobStillLiftsFromItsArmor() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, bench.platform.host().items().empty());

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(2);
  }

  @Test
  void aStorageBlockCraftGivesNothingBack() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    craft("iron_block", repeat("iron_ingot", 9));
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(2);
  }

  @Test
  void aPatternIsSpentAfterOneCraft() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(2);
  }

  @Test
  void theSameMobCannotBeLiftedTwice() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");
    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(2);
  }

  @Test
  void aSeenHitLiftsNothing() {
    bench.ability("stealth", "crafting", AbilitySlot.THIRD, 3);
    bench.handler("stealth", "crafting", AbilitySlot.THIRD, StolenPattern.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    StealthPairMob zombie = PairTests.watcher(bench, 2D);
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");

    bench.kit.hit(bench.player, zombie, 4D, false);
    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  @Test
  void aCraftWithNoPatternGivesNothingBack() {
    bench.ability("stealth", "crafting", AbilitySlot.THIRD, 3);

    pickaxe("iron");

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  private void learn(int level) {
    bench.ability("stealth", "crafting", AbilitySlot.THIRD, level);
    bench.handler("stealth", "crafting", AbilitySlot.THIRD, StolenPattern.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    PairTests.unseen(bench);
  }

  private StealthPairMob zombie() {
    return StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D, "zombie");
  }

  private void wear(StealthPairMob mob, EquipmentSlot slot, String armor) {
    mob.setEquipment(slot, bench.platform.host().items().create(Id.minecraft(armor)));
  }

  private void pickaxe(String material) {
    String ingot = "iron".equals(material) ? "iron_ingot" : material;
    craft(material + "_pickaxe", ingot, ingot, ingot, "stick", "stick");
  }

  private static String[] repeat(String part, int count) {
    String[] parts = new String[count];
    java.util.Arrays.fill(parts, part);
    return parts;
  }

  private void craft(String result, String... parts) {
    ItemRef made = FakeItem.of(result);
    List<ItemRef> matrix = java.util.Arrays.stream(parts).<ItemRef>map(FakeItem::of).toList();
    bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, made, FakeItem.empty(), made.type(), CraftItemEvent.RecipeKind.SHAPED, matrix));
    bench.adapt.post(new ItemCraftedEvent(bench.player, made, null));
    bench.advance(1);
  }

  @Test
  void aLiftShowsTheThiefAloneTheArmorPeelingTowardThem() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");
    List<AdaptEffectEvent> lifts = StealthCueLog.cues(bench, "pattern_lift");

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(lifts).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.ATTACH);
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().id("armor", null)).isEqualTo(Id.minecraft("iron_helmet"));
      assertThat(event.args().vector("direction", Vec3.ZERO).x()).isCloseTo(-1D, within(1.0E-9D));
      assertThat(event.args().vector("at", Vec3.ZERO).x()).isLessThan(zombie.location().x());
    });
  }

  @Test
  void aRefundSparksAtTheTable() {
    learn(3);
    StealthPairMob zombie = zombie();
    wear(zombie, EquipmentSlot.HEAD, "iron_helmet");
    bench.kit.hit(bench.player, zombie, 4D, false);
    List<AdaptEffectEvent> refunds = StealthCueLog.cues(bench, "pattern_refund");

    pickaxe("iron");

    assertThat(refunds).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.CUE));
  }
}
