package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, first ability: Felt Lining hides you from mobs looking away. */
class FeltLiningTest {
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
  void twoLinedPiecesHideYouFromAMobFacingAwayAtTheTopLevel() {
    craft.ability(AbilitySlot.FIRST, 3, FeltLining.class);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
    wear(2);

    assertThat(target(0F).isCancelled()).isTrue();
  }

  @Test
  void aMobLookingAtYouStillSeesYou() {
    craft.ability(AbilitySlot.FIRST, 3, FeltLining.class);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
    wear(2);

    assertThat(target(180F).isCancelled()).isFalse();
  }

  @Test
  void theFirstLevelNeedsAFullSet() {
    craft.ability(AbilitySlot.FIRST, 1, FeltLining.class);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
    wear(3);

    assertThat(target(0F).isCancelled()).isFalse();
  }

  private void wear(int pieces) {
    EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    String[] types = {"leather_helmet", "leather_chestplate", "leather_leggings", "leather_boots"};
    for (int piece = 0; piece < pieces; piece++) {
      ItemRef lined = craft.prepare(FakeItem.tool(types[piece], 50), Id.minecraft(types[piece])).result();
      craft.bench.player.inventory().setArmor(slots[piece], lined);
    }
  }

  private EntityTargetEvent target(float yaw) {
    FakeLiving zombie = craft.bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(craft.bench.world, 0.5D, 61D, 6D, yaw, 0F)));
    return craft.bench.adapt.post(new EntityTargetEvent(zombie, craft.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
