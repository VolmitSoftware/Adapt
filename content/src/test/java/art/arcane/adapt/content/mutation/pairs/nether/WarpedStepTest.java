package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class WarpedStepTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void theRouteStopsBeforeAFlowOfLava() {
    nether.learn(AbilitySlot.SECOND, 3, WarpedStep.class);
    floor();
    nether.bench.world.set(0, SignatureBench.Y, 5, "lava");
    nether.bench.player.setFoodLevel(6);
    nether.eat("warped_fungus");
    assertThat(nether.bench.player.location().z()).isBetween(3D, 4.7D);
  }

  @Test
  void rootsWorkButCannotCarryThePlayerThroughAWall() {
    nether.learn(AbilitySlot.SECOND, 3, WarpedStep.class);
    floor();
    nether.bench.world.set(0, SignatureBench.Y + 1, 6, "obsidian");
    nether.bench.player.setFoodLevel(6);
    nether.eat("warped_roots");
    assertThat(nether.bench.player.location().z()).isBetween(4D, 5.7D);
  }

  @Test
  void aProtectedDestinationCancelsTheBlink() {
    nether.learn(AbilitySlot.SECOND, 3, WarpedStep.class);
    floor();
    nether.bench.player.setFoodLevel(6);
    ClosedLanding.past(2D, () -> {
      nether.eat("warped_fungus");
      return null;
    });
    assertThat(nether.bench.player.location().z()).isEqualTo(0.5D);
  }

  @Test
  void eatingWarpedFungusBlinksYouForward() {
    nether.learn(AbilitySlot.SECOND, 1, WarpedStep.class);
    floor();
    nether.bench.player.setFoodLevel(6);

    nether.eat("warped_fungus");

    assertThat(nether.bench.player.location().z()).isGreaterThan(6D);
  }

  @Test
  void theTopLevelBlinksFurther() {
    nether.learn(AbilitySlot.SECOND, 3, WarpedStep.class);
    floor();
    nether.bench.player.setFoodLevel(6);

    nether.eat("warped_fungus");

    assertThat(nether.bench.player.location().z()).isGreaterThan(14D);
  }

  @Test
  void crimsonFungusDoesNotBlink() {
    nether.learn(AbilitySlot.SECOND, 3, WarpedStep.class);
    floor();
    nether.bench.player.setFoodLevel(6);

    nether.eat("crimson_fungus");

    assertThat(nether.bench.player.location().z()).isEqualTo(0.5D);
  }

  private void floor() {
    for (int z = -1; z <= 20; z++) {
      nether.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, z), FakeBlockState.of("netherrack"));
    }
  }
}
