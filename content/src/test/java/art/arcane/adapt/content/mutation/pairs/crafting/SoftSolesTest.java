package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthTrapSense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, second ability: Soft Soles keeps sculk from hearing you in boots you crafted. */
class SoftSolesTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSensorDoesNotHearYourStepsInYourBoots() {
    craft.ability(AbilitySlot.SECOND, 1, SoftSoles.class);
    craft.learn("stealth", "stealth/trap_sense", 1, StealthTrapSense.class);
    wearCraftedBoots();

    assertThat(vibration("step").isCancelled()).isTrue();
  }

  @Test
  void landingsAreHushedFromTheSecondLevel() {
    craft.ability(AbilitySlot.SECOND, 1, SoftSoles.class);
    craft.learn("stealth", "stealth/trap_sense", 1, StealthTrapSense.class);
    wearCraftedBoots();

    assertThat(vibration("hit_ground").isCancelled()).isFalse();
  }

  @Test
  void eatingIsHushedAtTheTopLevel() {
    craft.ability(AbilitySlot.SECOND, 3, SoftSoles.class);
    craft.learn("stealth", "stealth/trap_sense", 1, StealthTrapSense.class);
    wearCraftedBoots();

    assertThat(vibration("eat").isCancelled()).isTrue();
  }

  @Test
  void bootsYouDidNotCraftAreNotSoft() {
    craft.ability(AbilitySlot.SECOND, 3, SoftSoles.class);
    craft.learn("stealth", "stealth/trap_sense", 1, StealthTrapSense.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.tool("leather_boots", 65));

    assertThat(vibration("step").isCancelled()).isFalse();
  }

  private void wearCraftedBoots() {
    ItemRef boots = craft.prepare(FakeItem.tool("leather_boots", 65), Id.minecraft("leather_boots")).result();
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
  }

  private BlockReceiveGameEvent vibration(String event) {
    craft.bench.world.set(3, SignatureBench.Y, 0, "sculk_sensor");
    return craft.bench.adapt.post(new BlockReceiveGameEvent(craft.bench.world.blockAt(3, SignatureBench.Y, 0),
        Id.minecraft(event), craft.bench.player));
  }
}
