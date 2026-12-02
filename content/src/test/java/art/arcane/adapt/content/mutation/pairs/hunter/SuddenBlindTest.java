package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Architect, first ability: Sudden Blind raises a tinted glass wall against an attacker. */
class SuddenBlindTest {
  private static final Id TINTED = Id.minecraft("tinted_glass");

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitRaisesAOneWideWallThatFades() {
    hunter.learn(AbilitySlot.FIRST, 1);

    hunter.struckBy(hunter.zombie(0.5D, 4.5D), 2D);

    assertThat(at(0, 2)).isEqualTo(TINTED);
    assertThat(at(1, 2)).isNotEqualTo(TINTED);
    hunter.bench.advance(70);
    assertThat(at(0, 2)).isNotEqualTo(TINTED);
  }

  @Test
  void theTopLevelWallIsThreeWide() {
    hunter.learn(AbilitySlot.FIRST, 3);

    hunter.struckBy(hunter.zombie(0.5D, 4.5D), 2D);

    assertThat(at(-1, 2)).isEqualTo(TINTED);
    assertThat(at(1, 2)).isEqualTo(TINTED);
  }

  @Test
  void theWallCannotBeMinedForItsGlass() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.struckBy(hunter.zombie(0.5D, 4.5D), 2D);

    BlockBreakEvent mined = hunter.bench.breakBlock(hunter.bench.world.blockAt(0, SignatureBench.Y, 2));

    assertThat(mined.isCancelled()).isTrue();
  }

  @Test
  void aWallLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.struckBy(hunter.zombie(0.5D, 4.5D), 2D);
    assertThat(at(0, 2)).isEqualTo(TINTED);

    hunter.bench.adapt.post(new ChunkEvent(hunter.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    hunter.bench.advance(2);

    assertThat(at(0, 2)).isNotEqualTo(TINTED);
  }

  @Test
  void withoutTheAbilityNoWallRises() {
    hunter.mutateOnly();

    hunter.struckBy(hunter.zombie(0.5D, 4.5D), 2D);

    assertThat(at(0, 2)).isNotEqualTo(TINTED);
  }

  private Id at(int x, int z) {
    return hunter.bench.world.blockAt(x, SignatureBench.Y, z).type();
  }
}
