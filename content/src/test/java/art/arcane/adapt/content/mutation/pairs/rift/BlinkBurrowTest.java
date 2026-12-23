package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Excavation, second ability: Blink Burrow digs a shaft under a downward blink and drops you in it. */
class BlinkBurrowTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillExcavation.class));
    for (int y = Y - 10; y < Y; y++) {
      bench.world.set(new BlockPos(0, y, 4), FakeBlockState.of("dirt"));
    }
    bench.world.set(new BlockPos(0, Y - 11, 4), FakeBlockState.of("stone"));
    look(80F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDownwardBlinkOntoDirtDigsThreeBlocksAndLandsAtTheBottomAtTheFirstLevel() {
    bench.ability("rift", "excavation", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "excavation", AbilitySlot.SECOND, BlinkBurrow.class)).isNotNull();

    PlayerTeleportEvent e = blink();

    assertThat(e.to().y()).isCloseTo(Y - 3D, within(1.0E-9D));
    assertThat(bench.world.blockAt(0, Y - 3, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y - 4, 4).isAir()).isFalse();
  }

  @Test
  void aBlinkLandingOffTheBlockCentreStillDropsIntoTheShaftCentre() {
    bench.ability("rift", "excavation", AbilitySlot.SECOND, 3);
    for (int x = -1; x <= 1; x++) {
      for (int z = 3; z <= 5; z++) {
        for (int y = Y - 10; y < Y; y++) {
          bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("dirt"));
        }
      }
    }

    PlayerTeleportEvent e = blink(new Loc(bench.world, 0.1D, Y, 4.1D));

    assertThat(e.to().y()).isCloseTo(Y - 7D, within(1.0E-9D));
    assertThat(e.to().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(e.to().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void aStagedShaftIsEnteredOverItsCentre() {
    bench.ability("rift", "excavation", AbilitySlot.SECOND, 1);
    AdaptPorts.install(BreakWavePort.class, new BreakWavePort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean start(PlayerRef breaker, List<BlockRef> ordered, BreakWaveSpec spec) {
        ordered.forEach(spec.onBreak());
        spec.onDone().run();
        return true;
      }
    });
    try {
      PlayerTeleportEvent e = blink(new Loc(bench.world, 0.1D, Y, 4.9D));

      assertThat(e.to().x()).isCloseTo(0.5D, within(1.0E-9D));
      assertThat(e.to().y()).as("the player drops as the shaft opens").isCloseTo(Y, within(1.0E-9D));
      assertThat(e.to().z()).isCloseTo(4.5D, within(1.0E-9D));
      assertThat(bench.world.blockAt(0, Y - 3, 4).isAir()).isTrue();
    } finally {
      AdaptPorts.uninstall(BreakWavePort.class);
    }
  }

  @Test
  void theTopLevelDigsSevenBlocks() {
    bench.ability("rift", "excavation", AbilitySlot.SECOND, 3);

    assertThat(blink().to().y()).isCloseTo(Y - 7D, within(1.0E-9D));
  }

  @Test
  void aLevelBlinkOrHardGroundDigsNothing() {
    bench.ability("rift", "excavation", AbilitySlot.SECOND, 3);
    look(0F);
    assertThat(blink().to().y()).as("looking ahead").isCloseTo(Y, within(1.0E-9D));

    look(80F);
    bench.world.set(new BlockPos(0, Y - 1, 4), FakeBlockState.of("stone"));
    assertThat(blink().to().y()).as("stone").isCloseTo(Y, within(1.0E-9D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItLandsOnTheGround() {
    bench.kit.mutate("rift", "excavation");

    assertThat(blink().to().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(bench.world.blockAt(0, Y - 1, 4).isAir()).isFalse();
  }

  private void look(float pitch) {
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y + 4D, 0.5D, 0F, pitch));
  }

  private PlayerTeleportEvent blink() {
    return blink(new Loc(bench.world, 0.5D, Y, 4.5D));
  }

  private PlayerTeleportEvent blink(Loc to) {
    RiftTeleports.phasing(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
