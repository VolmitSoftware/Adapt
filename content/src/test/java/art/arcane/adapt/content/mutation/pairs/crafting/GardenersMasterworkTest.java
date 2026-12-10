package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Herbalism, first ability: Gardener's Masterwork widens Harvest and Replant. */
class GardenersMasterworkTest {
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
  void craftedHoesCanRollReach() {
    GardenersMasterwork gardener = craft.ability(AbilitySlot.FIRST, 1, GardenersMasterwork.class);
    gardener.getConfig().reachChanceByLevel = new double[]{1D, 1D, 1D};

    ItemRef hoe = craft.craft(FakeItem.tool("iron_hoe", 250), Id.minecraft("iron_hoe")).currentItem();

    assertThat(hoe.isSimilar(FakeItem.tool("iron_hoe", 250))).isFalse();
  }

  @Test
  void aTopRollHoeHarvestsTheWholeFiveByFive() {
    GardenersMasterwork gardener = craft.ability(AbilitySlot.FIRST, 3, GardenersMasterwork.class);
    gardener.getConfig().reachChanceByLevel = new double[]{1D, 1D, 1D};
    gardener.getConfig().topRollChance = 1D;
    craft.learn("herbalism", "herbalism/replant", 1, HerbalismReplant.class);
    ItemRef hoe = craft.craft(FakeItem.tool("iron_hoe", 250), Id.minecraft("iron_hoe")).currentItem();
    plantRipeField();

    harvestCenter(hoe);

    assertThat(ripeOuterRing()).isZero();
  }

  @Test
  void theReachTakesTheNeighboursWhileTheHoeIsOnHarvestMoonsCooldown() {
    GardenersMasterwork gardener = craft.ability(AbilitySlot.FIRST, 1, GardenersMasterwork.class);
    gardener.getConfig().reachChanceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("herbalism", "herbalism/replant", 1, HerbalismReplant.class);
    ItemRef hoe = craft.craft(FakeItem.tool("iron_hoe", 250), Id.minecraft("iron_hoe")).currentItem();
    plantRipeField();
    craft.bench.player.setCooldown(Id.minecraft("iron_hoe"), 200);

    harvestCenter(hoe);

    assertThat(craft.bench.world.blockAt(0, 61, 3).state().age()).isEqualTo(7);
    assertThat(craft.bench.world.blockAt(1, 61, 3).state().age()).isNotEqualTo(7);
  }

  @Test
  void withoutHarvestAndReplantTheReachHoeTakesNothing() {
    GardenersMasterwork gardener = craft.ability(AbilitySlot.FIRST, 3, GardenersMasterwork.class);
    gardener.getConfig().reachChanceByLevel = new double[]{1D, 1D, 1D};
    gardener.getConfig().topRollChance = 1D;
    ItemRef hoe = craft.craft(FakeItem.tool("iron_hoe", 250), Id.minecraft("iron_hoe")).currentItem();
    plantRipeField();

    harvestCenter(hoe);

    assertThat(ripeOuterRing()).isEqualTo(16);
  }

  private void plantRipeField() {
    for (int x = -2; x <= 2; x++) {
      for (int z = 1; z <= 5; z++) {
        craft.bench.world.set(new BlockPos(x, 61, z), FakeBlockState.of("wheat").with("age", "7"));
        craft.bench.world.set(new BlockPos(x, 60, z), FakeBlockState.of("farmland"));
      }
    }
  }

  private void harvestCenter(ItemRef hoe) {
    craft.bench.player.holding(hoe);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        hoe, craft.bench.world.blockAt(0, 61, 3), null, null, null, null));
    craft.bench.advance(10);
  }

  private int ripeOuterRing() {
    int ripe = 0;
    for (int x = -2; x <= 2; x++) {
      for (int z = 1; z <= 5; z++) {
        if (Math.abs(x) == 2 || Math.abs(z - 3) == 2) {
          ripe += craft.bench.world.blockAt(x, 61, z).state().age() == 7 ? 1 : 0;
        }
      }
    }
    return ripe;
  }
}
