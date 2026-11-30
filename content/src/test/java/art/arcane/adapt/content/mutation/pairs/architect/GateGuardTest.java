package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Blocking, second ability: Gate Guard pulses your remote on Bastion Stance. */
class GateGuardTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void takingTheStanceWithAShieldPulsesTheBoundLever() {
    rig.learn(AbilitySlot.SECOND, 3, GateGuard.class);
    rig.bench.upgrade("blocking", LivingWall.class, 3);
    rig.adaptation("architect", ArchitectWirelessRedstone.class, 1);
    rig.bench.world.set(new BlockPos(0, SignatureBench.Y, 8), FakeBlockState.of("lever").with("powered", "false").with("face", "floor"));
    rig.bench.player.inventory().setOffHand(FakeItem.of("shield"));
    rig.bench.player.inventory().setItem(3, BoundRedstoneTorch.withData(new Loc(rig.bench.world, 0, SignatureBench.Y, 8), BlockFace.UP));

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void noShieldNoPulse() {
    rig.learn(AbilitySlot.SECOND, 3, GateGuard.class);
    rig.bench.upgrade("blocking", LivingWall.class, 3);
    rig.adaptation("architect", ArchitectWirelessRedstone.class, 1);
    rig.bench.world.set(new BlockPos(0, SignatureBench.Y, 8), FakeBlockState.of("lever").with("powered", "false").with("face", "floor"));
    rig.bench.player.inventory().setItem(3, BoundRedstoneTorch.withData(new Loc(rig.bench.world, 0, SignatureBench.Y, 8), BlockFace.UP));

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isEmpty();
  }
}
