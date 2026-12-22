package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Chronos, second ability: Slowing Hatchet stacks slowness, roots once per window and spares bosses. */
class SlowingHatchetTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int ROOT = 6;

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;
  private final List<EntityRef> scaled = new ArrayList<>();

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(TimePort.class);
    axes.close();
  }

  @Test
  void oneThrowSlowsAndASecondRootsAtFourStacks() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 1);

    throwAt(zombie);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    throwAt(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(ROOT);
  }

  @Test
  void theTopLevelRootsInOneThrow() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);

    throwAt(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(ROOT);
  }

  @Test
  void theSameMobIsNotRootedAgainWithinSixSecondsOfTheRoot() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);
    throwAt(zombie);
    axes.bench.advance(41);
    zombie.removeEffect(SLOWNESS);

    throwAt(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isLessThan(ROOT);
    axes.bench.advance(130);
    zombie.removeEffect(SLOWNESS);
    throwAt(zombie);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(ROOT);
  }

  @Test
  void aPlayerIsRootedAtMostOnceEveryEightSecondsAsSlownessFour() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = rival();

    throwAt(rival);
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    axes.bench.advance(25);
    rival.removeEffect(SLOWNESS);
    throwAt(rival);
    assertThat(rival.effect(SLOWNESS).amplifier()).isLessThanOrEqualTo(1);

    axes.bench.advance(170);
    rival.removeEffect(SLOWNESS);
    throwAt(rival);
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(3);
  }

  @Test
  void playersAreNeverClockScaledOnLoaders() {
    clockScaling();
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = rival();

    throwAt(rival);
    throwAt(zombie);

    assertThat(scaled).contains(zombie).doesNotContain(rival);
  }

  @Test
  void aMobRootedOnALoaderHasItsClockStopped() {
    clockScaling();
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);

    throwAt(zombie);

    assertThat(scaled).containsExactly(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aWardenIsNeverRootedAndItsStacksCapAtSlownessTwo() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);
    FakeLiving warden = axes.bench.world.add(new FakeLiving(Id.minecraft("warden"), new Loc(axes.bench.world, 0.5D, 61D, 5.5D)));

    throwAt(warden);
    throwAt(warden);

    assertThat(warden.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aWitherAndAnElderGuardianAreNeverRooted() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);
    FakeLiving wither = axes.bench.world.add(new FakeLiving(Id.minecraft("wither"), new Loc(axes.bench.world, 0.5D, 61D, 4.5D)));
    FakeLiving guardian = axes.bench.world.add(new FakeLiving(Id.minecraft("elder_guardian"), new Loc(axes.bench.world, 0.5D, 61D, 3.5D)));

    throwAt(wither);
    throwAt(guardian);

    assertThat(wither.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(guardian.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void withoutTheAbilityAThrowSlowsNothing() {
    axes.bench.kit.mutate("axes", "chronos");

    throwAt(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private void throwAt(EntityRef target) {
    axes.land(axes.thrown("iron_axe"), target);
  }

  private FakePlayer rival() {
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, SignatureBench.Y, 7.5D)));
    axes.bench.platform.host().track(rival);
    return rival;
  }

  private void clockScaling() {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        scaled.add(entity);
        return true;
      }
    });
  }
}
