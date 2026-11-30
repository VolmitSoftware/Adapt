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

/** Ranged leading Herbalism, second ability: Pollen Arrow grows the crops around where it lands. */
class PollenArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos GROUND = new BlockPos(0, SignatureBench.Y - 1, 8);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    archery = new Archery(bench);
    bench.world.set(GROUND, FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(2, SignatureBench.Y, 8), FakeBlockState.of("wheat").with("age", "2"));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("poppy"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowWithAFlowerGrowsNearbyCropsAStage() {
    bench.ability("ranged", "herbalism", AbilitySlot.SECOND, 1);

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);

    assertThat(bench.world.blockAt(2, SignatureBench.Y, 8).state().age()).isEqualTo(3);
  }

  @Test
  void cropsPastTheFirstLevelsRadiusStayAtTheFirstLevel() {
    bench.world.set(new BlockPos(5, SignatureBench.Y, 8), FakeBlockState.of("carrots").with("age", "0"));
    bench.ability("ranged", "herbalism", AbilitySlot.SECOND, 1);

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);

    assertThat(bench.world.blockAt(5, SignatureBench.Y, 8).state().age()).isZero();
  }

  @Test
  void theTopLevelReachesFarther() {
    bench.world.set(new BlockPos(5, SignatureBench.Y, 8), FakeBlockState.of("carrots").with("age", "0"));
    bench.ability("ranged", "herbalism", AbilitySlot.SECOND, 3);

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);

    assertThat(bench.world.blockAt(5, SignatureBench.Y, 8).state().age()).isEqualTo(1);
  }

  @Test
  void withoutAFlowerNothingGrows() {
    bench.ability("ranged", "herbalism", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(FakeItem.empty());

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);

    assertThat(bench.world.blockAt(2, SignatureBench.Y, 8).state().age()).isEqualTo(2);
  }
}
