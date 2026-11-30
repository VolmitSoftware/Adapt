package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Herbalism, third ability: Scarecrow Stance speeds arrows shot from farmland. */
class ScarecrowStanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    archery = new Archery(bench);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("farmland"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowFromFarmlandFliesFaster() {
    bench.ability("ranged", "herbalism", AbilitySlot.THIRD, 1);

    assertThat(archery.loose().velocity().length()).isCloseTo(3.3D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsThirtyPercent() {
    bench.ability("ranged", "herbalism", AbilitySlot.THIRD, 3);

    assertThat(archery.loose().velocity().length()).isCloseTo(3.9D, within(1.0E-6D));
  }

  @Test
  void anArrowFromGrassFliesAsUsual() {
    bench.ability("ranged", "herbalism", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));

    assertThat(archery.loose().velocity().length()).isCloseTo(3D, within(1.0E-6D));
  }
}
