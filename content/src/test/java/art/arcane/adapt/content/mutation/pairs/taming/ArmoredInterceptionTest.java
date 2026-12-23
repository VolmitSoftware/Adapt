package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Crafting, third ability: Masterwork armor pays for intercepts. */
class ArmoredInterceptionTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillCrafting.class, "crafting", AbilitySlot.THIRD);
    pets.bench.platform.items().durability("wolf_armor", 64);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetInMasterworkArmorSpendsDurabilityInsteadOfHealth() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    FakeItem armor = FakeItem.tool("wolf_armor", 64);
    armor.data().set(CraftingMasterwork.MASTERWORK_KEY, (byte) 1);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(wolf.equipment(EquipmentSlot.BODY).damage()).isEqualTo(10);
  }

  @Test
  void craftedWolfArmorCanComeOutMasterworkAndPay() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("crafting", GrandArtisan.class, 1);
    ItemRef armor = null;
    for (int i = 0; i < 60 && armor == null; i++) {
      ItemRef crafted = craft(FakeItem.tool("wolf_armor", 64));
      armor = CraftingMasterwork.bonus(crafted) == null ? null : crafted;
    }
    assertThat(armor).isNotNull();
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isEqualTo(10D);
    assertThat(wolf.equipment(EquipmentSlot.BODY).damage()).isEqualTo(10);
  }

  @Test
  void plainArmorDoesNotPay() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);
    wolf.setEquipment(EquipmentSlot.BODY, FakeItem.tool("wolf_armor", 64));

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isEqualTo(8D);
  }

  @Test
  void strippedMasterworkCannotPayForAnIntercept() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    FakeItem armor = FakeItem.tool("wolf_armor", 64);
    armor.data().set(CraftingMasterwork.MASTERWORK_KEY, (byte) 8);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isEqualTo(18D);
    assertThat(armor.damage()).isZero();
  }

  @Test
  void boltKeepsTheCatchButCannotInjureTheArmoredPetLater() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    FakeItem armor = FakeItem.tool("wolf_armor", 64);
    armor.data().set(CraftingMasterwork.MASTERWORK_KEY, (byte) 1);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    assertThat(pets.incomingBolt(pets.enemy("skeleton", 8.5D, 0.5D))).isZero();
    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(armor.damage()).isEqualTo(6);
  }

  private ItemRef craft(ItemRef result) {
    CraftItemEvent event = new CraftItemEvent(pets.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft("wolf_armor"), CraftItemEvent.RecipeKind.SHAPED,
        List.of());
    return pets.bench.adapt.post(event).currentItem();
  }
}
