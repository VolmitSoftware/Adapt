package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Kinetics, second ability: Slingshot Blink stretches a running blink and keeps the speed. */
class SlingshotBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRunningBlinkReachesThreeBlocksFurtherAndKeepsTheSpeedAtTheFirstLevel() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "kinetics", AbilitySlot.SECOND, SlingshotBlink.class)).isNotNull();
    run(0.3D);

    PlayerTeleportEvent e = blink(10.5D);
    bench.advance(1);

    assertThat(e.to().x()).isCloseTo(13.5D, within(1.0E-9D));
    assertThat(bench.player.velocity().x()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void aBlinkTakenFromAJumpStretchesLevelOverTheGround() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 1);
    RiftArrivalMoves.floor(bench);
    bench.player.moveTo(bench.player.location().add(0D, 1.2D, 0D));
    run(0.3D);

    PlayerTeleportEvent e = blink(10.5D);

    assertThat(e.to().x()).isCloseTo(13.5D, within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(SignatureBench.Y, within(1.0E-9D));
  }

  @Test
  void theTopLevelReachesAsFarAsTheSpeedAllows() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 3);
    run(0.3D);

    assertThat(blink(10.5D).to().x()).isCloseTo(14.1D, within(1.0E-9D));
  }

  @Test
  void aPhaseStepBlinkStretchesToo() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 1);
    run(0.3D);
    Loc to = new Loc(bench.world, 10.5D, SignatureBench.Y, 0.5D);
    RiftTeleports.phasing(bench.player, to);

    PlayerTeleportEvent e = bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to,
        TeleportCause.PLUGIN));

    assertThat(e.to().x()).isCloseTo(13.5D, within(1.0E-9D));
  }

  @Test
  void theStretchNeverCarriesYouWhereYouMayNotBe() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 3);
    run(0.3D);

    assertThat(NoEntry.past(11D, () -> blink(10.5D)).to().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aStandingBlinkOrAPlayerWithoutItKeepsItsLength() {
    bench.ability("rift", "kinetics", AbilitySlot.SECOND, 3);
    assertThat(blink(10.5D).to().x()).as("standing").isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItBlinksAsUsual() {
    bench.kit.mutate("rift", "kinetics");
    run(0.3D);

    assertThat(blink(10.5D).to().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  private void run(double step) {
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from.add(-step, 0D, 0D), from));
  }

  private PlayerTeleportEvent blink(double x) {
    Loc to = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
    RiftTeleports.blinking(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
