package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Seaborne, third ability: Skipping Shot skips low arrows off water. */
class SkippingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSeaborne.class));
    archery = new Archery(bench);

  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLowArrowSkipsOffTheWaterFaster() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));

    arrow.setInWater(true);
    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().y()).isGreaterThan(0D);
    assertThat(arrow.velocity().z()).isGreaterThan(2.9D);
  }

  @Test
  void theFirstLevelSkipsOnce() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));
    arrow.setInWater(true);
    skip.onTick();
    bench.advance(1);

    arrow.setVelocity(new Vec3(0D, -0.5D, 3D));
    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().y()).isLessThan(0D);
  }

  @Test
  void aSteepShotSinks() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 3);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -1D, 1D));

    arrow.setInWater(true);
    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().y()).isLessThan(0D);
  }
}
