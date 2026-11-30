package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Brewing, third ability: Sealed Stillroom checks the room around a stand. */
class SealedStillroomTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aStandClosedInByYourBlocksIsSealed() {
    SealedStillroom stillroom = rig.learn(AbilitySlot.THIRD, 1, SealedStillroom.class);
    BlockRef stand = room();

    assertThat(stillroom.sealed(stand, rig.bench.player, 1)).isTrue();
  }

  @Test
  void aWallSomeoneElsePlacedBreaksTheSeal() {
    SealedStillroom stillroom = rig.learn(AbilitySlot.THIRD, 1, SealedStillroom.class);
    BlockRef stand = room();
    rig.block(10, SignatureBench.Y + 1, 10, "dirt");

    assertThat(stillroom.sealed(stand, rig.bench.player, 1)).isFalse();
  }

  private BlockRef room() {
    BlockRef stand = rig.place(10, SignatureBench.Y, 10, "brewing_stand");
    for (BlockFace side : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN}) {
      BlockRef wall = stand.relative(side);
      rig.place(wall.x(), wall.y(), wall.z(), "stone");
    }
    return stand;
  }
}
