package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ground Rewound Earth puts back counts as placed, so digging it again pays no natural-ground XP. */
class RewoundEarthProvenanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void restoredGroundCountsAsPlaced() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 1);
    new RecallKitBench(bench).mark();
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("dirt"));
    BlockRef dug = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.breakBlock(dug);
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("air"));
    bench.player.inventory().setItem(3, new FakeItem(Id.minecraft("dirt"), 1));

    new RecallKitBench(bench).recall();
    bench.advance(40);

    assertThat(dug.type().path()).isEqualTo("dirt");
    assertThat(XpProvenance.isPlayerPlaced(dug)).isTrue();
  }
}
