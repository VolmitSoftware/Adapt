package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Plain viewers' stopped time finds the same ground the client does. */
class StoppedTimeRigGroundTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theGroundIsTheTopFaceUnderTheCentre() {
    bench.world.set(4, 60, 4, "stone");

    assertThat(StoppedTimeRig.groundAt(bench.world, 4.5D, 62.0D, 4.5D, 3)).isCloseTo(-1.0D, within(1.0E-9D));
    assertThat(StoppedTimeRig.groundAt(bench.world, 4.5D, 70.0D, 4.5D, 8)).isNaN();
  }

  @Test
  void aWideFieldFindsGroundAsFarDownAsItsRadius() {
    bench.world.set(4, 60, 4, "stone");

    StoppedTime.Floor floor = StoppedTimeRig.floor(new Loc(bench.world, 4.5D, 70.0D, 4.5D), 10.0D, StoppedTime.STASIS);
    StoppedTime.Floor near = StoppedTimeRig.floor(new Loc(bench.world, 4.5D, 70.0D, 4.5D), 2.0D, StoppedTime.STASIS);

    assertThat(floor.height()).isCloseTo(-9.0D, within(1.0E-9D));
    assertThat(near.height()).isNaN();
  }

  @Test
  void insideAWallTheGroundIsItsTop() {
    bench.world.set(4, 60, 4, "stone");
    bench.world.set(4, 61, 4, "stone");
    bench.world.set(4, 62, 4, "stone");

    assertThat(StoppedTimeRig.groundAt(bench.world, 4.5D, 61.5D, 4.5D, 3)).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void theFrozenGripIsSandColoured() {
    FrozenMoment owner = (FrozenMoment) bench.registry.getAdaptation(FrozenMoment.ID);
    bench.platform.fx().clear();

    ChronosStasisField.freezeFx(owner, new Loc(bench.world, 4.5D, 61.0D, 4.5D), bench.player, StoppedTime.FROZEN);

    assertThat(bench.platform.fx().particles()).isNotEmpty().allSatisfy((RecordingFx.Particle p) -> {
      assertThat(p.spec().type()).isEqualTo(Id.minecraft("dust"));
      assertThat(p.spec().toString()).doesNotContainIgnoringCase("aef4ff");
    });
  }
}
