package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Agility, first ability: Running Blink carries your run speed through a blink. */
class RunningBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkKeepsHalfTheRunSpeedAtTheFirstLevel() {
    bench.ability("rift", "agility", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "agility", AbilitySlot.FIRST, RunningBlink.class)).isNotNull();
    bench.player.setSprinting(true);
    run(0.4D);

    blink();
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void theTopLevelKeepsTheWholeRunSpeed() {
    bench.ability("rift", "agility", AbilitySlot.FIRST, 3);
    run(0.4D);

    blink();
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isCloseTo(0.4D, within(1.0E-9D));
  }

  @Test
  void aStandingBlinkOrAPlayerWithoutItKeepsTheBlinksOwnPush() {
    bench.ability("rift", "agility", AbilitySlot.FIRST, 3);
    blink();
    bench.advance(1);
    assertThat(bench.player.velocity()).as("standing").isEqualTo(Vec3.ZERO);
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsNoSpeed() {
    bench.kit.mutate("rift", "agility");
    run(0.4D);

    blink();
    bench.advance(1);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private void run(double step) {
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from.add(0D, 0D, -step), from));
  }

  private PlayerTeleportEvent blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    RiftTeleports.phasing(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
