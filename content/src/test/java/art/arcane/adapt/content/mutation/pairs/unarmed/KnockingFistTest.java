package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Discovery, first ability: Knocking Fist sounds out rock. */
class KnockingFistTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillDiscovery.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private KnockingFist learn(int level) {
    bench.ability("unarmed", "discovery", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "discovery", AbilitySlot.FIRST, KnockingFist.class);
  }

  private void wall() {
    for (int z = 1; z <= 13; z++) {
      for (int y = 0; y <= 2; y++) {
        for (int x = -1; x <= 1; x++) {
          bench.world.set(new BlockPos(x, SignatureBench.Y + y, z), FakeBlockState.of("stone"));
        }
      }
    }
  }

  @Test
  void aKnockFindsAChestFiveBlocksInAtTheFirstLevel() {
    KnockingFist fist = learn(1);
    wall();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 6), FakeBlockState.of("chest"));

    assertThat(fist.sound(bench.world.blockAt(0, SignatureBench.Y + 1, 1), new Vec3(0D, 0D, 1D), 6D)).hasSize(1);
    moves.punch(bench.world.blockAt(0, SignatureBench.Y + 1, 1));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelReachesTwelveBlocks() {
    KnockingFist fist = learn(3);
    wall();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 12), FakeBlockState.of("spawner"));

    assertThat(fist.sound(bench.world.blockAt(0, SignatureBench.Y + 1, 1), new Vec3(0D, 0D, 1D), 12D)).hasSize(1);
    assertThat(fist.sound(bench.world.blockAt(0, SignatureBench.Y + 1, 1), new Vec3(0D, 0D, 1D), 6D)).isEmpty();
  }

  @Test
  void aFoundChestAndCaveGlowForAPlayerWithoutTheMod() {
    bench.world.spawnDisplays();
    learn(1);
    wall();
    bench.world.set(new BlockPos(1, SignatureBench.Y + 1, 5), FakeBlockState.of("chest"));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 7), FakeBlockState.of("air"));

    moves.punch(bench.world.blockAt(0, SignatureBench.Y + 1, 1));
    bench.advance(2);

    assertThat(bench.glowingBlocks()).containsExactlyInAnyOrder(new Vec3(1D, SignatureBench.Y + 1D, 5D),
        new Vec3(0D, SignatureBench.Y + 1D, 7D));
    bench.advance(80);
    assertThat(bench.glowingBlocks()).isEmpty();
  }

  @Test
  void punchingDirtSoundsNothing() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("dirt"));

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
