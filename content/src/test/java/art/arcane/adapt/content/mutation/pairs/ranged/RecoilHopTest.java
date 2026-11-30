package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Kinetics, second ability: Recoil Hop kicks you up off a downward air shot. */
class RecoilHopTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
    archery = new Archery(bench);
    bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawStraightDownInTheAirKicksYouUp() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 1);

    archery.loose(1F, new Vec3(0D, -1D, 0D));

    assertThat(bench.player.velocity().y()).isCloseTo(RecoilHop.launchSpeed(2D), within(1.0E-9D));
  }

  @Test
  void theTopLevelKicksHigher() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);

    archery.loose(1F, new Vec3(0D, -1D, 0D));

    assertThat(bench.player.velocity().y()).isGreaterThan(RecoilHop.launchSpeed(3D));
  }

  @Test
  void aLevelShotOrOneFromTheGroundKicksNothing() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);
    archery.loose(1F, new Vec3(0D, 0D, 1D));
    assertThat(bench.player.velocity().y()).isZero();

    bench.player.setOnGround(true);
    archery.loose(1F, new Vec3(0D, -1D, 0D));
    assertThat(bench.player.velocity().y()).isZero();
  }
}
