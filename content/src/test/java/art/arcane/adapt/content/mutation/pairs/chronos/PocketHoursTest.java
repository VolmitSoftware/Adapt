package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Crafting, second ability: Pocket Hours keeps opened furnaces cooking faster. */
class PocketHoursTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anOpenedFurnaceCooksFasterWhileYouAreNear() {
    bench.ability("chronos", "crafting", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    FakeFurnace furnace = furnace(20);
    open(20);

    bench.handler("chronos", "crafting", AbilitySlot.SECOND, PocketHours.class).pulse(bench.player, 3D);

    assertThat(furnace.cookTime()).isEqualTo(30);
  }

  @Test
  void aFurnaceNeverOpenedIsLeftAlone() {
    bench.ability("chronos", "crafting", AbilitySlot.SECOND, 3);
    WatchBench.learnTimeLord(bench);
    FakeFurnace furnace = furnace(20);

    bench.handler("chronos", "crafting", AbilitySlot.SECOND, PocketHours.class).pulse(bench.player, 3D);

    assertThat(furnace.cookTime()).isZero();
  }

  private FakeFurnace furnace(int x) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of("smoker"));
    FakeFurnace furnace = bench.world.furnace(pos);
    furnace.setBurnTime(200);
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(0);
    furnace.setSmelting(FakeItem.of("beef"));
    return furnace;
  }

  private void open(int x) {
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y, 0);
    bench.adapt.post(new InventoryOpenEvent(bench.player, InventoryKind.SMOKER, bench.player.inventory(), block, null));
  }
}
