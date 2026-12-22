package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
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

/** Rift leading Stealth, first ability: Ghost Wake leaves a decoy where a Phase Step blink started. */
class GhostWakeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void pearlsLeaveTheirDecoyAtTheDeparturePoint() {
    bench.ability("rift", "stealth", AbilitySlot.FIRST, 3);
    Loc from = bench.player.location();
    RiftArrivalMoves.pearl(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(decoys().activeDecoyAnchor(bench.player.uuid()).location()).isEqualTo(from);
  }

  @Test
  void aPhaseStepBlinkLeavesADecoyWhereYouStood() {
    bench.ability("rift", "stealth", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "stealth", AbilitySlot.FIRST, GhostWake.class)).isNotNull();

    phase();

    EntityRef decoy = decoys().activeDecoyAnchor(bench.player.uuid());
    assertThat(decoy).isNotNull();
    assertThat(decoy.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(decoy.location().z()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void theNextBlinkWaitsOutTheDecoyCooldown() {
    bench.ability("rift", "stealth", AbilitySlot.FIRST, 3);
    phase();
    EntityRef first = decoys().activeDecoyAnchor(bench.player.uuid());

    phase();

    assertThat(decoys().activeDecoyAnchor(bench.player.uuid())).isSameAs(first);
  }

  @Test
  void aPlainRiftBlinkOrAPlayerWithoutItLeavesNoDecoy() {
    bench.ability("rift", "stealth", AbilitySlot.FIRST, 3);
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    RiftTeleports.blinking(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));

    assertThat(decoys().hasActiveDecoy(bench.player.uuid())).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItLeavesNoDecoy() {
    bench.kit.mutate("rift", "stealth");

    phase();

    assertThat(decoys().hasActiveDecoy(bench.player.uuid())).isFalse();
  }

  private StealthShadowDecoy decoys() {
    return PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
  }

  private void phase() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    RiftTeleports.phasing(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
