package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Discovery, second ability: Sunken Relics adds relics to sunken containers. */
class SunkenRelicsTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSunkenChestHoldsARelic() {
    SunkenRelics ability = sea.ability(AbilitySlot.SECOND, 1, SunkenRelics.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeContainer inventory = chest(true);

    open(inventory);

    assertThat(inventory.contents()).anyMatch((ItemRef item) -> item != null && !item.isEmpty());
  }

  @Test
  void aDryChestHoldsNothingNew() {
    SunkenRelics ability = sea.ability(AbilitySlot.SECOND, 3, SunkenRelics.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeContainer inventory = chest(false);

    open(inventory);

    assertThat(inventory.contents()).allMatch((ItemRef item) -> item == null || item.isEmpty());
  }

  private FakeContainer chest(boolean submerged) {
    BlockPos pos = new BlockPos(3, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("chest"));
    sea.bench.world.blockEntity(pos);
    if (submerged) {
      sea.bench.world.set(new BlockPos(3, SignatureBench.Y + 1, 0), FakeBlockState.of("water"));
    }
    FakeContainer inventory = new FakeContainer(27);
    sea.bench.world.blockInventory(pos, inventory);
    return inventory;
  }

  private void open(FakeContainer inventory) {
    sea.bench.adapt.post(new InventoryOpenEvent(sea.bench.player, InventoryKind.CHEST, inventory,
        sea.bench.world.blockAt(new BlockPos(3, SignatureBench.Y, 0)), null));
  }
}
