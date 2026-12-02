package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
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

import static org.assertj.core.api.Assertions.assertThat;

/** A trident frozen in a stasis field is never lost: not on a chunk save, not when the plugin stops. */
class StasisProjectileTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillKinetics.class));
    bench.kit.mutate("chronos", "kinetics");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFrozenTridentStaysSavedAndFallsWhenItsChunkLoads() {
    FakeProjectile trident = frozenTrident();

    assertThat(trident.isPersistent()).isTrue();
    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(trident)));

    assertThat(trident.hasGravity()).isTrue();
  }

  @Test
  void aFrozenTridentIsRestoredAtOnceWhenThePluginStops() {
    FakeProjectile trident = frozenTrident();

    bench.platform.scheduler().setRejectEntityTasks(true);
    moment().unregister();

    assertThat(trident.hasGravity()).isTrue();
    assertThat(trident.isPersistent()).isTrue();
  }

  private FakeProjectile frozenTrident() {
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving drowned = MutationKit.zombie(bench.world, 12.5D, SignatureBench.Y, 0.5D);
    FakeProjectile trident = bench.world.add(new FakeProjectile(Id.minecraft("trident"),
        new Loc(bench.world, 3.5D, SignatureBench.Y + 1D, 0.5D)));
    trident.setShooter(drowned);
    trident.setVelocity(new Vec3(-1D, 0D, 0D));
    for (int tick = 0; tick < 5 && trident.hasGravity(); tick++) {
      moment().onTick();
      bench.advance(1);
    }
    assertThat(trident.hasGravity()).isFalse();
    return trident;
  }

  private FrozenMoment moment() {
    return StasisBench.learnFrozenMoment(bench);
  }
}
