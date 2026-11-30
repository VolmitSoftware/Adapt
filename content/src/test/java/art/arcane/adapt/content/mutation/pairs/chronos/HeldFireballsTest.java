package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void theFieldsEndSendsItBackAtTheGhastAtHalfSpeed() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeProjectile fireball = shot("fireball", ghast, 3.5D);

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(fireball.velocity().x()).isGreaterThan(0D);
    assertThat(fireball.velocity().length()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(fireball.shooter()).isEqualTo(bench.player);
  }

  @Test
  void theFirstLevelReturnsTwoShots() {
    learn(1);
    FakeLiving ghast = ghast();
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    List<FakeProjectile> shots = List.of(shot("fireball", ghast, 3.5D), shot("wither_skull", ghast, 2.5D),
        shot("small_fireball", ghast, 1.5D));

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(shots.stream().filter((FakeProjectile shot) -> shot.shooter() == bench.player).count()).isEqualTo(2L);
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
