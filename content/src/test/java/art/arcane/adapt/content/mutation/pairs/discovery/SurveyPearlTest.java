package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Rift, second ability: Survey Pearl outlines chests near a pearl's landing. */
class SurveyPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChestNearTheLandingGlows() {
    bench.ability("discovery", "rift", AbilitySlot.SECOND, 1);
    bench.world.set(new BlockPos(45, SignatureBench.Y, 0), FakeBlockState.of("chest"));

    land(40.5D);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theFirstLevelMissesFarChests() {
    bench.ability("discovery", "rift", AbilitySlot.SECOND, 1);
    bench.world.set(new BlockPos(54, SignatureBench.Y, 0), FakeBlockState.of("chest"));

    land(40.5D);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void theTopLevelReachesFarChests() {
    bench.ability("discovery", "rift", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(54, SignatureBench.Y, 0), FakeBlockState.of("chest"));

    land(40.5D);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  private void land(double x) {
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    pearl.setShooter(bench.player);
    bench.adapt.post(new ProjectileHitEvent(pearl, null, null, null));
  }
}
