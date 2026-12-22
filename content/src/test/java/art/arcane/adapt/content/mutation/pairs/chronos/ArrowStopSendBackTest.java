package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** A frozen shot sent back flies at its shooter's chest, never slower than the return floor. */
class ArrowStopSendBackTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aShotSentBackFliesAtItsShooter() {
    FakeLiving skeleton = platform.world().add(new FakeLiving(Id.minecraft("skeleton"), at(10.5D, 61D, 0.5D)));
    FakeProjectile shot = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(0.5D, 61D + skeleton.height() * 0.6D, 0.5D)));
    shot.setVelocity(Vec3.ZERO);

    assertThat(ArrowStop.sendBack(shot, skeleton, 0.5D)).isTrue();

    assertThat(shot.velocity().x()).isCloseTo(1.2D, within(1.0E-6D));
    assertThat(shot.velocity().z()).isCloseTo(0D, within(1.0E-6D));
  }

  @Test
  void aShooterGoneOrElsewhereKeepsTheShotWhereItIs() {
    FakeProjectile shot = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(0.5D, 61D, 0.5D)));
    FakeWorld nether = new FakeWorld("nether");
    FakeLiving away = new FakeLiving(Id.minecraft("skeleton"), new Loc(nether, 4.5D, 61D, 0.5D));
    FakeLiving gone = platform.world().add(new FakeLiving(Id.minecraft("skeleton"), at(6.5D, 61D, 0.5D)));
    gone.setValid(false);

    assertThat(ArrowStop.sendBack(shot, away, 2D)).isFalse();
    assertThat(ArrowStop.sendBack(shot, gone, 2D)).isFalse();
    assertThat(shot.velocity()).isEqualTo(Vec3.ZERO);
  }

  private Loc at(double x, double y, double z) {
    return new Loc(platform.world(), x, y, z);
  }
}
