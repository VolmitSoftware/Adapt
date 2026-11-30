package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Ranged, second ability: Seeded Arrows grow crops around an arrow stuck in farmland. */
class SeededArrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRanged.class));
    for (int x = 0; x <= 8; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("farmland"));
        bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", "0"));
      }
    }
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowInFarmlandGrowsTheCropsAroundIt() {
    learn(1);

    shootInto(4, 0);
    bench.advance(1);

    assertThat(stages()).isPositive();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void itKeepsPulsingForItsLength() {
    learn(1);
    shootInto(4, 0);
    bench.advance(1);
    int first = stages();

    bench.advance(100);

    assertThat(stages()).isGreaterThan(first);
  }

  @Test
  void withoutWildgrowthTheArrowIsJustAnArrow() {
    bench.ability("herbalism", "ranged", AbilitySlot.SECOND, 3);

    shootInto(4, 0);
    bench.advance(40);

    assertThat(stages()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "ranged", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "ranged", AbilitySlot.SECOND, SeededArrows.class)).isNotNull();
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private void shootInto(int x, int z) {
    BlockRef farmland = bench.world.blockAt(x, SignatureBench.Y - 1, z);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, x + 0.5D, 61D, z + 0.5D)));
    arrow.setShooter(bench.player);
    bench.adapt.post(new ProjectileHitEvent(arrow, null, farmland, BlockFace.UP));
  }

  private int stages() {
    int stages = 0;
    for (int x = 0; x <= 8; x++) {
      for (int z = -4; z <= 4; z++) {
        stages += Math.max(0, bench.world.blockAt(x, SignatureBench.Y, z).state().age());
      }
    }
    return stages;
  }
}
