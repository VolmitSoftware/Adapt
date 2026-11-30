package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Agility, second ability: Gate Sprint shortens a Rift Gate started at full Wind Up. */
class GateSprintTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
    RiftGateTrips.learnGate(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aGateStartedAfterAFullSprintArrivesAQuarterEarly() {
    bench.ability("rift", "agility", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "agility", AbilitySlot.SECOND, GateSprint.class)).isNotNull();
    sprint(60);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGateTimings.channelTicks(0.75D) - 1);
    assertThat(RiftGateTrips.arrived(bench)).isFalse();
    bench.advance(1);

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
  }

  @Test
  void theTopLevelCutsMoreThanHalf() {
    bench.ability("rift", "agility", AbilitySlot.SECOND, 3);
    sprint(60);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGateTimings.channelTicks(0.45D));

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
  }

  @Test
  void aShortSprintKeepsTheFullChannel() {
    bench.ability("rift", "agility", AbilitySlot.SECOND, 3);
    sprint(20);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGate.CHANNEL_TICKS - 1);

    assertThat(RiftGateTrips.arrived(bench)).isFalse();
  }

  private void sprint(int ticks) {
    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));
    bench.advance(ticks);
  }
}
