package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HotSpringTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillSeaborne.class, "seaborne");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void swimmingAboveMagmaHealsYou() {
    nether.learn(AbilitySlot.THIRD, 1, HotSpring.class);
    swim(true);

    assertThat(nether.bench.player.health()).isEqualTo(11D);
  }

  @Test
  void theTopLevelHealsMore() {
    nether.learn(AbilitySlot.THIRD, 3, HotSpring.class);
    swim(true);

    assertThat(nether.bench.player.health()).isEqualTo(13D);
  }

  @Test
  void coldWaterDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, HotSpring.class);
    swim(false);

    assertThat(nether.bench.player.health()).isEqualTo(10D);
  }

  private void swim(boolean magma) {
    if (magma) {
      nether.bench.world.set(new BlockPos(0, SignatureBench.Y - 2, 0), FakeBlockState.of("magma_block"));
    }
    nether.bench.player.setInWater(true);
    nether.bench.player.setHealth(10D);
    Loc to = nether.bench.player.location();
    nether.bench.adapt.post(new PlayerMoveEvent(nether.bench.player, to.add(0D, 0D, -0.3D), to));
  }
}
