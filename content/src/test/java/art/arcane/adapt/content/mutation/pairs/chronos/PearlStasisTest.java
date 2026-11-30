package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Rift, second ability: Pearl Stasis holds your pearl in your field. */
class PearlStasisTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Vec3 FLIGHT = new Vec3(1D, 0.2D, 0D);

  @Test
  void aPearlThrownIntoYourFieldHangsThere() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile pearl = pearl(3.5D);

    bench.advance(1);

    assertThat(pearl.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(pearl.hasGravity()).isFalse();
  }

  @Test
  void theFirstLevelLetsThePearlFlyOnAfterThreeSeconds() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile pearl = pearl(3.5D);
    bench.advance(1);
    clearOfTheBubble(pearl);

    bench.advance(61);

    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
    assertThat(pearl.hasGravity()).isTrue();
  }

  @Test
  void theTopLevelHoldsThePearlUntilTheFieldEnds() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile pearl = pearl(3.5D);
    bench.advance(1);
    clearOfTheBubble(pearl);

    bench.advance(61);
    Vec3 stillHeld = pearl.velocity();
    bench.advance(StasisBench.FIELD_TICKS);

    assertThat(stillHeld).isEqualTo(Vec3.ZERO);
    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
  }

  @Test
  void aPearlOutsideTheFieldFliesFree() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile pearl = pearl(20.5D);

    bench.advance(1);

    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
  }

  private void learn(int level) {
    bench.ability("chronos", "rift", AbilitySlot.SECOND, level);
    bench.handler("chronos", "rift", AbilitySlot.SECOND, PearlStasis.class);
  }

  /** Moves a held pearl past Frozen Moment's own bubble, which would hold it again on its next pulse. */
  private void clearOfTheBubble(FakeProjectile pearl) {
    pearl.moveTo(new Loc(bench.world, 12.5D, 62D, 0.5D));
  }

  private FakeProjectile pearl(double x) {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, x, 62D, 0.5D));
    pearl.setShooter(bench.player);
    pearl.setVelocity(FLIGHT);
    bench.world.add(pearl);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }
}
