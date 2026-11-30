package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Rift, first ability: Far Elevator blinks between your two newest elevators. */
class FarElevatorTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void sneakingOnOneElevatorBlinksToTheOther() {
    rig.learn(AbilitySlot.FIRST, 1, FarElevator.class);
    rig.adaptation("architect", ArchitectElevator.class, 1);
    elevator(0, SignatureBench.Y - 1, 0);
    elevator(20, SignatureBench.Y - 1, 0);

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));

    assertThat(rig.bench.player.location().blockX()).isEqualTo(20);
  }

  @Test
  void aPairTooFarApartDoesNotLink() {
    rig.learn(AbilitySlot.FIRST, 1, FarElevator.class);
    rig.adaptation("architect", ArchitectElevator.class, 1);
    elevator(0, SignatureBench.Y - 1, 0);
    elevator(60, SignatureBench.Y - 1, 0);

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));

    assertThat(rig.bench.player.location().blockX()).isZero();
  }

  private void elevator(int x, int y, int z) {
    ArchitectElevator elevator = rig.adaptationOf("architect", ArchitectElevator.class);
    rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("note_block"));
    BlockRef block = rig.bench.world.blockAt(x, y, z);
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        elevator.getElevatorItem(), Hand.MAIN_HAND));
  }
}
