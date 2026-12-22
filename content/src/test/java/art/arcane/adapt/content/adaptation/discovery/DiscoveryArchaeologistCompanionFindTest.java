package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** One companion find per relic: the mark Relic Hound's wolves and Dig Site Golem's golems both honour. */
class DiscoveryArchaeologistCompanionFindTest {
  @TempDir
  Path data;

  @Test
  void aMarkedRelicStaysMarkedAndItsNeighbourDoesNot() {
    FakeWorld world = TestPlatform.builder(data).build().world();
    BlockRef relic = relic(world, 0);
    BlockRef neighbour = relic(world, 1);

    boolean before = DiscoveryArchaeologist.companionFound(relic);
    DiscoveryArchaeologist.markCompanionFound(relic);

    assertThat(before).isFalse();
    assertThat(DiscoveryArchaeologist.companionFound(world.blockAt(0, 60, 0))).isTrue();
    assertThat(DiscoveryArchaeologist.companionFound(neighbour)).isFalse();
  }

  private static BlockRef relic(FakeWorld world, int x) {
    world.set(new BlockPos(x, 60, 0), FakeBlockState.of("suspicious_sand"));
    return world.blockAt(x, 60, 0);
  }
}
