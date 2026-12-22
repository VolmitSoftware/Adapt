package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Trag'oul, first ability: Blood Set Craft spends kept globes on gear crafts. */
class BloodSetCraftTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aBloodGlobeMakesTheTopLevelCraftMasterwork() {
    craft.ability(AbilitySlot.FIRST, 3, BloodSetCraft.class);
    craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);
    craft.bench.player.inventory().setOffHand(Globes.create(true));

    ItemRef made = pickaxe();

    assertThat(Forging.isMasterwork(made)).isTrue();
    assertThat(craft.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aBoneGlobeHandsBackOneOfEachInput() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));

    pickaxe();

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("stick"))).isEqualTo(1);
  }

  @Test
  void aBoneGlobeNeverHandsBackTheGearARepairCarriesForward() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));
    FakeItem worn = FakeItem.tool("iron_pickaxe", 250);
    worn.setDamage(200);
    FakeItem other = FakeItem.tool("iron_pickaxe", 250);
    other.setDamage(150);

    craft.take(FakeItem.tool("iron_pickaxe", 250), Id.minecraft("repair_item"), worn, other);

    assertThat(craft.bench.count(Id.minecraft("iron_pickaxe"))).isZero();
  }

  @Test
  void aBoneGlobeOnAMendedPieceHandsBackOnlyTheBone() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));
    FakeItem worn = FakeItem.tool("netherite_chestplate", 592);
    worn.setDamage(100);

    craft.take(FakeItem.tool("netherite_chestplate", 592), Id.adapt("crafting-ossuary-repair"), worn,
        CraftingBench.item("bone"));

    assertThat(craft.bench.count(Id.minecraft("netherite_chestplate"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(1);
  }

  @Test
  void sneakingOverABoneHarvestBloodGlobeKeepsItInTheOffHand() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    FakeItemEntity globe = harvested(true);
    craft.bench.player.setSneaking(true);

    EntityPickupItemEvent pickup = craft.bench.adapt.post(new EntityPickupItemEvent(craft.bench.player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    assertThat(globe.isValid()).isFalse();
    assertThat(Globes.blood(craft.bench.player.inventory().offHand())).isTrue();
  }

  @Test
  void walkingOverABloodGlobeLeavesItToBoneHarvest() {
    craft.ability(AbilitySlot.FIRST, 3, BloodSetCraft.class);
    FakeItemEntity globe = harvested(true);

    craft.bench.adapt.post(new EntityPickupItemEvent(craft.bench.player, globe, 0));

    assertThat(globe.isValid()).isTrue();
    assertThat(craft.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aBoneGlobeOnTheGroundIsNotKept() {
    craft.ability(AbilitySlot.FIRST, 3, BloodSetCraft.class);
    FakeItemEntity globe = harvested(false);
    craft.bench.player.setSneaking(true);

    craft.bench.adapt.post(new EntityPickupItemEvent(craft.bench.player, globe, 0));

    assertThat(globe.isValid()).isTrue();
  }

  @Test
  void aCancelledCraftReturnsTheGlobeToItsSlot() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setItem(12, Globes.create(false));

    craft.craft(FakeItem.tool("iron_pickaxe", 250), Id.minecraft("iron_pickaxe"),
        CraftingBench.item("iron_ingot"), CraftingBench.item("stick")).setCancelled(true);
    craft.bench.advance(1);

    assertThat(Globes.blood(craft.bench.player.inventory().item(12))).isFalse();
    assertThat(craft.bench.player.inventory().item(12).amount()).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("stick"))).isZero();
  }

  @Test
  void aCancelledCraftReturnsTheOffHandGlobe() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));

    craft.craft(FakeItem.tool("iron_pickaxe", 250), Id.minecraft("iron_pickaxe"),
        CraftingBench.item("iron_ingot"), CraftingBench.item("stick")).setCancelled(true);
    craft.bench.advance(1);

    assertThat(Globes.blood(craft.bench.player.inventory().offHand())).isFalse();
  }

  @Test
  void aBloodGlobeInTheInventoryMakesTheTopLevelIronPickaxeMasterwork() {
    craft.ability(AbilitySlot.FIRST, 3, BloodSetCraft.class);
    craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);
    craft.bench.player.inventory().setItem(12, Globes.create(true));

    ItemRef made = pickaxe();

    assertThat(Forging.isMasterwork(made)).isTrue();
    assertThat(craft.bench.player.inventory().item(12).isEmpty()).isTrue();
  }

  @Test
  void aBoneGlobeFromTheCompactorInTheInventoryHandsBackOneOfEachInputOnADiamondChestplate() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setItem(12, Globes.create(false));

    craft.take(FakeItem.tool("diamond_chestplate", 528), Id.minecraft("diamond_chestplate"),
        CraftingBench.item("diamond"), CraftingBench.item("diamond"), CraftingBench.item("diamond"),
        CraftingBench.item("diamond"), CraftingBench.item("diamond"), CraftingBench.item("diamond"),
        CraftingBench.item("diamond"), CraftingBench.item("diamond"));

    assertThat(craft.bench.count(Id.minecraft("diamond"))).isEqualTo(1);
    assertThat(craft.bench.player.inventory().item(12).isEmpty()).isTrue();
  }

  @Test
  void aWoodenPickaxeLeavesAnInventoryGlobeAlone() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setItem(12, Globes.create(false));

    craft.take(FakeItem.tool("wooden_pickaxe", 59), Id.minecraft("wooden_pickaxe"), CraftingBench.item("oak_planks"),
        CraftingBench.item("oak_planks"), CraftingBench.item("oak_planks"), CraftingBench.item("stick"),
        CraftingBench.item("stick"));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isZero();
    assertThat(Globes.blood(craft.bench.player.inventory().item(12))).isFalse();
  }

  @Test
  void anOffHandGlobeIsStillSpentOnAStoneSword() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));

    craft.take(FakeItem.tool("stone_sword", 131), Id.minecraft("stone_sword"), CraftingBench.item("cobblestone"),
        CraftingBench.item("cobblestone"), CraftingBench.item("stick"));

    assertThat(craft.bench.count(Id.minecraft("cobblestone"))).isEqualTo(1);
    assertThat(craft.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theOffHandGlobeIsSpentBeforeAnInventoryGlobe() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setOffHand(Globes.create(false));
    craft.bench.player.inventory().setItem(12, Globes.create(false));

    pickaxe();

    assertThat(craft.bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(Globes.blood(craft.bench.player.inventory().item(12))).isFalse();
  }

  @Test
  void aMissedRollKeepsTheGlobe() {
    craft.ability(AbilitySlot.FIRST, 1, BloodSetCraft.class);
    craft.bench.player.inventory().setItem(12, Globes.create(true));

    ItemRef made = pickaxe();

    assertThat(Forging.isMasterwork(made)).isFalse();
    assertThat(Globes.blood(craft.bench.player.inventory().item(12))).isTrue();
  }

  @Test
  void withoutAGlobeNothingChanges() {
    craft.ability(AbilitySlot.FIRST, 3, BloodSetCraft.class);

    pickaxe();

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  /** A Bone Harvest globe lying at the player's feet. */
  private FakeItemEntity harvested(boolean blood) {
    FakeItemEntity globe = craft.bench.world.add(new FakeItemEntity(new Loc(craft.bench.world, 0.5D, SignatureBench.Y, 0.5D),
        TragoulBoneHarvest.globe(blood)));
    globe.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);
    return globe;
  }

  private ItemRef pickaxe() {
    return craft.take(FakeItem.tool("iron_pickaxe", 250), Id.minecraft("iron_pickaxe"), CraftingBench.item("iron_ingot"),
        CraftingBench.item("iron_ingot"), CraftingBench.item("iron_ingot"), CraftingBench.item("stick"),
        CraftingBench.item("stick"));
  }
}
