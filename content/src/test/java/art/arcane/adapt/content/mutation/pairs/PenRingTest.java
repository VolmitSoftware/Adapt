package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PenRingTest {
  private static final int Y = TemporaryTerrainTest.Y;
  private static final Id LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private SignatureBench bench;
  private TemporaryTerrain terrain;
  private final List<EventSubscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    TemporaryTerrain.register(TemporaryTerrainTest.registrar(subscriptions));
    terrain = new TemporaryTerrain(TemporaryTerrainTest.owner(bench), "pen-ring-test");
    for (int x = -8; x <= 8; x++) {
      for (int z = -8; z <= 8; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  @AfterEach
  void stop() {
    terrain.stop();
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    bench.close();
  }

  @Test
  void aRingRisesOnTheGroundAndFoldsBackWhenClosed() {
    PenRing pen = raise(0);

    assertThat(pen).isNotNull();
    assertThat(bench.world.blockAt(3, Y, 0).type()).isEqualTo(LOG);
    assertThat(bench.world.blockAt(3, Y + 1, 0).type()).isEqualTo(LOG);
    assertThat(bench.world.blockAt(0, Y, -3).type()).isEqualTo(LOG);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    assertThat(pen.lease().cells()).hasSize(PenRing.circle(3).size() * 2);

    pen.close();

    assertThat(bench.world.blockAt(3, Y, 0).isAir()).isTrue();
    assertThat(pen.lease().live()).isFalse();
  }

  @Test
  void theRingLeavesAGapAtAnotherPlayer() {
    bench.platform.player("Other", 3.5D, Y, 0.5D);

    PenRing pen = raise(1);

    assertThat(pen).isNotNull();
    assertThat(bench.world.blockAt(3, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(-3, Y, 0).type()).isEqualTo(LOG);
  }

  @Test
  void aMobInsideIsPulledBackInsideTheRing() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, Y, 0.5D);
    PenRing pen = raise(0);
    assertThat(pen).isNotNull();

    zombie.teleport(new Loc(bench.world, 7.5D, Y, 0.5D), TeleportCause.PLUGIN);
    bench.advance(PenRing.CLAMP_TICKS);

    double dx = zombie.location().x() - 0.5D;
    double dz = zombie.location().z() - 0.5D;
    assertThat(Math.sqrt((dx * dx) + (dz * dz))).isLessThanOrEqualTo(2.5D + 1.0E-6D);
  }

  @Test
  void theMobsAreReleasedBeforeTheStakesFold() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, Y, 0.5D);
    PenRing pen = PenRing.raise(terrain, TemporaryTerrainTest.owner(bench), bench.player,
        new Loc(bench.world, 0.5D, Y, 0.5D), 3D, 2, LOG, 100, 0, 10);
    assertThat(pen).isNotNull();
    Loc outside = new Loc(bench.world, 7.5D, Y, 0.5D);
    zombie.teleport(outside, TeleportCause.PLUGIN);
    bench.advance(5);
    assertThat(zombie.location().x()).isLessThan(4D);
    zombie.teleport(outside, TeleportCause.PLUGIN);
    bench.advance(10);
    assertThat(zombie.location().x()).isEqualTo(7.5D);
    assertThat(pen.lease().live()).isTrue();
    pen.close();
    assertThat(bench.world.blockAt(3, Y, 0).isAir()).isTrue();
  }

  @Test
  void theCircleHasEveryOffsetOnce() {
    assertThat(PenRing.circle(3)).allSatisfy((int[] point) ->
        assertThat(Math.abs(Math.sqrt((point[0] * point[0]) + (point[1] * point[1])) - 3D)).isLessThan(1D));
    assertThat(PenRing.circle(3).stream().map((int[] point) -> point[0] + "," + point[1]).distinct().count())
        .isEqualTo(PenRing.circle(3).size());
  }

  private PenRing raise(int gap) {
    return PenRing.raise(terrain, TemporaryTerrainTest.owner(bench), bench.player, new Loc(bench.world, 0.5D, Y, 0.5D),
        3D, 2, LOG, 100, gap);
  }
}
