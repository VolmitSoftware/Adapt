package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Nether, second ability: Lava Hover holds you over lava. */
class LavaHoverTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void heatUnderASolidFloorDoesNotCatchThePlayer() {
    bench.ability("chronos", "nether", AbilitySlot.SECOND, 3);
    WatchBench.drift(bench);
    bench.world.set(0, SignatureBench.Y - 2, 0, "stone");
    bench.world.set(0, SignatureBench.Y - 3, 0, "lava");
    bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));
    move();
    assertThat(bench.player.velocity().y()).isEqualTo(-0.4D);
  }

  @Test
  void theClockCarriesHorizontalMomentumAcrossMagma() {
    bench.ability("chronos", "nether", AbilitySlot.SECOND, 2);
    WatchBench.drift(bench);
    bench.world.set(0, SignatureBench.Y - 2, 0, "magma_block");
    bench.player.setVelocity(new Vec3(0.32D, -0.4D, 0D));
    move();
    assertThat(bench.player.velocity().y()).isZero();
    assertThat(bench.player.velocity().x()).isEqualTo(0.32D);
  }

  @Test
  void driftingOverLavaStopsTheFall() {
    bench.ability("chronos", "nether", AbilitySlot.SECOND, 1);
    WatchBench.drift(bench);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 3, 0), FakeBlockState.of("lava"));
    bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));

    move();

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void driftingOverStoneStillFalls() {
    bench.ability("chronos", "nether", AbilitySlot.SECOND, 3);
    WatchBench.drift(bench);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 3, 0), FakeBlockState.of("stone"));
    bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));

    move();

    assertThat(bench.player.velocity().y()).isEqualTo(-0.4D);
  }

  private void move() {
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here));
  }
}
