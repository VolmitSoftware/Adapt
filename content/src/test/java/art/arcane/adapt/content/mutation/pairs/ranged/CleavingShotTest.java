package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Axes, second ability: Cleaving Shot splits a full draw onto mobs behind the target. */
class CleavingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private FakeLiving behind;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 10.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theMobBehindTakesAShareOfTheHit() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(behind.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aMobBesideTheShotIsSpared() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 3);
    behind.moveTo(behind.location().add(0D, 0D, -4D));

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aWeakDrawDoesNotSplit() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 3);

    archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 10D);

    assertThat(behind.damageTaken()).isZero();
  }
}
