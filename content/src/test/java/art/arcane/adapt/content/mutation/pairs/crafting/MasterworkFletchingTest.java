package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Ranged, first ability: Masterwork Fletching rolls arrows and speeds Masterwork ones. */
class MasterworkFletchingTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void craftedArrowsRollMasterworkAndSaySoInTheirLore() {
    craft.ability(AbilitySlot.FIRST, 1, MasterworkFletching.class);
    craft.learn("crafting", "crafting/masterwork", 5, CraftingMasterwork.class);

    int rolled = 0;
    for (int batch = 0; batch < 40; batch++) {
      ItemRef arrows = craft.craft(CraftingBench.item("arrow", 4), Id.minecraft("arrow")).currentItem();
      if (Forging.isMasterwork(arrows)) {
        rolled++;
        assertThat(arrows.lore()).anyMatch((String line) -> line.contains("+10%"));
      }
    }

    assertThat(rolled).isPositive();
  }

  @Test
  void aMasterworkArrowFliesFasterAndPiercesAtTheTopLevel() {
    craft.ability(AbilitySlot.FIRST, 3, MasterworkFletching.class);

    FakeProjectile arrow = shoot(Forging.mark(CraftingBench.item("arrow"), 20));

    assertThat(arrow.velocity().length()).isCloseTo(1.3D, within(1.0E-6D));
    assertThat(arrow.pierceLevel()).isEqualTo(1);
  }

  @Test
  void aPlainArrowFliesAsUsual() {
    craft.ability(AbilitySlot.FIRST, 3, MasterworkFletching.class);

    assertThat(shoot(CraftingBench.item("arrow")).velocity().length()).isCloseTo(1D, within(1.0E-6D));
  }

  private FakeProjectile shoot(ItemRef consumable) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(craft.bench.world, 0.5D, 62D, 0.5D));
    arrow.setVelocity(new Vec3(0D, 0D, 1D));
    craft.bench.adapt.post(new EntityShootBowEvent(craft.bench.player, FakeItem.tool("bow", 384), consumable, arrow,
        Hand.MAIN_HAND, 1F, true));
    return arrow;
  }
}
