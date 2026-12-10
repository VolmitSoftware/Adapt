package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Rift, third ability: Void-Stitched Armor lends Void Skin a pearl paid from Masterwork. */
class VoidStitchedArmorTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void noLentPearlIsLeftBehind() {
    craft.ability(AbilitySlot.THIRD, 1, VoidStitchedArmor.class);
    craft.learn("rift", "rift/void_skin", 1, RiftVoidSkin.class);
    CraftingMasterwork masterwork = craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);
    ItemRef pick = masterwork.apply(FakeItem.tool("iron_pickaxe", 250), new CraftingMasterwork.Bonus(0.2D, false));
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, pick);
    craft.bench.player.setHealth(1D);

    craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 50D,
        FinalDamage.IDENTITY));

    assertThat(craft.bench.count(Id.minecraft("ender_pearl"))).isZero();
  }

  @Test
  void aSaveOnTheLentPearlIsPaidFromTheMasterworkBonus() {
    craft.ability(AbilitySlot.THIRD, 1, VoidStitchedArmor.class);
    craft.learn("rift", "rift/void_skin", 1, RiftVoidSkin.class);
    CraftingMasterwork masterwork = craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);
    ItemRef chest = masterwork.apply(FakeItem.tool("iron_pickaxe", 250), new CraftingMasterwork.Bonus(0.2D, false));
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, chest);
    craft.bench.player.setHealth(1D);
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        craft.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }

    EntityDamageEvent hit = craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.MAGIC,
        Id.minecraft("magic"), 50D, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(craft.bench.count(Id.minecraft("ender_pearl"))).isZero();
    assertThat(CraftingMasterwork.bonus(craft.bench.player.inventory().armor(EquipmentSlot.CHEST)).durabilityShare())
        .isCloseTo(0.12D, within(0.01D));
  }

  @Test
  void withoutMasterworkArmorNoPearlIsLent() {
    craft.ability(AbilitySlot.THIRD, 3, VoidStitchedArmor.class);
    craft.learn("rift", "rift/void_skin", 1, RiftVoidSkin.class);
    craft.bench.player.setHealth(1D);

    craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 50D,
        FinalDamage.IDENTITY));

    assertThat(craft.bench.count(Id.minecraft("ender_pearl"))).isZero();
  }

  @Test
  void aSpentLoanBurnsPartOfTheBonus() {
    VoidStitchedArmor armor = craft.ability(AbilitySlot.THIRD, 1, VoidStitchedArmor.class);
    CraftingMasterwork masterwork = craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);
    ItemRef pick = masterwork.apply(FakeItem.tool("iron_pickaxe", 250), new CraftingMasterwork.Bonus(0.2D, false));
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, pick);

    assertThat(armor.pay(craft.bench.player, EquipmentSlot.CHEST, 1)).isTrue();

    assertThat(CraftingMasterwork.bonus(craft.bench.player.inventory().armor(EquipmentSlot.CHEST)).durabilityShare())
        .isCloseTo(0.12D, within(0.01D));
  }
}
