package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.ChunkPos;
import java.util.ArrayList;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Architect, first ability: Bone Bulwark raises a bone wall toward the attacker. */
class BoneBulwarkTest {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSpentBoneRaisesAWallHalfwayThatFallsOnItsTimer() {
    bench.ability("tragoul", "architect", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "architect", AbilitySlot.FIRST, BoneBulwark.class)).isNotNull();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 6.5D, 0.5D), 8D);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type()).isEqualTo(BONE_BLOCK);
    assertThat(bench.world.blockAt(3, SignatureBench.Y + 1, 0).type()).isEqualTo(BONE_BLOCK);
    bench.advance(61);
    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type().isAir()).isTrue();
  }

  @Test
  void anAttackerAtYourSideGetsNoWall() {
    bench.ability("tragoul", "architect", AbilitySlot.FIRST, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 8D);

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 0).type()).isNotEqualTo(BONE_BLOCK);
    assertThat(bench.world.blockAt(0, SignatureBench.Y, 0).type()).isNotEqualTo(BONE_BLOCK);
  }

  @Test
  void aPlayerWhoHasNotLearnedItRaisesNothing() {
    bench.kit.mutate("tragoul", "architect");
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 6.5D, 0.5D), 8D);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type()).isNotEqualTo(BONE_BLOCK);
  }

  @Test
  void aPistonCannotPushTheWallAway() {
    bench.ability("tragoul", "architect", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 6.5D, 0.5D), 8D);
    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type()).isEqualTo(BONE_BLOCK);

    BlockPistonEvent pushed = bench.adapt.post(new BlockPistonEvent(bench.world.blockAt(3, SignatureBench.Y, 1),
        BlockFace.NORTH, true, new ArrayList<>(List.of(bench.world.blockAt(3, SignatureBench.Y, 0)))));

    assertThat(pushed.isCancelled()).isTrue();
  }

  @Test
  void aWallLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    bench.ability("tragoul", "architect", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 6.5D, 0.5D), 8D);
    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type()).isEqualTo(BONE_BLOCK);

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(3, SignatureBench.Y + 1, 0).isAir()).isTrue();
  }
}
