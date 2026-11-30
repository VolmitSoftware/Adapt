package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingProvisioner;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Herbalism, second ability: Homegrown Portions rolls Provisioner again for your own crops. */
class HomegrownPortionsTest {
  private static final Id BREAD = Id.minecraft("bread");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void breadFromYourWheatGetsASecondPortion() {
    HomegrownPortions portions = craft.ability(AbilitySlot.SECOND, 1, HomegrownPortions.class);
    portions.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("crafting", "crafting/provisioner", 1, CraftingProvisioner.class);
    ItemRef wheat = harvest();

    craft.craft(CraftingBench.item("bread"), BREAD, wheat, wheat, wheat);

    assertThat(craft.bench.count(BREAD)).isEqualTo(1);
  }

  @Test
  void breadFromBoughtWheatGetsNothing() {
    HomegrownPortions portions = craft.ability(AbilitySlot.SECOND, 1, HomegrownPortions.class);
    portions.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("crafting", "crafting/provisioner", 1, CraftingProvisioner.class);
    ItemRef wheat = CraftingBench.item("wheat");

    craft.craft(CraftingBench.item("bread"), BREAD, wheat, wheat, wheat);

    assertThat(craft.bench.count(BREAD)).isZero();
  }

  @Test
  void theLevelChanceGatesTheSecondRoll() {
    HomegrownPortions portions = craft.ability(AbilitySlot.SECOND, 3, HomegrownPortions.class);
    portions.getConfig().chanceByLevel = new double[]{1D, 1D, 0D};
    ItemRef wheat = harvest();

    craft.craft(CraftingBench.item("bread"), BREAD, wheat, wheat, wheat);

    assertThat(craft.bench.count(BREAD)).isZero();
  }

  private ItemRef harvest() {
    ItemEntityRef drop = craft.bench.world.dropItem(new Vec3(2D, 61D, 2D), CraftingBench.item("wheat", 3));
    craft.bench.adapt.post(new BlockDropItemEvent(craft.bench.player, craft.bench.world.blockAt(2, 61, 2),
        FakeBlockState.of("wheat").with("age", "7"), List.of(drop)));
    ItemRef wheat = drop.item();
    drop.remove();
    return wheat;
  }
}
