package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Crafting, third ability: Masterwork armor pays for intercepts. */
class ArmoredInterceptionTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillCrafting.class, "crafting", AbilitySlot.THIRD);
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
    wolf.setHealth(10D);
    FakeItem armor = FakeItem.tool("wolf_armor", 64);
    armor.data().set(CraftingMasterwork.MASTERWORK_KEY, (byte) 1);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(wolf.health()).isEqualTo(12D);
  }

  @Test
  void craftedWolfArmorCanComeOutMasterworkAndPay() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("crafting", GrandArtisan.class, 1);
    pets.bench.platform.items().durability("wolf_armor", 64);
    ItemRef armor = null;
    for (int i = 0; i < 60 && armor == null; i++) {
      ItemRef crafted = craft(FakeItem.tool("wolf_armor", 64));
      armor = CraftingMasterwork.bonus(crafted) == null ? null : crafted;
    }
    assertThat(armor).isNotNull();
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);
    wolf.setEquipment(EquipmentSlot.BODY, armor);

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(wolf.health()).isEqualTo(12D);
  }

  @Test
  void plainArmorDoesNotPay() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);
    wolf.setEquipment(EquipmentSlot.BODY, FakeItem.tool("wolf_armor", 64));

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  private ItemRef craft(ItemRef result) {
    CraftItemEvent event = new CraftItemEvent(pets.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft("wolf_armor"), CraftItemEvent.RecipeKind.SHAPED,
        List.of());
    return pets.bench.adapt.post(event).currentItem();
  }

  private EntityDamageByEntityEvent shot(PetMob shooter, boolean taken) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 6D, 62D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    EntityDamageByEntityEvent e = new EntityDamageByEntityEvent(pets.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY);
    e.setCancelled(taken);
    return pets.bench.adapt.post(e);
  }
}
