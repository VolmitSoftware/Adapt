package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Ranged leading Pickaxe, first ability: Mining Arrow breaks the stone an arrow strikes with the hotbar pickaxe. */
class MiningArrowTest {
  private static final BlockPos WALL = new BlockPos(0, SignatureBench.Y + 1, 6);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillPickaxes.class));
    archery = new Archery(bench);
    bench.player.inventory().setItem(3, new FakeItem(Id.minecraft("iron_pickaxe"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowIntoStoneBreaksItWithTheHotbarPickaxeAndPutsTheBowBack() {
    bench.ability("ranged", "pickaxe", AbilitySlot.FIRST, 1);
    bench.world.set(WALL, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.world.blockAt(WALL).isAir()).isTrue();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(ArrowShots.BOW);
    assertThat(bench.player.inventory().item(3).type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }

  @Test
  void theTopLevelCarriesOnIntoTheStoneBehind() {
    bench.ability("ranged", "pickaxe", AbilitySlot.FIRST, 3);
    BlockPos behind = WALL.relative(BlockFace.SOUTH);
    bench.world.set(WALL, FakeBlockState.of("stone"));
    bench.world.set(behind, FakeBlockState.of("deepslate"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.world.blockAt(WALL).isAir()).isTrue();
    assertThat(bench.world.blockAt(behind).isAir()).isTrue();
  }

  @Test
  void belowTheTopLevelTheBlockBehindStays() {
    bench.ability("ranged", "pickaxe", AbilitySlot.FIRST, 2);
    BlockPos behind = WALL.relative(BlockFace.SOUTH);
    bench.world.set(WALL, FakeBlockState.of("stone"));
    bench.world.set(behind, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.world.blockAt(WALL).isAir()).isTrue();
    assertThat(bench.world.blockAt(behind).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void softGroundIsLeftAlone() {
    bench.ability("ranged", "pickaxe", AbilitySlot.FIRST, 3);
    bench.world.set(WALL, FakeBlockState.of("dirt"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.world.blockAt(WALL).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void withNoPickaxeInTheHotbarTheStoneStays() {
    bench.ability("ranged", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.inventory().setItem(3, FakeItem.empty());
    bench.world.set(WALL, FakeBlockState.of("deepslate_iron_ore"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.world.blockAt(WALL).type()).isEqualTo(Id.minecraft("deepslate_iron_ore"));
  }
}
