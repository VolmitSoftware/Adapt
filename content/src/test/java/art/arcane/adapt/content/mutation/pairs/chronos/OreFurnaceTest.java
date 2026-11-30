package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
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
    BlockPos pos = new BlockPos(2, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of("furnace"));
    FakeFurnace furnace = bench.world.furnace(pos);
    furnace.setBurnTime(200);
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(0);
    furnace.setSmelting(FakeItem.of(smelting));
    return furnace;
  }
}
