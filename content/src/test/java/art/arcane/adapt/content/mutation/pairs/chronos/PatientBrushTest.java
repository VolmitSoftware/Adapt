package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Discovery, second ability: Patient Brush gives a second find. */
class PatientBrushTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelAlwaysGivesASecondFind() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 3);
    WatchBench.learnTimeLord(bench);
    int before = bench.count(art.arcane.adapt.platform.value.Id.minecraft("emerald"));

    brushAndFind();

    assertThat(bench.count(art.arcane.adapt.platform.value.Id.minecraft("emerald"))).isGreaterThan(before);
  }

  @Test
  void aFindDroppedOnTheBrushedFaceStillCounts() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 3);
    WatchBench.learnTimeLord(bench);

    brushAndFind(new Loc(bench.world, 1.5D, SignatureBench.Y + 1.1D, 0.5D));

    assertThat(bench.count(art.arcane.adapt.platform.value.Id.minecraft("emerald"))).isPositive();
  }

  @Test
  void withoutATimeAuraTheFindIsSingle() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 3);

    brushAndFind();

    assertThat(bench.count(art.arcane.adapt.platform.value.Id.minecraft("emerald"))).isZero();
  }

  private void brushAndFind() {
    brushAndFind(new Loc(bench.world, 1.5D, SignatureBench.Y + 0.2D, 0.5D));
  }

  private void brushAndFind(Loc at) {
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("suspicious_sand"));
    BlockRef block = bench.world.blockAt(1, SignatureBench.Y, 0);
    bench.adapt.post(new BlockBrushEvent(bench.player, block, FakeBlockState.of("sand")));
    bench.adapt.post(new ItemSpawnEvent(new FakeItemEntity(at, FakeItem.of("emerald")), at));
  }
}
