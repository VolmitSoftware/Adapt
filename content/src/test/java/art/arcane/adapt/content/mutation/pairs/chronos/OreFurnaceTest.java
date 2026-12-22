package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Pickaxe, third ability: Ore Furnace pushes ore smelts along. */
class OreFurnaceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void windingReachesOnlyWorkingOreFurnacesAndDoesNotCreateItems() {
    bench.ability("chronos", "pickaxe", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    FakeFurnace first = furnace("raw_iron");
    FakeFurnace next = furnace(3, "ancient_debris");
    FakeFurnace food = furnace(4, "beef");
    FakeFurnace beyond = furnace(5, "gold_ore");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 200));
    bench.player.setSneaking(true);
    assertThat(AuraBench.use(bench, bench.world.blockAt(2, SignatureBench.Y, 0)).isCancelled()).isTrue();
    assertThat(first.cookTime()).isEqualTo(199);
    assertThat(next.cookTime()).isEqualTo(199);
    assertThat(food.cookTime()).isZero();
    assertThat(beyond.cookTime()).isZero();
    assertThat(first.smelting().amount()).isOne();
    first.setCookTime(0);
    bench.advance(2);
    AuraBench.use(bench, bench.world.blockAt(2, SignatureBench.Y, 0));
    assertThat(first.cookTime()).isZero();
  }

  @Test
  void windingLeavesAnUnlitFurnaceCold() {
    bench.ability("chronos", "pickaxe", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    FakeFurnace first = furnace("raw_iron");
    first.setBurnTime(0);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 200));
    bench.player.setSneaking(true);
    AuraBench.use(bench, bench.world.blockAt(2, SignatureBench.Y, 0));
    assertThat(first.cookTime()).isZero();
    assertThat(first.burnTime()).isZero();
    first.setBurnTime(200);
    bench.advance(2);
    AuraBench.use(bench, bench.world.blockAt(2, SignatureBench.Y, 0));
    assertThat(first.cookTime()).isEqualTo(199);
  }

  @Test
  void aFurnaceSmeltingRawIronMovesAhead() {
    bench.ability("chronos", "pickaxe", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);
    FakeFurnace furnace = furnace("raw_iron");
    OreFurnace handler = bench.handler("chronos", "pickaxe", AbilitySlot.THIRD, OreFurnace.class);
    handler.getConfig().samples = 4000;

    handler.pulse(bench.player, 3D);

    assertThat(furnace.cookTime()).isGreaterThan(0);
  }

  @Test
  void aFurnaceCookingFoodIsLeftToTheAura() {
    bench.ability("chronos", "pickaxe", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    FakeFurnace furnace = furnace("beef");
    OreFurnace handler = bench.handler("chronos", "pickaxe", AbilitySlot.THIRD, OreFurnace.class);
    handler.getConfig().samples = 4000;

    handler.pulse(bench.player, 3D);

    assertThat(furnace.cookTime()).isZero();
  }

  private FakeFurnace furnace(String smelting) {
    return furnace(2, smelting);
  }

  private FakeFurnace furnace(int x, String smelting) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of("furnace"));
    FakeFurnace furnace = bench.world.furnace(pos);
    furnace.setBurnTime(200);
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(0);
    furnace.setSmelting(FakeItem.of(smelting));
    return furnace;
  }
}
