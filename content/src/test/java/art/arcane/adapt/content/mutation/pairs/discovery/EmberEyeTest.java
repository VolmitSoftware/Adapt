package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Nether, first ability: Ember Eye outlines ancient debris through rock in the Nether. */
class EmberEyeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillNether.class));
    bench.world.set(new BlockPos(4, SignatureBench.Y - 2, 0), FakeBlockState.of("ancient_debris"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void debrisNearbyGlowsInTheNether() {
    EmberEye eye = learn(1);
    bench.world.environment(Environment.NETHER, 1L);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theFirstLevelMissesDebrisPastItsReach() {
    EmberEye eye = learn(1);
    bench.world.set(new BlockPos(4, SignatureBench.Y - 2, 0), FakeBlockState.of("netherrack"));
    bench.world.set(new BlockPos(12, SignatureBench.Y, 0), FakeBlockState.of("ancient_debris"));
    bench.world.environment(Environment.NETHER, 1L);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void debrisNearbyGlowsInTheOverworldToo() {
    EmberEye eye = learn(1);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  private EmberEye learn(int level) {
    bench.ability("discovery", "nether", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "nether", AbilitySlot.FIRST, EmberEye.class);
  }
}
