package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Seaborne, first ability: Stopped Tide stills the water in your field. */
class StoppedTideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Vec3 THROWN = new Vec3(1D, 0D, 0D);

  @Test
  void waterInTheFieldStopsFlowing() {
    learn(1);
    bench.world.set(2, SignatureBench.Y, 0, "water");
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(flow().isCancelled()).isTrue();
  }

  @Test
  void mobsInTheWaterCannotSwimAndTridentsHang() {
    learn(1);
    bench.world.set(2, SignatureBench.Y, 0, "water");
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    zombie.setInWater(true);
    zombie.setVelocity(new Vec3(0D, 0.4D, 0D));
    FakeProjectile trident = trident();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(2);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(trident.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(trident.hasGravity()).isFalse();
  }

  @Test
  void aTridentThatCrossesTheRimBetweenTicksHangsAndResumesItsFlight() {
    learn(1);
    bench.world.set(2, SignatureBench.Y, 0, "water");
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    Loc center = new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    Loc start = new Loc(bench.world, 4D, SignatureBench.Y, 8.9D);
    Vec3 step = new Vec3(-3D, 0D, 0D);
    FakeProjectile trident = trident();
    trident.moveTo(start);
    trident.setVelocity(step);
    trident.setTicksLived(20);
    Loc end = start.add(step);
    assertThat(start.distance(center)).isGreaterThan(8.5D);
    assertThat(end.distance(center)).isGreaterThan(8.5D);

    bench.advance(1);
    assertThat(trident.velocity()).isEqualTo(step);
    trident.moveTo(end);
    trident.setTicksLived(21);
    bench.advance(1);

    assertThat(trident.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(trident.location().distance(center)).isLessThanOrEqualTo(8.5D);
    bench.advance(StasisBench.FIELD_TICKS / 2);
    assertThat(trident.velocity()).isEqualTo(step);
    assertThat(trident.hasGravity()).isTrue();
  }

  @Test
  void theTridentLimitAppliesAcrossPulsesAndADeadTridentFreesASlot() {
    learn(1);
    bench.world.set(2, SignatureBench.Y, 0, "water");
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    Loc start = new Loc(bench.world, 4D, SignatureBench.Y, 8.9D);
    Vec3 step = new Vec3(-3D, 0D, 0D);
    List<FakeProjectile> tridents = IntStream.range(0, StasisKit.MAX_PINNED + 1).mapToObj(unused -> trident()).toList();
    for (FakeProjectile trident : tridents) {
      trident.moveTo(start);
      trident.setVelocity(step);
      trident.setTicksLived(20);
    }

    bench.advance(1);
    for (FakeProjectile trident : tridents) {
      trident.moveTo(start.add(step));
      trident.setTicksLived(21);
    }
    bench.advance(1);

    List<FakeProjectile> held = tridents.stream().filter(projectile -> projectile.velocity().equals(Vec3.ZERO)).toList();
    assertThat(held).hasSize(StasisKit.MAX_PINNED);
    FakeProjectile free = tridents.stream().filter(projectile -> projectile.velocity().equals(step)).findFirst().orElseThrow();
    held.getFirst().remove();
    free.moveTo(start);
    free.setTicksLived(22);
    bench.advance(1);
    free.moveTo(start.add(step));
    free.setTicksLived(23);
    bench.advance(1);

    assertThat(free.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theFirstLevelHoldsTheWaterForHalfTheField() {
    learn(1);
    bench.world.set(2, SignatureBench.Y, 0, "water");
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance((StasisBench.FIELD_TICKS / 2) - 6);
    boolean heldBefore = flow().isCancelled();
    bench.advance(10);

    assertThat(heldBefore).isTrue();
    assertThat(flow().isCancelled()).isFalse();
  }

  @Test
  void aFieldOnDryGroundLeavesWaterAlone() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    bench.world.set(2, SignatureBench.Y, 0, "water");

    assertThat(flow().isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("chronos", "seaborne", AbilitySlot.FIRST, level);
    bench.handler("chronos", "seaborne", AbilitySlot.FIRST, StoppedTide.class);
  }

  private FakeProjectile trident() {
    FakeProjectile trident = new FakeProjectile(Id.minecraft("trident"), new Loc(bench.world, 1.5D, 62D, 0.5D));
    trident.setVelocity(THROWN);
    return bench.world.add(trident);
  }

  private BlockFromToEvent flow() {
    bench.world.set(3, SignatureBench.Y, 0, "air");
    return bench.adapt.post(new BlockFromToEvent(bench.world.blockAt(2, SignatureBench.Y, 0),
        bench.world.blockAt(3, SignatureBench.Y, 0), BlockFace.EAST));
  }
}
