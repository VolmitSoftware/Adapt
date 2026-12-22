package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Chronos, third ability: arrow hits slow a creature's clock and the third stops it. */
class ClockstopArrowsTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private final List<double[]> scaled = new CopyOnWriteArrayList<>();
  private final List<EntityRef> cleared = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(TimePort.class);
    bench.close();
  }

  @Test
  void threeHitsWithinTheWindowStopAMobAndTheAiIsGivenBack() {
    ticksScale();
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 2);

    hit(zombie);
    hit(zombie);
    assertThat(scaled).noneMatch((double[] call) -> call[0] == 0D);
    hit(zombie);

    assertThat(scaled).anyMatch((double[] call) -> call[0] == 0D && call[1] == 30D);
    bench.advance(32);
    assertThat(cleared).contains(zombie);
  }

  @Test
  void withoutScaledTicksTheThirdHitRootsWithHeavySlowness() {
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 1);

    hit(zombie);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isZero();
    hit(zombie);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    hit(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(10);
  }

  @Test
  void aBossIsStoppedForHalfAsLong() {
    ticksScale();
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 1);
    FakeLiving warden = bench.world.add(new FakeLiving(Id.minecraft("warden"), zombie.location()));

    hit(warden);
    hit(warden);
    hit(warden);

    assertThat(scaled).anyMatch((double[] call) -> call[0] == 0D && call[1] == 10D);
  }

  @Test
  void aPlayerIsSlowedToTwoStacksAndNeverStopped() {
    ticksScale();
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 3);
    FakePlayer victim = bench.platform.player("Victim", 0.5D, SignatureBench.Y, 8.5D);

    for (int i = 0; i < 5; i++) {
      hit(victim);
    }

    assertThat(victim.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(scaled).noneMatch((double[] call) -> call[0] == 0D);
  }

  @Test
  void aCreatureIsStoppedOnceEveryEightSeconds() {
    ticksScale();
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 1);

    for (int i = 0; i < 6; i++) {
      hit(zombie);
    }
    assertThat(stops()).isEqualTo(1);
    bench.advance(170);
    for (int i = 0; i < 3; i++) {
      hit(zombie);
    }

    assertThat(stops()).isEqualTo(2);
  }

  @Test
  void stacksStartOverAfterTheWindow() {
    ticksScale();
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 1);

    hit(zombie);
    hit(zombie);
    bench.advance(90);
    hit(zombie);

    assertThat(stops()).isZero();
  }

  @Test
  void anUnmutatedArcherStopsNothing() {
    ticksScale();
    for (int i = 0; i < 3; i++) {
      hit(zombie);
    }

    assertThat(scaled).isEmpty();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private long stops() {
    return scaled.stream().filter((double[] call) -> call[0] == 0D).count();
  }

  private void hit(FakeLiving target) {
    archery.hit(archery.loose(), target, 2D);
    bench.advance(1);
  }

  private void ticksScale() {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        scaled.add(new double[]{factor, ticks});
        return true;
      }

      @Override
      public void clear(EntityRef entity) {
        cleared.add(entity);
      }
    });
  }
}
