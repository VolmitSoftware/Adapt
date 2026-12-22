package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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
  void theFarElevatorRespectsTheDestinationClaim() {
    rig.learn(AbilitySlot.FIRST, 1, FarElevator.class);
    rig.adaptation("architect", ArchitectElevator.class, 1);
    elevator(0, SignatureBench.Y - 1, 0);
    elevator(0, SignatureBench.Y - 1, 20);
    ClosedLanding.past(10D, () -> rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true)));
    assertThat(rig.bench.player.location().blockZ()).isZero();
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

  @Test
  void bothTearsSitFlatOnTheElevatorTops() {
    rig.learn(AbilitySlot.FIRST, 1, FarElevator.class);
    rig.adaptation("architect", ArchitectElevator.class, 1);
    elevator(0, SignatureBench.Y - 1, 0);
    elevator(20, SignatureBench.Y - 1, 0);
    rig.bench.platform.fx().clear();

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));

    List<RecordingFx.Particle> leave = rig.bench.platform.fx().particles().stream()
        .filter((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("portal"))).toList();
    List<RecordingFx.Particle> land = rig.bench.platform.fx().particles().stream()
        .filter((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("reverse_portal"))).toList();
    assertThat(leave).hasSize(10).allSatisfy((RecordingFx.Particle p) -> {
      assertThat(p.y()).isCloseTo(SignatureBench.Y + 0.05D, within(1.0E-6D));
      assertThat(Math.hypot(p.x() - 0.5D, p.z() - 0.5D)).isLessThanOrEqualTo(0.3D + 1.0E-6D);
    });
    assertThat(land).hasSize(10).allSatisfy((RecordingFx.Particle p) -> {
      assertThat(p.y()).isCloseTo(SignatureBench.Y + 0.05D, within(1.0E-6D));
      assertThat(Math.hypot(p.x() - 20.5D, p.z() - 0.5D)).isLessThanOrEqualTo(0.3D + 1.0E-6D);
    });
  }

  @Test
  void theTearAnchorIsTheMiddleOfTheTopFace() {
    elevator(3, SignatureBench.Y - 1, 4);
    Loc top = FarElevator.top(rig.bench.world.blockAt(3, SignatureBench.Y - 1, 4), 90F);

    assertThat(top.x()).isEqualTo(3.5D);
    assertThat(top.y()).isEqualTo(SignatureBench.Y);
    assertThat(top.z()).isEqualTo(4.5D);
    assertThat(top.yaw()).isEqualTo(90F);
  }

  private void elevator(int x, int y, int z) {
    ArchitectElevator elevator = rig.adaptationOf("architect", ArchitectElevator.class);
    rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("note_block"));
    BlockRef block = rig.bench.world.blockAt(x, y, z);
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        elevator.getElevatorItem(), Hand.MAIN_HAND));
  }
}
