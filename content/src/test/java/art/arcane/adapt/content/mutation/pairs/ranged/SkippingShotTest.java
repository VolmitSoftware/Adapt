package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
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
  void theFirstLevelSkipsTwice() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));
    arrow.setInWater(true);
    skip.onTick();
    bench.advance(1);

    arrow.setVelocity(new Vec3(0D, -0.5D, 3D));
    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().y()).isPositive();
    arrow.setVelocity(new Vec3(0D, -0.5D, 3D));
    skip.onTick();
    bench.advance(1);
    assertThat(arrow.velocity().y()).isLessThan(0D);
  }

  @Test
  void anArrowThatCrossesWaterBetweenTwoChecksStillSkips() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));
    Vec3 start = arrow.location().position();
    Vec3 flown = arrow.velocity();
    BlockPos channel = start.add(flown.multiply(1.5D)).toBlockPos();
    bench.world.set(channel.x(), channel.y(), channel.z(), "water");

    skip.onTick();
    bench.advance(1);
    arrow.moveTo(arrow.location().add(flown.multiply(2D)));
    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void aSolidBlockStopsTheLookaheadBeforeWater() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));
    Vec3 start = arrow.location().position();
    Vec3 motion = arrow.velocity();
    BlockPos bank = start.add(motion.multiply(0.4D)).toBlockPos();
    BlockPos water = start.add(motion.multiply(0.8D)).toBlockPos();
    bench.world.set(bank.x(), bank.y(), bank.z(), "stone");
    bench.world.set(water.x(), water.y(), water.z(), "water");

    skip.onTick();
    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(motion);
    assertThat(bench.ready(skip)).isTrue();
  }

  @Test
  void aQueuedCheckCannotSkipAnArrowAfterTheSkimWasRemoved() {
    bench.ability("ranged", "seaborne", AbilitySlot.THIRD, 1);
    SkippingShot skip = bench.handler("ranged", "seaborne", AbilitySlot.THIRD, SkippingShot.class);
    FakeProjectile arrow = archery.loose(1F, new Vec3(0D, -0.2D, 1D));
    Vec3 motion = arrow.velocity();
    bench.platform.scheduler().regionized(true);
    bench.platform.scheduler().foreign(arrow);
    skip.onTick();
    assertThat(bench.platform.scheduler().entityTaskDelays(arrow)).contains(0L);
    arrow.setInBlock(true);
    skip.onTick();
    arrow.setInBlock(false);
    arrow.setInWater(true);

    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(motion);
    assertThat(bench.ready(skip)).isTrue();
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
