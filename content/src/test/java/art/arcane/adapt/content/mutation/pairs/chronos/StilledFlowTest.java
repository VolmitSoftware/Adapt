package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.value.BlockFace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Pickaxe, second ability: Stilled Flow holds fluids in your field. */
class StilledFlowTest {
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
  void lavaNearTheMiddleStopsFlowing() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(flow("lava", 2).isCancelled()).isTrue();
  }

  @Test
  void theFirstLevelLeavesFluidsPastItsRadiusAlone() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(flow("water", 6).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelReachesTheFieldsEdge() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(flow("water", 6).isCancelled()).isTrue();
  }

  @Test
  void fluidsFlowAgainOnceTheFieldEnds() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(flow("lava", 2).isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("chronos", "pickaxe", AbilitySlot.SECOND, level);
    bench.handler("chronos", "pickaxe", AbilitySlot.SECOND, StilledFlow.class);
  }

  private BlockFromToEvent flow(String fluid, int x) {
    bench.world.set(x, SignatureBench.Y, 0, fluid);
    bench.world.set(x + 1, SignatureBench.Y, 0, "air");
    return bench.adapt.post(new BlockFromToEvent(bench.world.blockAt(x, SignatureBench.Y, 0),
        bench.world.blockAt(x + 1, SignatureBench.Y, 0), BlockFace.EAST));
  }
}
