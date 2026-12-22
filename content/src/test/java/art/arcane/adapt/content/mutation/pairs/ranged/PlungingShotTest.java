package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Kinetics, first ability: Plunging Shot smashes from height. */
class PlungingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
    archery = new Archery(bench);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 30D, 0.5D));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRooftopShotScattersNearbyMobsAtTheFirstLevel() {
    bench.ability("ranged", "kinetics", AbilitySlot.FIRST, 1);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 6, 0.5D));
    FakeLiving near = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 8.5D);
    assertThat(archery.hit(archery.loose(), zombie, 4D).damage()).isCloseTo(4.9D, within(1.0E-9D));
    assertThat(near.velocity().x()).isPositive();
  }

  @Test
  void anArrowFromThirtyBlocksUpStopsGainingDamageAfterTwentyFourCountedBlocks() {
    bench.ability("ranged", "kinetics", AbilitySlot.FIRST, 1);

    double damage = archery.hit(archery.loose(1F, new Vec3(0D, -1D, 0.3D)), zombie, 4D).damage();

    assertThat(damage).isCloseTo(4D + (24D * 0.3D), within(1.0E-9D));
  }

  @Test
  void theTopLevelThrowsNearbyMobs() {
    bench.ability("ranged", "kinetics", AbilitySlot.FIRST, 3);
    FakeLiving near = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 8.5D);

    archery.hit(archery.loose(1F, new Vec3(0D, -1D, 0.3D)), zombie, 4D);

    assertThat(near.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void aShotFromLevelGroundAddsNothing() {
    bench.ability("ranged", "kinetics", AbilitySlot.FIRST, 3);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));

    assertThat(archery.hit(archery.loose(), zombie, 4D).damage()).isEqualTo(4D);
  }
}
