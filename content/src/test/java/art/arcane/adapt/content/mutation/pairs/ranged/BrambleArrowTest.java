package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Herbalism, first ability: Bramble Arrow plants a berry bush where an arrow sticks. */
class BrambleArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos SOIL = new BlockPos(0, SignatureBench.Y - 1, 8);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    archery = new Archery(bench);
    bench.world.set(SOIL, FakeBlockState.of("grass_block"));
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("sweet_berries"), 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowInGrassPlantsAYoungBushFromABerry() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);

    archery.hitBlock(archery.loose(), SOIL, BlockFace.UP);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 8).type()).isEqualTo(Id.minecraft("sweet_berry_bush"));
    assertThat(bench.world.blockAt(0, SignatureBench.Y, 8).state().property("age")).isEqualTo("1");
    assertThat(bench.count(Id.minecraft("sweet_berries"))).isEqualTo(1);
  }

  @Test
  void theTopLevelPlantsAFruitingBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);

    archery.hitBlock(archery.loose(), SOIL, BlockFace.UP);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 8).state().property("age")).isEqualTo("3");
  }

  @Test
  void withoutBerriesNothingGrows() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    bench.player.inventory().removeItem(Id.minecraft("sweet_berries"), 2);

    archery.hitBlock(archery.loose(), SOIL, BlockFace.UP);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 8).isAir()).isTrue();
  }
}
