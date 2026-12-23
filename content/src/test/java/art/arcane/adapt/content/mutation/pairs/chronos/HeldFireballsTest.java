package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Nether, first ability: Held Fireballs throws caught fire back at its shooter. */
class HeldFireballsTest {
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

  private static final Vec3 INCOMING = new Vec3(-1D, 0D, 0D);

  @Test
  void aFireballInTheFieldIsHeld() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);

    bench.advance(1);

    assertThat(fireball.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aFastFireballThatCrossesTheRimBetweenTicksIsHeldInside() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 4D);
    Loc center = new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    Loc start = new Loc(bench.world, 4D, SignatureBench.Y, 8.9D);
    Vec3 step = new Vec3(-3D, 0D, 0D);
    Loc end = start.add(step);
    fireball.moveTo(start);
    fireball.setVelocity(step);
    fireball.setTicksLived(20);
    assertThat(start.distance(center)).isGreaterThan(8.5D);
    assertThat(end.distance(center)).isGreaterThan(8.5D);

    bench.advance(1);
    assertThat(fireball.velocity()).isEqualTo(step);
    fireball.moveTo(end);
    fireball.setTicksLived(21);
    bench.advance(1);

    assertThat(fireball.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(fireball.location().distance(center)).isLessThanOrEqualTo(8.5D);
  }

  @Test
  void aFireballSpawnedOutsideAndMovingAwayIsNotPulledBack() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    bench.advance(5);
    FakeProjectile fireball = shot("fireball", ghast(), 11.5D);
    Vec3 outward = new Vec3(2D, 0D, 0D);
    fireball.setVelocity(outward);
    Loc outside = fireball.location();

    bench.advance(1);

    assertThat(fireball.velocity()).isEqualTo(outward);
    assertThat(fireball.location()).isEqualTo(outside);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aBounceOrTeleportOutsideDoesNotCountAsCrossing(boolean teleported) {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast(), teleported ? -7.5D : 11.5D);
    fireball.setTicksLived(20);
    bench.advance(5);

    Loc outside = new Loc(bench.world, 13.5D, SignatureBench.Y + 1D, 0.5D);
    if (teleported) {
      fireball.teleport(outside, TeleportCause.PLUGIN);
      bench.advance(1);
    } else {
      fireball.moveTo(outside);
    }
    Vec3 outward = new Vec3(2D, 0D, 0D);
    fireball.setVelocity(outward);
    fireball.setTicksLived(21);
    bench.advance(1);

    assertThat(fireball.velocity()).isEqualTo(outward);
    assertThat(fireball.location()).isEqualTo(outside);
  }

  @Test
  void theFieldsEndSendsItBackAtTheGhastAtHalfSpeed() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);

    bench.advance(StasisBench.FIELD_TICKS + 1);
    endField();

    assertThat(fireball.velocity().x()).isGreaterThan(0D);
    assertThat(fireball.velocity().length()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(fireball.shooter()).isEqualTo(bench.player);
  }

  @Test
  void theFieldLettingGoAfterwardsDoesNotStopTheThrownFireball() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    pulseField();
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);
    bench.advance(1);
    assertThat(fireball.velocity()).as("stopped by the ability").isEqualTo(Vec3.ZERO);
    // A field scans at once when it opens and then every 250 ms of real time, so a second one spares the test the wait.
    long now = System.currentTimeMillis();
    moment().stasis.open(bench.player, new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D), 8.5D, now, now + 10_000L);
    pulseField();
    assertThat(fireball.hasGravity()).as("held by the field too").isFalse();

    bench.advance(StasisBench.FIELD_TICKS);
    endField();

    assertThat(TemporalFreezeRegistry.isFrozen(fireball)).isFalse();
    assertThat(fireball.velocity().x()).isCloseTo(0.5D, within(0.01D));
  }

  @Test
  void aFireballTheFieldStoppedFirstFliesBackAtAShareOfTheSpeedItCameInAt() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);
    fireball.setVelocity(INCOMING.multiply(2D));
    pulseField();
    assertThat(fireball.velocity()).as("stopped before the ability sees it").isEqualTo(Vec3.ZERO);

    bench.advance(StasisBench.FIELD_TICKS + 1);
    endField();

    assertThat(fireball.velocity().x()).isCloseTo(1D, within(0.01D));
  }

  @Test
  void disablingTheAbilityLetsGoOfHeldFireballs() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);
    bench.advance(3);

    bench.handler("chronos", "nether", AbilitySlot.FIRST, HeldFireballs.class).unregister();
    endField();

    assertThat(TemporalFreezeRegistry.isFrozen(fireball)).isFalse();
    assertThat(fireball.velocity().x()).isPositive();
  }

  @Test
  void theFirstLevelReturnsThreeShots() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    List<FakeProjectile> shots = List.of(shot("fireball", ghast, 3.5D), shot("wither_skull", ghast, 2.5D),
        shot("small_fireball", ghast, 1.5D));

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(shots.stream().filter((FakeProjectile shot) -> shot.shooter() == bench.player).count()).isEqualTo(3L);
  }

  @Test
  void aWindChargeIsNotThrownBack() {
    learn(3);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile charge = shot("wind_charge", ghast, 3.5D);

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(charge.shooter()).isEqualTo(ghast);
    assertThat(charge.velocity().x()).isLessThanOrEqualTo(0D);
  }

  private void learn(int level) {
    bench.ability("chronos", "nether", AbilitySlot.FIRST, level);
    bench.handler("chronos", "nether", AbilitySlot.FIRST, HeldFireballs.class);
  }

  private FrozenMoment moment() {
    return StasisBench.learnFrozenMoment(bench);
  }

  /** The base field's own scan, which stops projectiles inside it on platforms without real entity ticks. */
  private void pulseField() {
    moment().onTick();
  }

  /** Ends the base field, which then hands back every projectile it stopped. */
  private void endField() {
    moment().stasis.quit(bench.player);
    moment().onTick();
    bench.advance(1);
  }

  private FakeLiving ghast() {
    return bench.world.add(new FakeLiving(Id.minecraft("ghast"), new Loc(bench.world, 30.5D, 62D, 0.5D)));
  }

  private FakeProjectile shot(String type, FakeLiving shooter, double x) {
    FakeProjectile shot = new FakeProjectile(Id.minecraft(type), new Loc(bench.world, x, 62D, 0.5D));
    shot.trait(EntityTrait.FIREBALL);
    shot.setShooter(shooter);
    shot.setVelocity(INCOMING);
    return bench.world.add(shot);
  }
}
