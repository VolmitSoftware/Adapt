package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Seaborne, third ability: Sea Elevator fills your air after an underwater ride. */
class SeaElevatorTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void anElevatorRideThroughWaterFillsTheAirBar() {
    rig.learn(AbilitySlot.THIRD, 1, SeaElevator.class);
    rig.block(0, SignatureBench.Y + 9, 0, "note_block");
    rig.block(0, SignatureBench.Y + 10, 0, "water");
    rig.bench.player.setRemainingAir(20);

    rig.bench.adapt.post(new PlayerTeleportEvent(rig.bench.player, rig.bench.player.location(),
        new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 10, 0.5D), TeleportCause.PLUGIN));
    rig.bench.advance(2);

    assertThat(rig.bench.player.remainingAir()).isEqualTo(rig.bench.player.maximumAir());
  }

  @Test
  void aDryRideChangesNothing() {
    rig.learn(AbilitySlot.THIRD, 3, SeaElevator.class);
    rig.block(0, SignatureBench.Y + 9, 0, "note_block");
    rig.bench.player.setRemainingAir(20);

    rig.bench.adapt.post(new PlayerTeleportEvent(rig.bench.player, rig.bench.player.location(),
        new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 10, 0.5D), TeleportCause.PLUGIN));
    rig.bench.advance(2);

    assertThat(rig.bench.player.remainingAir()).isEqualTo(20);
  }
}
