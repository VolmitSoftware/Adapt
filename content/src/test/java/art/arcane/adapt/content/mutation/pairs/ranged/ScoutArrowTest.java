package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Discovery, first ability: Scout Arrow outlines chests and spawners near where it sticks. */
class ScoutArrowTest {
  private static final BlockPos WALL = new BlockPos(0, SignatureBench.Y + 1, 8);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillDiscovery.class));
    archery = new Archery(bench);
    bench.world.set(WALL, FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChestNearTheArrowIsFound() {
    bench.ability("ranged", "discovery", AbilitySlot.FIRST, 1);
    bench.world.set(new BlockPos(2, SignatureBench.Y + 1, 9), FakeBlockState.of("chest"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void oresShowOnlyAtTheTopLevel() {
    bench.world.set(new BlockPos(1, SignatureBench.Y + 1, 9), FakeBlockState.of("gold_ore"));
    bench.ability("ranged", "discovery", AbilitySlot.FIRST, 2);
    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);
    assertThat(bench.player.heardSounds()).isEmpty();

    bench.kit.learn("ranged", "discovery", AbilitySlot.FIRST, 3);
    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aChestPastTheRadiusIsNotFound() {
    bench.ability("ranged", "discovery", AbilitySlot.FIRST, 1);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 14), FakeBlockState.of("chest"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);

    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
