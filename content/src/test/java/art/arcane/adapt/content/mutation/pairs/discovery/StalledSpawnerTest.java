package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Chronos, third ability: Stalled Spawner stops a spawner you click with a clock. */
class StalledSpawnerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 4), FakeBlockState.of("spawner"));
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClickedSpawnerStopsSpawning() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 1);

    DiscoveryBench.use(bench);

    assertThat(spawn(1.5D, 5.5D).isCancelled()).isTrue();
  }

  @Test
  void spawnsFarFromTheSpawnerGoOn() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 3);

    DiscoveryBench.use(bench);

    assertThat(spawn(30.5D, 30.5D).isCancelled()).isFalse();
  }

  @Test
  void withoutTheClickTheSpawnerKeepsSpawning() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 3);

    assertThat(spawn(1.5D, 5.5D).isCancelled()).isFalse();
  }

  private CreatureSpawnEvent spawn(double x, double z) {
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, x, z);
    return bench.adapt.post(new CreatureSpawnEvent(zombie, new Loc(bench.world, x, SignatureBench.Y, z),
        CreatureSpawnEvent.Reason.SPAWNER));
  }
}
