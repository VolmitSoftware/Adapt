package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Pickaxe, second ability: Stone Trail shows trailed prey through rock. */
class StoneTrailTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StoneTrail trail;
  private HunterMob prey;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "pickaxe", SkillPickaxes.class);
    hunter.learn(AbilitySlot.SECOND, 1);
    trail = hunter.bench.handler("hunter", "pickaxe", AbilitySlot.SECOND, StoneTrail.class);
    prey = hunter.zombie(0.5D, 12.5D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void preyBehindFourBlocksOfStoneShowsAtTheFirstLevel() {
    wall(4);

    assertThat(trail.shows(hunter.bench.player, prey, 1)).isTrue();
  }

  @Test
  void twelveBlocksNeedTheSecondLevel() {
    wall(12);

    assertThat(trail.shows(hunter.bench.player, prey, 1)).isFalse();
    assertThat(trail.shows(hunter.bench.player, prey, 2)).isTrue();
  }

  @Test
  void preyInPlainSightNeedsNoGlow() {
    assertThat(trail.shows(hunter.bench.player, prey, 3)).isFalse();
  }

  private void wall(int depth) {
    for (int z = 2; z < 2 + depth; z++) {
      for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
        hunter.bench.world.set(new BlockPos(0, y, z), FakeBlockState.of("stone"));
      }
    }
  }
}
