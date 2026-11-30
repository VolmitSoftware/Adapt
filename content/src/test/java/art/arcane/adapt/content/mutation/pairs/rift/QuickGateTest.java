package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Chronos, second ability: Quick Gate shortens Rift Gate channels. */
class QuickGateTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
    RiftGateTrips.learnGate(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelArrivesAQuarterEarlyWithTheBlindnessTrimmed() {
    bench.ability("rift", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "chronos", AbilitySlot.SECOND, QuickGate.class)).isNotNull();

    RiftGateTrips.channel(bench);
    bench.advance(RiftGateTimings.channelTicks(0.75D) - 1);
    assertThat(RiftGateTrips.arrived(bench)).isFalse();
    bench.advance(1);

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
    assertThat(bench.player.effect(Id.minecraft("blindness")).durationTicks()).isLessThanOrEqualTo(15);
    assertThat(bench.player.hasEffect(Id.minecraft("levitation"))).isFalse();
  }

  @Test
  void theTopLevelHalvesTheChannel() {
    bench.ability("rift", "chronos", AbilitySlot.SECOND, 3);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGate.CHANNEL_TICKS / 2 + 1);

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
  }

  @Test
  void withoutTheAbilityTheChannelKeepsItsFullTime() {
    bench.kit.mutate("rift", "chronos");

    RiftGateTrips.channel(bench);
    bench.advance(RiftGate.CHANNEL_TICKS - 1);
    assertThat(RiftGateTrips.arrived(bench)).isFalse();
    bench.advance(1);

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
  }
}
